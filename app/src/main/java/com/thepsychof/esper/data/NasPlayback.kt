package com.thepsychof.esper.data

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** NAS logins, encrypted on the phone. They never stay inside a playback link. */
class NasCredentials(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nas_credentials", 0)
    private val secrets = SecretStore()

    fun save(host: String, share: String, user: String, password: String) {
        val value = secrets.encrypt("$user\n$password")
        val editor = prefs.edit().putString("$host/$share".lowercase(), value)
        // The host entry is the default for new shares; another account never replaces it.
        val current = readKey(host)
        if (current == null || current.first == user) editor.putString(host.lowercase(), value)
        editor.apply()
    }

    fun read(host: String, share: String): Pair<String, String>? =
        readKey("$host/$share") ?: readKey(host)

    private fun readKey(key: String): Pair<String, String>? {
        val value = prefs.getString(key.lowercase(), null)?.let(secrets::decrypt) ?: return null
        return value.substringBefore('\n') to value.substringAfter('\n', "")
    }
}

object NasLink {
    /** Turns scheme://user:password@host/path into a clean link and stores the login. */
    fun prepare(context: Context, link: String): String {
        val scheme = link.substringBefore("://").lowercase()
        val rest = link.substringAfter("://").replace('\\', '/')
        val authority = rest.substringBefore('/')
        val builder = Uri.Builder().scheme(scheme).encodedAuthority(authority.substringAfterLast('@'))
        rest.substringAfter('/', "").split('/').filter(String::isNotEmpty)
            .forEach { builder.appendPath(it) }
        val uri = builder.build()
        if ('@' in authority) {
            val login = authority.substringBeforeLast('@')
            NasCredentials(context).save(
                credentialHost(uri),
                shareKey(uri),
                login.substringBefore(':'),
                login.substringAfter(':', ""),
            )
        }
        return uri.toString()
    }
}

/** One open file on the NAS: block cache, read-ahead and silent reconnect. */
internal class NasFile(private val context: Context, private val uri: Uri) {
    private class Handle(val fs: RemoteFs, val reader: RemoteReader)

    private val blocks = LinkedHashMap<Long, Future<ByteArray>>(16, 0.75f, true)
    private var handle: Handle? = null

    @Volatile
    private var closed = false

    /** SFTP and FTP are one ordered stream, so their blocks load one at a time. */
    private val serial: ExecutorService? =
        if (uri.scheme?.lowercase() in setOf("sftp", "ftp", "ftps")) {
            Executors.newSingleThreadExecutor()
        } else {
            null
        }

    val size: Long by lazy { current().reader.size }

    fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        val index = position / BLOCK
        if (serial != null) dropStale(index)
        val wanted = block(index)
        for (ahead in 1..READ_AHEAD) {
            if ((index + ahead) * BLOCK < size) block(index + ahead)
        }
        val data = try {
            wanted.get()
        } catch (e: InterruptedException) {
            throw InterruptedIOException()
        } catch (e: java.util.concurrent.CancellationException) {
            return read(position, buffer, offset, length)
        } catch (e: ExecutionException) {
            synchronized(blocks) { if (blocks[index] === wanted) blocks.remove(index) }
            throw IOException("NAS read failed", e.cause)
        }
        val start = (position - index * BLOCK).toInt()
        val count = minOf(length, data.size - start)
        System.arraycopy(data, start, buffer, offset, count)
        return count
    }

    /** Drops unfinished blocks from before a seek, so the wanted one isn't queued behind them. */
    private fun dropStale(index: Long) {
        synchronized(blocks) {
            blocks.entries.removeAll { (key, future) ->
                key !in index..(index + READ_AHEAD) && !future.isDone && future.cancel(false)
            }
        }
    }

    private fun block(index: Long): Future<ByteArray> = synchronized(blocks) {
        blocks[index] ?: (serial ?: io).submit<ByteArray> { load(index) }.also {
            blocks[index] = it
            while (blocks.size > MAX_BLOCKS) blocks.remove(blocks.keys.first())
        }
    }

    private fun load(index: Long): ByteArray {
        val start = index * BLOCK
        val length = minOf(BLOCK.toLong(), size - start).toInt()
        val data = ByteArray(length)
        var filled = 0
        var deadline = SystemClock.elapsedRealtime() + RECONNECT_MS
        var wait = 500L
        while (filled < length) {
            var used: Handle? = null
            try {
                val open = current()
                used = open
                val count = open.reader.read(start + filled, data, filled, length - filled)
                if (count <= 0) throw IOException("The file on the NAS ended early")
                filled += count
                deadline = SystemClock.elapsedRealtime() + RECONNECT_MS
                wait = 500L
            } catch (e: Exception) {
                drop(used)
                if (closed || SystemClock.elapsedRealtime() >= deadline) {
                    throw IOException("NAS connection lost", e)
                }
                Thread.sleep(wait)
                wait = minOf(wait * 2, 4_000L)
            }
        }
        return data
    }

    @Synchronized
    private fun current(): Handle {
        if (closed) throw IOException("NAS file closed")
        return handle ?: connect().also { handle = it }
    }

    @Synchronized
    private fun drop(broken: Handle?) {
        if (broken == null || handle !== broken) return
        handle = null
        io.execute {
            runCatching { broken.reader.close() }
            runCatching { broken.fs.close() }
        }
    }

    private fun connect(): Handle {
        val fs = openRemoteFs(context, uri)
        try {
            return Handle(fs, fs.open(uri))
        } catch (e: Exception) {
            fs.close()
            throw IOException("Could not open the NAS file", e)
        }
    }

    fun close() {
        closed = true
        synchronized(blocks) { blocks.clear() }
        synchronized(this) { drop(handle) }
        serial?.shutdown()
    }

    private companion object {
        const val BLOCK = 1 shl 20
        const val MAX_BLOCKS = 8
        const val READ_AHEAD = 3
        const val RECONNECT_MS = 45_000L
        val io = Executors.newCachedThreadPool()
    }
}

/** Keeps a file open between FFmpeg seeks, which close and reopen the source each time. */
internal object NasPool {
    private class Entry(val file: NasFile) {
        var users = 0
        var closing: ScheduledFuture<*>? = null
    }

    private val entries = HashMap<Uri, Entry>()
    private val timer = Executors.newSingleThreadScheduledExecutor()

    @Synchronized
    fun acquire(context: Context, uri: Uri): NasFile {
        val entry = entries.getOrPut(uri) { Entry(NasFile(context.applicationContext, uri)) }
        entry.closing?.cancel(false)
        entry.users++
        return entry.file
    }

    @Synchronized
    fun release(uri: Uri) {
        val entry = entries[uri] ?: return
        if (--entry.users > 0) return
        entry.closing = timer.schedule({ expire(uri, entry) }, 30, TimeUnit.SECONDS)
    }

    @Synchronized
    private fun expire(uri: Uri, entry: Entry) {
        if (entry.users > 0 || entries[uri] !== entry) return
        entries.remove(uri)
        entry.file.close()
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal class NasDataSource(private val context: Context) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var file: NasFile? = null
    private var position = 0L
    private var remaining = 0L
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val opened = NasPool.acquire(context, dataSpec.uri)
        uri = dataSpec.uri
        file = opened
        val size = try {
            opened.size
        } catch (e: Exception) {
            close()
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
        if (dataSpec.position > size) {
            close()
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        position = dataSpec.position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            size - position
        } else {
            minOf(dataSpec.length, size - position)
        }
        started = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val source = file ?: throw IOException("NAS source is closed")
        val count = source.read(position, buffer, offset, minOf(length.toLong(), remaining).toInt())
        position += count
        remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val open = uri
        if (file != null && open != null) NasPool.release(open)
        file = null
        uri = null
        if (started) {
            started = false
            transferEnded()
        }
    }
}

/** NAS links go to the NAS reader, everything else to Media3's usual sources. */
@androidx.annotation.OptIn(UnstableApi::class)
private class EsperDataSource(
    private val standard: DataSource,
    private val nas: DataSource,
) : DataSource {
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        standard.addTransferListener(transferListener)
        nas.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val source = if (isNasUri(dataSpec.uri.toString())) nas else standard
        active = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull(active).read(buffer, offset, length)

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        active?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            active?.close()
        } finally {
            active = null
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
class EsperDataSourceFactory(context: Context) : DataSource.Factory {
    private val appContext = context.applicationContext
    private val standard = DefaultDataSource.Factory(appContext)

    override fun createDataSource(): DataSource =
        EsperDataSource(standard.createDataSource(), NasDataSource(appContext))
}