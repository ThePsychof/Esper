package com.thepsychof.esper.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import java.util.concurrent.ConcurrentHashMap

/** Static description of a provider. Adding a provider = one line here + one SyncProvider class. */
data class ProviderInfo(
    val id: String,
    val name: String,
    val operationPrefix: String,
    /** Providers that existed before the Settings switch keep working until the user turns them off. */
    val enabledByDefault: Boolean = false,
)

object ProviderCatalog {
    val all = listOf(
        ProviderInfo("trakt", "Trakt", "trakt-history-verified", enabledByDefault = true), // keeps existing Trakt flags
        ProviderInfo("flicklist", "FlickList", "flicklist-history"),
        ProviderInfo("simkl", "Simkl", "simkl-history"),
    )
    fun find(id: String) = all.firstOrNull { it.id == id }
}

/** An enabled, connected provider and the flag name its rows are stored under. */
data class EnabledProvider(val info: ProviderInfo, val accountId: String) {
    val operation: String get() = "${info.operationPrefix}:$accountId"
}

enum class ViewingSyncState {
    PENDING, PARTIAL, SYNCED, FAILED, NEEDS_IDENTIFICATION, NEEDS_TIMESTAMP;

    val canSelectForSync: Boolean
        get() = this != NEEDS_IDENTIFICATION && this != NEEDS_TIMESTAMP
}

enum class ProviderMark { SYNCED, FAILED, PENDING }

data class ProviderFlag(
    val providerId: String,
    val providerName: String,
    val mark: ProviderMark,
    val error: String?,
)

object AggregateSyncRules {
    /** Providers the user switched on in Settings and connected. Reads only stored preferences. */
    fun enabled(preferences: List<Preference>): List<EnabledProvider> {
        val byKey = preferences.associate { it.key to it.value }
        return ProviderCatalog.all.mapNotNull { info ->
            val switch = byKey[SyncKeys.enabled(info.id)] ?: info.enabledByDefault.toString()
            if (switch != "true") return@mapNotNull null
            val account = byKey[SyncKeys.accountId(info.id)]?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            EnabledProvider(info, account)
        }
    }

    fun flagsFor(eventId: String, enabled: List<EnabledProvider>, records: List<SyncRecord>): List<ProviderFlag> {
        val mine = records.filter {
            it.entityType == TraktHistorySync.WATCH_EVENT_ENTITY && it.entityId == eventId
        }
        return enabled.map { provider ->
            val record = mine.firstOrNull { it.operation == provider.operation }
            ProviderFlag(
                provider.info.id,
                provider.info.name,
                when (record?.state) {
                    "succeeded" -> ProviderMark.SYNCED
                    "failed" -> ProviderMark.FAILED
                    else -> ProviderMark.PENDING
                },
                record?.lastError,
            )
        }
    }

    fun state(flags: List<ProviderFlag>, hasIdentifier: Boolean, hasTimestamp: Boolean): ViewingSyncState {
        if (!hasTimestamp) return ViewingSyncState.NEEDS_TIMESTAMP
        if (!hasIdentifier) return ViewingSyncState.NEEDS_IDENTIFICATION
        if (flags.isEmpty()) return ViewingSyncState.PENDING
        val synced = flags.count { it.mark == ProviderMark.SYNCED }
        return when {
            synced == flags.size -> ViewingSyncState.SYNCED
            flags.any { it.mark == ProviderMark.FAILED } -> ViewingSyncState.FAILED
            synced > 0 -> ViewingSyncState.PARTIAL
            else -> ViewingSyncState.PENDING
        }
    }
}

sealed interface ProviderOutcome {
    val providerName: String

    data class Done(val summary: ProviderSyncSummary) : ProviderOutcome {
        override val providerName: String get() = summary.providerName
    }

    data class Failed(
        override val providerName: String,
        val message: String,
        val needsReconnect: Boolean,
    ) : ProviderOutcome
}

/** Sends the selected viewings to every given provider, each on its own, so one failure never blocks another. */
class MultiProviderSync(
    private val database: EsperDatabase,
    private val onProgress: suspend (processed: Int, total: Int, title: String?) -> Unit = { _, _, _ -> },
) {
    suspend fun sync(providers: List<SyncProvider>, eventIds: Set<String>): List<ProviderOutcome> {
        require(providers.isNotEmpty()) { "Turn on a sync provider in Settings first." }
        val total = eventIds.size * providers.size
        val done = ConcurrentHashMap<String, Int>()
        return supervisorScope {
            providers.map { provider ->
                async {
                    try {
                        val engine = ProviderSyncEngine(database) { processed, _, title ->
                            done[provider.id] = processed
                            onProgress(done.values.sum(), total, title)
                        }
                        ProviderOutcome.Done(engine.sync(provider, eventIds))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: ProviderAuthException) {
                        ProviderOutcome.Failed(provider.name, error.message ?: "Reconnect ${provider.name}.", true)
                    } catch (error: Exception) {
                        ProviderOutcome.Failed(
                            provider.name,
                            error.message?.take(200) ?: "${provider.name} sync failed.",
                            false,
                        )
                    }
                }
            }.awaitAll()
        }
    }
}

fun List<ProviderOutcome>.describe(): String = joinToString("\n") { outcome ->
    when (outcome) {
        is ProviderOutcome.Done -> outcome.summary.describe()
        is ProviderOutcome.Failed -> "${outcome.providerName} · ${outcome.message}"
    }
}