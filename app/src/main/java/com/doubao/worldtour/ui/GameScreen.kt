package com.doubao.worldtour.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Attractions
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.doubao.worldtour.MainViewModel
import com.doubao.worldtour.Screen
import com.doubao.worldtour.audio.Sfx
import com.doubao.worldtour.game.BoardMap
import com.doubao.worldtour.game.DebtInfo
import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameLog
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.MAX_HOUSES
import com.doubao.worldtour.game.Player
import com.doubao.worldtour.game.RENT_MULT
import com.doubao.worldtour.game.SaleBreakdown
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlin.math.min

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun GameScreen(vm: MainViewModel, sfx: Sfx) {
    val committed = vm.state
    if (committed == null) {
        // 牌桌还没发下来时先显示加载占位，绝不自动跳走（否则会打断刚开局的对局）
        AppBackground {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = C.Gold, strokeWidth = 3.dp, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("正在准备牌桌…", color = C.Muted, fontSize = 14.sp)
                }
            }
        }
        return
    }
    val map = remember(committed.mapId) { MapRegistry.byId(committed.mapId) }
    val tokens = remember(map.id) { mutableStateMapOf<String, TokenView>() }
    // 初始骰子视图：单骰模式只显示 1 颗（d2 = 0），双骰显示 2 颗，不再出现“没投时显示两颗骰子”
    val diceState = remember(map.id) { mutableStateOf(DiceView(1, if (committed.settings.diceCount == 1) 0 else 1)) }
    val banner = remember(map.id) { mutableStateOf<Banner?>(null) }
    val card = remember(map.id) { mutableStateOf<CardReveal?>(null) }
    val floaters = remember(map.id) { mutableStateOf<List<Floater>>(emptyList()) }
    val animator = remember(map.id) {
        GameAnimator(map, tokens, diceState, banner, card, floaters, sfx)
    }
    val display = remember(map.id) { mutableStateOf<GameState?>(null) }
    var animBusy by remember(map.id) { mutableStateOf(true) }
    var actionLock by remember(map.id) { mutableStateOf(false) }
    var selectedTile by remember(map.id) { mutableStateOf<Int?>(null) }
    var showPropsOf by remember(map.id) { mutableStateOf<String?>(null) }
    // 待购买阶段现金不足 → 打开「我的城市」拆楼 / 卖地凑钱（期间隐藏购买弹窗，返回后仍回到购买）
    var raiseMoneyForPurchase by remember(map.id) { mutableStateOf(false) }
    // 凑钱买地时：把我的地产按自定价格卖给其他玩家
    var sellToPlayerFor by remember(map.id) { mutableStateOf<Int?>(null) }
    var showRules by remember(map.id) { mutableStateOf(false) }
    var showDebug by remember(map.id) { mutableStateOf(false) }
    var showLog by remember(map.id) { mutableStateOf(false) }
    var showLeave by remember(map.id) { mutableStateOf(false) }
    var gameOverDismissed by remember(map.id) { mutableStateOf(false) }
    var soloSpeed by remember(map.id) { mutableStateOf(committed.settings.aiSpeed) }
    var soundOn by remember { mutableStateOf(sfx.enabled) }
    var showSound by remember { mutableStateOf(false) }
    var proposeTradeFor by remember(map.id) { mutableStateOf<Int?>(null) }
    var auctionStartFor by remember(map.id) { mutableStateOf<Int?>(null) }
    var bankruptStep by remember(map.id) { mutableIntStateOf(0) }
    val st = display.value ?: committed
    animator.humanId = vm.myId

    // ---------- 消费事件批次，顺序播放动画 ----------
    LaunchedEffect(map.id, vm.isSolo) {
        for (batch in vm.batches) {
            animBusy = true
            actionLock = false
            if (batch.events.isNullOrEmpty()) {
                val prev = display.value
                val snap = batch.state
                if (prev != null && prev.mapId == snap.mapId && prev.seq >= snap.seq) {
                    // 已经播过这份（或更新的）状态：只同步权威状态，不打断当前画面
                    display.value = snap.deepCopy()
                    vm.updateCommittedState(snap)
                    animBusy = !vm.batches.isEmpty
                    continue
                }
                val synth = if (prev != null && prev.mapId == snap.mapId) synthCatchUpEvents(prev, snap, map) else emptyList()
                if (prev != null && synth.isNotEmpty()) {
                    // 快照没带事件（重连 / 心跳补齐 / 漏收广播）：用前后状态差异合成追赶动画，客人也能看到掷骰与逐格跳动
                    val backlog = !vm.batches.isEmpty
                    animator.pace = if (backlog) 0.42f else 0.82f
                    animator.playBatch(prev, snap, synth) { live -> display.value = live }
                } else {
                    animator.pace = 1f
                    animator.resetFromState(snap)
                }
                display.value = snap.deepCopy()
                vm.updateCommittedState(snap)
                animBusy = !vm.batches.isEmpty
                continue
            }
            val start = display.value ?: batch.state
            val backlog = !vm.batches.isEmpty
            val involvesMe = batch.events.any { it.playerId == vm.myId || it.targetId == vm.myId }
            val basePace = if (involvesMe) 1f else 0.72f
            animator.pace = if (backlog) minOf(basePace, 0.38f) else basePace
            animator.playBatch(start, batch.state, batch.events) { live -> display.value = live }
            val done = batch.state.deepCopy()
            display.value = done
            vm.updateCommittedState(done)
            animBusy = !vm.batches.isEmpty
        }
    }

    // 状态推进后解除操作锁；同时兜底清除（错误提示时没有新批次）
    LaunchedEffect(vm.state?.seq) { actionLock = false }
    LaunchedEffect(actionLock) {
        if (actionLock) {
            delay(1800)
            actionLock = false
        }
    }

    // 横幅自动消失
    val bannerValue = banner.value
    LaunchedEffect(bannerValue?.id) {
        if (bannerValue != null) {
            delay(bannerValue.durationMs)
            if (banner.value?.id == bannerValue.id) banner.value = null
        }
    }

    // 金钱飘字自动清理
    val floaterCount = floaters.value.size
    LaunchedEffect(floaterCount) {
        val snap = floaters.value
        if (snap.isNotEmpty()) {
            delay(1150)
            animator.removeFloaters(snap.map { it.id }.toSet())
        }
    }

    val me = st.players.firstOrNull { it.id == vm.myId }
    val cur = if (st.gameOver) null else st.currentPlayer()
    val myTurn = !st.gameOver && cur?.id == vm.myId
    val canAct = myTurn && !animBusy && !actionLock
    val pendingDebt = st.pendingDebt
    val auctionState = st.auction
    val pendingTrade = st.pendingTrade
    val uiBusy = actionLock || animBusy
    // 欠债筹钱 60 秒倒计时：进入拍卖出价 / 等待买家回应（pendingTrade）或动画期间暂停
    var debtLeft by remember(pendingDebt) { mutableIntStateOf(60) }
    val debtTimerRunning = pendingDebt != null && st.phase == "awaitingDebt" && pendingTrade == null &&
        pendingDebt.debtorId == vm.myId && !animBusy
    LaunchedEffect(debtTimerRunning, pendingDebt) {
        if (!debtTimerRunning) return@LaunchedEffect
        while (debtLeft > 0) {
            delay(1000)
            debtLeft -= 1
        }
        if (!actionLock) vm.submitAction(GameAction("debtAuto", playerId = vm.myId))
    }
    val canBankruptNow = !st.gameOver && st.phase != "auction" && st.phase != "lobby" && me?.bankrupt != true
    val myOwned = st.owned.count { it.owner == vm.myId }
    // 买下 / 放弃 / 进入欠款后离开待购买阶段，复位「凑钱买地」状态
    LaunchedEffect(st.phase) { if (st.phase != "awaitingBuy") raiseMoneyForPurchase = false }
    val followTarget = tileWorldCenter(cur?.pos ?: 0, map)

    fun act(action: GameAction, sound: String = "click") {
        if (actionLock) return
        actionLock = true
        sfx.play(sound, 0.65f)
        vm.submitAction(action)
    }

    fun actAfterSound(action: GameAction, sound: String) {
        if (actionLock) return
        actionLock = true
        sfx.play(sound, 0.75f)
        vm.submitAction(action)
    }

    BackHandler(enabled = true) {
        when {
            card.value != null -> Unit
            proposeTradeFor != null || auctionStartFor != null || sellToPlayerFor != null -> { proposeTradeFor = null; auctionStartFor = null; sellToPlayerFor = null }
            bankruptStep > 0 -> bankruptStep = 0
            showLeave || showDebug || showRules || showPropsOf != null || showLog || selectedTile != null || showSound -> {
                showLeave = false; showDebug = false; showRules = false; showPropsOf = null; showLog = false; selectedTile = null; showSound = false
                raiseMoneyForPurchase = false
            }
            else -> showLeave = true
        }
    }

    AppBackground {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 1000.dp
            val content: @Composable (Modifier) -> Unit = { mod ->
                Column(mod.safeDrawingPadding()) {
                    GameTopBar(
                        vm, st, soundOn = soundOn,
                        canBankrupt = canBankruptNow,
                        onBankrupt = { bankruptStep = 1; sfx.play("click", 0.4f) },
                        onToggleSound = {
                            showSound = true
                            sfx.play("click", 0.4f)
                        },
                        onLog = { showLog = true; sfx.play("click", 0.4f) },
                        onRules = { showRules = true; sfx.play("click", 0.4f) },
                        onDebug = { showDebug = true; sfx.play("click", 0.4f) },
                        onBack = { showLeave = true; sfx.play("click", 0.4f) }
                    )
                    if (wide) {
                        Row(Modifier.weight(1f)) {
                            PlayersPanel(st, vm.myId, Modifier.width(250.dp).padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), onPlayerTap = { pid -> showPropsOf = pid; sfx.play("click", 0.4f) })
                            Column(Modifier.weight(1f)) {
                                BoardBox(
                                    st, map, tokens, diceState, floaters.value, selectedTile, followTarget,
                                    banner.value, followPlayerId = cur?.id, myTurn = myTurn,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    sfx = sfx, onTileTap = { selectedTile = it }
                                )
                                BottomDock(
                                    vm, st, map, me, cur, myTurn, canAct, animBusy, actionLock, myOwned,
                                    onRoll = { act(GameAction("roll", playerId = vm.myId), "click") },
                                    onCities = { showPropsOf = vm.myId; sfx.play("click", 0.4f) },
                                    onDebug = { showDebug = true; sfx.play("click", 0.4f) },
                                    onUseJailFree = { act(GameAction("useJailFree", playerId = vm.myId), "click") },
                                    onPayBail = { act(GameAction("payBail", playerId = vm.myId), "click") },
                                    onShowResult = { gameOverDismissed = false }
                                )
                            }
                            LogPanel(st, map, Modifier.width(250.dp).padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp))
                        }
                    } else {
                        PlayersStrip(st, vm.myId, Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp), onPlayerTap = { pid -> showPropsOf = pid; sfx.play("click", 0.4f) })
                        BoardBox(
                            st, map, tokens, diceState, floaters.value, selectedTile, followTarget,
                            banner.value, followPlayerId = cur?.id, myTurn = myTurn,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            sfx = sfx, onTileTap = { selectedTile = it }
                        )
                        BottomDock(
                            vm, st, map, me, cur, myTurn, canAct, animBusy, actionLock, myOwned,
                            onRoll = { act(GameAction("roll", playerId = vm.myId), "click") },
                            onCities = { showPropsOf = vm.myId; sfx.play("click", 0.4f) },
                            onDebug = { showDebug = true; sfx.play("click", 0.4f) },
                            onUseJailFree = { act(GameAction("useJailFree", playerId = vm.myId), "click") },
                            onPayBail = { act(GameAction("payBail", playerId = vm.myId), "click") },
                            onShowResult = { gameOverDismissed = false }
                        )
                    }
                }
            }
            content(Modifier.fillMaxSize())
        }
    }

    // ---------- 卡牌翻牌 ----------
    card.value?.let { reveal ->
        CardRevealDialog(reveal, onDraw = { animator.confirmDraw() }, onConfirm = { animator.confirmCard() })
    }

    // ---------- 购买弹窗 ----------
    val pending = st.pendingPurchase
    if (!st.gameOver && !animBusy && !actionLock && st.phase == "awaitingBuy" && pending != null && cur?.id == vm.myId && !raiseMoneyForPurchase) {
        PurchaseDialog(
            st = st, map = map, tileIdx = pending, myId = vm.myId, myCash = me?.cash ?: 0,
            onBuy = {
                act(GameAction("buy", playerId = vm.myId, tile = pending), "buy")
            },
            onPass = {
                act(GameAction("pass", playerId = vm.myId), "click")
            },
            onRaiseCash = {
                raiseMoneyForPurchase = true
                showPropsOf = vm.myId
                sfx.play("click", 0.45f)
            }
        )
    }

    // ---------- 地块详情（常驻：点击建房/拆楼/卖地/拍卖/求购后不关闭，手动点 × 或「完成」才关闭） ----------
    val sel = selectedTile
    if (sel != null && sel in map.tiles.indices) {
        TileDetailDialog(
            st = st, map = map, tileIdx = sel, myId = vm.myId,
            busy = uiBusy,
            onClose = { selectedTile = null; raiseMoneyForPurchase = false },
            onAction = { action, sound -> actAfterSound(action, sound) },
            onAuction = { selectedTile = null; raiseMoneyForPurchase = false; auctionStartFor = sel; sfx.play("click", 0.45f) },
            onPropose = { selectedTile = null; proposeTradeFor = sel; sfx.play("click", 0.45f) }
        )
    }

    // ---------- 我的城市（常驻） ----------
    showPropsOf?.let { pid ->
        if (st.player(pid) != null) {
            PlayerPropertiesDialog(
                st = st, map = map, ownerId = pid, myId = vm.myId, busy = uiBusy,
                onClose = {
                    showPropsOf = null
                    raiseMoneyForPurchase = false
                    actionLock = false
                },
                onAction = { action, sound -> actAfterSound(action, sound) },
                onAuction = { tileIdx -> showPropsOf = null; raiseMoneyForPurchase = false; auctionStartFor = tileIdx; sfx.play("click", 0.45f) },
                // 售玩家时保留「我的城市」弹窗（成交/取消后回到总览或详情），只在上层弹出报价窗口
                onSellToPlayer = { tileIdx -> sellToPlayerFor = tileIdx; sfx.play("click", 0.45f) },
                onPropose = { tileIdx -> showPropsOf = null; raiseMoneyForPurchase = false; proposeTradeFor = tileIdx; sfx.play("click", 0.45f) }
            )
        }
    }

    // ---------- 落地建房（自己回合再次落到自家城市：弹窗可连续加层，完成后才结束回合） ----------
    val landingBuildTile = st.pendingBuildTile
    // 弹窗只要处于落地建房阶段就保持显示（动画/结算期间按钮置灰显示「处理中…」，不因 busy 消失再弹出）
    if (!st.gameOver && st.phase == "awaitingLandingBuild" &&
        landingBuildTile != null && landingBuildTile in map.tiles.indices && cur?.id == vm.myId
    ) {
        LandingBuildDialog(
            st = st, map = map, tileIdx = landingBuildTile, myId = vm.myId, busy = uiBusy,
            onBuild = { actAfterSound(GameAction("build", playerId = vm.myId, tile = landingBuildTile), "build") },
            onDone = { act(GameAction("finishLandingBuild", playerId = vm.myId), "click") }
        )
    }

    // ---------- 拍卖进行中 ----------
    if (!st.gameOver && !animBusy && st.phase == "auction" && auctionState != null) {
        AuctionDialog(
            st = st, map = map, myId = vm.myId, busy = actionLock,
            onBid = { act(GameAction("auctionBid", playerId = vm.myId), "coin") },
            onPass = { act(GameAction("auctionPass", playerId = vm.myId), "click") }
        )
    }

    // ---------- 收到交易请求（买家求购 → 卖家回应；卖家出售 → 买家回应） ----------
    val mustRespondTrade = pendingTrade != null &&
        ((pendingTrade.bySeller && pendingTrade.fromId == vm.myId) || (!pendingTrade.bySeller && pendingTrade.toId == vm.myId))
    if (!st.gameOver && !animBusy && mustRespondTrade) {
        TradeOfferDialog(
            st = st, map = map, myId = vm.myId, busy = actionLock,
            onAccept = { act(GameAction("respondTrade", playerId = vm.myId, value = 1), "buy") },
            onReject = { act(GameAction("respondTrade", playerId = vm.myId, value = 0), "click") },
            onTimeout = { if (!actionLock) vm.submitAction(GameAction("respondTrade", playerId = vm.myId, value = 0)) }
        )
    }

    // ---------- 开局定出手顺序（每人自己摇一次骰子，点数大者先手，同点加赛；全部摇完后房主点「开始对局」） ----------
    if (!st.gameOver && st.phase == "orderRoll") {
        OrderRollDialog(
            st = st, map = map, myId = vm.myId,
            isHost = vm.isSolo || st.hostToken == vm.myId,
            busy = actionLock,
            onRoll = { act(GameAction("orderRoll", playerId = vm.myId), "click") },
            onStart = { act(GameAction("confirmOrder", playerId = vm.myId), "click") }
        )
    }

    // ---------- 欠款筹钱（手动拆楼/卖地/拍卖/售玩家，60 秒未凑齐自动变现；等待回应时倒计时暂停） ----------
    // 注意：这里不要在 animBusy 时移除组合，否则每次拆房动画都会重建弹窗、滚动位置回到顶部
    if (!st.gameOver && st.phase == "awaitingDebt" && pendingDebt != null &&
        !(pendingDebt.debtorId != vm.myId && mustRespondTrade)) {
        DebtDialog(
            st = st, map = map, myId = vm.myId, debt = pendingDebt, busy = uiBusy,
            left = debtLeft,
            waitingTrade = pendingTrade != null,
            canSellToOther = st.players.any {
                it.id != vm.myId && !it.bankrupt &&
                    (it.cash > 0 || (pendingDebt.kind == "player" && pendingDebt.payeeId == it.id))
            },
            onAction = { action, sound -> actAfterSound(action, sound) },
            onAuction = { idx -> auctionStartFor = idx; sfx.play("click", 0.45f) },
            onSellToPlayer = { idx -> sellToPlayerFor = idx; sfx.play("click", 0.45f) }
        )
    }

    // ---------- 把我的地产按自定价格卖给其他玩家（凑钱买地时可用） ----------
    sellToPlayerFor?.let { ti ->
        if (ti in map.tiles.indices) {
            SaleProposeDialog(
                st = st, map = map, tileIdx = ti, myId = vm.myId,
                onCancel = { sellToPlayerFor = null; sfx.play("click", 0.4f) },
                onConfirm = { buyerId, price ->
                    sellToPlayerFor = null
                    actAfterSound(GameAction("proposeSale", playerId = vm.myId, tile = ti, value = price, targetId = buyerId), "coin")
                }
            )
        } else sellToPlayerFor = null
    }

    // ---------- 发起拍卖（自定起拍价） ----------
    auctionStartFor?.let { ti ->
        if (ti in map.tiles.indices) {
            AuctionStartDialog(
                st = st, map = map, tileIdx = ti,
                onCancel = { auctionStartFor = null; sfx.play("click", 0.4f) },
                onConfirm = { price ->
                    auctionStartFor = null
                    actAfterSound(GameAction("auctionStart", playerId = vm.myId, tile = ti, value = price), "turn")
                }
            )
        } else auctionStartFor = null
    }

    // ---------- 向 TA 求购（自定出价） ----------
    proposeTradeFor?.let { ti ->
        if (ti in map.tiles.indices) {
            TradeProposeDialog(
                st = st, map = map, tileIdx = ti, myCash = me?.cash ?: 0,
                onCancel = { proposeTradeFor = null; sfx.play("click", 0.4f) },
                onConfirm = { price ->
                    proposeTradeFor = null
                    actAfterSound(GameAction("proposeTrade", playerId = vm.myId, tile = ti, value = price), "coin")
                }
            )
        } else proposeTradeFor = null
    }

    // ---------- 申请破产（二次确认，防止误触） ----------
    if (bankruptStep > 0) {
        BankruptConfirmDialog(
            step = bankruptStep, myName = me?.name ?: "你", busy = actionLock,
            onCancel = { bankruptStep = 0; sfx.play("click", 0.4f) },
            onNext = { bankruptStep = 2; sfx.play("click", 0.5f) },
            onConfirm = {
                bankruptStep = 0
                showPropsOf = null
                selectedTile = null
                actAfterSound(GameAction("declareBankrupt", playerId = vm.myId), "fail")
            }
        )
    }

    // ---------- 规则说明 ----------
    if (showRules) RulesDialog(onClose = { showRules = false })
    if (showSound) {
        SoundSettingsDialog(
            sfx = sfx,
            onChanged = { soundOn = sfx.enabled },
            onDismiss = { showSound = false; soundOn = sfx.enabled }
        )
    }

    // ---------- 测试工具 ----------
    if (showDebug && st.settings.debug) {
        DebugDialog(
            st = st, myId = vm.myId, myTurn = myTurn, canEdit = myTurn && st.phase == "awaitingRoll" && !animBusy && !actionLock,
            soloSpeed = soloSpeed,
            onClose = { showDebug = false },
            onCash = { amount ->
                actAfterSound(GameAction("debugCash", playerId = vm.myId, amount = amount), "coin")
            },
            onDice = { sum ->
                act(GameAction("debugDice", playerId = vm.myId, value = sum), "click")
            },
            onSpeed = { speed ->
                soloSpeed = speed
                vm.setSoloSpeed(speed)
                sfx.play("click", 0.5f)
            }
        )
    }

    // ---------- 对局记录 ----------
    if (showLog) {
        LogDialog(st, map, onClose = { showLog = false })
    }

    // ---------- 离开确认 ----------
    if (showLeave) {
        LeaveDialog(vm, onCancel = { showLeave = false }, onConfirm = {
            showLeave = false
            vm.leaveGame()
        })
    }

    // ---------- 对局结束 ----------
    if (!animBusy && st.gameOver && !gameOverDismissed) {
        GameOverDialog(vm, st, map, onViewBoard = { gameOverDismissed = true }, onHome = { vm.finishGameToHome() })
    }

    // ---------- 断线重连 ----------
    if (!vm.isSolo) {
        val lost = vm.connectionLost
        if (lost != null) {
            ReconnectDialog(reason = lost, onReconnect = { vm.reconnect() }, onHome = { vm.finishGameToHome() })
        } else if (vm.joining) {
            WtmDialog(onDismissRequest = {}, maxWidth = 300.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = C.Gold, strokeWidth = 3.dp, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("正在重新连接房主…", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("同一 Wi-Fi 下通常 1 秒内恢复你的座位", color = C.Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

// =====================================================================
// 顶栏
// =====================================================================

@Composable
private fun GameTopBar(
    vm: MainViewModel, st: GameState, soundOn: Boolean,
    canBankrupt: Boolean,
    onBankrupt: () -> Unit,
    onToggleSound: () -> Unit, onLog: () -> Unit, onRules: () -> Unit, onDebug: () -> Unit, onBack: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, onClick = onBack, size = 38.dp, contentDescription = "离开对局")
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(MapRegistry.byId(st.mapId).name, color = C.Text, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "第 ${st.round} 回合 · 奖池 ${formatMoney(st.freeParkingPot)} · ${if (vm.isSolo) "单人试玩" else "房 ${st.roomCode}"}",
                color = C.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Rounded.MenuBook, onClick = onRules, size = 34.dp, bg = C.Panel2, tint = C.GoldBright, contentDescription = "规则说明")
            RoundIconButton(Icons.Rounded.Notifications, onClick = onLog, size = 34.dp, bg = C.Panel2, tint = C.Muted, contentDescription = "对局记录")
            if (st.settings.debug) {
                RoundIconButton(Icons.Rounded.BugReport, onClick = onDebug, size = 34.dp, bg = C.Panel2, tint = C.GoldBright, contentDescription = "测试工具")
            }
            RoundIconButton(
                if (soundOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                onClick = onToggleSound, size = 34.dp, bg = C.Panel2,
                tint = if (soundOn) C.Good else C.Faint, contentDescription = "音效开关"
            )
            if (canBankrupt) {
                // 申请破产：独立红色裂纹硬币图标，放在音效后，避免在弹窗内误触
                Box(
                    Modifier.size(34.dp).clip(CircleShape)
                        .background(Color(0x33FF6B7A))
                        .border(1.dp, C.Bad.copy(alpha = 0.9f), CircleShape)
                        .clickable { onBankrupt() },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(24.dp)) {
                        val w = size.width
                        val h = size.height
                        val stroke = 1.9.dp.toPx()
                        drawCircle(color = C.Bad, radius = w * 0.42f, style = Stroke(stroke))
                        // 硬币上的裂纹
                        drawLine(C.Bad, Offset(w * 0.66f, h * 0.10f), Offset(w * 0.44f, h * 0.46f), strokeWidth = stroke, cap = StrokeCap.Round)
                        drawLine(C.Bad, Offset(w * 0.44f, h * 0.46f), Offset(w * 0.60f, h * 0.60f), strokeWidth = stroke, cap = StrokeCap.Round)
                        drawLine(C.Bad, Offset(w * 0.60f, h * 0.60f), Offset(w * 0.46f, h * 0.92f), strokeWidth = stroke, cap = StrokeCap.Round)
                        drawLine(C.Bad, Offset(w * 0.34f, h * 0.22f), Offset(w * 0.52f, h * 0.34f), strokeWidth = stroke, cap = StrokeCap.Round)
                    }
                    Text("¥", color = C.Bad, fontSize = 11.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 1.dp))
                }
            }
        }
    }
}

// =====================================================================
// 玩家条（竖屏）
// =====================================================================

@Composable
private fun PlayersStrip(st: GameState, myId: String, modifier: Modifier = Modifier, onPlayerTap: (String) -> Unit = {}) {
    val players = st.players
    LazyRow(
        modifier,
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(players) { idx, p ->
            val current = idx == st.current && !st.gameOver && !p.bankrupt
            PlayerChip(st, p, current, p.id == myId, onClick = { onPlayerTap(p.id) })
        }
    }
}

@Composable
private fun PlayerChip(st: GameState, p: Player, current: Boolean, isMe: Boolean, onClick: () -> Unit = {}) {
    val ownedCount = st.owned.count { it.owner == p.id }
    val levelSum = st.owned.sumOf { if (it.owner == p.id) it.houses else 0 }
    Row(
        Modifier
            .wrapContentWidth()
            .glass(
                radius = 16.dp,
                color = if (p.bankrupt) Color(0x66121A2E) else if (current) Color(0xF41B2A4C) else C.Panel,
                borderColor = when {
                    p.bankrupt -> C.Border
                    current -> C.Gold
                    isMe -> C.Info
                    else -> C.Border
                },
                borderWidth = if (current) 1.6.dp else 1.dp
            )
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Avatar(p.colorIndex, p.isAI, size = 30.dp, dim = p.bankrupt || !p.connected)
            if (!p.connected && !p.bankrupt) {
                Box(Modifier.align(Alignment.BottomEnd).size(10.dp).clip(CircleShape).background(C.Bad).border(1.2.dp, C.Panel, CircleShape))
            }
        }
        Spacer(Modifier.width(7.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    p.name,
                    color = if (p.bankrupt) C.Faint else C.Text,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 76.dp)
                )
                if (isMe) {
                    Spacer(Modifier.width(3.dp))
                    Text("我", color = C.Info, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                if (current) {
                    Spacer(Modifier.width(3.dp))
                    Text("行动中", color = C.GoldBright, fontSize = 9.sp, fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (p.bankrupt) "已破产" else formatMoney(p.cash),
                    color = if (p.bankrupt) C.Faint else if (current) C.GoldBright else C.Muted,
                    fontSize = 11.sp, fontWeight = FontWeight.Black
                )
                if (!p.bankrupt) {
                    Text("${ownedCount}地", color = C.Faint, fontSize = 9.5.sp)
                    if (levelSum > 0) Text("楼$levelSum", color = C.GoldDeep, fontSize = 9.5.sp)
                    if (p.inJail) Text("狱", color = C.Bad, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    if (p.rentShield > 0) Text("护符${p.rentShield}", color = C.Info, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    if (p.salaryDouble) Text("双薪", color = C.GoldBright, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// =====================================================================
// 玩家侧栏（宽屏）
// =====================================================================

@Composable
private fun PlayersPanel(st: GameState, myId: String, modifier: Modifier = Modifier, onPlayerTap: (String) -> Unit = {}) {
    Column(modifier.glass(radius = 20.dp, color = C.Panel).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("旅行者", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            Pill("${st.players.count { !it.bankrupt }}/${st.players.size} 人", C.Chip, C.GoldBright, 10.5.sp)
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            st.players.forEachIndexed { idx, p ->
                val current = idx == st.current && !st.gameOver && !p.bankrupt
                Row(
                    Modifier.fillMaxWidth()
                        .glass(
                            radius = 13.dp,
                            color = if (current) Color(0xF21B2A4C) else if (p.bankrupt) Color(0x66121A2E) else Color(0x6615213F),
                            borderColor = if (current) C.Gold else C.Border
                        )
                        .clickable { onPlayerTap(p.id) }
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Avatar(p.colorIndex, p.isAI, size = 28.dp, dim = p.bankrupt || !p.connected)
                        if (!p.connected && !p.bankrupt) {
                            Box(Modifier.align(Alignment.BottomEnd).size(9.dp).clip(CircleShape).background(C.Bad).border(1.dp, C.Panel, CircleShape))
                        }
                    }
                    Spacer(Modifier.width(7.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                p.name, color = if (p.bankrupt) C.Faint else C.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 96.dp)
                            )
                            if (p.id == myId) Text(" · 我", color = C.Info, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            if (!p.connected && !p.bankrupt) Text(" · 托管", color = C.Bad, fontSize = 9.5.sp)
                        }
                        Text(
                            if (p.bankrupt) "已破产出局" else "${st.owned.count { it.owner == p.id }} 处地产" +
                                (if (p.inJail) " · 在监狱" else "") +
                                (if (p.rentShield > 0) " · 护身符×${p.rentShield}" else "") +
                                (if (p.salaryDouble) " · 双倍工资券" else ""),
                            color = C.Faint, fontSize = 10.sp
                        )
                    }
                    Text(
                        if (p.bankrupt) "—" else formatMoney(p.cash),
                        color = if (p.bankrupt) C.Faint else if (current) C.GoldBright else C.Text,
                        fontSize = 12.sp, fontWeight = FontWeight.Black
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "免费停车奖池 ${formatFullMoney(st.freeParkingPot)}",
            color = C.Muted, fontSize = 11.sp
        )
    }
}

// =====================================================================
// 棋盘区域
// =====================================================================

@Composable
private fun BoardBox(
    st: GameState, map: BoardMap, tokens: SnapshotStateMap<String, TokenView>, diceState: State<DiceView>,
    floaters: List<Floater>, selectedTile: Int?, followTarget: Offset, banner: Banner?,
    followPlayerId: String? = null, myTurn: Boolean = false,
    modifier: Modifier = Modifier, sfx: Sfx, onTileTap: (Int) -> Unit
) {
    // 本局是否已经掷过骰子（决定骰子面板显示点数还是“等待投掷”）
    var rolled by remember(map.id) { mutableStateOf(false) }
    LaunchedEffect(diceState.value.rolling) { if (diceState.value.rolling) rolled = true }
    Box(modifier.clipToBounds()) {
        BoardCanvas(
            state = st, map = map, tokens = tokens, diceState = diceState, floaters = floaters,
            selectedTile = selectedTile, followTarget = followTarget, followTokenId = followPlayerId,
            startSalary = Engine.startSalaryOf(st),
            modifier = Modifier.fillMaxSize(),
            onTileTap = { idx ->
                sfx.play("click", 0.35f)
                onTileTap(idx)
            }
        )
        // 悬浮层顺序（全部盖在地图之上，互不遮挡）：
        // 地图与右上角视角按钮（BoardCanvas）→ 横幅提示（让开视角按钮所在的第一行）→ 骰子面板
        BannerOverlay(
            banner,
            Modifier.align(Alignment.TopCenter).padding(top = 48.dp, start = 16.dp, end = 16.dp).zIndex(1f)
        )
        // 常驻骰子面板：聚焦放大时也能看到骰子动画与点数，固定在地图最上层
        DiceHud(
            diceState = diceState, hasRolled = rolled, myTurn = myTurn && !st.gameOver,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).zIndex(2f)
        )
    }
}

@Composable
private fun BannerOverlay(banner: Banner?, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf<Banner?>(null) }
    LaunchedEffect(banner?.id) { if (banner != null) last = banner }
    AnimatedVisibility(
        visible = banner != null,
        modifier = modifier,
        enter = fadeIn(tween(150)) + slideInVertically(tween(220)) { -it / 2 },
        exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { -it / 2 }
    ) {
        val b = last
        if (b != null) BannerPill(b)
    }
}

@Composable
private fun BannerPill(b: Banner) {
    val toneColor = when (b.tone) {
        "gold" -> C.GoldBright
        "good" -> C.Good
        "bad" -> C.Bad
        else -> C.Info
    }
    Row(
        Modifier
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xF20C162E))
            .border(1.2.dp, toneColor.copy(alpha = 0.75f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (b.icon != null) {
            Icon(b.icon, null, tint = toneColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
        } else {
            Box(Modifier.size(7.dp).clip(CircleShape).background(toneColor))
            Spacer(Modifier.width(7.dp))
        }
        Text(b.text, color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center)
    }
}

// =====================================================================
// 底部操作区
// =====================================================================

@Composable
private fun BottomDock(
    vm: MainViewModel, st: GameState, map: BoardMap, me: Player?, cur: Player?, myTurn: Boolean,
    canAct: Boolean, animBusy: Boolean, actionLock: Boolean, myOwned: Int,
    onRoll: () -> Unit, onCities: () -> Unit, onDebug: () -> Unit,
    onUseJailFree: () -> Unit, onPayBail: () -> Unit, onShowResult: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 8.dp)) {
        if (st.gameOver) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("查看结果", icon = Icons.Rounded.Attractions, modifier = Modifier.weight(1f),
                    onClick = { onShowResult() }
                )
                GoldButton("返回主页", modifier = Modifier.weight(1f),
                    onClick = { vm.finishGameToHome() }
                )
            }
            return@Column
        }
        val current = cur
        val subtitle: String
        val title: String
        if (myTurn) {
            when (st.phase) {
                "awaitingBuy" -> {
                    title = "轮到你了 · 请决定是否购买"
                    subtitle = "点「买下」收入城市，或「放弃」继续回合"
                }
                "auction" -> {
                    title = "轮到你了 · 拍卖进行中"
                    subtitle = "在拍卖弹窗里出价或放弃；本次拍卖结束后才能掷骰子"
                }
                "awaitingDebt" -> {
                    title = "轮到你了 · 现金不足要筹钱"
                    subtitle = "在弹窗里拆楼 / 卖地凑钱，也可一键自动变现或申请破产（60 秒未处理自动变现）"
                }
                "awaitingLandingBuild" -> {
                    title = "轮到你了 · 落地建房"
                    subtitle = "落在自己的城市上：在弹窗里点「建楼」加层（每次升 1 级），完成后结束回合"
                }
                "awaitingRoll" -> {
                    title = if (me?.inJail == true) "轮到你了 · 你在监狱中" else "轮到你了 · 第 ${st.round} 回合"
                    subtitle = when {
                        animBusy -> "正在播放上一步动画，马上就好…"
                        actionLock && !vm.isSolo && !vm.isHost -> "操作即时生效，房主设备自动结算，无需任何人确认"
                        me?.inJail == true && st.settings.diceCount == 1 -> "用免罪卡 / 缴保释金，或直接掷骰等待：服刑满 3 次强制保释并前进（第 ${me.jailTurns + 1}/3 次）"
                        me?.inJail == true -> "用免罪卡 / 缴保释金，或掷出双数越狱（第 ${me.jailTurns + 1}/3 次）"
                        st.pendingExtraRoll -> "奖励：再掷一次！掷骰前可建楼 / 拆楼 / 卖地 / 拍卖"
                        st.forcedDiceSum != null -> "测试工具已生效：下一次骰子点数和 = ${st.forcedDiceSum}"
                        else -> when (st.settings.buildRule) {
                            "landing" -> "落地建房规则：买下后再次落到自己的城市时弹出「落地建房」窗口加层；先掷骰子前进"
                            "standard" -> "标准大富翁规则：集齐同色地区才能建房、同区均衡建造；掷骰前可点格子看产权证"
                            else -> "点「掷骰子」前进；掷骰前可在「我的城市」建楼"
                        }
                    }
                }
                else -> {
                    title = "轮到你了"
                    subtitle = "请稍候…"
                }
            }
        } else {
            title = "轮到 ${current?.name ?: "…"} 行动"
            subtitle = when {
                current == null -> "等待中…"
                st.phase == "auction" -> "正在拍卖地产，结果会同步显示…"
                st.phase == "awaitingDebt" -> "${current.name} 现金不足，正在拆楼 / 卖地筹钱…"
                st.phase == "awaitingLandingBuild" -> "${current.name} 落在自己的城市上，正在落地建房…"
                current.isAI -> "电脑思考中…"
                !current.connected -> "对方掉线，暂时由电脑托管…"
                else -> "等待对方操作…"
            }
        }
        Row(
            Modifier.fillMaxWidth().glass(radius = 18.dp, color = C.Panel).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (current != null) {
                Avatar(current.colorIndex, current.isAI, size = 36.dp, dim = !current.connected, ring = myTurn)
            } else {
                Avatar(0, false, size = 36.dp, ring = true)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = if (myTurn) C.GoldBright else C.Text, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = C.Muted, fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!myTurn && !st.gameOver) {
                Spacer(Modifier.width(8.dp))
                if (animBusy) {
                    CircularProgressIndicator(color = C.Gold, strokeWidth = 2.2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(C.Gold.copy(alpha = 0.75f)))
                }
            } else if (myTurn && st.phase == "awaitingRoll") {
                Row(Modifier.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (st.pendingExtraRoll) Pill("再掷一次", C.Chip, C.GoldBright, 10.sp)
                    if (st.forcedDiceSum != null) Pill("点数固定 ${st.forcedDiceSum}", Color(0xFF1C3550), C.Info, 10.sp)
                }
            }
        }
        if (myTurn && me?.inJail == true && st.phase == "awaitingRoll") {
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (me.jailFree > 0) {
                    GlassButton(
                        "用免罪卡 ×${me.jailFree}", icon = Icons.Rounded.Savings, modifier = Modifier.weight(1f),
                        enabled = canAct, height = 44.dp, fontSize = 13.sp, tint = C.GoldBright,
                        onClick = { onUseJailFree() }
                    )
                }
                val bailCost = Engine.bailCostOf(st)
                if (me.cash >= bailCost) {
                    GlassButton(
                        "缴保释金 ¥$bailCost", modifier = Modifier.weight(1f),
                        enabled = canAct, height = 44.dp, fontSize = 13.sp, tint = C.Info,
                        onClick = { onPayBail() }
                    )
                }
                if (me.jailFree <= 0 && me.cash < bailCost) {
                    Text(
                        if (st.settings.diceCount == 1) "免罪卡与现金都不足，只能等待服刑满 3 次后强制保释"
                        else "免罪卡与现金都不足，只能掷骰求双数",
                        color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassButton(
                "我的城市 ($myOwned)", icon = Icons.Rounded.Apartment, modifier = Modifier.weight(1f),
                height = 50.dp, fontSize = 13.sp, tint = C.Text,
                onClick = { onCities() }
            )
            if (st.settings.debug) {
                RoundIconButton(Icons.Rounded.BugReport, onClick = onDebug, size = 50.dp, bg = C.Panel2, tint = C.GoldBright, contentDescription = "测试工具")
            }
            val rollReady = canAct && myTurn && st.phase == "awaitingRoll"
            val rollPulse by rememberInfiniteTransition(label = "rollPulse").animateFloat(
                0.15f, 0.85f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "rollGlow"
            )
            Box(Modifier.weight(1.3f)) {
                GoldButton(
                    text = when {
                        myTurn && actionLock && !vm.isSolo && !vm.isHost -> "已发送 · 正在结算…"
                        myTurn && animBusy -> "动画播放中…"
                        myTurn && st.phase == "awaitingBuy" -> "请先决定是否购买"
                        myTurn && st.phase == "auction" -> "拍卖进行中"
                        myTurn && st.phase == "awaitingDebt" -> "请先凑钱或申请破产"
                        myTurn && st.phase == "awaitingLandingBuild" -> "请先完成落地建房"
                        myTurn -> if (me?.inJail == true) (if (st.settings.diceCount == 1) "掷骰子 · 服刑中" else "掷骰子 · 求双数") else "掷骰子"
                        else -> "等待 ${cur?.name ?: "对手"}"
                    },
                    icon = if (myTurn && st.phase == "awaitingRoll") Icons.Rounded.Casino else null,
                    modifier = Modifier.fillMaxWidth(), height = 52.dp, fontSize = 15.sp,
                    enabled = rollReady,
                    onClick = { onRoll() }
                )
                if (rollReady) {
                    // 轮到你时按钮外圈呼吸金光，提示可以行动
                    Box(
                        Modifier.matchParentSize().clip(RoundedCornerShape(16.dp))
                            .border(2.dp, C.GoldBright.copy(alpha = rollPulse), RoundedCornerShape(16.dp))
                    )
                }
            }
        }
    }
}

// =====================================================================
// 购买弹窗
// =====================================================================

@Composable
private fun PurchaseDialog(
    st: GameState, map: BoardMap, tileIdx: Int, myId: String, myCash: Int,
    onBuy: () -> Unit, onPass: () -> Unit, onRaiseCash: () -> Unit
) {
    val tile = map.tile(tileIdx)
    val group = map.group(tile.groupId)
    val gColor = group?.let { Color(it.colorArgb) } ?: C.Gold
    val houseCost = group?.houseCost ?: 0
    val others = map.groupTiles[tile.groupId]?.filter { it != tileIdx } ?: emptyList()
    val completes = others.isNotEmpty() && others.all { st.owned.getOrNull(it)?.owner == myId }
    val after = myCash - tile.price
    WtmDialog(onDismissRequest = {}) {
        run {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(gColor), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Public, null, tint = Color(0xFF121A2C), modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("机会来了 · 是否买下这块地？", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(tile.name, color = C.Text, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Text("${if (tile.nameEn.isNotBlank()) "${tile.nameEn} · " else ""}${group?.name ?: ""}", color = C.Muted, fontSize = 12.sp)
                }
                Pill("¥${tile.price}", C.Chip, C.GoldBright, 14.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatBox("地价", "¥${tile.price}", C.GoldBright, Modifier.weight(1f))
                StatBox("空地过路费", "¥${tile.baseRent}", C.Text, Modifier.weight(1f))
                StatBox("每级建筑", "¥$houseCost", C.Text, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            val buyCap = Engine.buildPerVisitOf(st)
            Text(
                (if (Engine.isStandard(st)) "标准大富翁：集齐同地区全部城市才能建房 · 过路费 1/5/15/45/80/100×"
                else "过路费随建筑等级提高（集齐同地区全部城市后 ×2）") +
                    if (buyCap < MAX_HOUSES) " · 单次连建最多 $buyCap 级" else "",
                color = C.Muted, fontSize = 11.5.sp
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for (lv in 0..MAX_HOUSES) {
                    val rent = tile.baseRent * Engine.rentMultFor(st, lv)
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (lv == 0) Color(0xFF1B2949) else Color(0xAA1B2949)).padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(if (lv == 0) "空地" else "$lv 级", color = C.Faint, fontSize = 10.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(formatMoney(rent), color = if (lv == 0) C.Text else C.GoldBright, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (completes) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x333DDC97)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Attractions, null, tint = C.Good, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (Engine.isStandard(st)) "买下就集齐「${group?.name}」全部城市：可以开始建房，且空地过路费 ×2！"
                        else "买下就集齐「${group?.name}」全部城市，该地区所有过路费 ×2！",
                        color = C.Good, fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 17.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            Text(
                if (after >= 0) "买下后剩余现金 ${formatFullMoney(after)}" else "现金不足，还差 ${formatFullMoney(-after)}",
                color = if (after >= 0) C.Good else C.Bad, fontSize = 12.5.sp, fontWeight = FontWeight.Bold
            )
            if (after < 0) {
                Spacer(Modifier.height(6.dp))
                val sellable = st.owned.withIndex().count { (idx, o) -> o.owner == myId && (map.tile(idx).type == "property" || map.tile(idx).type == "station") }
                Text(
                    if (sellable > 0) "不必放弃：可以先去拆自家建筑（每层回收造价 50%）或卖地（按地价原价回收）凑钱，也可以把地产按自定价格卖给其他玩家；凑够 ¥${tile.price} 再回来买下，不想买再点「放弃」。"
                    else "你还没有可拆的建筑或地产，暂时凑不到钱，只能放弃购买结束本回合。",
                    color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp
                )
            }
            Spacer(Modifier.height(14.dp))
            if (myCash >= tile.price) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton("放弃", onClick = onPass, modifier = Modifier.weight(1f), height = 50.dp)
                    GoldButton("买下 · ¥${tile.price}", onClick = onBuy, modifier = Modifier.weight(1.4f), enabled = true, height = 50.dp, fontSize = 15.sp)
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton("放弃", onClick = onPass, modifier = Modifier.weight(1f), height = 50.dp)
                    GlassButton(
                        "拆楼凑钱", icon = Icons.Rounded.Apartment, onClick = onRaiseCash,
                        modifier = Modifier.weight(1.5f), height = 50.dp, fontSize = 14.sp, tint = C.GoldBright
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF18223A)).border(1.dp, C.Border, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("现金不足 · 买下需要 ¥${tile.price}（现有 ¥$myCash）", color = C.Faint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xAA0D1830)).padding(horizontal = 8.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = C.Muted, fontSize = 10.5.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = valueColor, fontSize = 15.sp, fontWeight = FontWeight.Black)
    }
}

// =====================================================================
// 地块详情
// =====================================================================

@Composable
private fun TileDetailDialog(
    st: GameState, map: BoardMap, tileIdx: Int, myId: String, busy: Boolean,
    onClose: () -> Unit, onAction: (GameAction, String) -> Unit,
    onAuction: () -> Unit, onPropose: () -> Unit
) {
    val ctx = LocalContext.current
    val tile = map.tile(tileIdx)
    val group = map.group(tile.groupId)
    val owned = st.owned.getOrNull(tileIdx)
    val owner = st.player(owned?.owner)
    val me = st.player(myId)
    val houses = owned?.houses ?: 0
    val myTurn = st.currentPlayer()?.id == myId && !st.gameOver
    val isMine = owned?.owner == myId
    val houseCost = group?.houseCost ?: 0
    val cash = me?.cash ?: 0
    // 仅自己的回合、掷骰前可建楼 / 拆楼 / 卖地 / 拍卖 / 求购；动画结算期间按钮保留原位只置灰，不再被移出组合 → 滚动位置不回弹
    val operable = myTurn && st.phase == "awaitingRoll" && !busy
    // 待购买阶段现金不足时可拆楼 / 卖地 / 拍卖 / 卖玩家凑钱（只禁建楼、求购）
    val raisingForBuy = myTurn && st.phase == "awaitingBuy" && st.pendingPurchase != null && !busy
    val canSell = operable || raisingForBuy
    val scrollState = rememberScrollState()
    LaunchedEffect(tileIdx) { scrollState.scrollTo(0) }
    fun toast(msg: String) { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

    WtmDialog(onDismissRequest = onClose) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 滚动区上限 = 弹窗实际可用高度 − 固定区（标题栏 + 底栏 + 内边距约 310dp），高度仍随内容收紧
        val scrollMax = (maxHeight - 310.dp).coerceAtLeast(200.dp)
        Column(Modifier.fillMaxWidth()) {
            // ---------- 顶部标题栏（固定，不滚动） ----------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (tile.type) {
                            "property" -> group?.name ?: "城市"
                            "station" -> "水电站 HYDRO STATION"
                            "chance" -> "机会格 CHANCE"
                            "destiny" -> "命运格 DESTINY"
                            "tax" -> "税务格 TAX"
                            "start" -> "起点 START"
                            "jail" -> "监狱 JAIL"
                            "parking" -> "免费停车 FREE PARKING"
                            "gotojail" -> "前往监狱 GO TO JAIL"
                            else -> "棋盘格"
                        },
                        color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(tile.name, color = C.Text, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    if (tile.nameEn.isNotBlank()) Text(tile.nameEn, color = C.Muted, fontSize = 12.sp)
                }
                RoundIconButton(Icons.Rounded.Close, onClick = onClose, size = 36.dp, contentDescription = "关闭")
            }
            Spacer(Modifier.height(12.dp))

            // ---------- 中间：唯一滚动区，只放产权证（/说明），高度随内容收紧 ----------
            Column(
                Modifier.fillMaxWidth().heightIn(max = scrollMax).verticalScroll(scrollState)
            ) {
                when (tile.type) {
                    "property" -> {
                        TitleDeedCard(st, map, tileIdx, myId)
                        if (owner != null && !owner.bankrupt && owner.id != myId) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(C.Panel2).padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Avatar(owner.colorIndex, owner.isAI, size = 22.dp)
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    "这是 ${owner.name} 的地产，过路费按上面的产权证结算；现金 ¥${formatFullMoney(owner.cash)}。",
                                    color = C.Muted, fontSize = 11.sp, lineHeight = 15.sp
                                )
                            }
                        }
                    }

                    "station" -> {
                        val stationCount = owner?.let { o -> map.tiles.count { it.type == "station" && st.owned.getOrNull(it.index)?.owner == o.id } } ?: 0
                        val multPct = Engine.stationMultPct(st, owner?.id)
                        val avg7 = Engine.computeStationRent(st, tileIdx, 7)
                        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatBox("售价", formatFullMoney(tile.price), C.GoldBright, Modifier.weight(1f))
                                StatBox("每点过路费", "¥${tile.baseRent}", C.Text, Modifier.weight(1f))
                                StatBox("7 点约", formatFullMoney(avg7), C.Bad, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                if (owner == null) "无主水电站：停在上面可以按售价买下。水电站不能建房，也不参与集齐加倍。"
                                else "这是 ${owner.name} 的水电站（持有 $stationCount 座，过路费系数 ×${"%.2f".format(multPct / 100.0)}）。停在上面时由付款方投骰决定点数，过路费 = 每点 ¥${tile.baseRent} × 点数 × 系数。",
                                color = C.Text, fontSize = 12.5.sp, lineHeight = 17.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (st.settings.stationReroll) "持有 1 座 ×1、2 座 ×1.25、3 座 ×1.5；付款方重新投骰，投出 6 点或双数只计费、不再加掷。"
                                else "持有 1 座 ×1、2 座 ×1.25、3 座 ×1.5；直接按刚才的移动点数结算，不再另投骰。",
                                color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp
                            )
                        }
                    }

                    "chance", "destiny" -> {
                        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                            Text(
                                if (tile.type == "chance") "停在机会格会弹出机会牌堆：轮到你时亲手点抽一张，翻牌确认后才结算。" else "停在命运格会弹出命运牌堆：轮到你时亲手点抽一张，翻牌确认后才结算。",
                                color = C.Text, fontSize = 13.sp, lineHeight = 19.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            Text("可能获得或损失现金、前进后退、传送、免费升房、获得免罪卡、护身符、双倍工资券、互换位置、再掷一次等。每次抽牌后剩余牌堆重新打乱，抽完一轮再整副重洗。", color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        val cards = if (tile.type == "chance") map.chanceCards else map.destinyCards
                        Text("本图卡池（${cards.size} 张）", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        cards.forEach { c ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                                Icon(iconForCard(c.icon), null, tint = if (tile.type == "chance") C.Chance else Color(0xFFB79CFF), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(7.dp))
                                Column {
                                    Text(c.title, color = C.Text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Text(c.text, color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp)
                                }
                            }
                        }
                    }

                    "tax" -> {
                        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                            Text("停在税务格需缴纳", color = C.Muted, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(formatFullMoney(tile.amount), color = C.Bad, fontSize = 28.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.height(8.dp))
                            Text("税款进入免费停车场奖池，之后停在免费停车格的玩家可以全部领走。现金不足时会弹出欠款面板，由你选择拆楼或卖地凑钱。", color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }

                    "start" -> {
                        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                            Text("经过或停留在起点", color = C.Muted, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            Text("+${formatFullMoney(Engine.startSalaryOf(st))}", color = C.Good, fontSize = 28.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.height(8.dp))
                            Text("每次经过或停在起点领取工资；停在这里还会额外奖励 ¥1000。持有「双倍工资券」时下一次经过/回到起点的工资 ×2。", color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }

                    "jail" -> {
                        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                            Text("探监", color = C.GoldBright, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (st.settings.diceCount == 1) "停在监狱格只是探监，安全无事。被送进监狱的玩家可以用免罪卡、缴 ¥${Engine.bailCostOf(st)} 保释；单骰模式没有双数，不能掷双数越狱，服刑满 3 次后强制保释并继续前进。"
                                else "停在监狱格只是探监，安全无事。被送进监狱的玩家可以用免罪卡、缴 ¥${Engine.bailCostOf(st)} 保释，或连续掷骰求双数；第 3 次仍未掷出双数会强制保释后移动。",
                                color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp
                            )
                        }
                    }

                    "parking" -> {
                        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                            Text("当前免费停车奖池", color = C.Muted, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(formatFullMoney(st.freeParkingPot), color = C.GoldBright, fontSize = 28.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.height(8.dp))
                            Text("停在免费停车格可一次领走全部奖池。罚款、税款和保释金都会累积到这里。", color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }

                    "gotojail" -> {
                        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                            Text("立即前往监狱", color = C.Bad, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Text("停在这里会直接被送进监狱，不会领取经过起点的工资，也不结算监狱格的任何奖励。", color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }

                    else -> Text(tile.note.ifBlank { "棋盘格" }, color = C.Muted, fontSize = 13.sp)
                }
            }

            // ---------- 底部操作区（固定常驻，不用下滑；动画期间只置灰显示「处理中…」，高度不变） ----------
            if (tile.type == "property" && (isMine || (owner != null && !owner.bankrupt && owner.id != myId))) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(C.Border))
                Spacer(Modifier.height(10.dp))
                if (isMine) {
                    val buildLabel: String
                    var buildEnabled = false
                    var buildHint: String? = null
                    when {
                        busy -> buildLabel = "处理中…"
                        houses >= MAX_HOUSES -> {
                            buildLabel = "已达上限"
                            buildHint = "已满 5 级地标酒店"
                        }
                        !myTurn -> buildLabel = "暂不可建 · 未轮到你"
                        st.phase != "awaitingRoll" -> buildLabel = when (st.phase) {
                            "awaitingBuy" -> "请先决定是否购买"
                            "auction" -> "拍卖进行中"
                            "awaitingDebt" -> "请先凑钱"
                            else -> "暂不可建"
                        }
                        else -> {
                            val br = me?.let { Engine.buildBlockReason(st, it, tileIdx) }
                            when {
                                br != null -> {
                                    buildHint = br
                                    buildLabel = shortBuildBlock(br)
                                }
                                cash < houseCost -> {
                                    buildLabel = "现金不足"
                                    buildHint = "现金不足，建造需要 ¥$houseCost"
                                }
                                else -> {
                                    buildLabel = "建楼 +1 · ¥$houseCost"
                                    buildEnabled = true
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PinnedAction(
                            buildLabel, C.GoldBright, enabled = buildEnabled, modifier = Modifier.weight(1f),
                            onClick = { onAction(GameAction("build", playerId = myId, tile = tileIdx), "build") },
                            onDisabledClick = buildHint?.let { h -> { toast(h) } }
                        )
                        val sellBlock = if (me != null && houses > 0 && canSell) Engine.sellBlockReason(st, me, tileIdx) else null
                        val sellLabel = when {
                            busy -> "处理中…"
                            houses <= 0 -> "卖地 · +¥${tile.price}"
                            sellBlock != null -> "需先拆高楼"
                            else -> "拆一层 · +¥${houseCost / 2}"
                        }
                        val sellEnabled = canSell && sellBlock == null
                        val sellHint: String? = when {
                            busy || sellEnabled -> null
                            !myTurn -> "轮到你时才能拆楼 / 卖地"
                            sellBlock != null -> sellBlock
                            st.phase == "awaitingBuy" -> "请先决定是否购买"
                            st.phase != "awaitingRoll" -> "掷骰前才能拆楼 / 卖地"
                            else -> null
                        }
                        PinnedAction(
                            sellLabel, C.Text, enabled = sellEnabled, modifier = Modifier.weight(1f),
                            onClick = {
                                if (houses > 0) onAction(GameAction("sellBuilding", playerId = myId, tile = tileIdx), "sell")
                                else onAction(GameAction("sellProperty", playerId = myId, tile = tileIdx), "sell")
                            },
                            onDisabledClick = sellHint?.let { h -> { toast(h) } }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    val auctionHint: String? = when {
                        operable || raisingForBuy || busy || !myTurn -> null
                        st.phase == "awaitingBuy" -> "请先决定是否购买（可先拆楼凑钱）"
                        st.phase != "awaitingRoll" -> "掷骰前才能拍卖"
                        else -> null
                    }
                    PinnedAction(
                        "拍卖（自定起拍价）", C.GoldBright, enabled = operable || raisingForBuy, modifier = Modifier.fillMaxWidth(),
                        onClick = onAuction, onDisabledClick = auctionHint?.let { h -> { toast(h) } }
                    )
                } else if (owner != null && !owner.bankrupt) {
                    val canAskBuy = operable && cash > 0
                    val askHint: String? = when {
                        canAskBuy || busy -> null
                        !myTurn -> "轮到你时才能求购"
                        st.phase != "awaitingRoll" -> "掷骰前才能求购"
                        else -> "现金不足，无法出价"
                    }
                    PinnedAction(
                        "向 ${owner.name} 求购（自定出价）", C.Info, enabled = canAskBuy, modifier = Modifier.fillMaxWidth(),
                        onClick = onPropose, onDisabledClick = askHint?.let { h -> { toast(h) } }
                    )
                }
            } else if (tile.type == "station" && (isMine || (owner != null && !owner.bankrupt && owner.id != myId))) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(C.Border))
                Spacer(Modifier.height(10.dp))
                val stationHint: String? = when {
                    operable || raisingForBuy || busy -> null
                    !myTurn -> "轮到你时才能操作"
                    st.phase == "awaitingBuy" -> "请先决定是否购买"
                    st.phase != "awaitingRoll" -> "掷骰前才能操作"
                    else -> null
                }
                if (isMine) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PinnedAction(
                            "卖地 · +¥${tile.price}", C.Muted, enabled = operable || raisingForBuy, modifier = Modifier.weight(1f),
                            onClick = { onAction(GameAction("sellProperty", playerId = myId, tile = tileIdx), "sell") },
                            onDisabledClick = stationHint?.let { h -> { toast(h) } }
                        )
                        PinnedAction(
                            "拍卖（自定起拍价）", C.GoldBright, enabled = operable || raisingForBuy, modifier = Modifier.weight(1f),
                            onClick = onAuction, onDisabledClick = stationHint?.let { h -> { toast(h) } }
                        )
                    }
                } else if (owner != null && !owner.bankrupt) {
                    val canAskBuy = operable && cash > 0
                    PinnedAction(
                        "向 ${owner.name} 求购（自定出价）", C.Info, enabled = canAskBuy, modifier = Modifier.fillMaxWidth(),
                        onClick = onPropose,
                        onDisabledClick = if (!canAskBuy && !busy) ({ toast(if (!myTurn) "轮到你时才能求购" else if (st.phase != "awaitingRoll") "掷骰前才能求购" else "现金不足，无法出价") }) else null
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            GoldButton(
                "完成", icon = Icons.Rounded.Check, onClick = onClose,
                modifier = Modifier.fillMaxWidth(), height = 46.dp, fontSize = 14.sp
            )
        }
        }
    }
}

/** 底部常驻操作按钮：置灰时仍可点击（用于弹出不可操作原因），风格与 GlassButton 一致。 */
@Composable
private fun PinnedAction(
    text: String, tint: Color, enabled: Boolean, modifier: Modifier = Modifier,
    onClick: () -> Unit, onDisabledClick: (() -> Unit)? = null
) {
    val fg = if (enabled) tint else C.Faint
    val bg = if (enabled) C.Panel2 else Color(0xFF18223A)
    Box(
        modifier
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, if (enabled) C.BorderStrong else C.Border, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled || onDisabledClick != null) {
                if (enabled) onClick() else onDisabledClick?.invoke()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = fg, fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

/** 把引擎的不可建原因压成能塞进按钮的短标签（完整原因点按钮弹 Toast 或看我的城市提示）。 */
private fun shortBuildBlock(br: String): String = when {
    br.contains("已达上限") -> "已达上限"
    br.contains("连建") -> "已达连建上限"
    br.contains("集齐") -> "需集齐同区"
    br.contains("均衡") -> "需先均衡加盖"
    br.contains("落地建房") -> "暂不可建 · 落地建房"
    else -> "暂不可建"
}

@Composable
private fun PlayerPropertiesDialog(
    st: GameState, map: BoardMap, ownerId: String, myId: String, busy: Boolean,
    onClose: () -> Unit, onAction: (GameAction, String) -> Unit,
    onAuction: (Int) -> Unit, onSellToPlayer: (Int) -> Unit, onPropose: (Int) -> Unit
) {
    val ctx = LocalContext.current
    val owner = st.player(ownerId) ?: return
    val isMe = ownerId == myId
    val cash = owner.cash
    val props = st.owned.mapIndexedNotNull { idx, o ->
        if (o.owner == ownerId && map.tile(idx).type == "property") idx to o else null
    }
    val stations = st.owned.mapIndexedNotNull { idx, o ->
        if (o.owner == ownerId && map.tile(idx).type == "station") idx to o else null
    }
    val myTurn = st.currentPlayer()?.id == myId && !st.gameOver
    // 仅自己回合、掷骰前可操作；动画结算期间（busy）按钮保留原位只置灰，不消失 → 滚动位置不回弹
    val operable = isMe && myTurn && st.phase == "awaitingRoll" && !busy
    // 待购买阶段现金不足：只开放拆楼 / 卖地凑钱（建楼、拍卖、求购保持置灰）
    val raisingForBuy = isMe && myTurn && st.phase == "awaitingBuy" && st.pendingPurchase != null && !busy
    val canSellNow = operable || raisingForBuy
    // 欠款阶段向债主售地可抵扣欠款；只要其他玩家有现金或可抵扣欠款，就允许发起
    val debtPayee = st.pendingDebt?.takeIf { it.debtorId == myId && it.kind == "player" }?.payeeId
    val canSellToOther = st.players.any { it.id != myId && !it.bankrupt && (it.cash > 0 || it.id == debtPayee) }
    val buildCap = Engine.buildPerVisitOf(st)
    val landingRule = Engine.isLanding(st)
    val netWorth = runCatching { Engine.netWorth(st, owner) }.getOrDefault(cash)
    fun toast(msg: String) { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

    // 弹窗内两级页面：总览（按地区分组色块）→ 点击城市/水电站进入详情；滚动状态提升到顶层，拆房/卖地/建楼后不回到顶部
    var detailIdx by remember(ownerId) { mutableStateOf<Int?>(null) }
    val overviewScroll = rememberScrollState()
    val detailScroll = rememberScrollState()
    LaunchedEffect(detailIdx) { if (detailIdx != null) detailScroll.scrollTo(0) }
    // 卖地 / 拍卖后不再属于原主人 → 自动退回总览
    LaunchedEffect(detailIdx, ownerId, st.seq) {
        val idx = detailIdx
        if (idx != null && st.owned.getOrNull(idx)?.owner != ownerId) detailIdx = null
    }

    WtmDialog(onDismissRequest = onClose, maxWidth = 520.dp) {
        run {
            val idx = detailIdx
            if (idx == null) {
                // ==================== 总览页 ====================
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(owner.colorIndex, owner.isAI, size = 42.dp, ring = true)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (raisingForBuy) "我的城市 · 凑钱买地" else if (isMe) "我的城市" else "${owner.name} 的城市",
                            color = C.Text, fontSize = 21.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "现金 ${formatFullMoney(cash)} · 总资产 ${formatFullMoney(netWorth)} · ${props.size} 座城市" +
                                (if (stations.isNotEmpty()) " · ${stations.size} 座水电站" else "") +
                                " · ${props.sumOf { it.second.houses }} 级建筑",
                            color = C.Muted, fontSize = 11.5.sp, lineHeight = 15.sp
                        )
                    }
                    RoundIconButton(Icons.Rounded.Close, onClick = onClose, size = 36.dp, contentDescription = "关闭")
                }
                Spacer(Modifier.height(8.dp))
                if (raisingForBuy) {
                    Text(
                        "现金不足买地：拆楼（每层回收造价 50%）、卖地（地价原价卖给银行）、拍卖或售玩家凑钱；凑够后点底部「返回购买」买下，不想买也可回去放弃。",
                        color = C.Good, fontSize = 11.5.sp, lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(8.dp))
                } else {
                    Spacer(Modifier.height(4.dp))
                }
                if (props.isEmpty() && stations.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Apartment, null, tint = C.Faint, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(if (isMe) "你还没有城市" else "${owner.name} 还没有城市", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "掷骰后停在无主城市并买下，它就会出现在这里。",
                            color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center
                        )
                    }
                } else {
                    // 城市多时用紧凑三列；城市较少时用两列（与总览效果图一致，长地名也更容易读）
                    val overviewCols = if (props.size + stations.size >= 10) 3 else 2
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(overviewScroll),
                        verticalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        // 按地区分组：同一地区城市紧挨着排在一起
                        val knownGroupIds = map.groups.map { it.id }.toSet()
                        map.groups.forEach { g ->
                            val list = props.filter { map.tile(it.first).groupId == g.id }
                            if (list.isNotEmpty()) {
                                val gColor = Color(g.colorArgb)
                                Column(Modifier.fillMaxWidth()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.width(4.dp).height(15.dp).clip(RoundedCornerShape(2.dp)).background(gColor))
                                        Spacer(Modifier.width(7.dp))
                                        Text(g.name, color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        Text("${list.size} 座城市", color = C.Faint, fontSize = 10.5.sp)
                                    }
                                    Spacer(Modifier.height(7.dp))
                                    list.chunked(overviewCols).forEach { row ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                            row.forEach { (cityIdx, o) ->
                                                CityOverviewTile(
                                                    st = st, map = map, tileIdx = cityIdx, houses = o.houses,
                                                    regionColor = gColor, modifier = Modifier.weight(1f),
                                                    onClick = { detailIdx = cityIdx }
                                                )
                                            }
                                            repeat(overviewCols - row.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                        Spacer(Modifier.height(7.dp))
                                    }
                                }
                            }
                        }
                        // 不在任何分组里的城市（理论上不会出现，兜底展示）
                        val orphan = props.filter { map.tile(it.first).groupId !in knownGroupIds }
                        if (orphan.isNotEmpty()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text("其他城市", color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(7.dp))
                                orphan.chunked(overviewCols).forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        row.forEach { (cityIdx, o) ->
                                            CityOverviewTile(
                                                st = st, map = map, tileIdx = cityIdx, houses = o.houses,
                                                regionColor = C.Gold, modifier = Modifier.weight(1f),
                                                onClick = { detailIdx = cityIdx }
                                            )
                                        }
                                        repeat(overviewCols - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                    Spacer(Modifier.height(7.dp))
                                }
                            }
                        }
                        if (stations.isNotEmpty()) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.width(4.dp).height(15.dp).clip(RoundedCornerShape(2.dp)).background(C.Gold))
                                    Spacer(Modifier.width(7.dp))
                                    Text("水电站", color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                    Text("${stations.size} 座", color = C.Faint, fontSize = 10.5.sp)
                                }
                                Spacer(Modifier.height(7.dp))
                                stations.chunked(overviewCols).forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        row.forEach { (stIdx, _) ->
                                            StationOverviewTile(
                                                tileName = map.tile(stIdx).name,
                                                modifier = Modifier.weight(1f),
                                                onClick = { detailIdx = stIdx }
                                            )
                                        }
                                        repeat(overviewCols - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                    Spacer(Modifier.height(7.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                GoldButton(
                    if (raisingForBuy) "返回购买" else "完成",
                    icon = if (raisingForBuy) null else Icons.Rounded.Check, onClick = onClose,
                    modifier = Modifier.fillMaxWidth(), height = 46.dp, fontSize = 14.sp
                )
            } else {
                // ==================== 城市 / 水电站详情页（同一弹窗内二级页） ====================
                val t = map.tile(idx)
                val g = map.group(t.groupId)
                val gColor = g?.let { Color(it.colorArgb) } ?: C.Gold
                val owned = st.owned.getOrNull(idx)
                val houses = owned?.houses ?: 0
                val houseCost = g?.houseCost ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, onClick = { detailIdx = null }, size = 36.dp, bg = C.Panel2, tint = C.Text, contentDescription = "返回总览")
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (t.type == "station") "水电站 HYDRO STATION" else g?.name ?: "城市",
                            color = C.GoldBright, fontSize = 11.5.sp, fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(t.name, color = C.Text, fontSize = 21.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    RoundIconButton(Icons.Rounded.Close, onClick = onClose, size = 36.dp, contentDescription = "关闭")
                }
                Spacer(Modifier.height(8.dp))
                if (raisingForBuy) {
                    Text(
                        "现金不足买地：拆楼、卖地、拍卖或售玩家凑钱，凑够后点底部「返回购买」。",
                        color = C.Good, fontSize = 11.5.sp, lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(detailScroll),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (t.type == "property") {
                        TitleDeedCard(st, map, idx, myId, compact = true)
                        if (isMe) {
                            // 建楼按钮（凑钱买地时隐藏，给拆楼 / 卖地 / 拍卖 / 售玩家留空间）
                            if (!raisingForBuy) {
                                val buildText: String
                                var buildEnabled = false
                                var buildHint: String? = null
                                val blockReason = if (houses < MAX_HOUSES && operable) Engine.buildBlockReason(st, owner, idx) else null
                                when {
                                    busy -> buildText = "处理中…"
                                    houses >= MAX_HOUSES -> {
                                        buildText = "已达上限"
                                        buildHint = "已满 5 级地标酒店"
                                    }
                                    !myTurn -> buildText = "暂不可建 · 未轮到你"
                                    st.phase != "awaitingRoll" -> buildText = when (st.phase) {
                                        "awaitingBuy" -> "请先决定购买"
                                        "auction" -> "拍卖进行中"
                                        "awaitingDebt" -> "请先凑钱"
                                        else -> "暂不可建"
                                    }
                                    blockReason != null -> {
                                        buildText = shortBuildBlock(blockReason)
                                        buildHint = blockReason
                                    }
                                    cash < houseCost -> {
                                        buildText = "现金不足"
                                        buildHint = "现金不足，建造需要 ¥$houseCost"
                                    }
                                    else -> {
                                        buildText = "建楼 +1 · ¥$houseCost"
                                        buildEnabled = true
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SmallAction(
                                        buildText, if (buildEnabled) C.GoldBright else C.Faint, enabled = buildEnabled, modifier = Modifier.weight(1f),
                                        onClick = { onAction(GameAction("build", playerId = myId, tile = idx), "build") },
                                        onDisabledClick = buildHint?.let { h -> { toast(h) } }
                                    )
                                    val sellBlock = if (houses > 0 && canSellNow) Engine.sellBlockReason(st, owner, idx) else null
                                    val sellText = when {
                                        busy -> "处理中…"
                                        houses <= 0 -> "卖地 +¥${t.price}"
                                        sellBlock != null -> "需先拆高楼"
                                        else -> "拆一层 +¥${houseCost / 2}"
                                    }
                                    val sellEnabled = canSellNow && sellBlock == null
                                    val sellHint: String? = when {
                                        busy || sellEnabled -> null
                                        !myTurn -> "轮到你时才能拆楼 / 卖地"
                                        sellBlock != null -> sellBlock
                                        st.phase == "awaitingBuy" -> "请先决定是否购买"
                                        st.phase != "awaitingRoll" -> "掷骰前才能拆楼 / 卖地"
                                        else -> null
                                    }
                                    SmallAction(
                                        sellText, C.Text, enabled = sellEnabled, modifier = Modifier.weight(1f),
                                        onClick = {
                                            if (houses > 0) onAction(GameAction("sellBuilding", playerId = myId, tile = idx), "sell")
                                            else onAction(GameAction("sellProperty", playerId = myId, tile = idx), "sell")
                                        },
                                        onDisabledClick = sellHint?.let { h -> { toast(h) } }
                                    )
                                }
                            } else {
                                val sellBlock = if (houses > 0 && canSellNow) Engine.sellBlockReason(st, owner, idx) else null
                                val sellText = when {
                                    busy -> "处理中…"
                                    houses <= 0 -> "卖地 +¥${t.price}"
                                    sellBlock != null -> "需先拆高楼"
                                    else -> "拆一层 +¥${houseCost / 2}"
                                }
                                val sellEnabled = canSellNow && sellBlock == null
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SmallAction(
                                        sellText, C.Text, enabled = sellEnabled, modifier = Modifier.weight(1f),
                                        onClick = {
                                            if (houses > 0) onAction(GameAction("sellBuilding", playerId = myId, tile = idx), "sell")
                                            else onAction(GameAction("sellProperty", playerId = myId, tile = idx), "sell")
                                        },
                                        onDisabledClick = if (!busy && sellBlock != null) ({ toast(sellBlock) }) else null
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val auctionEnabled = operable || raisingForBuy
                                val auctionHint: String? = when {
                                    auctionEnabled || busy || !myTurn -> null
                                    st.phase != "awaitingRoll" -> "掷骰前才能拍卖"
                                    else -> null
                                }
                                SmallAction(
                                    "拍卖", C.GoldBright, enabled = auctionEnabled, modifier = Modifier.weight(1f),
                                    onClick = { onAuction(idx) },
                                    onDisabledClick = auctionHint?.let { h -> { toast(h) } }
                                )
                                if (raisingForBuy) {
                                    SmallAction(
                                        "售玩家", C.Info, enabled = !busy && canSellToOther, modifier = Modifier.weight(1f),
                                        onClick = { onSellToPlayer(idx) },
                                        onDisabledClick = if (!busy && !canSellToOther) ({ toast("没有其他可交易的玩家") }) else null
                                    )
                                }
                            }
                        } else if (owner != null && !owner.bankrupt) {
                            // 其他玩家的城市：只读，保留求购
                            val canAskBuy = operable && cash > 0
                            val askHint: String? = when {
                                canAskBuy || busy -> null
                                !myTurn -> "轮到你时才能求购"
                                st.phase != "awaitingRoll" -> "掷骰前才能求购"
                                else -> "现金不足，无法出价"
                            }
                            Spacer(Modifier.height(2.dp))
                            SmallAction(
                                "向 ${owner.name} 求购（自定出价）", C.Info, enabled = canAskBuy, modifier = Modifier.fillMaxWidth(),
                                onClick = { onPropose(idx) },
                                onDisabledClick = askHint?.let { h -> { toast(h) } }
                            )
                        }
                    } else {
                        // 水电站详情
                        val stationCount = map.tiles.count { it.type == "station" && st.owned.getOrNull(it.index)?.owner == ownerId }
                        val multPct = Engine.stationMultPct(st, ownerId)
                        val avg7 = Engine.computeStationRent(st, idx, 7)
                        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatBox("地价", formatFullMoney(t.price), C.GoldBright, Modifier.weight(1f))
                                StatBox("每点过路费", "¥${t.baseRent}", C.Text, Modifier.weight(1f))
                                StatBox("7 点约", formatFullMoney(avg7), C.Bad, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "持有 $stationCount 座，过路费系数 ×${"%.2f".format(multPct / 100.0)}；停在上面时由付款方投骰决定点数，过路费 = 每点 ¥${t.baseRent} × 点数 × 系数。",
                                color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp
                            )
                        }
                        if (isMe) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val stEnabled = operable || raisingForBuy
                                val stHint: String? = when {
                                    stEnabled || busy -> null
                                    !myTurn -> "轮到你时才能操作"
                                    st.phase == "awaitingBuy" -> "请先决定是否购买"
                                    st.phase != "awaitingRoll" -> "掷骰前才能操作"
                                    else -> null
                                }
                                SmallAction(
                                    if (busy) "处理中…" else "卖地 +¥${t.price}", C.Muted, enabled = stEnabled, modifier = Modifier.weight(1f),
                                    onClick = { onAction(GameAction("sellProperty", playerId = myId, tile = idx), "sell") },
                                    onDisabledClick = stHint?.let { h -> { toast(h) } }
                                )
                                SmallAction(
                                    "拍卖", C.GoldBright, enabled = stEnabled, modifier = Modifier.weight(1f),
                                    onClick = { onAuction(idx) },
                                    onDisabledClick = stHint?.let { h -> { toast(h) } }
                                )
                                if (raisingForBuy) {
                                    SmallAction(
                                        "售玩家", C.Info, enabled = !busy && canSellToOther, modifier = Modifier.weight(1f),
                                        onClick = { onSellToPlayer(idx) },
                                        onDisabledClick = if (!busy && !canSellToOther) ({ toast("没有其他可交易的玩家") }) else null
                                    )
                                }
                            }
                        } else if (owner != null && !owner.bankrupt) {
                            val canAskBuy = operable && cash > 0
                            SmallAction(
                                "向 ${owner.name} 求购（自定出价）", C.Info, enabled = canAskBuy, modifier = Modifier.fillMaxWidth(),
                                onClick = { onPropose(idx) },
                                onDisabledClick = if (!canAskBuy && !busy) ({ toast(if (!myTurn) "轮到你时才能求购" else if (st.phase != "awaitingRoll") "掷骰前才能求购" else "现金不足，无法出价") }) else null
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                GoldButton(
                    if (raisingForBuy) "返回购买" else "完成",
                    icon = if (raisingForBuy) null else Icons.Rounded.Check, onClick = onClose,
                    modifier = Modifier.fillMaxWidth(), height = 46.dp, fontSize = 14.sp
                )
            }
        }
    }
}

private fun mixColor(base: Color, tint: Color, amount: Float): Color {
    val a = amount.coerceIn(0f, 1f)
    return Color(
        red = base.red * (1f - a) + tint.red * a,
        green = base.green * (1f - a) + tint.green * a,
        blue = base.blue * (1f - a) + tint.blue * a,
        alpha = 1f
    )
}

/** 总览页城市色块：地区色带 + 城市名 + 当前建楼等级 + 当前过路费（同一地区颜色一致）。 */
@Composable
private fun CityOverviewTile(
    st: GameState, map: BoardMap, tileIdx: Int, houses: Int, regionColor: Color,
    modifier: Modifier = Modifier, onClick: () -> Unit
) {
    val tile = map.tile(tileIdx)
    val rent = runCatching { Engine.computeRent(st, tileIdx) }.getOrDefault(tile.baseRent)
    Column(
        modifier.height(74.dp).clip(RoundedCornerShape(11.dp))
            .background(mixColor(C.Panel2, regionColor, 0.10f))
            .border(1.dp, regionColor.copy(alpha = 0.42f), RoundedCornerShape(11.dp))
            .clickable { onClick() }
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(regionColor))
        Column(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 7.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                tile.name, color = C.Text, fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(RoundedCornerShape(5.dp)).background(regionColor.copy(alpha = 0.24f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        if (houses >= MAX_HOUSES) "5级" else "${houses}级",
                        color = if (houses > 0) C.GoldBright else C.Muted, fontSize = 9.sp, fontWeight = FontWeight.Black
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    "过路费 ${formatMoney(rent)}",
                    color = if (houses > 0) C.GoldBright else C.Muted,
                    fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StationOverviewTile(tileName: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(74.dp).clip(RoundedCornerShape(11.dp))
            .background(mixColor(C.Panel2, C.Gold, 0.08f))
            .border(1.dp, C.Gold.copy(alpha = 0.42f), RoundedCornerShape(11.dp))
            .clickable { onClick() }
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(C.Gold))
        Column(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 7.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(tileName, color = C.Text, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(RoundedCornerShape(5.dp)).background(C.Gold.copy(alpha = 0.22f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text("水电站", color = C.GoldBright, fontSize = 9.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(4.dp))
                Text("过路费 掷骰决定", color = C.Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// =====================================================================
// 落地建房弹窗（自己回合再次落到自己的城市：可连续加层，点「完成」结束回合）
// =====================================================================

@Composable
private fun LandingBuildDialog(
    st: GameState, map: BoardMap, tileIdx: Int, myId: String, busy: Boolean,
    onBuild: () -> Unit, onDone: () -> Unit
) {
    val ctx = LocalContext.current
    val tile = map.tile(tileIdx)
    val group = map.group(tile.groupId)
    val owned = st.owned.getOrNull(tileIdx)
    val houses = owned?.houses ?: 0
    val me = st.player(myId)
    val cash = me?.cash ?: 0
    val houseCost = group?.houseCost ?: 0
    val cap = Engine.buildPerVisitOf(st)
    val used = st.landingBuildCount
    val atMax = houses >= MAX_HOUSES
    val capReached = !atMax && used >= cap
    val poor = cash < houseCost
    val canBuild = !busy && !atMax && !capReached && !poor
    val currentRent = Engine.computeRentAt(st, tileIdx, houses)
    val afterHouses = min(MAX_HOUSES, houses + 1)
    val afterRent = Engine.computeRentAt(st, tileIdx, afterHouses)
    val groupTiles = map.groupTiles[tile.groupId] ?: emptyList()
    val ownsAllGroup = groupTiles.isNotEmpty() && groupTiles.all { st.owned.getOrNull(it)?.owner == myId }
    val hasGroupBonus = ownsAllGroup && st.settings.regionBonus && (st.settings.buildRule != "standard" || afterHouses <= 0)

    WtmDialog(onDismissRequest = {}) {
        Column(Modifier.fillMaxWidth()) {
            Text("落地建房 LANDING BUILD", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(tile.name, color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
            if (tile.nameEn.isNotBlank()) Text(tile.nameEn, color = C.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatBox("当前等级", if (atMax) "5 级 · 地标酒店" else "$houses / $MAX_HOUSES 级", C.GoldBright, Modifier.weight(1f))
                    StatBox("每级造价", formatFullMoney(houseCost), C.Text, Modifier.weight(1f))
                    StatBox("你的现金", formatFullMoney(cash), if (poor) C.Bad else C.Good, Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                // 建筑进度条：固定 5 格
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (lv in 1..MAX_HOUSES) {
                        Box(
                            Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(4.dp))
                                .background(if (lv <= houses) C.GoldBright else Color(0xFF33436B))
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                // 建房后可收过路费（只在落地建房窗口展示，方便决定这次要不要加盖）
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Color(0x33152A4A)).border(1.dp, C.Gold.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Apartment, null, tint = C.GoldBright, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (atMax) "当前过路费" else "建房后可收过路费", color = C.GoldBright, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        if (hasGroupBonus) Pill("集齐 ×2", C.Chip, C.Good, 10.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            formatFullMoney(if (atMax) currentRent else afterRent),
                            color = C.GoldBright, fontSize = 24.sp, fontWeight = FontWeight.Black
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (atMax) "已达 5 级地标酒店 · 当前 $houses 级"
                            else "当前 $houses 级 ${formatFullMoney(currentRent)} → 建房后 $afterHouses 级",
                            color = C.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                    if (!atMax) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "每加一层都会提高这块地的过路费；升到 $afterHouses 级后，对手落到这里就要付 ${formatFullMoney(afterRent)}。",
                            color = C.Faint, fontSize = 10.5.sp, lineHeight = 14.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    when {
                        atMax -> "已达满级：5 级地标酒店，不能再加层，点「完成」结束回合。"
                        capReached -> "本次已连建 $used 级（单次连建上限 $cap 级），点「完成」结束回合；下次再落到「${tile.name}」可以继续加盖。"
                        poor -> "现金不足，建造需要 ¥$houseCost（现有 ¥$cash）。可点「完成」结束回合。"
                        else -> "落在自己的「${tile.name}」：本次最多连建 $cap 级（已建 $used 级），每点一次「建楼」升 1 级，当前 $houses / $MAX_HOUSES 级；点「完成」结束回合${if (st.pendingExtraRoll) "（双数再掷权保留，继续掷骰）" else ""}。"
                    },
                    color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val buildLabel = when {
                    busy -> "处理中…"
                    atMax -> "已达满级"
                    capReached -> "本次已建满 $cap 级"
                    poor -> "现金不足"
                    else -> "建楼 +1 · ¥$houseCost"
                }
                PinnedAction(
                    buildLabel, C.GoldBright, enabled = canBuild, modifier = Modifier.weight(1f),
                    onClick = onBuild,
                    onDisabledClick = if (!busy && atMax) ({ Toast.makeText(ctx, "已满 5 级地标酒店", Toast.LENGTH_SHORT).show() })
                    else if (!busy && capReached) ({ Toast.makeText(ctx, "本次已连建 $cap 级（单次上限），点「完成」结束回合，下次落到再建", Toast.LENGTH_SHORT).show() })
                    else if (!busy && poor) ({ Toast.makeText(ctx, "现金不足，建造需要 ¥$houseCost", Toast.LENGTH_SHORT).show() }) else null
                )
                GoldButton(
                    "✓ 完成", onClick = onDone, enabled = !busy && st.currentPlayer()?.id == myId,
                    modifier = Modifier.weight(1f), height = 46.dp, fontSize = 13.sp
                )
            }
        }
    }
}

/**
 * 产权证卡片：Monopoly 风格的牛皮纸地契。
 * 顶部是地区色带与城市名，左列是 0–5 级过路费表（当前等级高亮，集齐地区后自动显示 ×2 后的数值），
 * 右侧显示房主、当前过路费、建筑等级与造价。任何玩家都可以查看，不只限于房主本人。
 */
@Composable
private fun TitleDeedCard(
    st: GameState, map: BoardMap, tileIdx: Int, myId: String,
    compact: Boolean = false, modifier: Modifier = Modifier
) {
    val tile = map.tile(tileIdx)
    val group = map.group(tile.groupId)
    val gColor = group?.let { Color(it.colorArgb) } ?: C.Gold
    val owned = st.owned.getOrNull(tileIdx)
    val owner = st.player(owned?.owner)
    val houses = owned?.houses ?: 0
    val houseCost = group?.houseCost ?: 0
    val gTiles = group?.let { map.groupTiles[it.id] } ?: emptyList()
    val regionDone = owner != null && gTiles.isNotEmpty() && gTiles.all { st.owned.getOrNull(it)?.owner == owner.id }
    val ownedInGroup = gTiles.count { st.owned.getOrNull(it)?.owner == owner?.id }
    val ink = Color(0xFF1B2233)
    val subInk = Color(0xFF5F542F)
    val headerFg = if (gColor.luminance() > 0.52f) Color(0xFF151B2D) else Color.White
    val currentRent = runCatching { Engine.computeRent(st, tileIdx) }
        .getOrDefault(tile.baseRent * Engine.rentMultFor(st, houses) * Engine.regionBonusFor(st, houses, regionDone))
    val stdRule = runCatching { Engine.isStandard(st) }.getOrDefault(false)

    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFF8F2E4))
            .border(2.dp, gColor, RoundedCornerShape(18.dp))
    ) {
        // 顶部色带
        Column(
            Modifier.fillMaxWidth().background(gColor).padding(
                horizontal = if (compact) 12.dp else 14.dp, vertical = if (compact) 8.dp else 11.dp
            )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Description, null, tint = headerFg.copy(alpha = 0.9f), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    "产权证 · TITLE DEED", color = headerFg.copy(alpha = 0.92f), fontSize = 10.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, modifier = Modifier.weight(1f)
                )
                Text(group?.name ?: "城市", color = headerFg, fontSize = 11.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    tile.name, color = headerFg, fontSize = if (compact) 20.sp else 24.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text("地价 ¥${tile.price}", color = headerFg.copy(alpha = 0.95f), fontSize = if (compact) 13.sp else 15.sp, fontWeight = FontWeight.Black)
            }
            if (tile.nameEn.isNotBlank()) Text(tile.nameEn, color = headerFg.copy(alpha = 0.78f), fontSize = 10.sp, letterSpacing = 0.8.sp)
        }

        Column(Modifier.padding(if (compact) 10.dp else 13.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // 左：过路费表
                Column(Modifier.weight(1.12f)) {
                    Text("过路费表（当前等级高亮）", color = subInk, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    for (lv in 0..MAX_HOUSES) {
                        val regionFactor = Engine.regionBonusFor(st, lv, regionDone)
                        val rent = tile.baseRent * Engine.rentMultFor(st, lv) * regionFactor
                        val reached = owner != null && houses == lv
                        val passed = owner != null && houses > lv
                        val unreachable = false   // 全图固定 5 级，所有等级均可达
                        val dimInk = Color(0xFFB5A78B)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 1.1.dp).clip(RoundedCornerShape(7.dp))
                                .background(if (reached) Color(0xFFFFD98A) else if (passed) Color(0x22C79A3C) else Color.Transparent)
                                .padding(horizontal = 6.dp, vertical = if (compact) 2.1.dp else 3.2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when (lv) { 0 -> "空地"; 4 -> "4 级小楼"; 5 -> "5 级地标酒店"; else -> "$lv 级小楼" },
                                    color = if (reached) ink else if (unreachable) dimInk else subInk,
                                    fontSize = if (compact) 10.5.sp else 11.sp,
                                    fontWeight = if (reached) FontWeight.Black else FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                                )
                                if (unreachable) {
                                    Text(
                                        "不可达", color = dimInk.copy(alpha = 0.85f), fontSize = 7.5.sp,
                                        maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 3.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                            if (regionDone && regionFactor > 1 && !unreachable) {
                                Text("×2 ", color = Color(0xFFA65A12), fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                            }
                            Text(
                                "¥$rent",
                                color = if (reached) ink else if (unreachable) dimInk.copy(alpha = 0.8f) else Color(0xFF6B4A16),
                                fontSize = if (compact) 11.sp else 11.5.sp, fontWeight = FontWeight.Black,
                                maxLines = 1, softWrap = false
                            )
                        }
                    }
                }
                // 右：归属与现状
                Column(Modifier.weight(0.88f)) {
                    Text("当前归属", color = subInk, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    if (owner != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(owner.colorIndex, owner.isAI, size = 24.dp)
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    owner.name + if (owner.id == myId) "（我）" else "",
                                    color = ink, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Text("${ownedInGroup}/${gTiles.size} 座地区城市" + if (owner.isAI) " · 电脑" else "", color = subInk, fontSize = 9.5.sp)
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Color(0xFF1B2949)).padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text("现在踩到要付", color = C.Muted, fontSize = 9.5.sp)
                            Text(formatFullMoney(currentRent), color = C.GoldBright, fontSize = 16.sp, fontWeight = FontWeight.Black, maxLines = 1)
                            Text(
                                when {
                                    houses >= MAX_HOUSES -> "5 级 · 地标酒店"
                                    houses == 0 -> "空地 · 尚未建楼"
                                    else -> "$houses 级小楼"
                                },
                                color = C.Muted, fontSize = 9.5.sp
                            )
                        }
                    } else {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Color(0xFFE9DFC6)).padding(8.dp)) {
                            Text("无主城市", color = Color(0xFF17603D), fontSize = 12.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.height(2.dp))
                            Text("停在上面可按 ¥${tile.price} 买下", color = subInk, fontSize = 9.5.sp, lineHeight = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("建筑", color = subInk, fontSize = 9.5.sp)
                        repeat(MAX_HOUSES) { i ->
                            Box(Modifier.size(width = 10.dp, height = 5.dp).clip(RoundedCornerShape(1.5.dp)).background(if (i < houses) Color(0xFFD99A1F) else Color(0xFFD8CDB2)))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("每级建筑 ¥$houseCost", color = subInk, fontSize = 9.5.sp)
                    Text("拆楼回收 50% · 卖地原价", color = subInk, fontSize = 9.5.sp)
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
                    .background(if (regionDone) Color(0x332E9E68) else Color(0x14000000))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (regionDone) Color(0xFF1C8B58) else Color(0xFFB7A785)))
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        regionDone && stdRule -> "「${group?.name}」已集齐：空地过路费 ×2，且可按 5/15/45/80/100× 均衡建房"
                        regionDone -> "「${group?.name}」已集齐：该地区过路费全部 ×2 生效中"
                        stdRule -> "标准规则：集齐「${group?.name}」全部 ${gTiles.size} 座城市才能建房，空地过路费 ×2（当前 ${if (owner != null) ownedInGroup else 0}/${gTiles.size}）"
                        else -> "集齐「${group?.name}」全部 ${gTiles.size} 座城市，该地区过路费 ×2（当前 ${if (owner != null) ownedInGroup else 0}/${gTiles.size}）"
                    },
                    color = if (regionDone) Color(0xFF145C39) else subInk, fontSize = 9.5.sp,
                    fontWeight = if (regionDone) FontWeight.Bold else FontWeight.Medium, lineHeight = 13.sp
                )
            }
        }
    }
}

@Composable
private fun SmallAction(
    text: String, tint: Color, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit,
    onDisabledClick: (() -> Unit)? = null
) {
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(11.dp))
            .background(if (enabled) Color(0xFF22345C) else Color(0xFF1A2338))
            .border(1.dp, if (enabled) C.BorderStrong else C.Border, RoundedCornerShape(11.dp))
            .clickable(enabled = enabled || onDisabledClick != null) {
                if (enabled) onClick() else onDisabledClick?.invoke()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (enabled) tint else C.Faint, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun SmallLabel(text: String, modifier: Modifier = Modifier) {
    Box(modifier.height(36.dp).clip(RoundedCornerShape(11.dp)).background(Color(0x33121A2C)), contentAlignment = Alignment.Center) {
        Text(text, color = C.Faint, fontSize = 12.sp)
    }
}

// =====================================================================
// 测试工具
// =====================================================================

@Composable
private fun DebugDialog(
    st: GameState, myId: String, myTurn: Boolean, canEdit: Boolean, soloSpeed: String,
    onClose: () -> Unit, onCash: (Int) -> Unit, onDice: (Int?) -> Unit, onSpeed: (String) -> Unit
) {
    val me = st.player(myId) ?: st.currentPlayer()
    val cashEditable = canEdit && myTurn
    val singleDie = st.settings.diceCount == 1
    val diceOptions = listOf("随机") + (if (singleDie) 1..6 else 2..12).map { "$it" }
    val diceSelected = st.forcedDiceSum?.let { (it - 1).coerceIn(if (singleDie) 0 else 1, if (singleDie) 5 else 11) } ?: 0
    val speeds = listOf("fast", "normal", "slow")
    val speedLabels = listOf("快", "标准", "慢")
    val speedIdx = speeds.indexOf(soloSpeed).coerceAtLeast(1)

    WtmDialog(onDismissRequest = onClose) {
        run {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("测试工具", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text("仅单人试玩可用 · 联机房间会自动关闭这些按钮", color = C.Muted, fontSize = 11.5.sp)
                }
                RoundIconButton(Icons.Rounded.Close, onClick = onClose, size = 36.dp, contentDescription = "关闭")
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(12.dp)) {
                    SectionTitle("资金调整", trailing = "当前 ${me?.name ?: ""} 现金 ${formatFullMoney(me?.cash ?: 0)}")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton("＋¥5000", icon = Icons.Rounded.Savings, modifier = Modifier.weight(1f), enabled = cashEditable, height = 44.dp, fontSize = 13.sp, tint = C.Good,
                            onClick = { onCash(5000) }
                        )
                        GlassButton("－¥5000", modifier = Modifier.weight(1f), enabled = cashEditable && (me?.cash ?: 0) > 0 && st.phase == "awaitingRoll", height = 44.dp, fontSize = 13.sp, tint = C.Bad,
                            onClick = { onCash(-5000) }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(if (cashEditable) "加款 / 扣款只对当前回合玩家生效。" else "只能在你自己的回合、掷骰前调整资金。", color = C.Faint, fontSize = 11.sp, lineHeight = 15.sp)
                }

                Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(12.dp)) {
                    SectionTitle("固定下一次骰子点数和", trailing = if (st.forcedDiceSum != null) "已固定为 ${st.forcedDiceSum}" else "当前：随机")
                    Spacer(Modifier.height(8.dp))
                    ChipRow(diceOptions, diceSelected, { idx ->
                        if (canEdit) onDice(if (idx == 0) null else idx + 1)
                    })
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (canEdit) (if (singleDie) "单骰模式：下一次掷骰固定为所选点数（1–6 点），不设双数、不会再掷。" else "下一次掷骰会使用该点数和；偶数会拆成两个相同点数（双数），可以触发再掷一次。")
                        else "只在你自己的掷骰回合、掷骰前可设置，避免被电脑先消耗掉。",
                        color = C.Faint, fontSize = 11.sp, lineHeight = 15.sp
                    )
                }

                Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(12.dp)) {
                    SectionTitle("电脑思考速度")
                    Spacer(Modifier.height(8.dp))
                    ChipRow(speedLabels, speedIdx, { idx -> onSpeed(speeds[idx]) })
                    Spacer(Modifier.height(6.dp))
                    Text("「快」适合快速跑流程查 BUG；切到「慢」可以看清每一步电脑操作。", color = C.Faint, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            GoldButton("关闭", onClick = onClose, modifier = Modifier.fillMaxWidth(), height = 46.dp, fontSize = 14.sp)
        }
    }
}

// =====================================================================
// 对局记录
// =====================================================================

@Composable
private fun LogDialog(st: GameState, map: BoardMap, onClose: () -> Unit) {
    WtmDialog(onDismissRequest = onClose, maxWidth = 480.dp) {
        run {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("对局记录", color = C.Text, fontSize = 21.sp, fontWeight = FontWeight.Black)
                    Text("${map.name} · 第 ${st.round} 回合", color = C.Muted, fontSize = 12.sp)
                }
                RoundIconButton(Icons.Rounded.Close, onClick = onClose, size = 36.dp, contentDescription = "关闭")
            }
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                st.log.takeLast(80).reversed().forEach { log ->
                    LogRow(st, log)
                }
            }
            Spacer(Modifier.height(12.dp))
            GoldButton("关闭", onClick = onClose, modifier = Modifier.fillMaxWidth(), height = 46.dp, fontSize = 14.sp)
        }
    }
}

private fun logToneColor(tone: String): Color = when (tone) {
    "good" -> C.Good
    "bad" -> C.Bad
    "gold" -> C.GoldBright
    "debug" -> C.Info
    else -> C.Muted
}

@Composable
private fun LogRow(st: GameState, log: GameLog) {
    val color = logToneColor(log.tone)
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(top = 5.dp).size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(log.text, color = if (log.tone == "info") C.Muted else C.Text, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LogPanel(st: GameState, map: BoardMap, modifier: Modifier = Modifier) {
    Column(modifier.glass(radius = 20.dp, color = C.Panel).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("对局动态", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            Text(map.name, color = C.Faint, fontSize = 10.5.sp)
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val shown = st.log.takeLast(60).reversed()
            if (shown.isEmpty()) Text("暂无动态", color = C.Faint, fontSize = 12.sp)
            shown.forEach { log -> LogRow(st, log) }
        }
    }
}

// =====================================================================
// 弹窗：卡牌 / 结算 / 离开 / 重连
// =====================================================================

@Composable
private fun CardRevealDialog(reveal: CardReveal, onDraw: () -> Unit, onConfirm: () -> Unit) {
    val isChance = reveal.deck == "chance"
    val accent = if (isChance) Color(0xFF2FA7B6) else Color(0xFF9674E8)
    Dialog(onDismissRequest = {}, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxWidth().safeDrawingPadding().padding(horizontal = 30.dp),
            contentAlignment = Alignment.Center
        ) {
            when (reveal.step) {
                0 -> CardDeckPrompt(reveal, accent, isChance, onDraw)
                1 -> CardShufflePrompt(reveal, accent, isChance)
                else -> CardFaceUp(reveal, accent, isChance, onConfirm)
            }
        }
    }
}

/** 牌背图案：深蓝底 + 金色边框 + 中央徽记，叠成牌堆时层次分明。 */
@Composable
private fun CardBack(accent: Color, modifier: Modifier = Modifier, w: androidx.compose.ui.unit.Dp = 108.dp, h: androidx.compose.ui.unit.Dp = 150.dp, icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Casino) {
    Box(
        modifier.size(width = w, height = h).clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF10284A))
            .border(2.dp, accent, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 8f
            drawRoundRect(
                Color(0x55FFFFFF), topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(11f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4f)
            )
            // 菱形暗纹
            val cx = size.width / 2f; val cy = size.height / 2f
            val d = size.width * 0.36f
            drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(cx, cy - d); lineTo(cx + d * 0.82f, cy); lineTo(cx, cy + d); lineTo(cx - d * 0.82f, cy); close()
            }, accent.copy(alpha = 0.20f))
            drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(cx, cy - d); lineTo(cx + d * 0.82f, cy); lineTo(cx, cy + d); lineTo(cx - d * 0.82f, cy); close()
            }, accent.copy(alpha = 0.85f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
            // 四角小菱形
            for (sx in listOf(16f, size.width - 16f)) for (sy in listOf(16f, size.height - 16f)) {
                drawPath(androidx.compose.ui.graphics.Path().apply {
                    moveTo(sx, sy - 5f); lineTo(sx + 4f, sy); lineTo(sx, sy + 5f); lineTo(sx - 4f, sy); close()
                }, accent.copy(alpha = 0.8f))
            }
            drawCircle(accent.copy(alpha = 0.26f), radius = size.width * 0.21f, center = Offset(cx, cy))
            drawCircle(accent, radius = size.width * 0.21f, center = Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8f))
        }
        Icon(icon, null, tint = Color(0xFFEAF3FF), modifier = Modifier.size(40.dp))
    }
}

@Composable
private fun CardDeckPrompt(reveal: CardReveal, accent: Color, isChance: Boolean, onDraw: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "deck")
    val pulse by inf.animateFloat(0.94f, 1.07f, infiniteRepeatable(tween(720, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val bob by inf.animateFloat(-5f, 5f, infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    val glow by inf.animateFloat(0.25f, 0.75f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glow")
    Column(
        Modifier.fillMaxWidth().widthIn(max = 340.dp).clip(RoundedCornerShape(28.dp))
            .background(Color(0xF50F1A33)).border(1.6.dp, accent, RoundedCornerShape(28.dp))
            .clickable { onDraw() }.padding(horizontal = 22.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(if (isChance) "机 会" else "命 运", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
        Spacer(Modifier.height(4.dp))
        Text("轮到你抽牌", color = C.Text, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.height(190.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.graphicsLayer { rotationZ = -11f; translationX = -62f; translationY = 12f; alpha = 0.85f }) {
                CardBack(accent, w = 100.dp, h = 140.dp)
            }
            Box(Modifier.graphicsLayer { rotationZ = 10f; translationX = 62f; translationY = 10f; alpha = 0.85f }) {
                CardBack(accent, w = 100.dp, h = 140.dp)
            }
            // 中间最上面的牌堆：呼吸放大 + 上下浮动 + 外发光
            Box(
                Modifier
                    .graphicsLayer { scaleX = pulse; scaleY = pulse; translationY = bob }
                    .clip(RoundedCornerShape(18.dp))
                    .background(accent.copy(alpha = glow * 0.5f))
                    .padding(4.dp)
            ) {
                CardBack(accent, w = 108.dp, h = 150.dp, icon = if (isChance) Icons.Rounded.Casino else Icons.Rounded.Attractions)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(C.Gold).padding(horizontal = 18.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Casino, null, tint = Color(0xFF151B2D), modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("点击牌堆 · 亲手抽一张", color = Color(0xFF151B2D), fontSize = 14.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(7.dp))
        Text("每次抽牌后牌堆都会重新洗牌，谁也不知道下一张是什么", color = C.Muted, fontSize = 11.sp, textAlign = TextAlign.Center, lineHeight = 15.sp)
    }
}

@Composable
private fun CardShufflePrompt(reveal: CardReveal, accent: Color, isChance: Boolean) {
    val inf = rememberInfiniteTransition(label = "shuffle")
    val phase by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "phase")
    val leftRotation by animateFloatAsState(if (phase < 0.5f) -16f else 14f, tween(180), label = "lr")
    val rightRotation by animateFloatAsState(if (phase < 0.5f) 15f else -14f, tween(180), label = "rr")
    val leftX by animateFloatAsState(if (phase < 0.5f) -58f else 24f, tween(220), label = "lx")
    val rightX by animateFloatAsState(if (phase < 0.5f) 58f else -24f, tween(220), label = "rx")
    val midLift by animateFloatAsState(if (phase in 0.35f..0.65f) -22f else 0f, tween(160), label = "ml")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(190.dp).width(240.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.graphicsLayer { translationX = leftX; translationY = 8f; rotationZ = leftRotation }) {
                CardBack(accent, w = 100.dp, h = 140.dp, icon = if (isChance) Icons.Rounded.Casino else Icons.Rounded.Attractions)
            }
            Box(Modifier.graphicsLayer { translationX = rightX; translationY = 8f; rotationZ = rightRotation }) {
                CardBack(accent, w = 100.dp, h = 140.dp, icon = if (isChance) Icons.Rounded.Casino else Icons.Rounded.Attractions)
            }
            Box(Modifier.graphicsLayer { translationY = midLift }) {
                CardBack(accent, w = 108.dp, h = 150.dp, icon = Icons.Rounded.Casino)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xF20C162E)).border(1.2.dp, accent, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = accent, strokeWidth = 2.2.dp, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isChance) "正在洗牌 · 抽取机会卡…" else "正在洗牌 · 抽取命运卡…", color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CardFaceUp(reveal: CardReveal, accent: Color, isChance: Boolean, onConfirm: () -> Unit) {
    val density = LocalDensity.current
    var shown by remember(reveal.nonce) { mutableStateOf(false) }
    LaunchedEffect(reveal.nonce) { shown = true }
    val rot by animateFloatAsState(if (shown) 0f else -88f, tween(420, easing = FastOutSlowInEasing), label = "cardFlip")
    val scale by animateFloatAsState(if (shown) 1f else 0.80f, tween(280), label = "cardScale")
    Column(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 330.dp)
            .graphicsLayer {
                rotationY = rot
                scaleX = scale
                scaleY = scale
                cameraDistance = 14f * density.density
            }
            .glass(radius = 26.dp, color = Color(0xFB0F1A33), borderColor = accent, borderWidth = 1.6.dp)
            .padding(horizontal = 20.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (isChance) "机 会" else "命 运",
            color = accent, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f)).border(2.dp, accent, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(iconForCard(reveal.icon), null, tint = accent, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(reveal.title, color = C.Text, fontSize = 23.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, lineHeight = 30.sp)
        Spacer(Modifier.height(8.dp))
        Text(reveal.text, color = C.Muted, fontSize = 14.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        Pill(if (isChance) "机会卡" else "命运卡", C.Chip, C.GoldBright, 11.sp)
        if (reveal.human) {
            Spacer(Modifier.height(16.dp))
            // 翻牌后必须由玩家亲自确认，才会继续播放结算动画（加钱 / 扣钱 / 移动等）
            val pulse by rememberInfiniteTransition(label = "confirmPulse").animateFloat(
                0.18f, 0.8f, infiniteRepeatable(tween(820), RepeatMode.Reverse), label = "confirmGlow"
            )
            Box(Modifier.fillMaxWidth()) {
                GoldButton(
                    text = "确认并继续", icon = Icons.Rounded.Check,
                    modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 15.sp,
                    onClick = onConfirm
                )
                Box(
                    Modifier.matchParentSize().clip(RoundedCornerShape(16.dp))
                        .border(2.dp, C.GoldBright.copy(alpha = pulse), RoundedCornerShape(16.dp))
                )
            }
            Spacer(Modifier.height(7.dp))
            Text("点击确认后立刻结算这张卡牌", color = C.Faint, fontSize = 11.sp, textAlign = TextAlign.Center)
        } else {
            Spacer(Modifier.height(7.dp))
            Text("其他玩家抽牌 · 即将自动继续", color = C.Faint, fontSize = 11.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun GameOverDialog(
    vm: MainViewModel, st: GameState, map: BoardMap,
    onViewBoard: () -> Unit, onHome: () -> Unit
) {
    val winner = st.player(st.winnerId) ?: st.players.maxByOrNull { Engine.netWorth(st, it) }
    val order = st.ranking.mapNotNull { id -> st.players.firstOrNull { it.id == id } }.ifEmpty {
        st.players.sortedByDescending { Engine.netWorth(st, it) }
    }
    WtmDialog(onDismissRequest = onViewBoard, maxWidth = 480.dp) {
        run {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(60.dp).clip(CircleShape).background(C.Gold),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Attractions, null, tint = Color(0xFF16203A), modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.height(10.dp))
                Text("对局结束", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Spacer(Modifier.height(2.dp))
                Text("${winner?.name ?: "旅行者"} 获胜！", color = C.Text, fontSize = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                if (winner != null && winner.id == vm.myId) {
                    Spacer(Modifier.height(4.dp))
                    Pill("你赢得了这局环球之旅", C.Chip, C.GoldBright, 11.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${map.name} · 第 ${st.round} 回合 · 按总资产排名",
                    color = C.Muted, fontSize = 11.5.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                order.forEachIndexed { idx, p ->
                    val isWinner = p.id == winner?.id
                    Row(
                        Modifier.fillMaxWidth()
                            .glass(
                                radius = 14.dp,
                                color = if (isWinner) Color(0xF2263350) else if (p.bankrupt) Color(0x66121A2E) else Color(0xCC15213F),
                                borderColor = if (isWinner) C.Gold else C.Border,
                                borderWidth = if (isWinner) 1.4.dp else 1.dp
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            when (idx + 1) {
                                1 -> "冠"
                                2 -> "亚"
                                3 -> "季"
                                else -> "${idx + 1}"
                            },
                            color = when (idx + 1) {
                                1 -> C.GoldBright
                                2 -> Color(0xFFC8D3EA)
                                3 -> Color(0xFFD79B6A)
                                else -> C.Faint
                            },
                            fontSize = if (idx < 3) 15.sp else 12.sp,
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(30.dp)
                        )
                        Avatar(p.colorIndex, p.isAI, size = 30.dp, dim = p.bankrupt)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, color = if (p.bankrupt) C.Faint else C.Text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                if (p.id == vm.myId) Text(" · 我", color = C.Info, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                if (p.isAI) Text(" · 电脑", color = C.Faint, fontSize = 10.5.sp)
                            }
                            Text(
                                if (p.bankrupt) "已破产" else "${st.owned.count { it.owner == p.id }} 座城市 · 现金 ${formatMoney(p.cash)}",
                                color = C.Muted, fontSize = 10.5.sp
                            )
                        }
                        Text(
                            if (p.bankrupt) "—" else formatFullMoney(Engine.netWorth(st, p)),
                            color = if (p.bankrupt) C.Faint else if (isWinner) C.GoldBright else C.Text,
                            fontSize = 13.5.sp, fontWeight = FontWeight.Black
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("看看棋盘", onClick = onViewBoard, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14.sp)
                GoldButton("返回主页", onClick = onHome, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun LeaveDialog(vm: MainViewModel, onCancel: () -> Unit, onConfirm: () -> Unit) {
    WtmDialog(onDismissRequest = onCancel, maxWidth = 400.dp) {
        run {
            Text("要离开这局游戏吗？", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    vm.isSolo -> "单人试玩的当前进度不会保存，离开后会直接回到主页。"
                    vm.isHost -> "你是房主，离开会关闭房间并断开所有其他玩家。"
                    else -> "离开后你的回合会由电脑托管；如果房间还在，同一台设备可以重新加入接管原来的座位。"
                },
                color = C.Muted, fontSize = 13.sp, lineHeight = 19.sp
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GoldButton("继续游戏", onClick = onCancel, modifier = Modifier.weight(1.2f), height = 48.dp, fontSize = 14.sp)
                GlassButton("确认离开", onClick = onConfirm, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14.sp, tint = C.Bad, bg = Color(0xFF3A2233))
            }
        }
    }
}

@Composable
private fun ReconnectDialog(reason: String, onReconnect: () -> Unit, onHome: () -> Unit) {
    WtmDialog(onDismissRequest = {}, maxWidth = 400.dp) {
        run {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0x33FF6B7A)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Refresh, null, tint = C.Bad, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("与房主的连接断开了", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    Text("对局还在进行中，你的座位会由电脑暂时代管", color = C.Muted, fontSize = 11.5.sp, lineHeight = 15.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(reason.ifBlank { "网络可能切换或房主设备暂时无响应。" }, color = C.Muted, fontSize = 12.5.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(6.dp))
            Text("确认手机和房主仍然在同一个 Wi-Fi 下，然后点「重新连接」。", color = C.Faint, fontSize = 11.5.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("返回主页", onClick = onHome, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14.sp)
                GoldButton("重新连接", icon = Icons.Rounded.Refresh, onClick = onReconnect, modifier = Modifier.weight(1.2f), height = 48.dp, fontSize = 14.sp)
            }
        }
    }
}

// =====================================================================
// v1.4.0 新功能弹窗：拍卖 / 求购 / 欠款筹钱 / 申请破产
// =====================================================================

@Composable
private fun PriceStepper(
    value: Int, min: Int, max: Int, step: Int, label: String,
    onChange: (Int) -> Unit, modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassButton(
            "−", onClick = { onChange((value - step).coerceAtLeast(min)) },
            modifier = Modifier.width(58.dp), height = 48.dp, fontSize = 20.sp, enabled = value > min
        )
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = C.Muted, fontSize = 10.sp)
            Text(formatFullMoney(value), color = C.GoldBright, fontSize = 21.sp, fontWeight = FontWeight.Black)
            Text("每次 ±${formatFullMoney(step)} · 范围 ${formatFullMoney(min)} – ${formatFullMoney(max)}", color = C.Faint, fontSize = 9.5.sp)
        }
        GlassButton(
            "+", onClick = { onChange((value + step).coerceAtMost(max)) },
            modifier = Modifier.width(58.dp), height = 48.dp, fontSize = 20.sp, enabled = value < max
        )
    }
}

@Composable
private fun AuctionDialog(st: GameState, map: BoardMap, myId: String, busy: Boolean, onBid: () -> Unit, onPass: () -> Unit) {
    val a = st.auction ?: return
    val tile = map.tile(a.tile)
    val seller = st.player(a.sellerId)
    val highBidder = st.player(a.highBidder)
    val bidder = st.player(a.currentBidderId())
    val me = st.player(myId)
    val myBidTurn = a.currentBidderId() == myId
    val next = a.nextBid()
    WtmDialog(onDismissRequest = {}) {
        Text("地产拍卖 · 进行中", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(tile.name, color = C.Text, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Text("卖家：${seller?.name ?: "—"} · 起拍价 ${formatFullMoney(a.startPrice)} · 每次加价 ${formatFullMoney(a.step)}", color = C.Muted, fontSize = 11.5.sp)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatBox("当前最高价", if (a.highBidder == null) "暂无" else formatFullMoney(a.highBid), C.GoldBright, Modifier.weight(1f))
                StatBox("最高出价人", highBidder?.name ?: "—", if (highBidder?.id == myId) C.Good else C.Text, Modifier.weight(1f))
                StatBox("你的现金", formatFullMoney(me?.cash ?: 0), C.Text, Modifier.weight(1f))
            }
            Spacer(Modifier.height(9.dp))
            Text(
                "出价顺序：${a.order.mapNotNull { st.player(it)?.name }.joinToString(" → ")}" +
                    (if (a.passed.isNotEmpty()) "（已放弃：${a.passed.mapNotNull { st.player(it)?.name }.joinToString("、")}）" else ""),
                color = C.Muted, fontSize = 11.sp, lineHeight = 15.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        if (myBidTurn) {
            Text("轮到 ${bidder?.name ?: "你"} 出价", color = C.GoldBright, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("放弃竞拍", onClick = onPass, enabled = !busy, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 13.5.sp, tint = C.Muted)
                GoldButton("出价 ${formatFullMoney(next)}", onClick = onBid, enabled = !busy && (me?.cash ?: 0) >= next, modifier = Modifier.weight(1.35f), height = 48.dp, fontSize = 14.sp)
            }
            if ((me?.cash ?: 0) < next) {
                Spacer(Modifier.height(6.dp))
                Text("现金不足，无法加价到 ${formatFullMoney(next)}，只能放弃。", color = C.Bad, fontSize = 11.5.sp)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = C.Gold, strokeWidth = 2.4.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("等待 ${bidder?.name ?: "对方"} 出价（下一口 ${formatFullMoney(next)}）…", color = C.Text, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(9.dp))
        Text("拍卖期间全局暂停：不能掷骰、建房或交易，直到本次拍卖结束。无其他人出价则流拍归原主。", color = C.Faint, fontSize = 10.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SaleProposeDialog(
    st: GameState, map: BoardMap, tileIdx: Int, myId: String,
    onCancel: () -> Unit, onConfirm: (String, Int) -> Unit
) {
    val tile = map.tile(tileIdx)
    val houses = st.owned.getOrNull(tileIdx)?.houses ?: 0
    val group = map.group(tile.groupId)
    val houseCost = group?.houseCost ?: 0
    val candidates = st.players.filter { it.id != myId && !it.bankrupt }
    var buyerId by remember(tileIdx) { mutableStateOf(candidates.firstOrNull()?.id) }
    val buyer = st.player(buyerId)
    val def = remember(tileIdx) { runCatching { Engine.defaultTradePrice(st, tileIdx) }.getOrDefault(tile.price) }
    val step = remember(tileIdx) { ((tile.price / 10) / 10 * 10).coerceAtLeast(10) }
    val maxInput = 9_999_999
    var price by remember(tileIdx) { mutableIntStateOf(def.coerceAtLeast(step)) }
    val refund = houses * (houseCost / 2)
    fun debtOffsetFor(pl: Player): Int {
        val d = st.pendingDebt
        return if (st.phase == "awaitingDebt" && d != null && d.debtorId == myId && d.kind == "player" && d.payeeId == pl.id) d.amount else 0
    }
    val split = if (buyer != null) Engine.saleBreakdown(st, myId, buyer.id, price) else SaleBreakdown(price, 0, price, 0, false)
    val buyerOffsets = if (buyer != null) debtOffsetFor(buyer) else 0
    val maxAffordable = (buyer?.cash ?: 0) + buyerOffsets
    val canAfford = buyer != null && split.cash <= buyer.cash
    val sellEnabled = buyer != null && price >= step && canAfford
    val errHint: String? = when {
        buyer == null -> null
        price < step -> "要价最低 ${formatFullMoney(step)}"
        !canAfford -> if (buyerOffsets > 0) "买家最多可出 ${formatFullMoney(maxAffordable)}（现金 ${formatFullMoney(buyer.cash)} + 可抵扣欠款 ${formatFullMoney(buyerOffsets)}），请降价或换人" else "买家现金 ${formatFullMoney(buyer.cash)}，付不起 ${formatFullMoney(price)}，请降价或换人"
        else -> null
    }

    WtmDialog(onDismissRequest = onCancel) {
        Text("向其他玩家出售地产", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(tile.name, color = C.Text, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Text(
            "地价 ${formatFullMoney(tile.price)} · 建筑 $houses 层 · 参考价 ${formatFullMoney(def)}（地价 + 造价×层数×50%）",
            color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        Text("卖给谁（点选买家）", color = C.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        if (candidates.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().glass(radius = 14.dp, color = C.Panel2).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("没有其他可交易的玩家，只能卖给银行或拆楼凑钱。", color = C.Bad, fontSize = 12.sp)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                candidates.forEach { pl ->
                    val sel = pl.id == buyerId
                    val offset = debtOffsetFor(pl)
                    val cap = pl.cash + offset
                    val afford = price <= cap
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (sel) Color(0x332F7BFF) else C.Panel2)
                            .border(1.dp, if (sel) C.Info else C.Border, RoundedCornerShape(12.dp))
                            .clickable { buyerId = pl.id }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(pl.colorIndex, pl.isAI, size = 24.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                pl.name + if (pl.isAI) " · 电脑" else "",
                                color = C.Text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            if (offset > 0) {
                                Text(
                                    "现金 ${formatFullMoney(pl.cash)} + 可抵扣欠款 ${formatFullMoney(offset)} = 最多可出 ${formatFullMoney(cap)}",
                                    color = C.Info, fontSize = 10.sp, lineHeight = 14.sp
                                )
                            }
                        }
                        if (offset <= 0) {
                            Text(
                                if (afford) "现金 ${formatFullMoney(pl.cash)}" else "现金不足 ${formatFullMoney(pl.cash)}",
                                color = if (afford) C.Muted else C.Bad, fontSize = 11.sp
                            )
                        } else if (!afford) {
                            Text("最多可出 ${formatFullMoney(cap)}", color = C.Bad, fontSize = 10.5.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            // 金额可直接手动输入任意整数，也可用两侧 ± 微调
            IntInput(
                value = price, onChange = { price = it },
                min = 1, max = maxInput, step = step,
                prefix = "¥", contentDescription = "你的要价",
                hint = "可直接输入任意整数，或点两侧 ± 调整（每次 ±${formatFullMoney(step)}）"
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(
                    "参考价 ${formatFullMoney(def)}", C.Muted, enabled = true, modifier = Modifier.weight(1f),
                    onClick = { price = def.coerceAtLeast(step) }
                )
                if (buyer != null) {
                    SmallAction(
                        "买家最多可出 ${formatFullMoney(maxAffordable)}", C.GoldBright,
                        enabled = maxAffordable >= step, modifier = Modifier.weight(1.25f),
                        onClick = { price = maxAffordable }
                    )
                }
            }
            Spacer(Modifier.height(9.dp))
            if (split.offset > 0) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0x33152A4A))
                        .border(1.dp, C.Info.copy(alpha = 0.45f), RoundedCornerShape(13.dp)).padding(10.dp)
                ) {
                    Text("成交价优先抵扣欠款", color = C.Info, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        StatBox("成交价", formatFullMoney(price), C.Text, Modifier.weight(1f))
                        StatBox("抵扣欠款", formatFullMoney(split.offset), C.Info, Modifier.weight(1f))
                        StatBox("买家现金", formatFullMoney(split.cash), if (canAfford) C.Good else C.Bad, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "先抵扣 ${buyer?.name ?: "买家"} 的欠款 ${formatFullMoney(split.offset)}，剩余 ${formatFullMoney(split.cash)} 由买家现金支付；成交后你还欠 ${buyer?.name ?: "买家"} ${formatFullMoney(split.remainingDebt)}。",
                        color = C.Muted, fontSize = 11.sp, lineHeight = 15.sp
                    )
                }
            }
            if (errHint != null) {
                Spacer(Modifier.height(6.dp))
                Text(errHint, color = C.Bad, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
            } else {
                Spacer(Modifier.height(6.dp))
                Text(
                    "对方同意后成交：买家付现金 ${formatFullMoney(split.cash)} 给你" +
                        (if (split.offset > 0) "，并抵扣欠款 ${formatFullMoney(split.offset)}" else "") +
                        "；该地先自动拆完 $houses 层建筑（按造价 50% 返给你 ${formatFullMoney(refund)}），再作为净地过户。拒绝或 60 秒未回应则作罢。",
                    color = C.Faint, fontSize = 11.sp, lineHeight = 15.sp
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("取消", onClick = onCancel, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14.sp, tint = C.Muted)
            GoldButton(
                if (split.offset > 0) "出售 · 现金 ${formatFullMoney(split.cash)} + 抵扣 ${formatFullMoney(split.offset)}" else "出售 · 要价 ${formatFullMoney(price)}",
                onClick = { buyerId?.let { onConfirm(it, price) } },
                enabled = sellEnabled,
                modifier = Modifier.weight(1.5f), height = 48.dp, fontSize = 12.5.sp
            )
        }
    }
}

@Composable
private fun TradeOfferDialog(
    st: GameState, map: BoardMap, myId: String, busy: Boolean,
    onAccept: () -> Unit, onReject: () -> Unit, onTimeout: () -> Unit
) {
    val offer = st.pendingTrade ?: return
    val bySeller = offer.bySeller
    val tile = map.tile(offer.tile)
    val buyer = st.player(offer.fromId)
    val seller = st.player(offer.toId)
    val houses = st.owned.getOrNull(offer.tile)?.houses ?: 0
    val group = map.group(tile.groupId)
    val refund = houses * ((group?.houseCost ?: 0) / 2)
    val split = if (bySeller && buyer != null && seller != null) Engine.saleBreakdown(st, seller.id, buyer.id, offer.price)
    else SaleBreakdown(offer.price, 0, offer.price, 0, false)
    val buyerCanPay = buyer != null && buyer.cash >= split.cash
    var left by remember(offer) { mutableIntStateOf(60) }
    LaunchedEffect(offer) {
        while (left > 0) { delay(1000); left -= 1 }
        if (left <= 0) onTimeout()
    }
    WtmDialog(onDismissRequest = {}) {
        Text(if (bySeller) "收到出售请求" else "收到求购请求", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(tile.name, color = C.Text, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(13.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bySeller) {
                    StatBox("卖家", seller?.name ?: "—", C.Text, Modifier.weight(1f))
                    StatBox("要价", formatFullMoney(offer.price), C.GoldBright, Modifier.weight(1f))
                    StatBox("默认参考价", formatFullMoney(Engine.defaultTradePrice(st, offer.tile)), C.Muted, Modifier.weight(1f))
                } else {
                    StatBox("买家", buyer?.name ?: "—", C.Text, Modifier.weight(1f))
                    StatBox("出价", formatFullMoney(offer.price), C.GoldBright, Modifier.weight(1f))
                    StatBox("默认参考价", formatFullMoney(Engine.defaultTradePrice(st, offer.tile)), C.Muted, Modifier.weight(1f))
                }
            }
            if (split.offset > 0) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    StatBox("抵扣欠款", formatFullMoney(split.offset), C.Info, Modifier.weight(1f))
                    StatBox("现金支付", formatFullMoney(split.cash), if (buyerCanPay) C.Good else C.Bad, Modifier.weight(1f))
                    StatBox("成交后欠款", formatFullMoney(split.remainingDebt), C.Text, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(9.dp))
            Text(
                when {
                    bySeller && split.offset > 0 -> "成交价 ${formatFullMoney(offer.price)} 优先抵扣 ${seller?.name ?: "卖家"} 欠你的 ${formatFullMoney(split.offset)}，剩余 ${formatFullMoney(split.cash)} 由你现金支付（现有 ${formatFullMoney(buyer?.cash ?: 0)}）。" +
                        (if (houses > 0) "该地先自动拆完 $houses 层建筑（按造价 50% 返还卖家 ${formatFullMoney(refund)}），再作为净地过户给你。" else "成交后地产立即过户为净地归你。")
                    bySeller && houses > 0 -> "同意后：你支付 ${formatFullMoney(offer.price)} 给 ${seller?.name ?: "卖家"}；该地先自动拆完 $houses 层建筑（按造价 50% 返还卖家 ${formatFullMoney(refund)}），再作为净地过户给你。"
                    bySeller -> "同意后：你支付 ${formatFullMoney(offer.price)} 给 ${seller?.name ?: "卖家"}，地产立即过户为净地归你。"
                    houses > 0 -> "同意后：先自动拆完该地 $houses 层建筑（按造价 50% 返给你 ${formatFullMoney(refund)}），再完成交易，地产变为净地归买家。"
                    else -> "同意后：买家立即支付 ${formatFullMoney(offer.price)} 给你，地产过户为净地。"
                },
                color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp
            )
            if (bySeller && !buyerCanPay) {
                Spacer(Modifier.height(6.dp))
                Text("你的现金不足，无法支付这笔交易的现金部分，只能拒绝。", color = C.Bad, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("剩余 ${left} 秒未回应视为拒绝", color = if (left <= 10) C.Bad else C.Faint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("拒绝", onClick = onReject, enabled = !busy, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14.sp, tint = C.Muted)
            GoldButton(
                when {
                    !bySeller -> "接受 · 收 ${formatFullMoney(offer.price)}"
                    split.offset > 0 -> "接受 · 现金 ${formatFullMoney(split.cash)} + 抵扣 ${formatFullMoney(split.offset)}"
                    else -> "接受 · 付 ${formatFullMoney(offer.price)}"
                },
                onClick = onAccept, enabled = !busy && (!bySeller || buyerCanPay), modifier = Modifier.weight(1.45f), height = 48.dp, fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun TradeProposeDialog(
    st: GameState, map: BoardMap, tileIdx: Int, myCash: Int,
    onCancel: () -> Unit, onConfirm: (Int) -> Unit
) {
    val tile = map.tile(tileIdx)
    val owner = st.player(st.owned.getOrNull(tileIdx)?.owner)
    val def = remember(tileIdx) { Engine.defaultTradePrice(st, tileIdx) }
    val step = remember(tileIdx) { ((tile.price / 10) / 10 * 10).coerceAtLeast(10) }
    val maxPrice = maxOf(step, myCash)
    var price by remember(tileIdx) { mutableIntStateOf(def.coerceIn(step, maxPrice)) }
    WtmDialog(onDismissRequest = onCancel) {
        Text("向 ${owner?.name ?: "TA"} 求购", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(tile.name, color = C.Text, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Text("地价 ${formatFullMoney(tile.price)} · 默认参考价（地价 + 造价×层数×50%）${formatFullMoney(def)} · 你的现金 ${formatFullMoney(myCash)}", color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(10.dp))
        PriceStepper(price, step, maxPrice, step, "你的出价", { price = it })
        Spacer(Modifier.height(8.dp))
        Text("对方同意后才会成交：先自动拆完该地所有建筑（按造价 50% 返给卖家），再付款过户为净地。同意前不会扣钱。", color = C.Faint, fontSize = 11.sp, lineHeight = 15.sp)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("取消", onClick = onCancel, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14.sp, tint = C.Muted)
            GoldButton("发送求购 ${formatFullMoney(price)}", onClick = { onConfirm(price) }, enabled = price in step..myCash, modifier = Modifier.weight(1.4f), height = 48.dp, fontSize = 14.sp)
        }
    }
}

@Composable
private fun AuctionStartDialog(
    st: GameState, map: BoardMap, tileIdx: Int,
    onCancel: () -> Unit, onConfirm: (Int) -> Unit
) {
    val tile = map.tile(tileIdx)
    val houses = st.owned.getOrNull(tileIdx)?.houses ?: 0
    val group = map.group(tile.groupId)
    val refund = houses * ((group?.houseCost ?: 0) / 2)
    val step = remember(tileIdx) { Engine.auctionStepFor(st, tileIdx) }
    val minPrice = step
    val maxPrice = tile.price * 3
    var price by remember(tileIdx) { mutableIntStateOf(((tile.price / 2) / step * step).coerceIn(minPrice, maxPrice)) }
    WtmDialog(onDismissRequest = onCancel) {
        Text("拍卖地产 · 自定起拍价", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(tile.name, color = C.Text, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Text("地价 ${formatFullMoney(tile.price)} · 加价步长 ${formatFullMoney(step)}（地价 10%）", color = C.Muted, fontSize = 11.5.sp)
        Spacer(Modifier.height(10.dp))
        PriceStepper(price, minPrice, maxPrice, step, "起拍价（范围 地价10% – 地价×3）", { price = it })
        Spacer(Modifier.height(9.dp))
        Text(
            if (houses > 0) "该地现有 $houses 层建筑：开始拍卖前会按造价 50% 自动拆完，返还你 ${formatFullMoney(refund)}，拍卖的是净地。"
            else "该地已是净地，可直接上拍。其他未破产玩家按座次轮流加价/放弃，一轮无人加价则最高出价者成交；无人出价则流拍归原主。",
            color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("取消", onClick = onCancel, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14.sp, tint = C.Muted)
            GoldButton("以 ${formatFullMoney(price)} 起拍", onClick = { onConfirm(price) }, modifier = Modifier.weight(1.4f), height = 48.dp, fontSize = 14.sp)
        }
    }
}

@Composable
private fun OrderRollDialog(
    st: GameState, map: BoardMap, myId: String, isHost: Boolean, busy: Boolean,
    onRoll: () -> Unit, onStart: () -> Unit
) {
    val finished = st.orderRollFinished
    val block = st.orderRollBlocks.firstOrNull() ?: emptyList()
    val pending = st.orderRollPending
    val rolls = st.orderRollRolls
    val finalDice = st.orderRollDice
    val myTurnToRoll = !finished && pending.firstOrNull() == myId
    val single = st.settings.diceCount == 1
    fun diceText(d: List<Int>): String = if (d.size <= 1) "${d.getOrElse(0) { 1 }} 点" else "${d[0]} + ${d[1]} = ${d.sum()} 点"

    WtmDialog(onDismissRequest = {}, maxWidth = 500.dp) {
        Text("开局 · 定出手顺序", color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(if (finished) "出手顺序已确定" else "摇骰子定先后", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                finished -> "点数大者先手、小者后手；同点已通过加赛排出。点「开始对局」后由第 1 手掷骰子开走。"
                st.orderRollRound > 1 -> "第 ${st.orderRollRound - 1} 轮加赛：刚才点数相同的玩家再各摇一次，点数大者排前。"
                else -> "每人自己摇一次${if (single) " 1 颗骰子" else " 2 颗骰子"}，点数大者先手、小者后手；点数相同的人进入加赛。这一摇不移动、不触发双数再掷。"
            },
            color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.fillMaxWidth().glass(radius = 16.dp, color = C.Panel2).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (finished) {
                st.orderRollOrder.forEachIndexed { i, id ->
                    val pl = st.player(id) ?: return@forEachIndexed
                    val d = finalDice[id] ?: emptyList()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(26.dp).clip(CircleShape)
                                .background(if (i == 0) C.GoldBright else C.Chip),
                            contentAlignment = Alignment.Center
                        ) { Text("${i + 1}", color = if (i == 0) Color(0xFF1B2238) else C.GoldBright, fontSize = 13.sp, fontWeight = FontWeight.Black) }
                        Spacer(Modifier.width(8.dp))
                        Avatar(pl.colorIndex, pl.isAI, size = 26.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pl.name + if (pl.id == myId) "（我）" else "", color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (i == 0) Text("先手 · 第 1 个掷骰子", color = C.GoldBright, fontSize = 10.sp)
                        }
                        Text(if (d.isEmpty()) "—" else diceText(d), color = if (i == 0) C.GoldBright else C.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                val list = if (block.isNotEmpty()) block else st.players.map { it.id }
                list.forEach { id ->
                    val pl = st.player(id) ?: return@forEach
                    val rolled = rolls[id]
                    val isNext = pending.firstOrNull() == id
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(pl.colorIndex, pl.isAI, size = 26.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(pl.name + if (pl.id == myId) "（我）" else "", color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        when {
                            rolled != null -> Text(diceText(rolled), color = C.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            isNext && pl.isAI -> Text("电脑思考中…", color = C.Muted, fontSize = 11.sp)
                            isNext -> Text(if (pl.id == myId) "轮到你摇" else "正在摇…", color = C.Info, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            else -> Text("等待", color = C.Faint, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            finished && isHost -> GoldButton(
                "开始对局", icon = Icons.Rounded.Check, onClick = onStart, enabled = !busy,
                modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 15.sp
            )
            finished -> GoldButton(
                "等待房主开始对局…", onClick = {}, enabled = false,
                modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 14.sp
            )
            myTurnToRoll -> GoldButton(
                "摇骰子 · 定顺序", icon = Icons.Rounded.Casino, onClick = onRoll, enabled = !busy,
                modifier = Modifier.fillMaxWidth(), height = 50.dp, fontSize = 15.sp
            )
            else -> {
                val waitName = pending.firstOrNull()?.let { st.player(it)?.name } ?: "…"
                GoldButton(
                    "等待 $waitName 摇骰子…", onClick = {}, enabled = false,
                    modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
private fun DebtDialog(
    st: GameState, map: BoardMap, myId: String, debt: DebtInfo, busy: Boolean,
    left: Int, waitingTrade: Boolean, canSellToOther: Boolean,
    onAction: (GameAction, String) -> Unit,
    onAuction: (Int) -> Unit, onSellToPlayer: (Int) -> Unit
) {
    val debtor = st.player(debt.debtorId)
    val isDebtor = debt.debtorId == myId
    val need = (debt.amount - (debtor?.cash ?: 0)).coerceAtLeast(0)
    // 滚动状态提升到弹窗顶层：本弹窗只随外部状态重组，拆楼后滚动位置保持不变，直到手动关闭
    val debtScroll = rememberScrollState()

    if (!isDebtor) {
        WtmDialog(onDismissRequest = {}) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = C.Gold, strokeWidth = 2.4.dp, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${debtor?.name ?: "对方"} 正在筹钱…", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("需支付 ${formatFullMoney(debt.amount)} · ${debt.reason}（现有 ${formatFullMoney(debtor?.cash ?: 0)}）", color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (waitingTrade) "对方正在等你回应出售请求（倒计时已暂停）。"
                else "对方正在拆楼 / 卖地，或发起拍卖、向你出售地产来凑钱；拍卖与等待回应期间倒计时暂停，60 秒未凑齐将由系统自动变现，仍不足则破产。",
                color = C.Faint, fontSize = 11.sp, lineHeight = 15.sp
            )
        }
        return
    }

    val mine = st.owned.mapIndexedNotNull { idx, o -> if (o.owner == myId) idx to o else null }
    val lockActions = busy || waitingTrade
    WtmDialog(onDismissRequest = {}, maxWidth = 500.dp) {
        Text("资金不足 · 请筹钱", color = C.Bad, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text("需支付 ${formatFullMoney(debt.amount)}", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Text("收款方：${debt.payeeName} · 原因：${debt.reason}", color = C.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox("现有现金", formatFullMoney(debtor?.cash ?: 0), C.Text, Modifier.weight(1f))
            StatBox("还差", formatFullMoney(need), if (need > 0) C.Bad else C.Good, Modifier.weight(1f))
            StatBox("倒计时", if (waitingTrade) "已暂停" else "${left} 秒", if (waitingTrade) C.Info else if (left <= 10) C.Bad else C.GoldBright, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (waitingTrade) "已向其他玩家发起出售，等待对方回应（倒计时暂停）。对方同意后自动拆楼返还 50% 造价并过户，货款入账；向债主售地时成交价优先抵扣欠款，剩余才由现金支付。现金够还债会立刻结清，拒绝则恢复倒计时。"
            else "拆楼回收造价 50%，卖地给银行按地价原价回收；也可以「拍卖」（起拍价自定、其他玩家竞价）或「售玩家」（自定要价卖给指定玩家；向债主售地时成交价优先抵扣欠款）。拍卖 / 等待回应期间 60 秒倒计时暂停；现金凑够后自动付款并继续对局，倒计时结束仍未凑齐则自动变现，仍不足则破产。",
            color = C.Muted, fontSize = 11.sp, lineHeight = 15.sp
        )
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(debtScroll), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (mine.isEmpty()) {
                Text("你已没有可变卖的资产。", color = C.Faint, fontSize = 12.sp)
            }
            mine.forEach { (idx, o) ->
                val t = map.tile(idx)
                val g = map.group(t.groupId)
                val hc = g?.houseCost ?: 0
                Column(Modifier.fillMaxWidth().glass(radius = 12.dp, color = C.Panel2).padding(horizontal = 10.dp, vertical = 7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name, color = C.Text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when {
                                    t.type == "station" -> "水电站 · 售价 ${formatFullMoney(t.price)}"
                                    o.houses > 0 -> "建筑 ${o.houses} 层 · 拆 1 层 +${formatFullMoney(hc / 2)}"
                                    else -> "净地 · 售价 ${formatFullMoney(t.price)}"
                                },
                                color = C.Muted, fontSize = 10.5.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (o.houses > 0) {
                            SmallAction("拆 1 层 +¥${hc / 2}", C.GoldBright, enabled = !lockActions, modifier = Modifier.weight(1.05f),
                                onClick = { onAction(GameAction("sellBuilding", playerId = myId, tile = idx), "sell") })
                        } else {
                            SmallAction("卖地 +¥${t.price}", C.GoldBright, enabled = !lockActions, modifier = Modifier.weight(1.05f),
                                onClick = { onAction(GameAction("sellProperty", playerId = myId, tile = idx), "sell") })
                        }
                        SmallAction("拍卖", C.GoldBright, enabled = !lockActions, modifier = Modifier.weight(0.72f),
                            onClick = { onAuction(idx) })
                        SmallAction("售玩家", C.Info, enabled = !lockActions && canSellToOther, modifier = Modifier.weight(0.8f),
                            onClick = { onSellToPlayer(idx) },
                            onDisabledClick = null)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        GoldButton(
            "自动变现", onClick = { onAction(GameAction("debtAuto", playerId = myId), "sell") },
            enabled = !lockActions && mine.isNotEmpty(), modifier = Modifier.fillMaxWidth(), height = 46.dp, fontSize = 13.5.sp
        )
    }
}

@Composable
private fun BankruptConfirmDialog(
    step: Int, myName: String, busy: Boolean,
    onCancel: () -> Unit, onNext: () -> Unit, onConfirm: () -> Unit
) {
    WtmDialog(onDismissRequest = onCancel) {
        Text(if (step == 1) "申请破产？" else "再次确认：真的要破产吗？", color = C.Bad, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(8.dp))
        Text(
            "$myName 宣布破产后：全部现金清零，名下所有城市与水电站立即变为无主地，本人退出本局；若只剩最后一位玩家，对局立即结算。此操作不可撤销。",
            color = C.Text, fontSize = 13.sp, lineHeight = 19.sp
        )
        Spacer(Modifier.height(14.dp))
        if (step == 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GoldButton("我再想想", onClick = onCancel, modifier = Modifier.weight(1.3f), height = 48.dp, fontSize = 14.sp)
                GlassButton("继续…", onClick = onNext, enabled = !busy, modifier = Modifier.weight(0.8f), height = 48.dp, fontSize = 13.sp, tint = C.Muted)
            }
        } else {
            Text("这是第二次确认：点下方红色按钮才会真正破产。", color = C.Faint, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GoldButton("取消（不破产）", onClick = onCancel, modifier = Modifier.weight(1.5f), height = 52.dp, fontSize = 14.sp)
                Spacer(Modifier.width(4.dp))
                GlassButton(
                    "确认破产", onClick = onConfirm, enabled = !busy, modifier = Modifier.weight(0.85f), height = 44.dp, fontSize = 12.5.sp,
                    tint = Color(0xFFFFC2C2), bg = Color(0xFF7A2433)
                )
            }
        }
    }
}
