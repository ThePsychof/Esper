package com.thepsychof.esper.data

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

object TmdbReachability {
    const val API_HOST = "api.themoviedb.org"
    const val IMAGE_HOST = "image.tmdb.org"

    private const val PING_TIMEOUT_MS = 2_500
    private const val REACHABLE_TTL_MS = 60_000L
    private const val UNREACHABLE_TTL_MS = 10_000L

    private class Entry(val reachable: Boolean, val checkedAt: Long)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun isReachable(host: String): Boolean = withContext(Dispatchers.IO) {
        fresh(host)?.let { return@withContext it }
        locks.computeIfAbsent(host) { Mutex() }.withLock {
            fresh(host)?.let { return@withLock it }
            val ok = ping(host)
            entries[host] = Entry(ok, SystemClock.elapsedRealtime())
            ok
        }
    }

    /** Always pings, never uses the cache. Updates the cache so artwork loading agrees. */
    suspend fun pingNow(host: String): Boolean = withContext(Dispatchers.IO) {
        val ok = ping(host)
        entries[host] = Entry(ok, SystemClock.elapsedRealtime())
        ok
    }

    fun markUnreachable(host: String) {
        entries[host] = Entry(false, SystemClock.elapsedRealtime())
    }

    private fun fresh(host: String): Boolean? {
        val entry = entries[host] ?: return null
        val ttl = if (entry.reachable) REACHABLE_TTL_MS else UNREACHABLE_TTL_MS
        return if (SystemClock.elapsedRealtime() - entry.checkedAt < ttl) entry.reachable else null
    }

    private fun ping(host: String): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, 443), PING_TIMEOUT_MS) }
        true
    } catch (_: IOException) {
        false
    }
}