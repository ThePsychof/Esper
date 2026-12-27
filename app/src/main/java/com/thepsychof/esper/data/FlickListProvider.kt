package com.thepsychof.esper.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class FlickListDeviceCode(
    val userCode: String,
    val deviceCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int,
)

class FlickListAuthException(message: String) : IllegalStateException(message)

class FlickListProvider(
    private val database: EsperDatabase,
    private val settings: IntegrationSettingsRepository,
) : SyncProvider {
    override val id = "flicklist"
    override val name = "FlickList"
    override val maxBatch = 500
    override val minIntervalMs = 400L

    override suspend fun accountId(): String? =
        database.preferenceDao().get(SyncKeys.accountId(id))?.value?.takeIf(String::isNotBlank)

    // ---------- sign-in (device code, permanent key) ----------

    suspend fun beginSignIn(): FlickListDeviceCode {
        val body = JSONObject().put("client_id", CLIENT_ID).put("credential", "key")
        val response = post("$AUTH_BASE/device/code", body.toString(), null)
        if (response.status == 429) {
            throw FlickListAuthException("Too many attempts. Wait a few minutes and try again.")
        }
        if (response.status !in 200..299) {
            throw FlickListAuthException("FlickList sign-in could not start (HTTP ${response.status}).")
        }
        val json = JSONObject(response.body)
        val userCode = json.optString("user_code")
        val deviceCode = json.optString("device_code")
        if (userCode.isBlank() || deviceCode.isBlank()) {
            throw FlickListAuthException("FlickList returned an incomplete sign-in response.")
        }
        val linkPage = json.optString("verification_uri").takeIf { it.startsWith("https://") }
            ?: "https://flicklist.tv/link"
        val separator = if ('?' in linkPage) "&" else "?"
        return FlickListDeviceCode(
            userCode = userCode,
            deviceCode = deviceCode,
            verificationUri = "$linkPage${separator}code=${java.net.URLEncoder.encode(userCode, "UTF-8")}",
            expiresInSeconds = json.optInt("expires_in", 900),
            intervalSeconds = json.optInt("interval", 5),
        )
    }

    /** Polls until the person approves the code on flicklist.tv/link. Returns the username. */
    suspend fun awaitSignIn(code: FlickListDeviceCode): String {
        val deadline = System.currentTimeMillis() + code.expiresInSeconds * 1_000L
        val wait = maxOf(code.intervalSeconds, 5) * 1_000L
        while (System.currentTimeMillis() < deadline) {
            delay(wait)
            val response = try {
                post(
                    "$AUTH_BASE/device/token",
                    JSONObject().put("device_code", code.deviceCode).toString(),
                    null,
                )
            } catch (_: IOException) {
                continue
            }
            if (response.status == 429) {
                delay((response.retryAfterSec ?: 30L) * 1_000L)
                continue
            }
            if (response.status !in 200..299) {
                throw FlickListAuthException("FlickList sign-in failed (HTTP ${response.status}).")
            }
            val json = JSONObject(response.body)
            when (json.optString("error")) {
                "" -> return saveConnection(json)
                "authorization_pending" -> Unit
                "access_denied" -> throw FlickListAuthException("FlickList access was not approved.")
                "expired_token" -> throw FlickListAuthException("The code expired. Start again.")
                else -> throw FlickListAuthException("FlickList sign-in was not completed.")
            }
        }
        throw FlickListAuthException("The code expired. Start again.")
    }

    private suspend fun saveConnection(json: JSONObject): String {
        val token = json.optString("access_token")
        val user = json.optJSONObject("user")
        val userId = user?.optString("id").orEmpty()
        val username = user?.optString("username").orEmpty()
        if (token.isBlank() || userId.isBlank()) {
            throw FlickListAuthException("FlickList did not return a usable account.")
        }
        settings.setSecret(KEY_NAME, token)
        if (settings.getSecret(KEY_NAME).isNullOrBlank()) {
            throw FlickListAuthException(
                "This phone's secure storage could not keep the FlickList login. Restart the phone and try again.",
            )
        }
        val now = System.currentTimeMillis()
        val dao = database.preferenceDao()
        dao.upsert(Preference(SyncKeys.accountId(id), userId, now))
        dao.upsert(Preference(SyncKeys.username(id), username, now))
        dao.upsert(Preference(SyncKeys.enabled(id), "true", now))
        return username
    }

    /** Keeps every per-viewing flag. Reconnecting the same account continues where it stopped. */
    suspend fun disconnect() {
        val dao = database.preferenceDao()
        settings.setSecret(KEY_NAME, "")
        dao.delete(SyncKeys.accountId(id))
        dao.delete(SyncKeys.username(id))
        dao.upsert(Preference(SyncKeys.enabled(id), "false", System.currentTimeMillis()))
    }

    // ---------- sending ----------

    override suspend fun push(items: List<SyncItem>): List<ItemResult> {
        val key = settings.getSecret(KEY_NAME)
            ?: throw ProviderAuthException(name, "Connect FlickList before syncing.")
        val payload = JSONArray()
        items.forEach { payload.put(toJson(it)) }
        val response = post(
            "$API_BASE/sync/history",
            JSONObject().put("items", payload).toString(),
            key,
        )
        when {
            response.status == 401 ->
                throw ProviderAuthException(name, "FlickList rejected the login. Reconnect FlickList.")
            response.status == 403 ->
                throw ProviderAuthException(name, "FlickList says this key can't write history. Reconnect FlickList.")
            response.status == 429 -> {
                val waitMs = (response.retryAfterSec ?: 60L) * 1_000L
                val minutes = (waitMs / 60_000L).coerceAtLeast(1L)
                return items.map { ItemResult.RetryLater(waitMs, "FlickList rate limit. Try again in $minutes min.") }
            }
            response.status >= 500 -> throw IOException("FlickList is unavailable (HTTP ${response.status}).")
            response.status !in 200..299 -> {
                val reason = errorText(response.body) ?: "FlickList rejected the request (HTTP ${response.status})."
                return items.map { ItemResult.Rejected(reason) }
            }
        }

        val json = try {
            JSONObject(response.body)
        } catch (_: org.json.JSONException) {
            throw IllegalStateException("FlickList returned an invalid history response.")
        }
        val notFound = json.optJSONArray("not_found") ?: JSONArray()
        val missing = HashSet<String>()
        for (index in 0 until notFound.length()) {
            val entry = notFound.optJSONObject(index) ?: continue
            val ids = entry.optJSONObject("ids")
            val idKey = when {
                ids != null && ids.has("tmdb") && !ids.isNull("tmdb") -> "tmdb:${ids.optInt("tmdb")}"
                ids != null && ids.has("imdb") && !ids.isNull("imdb") -> "imdb:${ids.optString("imdb")}"
                else -> ""
            }
            missing += keyFor(
                idKey,
                if (entry.has("season")) entry.optInt("season") else null,
                if (entry.has("episode")) entry.optInt("episode") else null,
            )
        }
        val confirmed = json.optInt("added") + json.optInt("existing") + json.optInt("restored")
        if (confirmed + notFound.length() == 0) {
            throw IllegalStateException("FlickList did not confirm these viewings were added.")
        }
        val matched = items.count { itemKey(it) !in missing }
        val allExisting = matched > 0 && json.optInt("existing") >= matched
        return items.map { item ->
            when {
                itemKey(item) in missing ->
                    ItemResult.Rejected("FlickList could not match this title. Check its TMDB match.")
                allExisting -> ItemResult.AlreadyThere
                else -> ItemResult.Synced
            }
        }
    }

    // ---------- ratings ----------

    override fun supportsRating(kind: RatingKind) = true

    override suspend fun pushRatings(items: List<RatingItem>): List<ItemResult> {
        val key = settings.getSecret(KEY_NAME)
            ?: throw ProviderAuthException(name, "Connect FlickList before syncing.")
        // Add-only: the caller never passes a 0 rating, and nothing is ever deleted.
        if (items.isEmpty()) return emptyList()
        return ratingBatch("POST", items, key, removal = false)
    }

    private suspend fun ratingBatch(
        method: String,
        items: List<RatingItem>,
        key: String,
        removal: Boolean,
    ): List<ItemResult> {
        val array = JSONArray()
        items.forEach { array.put(ratingJson(it, withRating = !removal)) }
        val response = call(method, "$API_BASE/sync/ratings", JSONObject().put("items", array).toString(), key)
        when {
            response.status == 401 ->
                throw ProviderAuthException(name, "FlickList rejected the login. Reconnect FlickList.")
            response.status == 403 ->
                throw ProviderAuthException(name, "FlickList says this key can't write ratings. Reconnect FlickList.")
            response.status == 429 -> {
                val waitMs = (response.retryAfterSec ?: 60L) * 1_000L
                return items.map { ItemResult.RetryLater(waitMs, "FlickList rate limit. Try again later.") }
            }
            response.status >= 500 -> throw IOException("FlickList is unavailable (HTTP ${response.status}).")
            response.status !in 200..299 -> {
                val reason = errorText(response.body) ?: "FlickList rejected the request (HTTP ${response.status})."
                return items.map { ItemResult.Rejected(reason) }
            }
        }
        val json = try {
            JSONObject(response.body)
        } catch (_: org.json.JSONException) {
            throw IllegalStateException("FlickList returned an invalid ratings response.")
        }
        val missing = HashSet<String>()
        val notFound = json.optJSONArray("not_found") ?: JSONArray()
        for (index in 0 until notFound.length()) {
            val entry = notFound.optJSONObject(index) ?: continue
            val ids = entry.optJSONObject("ids")
            val idKey = when {
                ids != null && ids.has("tmdb") && !ids.isNull("tmdb") -> "tmdb:${ids.optInt("tmdb")}"
                ids != null && ids.has("imdb") && !ids.isNull("imdb") -> "imdb:${ids.optString("imdb")}"
                else -> ""
            }
            missing += keyFor(
                idKey,
                if (entry.has("season")) entry.optInt("season") else null,
                if (entry.has("episode")) entry.optInt("episode") else null,
            )
        }
        return items.map { item ->
            val itemKey = keyFor(
                if (item.tmdbId != null) "tmdb:${item.tmdbId}" else "imdb:${item.imdbId}",
                item.season,
                item.episode,
            )
            when {
                itemKey !in missing -> ItemResult.Synced
                removal -> ItemResult.AlreadyThere
                else -> ItemResult.Rejected("FlickList could not match this title. Check its TMDB match.")
            }
        }
    }

    private fun ratingJson(item: RatingItem, withRating: Boolean): JSONObject {
        val ids = JSONObject()
        if (item.tmdbId != null) ids.put("tmdb", item.tmdbId) else ids.put("imdb", item.imdbId)
        val json = JSONObject()
            .put("ids", ids)
            .put("media_type", if (item.kind == RatingKind.MOVIE) "movie" else "show")
        if (item.kind == RatingKind.EPISODE) json.put("season", item.season).put("episode", item.episode)
        if (withRating) json.put("rating", item.rating)
        return json
    }

    private fun toJson(item: SyncItem): JSONObject {
        val ids = JSONObject()
        if (item.tmdbId != null) ids.put("tmdb", item.tmdbId) else ids.put("imdb", item.imdbId)
        val json = JSONObject()
            .put("ids", ids)
            .put("media_type", if (item.isEpisode) "show" else "movie")
            // Whole seconds, so a retry always sends the identical timestamp.
            .put("watched_at", Instant.ofEpochSecond(item.watchedAtMs / 1_000L).toString())
        if (item.isEpisode) {
            json.put("season", item.seasonNumber).put("episode", item.episodeNumber)
        }
        return json
    }

    private fun itemKey(item: SyncItem): String =
        keyFor(
            if (item.tmdbId != null) "tmdb:${item.tmdbId}" else "imdb:${item.imdbId}",
            item.seasonNumber,
            item.episodeNumber,
        )

    private fun keyFor(idKey: String, season: Int?, episode: Int?) = "$idKey|${season ?: ""}|${episode ?: ""}"

    private fun errorText(body: String): String? = runCatching {
        JSONObject(body).let { json ->
            sequenceOf("detail", "error")
                .map(json::optString)
                .firstOrNull { it.isNotBlank() && it != "null" }
        }
    }.getOrNull()?.take(160)

    // ---------- http ----------

    private class Http(val status: Int, val body: String, val retryAfterSec: Long?)

    private suspend fun post(url: String, body: String, bearer: String?): Http =
        call("POST", url, body, bearer)

    private suspend fun call(method: String, url: String, body: String, bearer: String?): Http =
        withContext(Dispatchers.IO) {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.instanceFollowRedirects = false
                connection.requestMethod = method
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "Esper-Android")
                bearer?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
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

    private companion object {
        const val CLIENT_ID = "esper_4350d96b"
        const val KEY_NAME = "secret.flicklist.api_key"
        const val AUTH_BASE = "https://flicklist.tv/api/auth"
        const val API_BASE = "https://flicklist.tv/api/v3"
    }
}