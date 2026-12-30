package com.doubao.worldtour.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Attractions
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalPolice
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.doubao.worldtour.audio.Sfx
import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameEvent
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MAX_HOUSES
import com.doubao.worldtour.game.BoardMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

data class Banner(
    val id: Long,
    val text: String,
    val icon: ImageVector? = null,
    val tone: String = "info",
    val durationMs: Long = 1700L
)

/**
 * 抽卡弹窗状态。
 * step: 0 = 展示牌堆等待玩家亲手点击抽牌；1 = 洗牌；2 = 翻面亮出结果。
 */
data class CardReveal(
    val deck: String, val title: String, val text: String, val icon: String,
    val step: Int = 2, val human: Boolean = false, val nonce: Long = 0L
)

data class Floater(
    val id: Long,
    val text: String,
    val color: Color,
    val tile: Int,
    val playerId: String? = null
)

/**
 * 对局事件播放器：把服务端 / 单机引擎下发的扁平事件逐条翻译成棋盘动画。
 * - 棋子逐格跳跃、传送、骰子翻滚、金钱飘字、卡牌翻转、建筑拔起；
 * - 播放过程中维护一份渐进的工作状态，让 HUD 与过路费 / 建造 / 归属同步变化。
 */
class GameAnimator(
    private val map: BoardMap,
    private val tokens: SnapshotStateMap<String, TokenView>,
    private val diceState: MutableState<DiceView>,
    val banner: MutableState<Banner?>,
    val card: MutableState<CardReveal?>,
    val floaters: MutableState<List<Floater>>,
    private val sfx: Sfx
) {
    private var seq = 0L
    var pace: Float = 1f
    /** 本机真人玩家的 id：只有他能触发“亲手抽牌”，其余玩家由系统自动翻牌。 */
    var humanId: String? = null

    private var drawSignal: CompletableDeferred<Unit>? = null
    private var confirmSignal: CompletableDeferred<Unit>? = null

    /** 玩家点击牌堆后调用：结束等待，进入洗牌 → 翻牌阶段。 */
    fun confirmDraw() {
        drawSignal?.complete(Unit)
    }

    /** 翻牌亮出结果后，玩家点击「确认并继续」才结算后续事件。 */
    fun confirmCard() {
        confirmSignal?.complete(Unit)
    }

    private fun nextId(): Long = ++seq

    fun setBanner(text: String, icon: ImageVector?, tone: String = "info", durationMs: Long = 1700L) {
        banner.value = Banner(nextId(), text, icon, tone, durationMs)
    }

    fun removeFloaters(ids: Set<Long>) {
        if (ids.isEmpty()) return
        floaters.value = floaters.value.filterNot { it.id in ids }
    }

    private fun addFloater(text: String, color: Color, tile: Int, playerId: String?) {
        floaters.value = floaters.value + Floater(nextId(), text, color, tile, playerId)
    }

    private fun targetFor(state: GameState, playerIdx: Int, tile: Int, excludeId: String?): Offset {
        val others = state.players.count { !it.bankrupt && it.pos == tile && it.id != excludeId }
        return tokenTarget(playerIdx, tile, map, others + 1)
    }

    /** 清空并按照状态快照重置所有棋子位置（用于首次进入、重连、同步）。 */
    fun resetFromState(state: GameState) {
        tokens.clear()
        state.players.forEachIndexed { idx, p ->
            if (!p.bankrupt) {
                val t = targetFor(state, idx, p.pos, null)
                tokens[p.id] = TokenView(t.x, t.y, 0f)
            }
        }
        diceState.value = idleDice(state.dice)
        banner.value = null
        card.value = null
        drawSignal?.complete(Unit)
        drawSignal = null
        confirmSignal?.complete(Unit)
        confirmSignal = null
        floaters.value = emptyList()
    }

    /** 静置状态下的骰子视图：单骰（state.dice 只有 1 个点数）时 d2 = 0，只画一颗骰子。 */
    private fun idleDice(dice: List<Int>): DiceView = DiceView(
        d1 = dice.getOrElse(0) { 1 }.coerceIn(1, 6),
        d2 = if (dice.size >= 2) dice.getOrElse(1) { 1 }.coerceIn(1, 6) else 0,
        rolling = false, progress = 1f
    )

    private fun syncFinalTokens(state: GameState) {
        tokens.clear()
        state.players.forEachIndexed { idx, p ->
            if (!p.bankrupt) {
                val t = targetFor(state, idx, p.pos, null)
                tokens[p.id] = TokenView(t.x, t.y, 0f)
            }
        }
        diceState.value = idleDice(state.dice)
    }

    /** 顺序播放一批事件；start 为播放前的状态，end 为这批事件结算后的权威状态。 */
    suspend fun playBatch(
        start: GameState, end: GameState, events: List<GameEvent>,
        onState: (GameState) -> Unit = {}
    ) {
        val work = start.deepCopy()
        for (ev in events) {
            applyEvent(work, ev)
            onState(work.deepCopy())
        }
        syncFinalTokens(end)
        card.value = null
    }

    private fun signed(n: Int): String = (if (n >= 0) "+¥" else "−¥") + kotlin.math.abs(n)

    private fun moneyTone(delta: Int): Color = if (delta >= 0) C.Good else C.Bad

    private suspend fun applyEvent(work: GameState, ev: GameEvent) {
        when (ev.type) {
            "gameStart" -> {
                work.phase = "awaitingRoll"
                setBanner("游戏开始 · ${ev.text ?: map.name}", Icons.Rounded.Public, "gold", 2200L)
                sfx.play("turn", 0.7f)
                delay((260f * pace).toLong().coerceAtLeast(60L))
            }

            "orderStart" -> {
                work.phase = "orderRoll"
                setBanner("开局定出手顺序 · 依次摇骰子，点数大者先手", Icons.Rounded.Casino, "gold", 1900L)
                sfx.play("turn", 0.6f)
                delay((320f * pace).toLong().coerceAtLeast(80L))
            }

            "orderRoll" -> {
                val d = ev.dice ?: listOf(1, 1)
                val single = d.size == 1
                val d1 = d.getOrElse(0) { 1 }.coerceIn(1, 6)
                val d2 = if (single) 0 else d.getOrElse(1) { 1 }.coerceIn(1, 6)
                rollDice(d1, d2)
                val text = if (single) "$d1 点" else "$d1 + $d2 = ${d1 + d2} 点"
                val tie = (ev.value ?: 1) > 1
                setBanner("${nameOf(work, ev.playerId)} 定顺序摇出 $text${if (tie) " · 加赛" else ""}", Icons.Rounded.Casino, "info", 1300L)
                sfx.play("coin", 0.55f)
                delay((300f * pace).toLong().coerceAtLeast(80L))
            }

            "orderDone" -> {
                setBanner("出手顺序已定：${ev.text ?: ""}", Icons.Rounded.EmojiEvents, "gold", 2200L)
                sfx.play("win", 0.7f)
                delay((380f * pace).toLong().coerceAtLeast(90L))
            }

            "dice" -> {
                val d = ev.dice ?: listOf(1, 1)
                val single = d.size == 1
                val d1 = d.getOrElse(0) { 1 }.coerceIn(1, 6)
                val d2 = if (single) 0 else d.getOrElse(1) { 1 }.coerceIn(1, 6)
                rollDice(d1, d2)
                if (single) {
                    // 单骰没有双数：掷出任何点数都只走对应步数，不再加掷
                    setBanner("${nameOf(work, ev.playerId)} 掷出 $d1 点", Icons.Rounded.Casino, "info", 1150L)
                } else if (d1 == d2) {
                    setBanner("${nameOf(work, ev.playerId)} 掷出双数 $d1 + $d2 = ${d1 + d2} · 再掷一次！", Icons.Rounded.Casino, "gold", 1600L)
                } else {
                    setBanner("${nameOf(work, ev.playerId)} 掷出 $d1 + $d2 = ${d1 + d2}", Icons.Rounded.Casino, "info", 1150L)
                }
                delay((160f * pace).toLong().coerceAtLeast(40L))
            }

            "move" -> {
                val pid = ev.playerId ?: return
                val pIdx = work.players.indexOfFirst { it.id == pid }
                if (pIdx < 0) return
                val path = ev.path ?: emptyList()
                if (path.isNotEmpty()) hopAlong(work, pIdx, path)
                work.players[pIdx].pos = ev.to ?: work.players[pIdx].pos
                // 落定停顿：让玩家看清棋子停在哪一格，再弹出后续事件（购地 / 过路费 / 卡牌等）
                if (path.isNotEmpty()) delay((380f * pace).toLong().coerceAtLeast(150L))
                if (ev.bonus == true) {
                    setBanner("${work.players[pIdx].name} 经过起点，领取 ¥${Engine.startSalaryOf(work)}", Icons.Rounded.Luggage, "gold", 1500L)
                }
            }

            "teleport" -> {
                val pid = ev.playerId
                val dest = ev.to
                if (pid != null && dest != null) {
                    val pIdx = work.players.indexOfFirst { it.id == pid }
                    if (pIdx >= 0) {
                        jumpTo(work, pIdx, dest)
                        work.players[pIdx].pos = dest
                        delay((300f * pace).toLong().coerceAtLeast(110L))
                    }
                    if (ev.reason != "jail" && ev.reason != null) {
                        setBanner("${nameOf(work, pid)} 前往「${map.tile(dest).name}」", Icons.Rounded.Flag, "info", 1400L)
                    }
                }
            }

            "money" -> {
                val p = work.player(ev.playerId)
                val delta = ev.delta ?: 0
                if (p != null && delta != 0) {
                    p.cash = (p.cash + delta).coerceAtLeast(0)
                    val tile = ev.tile ?: p.pos
                    addFloater(signed(delta), moneyTone(delta), tile, p.id)
                    sfx.play(if (delta > 0) "coin" else "click", 0.55f)
                    val reason = ev.reason ?: ""
                    if (reason.startsWith("测试")) {
                        setBanner("测试工具：${reason} ${signed(delta)}", Icons.Rounded.Settings, "info", 1500L)
                    } else if (delta < 0 && (reason.contains("税") || reason.contains("罚款") || reason.contains("保释金"))) {
                        setBanner("${p.name} 缴纳${reason} ¥${-delta}", Icons.Rounded.Savings, "bad", 1600L)
                    }
                }
            }

            "buy" -> {
                val tile = ev.tile ?: return
                val o = work.owned.getOrNull(tile) ?: return
                o.owner = ev.playerId
                o.houses = 0
                work.pendingPurchase = null
                work.phase = "awaitingRoll"
                setBanner("${nameOf(work, ev.playerId)} 买下「${map.tile(tile).name}」", Icons.Rounded.Flag, "gold", 1700L)
                sfx.play("buy", 0.9f)
                delay((300f * pace).toLong().coerceAtLeast(70L))
            }

            "pass" -> {
                work.pendingPurchase = null
                work.phase = "awaitingRoll"
                val t = ev.tile
                setBanner("${nameOf(work, ev.playerId)} 放弃购买${if (t != null) "「${map.tile(t).name}」" else ""}", Icons.Rounded.Close, "info", 1400L)
                sfx.play("click", 0.6f)
                delay((180f * pace).toLong().coerceAtLeast(50L))
            }

            "offer" -> {
                work.pendingPurchase = ev.tile
                work.phase = "awaitingBuy"
            }

            "rent" -> {
                val payer = work.player(ev.playerId)
                val payee = work.player(ev.targetId)
                val paid = ev.value ?: 0
                if (payer != null) payer.cash = (payer.cash - paid).coerceAtLeast(0)
                if (payee != null) payee.cash += paid
                val tile = ev.tile ?: payer?.pos ?: 0
                if (paid > 0) {
                    addFloater("−¥$paid", C.Bad, tile, payer?.id)
                    if (payee != null) addFloater("+¥$paid", C.Good, tile, payee.id)
                }
                setBanner(
                    "${payer?.name ?: "玩家"} 向 ${payee?.name ?: "房主"} 支付${ev.reason ?: "过路费"} ¥$paid",
                    Icons.Rounded.Savings, "info", 1800L
                )
                sfx.play("coin", 0.75f, 0.9f)
                delay((320f * pace).toLong().coerceAtLeast(70L))
            }

            "card" -> {
                val deck = ev.deck ?: "chance"
                val id = nextId()
                val human = ev.playerId != null && ev.playerId == humanId
                val base = CardReveal(
                    deck, ev.title ?: "", ev.text ?: "", ev.icon ?: "compass",
                    step = 0, human = human, nonce = id
                )
                // 阶段 0：真人玩家必须亲手点击牌堆才会抽牌；其他玩家短暂停顿后自动抽
                card.value = base
                sfx.play("card", 0.45f, 1.15f)
                if (human) {
                    val signal = CompletableDeferred<Unit>()
                    drawSignal = signal
                    try {
                        signal.await()
                    } finally {
                        if (drawSignal === signal) drawSignal = null
                    }
                    if (card.value?.nonce != id) return
                } else {
                    delay((420f * pace).toLong().coerceAtLeast(160L))
                }
                // 阶段 1：洗牌动画
                sfx.play("card", 0.62f, 0.9f)
                card.value = base.copy(step = 1)
                delay((620f * pace).toLong().coerceAtLeast(300L))
                // 阶段 2：翻面亮牌；真人玩家必须点「确认并继续」才会进入结算，其他玩家自动翻面后短暂停顿
                card.value = base.copy(step = 2)
                sfx.play("card", 0.92f, 1.06f)
                if (human) {
                    val signal = CompletableDeferred<Unit>()
                    confirmSignal = signal
                    try {
                        signal.await()
                    } finally {
                        if (confirmSignal === signal) confirmSignal = null
                    }
                    if (card.value?.nonce != id) return
                } else {
                    delay((1900f * pace).toLong().coerceAtLeast(800L))
                }
                card.value = null
                delay((60f * pace).toLong().coerceAtLeast(10L))
            }

            "build" -> {
                val tile = ev.tile ?: return
                val o = work.owned.getOrNull(tile) ?: return
                val houses = (ev.houses ?: (o.houses + 1)).coerceIn(1, MAX_HOUSES)
                o.houses = houses
                // 单次连建计数同步（落地建房窗口按本次窗口计，其余规则按本回合该格计）
                if (work.settings.buildRule == "landing") work.landingBuildCount++
                else work.turnTileBuilds[tile] = (work.turnTileBuilds[tile] ?: 0) + 1
                val free = ev.reason == "free"
                val suffix = if (houses >= 5) "建成地标酒店！" else "加盖到 $houses 级"
                setBanner("${nameOf(work, ev.playerId)} 在「${map.tile(tile).name}」${if (free) "免费升房 · " else ""}$suffix", Icons.Rounded.Apartment, "gold", 1700L)
                sfx.play("build", 0.9f, if (houses >= 5) 0.82f else 1f)
                delay((320f * pace).toLong().coerceAtLeast(70L))
            }

            "sellBuilding" -> {
                val tile = ev.tile ?: return
                val o = work.owned.getOrNull(tile) ?: return
                o.houses = (ev.houses ?: (o.houses - 1)).coerceAtLeast(0)
                val auto = ev.reason == "auto"
                if (auto && ev.amount != null) {
                    work.player(ev.playerId)?.let { it.cash += ev.amount }
                    addFloater("+¥${ev.amount}", C.Good, tile, ev.playerId)
                }
                setBanner("${nameOf(work, ev.playerId)} ${if (auto) "自动拆除" else "拆除"}「${map.tile(tile).name}」一层，回收 ¥${ev.amount ?: 0}", Icons.Rounded.Savings, if (auto) "bad" else "info", 1500L)
                sfx.play("sell", 0.75f)
                delay((200f * pace).toLong().coerceAtLeast(50L))
            }

            "sellProperty" -> {
                val tile = ev.tile ?: return
                val o = work.owned.getOrNull(tile) ?: return
                o.owner = null
                o.houses = 0
                val auto = ev.reason == "auto"
                if (auto && ev.amount != null) {
                    work.player(ev.playerId)?.let { it.cash += ev.amount }
                    addFloater("+¥${ev.amount}", C.Good, tile, ev.playerId)
                }
                setBanner("${nameOf(work, ev.playerId)} ${if (auto) "自动出售" else "出售"}「${map.tile(tile).name}」，回收 ¥${ev.amount ?: 0}", Icons.Rounded.Savings, if (auto) "bad" else "info", 1500L)
                sfx.play("sell", 0.75f, 0.9f)
                delay((220f * pace).toLong().coerceAtLeast(50L))
            }

            "jail" -> {
                val p = work.player(ev.playerId)
                if (p != null) {
                    p.inJail = true
                    p.jailTurns = 0
                    p.doublesCount = 0
                }
                setBanner("${nameOf(work, ev.playerId)} 被送进监狱", Icons.Rounded.LocalPolice, "bad", 1800L)
                sfx.play("jail", 0.85f)
                delay((340f * pace).toLong().coerceAtLeast(80L))
            }

            "jailRelease" -> {
                val p = work.player(ev.playerId) ?: return
                p.inJail = false
                p.jailTurns = 0
                val text = when (ev.reason) {
                    "double" -> "${p.name} 掷出双数，越狱成功！"
                    "card" -> "${p.name} 使用免罪卡，走出监狱"
                    "bail" -> "${p.name} 缴纳保释金，走出监狱"
                    else -> "${p.name} 缴纳保释金，重获自由"
                }
                setBanner(text, Icons.Rounded.Key, "good", 1600L)
                sfx.play("coin", 0.5f, 1.15f)
                delay((180f * pace).toLong().coerceAtLeast(50L))
            }

            "jailStay" -> {
                val p = work.player(ev.playerId)
                val attempt = ev.attempt ?: (p?.jailTurns ?: 1)
                if (p != null) p.jailTurns = attempt
                val d = ev.dice
                val rollText = when {
                    d != null && d.size >= 2 -> "掷出 ${d[0]}+${d[1]}"
                    d != null && d.size == 1 -> "掷出 ${d[0]} 点，没能越狱"
                    else -> "没掷出双数"
                }
                setBanner("${nameOf(work, ev.playerId)} $rollText，继续留在监狱（第 $attempt/3 次）", Icons.Rounded.LocalPolice, "bad", 1800L)
                sfx.play("fail", 0.65f)
                delay((300f * pace).toLong().coerceAtLeast(70L))
            }

            "jailFree" -> {
                val p = work.player(ev.playerId)
                if (p != null) p.jailFree = p.jailFree + 1
                setBanner("${nameOf(work, ev.playerId)} 获得一张「免罪卡」", Icons.Rounded.Key, "gold", 1600L)
                sfx.play("card", 0.7f)
                delay((200f * pace).toLong().coerceAtLeast(50L))
            }

            "extraRoll" -> {
                work.pendingPurchase = null
                work.pendingBuildTile = null
                work.pendingExtraRoll = true
                work.landingBuildCount = 0
                work.phase = "awaitingRoll"
                // 双数奖励或卡牌效果（如「再掷一次」卡）都会发这个事件，统一用中性文案
                setBanner("${nameOf(work, ev.playerId)} 奖励：再掷一次！", Icons.Rounded.Casino, "gold", 1500L)
                sfx.play("turn", 0.65f)
                delay((280f * pace).toLong().coerceAtLeast(70L))
            }

            "turn" -> {
                val idx = work.players.indexOfFirst { it.id == ev.playerId }
                if (idx >= 0) work.current = idx
                ev.round?.let { work.round = it }
                work.pendingPurchase = null
                work.pendingBuildTile = null
                work.pendingExtraRoll = false
                work.phase = "awaitingRoll"
                work.turnBuilds = 0
                work.turnTileBuilds.clear()
                work.landingBuildCount = 0
                setBanner("轮到 ${nameOf(work, ev.playerId)} 行动", Icons.Rounded.Casino, "info", 1050L)
                sfx.play("turn", 0.5f)
            }

            "bankrupt" -> {
                val p = work.player(ev.playerId)
                if (p != null) {
                    p.bankrupt = true
                    p.cash = 0
                    p.inJail = false
                    p.jailTurns = 0
                    p.jailFree = 0
                    work.owned.forEach { o ->
                        if (o.owner == p.id) {
                            o.owner = null
                            o.houses = 0
                        }
                    }
                    tokens.remove(p.id)
                }
                setBanner("${nameOf(work, ev.playerId)} 资金耗尽，破产出局", Icons.Rounded.AccountBalanceWallet, "bad", 2000L)
                sfx.play("fail", 0.95f)
                delay((460f * pace).toLong().coerceAtLeast(110L))
            }

            "jackpot" -> {
                val p = work.player(ev.playerId)
                val amt = ev.amount ?: 0
                work.freeParkingPot = 0
                setBanner("${p?.name ?: "玩家"} 领走免费停车奖池 ¥$amt", Icons.Rounded.CardGiftcard, "gold", 1900L)
                sfx.play("coin", 0.85f, 1.1f)
                delay((340f * pace).toLong().coerceAtLeast(80L))
            }

            "landSelf" -> {
                val tile = ev.tile
                if (tile != null) {
                    setBanner("${nameOf(work, ev.playerId)} 回到自己的「${map.tile(tile).name}」", Icons.Rounded.Flag, "info", 1300L)
                    delay((160f * pace).toLong().coerceAtLeast(40L))
                }
            }

            "landingBuild" -> {
                val tile = ev.tile
                work.phase = "awaitingLandingBuild"
                work.pendingBuildTile = tile
                work.landingBuildCount = 0
                work.pendingExtraRoll = ev.bonus == true
                if (tile != null) {
                    setBanner("${nameOf(work, ev.playerId)} 落在自己的「${map.tile(tile).name}」，可落地建房", Icons.Rounded.Apartment, "gold", 1500L)
                    sfx.play("turn", 0.6f)
                    delay((260f * pace).toLong().coerceAtLeast(70L))
                }
            }

            "landingDone" -> {
                work.pendingBuildTile = null
                work.pendingExtraRoll = false
                work.phase = "awaitingRoll"
            }

            "gameOver" -> {
                work.gameOver = true
                work.phase = "gameOver"
                work.winnerId = ev.playerId
                work.pendingPurchase = null
                work.pendingBuildTile = null
                work.pendingExtraRoll = false
                setBanner("${nameOf(work, ev.playerId)} 赢得本局！", Icons.Rounded.Attractions, "gold", 2800L)
                sfx.play("win", 0.9f)
                delay((720f * pace).toLong().coerceAtLeast(180L))
            }

            "debug" -> {
                work.forcedDiceSum = ev.value
                if (ev.value != null) {
                    setBanner("测试工具：下次骰子点数和固定为 ${ev.value}", Icons.Rounded.Settings, "info", 1500L)
                } else {
                    setBanner("测试工具：已恢复随机骰子", Icons.Rounded.Settings, "info", 1300L)
                }
                sfx.play("click", 0.6f)
                delay((140f * pace).toLong().coerceAtLeast(40L))
            }

            "stationRoll" -> {
                val d = ev.dice ?: listOf(1, 1)
                val single = d.size == 1
                val d1 = d.getOrElse(0) { 1 }.coerceIn(1, 6)
                val d2 = if (single) 0 else d.getOrElse(1) { 1 }.coerceIn(1, 6)
                rollDice(d1, d2)
                val pips = ev.amount ?: (d1 + d2)
                val txt = if (single) "$d1 点" else "$d1 + $d2 = $pips 点"
                setBanner("${nameOf(work, ev.playerId)} 为水电站过路费投出 $txt", Icons.Rounded.Casino, "gold", 1700L)
                delay((220f * pace).toLong().coerceAtLeast(60L))
            }

            "shieldBlock" -> {
                val tile = ev.tile
                setBanner(
                    "${nameOf(work, ev.playerId)} 的护身符生效，免付过路费 ¥${ev.amount ?: 0}",
                    Icons.Rounded.Key, "good", 1800L
                )
                work.player(ev.playerId)?.let { if (it.rentShield > 0) it.rentShield -= 1 }
                if (tile != null) addFloater("护身符免付", C.GoldBright, tile, ev.playerId)
                sfx.play("card", 0.7f, 1.1f)
                delay((320f * pace).toLong().coerceAtLeast(70L))
            }

            "shieldGain" -> {
                val p = work.player(ev.playerId)
                if (p != null) p.rentShield = ev.value ?: (p.rentShield + 1)
                setBanner("${nameOf(work, ev.playerId)} 获得免过路费护身符", Icons.Rounded.Key, "good", 1600L)
                sfx.play("card", 0.68f)
                delay((180f * pace).toLong().coerceAtLeast(50L))
            }

            "salaryCouponGain" -> {
                work.player(ev.playerId)?.let { it.salaryDouble = true }
                setBanner("${nameOf(work, ev.playerId)} 获得双倍工资券（下次经过起点 ×2）", Icons.Rounded.Luggage, "gold", 1700L)
                sfx.play("coin", 0.6f, 1.15f)
                delay((200f * pace).toLong().coerceAtLeast(50L))
            }

            "salaryCoupon" -> {
                work.player(ev.playerId)?.let { it.salaryDouble = false }
                setBanner("${nameOf(work, ev.playerId)} 双倍工资券生效！起点工资 ¥${ev.amount ?: 0}", Icons.Rounded.Luggage, "gold", 1800L)
                sfx.play("coin", 0.8f, 1.2f)
                delay((240f * pace).toLong().coerceAtLeast(70L))
            }

            "swap" -> {
                val a = work.player(ev.playerId)
                val b = work.player(ev.targetId)
                if (a != null && b != null) {
                    val ia = work.players.indexOfFirst { it.id == a.id }
                    val ib = work.players.indexOfFirst { it.id == b.id }
                    val pa = a.pos
                    val pb = b.pos
                    if (ia >= 0 && pa != pb) {
                        jumpTo(work, ia, pb)
                        a.pos = pb
                    }
                    if (ib >= 0 && pa != pb) {
                        jumpTo(work, ib, pa)
                        b.pos = pa
                    }
                    setBanner("${a.name} 与 ${b.name} 互换位置", Icons.Rounded.SwapHoriz, "info", 1800L)
                    sfx.play("hop", 0.7f, 1.1f)
                    delay((420f * pace).toLong().coerceAtLeast(120L))
                }
            }

            "gift" -> {
                val p = work.player(ev.playerId)
                if (p != null) p.jailFree = ev.value ?: (p.jailFree + 1)
                setBanner("${nameOf(work, ev.playerId)} 收到一张「免罪卡」", Icons.Rounded.Key, "gold", 1600L)
                sfx.play("card", 0.7f)
                delay((200f * pace).toLong().coerceAtLeast(50L))
            }

            "auctionStart" -> {
                val tile = ev.tile ?: return
                setBanner("拍卖「${map.tile(tile).name}」· 起拍价 ¥${ev.amount ?: 0}", Icons.Rounded.Savings, "gold", 1900L)
                sfx.play("turn", 0.7f)
                delay((420f * pace).toLong().coerceAtLeast(120L))
            }

            "auctionBid" -> {
                setBanner("${nameOf(work, ev.playerId)} 出价 ¥${ev.amount ?: 0}", Icons.Rounded.Savings, "gold", 1300L)
                sfx.play("coin", 0.6f, 1.05f)
                delay((260f * pace).toLong().coerceAtLeast(70L))
            }

            "auctionPass" -> {
                setBanner("${nameOf(work, ev.playerId)} 放弃竞拍", Icons.Rounded.Close, "info", 1100L)
                sfx.play("click", 0.5f)
                delay((160f * pace).toLong().coerceAtLeast(40L))
            }

            "auctionSold" -> {
                val tile = ev.tile ?: return
                work.owned.getOrNull(tile)?.let { it.owner = ev.playerId; it.houses = 0 }
                work.phase = "awaitingRoll"
                work.auction = null
                setBanner("🔨 ${nameOf(work, ev.playerId)} 以 ¥${ev.amount ?: 0} 拍得「${map.tile(tile).name}」", Icons.Rounded.Flag, "gold", 2100L)
                sfx.play("buy", 0.9f)
                delay((420f * pace).toLong().coerceAtLeast(120L))
            }

            "auctionFailed" -> {
                work.phase = "awaitingRoll"
                work.auction = null
                setBanner("「${map.tile(ev.tile ?: 0).name}」无人出价，流拍", Icons.Rounded.Close, "info", 1600L)
                sfx.play("fail", 0.6f)
                delay((260f * pace).toLong().coerceAtLeast(70L))
            }

            "tradeOffer" -> {
                val tile = ev.tile ?: return
                setBanner("${nameOf(work, ev.playerId)} 向 ${nameOf(work, ev.targetId)} 求购「${map.tile(tile).name}」出价 ¥${ev.amount ?: 0}", Icons.Rounded.Savings, "info", 1900L)
                sfx.play("turn", 0.6f)
                delay((360f * pace).toLong().coerceAtLeast(100L))
            }

            "tradeRejected" -> {
                setBanner("${nameOf(work, ev.targetId)} 拒绝了求购", Icons.Rounded.Close, "info", 1400L)
                sfx.play("click", 0.55f)
                delay((160f * pace).toLong().coerceAtLeast(40L))
            }

            "saleOffer" -> {
                val tile = ev.tile ?: return
                setBanner("${nameOf(work, ev.playerId)} 向 ${nameOf(work, ev.targetId)} 出售「${map.tile(tile).name}」，要价 ¥${ev.amount ?: 0}", Icons.Rounded.Savings, "info", 1900L)
                sfx.play("turn", 0.6f)
                delay((360f * pace).toLong().coerceAtLeast(100L))
            }

            "saleRejected" -> {
                setBanner("${nameOf(work, ev.targetId)} 婉拒了出售请求", Icons.Rounded.Close, "info", 1400L)
                sfx.play("click", 0.55f)
                delay((160f * pace).toLong().coerceAtLeast(40L))
            }

            "tradeDone" -> {
                val tile = ev.tile ?: return
                work.owned.getOrNull(tile)?.let { it.owner = ev.playerId; it.houses = 0 }
                work.pendingTrade = null
                setBanner("🤝 ${nameOf(work, ev.playerId)} 以 ¥${ev.amount ?: 0} 买下「${map.tile(tile).name}」", Icons.Rounded.Flag, "gold", 2000L)
                sfx.play("buy", 0.85f)
                delay((380f * pace).toLong().coerceAtLeast(110L))
            }
        }
    }

    private fun nameOf(state: GameState, id: String?): String = state.player(id)?.name ?: "玩家"

    private suspend fun rollDice(d1: Int, d2: Int) {
        // 每次掷骰换一个新随机种子，让翻滚中的点数、旋转方向都不一样
        val seed = Random.nextInt()
        diceState.value = DiceView(d1, d2, true, 0f, seed)
        // 骰子滚动声：0.98 秒逐渐减速的咔嗒声（dice_roll），随动画速度微调音高；落定时再播两声清脆的落定声（dice_land）
        sfx.play("dice_roll", 0.9f, (1f / pace.coerceIn(0.5f, 1.6f)).coerceIn(0.8f, 1.25f))
        val dur = (880f * pace).toLong().coerceAtLeast(150L)
        val startNanos = withFrameNanos { it }
        var rattled = false
        while (true) {
            val now = withFrameNanos { it }
            val t = ((now - startNanos) / (dur * 1_000_000f)).coerceIn(0f, 1f)
            diceState.value = DiceView(d1, d2, t < 1f, t, seed)
            if (!rattled && t > 0.62f) {
                // 后半段轻补一声闷响，与主滚动声错开，避免单调节奏
                rattled = true
                sfx.play("dice", 0.34f, 1.08f)
            }
            if (t >= 1f) break
        }
        diceState.value = DiceView(d1, d2, false, 1f, seed)
        sfx.play("dice_land", 0.92f, 1f)
        delay((180f * pace).toLong().coerceAtLeast(40L))
    }

    private suspend fun hopAlong(work: GameState, pIdx: Int, path: List<Int>) {
        val pid = work.players[pIdx].id
        val cur = tokens[pid]
        if (cur == null) {
            val t = targetFor(work, pIdx, work.players[pIdx].pos, pid)
            tokens[pid] = TokenView(t.x, t.y, 0f)
        }
        // 每跳略慢一些：单步约 165ms、长路径按总时长摊薄但不低于 100ms，方便看清棋子逐格落点
        val perHop = if (path.size > 6) 960f / path.size else 165f
        val dur = (perHop * pace).toLong().coerceIn(100L, 300L)
        for (tile in path) {
            val from = tokens[pid] ?: continue
            val target = targetFor(work, pIdx, tile, pid)
            animateToken(pid, Offset(from.x, from.z), target, 0.66f, dur)
            work.players[pIdx].pos = tile
            sfx.play("hop", 0.42f, 0.92f + (tile % 5) * 0.045f)
            val gap = (42f * pace).toLong()
            if (gap > 0) delay(gap)
        }
    }

    private suspend fun jumpTo(work: GameState, pIdx: Int, dest: Int) {
        val pid = work.players[pIdx].id
        val from = tokens[pid] ?: run {
            val f = targetFor(work, pIdx, work.players[pIdx].pos, pid)
            TokenView(f.x, f.y, 0f)
        }
        val target = targetFor(work, pIdx, dest, pid)
        animateToken(pid, Offset(from.x, from.z), target, 0.95f, (540f * pace).toLong().coerceAtLeast(240L))
        sfx.play("hop", 0.55f, 1.22f)
    }

    private suspend fun animateToken(
        pid: String, from: Offset, to: Offset, hopHeight: Float, durationMs: Long
    ) {
        val dur = durationMs.coerceAtLeast(20L)
        val startNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val t = ((now - startNanos) / (dur * 1_000_000f)).coerceIn(0f, 1f)
            val hop = sin(t * PI).toFloat() * hopHeight
            tokens[pid] = TokenView(
                from.x + (to.x - from.x) * t,
                from.y + (to.y - from.y) * t,
                hop
            )
            if (t >= 1f) break
        }
        tokens[pid] = TokenView(to.x, to.y, 0f)
    }
}