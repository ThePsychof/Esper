package com.thepsychof.esper.data

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow

class IntegrationSettingsRepository(private val database: EsperDatabase) {
    private val secretStore = SecretStore()

    suspend fun getSecret(key: String): String? =
        database.preferenceDao().get(key)?.value?.let { encrypted ->
            withContext(Dispatchers.IO) { secretStore.decrypt(encrypted) }
        }

    suspend fun setSecret(key: String, value: String) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            database.preferenceDao().delete(key)
            return
        }
        val encrypted = withContext(Dispatchers.IO) { secretStore.encrypt(trimmed) }
        database.preferenceDao().upsert(
            Preference(key = key, value = encrypted, updatedAt = System.currentTimeMillis()),
        )
    }

    suspend fun secretIsConfigured(key: String): Boolean = !getSecret(key).isNullOrBlank()

    // Short-lived OAuth handshake values. PKCE protects them, so they skip the Keystore.
    suspend fun setPending(key: String, value: String) {
        if (value.isBlank()) {
            database.preferenceDao().delete(key)
            return
        }
        database.preferenceDao().upsert(
            Preference(key = key, value = value, updatedAt = System.currentTimeMillis()),
        )
    }

    suspend fun getPending(key: String): String? =
        database.preferenceDao().get(key)?.value?.takeIf { it.isNotBlank() }

    suspend fun saveTraktTokens(accessToken: String, refreshToken: String, expiresAt: Long) {
        require(accessToken.isNotBlank() && refreshToken.isNotBlank())
        val encrypted = withContext(Dispatchers.IO) {
            encryptSecrets(mapOf(TRAKT_ACCESS_TOKEN to accessToken, TRAKT_REFRESH_TOKEN to refreshToken))
        }
        val now = System.currentTimeMillis()
        database.withTransaction {
            encrypted.forEach { (key, value) ->
                database.preferenceDao().upsert(Preference(key, value, now))
            }
            database.preferenceDao().upsert(Preference(TRAKT_TOKEN_EXPIRY, expiresAt.toString(), now))
        }
    }

    suspend fun saveTraktConnection(
        accessToken: String,
        refreshToken: String,
        expiresAt: Long,
        username: String,
        accountId: String,
    ) {
        require(accessToken.isNotBlank() && refreshToken.isNotBlank())
        require(username.isNotBlank() && accountId.isNotBlank())
        val encrypted = withContext(Dispatchers.IO) {
            encryptSecrets(mapOf(TRAKT_ACCESS_TOKEN to accessToken, TRAKT_REFRESH_TOKEN to refreshToken))
        }
        val now = System.currentTimeMillis()
        database.withTransaction {
            encrypted.forEach { (key, value) ->
                database.preferenceDao().upsert(Preference(key, value, now))
            }
            database.preferenceDao().upsert(Preference(TRAKT_TOKEN_EXPIRY, expiresAt.toString(), now))
            database.preferenceDao().upsert(Preference(TRAKT_USERNAME, username, now))
            database.preferenceDao().upsert(Preference(TRAKT_ACCOUNT_ID, accountId, now))
            database.preferenceDao().delete(TRAKT_PENDING_CALLBACK)
        }
    }

    suspend fun clearTraktCredentials() {
        database.withTransaction {
            val dao = database.preferenceDao()
            for (key in listOf(
                TRAKT_ACCESS_TOKEN,
                TRAKT_REFRESH_TOKEN,
                TRAKT_TOKEN_EXPIRY,
                TRAKT_USERNAME,
                TRAKT_ACCOUNT_ID,
                TRAKT_PENDING_AUTH,
                TRAKT_PENDING_CALLBACK,
                LEGACY_TRAKT_CLIENT_ID,
            )) {
                dao.delete(key)
            }
        }
    }

    suspend fun traktTokenExpiry(): Long? =
        database.preferenceDao().get(TRAKT_TOKEN_EXPIRY)?.value?.toLongOrNull()

    suspend fun removeLegacyTraktClientId() {
        database.preferenceDao().delete(LEGACY_TRAKT_CLIENT_ID)
    }

    suspend fun setTraktAccount(username: String, accountId: String) {
        require(username.isNotBlank() && accountId.isNotBlank())
        val now = System.currentTimeMillis()
        database.withTransaction {
            database.preferenceDao().upsert(Preference(TRAKT_USERNAME, username, now))
            database.preferenceDao().upsert(Preference(TRAKT_ACCOUNT_ID, accountId, now))
        }
    }

    suspend fun traktAccountId(): String? =
        database.preferenceDao().get(TRAKT_ACCOUNT_ID)?.value?.takeIf(String::isNotBlank)

    fun observePreferences(): Flow<List<Preference>> = database.preferenceDao().observeAll()

    private fun encryptSecrets(values: Map<String, String>): Map<String, String> =
        values.mapValues { (_, value) -> secretStore.encrypt(value) }

    companion object {
        const val TRAKT_ACCESS_TOKEN = "secret.trakt.oauth_access_token"
        const val TRAKT_REFRESH_TOKEN = "secret.trakt.oauth_refresh_token"
        const val TRAKT_TOKEN_EXPIRY = "sync.trakt.token_expiry"
        const val TRAKT_USERNAME = "sync.trakt.username"
        const val TRAKT_ACCOUNT_ID = "sync.trakt.account_id"
        const val TRAKT_LAST_SYNC_PREFIX = "sync.trakt.last_sync."
        const val TRAKT_PENDING_AUTH = "secret.trakt.pending_auth"
        const val TRAKT_PENDING_CALLBACK = "secret.trakt.pending_callback"
        const val LEGACY_TRAKT_CLIENT_ID = "secret.trakt.client_id"
    }
}
