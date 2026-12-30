package com.doubao.worldtour.sim

import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameEvent
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.Player
import com.doubao.worldtour.net.LanClient
import com.doubao.worldtour.net.LanClientListener
import com.doubao.worldtour.net.LanServer
import com.doubao.worldtour.net.LanServerListener
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * 模拟“房主 MainViewModel + 客人 MainViewModel + GameScreen 批次消费者”的真实联机流程，
 * 重点检查：
 *  1) 客人回合时，客人发出的操作是否被服务端接受并推进序号；
 *  2) 客人是否收到带事件（events 非空）的批次（用于播放骰子/棋子动画），而不是只有 sync 快照；
 *  3) 客人空闲时心跳 sync 是否会“抢跑”覆盖未播放的动画批次。
 */
private class GuestVmLike(private val token: String, private val name: String) : LanClientListener {
    var client: LanClient? = null
    var myId = ""
    var welcomed = false
    var lastAppliedSeq = -1
    val batches = LinkedBlockingQueue<Pair<GameState, List<GameEvent>?>>()
    val log = LinkedBlockingQueue<String>()
    @Volatile var committed: GameState? = null

    override fun onBatch(state: GameState, events: List<GameEvent>) {
        if (state.seq <= lastAppliedSeq) { log.offer("DROP batch seq=${state.seq} (last=$lastAppliedSeq)"); return }
        deliver(state, events)
    }
    override fun onSync(state: GameState) {
        if (state.seq <= lastAppliedSeq) { log.offer("DROP sync seq=${state.seq}"); return }
        if (state.phase == "lobby") { lastAppliedSeq = state.seq; committed = state } else { log.offer("SYNC>>> seq=${state.seq} last=$lastAppliedSeq"); deliver(state, null) }
    }
    private fun deliver(st: GameState, events: List<GameEvent>?) {
        if (st.seq > lastAppliedSeq) lastAppliedSeq = st.seq
        if (committed == null || committed?.phase == "lobby") {
            committed = st
            batches.offer(st to null)
        } else batches.offer(st to (events ?: emptyList()))
    }
    override fun onWelcome(state: GameState, you: Player, host: String, port: Int) {
        welcomed = true; myId = you.id; lastAppliedSeq = state.seq; committed = state
        log.offer("WELCOME seq=${state.seq} myId=${you.id.take(8)} phase=${state.phase}")
    }
    override fun onError(message: String) { log.offer("ERROR $message") }
    override fun onDisconnected(reason: String) { log.offer("DISCONNECTED $reason") }
}

private fun awaitMs(ms: Long, cond: () -> Boolean): Boolean {
    val end = System.currentTimeMillis() + ms
    while (System.currentTimeMillis() < end) { if (cond()) return true; Thread.sleep(10) }
    return cond()
}

fun main() {
    val hostToken = "host-1111"
    val guestToken = "guest-2222"
    val serverState = java.util.concurrent.atomic.AtomicReference<GameState>()
    val hostBatches = LinkedBlockingQueue<Pair<GameState, List<GameEvent>?>>()
    val server = LanServer(
        hostToken = hostToken, hostName = "房主", roomCode = "7777",
        settings = GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 0, aiSpeed = "fast"),
        listener = object : LanServerListener {
            override fun onState(state: GameState, events: List<GameEvent>?) {
                serverState.set(state)
                if (state.phase != "lobby") hostBatches.offer(state to events)
            }
            override fun onError(message: String) { println("[server error] $message") }
            override fun onClosed(reason: String) {}
        },
        discoveryPort = 45981
    )
    check(server.start())
    val guest = GuestVmLike(guestToken, "客人")
    val client = LanClient("127.0.0.1", server.port, guestToken, "客人", guest)
    guest.client = client
    client.connect()
    check(awaitMs(4000) { guest.welcomed }) { "guest welcome timeout ${guest.log}" }
    println("[1] guest joined: ${guest.log.poll(1, TimeUnit.SECONDS)}")

    // 0) 操作号去重：同一 actionId 重复提交只执行一次
    val dupSeq0 = server.state.seq
    val dup = GameAction("updateSettings", actionId = "dup-op-1", settings = GameSettings(rollForOrder = false, startCash = 26000, maxRounds = 0, aiSpeed = "fast"))
    server.submitHostAction(dup)
    val dupSeq1 = server.state.seq
    check(dupSeq1 == dupSeq0 + 1) { "首次提交应推进 seq：$dupSeq0 -> $dupSeq1" }
    server.submitHostAction(dup)
    Thread.sleep(200)
    check(server.state.seq == dupSeq1) { "重复 actionId 不应再次执行：${server.state.seq} vs $dupSeq1" }
    println("[0] 重复操作号去重 OK：seq 保持 $dupSeq1")
    server.submitHostAction(GameAction("addAI"))
    awaitMs(1000) { server.state.players.size == 3 }
    server.submitHostAction(GameAction("start"))
    check(awaitMs(3000) { guest.committed?.phase == "awaitingRoll" }) { "guest 未进入对局：${guest.log} ${guest.committed}" }
    println("[2] guest entered game: seq=${guest.committed?.seq} cur=${guest.committed?.currentPlayer()?.name}")

    // 客人侧消费者：模拟动画播放耗时（非本机玩家 0.72x 速度约 3~5 秒；这里用 2.5 秒代替）
    val consumerLog = LinkedBlockingQueue<String>()
    val consumer = Thread {
        while (true) {
            val (st, evs) = guest.batches.take() ?: break
            val myTurn = st.currentPlayer()?.id == guest.myId
            if (evs == null) { consumerLog.offer("SNAP seq=${st.seq}（直接重置，无动画）"); continue }
            consumerLog.offer("PLAY seq=${st.seq} events=${evs.size} -> 开始播放 (myTurn=$myTurn, 约2.5s)")
            Thread.sleep(2500)
            consumerLog.offer("DONE seq=${st.seq}")
            guest.committed = st
        }
    }.apply { isDaemon = true; start() }

    // 房主掷骰
    val s0 = server.state
    server.submitHostAction(GameAction("roll", playerId = hostToken))
    awaitMs(2000) { server.state.seq > s0.seq }
    println("[3] 房主掷骰后 server seq=${server.state.seq} cur=${server.state.currentPlayer()?.name} phase=${server.state.phase}")
    Thread.sleep(600)
    while (true) { println("    guest: ${guest.log.poll() ?: break}") }
    println("    consumer: ${consumerLog.poll()}")

    // 3b) 补发验证：假装客人只应用到上一序号（appliedSeq 落后 1），心跳后房主应补发带事件的 batch 而不是 sync 快照
    while (true) { guest.log.poll() ?: break }
    client.appliedSeq = server.state.seq - 1
    Thread.sleep(1700)
    val replayLogs = generateSequence { guest.log.poll() }.toList()
    check(replayLogs.any { it.startsWith("DROP batch seq=${server.state.seq}") }) { "房主未补发带事件的批次：$replayLogs" }
    check(replayLogs.none { it.startsWith("DROP sync") }) { "应为补发批次而不是 sync 快照：$replayLogs" }
    println("[3b] 心跳校准补发带事件批次 OK：$replayLogs")

    // 客人等 1.5 秒后再看（期间心跳可能触发 sync）——此时动画仍在播放（2.5s）
    Thread.sleep(1500)
    while (true) { println("    guest(after 2.1s): ${guest.log.poll() ?: break}") }
    while (true) { println("    consumer: ${consumerLog.poll() ?: break}") }
    println("    guest.lastAppliedSeq=${guest.lastAppliedSeq} batches=${guest.batches.size}")
    Thread.sleep(1200)
    while (true) { println("    guest(after 3.3s): ${guest.log.poll() ?: break}") }
    while (true) { println("    consumer: ${consumerLog.poll() ?: break}") }

    // 继续把对局打到客人回合（房主行动 + AI 行动自动）
    var guard = 0
    while (server.state.currentPlayer()?.id != guestToken && !server.state.gameOver && guard < 80) {
        val st = server.state
        val cur = st.currentPlayer() ?: break
        if (cur.id == hostToken) {
            val act = Engine.chooseAIAction(st)
            if (act == null) { Thread.sleep(50); continue }
            val seq = st.seq
            server.submitHostAction(act)
            awaitMs(1500) { server.state.seq > seq }
        } else Thread.sleep(120)
        guard++
    }
    println("[4] 轮到: ${server.state.currentPlayer()?.name} (id=${server.state.currentPlayer()?.id?.take(8)}) phase=${server.state.phase} seq=${server.state.seq}")
    Thread.sleep(300)
    while (true) { println("    guest: ${guest.log.poll() ?: break}") }
    while (true) { println("    consumer: ${consumerLog.poll() ?: break}") }
    // 等客人侧动画全部追平
    awaitMs(2000) { guest.committed?.seq == server.state.seq }
    while (true) { println("    consumer: ${consumerLog.poll() ?: break}") }
    println("    guest committed seq=${guest.committed?.seq} / server seq=${server.state.seq}  batching=${guest.batches.size}")

    // 客人在自己回合点击「掷骰子」
    val seqBefore = server.state.seq
    val gPhase = server.state.phase
    if (gPhase == "awaitingRoll") {
        guest.client?.sendAction(GameAction("roll", playerId = guest.myId))
        val ok = awaitMs(3000) { server.state.seq > seqBefore }
        println("[5] 客人发送 roll => accepted=$ok server seq=${server.state.seq} (before=$seqBefore) cur=${server.state.currentPlayer()?.name}")
        Thread.sleep(500)
        while (true) { println("    guest: ${guest.log.poll() ?: break}") }
        println("    guest lastAppliedSeq=${guest.lastAppliedSeq} batchesQueued=${guest.batches.size}")
    } else {
        println("[5] 当前阶段 $gPhase 非 awaitingRoll，跳过")
    }
    client.close()
    server.stop()
    println("FLOW SIM DONE")
}
