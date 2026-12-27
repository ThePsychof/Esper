package com.thepsychof.esper.party

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Serverless watch party over the local network. The host listens on a TCP port and
 * advertises the room with Android's built-in service discovery; guests connect directly.
 * Both sides send a random nonce, and each connection and direction gets its own key
 * derived from the room code and those nonces. Messages are numbered, so they can't be
 * replayed, reordered or reflected.
 */
object PartySession {
    enum class Role { NONE, HOST, GUEST }

    data class Member(val id: String, val name: String, val isHost: Boolean)
    data class ChatLine(val name: String, val text: String)
    data class Room(val name: String, val host: String, val port: Int)
    data class UiState(
        val role: Role = Role.NONE,
        val connecting: Boolean = false,
        val roomName: String = "",
        val code: String = "",
        val address: String = "",
        val members: List<Member> = emptyList(),
        val chat: List<ChatLine> = emptyList(),
        val error: String? = null,
    )

    data class RemoteState(val at: Long, val playing: Boolean, val force: Boolean, val receivedAt: Long)
    data class Notice(val name: String, val text: String)

    private class Client(val id: String, val socket: Socket, val name: String) {
        val outbox = Channel<String>(64)
    }

    /** One encrypted connection, with a separate key and message counter for each direction. */
    private class Link(
        private val input: DataInputStream,
        private val output: DataOutputStream,
        private val sendKey: SecretKeySpec,
        private val receiveKey: SecretKeySpec,
    ) {
        private var sent = 0L
        private var received = 0L

        @Synchronized
        fun send(text: String) {
            writeFrame(output, crypt(Cipher.ENCRYPT_MODE, sendKey, sent++, text.toByteArray(Charsets.UTF_8)))
        }

        /** Only ever called from the connection's single read loop. */
        fun receive(maxLength: Int = MAX_FRAME): String {
            val data = readFrame(input, maxLength)
            return String(crypt(Cipher.DECRYPT_MODE, receiveKey, received++, data), Charsets.UTF_8)
        }
    }

    const val CODE_LENGTH = 8

    private const val SERVICE_TYPE = "_esperparty._tcp."
    private const val MAX_FRAME = 65_536
    private const val MAX_HELLO_FRAME = 1_024
    private const val MAX_CONNECTIONS = 16
    private const val NONCE_SIZE = 16
    private const val KEY_ITERATIONS = 100_000
    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _rooms = MutableStateFlow<List<Room>>(emptyList())
    val rooms: StateFlow<List<Room>> = _rooms.asStateFlow()
    private val _remote = MutableStateFlow<RemoteState?>(null)
    val remoteState: StateFlow<RemoteState?> = _remote.asStateFlow()
    private val _guestJoined = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val guestJoined: SharedFlow<Unit> = _guestJoined.asSharedFlow()
    private val _notices = MutableSharedFlow<Notice>(extraBufferCapacity = 8)
    val notices: SharedFlow<Notice> = _notices.asSharedFlow()

    @Volatile
    var latencyMs: Long = 0
        private set

    @Volatile private var scope: CoroutineScope? = null
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var guestSocket: Socket? = null
    @Volatile private var guestLink: Link? = null
    @Volatile private var hostName = "Host"
    private val clients = ConcurrentHashMap<String, Client>()
    private val random = SecureRandom()

    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    fun isHost() = _state.value.role == Role.HOST
    fun isGuest() = _state.value.role == Role.GUEST
    fun isActive() = _state.value.role != Role.NONE

    // ---------- Host ----------

    fun startHost(context: Context, roomName: String, displayName: String) {
        leave()
        val app = context.applicationContext
        // Its own thread budget, so party sockets can't starve the rest of the app's IO.
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(MAX_CONNECTIONS * 2 + 4))
        scope = s
        _state.value = UiState(role = Role.HOST, connecting = true, roomName = roomName)
        s.launch {
            try {
                val code = (1..CODE_LENGTH)
                    .map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }
                    .joinToString("")
                val master = deriveKey(code)
                val server = ServerSocket(0)
                if (scope !== s) {
                    server.close()
                    return@launch
                }
                hostName = displayName
                serverSocket = server
                _state.value = UiState(
                    role = Role.HOST,
                    roomName = roomName,
                    code = code,
                    address = (localIpv4() ?: "?") + ":" + server.localPort,
                    members = listOf(Member("host", displayName, true)),
                )
                registerService(app, roomName, server.localPort)
                val connections = AtomicInteger()
                while (isActive) {
                    val socket = server.accept()
                    if (connections.incrementAndGet() > MAX_CONNECTIONS) {
                        connections.decrementAndGet()
                        runCatching { socket.close() }
                        continue
                    }
                    launch {
                        try {
                            handleClient(socket, master, s)
                        } finally {
                            connections.decrementAndGet()
                        }
                    }
                }
            } catch (error: Exception) {
                if (scope === s) fail("Could not start the room: ${error.message ?: "unknown error"}")
            }
        }
    }

    private fun CoroutineScope.handleClient(socket: Socket, master: ByteArray, session: CoroutineScope) {
        var client: Client? = null
        // soTimeout resets on every byte, so the handshake also needs a hard deadline.
        val deadline = launch {
            delay(10_000)
            runCatching { socket.close() }
        }
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 10_000
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
            val hostNonce = newNonce()
            output.write(hostNonce)
            output.flush()
            val guestNonce = ByteArray(NONCE_SIZE)
            input.readFully(guestNonce)
            val link = Link(
                input = input,
                output = output,
                sendKey = sessionKey(master, "host", hostNonce, guestNonce),
                receiveKey = sessionKey(master, "guest", hostNonce, guestNonce),
            )
            val hello = JSONObject(link.receive(MAX_HELLO_FRAME))
            if (hello.optString("t") != "hello" || scope !== session) return
            deadline.cancel()
            val id = UUID.randomUUID().toString().take(8)
            val name = hello.optString("name").trim().take(24).ifBlank { "Guest" }
            val created = Client(id, socket, name)
            client = created
            launch {
                try {
                    for (message in created.outbox) link.send(message)
                } catch (_: Exception) {
                    // The guest went away; closing the socket ends the read loop.
                } finally {
                    runCatching { socket.close() }
                }
            }
            socket.soTimeout = 15_000
            // Queue the welcome before joining the list, so no broadcast can arrive ahead of it.
            sendTo(created, JSONObject().put("t", "welcome").put("id", id).put("room", _state.value.roomName))
            clients[id] = created
            publishMembers()
            _guestJoined.tryEmit(Unit)
            while (true) {
                val message = JSONObject(link.receive())
                when (message.optString("t")) {
                    "ping" -> sendTo(created, JSONObject().put("t", "pong").put("ts", message.optLong("ts")))
                    "chat" -> message.optString("text").trim().take(500).takeIf { it.isNotEmpty() }
                        ?.let { postChat(created.name, it) }
                    "reaction" -> message.optString("emoji").take(8).takeIf { it.isNotEmpty() }
                        ?.let { postReaction(created.name, it) }
                    "bye" -> return
                }
            }
        } catch (_: Exception) {
            // Wrong room code, dropped connection, or timeout: the guest is removed below.
        } finally {
            deadline.cancel()
            client?.let {
                it.outbox.close()
                if (clients.remove(it.id) != null) publishMembers()
            }
            runCatching { socket.close() }
        }
    }

    private fun publishMembers() {
        val list = listOf(Member("host", hostName, true)) +
            clients.values.map { Member(it.id, it.name, false) }
        _state.update { it.copy(members = list) }
        val array = JSONArray()
        list.forEach {
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("host", it.isHost))
        }
        broadcast(JSONObject().put("t", "members").put("members", array))
    }

    private fun postChat(name: String, text: String) {
        _state.update { it.copy(chat = (it.chat + ChatLine(name, text)).takeLast(100)) }
        _notices.tryEmit(Notice(name, text))
        broadcast(JSONObject().put("t", "chat").put("name", name).put("text", text))
    }

    private fun postReaction(name: String, emoji: String) {
        _notices.tryEmit(Notice(name, emoji))
        broadcast(JSONObject().put("t", "reaction").put("name", name).put("emoji", emoji))
    }

    private fun sendTo(client: Client, json: JSONObject) {
        enqueue(client, json.toString())
    }

    private fun broadcast(json: JSONObject) {
        val message = json.toString()
        clients.values.forEach { enqueue(it, message) }
    }

    /** A guest that falls too far behind is dropped instead of stalling everyone else. */
    private fun enqueue(client: Client, message: String) {
        if (client.outbox.trySend(message).isFailure) runCatching { client.socket.close() }
    }

    /** Called by the host's player: play, pause and seek all travel as one state message. */
    fun broadcastState(at: Long, playing: Boolean, force: Boolean) {
        if (!isHost() || clients.isEmpty()) return
        broadcast(JSONObject().put("t", "state").put("at", at).put("playing", playing).put("force", force))
    }

    // ---------- Guest ----------

    fun join(context: Context, host: String, port: Int, code: String, displayName: String) {
        leave()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = s
        _state.value = UiState(role = Role.GUEST, connecting = true, roomName = host)
        s.launch {
            try {
                val master = deriveKey(code)
                if (scope !== s) return@launch
                val socket = Socket()
                guestSocket = socket
                socket.connect(InetSocketAddress(host, port), 5_000)
                socket.tcpNoDelay = true
                socket.soTimeout = 8_000
                val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                val name = displayName.trim().take(24).ifBlank { "Guest" }
                val link: Link
                val welcome: JSONObject
                try {
                    val hostNonce = ByteArray(NONCE_SIZE)
                    input.readFully(hostNonce)
                    val guestNonce = newNonce()
                    output.write(guestNonce)
                    link = Link(
                        input = input,
                        output = output,
                        sendKey = sessionKey(master, "guest", hostNonce, guestNonce),
                        receiveKey = sessionKey(master, "host", hostNonce, guestNonce),
                    )
                    link.send(JSONObject().put("t", "hello").put("name", name).toString())
                    welcome = JSONObject(link.receive())
                } catch (error: IOException) {
                    throw IOException("Wrong room code, the room is closed, or the host has another Esper version.")
                }
                if (welcome.optString("t") != "welcome") throw IOException("Unexpected reply from the room.")
                guestLink = link
                socket.soTimeout = 15_000
                _state.update { it.copy(connecting = false, roomName = welcome.optString("room", host)) }
                launch {
                    while (isActive) {
                        guestSend(JSONObject().put("t", "ping").put("ts", SystemClock.elapsedRealtime()))
                        delay(5_000)
                    }
                }
                while (isActive) {
                    handleGuestMessage(JSONObject(link.receive()))
                }
            } catch (error: Exception) {
                if (scope === s) {
                    fail(
                        when (error) {
                            is IOException -> error.message ?: "Could not reach the room."
                            else -> "Could not join the room."
                        },
                    )
                }
            }
        }
    }

    private fun handleGuestMessage(message: JSONObject) {
        when (message.optString("t")) {
            "members" -> {
                val array = message.optJSONArray("members") ?: return
                val list = (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let {
                        Member(it.optString("id"), it.optString("name"), it.optBoolean("host"))
                    }
                }
                _state.update { it.copy(members = list) }
            }
            "state" -> _remote.value = RemoteState(
                at = message.optLong("at"),
                playing = message.optBoolean("playing"),
                force = message.optBoolean("force"),
                receivedAt = SystemClock.elapsedRealtime(),
            )
            "pong" -> {
                val rtt = SystemClock.elapsedRealtime() - message.optLong("ts")
                if (rtt in 0..5_000) {
                    val half = rtt / 2
                    latencyMs = if (latencyMs == 0L) half else (latencyMs * 7 + half * 3) / 10
                }
            }
            "chat" -> {
                val name = message.optString("name")
                val text = message.optString("text")
                _state.update { it.copy(chat = (it.chat + ChatLine(name, text)).takeLast(100)) }
                _notices.tryEmit(Notice(name, text))
            }
            "reaction" -> _notices.tryEmit(Notice(message.optString("name"), message.optString("emoji")))
            "bye" -> throw IOException("The host closed the room.")
        }
    }

    private fun guestSend(json: JSONObject) {
        val link = guestLink ?: return
        try {
            link.send(json.toString())
        } catch (_: Exception) {
            runCatching { guestSocket?.close() }
        }
    }

    // ---------- Shared ----------

    fun sendChat(text: String) {
        val clean = text.trim().take(500)
        if (clean.isEmpty()) return
        when (_state.value.role) {
            Role.HOST -> scope?.launch { postChat(hostName, clean) }
            Role.GUEST -> scope?.launch { guestSend(JSONObject().put("t", "chat").put("text", clean)) }
            Role.NONE -> Unit
        }
    }

    fun sendReaction(emoji: String) {
        when (_state.value.role) {
            Role.HOST -> scope?.launch { postReaction(hostName, emoji) }
            Role.GUEST -> scope?.launch { guestSend(JSONObject().put("t", "reaction").put("emoji", emoji)) }
            Role.NONE -> Unit
        }
    }

    fun leave() {
        val oldScope = scope
        scope = null
        val oldClients = clients.values.toList()
        clients.clear()
        val oldServer = serverSocket
        serverSocket = null
        val oldGuestSocket = guestSocket
        guestSocket = null
        val oldLink = guestLink
        guestLink = null
        stopRegistration()
        _state.value = UiState()
        _remote.value = null
        latencyMs = 0
        if (oldScope == null) return
        // Network writes are not allowed on the main thread, so say goodbye and close elsewhere.
        CoroutineScope(Dispatchers.IO).launch {
            val bye = JSONObject().put("t", "bye").toString()
            oldClients.forEach {
                it.outbox.trySend(bye)
                it.outbox.close()
            }
            oldLink?.let { link -> oldScope.launch { runCatching { link.send(bye) } } }
            delay(500)
            oldClients.forEach { runCatching { it.socket.close() } }
            runCatching { oldServer?.close() }
            runCatching { oldGuestSocket?.close() }
            oldScope.cancel()
        }
    }

    private fun fail(message: String) {
        leave()
        _state.value = UiState(error = message)
    }

    // ---------- Discovery ----------

    private fun registerService(context: Context, roomName: String, port: Int) {
        val manager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsdManager = manager
        val info = NsdServiceInfo().apply {
            serviceName = roomName
            serviceType = SERVICE_TYPE
            this.port = port
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
        }
        registrationListener = listener
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    private fun stopRegistration() {
        val listener = registrationListener ?: return
        registrationListener = null
        runCatching { nsdManager?.unregisterService(listener) }
    }

    fun startDiscovery(context: Context) {
        if (discoveryListener != null) return
        val manager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsdManager = manager
        _rooms.value = emptyList()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.contains("_esperparty._tcp")) queueResolve(manager, serviceInfo)
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _rooms.update { list -> list.filterNot { it.name == serviceInfo.serviceName } }
            }
        }
        discoveryListener = listener
        runCatching { manager.discoverServices("_esperparty._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun stopDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        synchronized(resolveQueue) {
            resolveQueue.clear()
            resolving = false
        }
        runCatching { nsdManager?.stopServiceDiscovery(listener) }
        _rooms.value = emptyList()
    }

    private fun queueResolve(manager: NsdManager, info: NsdServiceInfo) {
        synchronized(resolveQueue) {
            resolveQueue.addLast(info)
            if (resolving) return
            resolving = true
        }
        resolveNext(manager)
    }

    private fun resolveNext(manager: NsdManager) {
        val next = synchronized(resolveQueue) {
            if (resolveQueue.isEmpty()) {
                resolving = false
                null
            } else {
                resolveQueue.removeFirst()
            }
        } ?: return
        try {
            manager.resolveService(
                next,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        resolveNext(manager)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val address = serviceInfo.host?.hostAddress
                        if (address != null) {
                            val room = Room(serviceInfo.serviceName, address, serviceInfo.port)
                            _rooms.update { list -> list.filterNot { it.name == room.name } + room }
                        }
                        resolveNext(manager)
                    }
                },
            )
        } catch (_: Exception) {
            resolveNext(manager)
        }
    }

    // ---------- Wire format ----------

    private fun localIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun writeFrame(out: DataOutputStream, bytes: ByteArray) {
        synchronized(out) {
            out.writeInt(bytes.size)
            out.write(bytes)
            out.flush()
        }
    }

    private fun readFrame(input: DataInputStream, maxLength: Int): ByteArray {
        val length = input.readInt()
        // 16 bytes of authentication tag plus at least "{}".
        if (length < 18 || length > maxLength) throw IOException("Bad message from the room.")
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return bytes
    }

    private fun newNonce() = ByteArray(NONCE_SIZE).also(random::nextBytes)

    /** Slow on purpose, to make guessing the room code expensive. */
    private fun deriveKey(code: String): ByteArray {
        val spec = PBEKeySpec(
            code.trim().uppercase().toCharArray(),
            "esper-party-v2".toByteArray(),
            KEY_ITERATIONS,
            256,
        )
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun sessionKey(master: ByteArray, sender: String, hostNonce: ByteArray, guestNonce: ByteArray): SecretKeySpec {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(master, "HmacSHA256"))
        mac.update(sender.toByteArray())
        mac.update(hostNonce)
        mac.update(guestNonce)
        return SecretKeySpec(mac.doFinal(), "AES")
    }

    /** The counter is the IV. That is safe because every key is used by one sender on one connection. */
    private fun crypt(mode: Int, key: SecretKeySpec, counter: Long, data: ByteArray): ByteArray {
        val iv = ByteBuffer.allocate(12).putInt(0).putLong(counter).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(data)
    }
}