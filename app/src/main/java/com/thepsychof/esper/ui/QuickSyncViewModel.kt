package com.thepsychof.esper.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.BuildConfig
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.MultiProviderSync
import com.thepsychof.esper.data.ProviderRatingSync
import com.thepsychof.esper.data.SyncProviders
import com.thepsychof.esper.data.TraktEventSyncState
import com.thepsychof.esper.data.TraktRatingSync
import com.thepsychof.esper.data.TraktSyncRepository
import com.thepsychof.esper.data.describe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** "Sync" shortcut: sends only the given title's pending viewings to every enabled provider. */
class QuickSyncViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val providers = SyncProviders(database)
    private val running = AtomicBoolean(false)

    fun syncFiles(fileIds: Set<Long>, includeShows: Boolean) {
        if (fileIds.isEmpty() || !running.compareAndSet(false, true)) return
        viewModelScope.launch {
            val message = try {
                runSync(fileIds, includeShows)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                error.message ?: "Sync failed."
            } finally {
                running.set(false)
            }
            Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun runSync(fileIds: Set<Long>, includeShows: Boolean): String {
        val enabled = providers.enabled()
        if (enabled.isEmpty()) return "Turn on and connect a sync provider in Settings first."

        val overview = TraktSyncRepository(database).observeWatchEvents().first()
        val eventIds = overview.events
            .filter {
                it.event.mediaFileId in fileIds &&
                    (it.state == TraktEventSyncState.PENDING || it.state == TraktEventSyncState.FAILED)
            }
            .mapTo(hashSetOf()) { it.event.eventId }

        val outcomes = if (eventIds.isNotEmpty()) {
            MultiProviderSync(database).sync(enabled, eventIds)
        } else {
            emptyList()
        }

        val ratingNote = ProviderRatingSync.pushAll(
            getApplication(),
            database,
            providers,
            enabled,
            TraktRatingSync.keysForFiles(database, fileIds, includeShows),
        )

        val lines = buildList {
            if (outcomes.isNotEmpty()) add(outcomes.describe())
            ratingNote?.let { add("Ratings · $it") }
        }
        return if (lines.isEmpty()) "Nothing new to sync." else lines.joinToString("\n")
    }
}