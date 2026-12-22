package com.thepsychof.esper.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** One viewing in the neutral shape every provider receives. */
data class SyncItem(
    val eventId: String,
    val title: String,
    val tmdbId: Int?,
    val imdbId: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val watchedAtMs: Long,
) {
    val isEpisode: Boolean get() = seasonNumber != null && episodeNumber != null
}

sealed interface ItemResult {
    data object Synced : ItemResult
    data object AlreadyThere : ItemResult
    data class Rejected(val reason: String) : ItemResult
    data class RetryLater(val afterMs: Long, val reason: String) : ItemResult
}

/** The account was never connected or the service rejected the credentials. */
class ProviderAuthException(val providerName: String, message: String) : IllegalStateException(message)

/** Everything a service needs to implement to join Esper's sync. Add a provider = add a class. */
interface SyncProvider {
    val id: String
    val name: String
    val maxBatch: Int
    val minIntervalMs: Long
    val operationPrefix: String get() = "$id-history"

    /** Null when not connected. */
    suspend fun accountId(): String?

    /** Must return exactly one result per item, in the same order. */
    suspend fun push(items: List<SyncItem>): List<ItemResult>

    /** Which rating kinds this service can store. Unsupported kinds are skipped, not failed. */
    fun supportsRating(kind: RatingKind): Boolean = false

    /** One result per item, same order. A rating of 0 means "remove my rating". */
    suspend fun pushRatings(items: List<RatingItem>): List<ItemResult> =
        items.map { ItemResult.Rejected("$name does not support ratings.") }
}

object SyncKeys {
    fun accountId(providerId: String) = "sync.$providerId.account_id"
    fun username(providerId: String) = "sync.$providerId.username"
    fun enabled(providerId: String) = "sync.$providerId.enabled"
    fun lastSync(providerId: String, accountId: String) = "sync.$providerId.last_sync.$accountId"
}

/** Reads the per-viewing, per-provider flags. */
object ProviderFlags {
    fun byEvent(records: List<SyncRecord>, operation: String): Map<String, SyncRecord> =
        records
            .filter { it.entityType == TraktHistorySync.WATCH_EVENT_ENTITY && it.operation == operation }
            .associateBy { it.entityId }
}

internal object SyncItemBuilder {
    suspend fun build(database: EsperDatabase, events: List<WatchEvent>): List<SyncItem> {
        val moviesByFile = database.movieDao().getAll().associateBy { it.mediaFileId }
        val episodesByFile = database.episodeDao().getAll().associateBy { it.mediaFileId }
        val showsById = database.tvShowDao().getAll().associateBy { it.id }
        val seasonsById = database.seasonDao().getAll().associateBy { it.id }
        val now = System.currentTimeMillis()

        return events.mapNotNull { event ->
            val watchedAt = event.watchedAtUtcMs?.takeIf { it in 1..now } ?: return@mapNotNull null
            val episode = episodesByFile[event.mediaFileId]
            if (episode != null) {
                val show = showsById[episode.tvShowId] ?: return@mapNotNull null
                val tmdb = show.tmdbId?.takeIf { it > 0 } ?: return@mapNotNull null
                val season = episode.seasonId?.let { seasonsById[it]?.seasonNumber }
                    ?.takeIf { it >= 0 } ?: return@mapNotNull null
                val number = event.episodeNumberOr(episode.episodeNumber)
                if (number <= 0) return@mapNotNull null
                SyncItem(event.eventId, show.title, tmdb, null, season, number, watchedAt)
            } else {
                val movie = moviesByFile[event.mediaFileId] ?: return@mapNotNull null
                val ids = movie.traktIdentifiers()
                if (ids.tmdbId == null && ids.imdbId == null) return@mapNotNull null
                SyncItem(event.eventId, movie.title, ids.tmdbId, ids.imdbId, null, null, watchedAt)
            }
        }
    }
}

data class ProviderSyncSummary(
    val providerName: String,
    val synced: Int,
    val alreadyThere: Int,
    val skipped: Int,
    val failed: Int,
    val firstError: String?,
    val failedEventIds: Set<String>,
    val stoppedReason: String?,
) {
    fun describe(): String = buildString {
        append("$providerName · $synced sent · $alreadyThere already there · $skipped unavailable · $failed failed.")
        if (stoppedReason != null) append(" Stopped: $stoppedReason")
        else if (firstError != null) append(" $firstError")
    }
}

/** Pushes selected viewings to ONE provider. Providers never share state or each other's failures. */
class ProviderSyncEngine(
    private val database: EsperDatabase,
    private val onProgress: suspend (processed: Int, total: Int, title: String?) -> Unit = { _, _, _ -> },
) {
    suspend fun sync(provider: SyncProvider, eventIds: Set<String>): ProviderSyncSummary =
        mutexes.getOrPut(provider.id) { Mutex() }.withLock { syncLocked(provider, eventIds) }

    private suspend fun syncLocked(provider: SyncProvider, eventIds: Set<String>): ProviderSyncSummary {
        require(eventIds.isNotEmpty()) { "Select at least one viewing to sync." }
        val accountId = provider.accountId()
            ?: throw ProviderAuthException(provider.name, "Connect ${provider.name} before syncing.")
        val operation = "${provider.operationPrefix}:$accountId"
        val records = database.syncRecordDao()

        val events = database.watchEventDao().getAll().filter { it.eventId in eventIds }
        val items = SyncItemBuilder.build(database, events)
        val skipped = eventIds.size - items.size
        val previous = records.getForOperation(TraktHistorySync.WATCH_EVENT_ENTITY, operation)
            .associateBy { it.entityId }
        val todo = items.filter { previous[it.eventId]?.state != "succeeded" }
        val alreadyBefore = items.size - todo.size

        var synced = 0
        var already = alreadyBefore
        var failed = 0
        var firstError: String? = null
        var stopped: String? = null
        val failedIds = mutableSetOf<String>()
        var processed = skipped + alreadyBefore
        onProgress(processed, eventIds.size, null)

        val chunks = todo.chunked(provider.maxBatch)
        for ((index, chunk) in chunks.withIndex()) {
            onProgress(processed, eventIds.size, chunk.first().title)
            chunk.forEach { save(operation, it.eventId, "pending", null, null, false) }

            val results: List<ItemResult> = try {
                provider.push(chunk).also {
                    check(it.size == chunk.size) { "${provider.name} returned an incomplete result." }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: ProviderAuthException) {
                throw error
            } catch (error: Exception) {
                val reason = error.message?.take(200) ?: "Network request failed."
                if (error is IOException) stopped = reason
                chunk.map { ItemResult.Rejected(reason) }
            }

            val now = System.currentTimeMillis()
            chunk.zip(results).forEach { (item, result) ->
                when (result) {
                    ItemResult.Synced -> {
                        synced++
                        save(operation, item.eventId, "succeeded", null, null, false)
                    }
                    ItemResult.AlreadyThere -> {
                        already++
                        save(operation, item.eventId, "succeeded", null, null, false)
                    }
                    is ItemResult.Rejected -> {
                        failed++
                        failedIds += item.eventId
                        if (firstError == null) firstError = result.reason
                        save(operation, item.eventId, "failed", result.reason, null, true)
                    }
                    is ItemResult.RetryLater -> {
                        stopped = result.reason
                        save(operation, item.eventId, "pending", result.reason, now + result.afterMs, false)
                    }
                }
            }
            processed += chunk.size
            onProgress(processed, eventIds.size, null)
            if (stopped != null) break
            if (index < chunks.lastIndex) delay(provider.minIntervalMs)
        }

        val completedAt = System.currentTimeMillis()
        database.preferenceDao().upsert(
            Preference(SyncKeys.lastSync(provider.id, accountId), completedAt.toString(), completedAt),
        )
        return ProviderSyncSummary(
            provider.name, synced, already, skipped, failed, firstError, failedIds, stopped,
        )
    }

    private suspend fun save(
        operation: String,
        eventId: String,
        state: String,
        error: String?,
        retryAt: Long?,
        bumpAttempt: Boolean,
    ) {
        val dao = database.syncRecordDao()
        val previous = dao.find(TraktHistorySync.WATCH_EVENT_ENTITY, eventId, operation)
        val now = System.currentTimeMillis()
        dao.upsert(
            SyncRecord(
                id = previous?.id ?: 0,
                entityType = TraktHistorySync.WATCH_EVENT_ENTITY,
                entityId = eventId,
                operation = operation,
                state = state,
                createdAt = previous?.createdAt ?: now,
                completedAt = if (state == "succeeded") now else null,
                lastError = error,
                attempts = (previous?.attempts ?: 0) + if (bumpAttempt) 1 else 0,
                nextRetryAt = retryAt,
            ),
        )
    }

    private companion object {
        val mutexes = ConcurrentHashMap<String, Mutex>()
    }
}