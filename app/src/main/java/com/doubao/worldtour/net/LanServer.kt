package com.doubao.worldtour.net

import com.doubao.worldtour.game.DISCOVERY_PORT
import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameEvent
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MAX_PLAYERS
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.Player
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object LanAddresses {
    fun localIpv4(): List<String> {
        val list = mutableListOf<String>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return listOf("127.0.0.1")
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                try {
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val a = addrs.nextElement()
                        if (a is Inet4Address && !a.isLoopbackAddress && !a.isLinkLocalAddress) {
                            val h = a.hostAddress ?: continue
                            if (h !in list) list.add(h)
                        }
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        if (list.isEmpty()) list.add("127.0.0.1")
        return list.sortedWith(compareBy<String> { ipScore(it) }.thenBy { it })
    }

    private fun ipScore(ip: String): Int = when {
        ip.startsWith("192.168.") -> 0
        ip.startsWith("10.") -> 1
        ip.startsWith("172.") -> 2
        else -> 3
    }
}

/**
 * 原生局域网房间服务端：房主设备上运行，直接提供 TCP 状态同步与 UDP 房间发现。
 * 不依赖任何第三方服务器，同一 Wi-Fi 下即可联机。
 */
class LanServer(
    private val hostToken: String,
    private val hostName: String,
    roomCode: String,
    settings: GameSettings,
    private val listener: LanServerListener,
    private val discoveryPort: Int = DISCOVERY_PORT,
    hostColor: Int = 0
) {
    private val rng = com.doubao.worldtour.game.secureRandom()
    private val lock = Any()
    private val gson = NetGson
    private val running = AtomicBoolean(true)
    private val closedNotified = AtomicBoolean(false)
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "wtm-ai").apply { isDaemon = true }
    }
    /**
     * 单线程发送队列：房主在主线程点击「掷骰子 / 买下 / 开始游戏」时也会触发广播，
     * 安卓禁止在主线程做 TCP 写出（NetworkOnMainThreadException），直接在调用线程 println 会被吞掉，
     * 结果客人永远收不到房主的批次。所有写出统一交给这个后台线程按入队顺序发送。
     */
    private val sender = Executors.newSingleThreadExecutor { r ->
        Thread(r, "wtm-send").apply { isDaemon = true }
    }
    private var aiFuture: ScheduledFuture<*>? = null
    private var serverSocket: ServerSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private var acceptThread: Thread? = null
    private var discoveryThread: Thread? = null
    private val clients = LinkedHashMap<String, ClientConn>()
    private val lastSendErrorAt = AtomicLong(0L)
    /** 近期批次日志（seq → 状态 + 事件）：客户端心跳报告自己落后的序号时，用来补发带事件的批次，保证客人也能看到完整动画。 */
    private val batchLog = LinkedHashMap<Int, Pair<GameState, List<GameEvent>>>()
    /** 近期已执行过的操作号：客户端超时重试同一操作时只执行一次（防止重复掷骰 / 重复购买）。 */
    private val recentActionIds = LinkedHashSet<String>()

    @Volatile
    var state: GameState = Engine.createLobby(
        roomCode = roomCode, hostToken = hostToken, hostName = hostName,
        settings = settings.copy(debug = false), hostColor = hostColor
    )
        private set

    val port: Int get() = serverSocket?.localPort ?: 0
    val addresses: List<String> get() = LanAddresses.localIpv4()

    private inner class ClientConn(
        val token: String,
        val socket: Socket,
        val writer: PrintWriter
    ) {
        fun send(msg: NetMessage) {
            // 先序列化再发送：如果 JSON 生成失败，绝不能静默吞掉，否则房主进了对局而客户端永远收不到
            val text: String = try {
                gson.toJson(msg)
            } catch (t: Throwable) {
                reportSendError(t)
                return
            }
            try {
                sender.execute {
                    synchronized(this) {
                        try {
                            writer.println(text)
                            writer.flush()
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        /** 发送一条消息并在真正写出后关闭连接（用于拒绝加入等「说完就断开」的场景）。 */
        fun sendThenClose(msg: NetMessage) {
            val text: String = try {
                gson.toJson(msg)
            } catch (t: Throwable) {
                reportSendError(t)
                close()
                return
            }
            try {
                sender.execute {
                    synchronized(this) {
                        try {
                            writer.println(text)
                            writer.flush()
                        } catch (_: Exception) {
                        }
                    }
                    close()
                }
            } catch (_: Exception) {
                close()
            }
        }

        fun close() {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun reportSendError(t: Throwable) {
        val now = System.currentTimeMillis()
        if (now - lastSendErrorAt.get() < 4000L) return
        lastSendErrorAt.set(now)
        try { listener.onError("联机消息发送异常：${t.javaClass.simpleName} ${t.message ?: ""}".trim()) } catch (_: Exception) {}
    }

    fun start(): Boolean {
        return try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(0))
            serverSocket = ss
            acceptThread = Thread({ acceptLoop() }, "wtm-accept").apply { isDaemon = true; start() }
            startDiscovery()
            true
        } catch (e: Exception) {
            listener.onError("无法启动联机服务：${e.message ?: "端口不可用"}")
            closeInternal("联机服务启动失败")
            false
        }
    }

    private fun acceptLoop() {
        while (running.get()) {
            val socket = try {
                serverSocket?.accept()
            } catch (_: Exception) {
                if (!running.get()) break else continue
            }
            if (socket == null) break
            Thread({ handleConnection(socket) }, "wtm-conn").apply { isDaemon = true; start() }
        }
    }

    private fun handleConnection(socket: Socket) {
        var conn: ClientConn? = null
        var token: String? = null
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 12000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = PrintWriter(BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)), false)

            val first = reader.readLine() ?: return
            val hello = runCatching { gson.fromJson(first, NetMessage::class.java) }.getOrNull() ?: return
            if (hello.type != "hello") {
                writer.println(gson.toJson(NetMessage(type = "error", error = "握手失败")))
                writer.flush()
                return
            }
            val tk = hello.token?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val nm = (hello.name ?: "旅行者").trim().take(10).ifBlank { "旅行者" }
            if (tk == hostToken) {
                writer.println(gson.toJson(NetMessage(type = "error", error = "无效的玩家凭证")))
                writer.flush()
                return
            }
            token = tk
            synchronized(lock) {
                if (!running.get()) return
                val existing = state.players.firstOrNull { it.id == tk }
                if (existing != null) {
                    val s = state.deepCopy()
                    s.player(tk)?.connected = true
                    // 重连时如果请求的颜色没被其他玩家占用，则同步玩家最新的自定义颜色
                    val want = hello.color
                    if (want != null && want in 0 until com.doubao.worldtour.game.PLAYER_COLORS.size &&
                        s.players.none { it.id != tk && it.colorIndex == want }) {
                        s.player(tk)?.colorIndex = want
                    }
                    state = s
                    conn = ClientConn(tk, socket, writer)
                    clients[tk]?.close()
                    clients[tk] = conn!!
                    socket.soTimeout = 0
                    conn!!.send(welcomeMessage(tk))
                    broadcastSyncLocked(exclude = conn)
                    listener.onState(state, null)
                } else {
                    if (state.phase != "lobby") {
                        conn = ClientConn(tk, socket, writer)
                        conn!!.sendThenClose(NetMessage(type = "error", error = "游戏已经开始，无法中途加入"))
                        conn = null   // 由发送线程写出错误后负责关闭，finally 里不要再抢先关掉
                        token = null
                        return
                    }
                    val added = Engine.addHumanToLobby(state, tk, nm, hello.color)
                    if (added == null) {
                        conn = ClientConn(tk, socket, writer)
                        conn!!.sendThenClose(NetMessage(type = "error", error = "房间已满（最多 $MAX_PLAYERS 人）"))
                        conn = null
                        token = null
                        return
                    }
                    state = added
                    conn = ClientConn(tk, socket, writer)
                    clients[tk] = conn!!
                    socket.soTimeout = 0
                    conn!!.send(welcomeMessage(tk))
                    broadcastSyncLocked(exclude = conn)
                    listener.onState(state, null)
                }
            }

            while (running.get() && !socket.isClosed) {
                val line = try { reader.readLine() } catch (_: Exception) { null } ?: break
                val msg = runCatching { gson.fromJson(line, NetMessage::class.java) }.getOrNull() ?: continue
                when (msg.type) {
                    "action" -> {
                        val act = msg.action ?: continue
                        handleRemoteAction(tk, act)
                    }
                    "ping" -> clients[tk]?.send(NetMessage(type = "pong"))
                    "status" -> handleStatus(tk, msg.lastSeq)
                    "leave" -> break
                }
            }
        } catch (_: Exception) {
        } finally {
            val t = token
            if (t != null) {
                synchronized(lock) {
                    val c = conn
                    if (c != null && clients[t] === c) {
                        clients.remove(t)
                        val p = state.player(t)
                        if (p != null) {
                            val s = state.deepCopy()
                            val sp = s.player(t)
                            if (sp != null) {
                                if (s.phase == "lobby") {
                                    s.players.removeAll { it.id == t }
                                    s.seq++
                                    s.addLog("${sp.name} 离开了房间", "info")
                                } else {
                                    sp.connected = false
                                    s.seq++
                                    s.addLog("${sp.name} 掉线，将由电脑托管${if (s.currentPlayer()?.id == t) "（当前回合）" else ""}", "bad", t)
                                }
                            }
                            state = s
                            broadcastSyncLocked()
                            listener.onState(state, null)
                            scheduleAILocked()
                        }
                    }
                }
            }
            conn?.close()
        }
    }

    private fun welcomeMessage(token: String): NetMessage = NetMessage(
        type = "welcome", token = token, state = state, you = state.player(token),
        host = addresses.firstOrNull(), port = port, roomCode = state.roomCode, addresses = addresses
    )

    private fun handleRemoteAction(token: String, action: GameAction) {
        synchronized(lock) {
            if (!running.get()) return
            if (state.player(token) == null) {
                sendError(token, "你已不在房间中")
                return
            }
            if (isDuplicateActionLocked(action)) return
            val lobbyOps = setOf("addAI", "removeAI", "updateSettings", "start")
            if (action.type in lobbyOps && token != hostToken) {
                sendError(token, "只有房主可以执行该操作")
                return
            }
            processActionLocked(action.copy(playerId = token), token)
        }
    }

    /** 房主界面直接调用，不经过 socket。 */
    fun submitHostAction(action: GameAction) {
        synchronized(lock) {
            if (!running.get()) return
            if (isDuplicateActionLocked(action)) return
            processActionLocked(action.copy(playerId = hostToken), hostToken)
        }
    }

    private fun isDuplicateActionLocked(action: GameAction): Boolean {
        val id = action.actionId?.takeIf { it.isNotBlank() } ?: return false
        if (id in recentActionIds) return true
        recentActionIds.add(id)
        while (recentActionIds.size > 256) {
            val first = recentActionIds.firstOrNull() ?: break
            recentActionIds.remove(first)
        }
        return false
    }

    /**
     * 客户端心跳校准。客户端会带上自己已经应用到的序号 lastSeq：
     *  - 已经是最新：不回包；
     *  - 落后若干步且这些批次仍在日志里：按顺序补发每一个 batch（带 events，客户端可完整播放骰子 / 跳格动画）；
     *  - 落后太多 / 大厅阶段 / 老版本客户端：回一份 sync 快照。
     */
    private fun handleStatus(tk: String, lastSeq: Int?) {
        var conn: ClientConn? = null
        var replies: List<NetMessage> = emptyList()
        synchronized(lock) {
            if (!running.get()) return
            conn = clients[tk] ?: return
            val cur = state
            if (lastSeq == null || lastSeq < 0 || lastSeq >= cur.seq || cur.phase == "lobby") {
                if (lastSeq != null && lastSeq == cur.seq) return
                replies = listOf(NetMessage(type = "sync", state = cur))
            } else {
                val out = ArrayList<NetMessage>(cur.seq - lastSeq)
                var expect = lastSeq + 1
                var ok = true
                while (expect <= cur.seq) {
                    val b = batchLog[expect]
                    if (b == null || b.second.isEmpty()) { ok = false; break }
                    out.add(NetMessage(type = "batch", state = b.first, events = b.second))
                    expect++
                }
                replies = if (ok && out.isNotEmpty()) out else listOf(NetMessage(type = "sync", state = cur))
            }
        }
        val c = conn ?: return
        replies.forEach { c.send(it) }
    }

    private fun processActionLocked(action: GameAction, actorToken: String) {
        val result = if (state.phase == "lobby") Engine.applyLobbyAction(state, action, rng)
        else Engine.applyAction(state, action, rng)
        if (result.error != null) {
            sendError(actorToken, result.error)
            return
        }
        val newState = result.state ?: return
        state = newState
        val events = result.events
        recordBatchLocked(newState, events)
        if (events.isNotEmpty()) {
            broadcastBatchLocked(newState, events)
            listener.onState(newState, events)
        } else {
            broadcastSyncLocked()
            listener.onState(newState, null)
        }
        scheduleAILocked()
    }

    private fun sendError(token: String, message: String) {
        if (token == hostToken || token.startsWith("ai-")) {
            listener.onError(message)
        } else {
            clients[token]?.send(NetMessage(type = "error", error = message))
        }
    }

    private fun recordBatchLocked(s: GameState, events: List<GameEvent>) {
        batchLog[s.seq] = s to events
        while (batchLog.size > 180) {
            val firstKey = batchLog.keys.firstOrNull() ?: break
            batchLog.remove(firstKey)
        }
    }

    private fun broadcastBatchLocked(s: GameState, events: List<GameEvent>) {
        val msg = NetMessage(type = "batch", state = s, events = events)
        clients.values.toList().forEach { it.send(msg) }
    }

    private fun broadcastSyncLocked(exclude: ClientConn? = null) {
        val msg = NetMessage(type = "sync", state = state)
        clients.values.toList().forEach { if (it !== exclude) it.send(msg) }
    }

    private fun isAuto(p: Player?): Boolean = p != null && (p.isAI || !p.connected)

    /** 当前需要自动行动的玩家：常规回合为当前玩家，拍卖为当前应价者，欠债为债务人。 */
    private fun autoActor(): Player? = when (state.phase) {
        "orderRoll" -> if (state.orderRollFinished) null else state.players.firstOrNull { it.id == state.orderRollPending.firstOrNull() }
        "auction" -> state.players.firstOrNull { it.id == state.auction?.currentBidderId() }
        "awaitingDebt" -> state.players.firstOrNull { it.id == state.pendingDebt?.debtorId }
        "awaitingRoll", "awaitingBuy", "awaitingLandingBuild" -> state.currentPlayer()
        else -> null
    }

    private fun scheduleAILocked() {
        aiFuture?.cancel(false)
        aiFuture = null
        if (!running.get() || state.gameOver) return
        val cur = autoActor() ?: return
        if (!isAuto(cur)) return
        val delay = when (state.settings.aiSpeed) {
            "fast" -> 600L
            "slow" -> 2300L
            else -> 1300L
        }
        val seqAt = state.seq
        try {
            aiFuture = scheduler.schedule({
                synchronized(lock) {
                    if (!running.get() || state.seq != seqAt) return@synchronized
                    val p = autoActor() ?: return@synchronized
                    if (state.gameOver || !isAuto(p)) return@synchronized
                    val act = Engine.chooseAIAction(state) ?: return@synchronized
                    processActionLocked(act, p.id)
                }
            }, delay, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
        }
    }

    private fun startDiscovery() {
        try {
            val ds = DatagramSocket(null)
            ds.reuseAddress = true
            ds.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), discoveryPort))
            discoverySocket = ds
            discoveryThread = Thread({
                val buf = ByteArray(512)
                while (running.get()) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        ds.receive(pkt)
                    } catch (_: Exception) {
                        if (!running.get()) break else continue
                    }
                    val text = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
                    if (text.startsWith(DISCOVERY_MAGIC)) {
                        try {
                            val map = MapRegistry.byId(state.mapId)
                            val adv = RoomAdvertise(
                                code = state.roomCode, roomName = "${hostName}的房间",
                                hostName = hostName, players = state.players.size, maxPlayers = MAX_PLAYERS,
                                mapName = map.name, started = state.phase != "lobby", port = port
                            )
                            val out = gson.toJson(adv).toByteArray(Charsets.UTF_8)
                            ds.send(DatagramPacket(out, out.size, pkt.address, pkt.port))
                        } catch (_: Exception) {
                        }
                    }
                }
            }, "wtm-discovery").apply { isDaemon = true; start() }
        } catch (_: Exception) {
            // 发现端口被占用时，仍可通过房主显示的 IP:端口 手动加入
            discoverySocket = null
        }
    }

    /** 主动广播一次房间信息（便于调试/刷新）。 */
    fun broadcastAdvertise(target: InetAddress? = null, targetPort: Int = discoveryPort) {
        try {
            val map = MapRegistry.byId(state.mapId)
            val adv = RoomAdvertise(
                code = state.roomCode, roomName = "${hostName}的房间", hostName = hostName,
                players = state.players.size, maxPlayers = MAX_PLAYERS, mapName = map.name,
                started = state.phase != "lobby", port = port
            )
            val out = gson.toJson(adv).toByteArray(Charsets.UTF_8)
            val ds = DatagramSocket()
            ds.send(DatagramPacket(out, out.size, target ?: InetAddress.getByName("255.255.255.255"), targetPort))
            ds.close()
        } catch (_: Exception) {
        }
    }

    fun stop(reason: String = "房主关闭了房间") {
        closeInternal(reason)
    }

    private fun closeInternal(reason: String) {
        if (!running.compareAndSet(true, false)) return
        try { aiFuture?.cancel(false) } catch (_: Exception) {}
        try { scheduler.shutdownNow() } catch (_: Exception) {}
        val toClose: List<ClientConn>
        synchronized(lock) {
            val bye = NetMessage(type = "closed", error = reason)
            toClose = clients.values.toList()
            clients.clear()
            toClose.forEach { it.send(bye) }
        }
        // 「closed」通知也走发送队列：等队列把已入队的消息写完再关 socket
        try {
            sender.execute { toClose.forEach { it.close() } }
            sender.shutdown()
        } catch (_: Exception) {
            toClose.forEach { it.close() }
        }
        try { serverSocket?.close() } catch (_: Exception) {}
        try { discoverySocket?.close() } catch (_: Exception) {}
        try { acceptThread?.interrupt() } catch (_: Exception) {}
        try { discoveryThread?.interrupt() } catch (_: Exception) {}
        if (closedNotified.compareAndSet(false, true)) {
            try { listener.onClosed(reason) } catch (_: Exception) {}
        }
    }
}