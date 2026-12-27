package com.thepsychof.esper.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import android.util.Base64

data class TraktOAuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

data class TraktAccount(
    val username: String,
    val accountId: String,
)

class TraktOAuthException(
    message: String,
    val requiresReauthentication: Boolean = false,
) : IllegalStateException(message)

internal fun isExpectedTraktCallback(callback: String, redirectUri: String): Boolean {
    val callbackUri = runCatching { URI(callback) }.getOrNull() ?: return false
    val isHttpsCallback = callback.substringBefore('?') == redirectUri &&
        callbackUri.rawFragment == null
    val isEsperCallback = callbackUri.scheme == "esper" &&
        callbackUri.rawAuthority == "trakt" &&
        callbackUri.rawPath == "/callback" &&
        callbackUri.rawFragment == null
    return isHttpsCallback || isEsperCallback
}

internal data class TraktOAuthCallbackParameters(
    val code: List<String>,
    val state: List<String>,
    val error: List<String>,
)

internal fun parseTraktOAuthCallbackParameters(callback: String): TraktOAuthCallbackParameters {
    val query = URI(callback).rawQuery.orEmpty()
    val parameters = query.split('&')
        .filter(String::isNotEmpty)
        .map { parameter ->
            val separator = parameter.indexOf('=')
            val name = URLDecoder.decode(
                if (separator < 0) parameter else parameter.substring(0, separator),
                Charsets.UTF_8.name(),
            )
            val value = URLDecoder.decode(
                if (separator < 0) "" else parameter.substring(separator + 1),
                Charsets.UTF_8.name(),
            )
            name to value
        }
    return TraktOAuthCallbackParameters(
        code = parameters.filter { it.first == "code" }.map { it.second },
        state = parameters.filter { it.first == "state" }.map { it.second },
        error = parameters.filter { it.first == "error" }.map { it.second },
    )
}

internal fun matchesTraktOAuthState(expected: String, received: List<String>): Boolean =
    received.size == 1 && MessageDigest.isEqual(
        expected.toByteArray(Charsets.UTF_8),
        received.single().toByteArray(Charsets.UTF_8),
    )

internal class TraktAuthorizationGate {
    private val inFlight = AtomicBoolean(false)

    fun tryBegin(): Boolean = inFlight.compareAndSet(false, true)

    fun finish() {
        inFlight.set(false)
    }
}

class TraktOAuth(
    private val settings: IntegrationSettingsRepository,
    private val clientId: String,
    private val redirectUri: String,
) {
    val isRedirectConfigured: Boolean
        get() = runCatching { URI(redirectUri) }.getOrNull()?.let { uri ->
            uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() &&
                uri.rawPath?.isNotBlank() == true &&
                uri.rawQuery == null &&
                uri.rawFragment == null &&
                uri.rawUserInfo == null
        } == true

    suspend fun authorizationUri(): Uri {
        require(isRedirectConfigured) { "A valid HTTPS Trakt callback is not configured for this build." }
        require(clientId.isNotBlank()) { "The Trakt application ID is not configured for this build." }

        val verifier = randomString(64)
        val state = randomString(32)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        settings.setPending(
            IntegrationSettingsRepository.TRAKT_PENDING_AUTH,
            JSONObject().put("verifier", verifier).put("state", state).toString(),
        )
        return Uri.parse(AUTHORIZE_URL).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    suspend fun completeAuthorization(callback: Uri): TraktAccount {
        require(isRedirectConfigured) { "A valid HTTPS Trakt callback is not configured for this build." }
        require(isExpectedTraktCallback(callback.toString(), redirectUri)) {
            "Trakt returned to an unexpected callback URL."
        }
        val pending = settings.getPending(IntegrationSettingsRepository.TRAKT_PENDING_AUTH)
            ?: throw TraktOAuthException("This Trakt sign-in request expired. Start again.")
        val expected = JSONObject(pending)
        val parameters = parseTraktOAuthCallbackParameters(callback.toString())
        if (!matchesTraktOAuthState(expected.getString("state"), parameters.state)) {
            throw TraktOAuthException("Trakt sign-in could not be verified. Start again.")
        }

        try {
            if (parameters.error.size > 1) throw TraktOAuthException("Trakt sign-in was not completed.")
            parameters.error.singleOrNull()?.let {
                throw TraktOAuthException(
                    if (it == "access_denied") "Trakt access was not approved."
                    else "Trakt sign-in was not completed.",
                )
            }
            if (parameters.code.size != 1 || parameters.code.single().isBlank()) {
                throw TraktOAuthException("Trakt did not return an authorization code.")
            }
            val code = parameters.code.single()
            val tokens = exchange(
                JSONObject()
                    .put("code", code)
                    .put("client_id", clientId)
                    .put("redirect_uri", redirectUri)
                    .put("grant_type", "authorization_code")
                    .put("code_verifier", expected.getString("verifier")),
            )
            val account = loadAccount(tokens.accessToken)
                ?: throw TraktOAuthException("Trakt did not return a usable account identity.")
            settings.saveTraktConnection(
                tokens.accessToken,
                tokens.refreshToken,
                tokens.expiresAt,
                account.username,
                account.accountId,
            )
            if (settings.getSecret(IntegrationSettingsRepository.TRAKT_ACCESS_TOKEN).isNullOrBlank()) {
                settings.clearTraktCredentials()
                throw TraktOAuthException(
                    "This phone's secure storage could not keep the Trakt login. Restart the phone and try again.",
                )
            }
            return account
        } finally {
            settings.setPending(IntegrationSettingsRepository.TRAKT_PENDING_AUTH, "")
        }
    }

    suspend fun validAccessToken(forceRefresh: Boolean = false): String? {
        val seenToken = settings.getSecret(IntegrationSettingsRepository.TRAKT_ACCESS_TOKEN)
        return refreshMutex.withLock { lockedAccessToken(forceRefresh, seenToken) }
    }

    private suspend fun lockedAccessToken(forceRefresh: Boolean, seenToken: String?): String? {
        val accessToken = settings.getSecret(IntegrationSettingsRepository.TRAKT_ACCESS_TOKEN)
        val expiry = settings.traktTokenExpiry() ?: 0L
        val refreshedMeanwhile = accessToken != seenToken
        if ((!forceRefresh || refreshedMeanwhile) && !accessToken.isNullOrBlank() &&
            expiry > System.currentTimeMillis() + TOKEN_EXPIRY_SKEW_MS
        ) {
            return accessToken
        }

        val refreshToken = settings.getSecret(IntegrationSettingsRepository.TRAKT_REFRESH_TOKEN)
        if (refreshToken.isNullOrBlank()) {
            settings.clearTraktCredentials()
            return null
        }
        if (!isRedirectConfigured) {
            throw TraktOAuthException("Set up the HTTPS Trakt callback before refreshing this connection.")
        }
        return try {
            val tokens = exchange(
                JSONObject()
                    .put("client_id", clientId)
                    .put("redirect_uri", redirectUri)
                    .put("refresh_token", refreshToken)
                    .put("grant_type", "refresh_token"),
            )
            saveTokens(tokens)
            tokens.accessToken
        } catch (error: TraktOAuthException) {
            if (error.requiresReauthentication) settings.clearTraktCredentials()
            throw error
        }
    }

    suspend fun disconnect() = refreshMutex.withLock { settings.clearTraktCredentials() }

    suspend fun account(accessToken: String): TraktAccount? = loadAccount(accessToken)

    private suspend fun saveTokens(tokens: TraktOAuthTokens) {
        settings.saveTraktTokens(tokens.accessToken, tokens.refreshToken, tokens.expiresAt)
    }

    private suspend fun exchange(payload: JSONObject): TraktOAuthTokens =
        withContext(Dispatchers.IO) {
            // CodeQL alert #13 (java/android/missing-certificate-pinning): connects to
            // auth.trakt.tv over HTTPS. Android enforces TLS certificate and hostname
            // validation. Static cert pinning is not applied: a cert rotation on Trakt's
            // end would break all installed versions of the app that have not updated.
            val connection = URL(TOKEN_URL).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 20_000
                connection.instanceFollowRedirects = false
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("User-Agent", "Esper-Android")
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(payload.toString()) }

                val status = connection.responseCode
                val responseText = if (status in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                }
                if (status !in 200..299) {
                    val error = runCatching { JSONObject(responseText).optString("error") }.getOrNull()
                    throw TraktOAuthException(
                        if (error == "invalid_grant") {
                            "Trakt sign-in expired. Connect your account again."
                        } else {
                            "Trakt authentication failed (HTTP $status)."
                        },
                        requiresReauthentication = error == "invalid_grant",
                    )
                }

                val token = JSONObject(responseText)
                val accessToken = token.optString("access_token")
                val refreshToken = token.optString("refresh_token")
                if (accessToken.isBlank() || refreshToken.isBlank()) {
                    throw TraktOAuthException("Trakt returned an incomplete authentication response.")
                }
                val createdAt = token.optLong("created_at", System.currentTimeMillis() / 1_000)
                val expiresIn = token.optLong("expires_in", 0L)
                if (expiresIn <= 0L) throw TraktOAuthException("Trakt returned an invalid token expiry.")
                TraktOAuthTokens(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAt = (createdAt.coerceIn(0L, 10_000_000_000L) +
                        expiresIn.coerceAtMost(31_536_000L)) * 1_000,
                )
            } finally {
                connection.disconnect()
            }
        }

    private suspend fun loadAccount(accessToken: String): TraktAccount? =
        withContext(Dispatchers.IO) {
            // CodeQL alert #14 (java/android/missing-certificate-pinning): connects to
            // api.trakt.tv over HTTPS. Same reasoning as the TOKEN_URL connection above.
            val connection = URL(ACCOUNT_URL).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 20_000
                connection.instanceFollowRedirects = false
                connection.requestMethod = "GET"
                connection.setRequestProperty("User-Agent", "Esper-Android")
                connection.setRequestProperty("trakt-api-version", "2")
                connection.setRequestProperty("trakt-api-key", clientId)
                connection.setRequestProperty("Authorization", "Bearer $accessToken")
                val status = connection.responseCode
                if (status !in 200..299) {
                    throw TraktOAuthException("Could not retrieve the Trakt account name (HTTP $status).")
                }
                val user = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    .optJSONObject("user")
                    ?: return@withContext null
                val username = user.optString("username").takeIf(String::isNotBlank)
                    ?: return@withContext null
                val accountId = user.optJSONObject("ids")?.optString("uuid")?.takeIf(String::isNotBlank)
                    ?: return@withContext null
                TraktAccount(username, accountId)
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

    companion object {
        private const val AUTHORIZE_URL = "https://auth.trakt.tv/oauth/authorize"
        private const val TOKEN_URL = "https://auth.trakt.tv/oauth/token"
        private const val ACCOUNT_URL = "https://api.trakt.tv/users/settings"
        private const val TOKEN_EXPIRY_SKEW_MS = 60_000L
        private val refreshMutex = Mutex()
    }
}
