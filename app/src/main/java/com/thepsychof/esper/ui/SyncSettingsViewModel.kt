package com.thepsychof.esper.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.BuildConfig
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.FlickListDeviceCode
import com.thepsychof.esper.data.FlickListProvider
import com.thepsychof.esper.data.IntegrationSettingsRepository
import com.thepsychof.esper.data.Preference
import com.thepsychof.esper.data.ProviderCatalog
import com.thepsychof.esper.data.SimklProvider
import com.thepsychof.esper.data.SyncKeys
import com.thepsychof.esper.data.TraktOAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/** True when this callback answers a Simkl sign-in that Esper started. */
suspend fun isproviderCallback(context: Context, uri: Uri): Boolean {
    val database = DatabaseProvider.get(context)
    return SimklProvider(
        database,
        IntegrationSettingsRepository(database),
        BuildConfig.TRAKT_REDIRECT_URI,
    ).ownsCallback(uri)
}

data class ProviderRow(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val connected: Boolean,
    val username: String?,
)

class SyncSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val settings = IntegrationSettingsRepository(database)
    private val flickList = FlickListProvider(database, settings)
    private val simkl = SimklProvider(database, settings, BuildConfig.TRAKT_REDIRECT_URI)

    val rows: StateFlow<List<ProviderRow>> = settings.observePreferences().map { prefs ->
        ProviderCatalog.all.map { info ->
            fun value(key: String) = prefs.firstOrNull { it.key == key }?.value
            val isTrakt = info.id == "trakt"
            ProviderRow(
                id = info.id,
                name = info.name,
                enabled = value(SyncKeys.enabled(info.id))?.let { it == "true" } ?: info.enabledByDefault,
                connected = if (isTrakt) {
                    settings.secretIsConfigured(IntegrationSettingsRepository.TRAKT_ACCESS_TOKEN)
                } else {
                    !value(SyncKeys.accountId(info.id)).isNullOrBlank()
                },
                username = if (isTrakt) {
                    value(IntegrationSettingsRepository.TRAKT_USERNAME)
                } else {
                    value(SyncKeys.username(info.id))
                }?.takeIf { it.isNotBlank() },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _flickListCode = MutableStateFlow<FlickListDeviceCode?>(null)
    val flickListCode = _flickListCode.asStateFlow()
    private val _busy = MutableStateFlow<String?>(null)
    val busy = _busy.asStateFlow()
    private val _openUri = MutableStateFlow<Uri?>(null)
    val openUri = _openUri.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private var signInJob: Job? = null
    private val oauth = TraktOAuth(settings, BuildConfig.TRAKT_CLIENT_ID, BuildConfig.TRAKT_REDIRECT_URI)
    private val traktMutex = Mutex()
    private val handledCallbacks = HashSet<String>()

    init {
        viewModelScope.launch {
            try {
                val pending = settings.getPending(IntegrationSettingsRepository.TRAKT_PENDING_CALLBACK)
                if (!pending.isNullOrBlank() && handledCallbacks.add(pending)) {
                    finishTrakt(Uri.parse(pending))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _error.value = error.message ?: "Could not resume the Trakt sign-in."
            }
        }
    }

    fun connectTrakt() = viewModelScope.launch {
        clearNotices()
        try {
            if (!oauth.isRedirectConfigured) {
                _error.value = "Trakt connection needs a valid HTTPS callback URL. Configure traktRedirectUri for this build."
                return@launch
            }
            _openUri.value = oauth.authorizationUri()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not open Trakt authentication."
        }
    }

    private suspend fun finishTrakt(callback: Uri) {
        if (!traktMutex.tryLock()) return
        _busy.value = "trakt"
        var persisted = false
        try {
            settings.setPending(IntegrationSettingsRepository.TRAKT_PENDING_CALLBACK, callback.toString())
            persisted = true
            val account = oauth.completeAuthorization(callback)
            database.preferenceDao().upsert(
                Preference(SyncKeys.enabled("trakt"), "true", System.currentTimeMillis()),
            )
            _message.value = "Connected to Trakt as @${account.username}."
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Trakt authentication failed."
        } finally {
            if (persisted) {
                runCatching {
                    settings.setPending(IntegrationSettingsRepository.TRAKT_PENDING_CALLBACK, "")
                }
            }
            _busy.value = null
            traktMutex.unlock()
        }
    }

    private fun clearNotices() {
        _message.value = null
        _error.value = null
    }

    fun setEnabled(id: String, enabled: Boolean) = viewModelScope.launch {
        database.preferenceDao().upsert(
            Preference(SyncKeys.enabled(id), enabled.toString(), System.currentTimeMillis()),
        )
    }

    fun connectFlickList() {
        if (signInJob?.isActive == true) return
        clearNotices()
        signInJob = viewModelScope.launch {
            _busy.value = "flicklist"
            try {
                val code = flickList.beginSignIn()
                _flickListCode.value = code
                val user = flickList.awaitSignIn(code)
                _message.value = "FlickList connected as $user."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _error.value = error.message ?: "Could not connect FlickList."
            } finally {
                _flickListCode.value = null
                _busy.value = null
            }
        }
    }

    fun cancelFlickList() {
        signInJob?.cancel()
    }

    fun connectSimkl() = viewModelScope.launch {
        clearNotices()
        try {
            _openUri.value = simkl.authorizationUri()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not start the Simkl sign-in."
        }
    }

    fun consumeOpenUri() {
        _openUri.value = null
    }

    fun handleProviderCallback(uri: Uri) = viewModelScope.launch {
        if (!handledCallbacks.add(uri.toString())) return@launch
        clearNotices()
        if (!simkl.ownsCallback(uri)) {
            finishTrakt(uri)
            return@launch
        }
        _busy.value = "simkl"
        try {
            val user = simkl.completeAuthorization(uri)
            _message.value = "Simkl connected as $user."
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not finish the Simkl sign-in."
        } finally {
            _busy.value = null
        }
    }

    fun disconnect(id: String) = viewModelScope.launch {
        clearNotices()
        try {
            when (id) {
                "trakt" -> oauth.disconnect()
                "flicklist" -> flickList.disconnect()
                "simkl" -> simkl.disconnect()
            }
            _message.value = "Disconnected. Your sync flags are kept."
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not disconnect."
        }
    }
}