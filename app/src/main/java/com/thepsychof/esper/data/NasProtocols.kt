package com.thepsychof.esper.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import com.emc.ecs.nfsclient.mount.MountException
import com.emc.ecs.nfsclient.nfs.io.Nfs3File
import com.emc.ecs.nfsclient.nfs.nfs3.Nfs3
import com.emc.ecs.nfsclient.rpc.CredentialUnix
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import okhttp3.Credentials
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPSClient
import org.w3c.dom.Element
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.EnumSet
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import javax.xml.parsers.DocumentBuilderFactory
import com.hierynomus.smbj.share.File as SmbFile

enum class NasProtocol(val scheme: String, val label: String, val port: Int, val pathHint: String) {
    SMB("smb", "SMB", 445, "Share name"),
    NFS("nfs", "NFS", 2049, "Export path (/volume1/media)"),
    SFTP("sftp", "SFTP", 22, "Start folder (optional)"),
    FTP("ftp", "FTP", 21, "Start folder (optional)"),
    FTPS("ftps", "FTPS", 21, "Start folder (optional)"),
    DAV("dav", "WebDAV", 80, "WebDAV path (optional)"),
    DAVS("davs", "WebDAV HTTPS", 443, "WebDAV path (optional)"),
    DLNA("dlna", "DLNA", 80, "");

    companion object {
        fun of(scheme: String?): NasProtocol? = entries.firstOrNull { it.scheme.equals(scheme, true) }
    }
}

fun isNasUri(uri: String): Boolean =
    "://" in uri && NasProtocol.of(uri.substringBefore("://")) != null

/** Wi-Fi or Ethernet, so NAS traffic doesn't go over mobile data or a VPN. */
internal fun lanNetwork(context: Context): Network? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    return manager.allNetworks.firstOrNull { network ->
        val caps = manager.getNetworkCapabilities(network) ?: return@firstOrNull false
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    }
}

/** A folder or file on a server. [key] is what the path uses, [name] is what people read. */
class RemoteEntry(
    val name: String,
    val key: String,
    val isDirectory: Boolean,
    val size: Long = 0,
    val modified: Long = 0,
    /** Set when the file's address isn't simply its path (DLNA). */
    val uri: String? = null,
)

internal interface RemoteReader : Closeable {
    val size: Long
    fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int
    override fun close() = Unit
}

internal interface RemoteFs : Closeable {
    fun list(path: List<String>): List<RemoteEntry>
    fun open(uri: Uri): RemoteReader
}

internal fun openRemoteFs(context: Context, uri: Uri, newLogin: Pair<String, String>? = null): RemoteFs {
    val protocol = NasProtocol.of(uri.scheme) ?: throw IOException("Unknown NAS protocol")
    val login = newLogin ?: NasCredentials(context).read(credentialHost(uri), shareKey(uri))
    return try {
        when (protocol) {
            NasProtocol.SMB -> SmbFs(context, uri, login)
            NasProtocol.NFS -> NfsFs(context, uri, login)
            NasProtocol.SFTP -> SftpFs(context, uri, login)
            NasProtocol.FTP, NasProtocol.FTPS -> FtpFs(context, uri, login)
            NasProtocol.DAV, NasProtocol.DAVS -> DavFs(context, uri, login)
            NasProtocol.DLNA -> DlnaFs(context, uri)
        }
    } catch (e: Exception) {
        throw IOException("Could not connect to the NAS", e)
    }
}

/** SMB keeps the old key, so logins saved earlier still work. */
internal fun credentialHost(uri: Uri): String {
    val host = uri.host.orEmpty()
    return if (uri.scheme.equals("smb", true)) host else "${uri.scheme?.lowercase()}~$host"
}

internal fun shareKey(uri: Uri): String = uri.pathSegments.firstOrNull().orEmpty()

private fun resolve(network: Network?, host: String): String =
    network?.getByName(host)?.hostAddress ?: host

private fun Uri.portOr(default: Int) = port.takeIf { it > 0 } ?: default

private fun hostOf(uri: Uri): String = uri.host ?: throw IOException("The NAS link has no address")

/** Trust on first use for SSH keys and self-signed certificates. */
internal class NasTrust(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nas_trust", 0)

    private fun fingerprint(identity: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(identity).joinToString("") { "%02x".format(it) }

    /** True only for an identity saved earlier; never saves one. */
    fun isPinned(id: String, identity: ByteArray): Boolean =
        prefs.getString(id, null) == fingerprint(identity)

    @Synchronized
    fun matches(id: String, identity: ByteArray): Boolean {
        val print = fingerprint(identity)
        val known = prefs.getString(id, null)
        if (known == null) prefs.edit().putString(id, print).apply()
        return known == null || known == print
    }

    fun rememberValidCertificate(host: String) {
        if (!hasValidCertificate(host)) prefs.edit().putBoolean("ca:$host", true).apply()
    }

    fun hasValidCertificate(host: String): Boolean = prefs.getBoolean("ca:$host", false)

    fun forget(host: String) {
        prefs.edit().remove("ssh:$host").remove("tls:$host").remove("ca:$host").apply()
    }
}

private fun pinnedTrust(context: Context, host: String, alwaysPin: Boolean): X509TrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    val system = factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    return object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
            system.checkClientTrusted(chain, authType)

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            val trust = NasTrust(context)
            if (!alwaysPin) {
                if (runCatching { system.checkServerTrusted(chain, authType) }.isSuccess) {
                    trust.rememberValidCertificate(host)
                    return
                }
                if (trust.hasValidCertificate(host) && !trust.isPinned("tls:$host", chain[0].encoded)) {
                    throw CertificateException("IDENTITY_CHANGED")
                }
            }
            if (!trust.matches("tls:$host", chain[0].encoded)) {
                throw CertificateException("IDENTITY_CHANGED")
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
    }
}

// ---------------------------------------------------------------- SMB

private class SmbFs(context: Context, uri: Uri, login: Pair<String, String>?) : RemoteFs {
    private val client: SMBClient
    private val share: DiskShare

    init {
        val network = lanNetwork(context)
        val config = SmbConfig.builder()
            .withSecurityProvider(BCSecurityProvider())
            .withTimeout(10, TimeUnit.SECONDS)
        network?.let { config.withSocketFactory(it.socketFactory) }
        client = SMBClient(config.build())
        try {
            val connection = client.connect(resolve(network, hostOf(uri)), uri.portOr(445))
            val auth = if (login == null) {
                AuthenticationContext.guest()
            } else {
                AuthenticationContext(login.first, login.second.toCharArray(), "")
            }
            val name = uri.pathSegments.firstOrNull() ?: throw IOException("The NAS link has no share")
            share = connection.authenticate(auth).connectShare(name) as DiskShare
        } catch (e: Exception) {
            runCatching { client.close() }
            throw e
        }
    }

    override fun list(path: List<String>): List<RemoteEntry> =
        share.list(path.drop(1).joinToString("\\")).map {
            RemoteEntry(
                name = it.fileName,
                key = it.fileName,
                isDirectory = it.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L,
                size = it.endOfFile,
                modified = it.lastWriteTime.toEpochMillis(),
            )
        }

    override fun open(uri: Uri): RemoteReader {
        val file: SmbFile = share.openFile(
            uri.pathSegments.drop(1).joinToString("\\"),
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )
        return object : RemoteReader {
            override val size = file.fileInformation.standardInformation.endOfFile
            override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int) =
                file.read(buffer, position, offset, length)
        }
    }

    override fun close() {
        runCatching { client.close() }
    }
}

// ---------------------------------------------------------------- NFS v3

/** The first path segment is the export; "uid" or "uid:gid" may be given as the user. */
private class NfsFs(context: Context, uri: Uri, login: Pair<String, String>?) : RemoteFs {
    private val nfs: Nfs3

    /** How many leading path segments make up the export. */
    private val exportDepth: Int

    init {
        val segments = uri.pathSegments
        val ids = login?.first.orEmpty().split(':')
        val uid = ids[0].toIntOrNull() ?: 0
        val gid = ids.getOrNull(1)?.toIntOrNull() ?: uid
        val server = resolve(lanNetwork(context), hostOf(uri))
        var mounted: Nfs3? = null
        var failure: MountException? = null
        var depth = 0
        // Library links keep the export in one segment; typed links may split it.
        while (mounted == null && depth < segments.size) {
            depth++
            try {
                mounted = Nfs3(
                    server,
                    "/" + segments.take(depth).joinToString("/").trim('/'),
                    CredentialUnix(uid, gid, null),
                    3,
                )
            } catch (e: MountException) {
                failure = e
            }
        }
        nfs = mounted ?: throw failure ?: IOException("The NAS link has no export")
        exportDepth = depth
    }

    private fun file(path: List<String>) =
        Nfs3File(nfs, "/" + path.drop(exportDepth).joinToString("/"))

    override fun list(path: List<String>): List<RemoteEntry> =
        file(path).list().filterNot { it == "." || it == ".." }.mapNotNull { name ->
            runCatching {
                val child = file(path + name)
                val directory = child.isDirectory
                RemoteEntry(
                    name = name,
                    key = name,
                    isDirectory = directory,
                    size = if (directory) 0 else child.length(),
                    modified = child.lastModified(),
                )
            }.getOrNull()
        }

    override fun open(uri: Uri): RemoteReader {
        val file = file(uri.pathSegments)
        return object : RemoteReader {
            override val size = file.length()
            override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int) =
                file.read(position, minOf(length, 256 * 1024), buffer, offset).bytesRead
        }
    }

    override fun close() = Unit
}

// ---------------------------------------------------------------- SFTP

private class SftpFs(context: Context, uri: Uri, login: Pair<String, String>?) : RemoteFs {
    private val session: Session
    private val channel: ChannelSftp

    init {
        val host = hostOf(uri)
        val network = lanNetwork(context)
        val (user, password) = login ?: throw IOException("LOGIN_FAILED")
        val trust = NasTrust(context)
        val jsch = JSch()
        jsch.hostKeyRepository = object : HostKeyRepository {
            override fun check(name: String?, key: ByteArray): Int =
                if (trust.matches("ssh:$host", key)) HostKeyRepository.OK else HostKeyRepository.CHANGED

            override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit
            override fun remove(name: String?, type: String?) = Unit
            override fun remove(name: String?, type: String?, key: ByteArray?) = Unit
            override fun getKnownHostsRepositoryID() = "esper"
            override fun getHostKey(): Array<HostKey> = emptyArray()
            override fun getHostKey(name: String?, type: String?): Array<HostKey> = emptyArray()
        }
        session = jsch.getSession(user, host, uri.portOr(22))
        session.setPassword(password.toByteArray(Charsets.UTF_8))
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("PreferredAuthentications", "password,keyboard-interactive")
        session.setSocketFactory(object : com.jcraft.jsch.SocketFactory {
            override fun createSocket(name: String, port: Int): Socket {
                val socket = (network?.socketFactory ?: SocketFactory.getDefault()).createSocket()
                socket.connect(InetSocketAddress(resolve(network, name), port), 10_000)
                return socket
            }

            override fun getInputStream(socket: Socket) = socket.getInputStream()
            override fun getOutputStream(socket: Socket) = socket.getOutputStream()
        })
        try {
            session.connect(10_000)
            session.timeout = 20_000
            channel = session.openChannel("sftp") as ChannelSftp
            channel.setBulkRequests(64)
            channel.connect(10_000)
        } catch (e: Exception) {
            session.disconnect()
            throw e
        }
    }

    private fun path(segments: List<String>) = "/" + segments.joinToString("/")

    /** JSch treats these characters as wildcards. */
    private fun literal(path: String) =
        path.replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?")

    override fun list(path: List<String>): List<RemoteEntry> {
        val folder = path(path)
        return channel.ls(literal(folder))
            .filterNot { it.filename == "." || it.filename == ".." }
            .mapNotNull { item ->
                var attrs = item.attrs
                if (attrs.isLink) {
                    attrs = runCatching { channel.stat(literal(path(path + item.filename))) }
                        .getOrNull() ?: return@mapNotNull null
                }
                RemoteEntry(item.filename, item.filename, attrs.isDir, attrs.size, attrs.mTime * 1000L)
            }
    }

    override fun open(uri: Uri): RemoteReader {
        val remote = literal(path(uri.pathSegments))
        val length = channel.stat(remote).size
        return object : RemoteReader {
            private var stream: InputStream? = null
            private var next = -1L
            override val size = length

            override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
                if (stream == null || next != position) {
                    stream?.close()
                    stream = channel.get(remote, null, position)
                    next = position
                }
                val count = checkNotNull(stream).read(buffer, offset, length)
                if (count > 0) next += count
                return count
            }
        }
    }

    override fun close() {
        session.disconnect()
    }
}

// ---------------------------------------------------------------- FTP / FTPS

private class FtpFs(
    private val context: Context,
    private val root: Uri,
    private val login: Pair<String, String>?,
) : RemoteFs {
    private val client = connect()
    private val readers = mutableListOf<Closeable>()

    private fun connect(): FTPClient {
        val host = hostOf(root)
        val port = root.portOr(21)
        val secure = root.scheme.equals("ftps", true)
        val ftp = if (secure) {
            FTPSClient(port == 990).apply { trustManager = pinnedTrust(context, host, true) }
        } else {
            FTPClient()
        }
        val network = lanNetwork(context)
        network?.let { ftp.setSocketFactory(it.socketFactory) }
        ftp.connectTimeout = 10_000
        ftp.defaultTimeout = 20_000
        ftp.controlEncoding = "UTF-8"
        ftp.setAutodetectUTF8(true)
        try {
            ftp.connect(resolve(network, host), port)
            ftp.soTimeout = 20_000
            val (user, password) = login ?: ("anonymous" to "anonymous@")
            if (!ftp.login(user, password)) throw IOException("LOGIN_FAILED")
            if (ftp is FTPSClient) {
                ftp.execPBSZ(0)
                ftp.execPROT("P")
            }
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)
            ftp.setDataTimeout(Duration.ofSeconds(20))
        } catch (e: Exception) {
            runCatching { ftp.disconnect() }
            throw e
        }
        return ftp
    }

    private fun path(segments: List<String>): String {
        if (segments.any { segment -> segment.any { it == '\r' || it == '\n' || it == '\u0000' } }) {
            throw IOException("Invalid file name")
        }
        return "/" + segments.joinToString("/")
    }

    override fun list(path: List<String>): List<RemoteEntry> {
        if (!client.changeWorkingDirectory(path(path))) throw IOException("Folder not found")
        return client.listFiles().filterNotNull()
            .filterNot { it.name == "." || it.name == ".." }
            .map {
                RemoteEntry(it.name, it.name, it.isDirectory, it.size, it.timestamp?.timeInMillis ?: 0)
            }
    }

    override fun open(uri: Uri): RemoteReader {
        val remote = path(uri.pathSegments)
        val length = if (client.sendCommand("SIZE", remote) == 213) {
            client.replyString.trim().substringAfterLast(' ').toLong()
        } else {
            client.listFiles(remote).firstOrNull()?.size ?: throw IOException("File not found")
        }
        val reader = object : RemoteReader {
            private var data: FTPClient? = null
            private var stream: InputStream? = null
            private var next = -1L
            override val size = length

            override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
                if (stream == null || next != position) {
                    close()
                    // A fresh connection per seek: aborting a transfer is unreliable across servers.
                    val ftp = connect().also { data = it }
                    ftp.restartOffset = position
                    stream = ftp.retrieveFileStream(remote) ?: throw IOException("FTP read refused")
                    next = position
                }
                val count = checkNotNull(stream).read(buffer, offset, length)
                if (count > 0) next += count
                return count
            }

            override fun close() {
                val old = data
                data = null
                stream = null
                runCatching { old?.disconnect() }
            }
        }
        readers += reader
        return reader
    }

    override fun close() {
        readers.forEach { runCatching { it.close() } }
        runCatching { client.disconnect() }
    }
}

// ---------------------------------------------------------------- HTTP (WebDAV and DLNA)

// CodeQL alerts #10 and #11 (java/android/missing-certificate-pinning): these connections go
// to user-configured LAN hosts (NAS devices, media servers) whose addresses and certificates
// are not known at build time. Static certificate pinning is architecturally impossible here.
// Security is handled by the NasTrust / lanHttpClient infrastructure, which implements
// certificate pinning for user-added self-signed certificates and enforces TLS for HTTPS
// connections. HTTP connections are intentional for local-network devices that do not have
// valid certificates (plain WebDAV/DLNA over LAN).
internal fun lanHttpClient(context: Context, host: String): OkHttpClient {
    val trust = pinnedTrust(context, host, false)
    val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
    val verifier = HostnameVerifier { name, session ->
        HttpsURLConnection.getDefaultHostnameVerifier().verify(name, session) ||
            NasTrust(context).isPinned("tls:$host", session.peerCertificates[0].encoded)
    }
    val builder = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .sslSocketFactory(ssl.socketFactory, trust)
        .hostnameVerifier(verifier)
    lanNetwork(context)?.let { network ->
        builder.socketFactory(network.socketFactory)
        builder.dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                network.getAllByName(hostname).toList()
        })
    }
    return builder.build()
}

private fun httpCheck(code: Int) {
    if (code == 401 || code == 403) throw IOException("LOGIN_FAILED")
    if (code !in 200..299) throw IOException("HTTP $code")
}

private class HttpReader(
    private val client: OkHttpClient,
    private val url: String,
    private val auth: String?,
) : RemoteReader {
    private fun request(range: String) = Request.Builder().url(url)
        .header("Range", range)
        .header("Accept-Encoding", "identity")
        .apply { auth?.let { header("Authorization", it) } }
        .build()

    override val size: Long = client.newCall(request("bytes=0-0")).execute().use { response ->
        httpCheck(response.code)
        response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
            ?: response.body.contentLength().takeIf { it >= 0 && response.code == 200 }
            ?: throw IOException("The server didn't report a file size")
    }

    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        val range = "bytes=$position-${position + length - 1}"
        return client.newCall(request(range)).execute().use { response ->
            httpCheck(response.code)
            if (response.code != 206 && position != 0L) throw IOException("The server can't seek")
            val input = response.body.byteStream()
            var filled = 0
            while (filled < length) {
                val count = input.read(buffer, offset + filled, length - filled)
                if (count < 0) break
                filled += count
            }
            filled
        }
    }
}

private const val MAX_XML_BYTES = 8L * 1024 * 1024

private fun Response.boundedText(): String {
    if (body.source().request(MAX_XML_BYTES + 1)) throw IOException("The server reply is too large")
    return body.string()
}

internal fun parseXml(text: String): Element {
    if (text.contains("<!DOCTYPE", ignoreCase = true)) throw IOException("Unsupported XML")
    val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
    return factory.newDocumentBuilder().parse(text.byteInputStream()).documentElement
}

internal fun Element.all(name: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", name)
    return (0 until nodes.length).map { nodes.item(it) as Element }
}

internal fun Element.text(name: String): String? = all(name).firstOrNull()?.textContent?.trim()

private class DavFs(context: Context, root: Uri, login: Pair<String, String>?) : RemoteFs {
    private val secure = root.scheme.equals("davs", true)
    private val host = hostOf(root)
    private val port = root.portOr(if (secure) 443 else 80)
    private val client = lanHttpClient(context, host)
    private val auth = login?.let { Credentials.basic(it.first, it.second, Charsets.UTF_8) }

    private fun url(path: List<String>, directory: Boolean): HttpUrl =
        HttpUrl.Builder().scheme(if (secure) "https" else "http").host(host).port(port).apply {
            path.forEach { addPathSegment(it) }
            if (directory && path.isNotEmpty()) addPathSegment("")
        }.build()

    override fun list(path: List<String>): List<RemoteEntry> {
        val folder = url(path, true)
        val body = "<?xml version=\"1.0\"?><propfind xmlns=\"DAV:\"><allprop/></propfind>"
        val request = Request.Builder().url(folder)
            .method("PROPFIND", body.toRequestBody())
            .header("Depth", "1")
            .apply { auth?.let { header("Authorization", it) } }
            .build()
        val xml = client.newCall(request).execute().use {
            httpCheck(it.code)
            it.boundedText()
        }
        val own = folder.pathSegments.filter(String::isNotEmpty)
        return parseXml(xml).all("response").mapNotNull { item ->
            val segments = item.text("href")?.let { folder.resolve(it) }
                ?.pathSegments?.filter(String::isNotEmpty) ?: return@mapNotNull null
            if (segments == own || segments.isEmpty()) return@mapNotNull null
            val name = segments.last()
            RemoteEntry(
                name = name,
                key = name,
                isDirectory = item.all("collection").isNotEmpty(),
                size = item.text("getcontentlength")?.toLongOrNull() ?: 0,
                modified = item.text("getlastmodified")?.let {
                    runCatching {
                        ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME)
                            .toInstant().toEpochMilli()
                    }.getOrNull()
                } ?: 0,
            )
        }
    }

    override fun open(uri: Uri): RemoteReader =
        HttpReader(client, url(uri.pathSegments, false).toString(), auth)

    override fun close() = Unit
}

// ---------------------------------------------------------------- UPnP / DLNA

/** Folder links are dlna://host:port/<object ids>?d=<device description path>. */
private class DlnaFs(context: Context, private val root: Uri) : RemoteFs {
    private val client = lanHttpClient(context, hostOf(root))

    private val controlUrl: String by lazy {
        val description = root.getQueryParameter("d")?.takeIf { it.startsWith("/") } ?: "/"
        val location = "http://${root.encodedAuthority}$description"
        val request = Request.Builder().url(location).build()
        val xml = client.newCall(request).execute().use {
            httpCheck(it.code)
            it.boundedText()
        }
        val device = parseXml(xml)
        val service = device.all("service")
            .firstOrNull { "ContentDirectory" in it.text("serviceType").orEmpty() }
            ?: throw IOException("This device doesn't share media")
        val base = device.text("URLBase")?.takeIf(String::isNotBlank) ?: location
        java.net.URL(java.net.URL(base), service.text("controlURL").orEmpty()).toString()
    }

    private fun browse(id: String, start: Int): Element {
        val type = "urn:schemas-upnp-org:service:ContentDirectory:1"
        val safeId = id.replace("&", "&amp;").replace("<", "&lt;")
        val body = "<?xml version=\"1.0\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>" +
            "<u:Browse xmlns:u=\"$type\"><ObjectID>$safeId</ObjectID>" +
            "<BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>" +
            "<StartingIndex>$start</StartingIndex><RequestedCount>200</RequestedCount>" +
            "<SortCriteria></SortCriteria></u:Browse></s:Body></s:Envelope>"
        val request = Request.Builder().url(controlUrl)
            .header("SOAPACTION", "\"$type#Browse\"")
            .post(body.toByteArray().toRequestBody())
            .header("Content-Type", "text/xml; charset=\"utf-8\"")
            .build()
        return client.newCall(request).execute().use {
            httpCheck(it.code)
            parseXml(it.boundedText())
        }
    }

    override fun list(path: List<String>): List<RemoteEntry> {
        val id = path.lastOrNull() ?: "0"
        val found = mutableListOf<RemoteEntry>()
        var start = 0
        while (true) {
            val answer = browse(id, start)
            val didl = parseXml(answer.text("Result") ?: break)
            didl.all("container").forEach {
                val key = it.getAttribute("id")
                found += RemoteEntry(it.text("title") ?: key, key, true)
            }
            didl.all("item").forEach { item ->
                val resource = item.all("res").firstOrNull {
                    ":video/" in it.getAttribute("protocolInfo") &&
                        it.textContent.trim().startsWith("http://")
                } ?: return@forEach
                val mime = resource.getAttribute("protocolInfo").split(':').getOrElse(2) { "" }
                val key = item.getAttribute("id")
                found += RemoteEntry(
                    name = fileName(item.text("title") ?: key, mime),
                    key = key,
                    isDirectory = false,
                    size = resource.getAttribute("size").toLongOrNull() ?: 0,
                    uri = "dlna://" + resource.textContent.trim().substringAfter("://"),
                )
            }
            val returned = answer.text("NumberReturned")?.toIntOrNull() ?: 0
            start += returned
            if (returned == 0 || start >= (answer.text("TotalMatches")?.toIntOrNull() ?: 0)) break
        }
        return found
    }

    private fun fileName(title: String, mime: String): String {
        val extension = when {
            "matroska" in mime || "mkv" in mime -> "mkv"
            "avi" in mime || "msvideo" in mime -> "avi"
            "quicktime" in mime -> "mov"
            "mp2t" in mime || "mpegts" in mime || "vnd.dlna" in mime -> "ts"
            "mpeg" in mime -> "mpg"
            "webm" in mime -> "webm"
            "wmv" in mime -> "wmv"
            else -> "mp4"
        }
        val known = listOf("mkv", "mp4", "avi", "mov", "ts", "m2ts", "mpg", "webm", "wmv", "m4v")
        return if (title.substringAfterLast('.', "").lowercase() in known) title else "$title.$extension"
    }

    override fun open(uri: Uri): RemoteReader =
        HttpReader(client, "http://" + uri.toString().substringAfter("://"), null)

    override fun close() = Unit
}