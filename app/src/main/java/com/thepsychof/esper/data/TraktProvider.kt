package com.thepsychof.esper.data

import com.thepsychof.esper.BuildConfig

/** Trakt on the shared provider interface. Its flags keep the old "trakt-history-verified" name. */
class TraktProvider(
    private val database: EsperDatabase,
    private val settings: IntegrationSettingsRepository,
    private val oauth: TraktOAuth,
) : SyncProvider {
    override val id = "trakt"
    override val name = "Trakt"
    override val maxBatch = 200
    override val minIntervalMs = 0L
    override val operationPrefix = TraktHistorySync.TRAKT_OPERATION

    override suspend fun accountId(): String? = settings.traktAccountId()

    override suspend fun push(items: List<SyncItem>): List<ItemResult> {
        val clientId = BuildConfig.TRAKT_CLIENT_ID
        var token = accessToken(forceRefresh = false)
        val history = items.map(::toHistoryItem)
        val sync = TraktHistorySync(database)
        return try {
            sync.push(clientId, token, history)
        } catch (_: TraktApiUnauthorizedException) {
            token = accessToken(forceRefresh = true)
            try {
                sync.push(clientId, token, history)
            } catch (_: TraktApiUnauthorizedException) {
                throw ProviderAuthException(name, "Trakt rejected the refreshed login. Reconnect Trakt.")
            }
        }
    }

    private suspend fun accessToken(forceRefresh: Boolean): String =
        try {
            oauth.validAccessToken(forceRefresh)
        } catch (error: TraktOAuthException) {
            throw ProviderAuthException(name, error.message ?: "Reconnect Trakt.")
        } ?: throw ProviderAuthException(name, "Connect Trakt before syncing.")

    private fun toHistoryItem(item: SyncItem) = TraktHistoryItem(
        localId = 0L,
        title = item.title,
        ids = TraktMovieIds(tmdbId = item.tmdbId, imdbId = item.imdbId),
        watchedAt = WatchTimestamp.toTraktUtc(item.watchedAtMs),
        eventId = item.eventId,
        episode = if (item.isEpisode) {
            TraktEpisodeCoordinates(item.seasonNumber!!, item.episodeNumber!!)
        } else {
            null
        },
    )
}