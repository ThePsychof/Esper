package com.thepsychof.esper.data

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import kotlin.coroutines.resume

data class NasFound(
    val protocol: NasProtocol,
    val name: String,
    /** Host, with the port when it isn't the usual one. */
    val host: String,
    val path: String = "",
    /** DLNA only: where the device describes itself. */
    val description: String? = null,
)

private const val SEARCH_MS = 8_000L
private const val MAX_DESCRIPTION_BYTES = 512L * 1024
private const val MAX_DLNA_DEVICES = 32

private val serviceTypes = mapOf(
    "_smb._tcp" to NasProtocol.SMB,
    "_nfs._tcp" to NasProtocol.NFS,
    "_sftp-ssh._tcp" to NasProtocol.SFTP,
    "_ftp._tcp" to NasProtocol.FTP,
    "_webdav._tcp" to NasProtocol.DAV,
    "_webdavs._tcp" to NasProtocol.DAVS,
)

/** Servers announcing themselves: mDNS for file protocols, SSDP for DLNA. */
fun discoverNas(context: Context): Flow<NasFound> = channelFlow {
    launch { runCatching { discoverDlna(context) } }
    discoverServices(context)
}.flowOn(Dispatchers.IO)

private suspend fun ProducerScope<NasFound>.discoverServices(context: Context) {
    val manager = context.getSystemService(NsdManager::class.java) ?: return
    val queue = Channel<Pair<NasProtocol, NsdServiceInfo>>(Channel.UNLIMITED)
    val listeners = serviceTypes.map { (type, protocol) ->
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                queue.trySend(protocol to info)
            }

            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        }
        runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
        listener
    }
    try {
        withTimeoutOrNull(SEARCH_MS) {
            // Older Android can only resolve one service at a time.
            for ((protocol, info) in queue) {
                val resolved = withTimeoutOrNull(3_000) { resolve(manager, info) } ?: continue
                @Suppress("DEPRECATION")
                val address = resolved.host?.hostAddress?.takeIf { ':' !in it } ?: continue
                val port = resolved.port
                val host = if (port > 0 && port != protocol.port) "$address:$port" else address
                val path = resolved.attributes["path"]?.decodeToString().orEmpty().trim('/')
                send(NasFound(protocol, resolved.serviceName, host, path))
            }
        }
    } finally {
        listeners.forEach { runCatching { manager.stopServiceDiscovery(it) } }
    }
}

private suspend fun resolve(manager: NsdManager, info: NsdServiceInfo): NsdServiceInfo? =
    suspendCancellableCoroutine { continuation ->
        @Suppress("DEPRECATION")
        manager.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(failed: NsdServiceInfo, code: Int) {
                if (continuation.isActive) continuation.resume(null)
            }

            override fun onServiceResolved(resolved: NsdServiceInfo) {
                if (continuation.isActive) continuation.resume(resolved)
            }
        })
    }

private fun ProducerScope<NasFound>.discoverDlna(context: Context) {
    val seen = hashSetOf<String>()
    DatagramSocket().use { socket ->
        lanNetwork(context)?.bindSocket(socket)
        socket.soTimeout = 1_000
        val search = (
            "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n" +
                "MX: 2\r\nST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n"
            ).toByteArray()
        val group = InetAddress.getByName("239.255.255.250")
        repeat(2) { socket.send(DatagramPacket(search, search.size, group, 1900)) }
        val end = System.currentTimeMillis() + SEARCH_MS / 2
        val buffer = ByteArray(2048)
        while (isActive && System.currentTimeMillis() < end) {
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
            } catch (e: SocketTimeoutException) {
                continue
            }
            val location = String(packet.data, 0, packet.length).lineSequence()
                .firstOrNull { it.startsWith("location:", ignoreCase = true) }
                ?.substringAfter(':')?.trim() ?: continue
            if (!location.startsWith("http://")) continue
            val url = Uri.parse(location)
            // A device may only describe itself, not send Esper to some other address.
            if (url.host != packet.address.hostAddress) continue
            if (seen.size >= MAX_DLNA_DEVICES || !seen.add(location)) continue
            runCatching {
                val request = Request.Builder().url(location).build()
                val xml = lanHttpClient(context, url.host.orEmpty()).newCall(request)
                    .execute().use {
                        val source = it.body.source()
                        check(!source.request(MAX_DESCRIPTION_BYTES + 1)) { "Description is too large." }
                        source.readUtf8()
                    }
                val name = parseXml(xml).text("friendlyName") ?: url.host.orEmpty()
                val description = url.encodedPath.orEmpty() +
                    (url.encodedQuery?.let { "?$it" } ?: "")
                trySend(
                    NasFound(NasProtocol.DLNA, name, url.encodedAuthority.orEmpty(), description = description),
                )
            }
        }
    }
}