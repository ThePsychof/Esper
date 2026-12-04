package com.thepsychof.esper.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.BuildConfig
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.IntegrationSettingsRepository
import com.thepsychof.esper.data.TraktApiUnauthorizedException
import com.thepsychof.esper.data.TraktHistorySync
import com.thepsychof.esper.data.TraktOAuth
import com.thepsychof.esper.data.TraktOAuthException
import com.thepsychof.esper.data.TraktMovieSyncState
import com.thepsychof.esper.data.TraktSyncOverview
import com.thepsychof.esper.data.TraktSyncRepository
import com.thepsychof.esper.data.traktIdentifiers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

class SyncViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val settings = IntegrationSettingsRepository(database)
    private val oauth = TraktOAuth(settings, BuildConfig.TRAKT_CLIENT_ID, BuildConfig.TRAKT_REDIRECT_URI)
    val overview = TraktSyncRepository(database).observeCompletedMovies().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TraktSyncOverview(emptyList(), null),
    )
    private val _selectedMovieIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedMovieIds = _selectedMovieIds.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()
    private val _username = MutableStateFlow<String?>(null)
    val username = _username.asStateFlow()
    private val _connecting = MutableStateFlow(false)
    val connecting = _connecting.asStateFlow()
    private val _syncing = MutableStateFlow(false)
    val syncing = _syncing.asStateFlow()
    private val _processed = MutableStateFlow(0)
    val processed = _processed.asStateFlow()
    private val _total = MutableStateFlow(0)
    val total = _total.asStateFlow()
    private val _currentTitle = MutableStateFlow<String?>(null)
    val currentTitle = _currentTitle.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    private val callbackMutex = Mutex()
    private val syncMutex = Mutex()
    val callbackReady: Boolean get() = oauth.isRedirectConfigured && isAppLinkVerified()
    val callbackIssue: String?
        get() = when {
            !oauth.isRedirectConfigured -> callbackSetupMessage()
            !isAppLinkVerified() ->
                "Android has not verified Esper's Trakt App Link. Check the domain's assetlinks.json and reinstall the app."
            else -> null
        }

    init {
        viewModelScope.launch {
            overview.collect { current ->
                val selectableIds = current.movies
                    .filter {
                        it.state == TraktMovieSyncState.PENDING ||
                            it.state == TraktMovieSyncState.FAILED
                    }
                    .filter { it.movie.traktIdentifiers().isNotEmpty }
                    .mapTo(hashSetOf()) { it.movie.mediaFileId }
                _selectedMovieIds.update { selected -> selected intersect selectableIds }
            }
        }
        viewModelScope.launch {
            settings.removeLegacyTraktClientId()
            val hasStoredAccessToken =
                settings.secretIsConfigured(IntegrationSettingsRepository.TRAKT_ACCESS_TOKEN)
            val hasStoredRefreshToken =
                settings.secretIsConfigured(IntegrationSettingsRepository.TRAKT_REFRESH_TOKEN)
            if (hasStoredAccessToken &&
                (!hasStoredRefreshToken || settings.traktTokenExpiry() == null)
            ) {
                settings.clearTraktCredentials()
            }

            settings.observePreferences().collect { preferences ->
                _connected.value = settings.secretIsConfigured(IntegrationSettingsRepository.TRAKT_ACCESS_TOKEN)
                _username.value = preferences.firstOrNull {
                    it.key == IntegrationSettingsRepository.TRAKT_USERNAME
                }?.value
            }
        }
    }

    fun setMovieSelected(mediaFileId: Long, selected: Boolean) {
        val item = overview.value.movies.firstOrNull { it.movie.mediaFileId == mediaFileId }
            ?: return
        if (item.state != TraktMovieSyncState.PENDING &&
            item.state != TraktMovieSyncState.FAILED
        ) return
        if (!item.movie.traktIdentifiers().isNotEmpty) return
        _selectedMovieIds.update { current ->
            if (selected) current + mediaFileId else current - mediaFileId
        }
    }

    fun selectAllMovies(selected: Boolean) {
        val selectableIds = overview.value.movies
            .filter {
                it.state == TraktMovieSyncState.PENDING ||
                    it.state == TraktMovieSyncState.FAILED
            }
            .filter { it.movie.traktIdentifiers().isNotEmpty }
            .mapTo(hashSetOf()) { it.movie.mediaFileId }
        _selectedMovieIds.value = if (selected) selectableIds else emptySet()
    }

    fun connect() = viewModelScope.launch {
        if (!oauth.isRedirectConfigured) {
            _error.value = callbackSetupMessage()
            return@launch
        }
        if (!isAppLinkVerified()) {
            _error.value = callbackIssue
            return@launch
        }
        _error.value = null
        _message.value = null
        _connecting.value = true
        try {
            val authorizationUri = oauth.authorizationUri()
            val intent = Intent(Intent.ACTION_VIEW, authorizationUri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not open Trakt authentication."
            _connecting.value = false
        }
    }

    fun handleAuthorizationCallback(callback: Uri) = viewModelScope.launch {
        if (!callbackMutex.tryLock()) return@launch
        _connecting.value = true
        _error.value = null
        _message.value = null
        try {
            val account = oauth.completeAuthorization(callback)
            _message.value = "Connected to Trakt as @${account.username}."
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Trakt authentication failed."
        } finally {
            _connecting.value = false
            callbackMutex.unlock()
        }
    }

    fun disconnect() = viewModelScope.launch {
        try {
            oauth.disconnect()
            _connected.value = false
            _username.value = null
            _message.value = "Trakt disconnected. Your local watch history is unchanged."
            _error.value = null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not disconnect Trakt."
        }
    }

    fun syncMovies() = viewModelScope.launch {
        if (!syncMutex.tryLock()) return@launch
        val selected = _selectedMovieIds.value
        if (selected.isEmpty()) {
            _error.value = "Select at least one completed movie to sync."
            syncMutex.unlock()
            return@launch
        }
        _syncing.value = true
        _processed.value = 0
        _total.value = 0
        _currentTitle.value = null
        _message.value = null
        _error.value = null
        try {
            val accessToken = oauth.validAccessToken()
            if (accessToken.isNullOrBlank()) {
                _connected.value = false
                _error.value = "Connect your Trakt account before synchronizing."
                return@launch
            }
            val accountId = settings.traktAccountId() ?: oauth.account(accessToken)?.let { account ->
                settings.setTraktAccount(account.username, account.accountId)
                account.accountId
            } ?: throw TraktOAuthException("Could not verify the connected Trakt account. Reconnect and retry.")
            val result = try {
                syncWithAccessToken(accessToken, accountId, selected)
            } catch (unauthorized: TraktApiUnauthorizedException) {
                val refreshed = oauth.validAccessToken(forceRefresh = true)
                    ?: throw TraktOAuthException("Trakt authorization expired. Connect your account again.", true)
                try {
                    syncWithAccessToken(refreshed, accountId, selected)
                } catch (_: TraktApiUnauthorizedException) {
                    oauth.disconnect()
                    throw TraktOAuthException("Trakt rejected the refreshed token. Connect your account again.", true)
                }
            }
            _message.value = buildString {
                append("${result.synced} movies synced · ${result.skipped} already synced · ${result.failed} failed.")
                result.firstError?.let { append(" $it") }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: TraktOAuthException) {
            if (error.requiresReauthentication) {
                _connected.value = false
                _username.value = null
            }
            _error.value = error.message
        } catch (error: Exception) {
            _error.value = error.message ?: "Trakt synchronization failed. Try again."
        } finally {
            _syncing.value = false
            _currentTitle.value = null
            syncMutex.unlock()
        }
    }

    private fun isAppLinkVerified(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val host = runCatching { java.net.URI(BuildConfig.TRAKT_REDIRECT_URI).host }.getOrNull()
            ?: return false
        val manager = getApplication<Application>()
            .getSystemService(android.content.pm.verify.domain.DomainVerificationManager::class.java)
            ?: return false
        val state = manager.getDomainVerificationUserState(getApplication<Application>().packageName)
        return state?.hostToStateMap?.get(host) ==
            android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_VERIFIED
    }

    private suspend fun syncWithAccessToken(
        accessToken: String,
        accountId: String,
        selectedMediaFileIds: Set<Long>,
    ) =
        TraktHistorySync(
            database,
            onProgress = { processed, total, title ->
                _processed.value = processed
                _total.value = total
                _currentTitle.value = title
            },
        ).sync(BuildConfig.TRAKT_CLIENT_ID, accessToken, accountId, selectedMediaFileIds)

    private fun callbackSetupMessage(): String =
        "Trakt connection needs a verified HTTPS callback. Configure traktRedirectUri for this build and host " +
            "assetlinks.json for com.thepsychof.esper; Esper will not use an unverified redirect."
}
