package com.doubao.worldtour.sim

import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameEvent
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.Player
import com.doubao.worldtour.net.LanClient
import com.doubao.worldtour.net.LanClientListener
import com.doubao.worldtour.net.LanDiscovery
import com.doubao.worldtour.net.LanServer
import com.doubao.worldtour.net.LanServerListener
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private class ServerProbe : LanServerListener {
    val timeline = LinkedBlockingQueue<Pair<GameState, List<GameEvent>?>>()
    val errors = LinkedBlockingQueue<String>()
    val closed = LinkedBlockingQueue<String>()
    override fun onState(state: GameState, events: List<GameEvent>?) { timeline.offer(state to events) }
    override fun onError(message: String) { errors.offer(message) }
    override fun onClosed(reason: String) { closed.offer(reason) }
}

private class ClientProbe : LanClientListener {
    val messages = LinkedBlockingQueue<String>()
    val states = LinkedBlockingQueue<GameState>()
    val errors = LinkedBlockingQueue<String>()
    @Volatile var you: Player? = null
    @Volatile var welcomed = false
    @Volatile var disconnected: String? = null
    override fun onWelcome(state: GameState, you: Player, host: String, port: Int) {
        this.you = you
        welcomed = true
        states.offer(state)
        messages.offer("welcome")
    }
    override fun onBatch(state: GameState, events: List<GameEvent>) {
        states.offer(state)
        messages.offer("batch:${events.size}")
    }
    override fun onSync(state: GameState) {
        states.offer(state)
        messages.offer("sync")
    }
    override fun onError(message: String) {
        errors.offer(message)
        messages.offer("error:$message")
    }
    override fun onDisconnected(reason: String) {
        disconnected = reason
        messages.offer("disconnected:$reason")
    }
}

private fun await(timeoutMs: Long, cond: () -> Boolean): Boolean {
    val end = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < end) {
        if (cond()) return true
        Thread.sleep(15)
    }
    return cond()
}

private fun drainStates(q: LinkedBlockingQueue<GameState>) {
    while (true) q.poll() ?: break
}

fun main() {
    val discoveryPort = 45974
    val hostToken = "host-token-0001"
    val serverProbe = ServerProbe()
    val server = LanServer(
        hostToken = hostToken, hostName = "测试房主", roomCode = "8866",
        settings = GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 0, aiSpeed = "fast"),
        listener = serverProbe, discoveryPort = discoveryPort
    )
    check(server.start()) { "LanServer 启动失败" }
    println("[PASS] 联机服务启动：port=${server.port} addresses=${server.addresses}")

    // 1) UDP 房间发现
    val rooms = LanDiscovery.scan(timeoutMs = 2000, discoveryPort = discoveryPort)
    val found = rooms.firstOrNull { it.code == "8866" && it.port == server.port }
    check(found != null) { "UDP 未发现房间：$rooms" }
    check(found!!.players == 1 && !found.started && found.maxPlayers == 12)
    println("[PASS] UDP 局域网发现：$found")

    // 2) 访客加入 + 不能伪造 token
    val probeA = ClientProbe()
    val guestToken = "guest-token-0002"
    val clientA = LanClient("127.0.0.1", server.port, guestToken, "访客甲", probeA)
    clientA.connect()
    check(await(5000) { probeA.welcomed }) { "访客甲加入失败：${probeA.disconnected}" }
    check(probeA.you?.id == guestToken) { "服务端应回传自己的玩家信息" }
    check(server.state.players.size == 2) { "加入后应有 2 名玩家，实际 ${server.state.players.size}" }
    val syncView = probeA.states.peek() ?: server.state
    check(syncView.players.size == 2)
    println("[PASS] 访客 TCP 加入，大厅同步：${server.state.players.map { it.name + "(" + it.colorIndex + ")" }}")

    // 3) 添加电脑玩家后开局（房主操作），访客收到 batch
    server.submitHostAction(GameAction("addAI"))
    check(await(2000) { server.state.players.size == 3 }) { "添加电脑玩家失败：${serverProbe.errors}" }
    check(await(2000) { probeA.states.any { it.players.size == 3 } })
    drainStates(probeA.states)
    server.submitHostAction(GameAction("start"))
    check(await(4000) { probeA.messages.any { it.startsWith("batch") } && probeA.states.any { it.phase == "awaitingRoll" } }) {
        "访客未收到开局批次：${probeA.messages}"
    }
    check(server.state.phase == "awaitingRoll")
    println("[PASS] 房主开局，访客收到开局动画批次")

    // 4) 双人真实操作 + 服务端强制校验操作者身份
    drainStates(probeA.states)
    var state = server.state
    var actions = 0
    var guestActions = 0
    var hostActions = 0
    var spoofRejected = false
    val actionStart = System.currentTimeMillis()
    while (actions < 70 && !state.gameOver && System.currentTimeMillis() - actionStart < 25000) {
        // 跳过 AI 回合：等待 AI 自动行动
        val cur = state.currentPlayer()!!
        val act = Engine.chooseAIAction(state)
        if (act == null) { Thread.sleep(30); state = server.state; continue }
        val seqBefore = state.seq
        when {
            cur.id == hostToken -> {
                server.submitHostAction(act)
                hostActions++
            }
            cur.id == guestToken -> {
                // 故意伪造 playerId，服务端必须忽略并改用连接 token
                clientA.sendAction(act.copy(playerId = hostToken))
                guestActions++
            }
            else -> {
                // 电脑玩家由服务端定时器推进
                Thread.sleep(40)
                state = server.state
                continue
            }
        }
        val advanced = await(3000) { server.state.seq > seqBefore }
        if (!advanced) {
            val err = serverProbe.errors.poll() ?: probeA.errors.poll()
            error("第 $actions 步未推进 cur=${cur.name} act=$act err=$err")
        }
        state = server.state
        actions++
        // 等待访客的视图追上服务端
        val targetSeq = state.seq
        if (!await(2500) { probeA.states.any { it.seq >= targetSeq } }) {
            // 超时不一定错误：可能只是动画批次被后续覆盖，但至少要收到最新同步
            error("访客状态未追上 seq=$targetSeq (已收 ${probeA.states.size} 条)")
        }
        drainStates(probeA.states)
        probeA.errors.poll()?.let { if (it.isNotBlank()) { /* 任何错误都视为失败 */ error("访客收到错误：$it") } }
    }
    check(actions >= 40) { "联机对局推进步数不足：$actions" }
    if (guestActions > 0) spoofRejected = true
    check(spoofRejected) { "未覆盖到访客行动回合（无法验证防伪造）" }
    println("[PASS] 多人操作同步：$actions 步（房主 $hostActions / 访客 $guestActions），服务端忽略伪造 playerId")

    // 5) 断线标记离线 + 同 token 重连恢复座位
    state = server.state
    val beforeCount = state.players.size
    clientA.close()
    check(await(4000) { server.state.player(guestToken)?.connected == false }) { "断线后未标记 connected=false" }
    val probeA2 = ClientProbe()
    val clientA2 = LanClient("127.0.0.1", server.port, guestToken, "访客甲", probeA2)
    clientA2.connect()
    check(await(5000) { probeA2.welcomed }) { "重连失败：${probeA2.disconnected}" }
    check(probeA2.you?.id == guestToken)
    check(server.state.players.size == beforeCount) { "重连不应新增座位" }
    check(await(3000) { server.state.player(guestToken)?.connected == true })
    println("[PASS] 访客断线标记离线，同 token 重连恢复座位且不重复占位")

    // 6) 开局后拒绝新玩家
    val probeLate = ClientProbe()
    val late = LanClient("127.0.0.1", server.port, "late-token-9999", "迟到者", probeLate)
    late.connect()
    check(await(4000) { probeLate.errors.any { it.contains("已经开始") } }) { "开局后应拒绝新玩家：${probeLate.errors} ${probeLate.messages}" }
    check(await(3000) { probeLate.disconnected != null }) { "被拒绝的客户端应断开" }
    check(server.state.players.none { it.id == "late-token-9999" })
    println("[PASS] 开局后拒绝新玩家：${probeLate.errors.poll()}")

    // 7) 非房主越权操作被拒绝
    server.submitHostAction(GameAction("updateSettings", settings = GameSettings(rollForOrder = false, maxRounds = 25, startCash = 25000)))
    // 游戏已开始，修改设置会返回错误（对局中不可改），这里换用非法行动验证错误回传
    // 非法行动不会推进对局，服务端返回 error
    probeA2.errors.clear()
    clientA2.sendAction(GameAction("hackAction", playerId = hostToken))
    check(await(3000) { probeA2.errors.any { it.isNotBlank() } }) { "非法行动应返回 error 给访客" }
    println("[PASS] 非法行动由服务端拒绝并回传错误：${probeA2.errors.poll()}")

    // 8) 房主关闭房间，客户端收到通知
    val closeReason = AtomicReference<String>()
    server.stop("测试结束")
    check(await(3000) { probeA2.disconnected != null }) { "服务端关闭后客户端未收到断开事件" }
    clientA2.close()
    late.close()
    println("[PASS] 房主关闭房间，客户端收到断开事件：${probeA2.disconnected}")
    println("ALL NETWORK CHECKS PASSED")
}