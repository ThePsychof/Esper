package com.thepsychof.esper.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.BuildConfig
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.IntegrationSettingsRepository
import com.thepsychof.esper.data.TraktApiUnauthorizedException
import com.thepsychof.esper.data.TraktEventSyncState
import com.thepsychof.esper.data.TraktHistorySync
import com.thepsychof.esper.data.TraktOAuth
import com.thepsychof.esper.data.TraktRatingSync
import com.thepsychof.esper.data.TraktSyncRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** "Sync to Trakt" shortcut: syncs only the given title's pending viewings and its rating. */
class QuickSyncViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val settings = IntegrationSettingsRepository(database)
    private val oauth = TraktOAuth(settings, BuildConfig.TRAKT_CLIENT_ID, BuildConfig.TRAKT_REDIRECT_URI)
    private val running = AtomicBoolean(false)

    fun syncFiles(fileIds: Set<Long>, includeShows: Boolean) {
        if (fileIds.isEmpty() || !running.compareAndSet(false, true)) return
        viewModelScope.launch {
            val message = try {
                runSync(fileIds, includeShows)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                error.message ?: "Trakt sync failed."
            } finally {
                running.set(false)
            }
            Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun runSync(fileIds: Set<Long>, includeShows: Boolean): String {
        val clientId = BuildConfig.TRAKT_CLIENT_ID
        val firstToken = oauth.validAccessToken()?.takeIf { it.isNotBlank() }
            ?: return "Connect Trakt on the Sync page first."
        var token: String = firstToken
        val accountId = settings.traktAccountId() ?: oauth.account(token)?.let { account ->
            settings.setTraktAccount(account.username, account.accountId)
            account.accountId
        } ?: return "Could not verify the connected Trakt account."

        val overview = TraktSyncRepository(database).observeWatchEvents().first()
        val eventIds = overview.events
            .filter {
                it.event.mediaFileId in fileIds &&
                    (it.state == TraktEventSyncState.PENDING || it.state == TraktEventSyncState.FAILED)
            }
            .mapTo(hashSetOf()) { it.event.eventId }

        val history = if (eventIds.isNotEmpty()) {
            try {
                TraktHistorySync(database).sync(clientId, token, accountId, eventIds)
            } catch (_: TraktApiUnauthorizedException) {
                token = oauth.validAccessToken(forceRefresh = true)?.takeIf { it.isNotBlank() }
                    ?: return "Trakt authorization expired. Connect again on the Sync page."
                TraktHistorySync(database).sync(clientId, token, accountId, eventIds)
            }
        } else {
            null
        }

        val ratings = TraktRatingSync.push(
            getApplication(),
            database,
            clientId,
            token,
            TraktRatingSync.keysForFiles(database, fileIds, includeShows),
        )

        val pieces = buildList {
            history?.let {
                val ok = it.added + it.updated + it.existing
                if (ok > 0) add("$ok viewing${if (ok == 1) "" else "s"}")
                if (it.skipped > 0) add("${it.skipped} unavailable")
                if (it.failed > 0) add("${it.failed} failed")
            }
            ratings.describe()?.let(::add)
        }
        if (pieces.isEmpty()) return "Nothing new to sync."
        val error = history?.firstError ?: ratings.firstError
        return "Trakt · " + pieces.joinToString(" · ") + (error?.let { ". $it" } ?: "")
    }
}