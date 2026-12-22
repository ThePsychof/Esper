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
import com.thepsychof.esper.data.TraktAuthorizationGate
import com.thepsychof.esper.data.TraktOAuthException
import com.thepsychof.esper.data.TraktSyncOverview
import com.thepsychof.esper.data.TraktSyncRepository
import com.thepsychof.esper.data.TraktRatingSync
import com.thepsychof.esper.data.MultiProviderSync
import com.thepsychof.esper.data.ProviderOutcome
import com.thepsychof.esper.data.ProviderRatingSync
import com.thepsychof.esper.data.SyncProviders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.atomic.AtomicReference

class SyncViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val settings = IntegrationSettingsRepository(database)
    private val oauth = TraktOAuth(settings, BuildConfig.TRAKT_CLIENT_ID, BuildConfig.TRAKT_REDIRECT_URI)
    private val traktSyncRepository = TraktSyncRepository(database)
    private val providers = SyncProviders(database)
    val overview = traktSyncRepository.observeWatchEvents().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TraktSyncOverview(emptyList(), null),
    )
    private val _selectedEventIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedEventIds = _selectedEventIds.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()
    private val _username = MutableStateFlow<String?>(null)
    val username = _username.asStateFlow()
    private val _connecting = MutableStateFlow(false)
    val connecting = _connecting.asStateFlow()
    private val _syncing = MutableStateFlow(false)
    val syncing = _syncing.asStateFlow()
    private val _deletingEventId = MutableStateFlow<String?>(null)
    val deletingEventId = _deletingEventId.asStateFlow()
    private val _bulkDeleting = MutableStateFlow(false)
    val bulkDeleting = _bulkDeleting.asStateFlow()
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
    private val _handledAuthorizationCallback = MutableStateFlow<String?>(null)
    val handledAuthorizationCallback = _handledAuthorizationCallback.asStateFlow()

    private val callbackMutex = Mutex()
    private val authorizationInFlight = TraktAuthorizationGate()
    private val activeCallback = AtomicReference<String?>(null)
    private val syncMutex = Mutex()
    val callbackReady: Boolean get() = oauth.isRedirectConfigured
    val callbackIssue: String?
        get() = when {
            !oauth.isRedirectConfigured -> callbackSetupMessage()
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !isAppLinkVerified() ->
                "If Trakt leaves you in the browser, tap Return to Esper to finish connecting."
            else -> null
        }

    init {
        viewModelScope.launch {
            overview.collect { current ->
                val selectableIds = current.events
                    .filter { it.state.canSelectForSync }
                    .mapTo(hashSetOf()) { it.event.eventId }
                _selectedEventIds.update { selected -> selected intersect selectableIds }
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
        viewModelScope.launch {
            try {
                val pendingCallback = settings.getPending(IntegrationSettingsRepository.TRAKT_PENDING_CALLBACK)
                if (!pendingCallback.isNullOrBlank()) {
                    handleAuthorizationCallback(Uri.parse(pendingCallback))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _error.value = error.message ?: "Could not resume the Trakt sign-in."
            }
        }
    }

    fun setEventSelected(eventId: String, selected: Boolean) {
        if (_bulkDeleting.value) return
        val item = overview.value.events.firstOrNull { it.event.eventId == eventId }
            ?: return
        if (!item.state.canSelectForSync) return
        _selectedEventIds.update { current ->
            if (selected) current + eventId else current - eventId
        }
    }

    fun selectAllEvents(selected: Boolean) {
        if (_bulkDeleting.value) return
        val selectableIds = overview.value.events
            .filter { it.state.canSelectForSync }
            .mapTo(hashSetOf()) { it.event.eventId }
        _selectedEventIds.value = if (selected) selectableIds else emptySet()
    }

    fun updateWatchEventTimestamp(eventId: String, watchedAtUtcMs: Long) = viewModelScope.launch {
        _error.value = null
        _message.value = null
        if (watchedAtUtcMs !in 1..System.currentTimeMillis()) {
            _error.value = "Choose a watch date and time that is not in the future."
            return@launch
        }
        try {
            val event = database.watchEventDao().find(eventId)
                ?: run {
                    _error.value = "This watch event is no longer available."
                    return@launch
                }
            database.watchEventDao().updateTimestamp(event.eventId, watchedAtUtcMs)
            _message.value = "Watch time updated."
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not update this watch time."
        }
    }

    fun deleteWatchEvent(eventId: String) = viewModelScope.launch {
        _error.value = null
        _message.value = null
        if (!syncMutex.tryLock()) {
            _error.value = "Wait for the current synchronization or deletion to finish before deleting a viewing."
            return@launch
        }
        _deletingEventId.value = eventId
        try {
            if (!traktSyncRepository.deleteWatchEvent(eventId)) {
                _error.value = "This viewing is no longer available."
                return@launch
            }
            _selectedEventIds.update { it - eventId }
            _message.value = "Viewing removed from local history."
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not delete this viewing."
        } finally {
            _deletingEventId.value = null
            syncMutex.unlock()
        }
    }

    fun deleteSelectedWatchEvents(eventIds: Set<String>) = viewModelScope.launch {
        _error.value = null
        _message.value = null
        if (eventIds.isEmpty()) return@launch
        if (!syncMutex.tryLock()) {
            _error.value = if (_bulkDeleting.value) {
                "A bulk deletion is already in progress."
            } else {
                "Wait for synchronization to finish before deleting selected viewings."
            }
            return@launch
        }
        _bulkDeleting.value = true
        try {
            val result = performBulkWatchEventDeletion(eventIds) { eventId ->
                traktSyncRepository.deleteWatchEvent(eventId)
            }
            _selectedEventIds.update { retainUndeletedSelection(it, result) }
            if (result.deletedEventIds.isNotEmpty()) {
                val count = result.deletedEventIds.size
                _message.value = "$count viewing${if (count == 1) "" else "s"} removed from local history."
            }
            val failedCount = result.missingEventIds.size + result.failedEvents.size
            if (failedCount > 0) {
                val details = result.failedEvents.values.firstOrNull()
                _error.value = buildString {
                    append("$failedCount selected viewing${if (failedCount == 1) "" else "s"} could not be deleted.")
                    details?.let { append(" $it") }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not delete the selected viewings."
        } finally {
            _bulkDeleting.value = false
            syncMutex.unlock()
        }
    }

    fun connect() {
        if (!authorizationInFlight.tryBegin()) return
        _connecting.value = true
        _error.value = null
        _message.value = null
        viewModelScope.launch {
            var waitingForCallback = false
            try {
                if (!oauth.isRedirectConfigured) {
                    _error.value = callbackSetupMessage()
                    return@launch
                }
                val authorizationUri = oauth.authorizationUri()
                val intent = Intent(Intent.ACTION_VIEW, authorizationUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                getApplication<Application>().startActivity(intent)
                waitingForCallback = true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _error.value = error.message ?: "Could not open Trakt authentication."
            } finally {
                if (!waitingForCallback) {
                    _connecting.value = false
                    authorizationInFlight.finish()
                }
            }
        }
    }

    /** Call when the user returns to the Sync screen without completing OAuth. */
    fun resetConnecting() {
        if (_connecting.value && !callbackMutex.isLocked) {
            _connecting.value = false
            authorizationInFlight.finish()
        }
    }

    fun handleAuthorizationCallback(callback: Uri) {
        val callbackValue = callback.toString()
        if (activeCallback.get() == callbackValue ||
            _handledAuthorizationCallback.value == callbackValue
        ) {
            return
        }
        if (!callbackMutex.tryLock()) {
            if (activeCallback.get() != callbackValue) {
                _error.value = "Another Trakt sign-in response is still being processed. Start again after it finishes."
                _handledAuthorizationCallback.value = callbackValue
            }
            return
        }
        activeCallback.set(callbackValue)
        _handledAuthorizationCallback.value = null
        authorizationInFlight.tryBegin()
        _connecting.value = true
        _error.value = null
        _message.value = null
        viewModelScope.launch {
            var completed = false
            var callbackPersisted = false
            try {
                settings.setPending(IntegrationSettingsRepository.TRAKT_PENDING_CALLBACK, callbackValue)
                callbackPersisted = true
                val account = oauth.completeAuthorization(callback)
                _message.value = "Connected to Trakt as @${account.username}."
                completed = true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _error.value = error.message ?: "Trakt authentication failed."
                completed = true
            } finally {
                if (completed && callbackPersisted) {
                    try {
                        settings.setPending(IntegrationSettingsRepository.TRAKT_PENDING_CALLBACK, "")
                    } catch (error: Exception) {
                        _error.value = "Trakt sign-in finished, but its pending callback could not be cleared."
                        android.util.Log.e(TAG, "Could not clear the completed Trakt callback.", error)
                    }
                }
                _connecting.value = false
                authorizationInFlight.finish()
                activeCallback.set(null)
                if (completed) _handledAuthorizationCallback.value = callbackValue
                callbackMutex.unlock()
            }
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

    fun syncSelectedEvents() = viewModelScope.launch {
        if (!syncMutex.tryLock()) return@launch
        val selected = _selectedEventIds.value
        if (selected.isEmpty()) {
            _error.value = "Select at least one eligible watch event to sync."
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
            val enabled = providers.enabled()
            if (enabled.isEmpty()) {
                _error.value = "Turn on and connect a sync provider in Settings first."
                return@launch
            }
            val outcomes = MultiProviderSync(database) { processed, total, title ->
                _processed.value = processed
                _total.value = total
                _currentTitle.value = title
            }.sync(enabled, selected)

            val failedIds = outcomes.flatMap { outcome ->
                when (outcome) {
                    is ProviderOutcome.Done -> outcome.summary.failedEventIds
                    is ProviderOutcome.Failed -> selected
                }
            }.toSet()
            _selectedEventIds.update { it intersect failedIds }

            val ratingNote = ProviderRatingSync.pushAll(
                getApplication(),
                database,
                providers,
                enabled,
                TraktRatingSync.keysForEvents(database, selected),
            )

            val done = outcomes.filterIsInstance<ProviderOutcome.Done>()
            val failed = outcomes.filterIsInstance<ProviderOutcome.Failed>()
            _message.value = buildString {
                append(done.joinToString("\n") { it.summary.describe() })
                ratingNote?.let {
                    if (isNotEmpty()) append("\n")
                    append("Ratings · $it")
                }
            }.ifBlank { null }
            _error.value = failed.joinToString("\n") { "${it.providerName} · ${it.message}" }.ifBlank { null }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Synchronization failed. Try again."
        } finally {
            _syncing.value = false
            _currentTitle.value = null
            syncMutex.unlock()
        }
    }

    @Suppress("unused")
    private fun syncSelectedToTraktOnly() = viewModelScope.launch {
        if (!syncMutex.tryLock()) return@launch
        val selected = _selectedEventIds.value
        if (selected.isEmpty()) {
            _error.value = "Select at least one eligible watch event to sync."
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
            _selectedEventIds.update { it intersect result.failedEventIds }
            val ratingResult = try {
                TraktRatingSync.push(
                    getApplication(),
                    database,
                    BuildConfig.TRAKT_CLIENT_ID,
                    oauth.validAccessToken() ?: accessToken,
                    TraktRatingSync.keysForEvents(database, selected),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                null
            }
            _message.value = buildString {
                append(
                    "${result.added} added · ${result.updated} updated · " +
                        "${result.existing} already on Trakt · ${result.skipped} unavailable · " +
                        "${result.failed} failed.",
                )
                result.firstError?.let { append(" $it") }
                ratingResult?.describe()?.let { append(" $it.") }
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
        selectedEventIds: Set<String>,
    ) =
        TraktHistorySync(
            database,
            onProgress = { processed, total, title ->
                _processed.value = processed
                _total.value = total
                _currentTitle.value = title
            },
        ).sync(BuildConfig.TRAKT_CLIENT_ID, accessToken, accountId, selectedEventIds)

    private fun callbackSetupMessage(): String =
        "Trakt connection needs a valid HTTPS callback URL. Configure traktRedirectUri for this build."

    private companion object {
        const val TAG = "TraktOAuth"
    }
}
