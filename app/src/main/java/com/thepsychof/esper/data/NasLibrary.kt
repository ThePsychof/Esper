package com.thepsychof.esper.data

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.UUID
import android.os.SystemClock
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import javax.net.SocketFactory

internal const val NAS_HIDDEN = "hidden"

sealed interface NasScan {
    data class Running(val found: Int) : NasScan
    data class Failed(val message: String) : NasScan
}

internal fun nasErrorMessage(error: Throwable): String {
    val details = generateSequence(error) { it.cause }.joinToString(" ") { it.toString() }
    fun has(vararg words: String) = words.any { details.contains(it, ignoreCase = true) }
    return when {
        has("IDENTITY_CHANGED", "HostKey has been changed") ->
            "The server's identity changed. If you expected this, add it again."
        has("port < 1024", "AUTH_TOOWEAK") -> "Allow this phone: add 'insecure' to the NFS export."
        has("LOGIN_FAILED", "STATUS_LOGON_FAILURE", "Auth fail", "USERAUTH") -> "Wrong user or password."
        has("STATUS_BAD_NETWORK_NAME", "NOENT") -> "No share or export with that name."
        has("STATUS_ACCESS_DENIED", "ACCES") -> "Access denied. Check the permissions or login."
        has("UnknownHost", "ConnectException", "Timeout", "NETWORK_ERROR") ->
            "Can't reach the server. Check the address and Wi-Fi."
        else -> "Couldn't connect to the server."
    }
}

object NasLibrary {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val videoExtensions = setOf(
        "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v",
        "ts", "m2ts", "mpg", "mpeg", "ogv", "3gp",
    )
    private val skippedFolders = setOf("sample", "samples", "extras", "featurettes", "@eadir", "#recycle")

    private class Found(val uri: String, val name: String, val size: Long, val modified: Long)
    private class Dir(val keys: List<String>, val names: List<String>)

    /** When each folder was last walked successfully. */
    private val recentWalks = ConcurrentHashMap<Long, Long>()

    private val _scans = MutableStateFlow(emptyMap<Long, NasScan>())
    val scans = _scans.asStateFlow()

    private fun setScan(id: Long, scan: NasScan?) {
        _scans.update { if (scan == null) it - id else it + (id to scan) }
    }

    fun folderUri(
        protocol: NasProtocol,
        authority: String,
        path: List<String>,
        description: String? = null,
    ): Uri {
        val builder = Uri.Builder().scheme(protocol.scheme).encodedAuthority(authority)
        path.forEach { builder.appendPath(it) }
        description?.let { builder.appendQueryParameter("d", it) }
        return builder.build()
    }

    private fun isListable(name: String): Boolean =
        !name.startsWith(".") && !name.startsWith("$")

    suspend fun subfolders(
        context: Context,
        uri: Uri,
        login: Pair<String, String>? = null,
    ): List<RemoteEntry> = withContext(Dispatchers.IO) {
        openRemoteFs(context, uri, login).use { fs ->
            fs.list(uri.pathSegments)
                .filter { it.isDirectory && isListable(it.name) }
                .sortedBy { it.name.lowercase() }
        }
    }

    /** Runs outside the screen's scope, so leaving Library doesn't cancel the first scan. */
    fun add(context: Context, uri: Uri, name: String, onDone: () -> Unit) {
        val appContext = context.applicationContext
        scope.launch {
            val dao = EsperDatabase.getInstance(appContext).selectedFolderDao()
            val id = dao.findByTreeUri(uri.toString())?.id ?: dao.insert(
                SelectedFolder(
                    treeUri = uri.toString(),
                    displayName = name,
                    addedAt = System.currentTimeMillis(),
                ),
            )
            rescan(appContext, id, onDone)
        }
    }

    fun rescan(context: Context, id: Long, onDone: () -> Unit) {
        val appContext = context.applicationContext
        recentWalks.remove(id)
        setScan(id, NasScan.Running(0))
        scope.launch {
            try {
                LibraryRepository(appContext, EsperDatabase.getInstance(appContext)).scanNas(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("EsperNas", "NAS scan failed", e)
                setScan(id, NasScan.Failed(nasErrorMessage(e)))
            }
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun rename(context: Context, id: Long, name: String) {
        val appContext = context.applicationContext
        scope.launch {
            EsperDatabase.getInstance(appContext).selectedFolderDao().updateDisplayName(id, name)
        }
    }

    suspend fun isNasFile(context: Context, fileId: Long): Boolean =
        EsperDatabase.getInstance(context).mediaFileDao().findById(fileId)
            ?.let { isNasUri(it.contentUri) } == true

    suspend fun isReachable(context: Context, uri: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(uri)
            val host = requireNotNull(parsed.host)
            val port = parsed.port.takeIf { it > 0 } ?: requireNotNull(NasProtocol.of(parsed.scheme)).port
            val network = lanNetwork(context)
            val address = network?.getByName(host) ?: InetAddress.getByName(host)
            (network?.socketFactory ?: SocketFactory.getDefault()).createSocket().use {
                it.connect(InetSocketAddress(address, port), 2_000)
            }
        }.isSuccess
    }

    /** "Show/Season 2/05.mkv" has no title of its own, so take it from the folders. */
    private fun displayName(dirs: List<String>, name: String): String {
        val season = dirs.lastOrNull()
            ?.let { Regex("""(?i)^(?:season|s)[ ._-]*(\d{1,2})$""").find(it) }
            ?.groupValues?.get(1)?.toInt() ?: return name
        val show = dirs.getOrNull(dirs.size - 2) ?: return name
        val episode = Regex("""(?i)^(?:episode|ep|e)?[ ._-]*(\d{1,3})(?!\d)""").find(name)
            ?.groupValues?.get(1)?.toInt() ?: return name
        return "%s S%02dE%02d.%s".format(show, season, episode, name.substringAfterLast('.'))
    }

    internal suspend fun index(context: Context, database: EsperDatabase, folder: SelectedFolder) {
        // The refresh that follows "Add" or "Rescan" shouldn't walk the same drive again.
        val last = recentWalks[folder.id]
        if (last != null && SystemClock.elapsedRealtime() - last < 30_000) {
            setScan(folder.id, null)
            return
        }
        setScan(folder.id, NasScan.Running(0))
        try {
            if (!isReachable(context, folder.treeUri)) throw java.io.IOException("Timeout: NAS unreachable")
            scanFolder(context, database, folder)
            recentWalks[folder.id] = SystemClock.elapsedRealtime()
            setScan(folder.id, null)
        } catch (e: CancellationException) {
            setScan(folder.id, null)
            throw e
        } catch (e: Exception) {
            setScan(folder.id, NasScan.Failed(nasErrorMessage(e)))
            throw e
        }
    }

    private suspend fun scanFolder(context: Context, database: EsperDatabase, folder: SelectedFolder) {
        val root = Uri.parse(folder.treeUri)
        val protocol = requireNotNull(NasProtocol.of(root.scheme))
        val dlna = protocol == NasProtocol.DLNA
        val found = LinkedHashMap<String, Found>()
        val visited = hashSetOf<String>()
        var complete = true
        openRemoteFs(context, root).use { fs ->
            // SFTP and FTP share one connection, so they list one folder at a time.
            val oneAtATime = protocol == NasProtocol.SFTP ||
                protocol == NasProtocol.FTP || protocol == NasProtocol.FTPS
            val pool = Executors.newFixedThreadPool(if (oneAtATime) 1 else 6)
            try {
                var level = listOf(Dir(root.pathSegments, if (dlna) emptyList() else root.pathSegments))
                var depth = 0
                while (level.isNotEmpty()) {
                    val listings = pool.invokeAll(level.map { dir -> Callable { fs.list(dir.keys) } })
                    val next = mutableListOf<Dir>()
                    level.zip(listings).forEach { (dir, listing) ->
                        val items = try {
                            listing.get()
                        } catch (e: ExecutionException) {
                            if (depth == 0) throw e
                            complete = false
                            return@forEach
                        }
                        items.forEach items@{ item ->
                            val name = item.name
                            if (!isListable(name)) return@items
                            if (item.isDirectory) {
                                // DLNA servers show the same folders under several views.
                                if (depth < 8 && name.lowercase() !in skippedFolders &&
                                    (!dlna || visited.add(item.key))
                                ) {
                                    next += Dir(dir.keys + item.key, dir.names + name)
                                }
                            } else if (name.substringAfterLast('.', "").lowercase() in videoExtensions &&
                                !name.substringBeforeLast('.').lowercase().endsWith("sample")
                            ) {
                                val uri = item.uri ?: folderUri(
                                    protocol,
                                    root.encodedAuthority.orEmpty(),
                                    dir.keys + item.key,
                                ).toString()
                                found[uri] = Found(uri, displayName(dir.names, name), item.size, item.modified)
                            }
                        }
                    }
                    setScan(folder.id, NasScan.Running(found.size))
                    level = next
                    depth++
                }
            } finally {
                pool.shutdown()
            }
        }

        val dao = database.mediaFileDao()
        val existing = dao.getForFolder(folder.id)
        val byUri = existing.associateBy { it.contentUri }
        val foundUris = found.keys
        val moved = existing.filterNot { it.contentUri in foundUris }.toMutableList()
        val scanId = UUID.randomUUID().toString()
        val rows = found.values.mapNotNull { item ->
            val old = byUri[item.uri]
                ?: moved.firstOrNull { it.sizeBytes == item.size && it.displayName == item.name }
                    ?.also { moved.remove(it) }
            if (old?.lastSeenScanId == NAS_HIDDEN) return@mapNotNull null
            val base = old ?: MediaFile(
                folderId = folder.id,
                contentUri = item.uri,
                displayName = item.name,
                mimeType = null,
                sizeBytes = item.size,
                lastModified = item.modified,
                lastSeenScanId = scanId,
            )
            base.copy(
                contentUri = item.uri,
                displayName = item.name,
                mimeType = MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(item.name.substringAfterLast('.').lowercase()) ?: "video/*",
                sizeBytes = item.size,
                lastModified = item.modified,
                lastSeenScanId = scanId,
                isAvailable = true,
            )
        }
        database.withTransaction {
            dao.upsertAll(rows)
            // A half-finished walk must never make files disappear.
            if (complete) dao.markNotSeenInScan(folder.id, scanId)
            database.selectedFolderDao().updateLastScannedAt(folder.id, System.currentTimeMillis())
        }
    }
}

object NasStatus {
    private val _offline = MutableStateFlow(emptySet<Long>())
    val offline = _offline.asStateFlow()

    suspend fun check(context: Context) {
        val folders = EsperDatabase.getInstance(context).selectedFolderDao().getAll()
            .filter { isNasUri(it.treeUri) }
        // Checked together, so several sleeping drives don't add up their timeouts.
        _offline.value = coroutineScope {
            folders.map { async { it.id to NasLibrary.isReachable(context, it.treeUri) } }.awaitAll()
        }.filterNot { it.second }.mapTo(hashSetOf()) { it.first }
    }
}