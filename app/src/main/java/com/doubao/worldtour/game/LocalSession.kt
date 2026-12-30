package com.doubao.worldtour.game

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * 单机试玩会话：本地跑同一个规则引擎，AI 由定时器推进，不依赖网络。
 * 默认开启测试工具（加款 / 固定骰子），方便检查 BUG。
 */
class LocalSession(
    humanName: String,
    humanColor: Int,
    aiCount: Int,
    settings: GameSettings,
    private val onBatch: (GameState, List<GameEvent>) -> Unit,
    private val onError: (String) -> Unit
) {
    companion object {
        const val HUMAN_ID = "local-human"
        const val LOCAL_ROOM = "SOLO"
    }

    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "wtm-local-ai").apply { isDaemon = true }
    }
    // v1.4.6：直接用系统加密熵源取随机数（每次取值都来自 SecureRandom），彻底避免两局骰子序列雷同
    private val rng: Random = secureRandom()
    @Volatile private var state: GameState? = null
    @Volatile private var disposed = false
    @Volatile private var speedOverride: String? = null
    private var aiFuture: ScheduledFuture<*>? = null

    init {
        val safeName = humanName.trim().ifBlank { "我" }.take(10)
        var lobby = Engine.createLobby(
            roomCode = LOCAL_ROOM, hostToken = HUMAN_ID, hostName = safeName,
            settings = settings.copy(debug = true)
        )
        lobby.players[0].colorIndex = humanColor.coerceIn(0, PLAYER_COLORS.size - 1)
        val count = aiCount.coerceIn(1, MAX_PLAYERS - 1)
        var error: String? = null
        repeat(count) {
            if (error == null) {
                val r = Engine.applyLobbyAction(lobby, GameAction("addAI", playerId = HUMAN_ID), rng)
                if (r.error != null) error = r.error else lobby = r.state!!
            }
        }
        if (error != null) {
            onError(error)
        } else {
            val started = Engine.applyLobbyAction(lobby, GameAction("start", playerId = HUMAN_ID), rng)
            if (started.error != null || started.state == null) {
                onError(started.error ?: "开局失败")
            } else {
                state = started.state
                onBatch(started.state!!, started.events)
                scheduleAI()
            }
        }
    }

    fun submit(action: GameAction) {
        if (disposed) return
        val cur = state ?: return
        val effective = if (action.playerId.isNullOrBlank()) action.copy(playerId = HUMAN_ID) else action
        val res = Engine.applyAction(cur, effective, rng)
        if (res.error != null) {
            onError(res.error)
            return
        }
        val ns = res.state ?: return
        state = ns
        onBatch(ns, res.events)
        scheduleAI()
    }

    fun setAiSpeed(speed: String) {
        if (speed in setOf("fast", "normal", "slow")) {
            speedOverride = speed
            synchronized(this) {
                aiFuture?.cancel(false)
                aiFuture = null
                scheduleAI()
            }
        }
    }

    fun currentState(): GameState? = state

    private fun scheduleAI() {
        if (disposed) return
        synchronized(this) {
            aiFuture?.cancel(false)
            aiFuture = null
            val s = state ?: return
            if (s.gameOver) return
            val actorId: String? = when (s.phase) {
                "orderRoll" -> if (s.orderRollFinished) null else s.orderRollPending.firstOrNull()
                "auction" -> s.auction?.currentBidderId()
                "awaitingDebt" -> s.pendingDebt?.debtorId
                "awaitingRoll", "awaitingBuy", "awaitingLandingBuild" -> s.currentPlayer()?.id
                else -> null
            } ?: return
            if (actorId == HUMAN_ID) return
            val delay = when (speedOverride ?: s.settings.aiSpeed) {
                "fast" -> 420L
                "slow" -> 2000L
                else -> 1050L
            }
            val seqAt = s.seq
            try {
                aiFuture = scheduler.schedule({
                    if (disposed) return@schedule
                    synchronized(this) {
                        val latest = state ?: return@synchronized
                        if (latest.seq != seqAt || latest.gameOver) return@synchronized
                        val act = Engine.chooseAIAction(latest) ?: return@synchronized
                        submit(act)
                    }
                }, delay, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
    }

    fun dispose() {
        disposed = true
        synchronized(this) {
            aiFuture?.cancel(false)
            aiFuture = null
        }
        scheduler.shutdownNow()
    }
}