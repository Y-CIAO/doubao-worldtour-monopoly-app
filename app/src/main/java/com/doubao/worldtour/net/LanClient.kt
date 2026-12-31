package com.doubao.worldtour.net

import com.doubao.worldtour.game.DISCOVERY_PORT
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameEvent
import com.doubao.worldtour.game.GameState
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
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 原生局域网客户端：连接房主设备的 TCP 服务，实时接收批次状态并回放动画。
 */
class LanClient(
    private val host: String,
    private val port: Int,
    private val token: String,
    private val name: String,
    private val listener: LanClientListener,
    private val color: Int = 0
) {
    private val gson = NetGson
    private val closed = AtomicBoolean(false)
    private val welcomed = AtomicBoolean(false)
    @Volatile private var socket: Socket? = null
    @Volatile private var writer: PrintWriter? = null
    private val lastRxAt = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
    @Volatile private var heartbeat: Thread? = null
    /**
     * 发送队列 + 独立写线程。所有 TCP 写出都必须在后台线程完成：
     * 安卓禁止主线程做网络 I/O（NetworkOnMainThreadException），之前界面点击后直接 println 会抛异常被吞掉，
     * 导致客人的操作根本没发出去（房主只掷骰、客人点了没反应）。
     */
    private val outbox = LinkedBlockingQueue<String>()
    @Volatile private var lastStatusAt = 0L
    @Volatile private var writerThread: Thread? = null
    /** 界面已应用到的状态序号（由 MainViewModel 更新）：心跳时上报给房主，落后的批次会被补发（带完整事件）。 */
    @Volatile var appliedSeq: Int = -1

    fun connect() {
        Thread({
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(host, port), 6000)
                socket = s
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                val w = PrintWriter(BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)), false)
                writer = w
                startWriter()
                enqueueLine(gson.toJson(NetMessage(type = "hello", token = token, name = name, color = color)))
                startHeartbeat()

                while (!closed.get()) {
                    val line = try { reader.readLine() } catch (_: Exception) { null } ?: break
                    lastRxAt.set(System.currentTimeMillis())
                    val msg = runCatching { gson.fromJson(line, NetMessage::class.java) }.getOrNull() ?: continue
                    when (msg.type) {
                        "welcome" -> {
                            val st = msg.state ?: continue
                            // 即使服务端没回传 you（或被裁剪），也用本地 token 兜底，保证客人一定拿到自己的 myId
                            val me = msg.you ?: st.player(token) ?: Player(id = token, name = name, colorIndex = 0)
                            welcomed.set(true)
                            listener.onWelcome(st, me, msg.host ?: host, msg.port ?: port)
                        }
                        "batch" -> {
                            val st = msg.state ?: continue
                            listener.onBatch(st, msg.events ?: emptyList())
                        }
                        "sync" -> {
                            val st = msg.state ?: continue
                            listener.onSync(st)
                        }
                        "error" -> {
                            val err = msg.error ?: "操作失败"
                            listener.onError(err)
                            if (!welcomed.get()) break
                        }
                        "closed" -> {
                            listener.onDisconnected(msg.error ?: "房主关闭了房间")
                            close()
                            break
                        }
                        "pong" -> {}
                        else -> {}
                    }
                }
                if (!closed.get()) {
                    listener.onDisconnected(if (welcomed.get()) "与房主的连接已断开" else "无法加入房间")
                }
            } catch (e: Exception) {
                if (!closed.get()) {
                    listener.onDisconnected(if (welcomed.get()) "连接已断开，可尝试重连" else "连接失败：${e.message ?: "请检查是否在同一 Wi-Fi"}")
                }
            } finally {
                close()
            }
        }, "wtm-client").apply { isDaemon = true; start() }
    }

    /**
     * 心跳 + 状态校准：连接空闲约 1 秒就向房主发一次 status 询问，房主回一条当前状态 sync。
     * 这样即使某条开局 / 回合广播在 Wi-Fi 抖动中丢失，客户端也会在 1 秒左右自动追上并进入对局。
     */
    private fun startHeartbeat() {
        if (heartbeat != null) return
        heartbeat = Thread({
            while (!closed.get()) {
                try { Thread.sleep(350L) } catch (_: InterruptedException) { break }
                if (closed.get()) break
                val now = System.currentTimeMillis()
                val idle = now - lastRxAt.get()
                if (idle < 1100L || writer == null) continue
                if (now - lastStatusAt < 1100L) continue
                lastStatusAt = now
                enqueueLine(gson.toJson(NetMessage(type = "status", lastSeq = appliedSeq)))
            }
        }, "wtm-heartbeat").apply { isDaemon = true; start() }
    }

    /** 独立写线程：从队列里取行写到 socket，调用方（可能是主线程）只做一次内存入队，绝不做网络 I/O。 */
    private fun startWriter() {
        writerThread = Thread({
            while (!closed.get()) {
                val line = try { outbox.poll(120L, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { continue } ?: continue
                val w = writer ?: break
                try {
                    synchronized(this) {
                        w.println(line)
                        w.flush()
                    }
                } catch (_: Exception) {
                    // 连接已断：丢弃这一行；MainViewModel 的看门狗会用同一操作号重发
                }
            }
        }, "wtm-client-tx").apply { isDaemon = true; start() }
    }

    private fun enqueueLine(line: String) {
        if (closed.get()) return
        outbox.offer(line)
    }

    /** 可在主线程安全调用：只是把操作放进发送队列，由后台写线程真正发送。 */
    fun sendAction(action: GameAction) {
        try { enqueueLine(gson.toJson(NetMessage(type = "action", action = action))) } catch (_: Exception) {}
    }

    fun leave() {
        try { enqueueLine(gson.toJson(NetMessage(type = "leave"))) } catch (_: Exception) {}
        // 给写线程一点时间把 leave 送出去再关闭
        Thread({
            try { Thread.sleep(150L) } catch (_: InterruptedException) {}
            close()
        }, "wtm-client-bye").apply { isDaemon = true; start() }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        outbox.clear()
        writerThread?.interrupt()
        writerThread = null
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        writer = null
    }
}

/** UDP 局域网房间扫描：自动发现同一 Wi-Fi 下正在等待的房主。 */
object LanDiscovery {
    fun scan(timeoutMs: Long = 1800L, discoveryPort: Int = DISCOVERY_PORT): List<DiscoveredRoom> {
        val found = LinkedHashMap<String, DiscoveredRoom>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            socket.broadcast = true
            socket.soTimeout = 260
            val req = DISCOVERY_MAGIC.toByteArray(Charsets.UTF_8)
            val targets = LinkedHashSet<InetAddress>()
            try { targets.add(InetAddress.getByName("255.255.255.255")) } catch (_: Exception) {}
            try { targets.add(InetAddress.getByName("127.0.0.1")) } catch (_: Exception) {}
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                while (ifaces != null && ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    for (ia in iface.interfaceAddresses) {
                        val b = ia.broadcast
                        if (b is Inet4Address) targets.add(b)
                    }
                }
            } catch (_: Exception) {}
            for (t in targets) {
                try {
                    socket.send(DatagramPacket(req, req.size, t, discoveryPort))
                } catch (_: Exception) {
                }
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                val pkt = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(pkt)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Exception) {
                    break
                }
                val text = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
                val adv = runCatching { NetGson.fromJson(text, RoomAdvertise::class.java) }.getOrNull() ?: continue
                if (adv.magic != ROOM_ADV_MAGIC || adv.port <= 0) continue
                val ip = pkt.address?.hostAddress ?: continue
                val key = "$ip:${adv.port}"
                found[key] = DiscoveredRoom(
                    host = ip, port = adv.port, code = adv.code, roomName = adv.roomName,
                    hostName = adv.hostName, players = adv.players, maxPlayers = adv.maxPlayers,
                    mapName = adv.mapName, started = adv.started
                )
            }
            // 同时尝试直接向本机回环问询，方便模拟器/同一设备多开测试
            try {
                socket.soTimeout = 220
                socket.send(DatagramPacket(req, req.size, InetAddress.getByName("127.0.0.1"), discoveryPort))
                val end2 = System.currentTimeMillis() + 500
                while (System.currentTimeMillis() < end2) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try { socket.receive(pkt) } catch (_: SocketTimeoutException) { continue } catch (_: Exception) { break }
                    val text = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
                    val adv = runCatching { NetGson.fromJson(text, RoomAdvertise::class.java) }.getOrNull() ?: continue
                    if (adv.magic != ROOM_ADV_MAGIC || adv.port <= 0) continue
                    val ip = pkt.address?.hostAddress ?: continue
                    val key = "$ip:${adv.port}"
                    if (key !in found) {
                        found[key] = DiscoveredRoom(
                            host = ip, port = adv.port, code = adv.code, roomName = adv.roomName,
                            hostName = adv.hostName, players = adv.players, maxPlayers = adv.maxPlayers,
                            mapName = adv.mapName, started = adv.started
                        )
                    }
                }
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
        } finally {
            try { socket?.close() } catch (_: Exception) {}
        }
        return found.values.toList()
    }
}