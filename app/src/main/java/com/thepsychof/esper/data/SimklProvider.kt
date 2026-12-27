package com.thepsychof.esper.data

import android.net.Uri
import android.util.Base64
import com.thepsychof.esper.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant

class SimklAuthException(message: String) : IllegalStateException(message)

private class SimklTokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresInSeconds: Long,
    val scope: String,
)

class SimklProvider(
    private val database: EsperDatabase,
    private val settings: IntegrationSettingsRepository,
    private val redirectUri: String,
) : SyncProvider {
    override val id = "simkl"
    override val name = "Simkl"
    override val maxBatch = 100
    override val minIntervalMs = 1_100L // Simkl allows about one write per second

    override suspend fun accountId(): String? =
        database.preferenceDao().get(SyncKeys.accountId(id))?.value?.takeIf(String::isNotBlank)

    // ---------- sign-in (V2: PKCE, refreshable tokens) ----------

    suspend fun authorizationUri(): Uri {
        val verifier = randomString(64)
        val state = randomString(32)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        settings.setPending(
            PENDING_KEY,
            JSONObject().put("verifier", verifier).put("state", state).toString(),
        )
        return Uri.parse("$SITE/oauth2/authorize").buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", "media:read media:write")
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    /** True when this callback answers a Simkl sign-in that Esper started. Used to route callbacks. */
    suspend fun ownsCallback(callback: Uri): Boolean {
        val pending = settings.getPending(PENDING_KEY) ?: return false
        val expected = runCatching { JSONObject(pending).getString("state") }.getOrNull() ?: return false
        return runCatching {
            matchesTraktOAuthState(expected, parseTraktOAuthCallbackParameters(callback.toString()).state)
        }.getOrDefault(false)
    }

    /** Finishes sign-in. Returns the Simkl username. */
    suspend fun completeAuthorization(callback: Uri): String {
        if (!isExpectedTraktCallback(callback.toString(), redirectUri)) {
            throw SimklAuthException("Simkl returned to an unexpected callback URL.")
        }
        val pending = settings.getPending(PENDING_KEY)
            ?: throw SimklAuthException("This Simkl sign-in request expired. Start again.")
        val expected = JSONObject(pending)
        try {
            val params = parseTraktOAuthCallbackParameters(callback.toString())
            if (!matchesTraktOAuthState(expected.getString("state"), params.state)) {
                throw SimklAuthException("Simkl sign-in could not be verified. Start again.")
            }
            // The fallback page may drop `iss`; when it is present it must be Simkl.
            val issuer = callback.getQueryParameter("iss")
            if (issuer != null && issuer != ISSUER) {
                throw SimklAuthException("The sign-in response did not come from Simkl.")
            }
            params.error.firstOrNull()?.let {
                throw SimklAuthException(
                    if (it == "access_denied") "Simkl access was not approved." else "Simkl sign-in was not completed.",
                )
            }
            if (params.code.size != 1 || params.code.single().isBlank()) {
                throw SimklAuthException("Simkl did not return an authorization code.")
            }
            val response = request(
                "POST",
                "$API/oauth2/token",
                formBody(
                    "grant_type" to "authorization_code",
                    "client_id" to CLIENT_ID,
                    "code" to params.code.single(),
                    "redirect_uri" to redirectUri,
                    "code_verifier" to expected.getString("verifier"),
                ),
                FORM,
                null,
            )
            if (response.status !in 200..299) {
                throw SimklAuthException("Simkl sign-in failed (HTTP ${response.status}). Start again.")
            }
            val tokens = parseTokens(response.body)
            if ("media:write" !in tokens.scope.split(' ')) {
                throw SimklAuthException("Simkl did not allow Esper to add history. Try connecting again.")
            }
            val (accountId, username) = loadAccount(tokens.accessToken)
            saveTokens(tokens)
            if (settings.getSecret(ACCESS_KEY).isNullOrBlank()) {
                throw SimklAuthException(
                    "This phone's secure storage could not keep the Simkl login. Restart the phone and try again.",
                )
            }
            val now = System.currentTimeMillis()
            val dao = database.preferenceDao()
            dao.upsert(Preference(SyncKeys.accountId(id), accountId, now))
            dao.upsert(Preference(SyncKeys.username(id), username, now))
            dao.upsert(Preference(SyncKeys.enabled(id), "true", now))
            return username
        } finally {
            settings.setPending(PENDING_KEY, "")
        }
    }

    /** Keeps every per-viewing flag. Reconnecting the same account continues where it stopped. */
    suspend fun disconnect() {
        val dao = database.preferenceDao()
        settings.setSecret(ACCESS_KEY, "")
        settings.setSecret(REFRESH_KEY, "")
        dao.delete(EXPIRY_KEY)
        dao.delete(SyncKeys.accountId(id))
        dao.delete(SyncKeys.username(id))
        dao.upsert(Preference(SyncKeys.enabled(id), "false", System.currentTimeMillis()))
    }

    private suspend fun loadAccount(accessToken: String): Pair<String, String> {
        val response = request("GET", "$API/users/settings?$COMMON", null, null, accessToken)
        if (response.status !in 200..299) {
            throw SimklAuthException("Could not read the Simkl account (HTTP ${response.status}).")
        }
        val json = JSONObject(response.body)
        val username = json.optJSONObject("user")?.optString("name").orEmpty()
        val accountId = json.optJSONObject("account")?.opt("id")?.toString()?.takeIf(String::isNotBlank)
            ?: username
        if (accountId.isBlank()) throw SimklAuthException("Simkl did not return a usable account.")
        return accountId to username.ifBlank { accountId }
    }

    private fun parseTokens(body: String): SimklTokens {
        val json = try {
            JSONObject(body)
        } catch (_: org.json.JSONException) {
            throw SimklAuthException("Simkl returned an invalid sign-in response.")
        }
        val access = json.optString("access_token")
        if (access.isBlank()) throw SimklAuthException("Simkl returned an incomplete sign-in response.")
        return SimklTokens(
            accessToken = access,
            refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() },
            expiresInSeconds = json.optLong("expires_in", 0L),
            scope = json.optString("scope"),
        )
    }

    private suspend fun saveTokens(tokens: SimklTokens) {
        settings.setSecret(ACCESS_KEY, tokens.accessToken)
        tokens.refreshToken?.let { settings.setSecret(REFRESH_KEY, it) }
        val expiresAt = if (tokens.expiresInSeconds > 0) {
            System.currentTimeMillis() + tokens.expiresInSeconds * 1_000L
        } else {
            0L
        }
        database.preferenceDao().upsert(Preference(EXPIRY_KEY, expiresAt.toString(), System.currentTimeMillis()))
    }

    private suspend fun validAccessToken(forceRefresh: Boolean = false): String =
        refreshLock.withLock { currentAccessToken(forceRefresh) }

    private suspend fun currentAccessToken(forceRefresh: Boolean): String {
        val access = settings.getSecret(ACCESS_KEY)
            ?: throw ProviderAuthException(name, "Connect Simkl before syncing.")
        val expiry = database.preferenceDao().get(EXPIRY_KEY)?.value?.toLongOrNull() ?: 0L
        if (!forceRefresh && (expiry == 0L || expiry > System.currentTimeMillis() + 60_000L)) return access

        val refresh = settings.getSecret(REFRESH_KEY)
            ?: throw ProviderAuthException(name, "Simkl sign-in expired. Reconnect Simkl.")
        val response = request(
            "POST",
            "$API/oauth2/token",
            formBody(
                "grant_type" to "refresh_token",
                "client_id" to CLIENT_ID,
                "refresh_token" to refresh,
            ),
            FORM,
            null,
        )
        when {
            response.status == 400 || response.status == 401 ->
                throw ProviderAuthException(name, "Simkl sign-in expired. Reconnect Simkl.")
            response.status >= 500 -> throw IOException("Simkl is unavailable (HTTP ${response.status}).")
            response.status !in 200..299 ->
                throw IllegalStateException("Simkl could not renew the login (HTTP ${response.status}).")
        }
        val tokens = parseTokens(response.body)
        saveTokens(tokens)
        return tokens.accessToken
    }

    // ---------- sending ----------

    override suspend fun push(items: List<SyncItem>): List<ItemResult> {
        var token = validAccessToken()
        var response = send(items, token)
        if (response.status == 401) {
            token = validAccessToken(forceRefresh = true)
            response = send(items, token)
        }
        when {
            response.status == 401 ->
                throw ProviderAuthException(name, "Simkl rejected the login. Reconnect Simkl.")
            response.status == 403 ->
                throw ProviderAuthException(name, "Simkl says Esper can't add history. Reconnect Simkl.")
            response.status == 429 -> {
                val waitMs = (response.retryAfterSec ?: 60L) * 1_000L
                return items.map {
                    ItemResult.RetryLater(waitMs, "Simkl rate limit or daily quota reached. Try again later.")
                }
            }
            response.status >= 500 -> throw IOException("Simkl is unavailable (HTTP ${response.status}).")
            response.status !in 200..299 -> {
                val reason = errorText(response.body) ?: "Simkl rejected the request (HTTP ${response.status})."
                return items.map { ItemResult.Rejected(reason) }
            }
        }

        val json = try {
            JSONObject(response.body)
        } catch (_: org.json.JSONException) {
            throw IllegalStateException("Simkl returned an invalid history response.")
        }
        val added = json.optJSONObject("added")
            ?: throw IllegalStateException("Simkl did not confirm these viewings were added.")
        val missing = HashSet<String>()
        val notFound = json.optJSONObject("not_found")
        var notFoundCount = 0
        for (bucket in listOf("movies", "shows", "episodes")) {
            val array = notFound?.optJSONArray(bucket) ?: continue
            for (index in 0 until array.length()) {
                notFoundCount++
                array.optJSONObject(index)?.let { missing += keyOf(it) }
            }
        }
        val addedTotal = added.optInt("movies") + added.optInt("shows") + added.optInt("episodes")
        return items.map { item ->
            when {
                itemKey(item) in missing ->
                    ItemResult.Rejected("Simkl could not match this title. Check its TMDB match.")
                addedTotal == 0 && notFoundCount == 0 -> ItemResult.AlreadyThere
                else -> ItemResult.Synced
            }
        }
    }

    private suspend fun send(items: List<SyncItem>, token: String): Http {
        val movies = JSONArray()
        val shows = JSONArray()
        items.forEach { item ->
            val ids = JSONObject()
            if (item.tmdbId != null) ids.put("tmdb", item.tmdbId.toString()) else ids.put("imdb", item.imdbId)
            val watchedAt = Instant.ofEpochSecond(item.watchedAtMs / 1_000L).toString()
            if (item.isEpisode) {
                val episode = JSONObject().put("number", item.episodeNumber).put("watched_at", watchedAt)
                val season = JSONObject()
                    .put("number", item.seasonNumber)
                    .put("episodes", JSONArray().put(episode))
                shows.put(
                    JSONObject()
                        .put("ids", ids)
                        .put("use_tmdb_seasons", true) // Esper's numbers come from TMDB
                        .put("seasons", JSONArray().put(season)),
                )
            } else {
                movies.put(JSONObject().put("ids", ids).put("watched_at", watchedAt))
            }
        }
        val body = JSONObject()
        if (movies.length() > 0) body.put("movies", movies)
        if (shows.length() > 0) body.put("shows", shows)
        return request("POST", "$API/sync/history?$COMMON", body.toString(), JSON, token)
    }

    // ---------- ratings ----------

    // Simkl rates movies and shows only. Episode ratings are skipped by the caller.
    override fun supportsRating(kind: RatingKind) = kind != RatingKind.EPISODE

    override suspend fun pushRatings(items: List<RatingItem>): List<ItemResult> {
        // Add-only: the caller never passes a 0 rating, and nothing is ever removed.
        if (items.isEmpty()) return emptyList()
        return ratingBatch("/sync/ratings", items, withRating = true)
    }

    private suspend fun ratingBatch(path: String, items: List<RatingItem>, withRating: Boolean): List<ItemResult> {
        val movies = JSONArray()
        val shows = JSONArray()
        items.forEach { item ->
            val ids = JSONObject()
            if (item.tmdbId != null) ids.put("tmdb", item.tmdbId.toString()) else ids.put("imdb", item.imdbId)
            val node = JSONObject().put("ids", ids)
            if (withRating) node.put("rating", item.rating)
            if (item.kind == RatingKind.MOVIE) movies.put(node) else shows.put(node)
        }
        val body = JSONObject()
        if (movies.length() > 0) body.put("movies", movies)
        if (shows.length() > 0) body.put("shows", shows)

        var token = validAccessToken()
        var response = request("POST", "$API$path?$COMMON", body.toString(), JSON, token)
        if (response.status == 401) {
            token = validAccessToken(forceRefresh = true)
            response = request("POST", "$API$path?$COMMON", body.toString(), JSON, token)
        }
        when {
            response.status == 401 ->
                throw ProviderAuthException(name, "Simkl rejected the login. Reconnect Simkl.")
            response.status == 403 ->
                throw ProviderAuthException(name, "Simkl says Esper can't write ratings. Reconnect Simkl.")
            response.status == 429 -> {
                val waitMs = (response.retryAfterSec ?: 60L) * 1_000L
                return items.map { ItemResult.RetryLater(waitMs, "Simkl rate limit or daily quota reached.") }
            }
            response.status >= 500 -> throw IOException("Simkl is unavailable (HTTP ${response.status}).")
            response.status !in 200..299 -> {
                val reason = errorText(response.body) ?: "Simkl rejected the request (HTTP ${response.status})."
                return items.map { ItemResult.Rejected(reason) }
            }
        }
        val json = try {
            JSONObject(response.body)
        } catch (_: org.json.JSONException) {
            throw IllegalStateException("Simkl returned an invalid ratings response.")
        }
        val notFound = json.optJSONObject("not_found")
        val missingMovies = idKeys(notFound?.optJSONArray("movies"))
        val missingShows = idKeys(notFound?.optJSONArray("shows"))
        return items.map { item ->
            val missing = if (item.kind == RatingKind.MOVIE) missingMovies else missingShows
            val idKey = if (item.tmdbId != null) "tmdb:${item.tmdbId}" else "imdb:${item.imdbId}"
            when {
                idKey !in missing -> ItemResult.Synced
                withRating -> ItemResult.Rejected("Simkl could not match this title. Check its TMDB match.")
                else -> ItemResult.AlreadyThere
            }
        }
    }

    private fun idKeys(array: JSONArray?): Set<String> {
        val keys = HashSet<String>()
        if (array == null) return keys
        for (index in 0 until array.length()) {
            val ids = array.optJSONObject(index)?.optJSONObject("ids") ?: continue
            when {
                ids.has("tmdb") && !ids.isNull("tmdb") -> keys += "tmdb:${ids.opt("tmdb")}"
                ids.has("imdb") && !ids.isNull("imdb") -> keys += "imdb:${ids.opt("imdb")}"
            }
        }
        return keys
    }

    private fun itemKey(item: SyncItem): String =
        "${if (item.tmdbId != null) "tmdb:${item.tmdbId}" else "imdb:${item.imdbId}"}" +
            "|${item.seasonNumber ?: ""}|${item.episodeNumber ?: ""}"

    /** Builds the same key from a not_found entry, which Simkl echoes back as it was sent. */
    private fun keyOf(entry: JSONObject): String {
        val ids = entry.optJSONObject("ids")
        val idKey = when {
            ids != null && ids.has("tmdb") && !ids.isNull("tmdb") -> "tmdb:${ids.opt("tmdb")}"
            ids != null && ids.has("imdb") && !ids.isNull("imdb") -> "imdb:${ids.opt("imdb")}"
            else -> ""
        }
        var season: String? = null
        var episode: String? = null
        val firstSeason = entry.optJSONArray("seasons")?.optJSONObject(0)
        if (firstSeason != null) {
            season = firstSeason.opt("number")?.toString()
            episode = firstSeason.optJSONArray("episodes")?.optJSONObject(0)?.opt("number")?.toString()
        } else {
            season = entry.opt("season")?.toString()
            episode = (entry.opt("number") ?: entry.opt("episode"))?.toString()
        }
        return "$idKey|${season ?: ""}|${episode ?: ""}"
    }

    private fun errorText(body: String): String? = runCatching {
        JSONObject(body).let { json ->
            sequenceOf("message", "error_description", "error")
                .map(json::optString)
                .firstOrNull { it.isNotBlank() && it != "null" }
        }
    }.getOrNull()?.take(160)

    // ---------- http ----------

    private class Http(val status: Int, val body: String, val retryAfterSec: Long?)

    private fun formBody(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (key, value) ->
            "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
        }

    private suspend fun request(
        method: String,
        url: String,
        body: String?,
        contentType: String?,
        bearer: String?,
    ): Http = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "esper/${BuildConfig.VERSION_NAME}")
            bearer?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", contentType ?: JSON)
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            }
            val status = connection.responseCode
            val text = if (status in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            }
            Http(status, text, connection.getHeaderField("Retry-After")?.toLongOrNull())
        } finally {
            connection.disconnect()
        }
    }

    private fun randomString(length: Int): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        val random = ByteArray(length)
        SecureRandom().nextBytes(random)
        return buildString(length) {
            random.forEach { append(alphabet[(it.toInt() and 0xff) % alphabet.length]) }
        }
    }

    private companion object {
        // Public OAuth client ID: Simkl's mobile authorization flow uses no client_secret.
        // Sharing this value is intentional and expected for a public mobile client.
        const val CLIENT_ID = "38be12ccfe8c742da999fcd412972bac72fde1bb36abc8f30f208775151563f9"
        const val SITE = "https://simkl.com"
        const val ISSUER = "https://simkl.com"
        const val API = "https://api.simkl.com"
        const val JSON = "application/json"
        const val FORM = "application/x-www-form-urlencoded"
        const val PENDING_KEY = "secret.simkl.pending_auth"
        const val ACCESS_KEY = "secret.simkl.access_token"
        const val REFRESH_KEY = "secret.simkl.refresh_token"
        const val EXPIRY_KEY = "sync.simkl.token_expiry"
        val refreshLock = Mutex()
        val COMMON = "client_id=$CLIENT_ID&app-name=esper&app-version=" +
            URLEncoder.encode(BuildConfig.VERSION_NAME, "UTF-8")
    }
}