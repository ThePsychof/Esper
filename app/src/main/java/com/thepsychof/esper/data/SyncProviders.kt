package com.thepsychof.esper.data

import com.thepsychof.esper.BuildConfig
import kotlinx.coroutines.flow.first

class SyncProviders(private val database: EsperDatabase) {
    val settings = IntegrationSettingsRepository(database)
    val traktOAuth = TraktOAuth(settings, BuildConfig.TRAKT_CLIENT_ID, BuildConfig.TRAKT_REDIRECT_URI)
    val trakt = TraktProvider(database, settings, traktOAuth)
    val flickList = FlickListProvider(database, settings)
    val simkl = SimklProvider(database, settings, BuildConfig.TRAKT_REDIRECT_URI)

    val all: List<SyncProvider> = listOf(trakt, flickList, simkl)

    fun byId(id: String): SyncProvider? = all.firstOrNull { it.id == id }

    /** Providers switched on in Settings and connected, in the order above. */
    suspend fun enabled(): List<SyncProvider> {
        val ids = AggregateSyncRules.enabled(database.preferenceDao().observeAll().first())
            .map { it.info.id }
            .toSet()
        return all.filter { it.id in ids }
    }
}