package com.doubao.worldtour.game

import kotlin.math.min
import kotlin.random.Random

/**
 * 纯 Kotlin 规则引擎：不依赖 Android，可被单机模式、局域网服务端和自动化测试共同复用。
 * 所有状态变更都通过不可变 ActionResult 返回，方便联机广播与客户端动画回放。
 */
object Engine {

    private val AI_RESERVE_SINGLE = 3500
    private val AI_RESERVE_COMPLETE = 1200
    private val AI_BUILD_BUFFER = 6500

    // ---------------------------------------------------------------- 设置与大厅

    fun sanitizeSettings(raw: GameSettings): GameSettings {
        val map = MapRegistry.byId(raw.mapId)
        val cash = raw.startCash.coerceIn(MIN_START_CASH, MAX_START_CASH)
        val rounds = if (raw.maxRounds == 0) 0 else raw.maxRounds.coerceIn(10, 100)
        val speed = if (raw.aiSpeed in setOf("fast", "normal", "slow")) raw.aiSpeed else "normal"
        val rule = when (raw.buildRule) {
            BUILD_RULE_LANDING -> BUILD_RULE_LANDING
            BUILD_RULE_STANDARD -> BUILD_RULE_STANDARD
            else -> BUILD_RULE_FREE
        }
        val salary = if (raw.startSalary <= 0) 0 else raw.startSalary.coerceIn(500, 20000)
        val bail = if (raw.bailCost <= 0) 0 else raw.bailCost.coerceIn(200, 10000)
        return GameSettings(
            mapId = map.id, startCash = cash, maxRounds = rounds, aiSpeed = speed, debug = raw.debug,
            buildRule = rule, startSalary = salary, bailCost = bail,
            regionBonus = raw.regionBonus, tripleDoublesJail = raw.tripleDoublesJail,
            diceCount = if (raw.diceCount == 1) 1 else 2,
            buildPerVisit = raw.buildPerVisit.coerceIn(1, MAX_HOUSES),
            stationReroll = raw.stationReroll, stationEnabled = raw.stationEnabled,
            rollForOrder = raw.rollForOrder
        )
    }

    /** 实际生效的起点工资（设置值优先，否则跟随地图默认）。 */
    fun startSalaryOf(s: GameState): Int = s.settings.startSalary.takeIf { it > 0 } ?: s.map().startSalary

    /** 实际生效的保释金（设置值优先，否则跟随地图默认）。 */
    fun bailCostOf(s: GameState): Int = s.settings.bailCost.takeIf { it > 0 } ?: s.map().bailCost

    fun isStandard(s: GameState): Boolean = s.settings.buildRule == BUILD_RULE_STANDARD

    fun isLanding(s: GameState): Boolean = s.settings.buildRule == BUILD_RULE_LANDING

    /** 单次连建上限（1–5，默认 5 不限；整张地图的满级固定为 5 级）。 */
    fun buildPerVisitOf(s: GameState): Int = s.settings.buildPerVisit.coerceIn(1, MAX_HOUSES)

    /** 本次建房机会已连建的级数：落地建房看本次窗口，其余规则看本回合该格。 */
    fun visitBuildsUsed(s: GameState, tileIdx: Int): Int =
        if (isLanding(s)) s.landingBuildCount else (s.turnTileBuilds[tileIdx] ?: 0)

    /** 指定建筑等级在当前规则下的过路费倍率（相对地图的基础过路费）。 */
    fun rentMultFor(s: GameState, houses: Int): Int {
        val lv = houses.coerceIn(0, MAX_HOUSES)
        return if (isStandard(s)) STANDARD_RENT_MULT[lv] else RENT_MULT[lv]
    }

    /**
     * 集齐同地区全部城市后的过路费系数：
     * 标准规则下只有“空地”翻倍（有建筑时已体现在 5/15/45/80/100 倍率里）；
     * 其余规则下集齐即整体 ×2（受“集齐加倍”开关控制）。
     */
    fun regionBonusFor(s: GameState, houses: Int, ownsAll: Boolean): Int {
        if (!ownsAll || !s.settings.regionBonus) return 1
        return if (isStandard(s)) (if (houses <= 0) 2 else 1) else 2
    }

    /**
     * 当前玩家能否给 tileIdx 加盖；返回 null 表示允许，否则为不可建原因。
     * 落地建房：只有「再次落到自己的城市」弹出的落地建房窗口里，才能为该格加盖（买下那一跳不算、掷骰前不能建）。
     */
    fun buildBlockReason(s: GameState, p: Player, tileIdx: Int): String? {
        val map = s.map()
        val t = map.tileIndexOrNull(tileIdx) ?: return null
        val o = s.owned.getOrNull(tileIdx)
        if (o != null && o.owner == p.id && o.houses >= MAX_HOUSES) {
            return "已达上限（已满 5 级地标酒店）"
        }
        val cap = buildPerVisitOf(s)
        when (s.settings.buildRule) {
            BUILD_RULE_LANDING -> {
                val window = s.phase == "awaitingLandingBuild" && s.pendingBuildTile == tileIdx && s.currentPlayer()?.id == p.id
                if (window) {
                    return if (s.landingBuildCount >= cap) "本次落地已连建 $cap 级，点「完成」结束回合，下次落到再建" else null
                }
                if (s.phase == "awaitingLandingBuild") return "落地建房规则：本次只能为刚落地的城市建房"
                return "落地建房规则：买下后再次落到此城才能建房"
            }
            BUILD_RULE_STANDARD -> {
                val g = map.group(t.groupId) ?: return null
                val gTiles = map.groupTiles[t.groupId] ?: emptyList()
                if (gTiles.isEmpty() || gTiles.any { s.owned.getOrNull(it)?.owner != p.id }) {
                    return "标准大富翁规则：必须集齐「${g.name}」全部城市才能建房"
                }
                if (o != null && gTiles.any { s.owned[it].houses < o.houses }) {
                    return "标准大富翁规则：同地区要均衡建房，先给楼层更低的城市加盖"
                }
            }
        }
        if ((s.turnTileBuilds[tileIdx] ?: 0) >= cap) return "本回合该城已连建 $cap 级，下回合再建"
        return null
    }

    /** 标准大富翁「均衡拆除」校验：只能先拆同地区楼层最高（之一）的城市。 */
    fun sellBlockReason(s: GameState, p: Player, tileIdx: Int): String? {
        if (s.settings.buildRule != BUILD_RULE_STANDARD) return null
        val map = s.map()
        val t = map.tileIndexOrNull(tileIdx) ?: return null
        val o = s.owned.getOrNull(tileIdx) ?: return null
        if (o.owner != p.id || o.houses <= 0) return null
        val gTiles = map.groupTiles[t.groupId] ?: emptyList()
        if (gTiles.any { s.owned[it].houses > o.houses }) return "标准大富翁规则：拆除也要均衡，先拆楼层更高的城市"
        return null
    }

    fun createLobby(
        roomCode: String,
        hostToken: String,
        hostName: String,
        settings: GameSettings = GameSettings(debug = false),
        hostColor: Int = 0
    ): GameState {
        val st = sanitizeSettings(settings).copy(debug = settings.debug)
        val map = MapRegistry.byId(st.mapId)
        val host = Player(
            id = hostToken, name = hostName.trim().ifBlank { "房主" }.take(10),
            colorIndex = hostColor.coerceIn(0, PLAYER_COLORS.lastIndex), isHost = true, connected = true, cash = st.startCash
        )
        return GameState(
            phase = "lobby", mapId = map.id, roomCode = roomCode, hostToken = hostToken,
            players = mutableListOf(host), settings = st,
            owned = MutableList(map.tileCount) { Owned() }
        ).also { it.addLog("房间已创建，等待玩家加入", "info") }
    }

    fun addHumanToLobby(state: GameState, token: String, name: String, requestedColor: Int? = null): GameState? {
        if (state.phase != "lobby") return null
        if (state.players.any { it.id == token }) return state
        if (state.players.size >= MAX_PLAYERS) return null
        val s = state.deepCopy()
        val used = s.players.map { it.colorIndex }.toSet()
        val want = requestedColor?.takeIf { it in 0 until PLAYER_COLORS.size && it !in used }
        val color = want ?: (0 until PLAYER_COLORS.size).firstOrNull { it !in used } ?: 0
        s.players.add(
            Player(
                id = token, name = name.trim().ifBlank { "旅行者" }.take(10), colorIndex = color,
                isAI = false, isHost = false, connected = true, cash = s.settings.startCash
            )
        )
        s.seq++
        s.addLog("${s.players.last().name} 加入了房间", "good", token)
        return s
    }

    fun applyLobbyAction(state: GameState, action: GameAction, rng: Random = Random.Default): ActionResult {
        if (state.phase != "lobby") return ActionResult(error = "游戏已经开始")
        val s = state.deepCopy()
        val actor = action.playerId ?: s.hostToken
        when (action.type) {
            "addAI" -> {
                if (actor != s.hostToken) return ActionResult(error = "只有房主可以添加电脑玩家")
                if (s.players.size >= MAX_PLAYERS) return ActionResult(error = "房间已满（最多 $MAX_PLAYERS 人）")
                val used = s.players.map { it.colorIndex }.toSet()
                val color = (0 until PLAYER_COLORS.size).firstOrNull { it !in used } ?: 0
                var baseName = AI_NAMES[(s.nextAiId - 1) % AI_NAMES.size]
                var name = baseName
                var n = 2
                while (s.players.any { it.name == name }) { name = "$baseName$n"; n++ }
                val id = "ai-${s.nextAiId}"
                s.nextAiId++
                s.players.add(
                    Player(
                        id = id, name = name, colorIndex = color, isAI = true, isHost = false,
                        connected = true, cash = s.settings.startCash
                    )
                )
                s.seq++
                s.addLog("电脑玩家「$name」加入房间", "info")
            }
            "removeAI" -> {
                if (actor != s.hostToken) return ActionResult(error = "只有房主可以移除电脑玩家")
                val target = s.players.firstOrNull { it.id == action.targetId && it.isAI }
                    ?: return ActionResult(error = "未找到该电脑玩家")
                s.players.remove(target)
                s.seq++
                s.addLog("电脑玩家「${target.name}」离开房间", "info")
            }
            "setColor" -> {
                val target = s.players.firstOrNull { it.id == actor }
                    ?: return ActionResult(error = "你已不在房间中")
                val idx = action.value ?: return ActionResult(error = "请选择棋子颜色")
                if (idx !in 0 until PLAYER_COLORS.size) return ActionResult(error = "颜色不存在")
                if (s.players.any { it.id != target.id && it.colorIndex == idx }) {
                    return ActionResult(error = "这个颜色已被其他玩家选择")
                }
                target.colorIndex = idx
                s.seq++
            }
            "updateSettings" -> {
                if (actor != s.hostToken) return ActionResult(error = "只有房主可以修改设置")
                val ns = sanitizeSettings(action.settings ?: s.settings)
                s.settings = ns
                s.mapId = ns.mapId
                s.players.forEach { it.cash = ns.startCash }
                val map = MapRegistry.byId(ns.mapId)
                if (s.owned.size != map.tileCount) s.owned = MutableList(map.tileCount) { Owned() }
                s.seq++
            }
            "start" -> {
                if (actor != s.hostToken) return ActionResult(error = "只有房主可以开始游戏")
                return startGame(s, rng)
            }
            else -> return ActionResult(error = "未知大厅操作：${action.type}")
        }
        return ActionResult(state = s)
    }

    fun startGame(lobby: GameState, rng: Random = Random.Default): ActionResult {
        if (lobby.players.size < MIN_PLAYERS) return ActionResult(error = "至少需要 2 名玩家，可添加电脑玩家补位")
        if (lobby.players.size > MAX_PLAYERS) return ActionResult(error = "人数超过上限 $MAX_PLAYERS")
        val s = lobby.deepCopy()
        val settings = sanitizeSettings(s.settings).copy(debug = s.settings.debug)
        val map = MapRegistry.byId(settings.mapId)
        s.settings = settings
        s.mapId = map.id
        s.owned = MutableList(map.tileCount) { Owned() }
        s.players.forEachIndexed { i, p ->
            p.pos = 0
            p.cash = settings.startCash
            p.inJail = false
            p.jailTurns = 0
            p.jailFree = 0
            p.doublesCount = 0
            p.bankrupt = false
            p.rentShield = 0
            p.salaryDouble = false
            p.connected = true
            if (i >= PLAYER_COLORS.size) p.colorIndex = i % PLAYER_COLORS.size
        }
        s.decks = mutableMapOf(
            "chance" to (0 until map.chanceCards.size).shuffled(rng).toMutableList(),
            "destiny" to (0 until map.destinyCards.size).shuffled(rng).toMutableList()
        )
        s.deckPos = mutableMapOf("chance" to 0, "destiny" to 0)
        s.phase = "awaitingRoll"
        s.current = 0
        s.round = 1
        s.pendingPurchase = null
        s.pendingBuildTile = null
        s.pendingExtraRoll = false
        s.freeParkingPot = 0
        s.gameOver = false
        s.winnerId = null
        s.ranking.clear()
        s.forcedDiceSum = null
        s.turnBuilds = 0
        s.turnTileBuilds.clear()
        s.landingBuildCount = 0
        s.pendingDebt = null
        s.auction = null
        s.pendingTrade = null
        s.log.clear()
        s.logSeq = 1
        s.seq++
        s.dice = if (settings.diceCount == 1) listOf(1) else listOf(1, 1)
        s.orderRollBlocks.clear()
        s.orderRollPending.clear()
        s.orderRollRolls.clear()
        s.orderRollDice.clear()
        s.orderRollOrder.clear()
        s.orderRollRound = 1
        s.orderRollFinished = false
        s.addLog("游戏开始！${map.name} · ${s.players.size} 位旅行者出发", "gold")
        if (settings.rollForOrder && s.players.count { !it.bankrupt } >= 2) {
            // v1.4.6：开局先定出手顺序 —— 每人摇一次骰子，点数大者先手，同点加赛
            s.phase = "orderRoll"
            s.current = 0
            s.orderRollBlocks.add(s.players.filter { !it.bankrupt }.map { it.id }.toMutableList())
            s.addLog("开局定出手顺序：按顺序依次摇骰子，点数大者先手，点数相同加赛", "gold")
            startOrderBlock(s, rng)
            return ActionResult(s, listOf(
                GameEvent(type = "gameStart", tile = map.tileCount, text = map.name),
                GameEvent(type = "orderStart", text = map.name)
            ))
        }
        s.phase = "awaitingRoll"
        s.addLog("第 1 回合 · 轮到 ${s.players[0].name}", "info", s.players[0].id)
        val events = listOf(
            GameEvent(type = "gameStart", tile = map.tileCount, text = map.name),
            GameEvent(type = "turn", playerId = s.players[0].id, round = 1)
        )
        return ActionResult(s, events)
    }

    // ---------------------------------------------------------------- 开局定出手顺序（v1.4.6）

    /**
     * 从待定顺序分组队列里取出下一组：大小为 1 的直接确定名次；
     * 已全部摇完的组按点数和从高到低拆成子组再压回队首（同点者留作加赛）；否则把该组未摇的人设为待摇队列。
     * 返回 true 表示所有人顺序已定。
     */
    private fun startOrderBlock(s: GameState, rng: Random): Boolean {
        while (true) {
            while (s.orderRollBlocks.isNotEmpty() && s.orderRollBlocks[0].size <= 1) {
                s.orderRollBlocks.removeAt(0).firstOrNull()?.let { s.orderRollOrder.add(it) }
            }
            if (s.orderRollBlocks.isEmpty()) {
                s.orderRollPending.clear()
                s.orderRollFinished = true
                return true
            }
            val block = s.orderRollBlocks[0]
            if (block.all { s.orderRollRolls.containsKey(it) }) {
                s.orderRollBlocks.removeAt(0)
                val parts = block
                    .sortedByDescending { s.orderRollRolls[it]?.sum() ?: 0 }
                    .groupBy { s.orderRollRolls[it]?.sum() ?: 0 }
                    .toSortedMap(compareByDescending { it })
                    .values.map { it.toMutableList() }
                s.orderRollBlocks.addAll(0, parts)
                s.orderRollRolls.clear()
                continue
            }
            s.orderRollPending = block.filter { !s.orderRollRolls.containsKey(it) }.toMutableList()
            return false
        }
    }

    private fun orderRollAction(s: GameState, pIdx: Int, map: BoardMap, events: MutableList<GameEvent>, rng: Random): String? {
        if (s.orderRollFinished) return "出手顺序已确定，等待房主开始对局"
        val p = s.players.getOrNull(pIdx) ?: return "玩家不存在"
        if (s.orderRollPending.firstOrNull() != p.id) return "还没轮到你摇骰子"
        val single = s.settings.diceCount == 1
        val dice = if (single) listOf(rng.nextInt(1, 7)) else listOf(rng.nextInt(1, 7), rng.nextInt(1, 7))
        s.orderRollRolls[p.id] = dice
        s.orderRollDice[p.id] = dice
        s.orderRollPending.removeAt(0)
        s.dice = dice
        val sum = dice.sum()
        events += GameEvent(type = "orderRoll", playerId = p.id, dice = dice, amount = sum, value = s.orderRollRound)
        s.addLog("定顺序：${p.name} 摇出 ${dice.joinToString(" + ")}${if (single) " 点" else " = $sum 点"}", "info", p.id)
        if (s.orderRollPending.isEmpty()) {
            // 当前组全部摇完，交给 startOrderBlock 拆组 / 进入加赛 / 收尾
            val beforeRound = s.orderRollRound
            val done = run {
                val block = s.orderRollBlocks.firstOrNull()
                val hasTie = block != null && block.groupBy { s.orderRollRolls[it]?.sum() ?: 0 }.values.any { it.size > 1 }
                if (hasTie) s.orderRollRound = beforeRound + 1
                startOrderBlock(s, rng)
            }
            if (done) {
                val names = s.orderRollOrder.mapNotNull { id -> s.players.firstOrNull { it.id == id }?.name }
                s.addLog("出手顺序确定：${names.joinToString(" → ")}", "gold")
                events += GameEvent(type = "orderDone", text = names.joinToString(" → "), round = s.orderRollRound)
            }
        }
        return null
    }

    private fun confirmOrderAction(s: GameState, p: Player, events: MutableList<GameEvent>): String? {
        if (!s.orderRollFinished) return "请先等所有人摇完骰子"
        if (p.id != s.hostToken) return "只有房主可以开始对局"
        val order = s.orderRollOrder.filter { id -> s.players.any { it.id == id && !it.bankrupt } }
        if (order.size == s.players.size) {
            val byId = s.players.associateBy { it.id }
            val reordered = order.mapNotNull { byId[it] }.toMutableList()
            if (reordered.size == s.players.size) s.players = reordered
        }
        s.current = 0
        s.phase = "awaitingRoll"
        s.orderRollBlocks.clear()
        s.orderRollPending.clear()
        s.orderRollRolls.clear()
        s.round = 1
        val first = s.players.getOrNull(0)
        s.addLog("第 1 回合 · 轮到 ${first?.name ?: "—"} 先手", "info", first?.id)
        events += GameEvent(type = "turn", playerId = first?.id, round = 1)
        return null
    }

    // ---------------------------------------------------------------- 主要行动

    fun applyAction(state: GameState, action: GameAction, rng: Random = Random.Default): ActionResult {
        if (state.phase == "lobby") return applyLobbyAction(state, action, rng)
        if (state.gameOver || state.phase == "gameOver") return ActionResult(error = "游戏已经结束")
        val map = state.map()
        val s = state.deepCopy()
        val actorId = action.playerId ?: s.currentPlayer()?.id
        val pIdx = s.players.indexOfFirst { it.id == actorId }
        if (pIdx < 0) return ActionResult(error = "玩家不存在")
        val p = s.players[pIdx]
        val events = mutableListOf<GameEvent>()

        // 拍卖进行中：全局暂停，只处理拍卖出价 / 放弃
        if (s.phase == "auction" && s.auction != null) {
            val err = when (action.type) {
                "auctionBid" -> auctionBid(s, pIdx, map, events)
                "auctionPass" -> auctionPass(s, pIdx, map, events)
                else -> "拍卖进行中，请先完成本次拍卖"
            }
            if (err != null) return ActionResult(error = err)
            if (s.pendingTrade != null) autoResolveTrade(s, map, events)
            s.seq++
            return ActionResult(state = s, events = events)
        }

        // 开局定出手顺序阶段：依次由本人摇骰子，全部摇完后房主点「开始对局」
        if (s.phase == "orderRoll") {
            when (action.type) {
                "orderRoll" -> {
                    orderRollAction(s, pIdx, map, events, rng)?.let { return ActionResult(error = it) }
                    s.seq++
                    return ActionResult(state = s, events = events)
                }
                "confirmOrder" -> {
                    confirmOrderAction(s, p, events)?.let { return ActionResult(error = it) }
                    s.seq++
                    return ActionResult(state = s, events = events)
                }
                "debugCash", "debugDice" -> { }
                else -> return ActionResult(error = "请先完成开局定出手顺序")
            }
        }

        // 欠债筹钱中：债务人可拆楼 / 卖地 / 拍卖 / 售玩家 / 自动变现 / 申请破产；交易对方可回应出售请求
        val debt = s.pendingDebt
        if (s.phase == "awaitingDebt" && debt != null) {
            when (action.type) {
                "sellBuilding", "sellProperty", "auctionStart", "proposeSale", "debtAuto", "declareBankrupt" -> {
                    if (p.id != debt.debtorId) return ActionResult(error = "正在等待 ${s.players.firstOrNull { it.id == debt.debtorId }?.name ?: "对方"} 筹钱")
                }
                "respondTrade" -> {
                    // 欠债人向其他玩家出售地产时，买家需要能回应
                    val tr = s.pendingTrade
                    if (tr == null || p.id == debt.debtorId) return ActionResult(error = "正在等待 ${s.players.firstOrNull { it.id == debt.debtorId }?.name ?: "对方"} 筹钱，请稍候")
                }
                "debugCash", "debugDice" -> { }
                else -> return ActionResult(error = "正在等待 ${s.players.firstOrNull { it.id == debt.debtorId }?.name ?: "对方"} 筹钱，请稍候")
            }
        }

        when (action.type) {
            "debugCash" -> {
                if (!s.settings.debug) return ActionResult(error = "测试工具仅在单机试玩中可用")
                if (pIdx != s.current) return ActionResult(error = "只能给当前回合玩家加款")
                val amt = (action.amount ?: 5000).coerceIn(-50000, 50000)
                if (amt >= 0) addMoney(s, pIdx, amt, events, "测试加款")
                else payBank(s, pIdx, -amt, map, events, "测试扣款", manual = false)
                s.addLog("【测试】${p.name} 资金调整 ${if (amt >= 0) "+" else ""}¥$amt", "debug", p.id)
                trySettleDebt(s, map, events)
            }
            "debugDice" -> {
                if (!s.settings.debug) return ActionResult(error = "测试工具仅在单机试玩中可用")
                val sum = action.value
                val minSum = if (s.settings.diceCount == 1) 1 else 2
                val maxSum = if (s.settings.diceCount == 1) 6 else 12
                if (sum != null && sum !in minSum..maxSum) return ActionResult(error = "点数和需在 $minSum-$maxSum 之间")
                s.forcedDiceSum = sum
                s.addLog(if (sum == null) "【测试】恢复随机骰子" else "【测试】下次点数和固定为 $sum", "debug", p.id)
                events += GameEvent(type = "debug", playerId = p.id, value = sum)
            }
            "roll" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                if (s.phase != "awaitingRoll") return ActionResult(error = "当前不能掷骰子")
                if (p.bankrupt) return ActionResult(error = "你已破产")
                doRoll(s, pIdx, map, events, rng)
            }
            "buy" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                if (s.phase != "awaitingBuy") return ActionResult(error = "当前没有可购买的房产")
                val tileIdx = s.pendingPurchase ?: return ActionResult(error = "当前没有可购买的房产")
                val t = map.tile(tileIdx)
                val o = s.owned[tileIdx]
                if (o.owner != null) return ActionResult(error = "该地产已被购买")
                if (p.cash < t.price) return ActionResult(error = "现金不足")
                p.cash -= t.price
                o.owner = p.id
                o.houses = 0
                events += GameEvent(type = "money", playerId = p.id, delta = -t.price, tile = tileIdx, reason = "购买 ${t.name}")
                events += GameEvent(type = "buy", playerId = p.id, tile = tileIdx, amount = t.price)
                s.addLog("${p.name} 买下「${t.name}」 ¥${t.price}", if (t.type == "station") "gold" else "good", p.id)
                s.pendingPurchase = null
                val extra = s.pendingExtraRoll
                s.pendingExtraRoll = false
                finishTurn(s, pIdx, map, events, extra)
            }
            "pass" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                if (s.phase != "awaitingBuy") return ActionResult(error = "当前没有待决定的房产")
                val t = map.tile(s.pendingPurchase ?: p.pos)
                s.addLog("${p.name} 放弃购买「${t.name}」", "info", p.id)
                events += GameEvent(type = "pass", playerId = p.id, tile = s.pendingPurchase)
                s.pendingPurchase = null
                val extra = s.pendingExtraRoll
                s.pendingExtraRoll = false
                finishTurn(s, pIdx, map, events, extra)
            }
            "build" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                if (s.phase != "awaitingRoll" && s.phase != "awaitingLandingBuild") {
                    return ActionResult(error = if (isLanding(s)) "落地建房规则：买下后再次落到此城时才能建房" else "请在本回合掷骰前建造")
                }
                val tileIdx = action.tile ?: return ActionResult(error = "缺少地块编号")
                if (tileIdx !in map.tiles.indices) return ActionResult(error = "地块不存在")
                val t = map.tile(tileIdx)
                if (t.type != "property") return ActionResult(error = if (t.type == "station") "水电站不能建房" else "该格不能建造")
                val g = map.group(t.groupId) ?: return ActionResult(error = "地区不存在")
                val o = s.owned[tileIdx]
                if (o.owner != p.id) return ActionResult(error = "只能在自己的地产上建造")
                if (o.houses >= MAX_HOUSES) return ActionResult(error = "已经是最高等级地标")
                buildBlockReason(s, p, tileIdx)?.let { return ActionResult(error = it) }
                if (p.cash < g.houseCost) return ActionResult(error = "现金不足，建造需要 ¥${g.houseCost}")
                p.cash -= g.houseCost
                o.houses++
                events += GameEvent(type = "money", playerId = p.id, delta = -g.houseCost, tile = tileIdx, reason = "建造 ${t.name}")
                events += GameEvent(type = "build", playerId = p.id, tile = tileIdx, houses = o.houses, amount = g.houseCost)
                s.turnBuilds++
                val cap = buildPerVisitOf(s)
                val nowUsed: Int
                if (s.phase == "awaitingLandingBuild") {
                    s.landingBuildCount++
                    nowUsed = s.landingBuildCount
                } else {
                    nowUsed = (s.turnTileBuilds[tileIdx] ?: 0) + 1
                    s.turnTileBuilds[tileIdx] = nowUsed
                }
                when {
                    o.houses >= MAX_HOUSES -> s.addLog("${p.name} 在「${t.name}」建成地标酒店！", "gold", p.id)
                    nowUsed >= cap -> s.addLog("${p.name} 在「${t.name}」连建到 $nowUsed 级（单次上限 $cap 级），花费 ¥${g.houseCost}", "gold", p.id)
                    else -> s.addLog("${p.name} 在「${t.name}」加盖第 ${o.houses} 层，花费 ¥${g.houseCost}", "good", p.id)
                }
            }
            "finishLandingBuild" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                if (s.phase != "awaitingLandingBuild") return ActionResult(error = "当前不在落地建房阶段")
                s.pendingBuildTile = null
                s.phase = "awaitingRoll"
                finishTurn(s, pIdx, map, events, false)
            }
            "sellBuilding" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                // 待购买阶段现金不足时，也允许拆自家建筑（50% 回收）凑钱后再买，不必被迫放弃
                val raisingForPurchase = s.phase == "awaitingBuy" && s.pendingPurchase != null
                if (s.phase != "awaitingRoll" && s.phase != "awaitingDebt" && !raisingForPurchase) return ActionResult(error = "请在本回合掷骰前操作")
                val tileIdx = action.tile ?: return ActionResult(error = "缺少地块编号")
                if (tileIdx !in map.tiles.indices) return ActionResult(error = "地块不存在")
                val t = map.tile(tileIdx)
                val o = s.owned[tileIdx]
                if (o.owner != p.id) return ActionResult(error = "只能处理自己的地产")
                if (o.houses <= 0) return ActionResult(error = "这里没有可拆除的建筑")
                sellBlockReason(s, p, tileIdx)?.let { return ActionResult(error = it) }
                val g = map.group(t.groupId) ?: return ActionResult(error = "地区不存在")
                o.houses--
                val refund = g.houseCost / 2
                p.cash += refund
                events += GameEvent(type = "sellBuilding", playerId = p.id, tile = tileIdx, houses = o.houses, amount = refund)
                events += GameEvent(type = "money", playerId = p.id, delta = refund, tile = tileIdx, reason = "拆除建筑")
                s.addLog("${p.name} 拆除「${t.name}」一层建筑，回收 ¥$refund", "info", p.id)
                if (s.phase == "awaitingDebt") trySettleDebt(s, map, events)
            }
            "sellProperty" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                // 待购买阶段现金不足时，也允许卖地（净地，按地价原价回收）凑钱后再买
                val raisingForPurchase = s.phase == "awaitingBuy" && s.pendingPurchase != null
                if (s.phase != "awaitingRoll" && s.phase != "awaitingDebt" && !raisingForPurchase) return ActionResult(error = "请在本回合掷骰前操作")
                val tileIdx = action.tile ?: return ActionResult(error = "缺少地块编号")
                if (tileIdx !in map.tiles.indices) return ActionResult(error = "地块不存在")
                val t = map.tile(tileIdx)
                val o = s.owned[tileIdx]
                if (o.owner != p.id) return ActionResult(error = "只能出售自己的地产")
                if (o.houses > 0) return ActionResult(error = "请先拆除该建筑")
                o.owner = null
                // v1.4.3：地产卖给银行按原价回收，不再减半（拆楼仍按造价 50% 回收）
                val refund = t.price
                p.cash += refund
                events += GameEvent(type = "sellProperty", playerId = p.id, tile = tileIdx, amount = refund)
                events += GameEvent(type = "money", playerId = p.id, delta = refund, tile = tileIdx, reason = "出售 ${t.name}")
                s.addLog("${p.name} 出售「${t.name}」，回收 ¥$refund", "info", p.id)
                if (s.phase == "awaitingDebt") trySettleDebt(s, map, events)
            }
            "debtAuto" -> {
                val d = s.pendingDebt ?: return ActionResult(error = "当前没有待结清的欠款")
                if (p.id != d.debtorId) return ActionResult(error = "只有欠款人可以操作")
                liquidate(s, pIdx, d.amount, map, events)
                trySettleDebt(s, map, events)
            }
            "useJailFree" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                if (s.phase != "awaitingRoll") return ActionResult(error = "当前不能使用免罪卡")
                if (!p.inJail) return ActionResult(error = "你不在监狱中")
                if (p.jailFree <= 0) return ActionResult(error = "没有免罪卡")
                p.jailFree--
                p.inJail = false
                p.jailTurns = 0
                events += GameEvent(type = "jailRelease", playerId = p.id, reason = "card")
                s.addLog("${p.name} 使用免罪卡，走出监狱", "good", p.id)
            }
            "payBail" -> {
                if (pIdx != s.current) return ActionResult(error = "还没轮到你")
                if (s.phase != "awaitingRoll") return ActionResult(error = "当前不能保释")
                if (!p.inJail) return ActionResult(error = "你不在监狱中")
                val bail = bailCostOf(s)
                if (p.cash < bail) return ActionResult(error = "现金不足，保释金需要 ¥$bail")
                p.cash -= bail
                if (!isStandard(s)) s.freeParkingPot += bail
                p.inJail = false
                p.jailTurns = 0
                events += GameEvent(type = "money", playerId = p.id, delta = -bail, reason = "缴纳保释金")
                events += GameEvent(type = "jailRelease", playerId = p.id, reason = "bail")
                s.addLog("${p.name} 缴纳保释金 ¥$bail，重获自由", "info", p.id)
            }
            "auctionStart" -> {
                if (pIdx != s.current) return ActionResult(error = "只能在自己回合发起拍卖")
                val raisingForPurchase = s.phase == "awaitingBuy" && s.pendingPurchase != null
                val raisingForDebt = s.phase == "awaitingDebt" && s.pendingDebt?.debtorId == p.id
                if (s.phase != "awaitingRoll" && !raisingForPurchase && !raisingForDebt) return ActionResult(error = "请先完成当前步骤")
                val tileIdx = action.tile ?: return ActionResult(error = "缺少地块编号")
                if (tileIdx !in map.tiles.indices) return ActionResult(error = "地块不存在")
                val t = map.tile(tileIdx)
                if (t.type != "property" && t.type != "station") return ActionResult(error = "该格不能拍卖")
                val o = s.owned[tileIdx]
                if (o.owner != p.id) return ActionResult(error = "只能拍卖自己的地产")
                auctionStart(s, pIdx, tileIdx, action.value, map, events, resumeBuy = raisingForPurchase, resumeDebt = raisingForDebt)
            }
            "auctionBid" -> return ActionResult(error = "当前没有进行中的拍卖")
            "auctionPass" -> return ActionResult(error = "当前没有进行中的拍卖")
            "proposeTrade" -> {
                if (pIdx != s.current) return ActionResult(error = "只能在自己回合发起求购")
                if (s.phase != "awaitingRoll") return ActionResult(error = "请在本回合掷骰前发起求购")
                if (s.pendingTrade != null) return ActionResult(error = "已有一条求购正在等待对方回应")
                val tileIdx = action.tile ?: return ActionResult(error = "缺少地块编号")
                if (tileIdx !in map.tiles.indices) return ActionResult(error = "地块不存在")
                val t = map.tile(tileIdx)
                if (t.type != "property" && t.type != "station") return ActionResult(error = "该格不能交易")
                val o = s.owned[tileIdx]
                val owner = s.players.firstOrNull { it.id == o.owner } ?: return ActionResult(error = "该地产无人拥有")
                if (owner.id == p.id) return ActionResult(error = "这是你自己的地产")
                if (owner.bankrupt) return ActionResult(error = "对方已破产")
                val price = action.value ?: return ActionResult(error = "请填写出价")
                if (price <= 0) return ActionResult(error = "出价必须大于 0")
                if (p.cash < price) return ActionResult(error = "现金不足，出价不能超过你的现金")
                s.pendingTrade = TradeOffer(tile = tileIdx, fromId = p.id, toId = owner.id, price = price)
                s.addLog("${p.name} 向 ${owner.name} 求购「${t.name}」，出价 ¥$price", "info", p.id)
                events += GameEvent(type = "tradeOffer", playerId = p.id, targetId = owner.id, tile = tileIdx, amount = price)
            }
            "proposeSale" -> {
                if (pIdx != s.current) return ActionResult(error = "只能在自己回合出售地产")
                val raisingForPurchase = s.phase == "awaitingBuy" && s.pendingPurchase != null
                val raisingForDebt = s.phase == "awaitingDebt" && s.pendingDebt?.debtorId == p.id
                if (s.phase != "awaitingRoll" && !raisingForPurchase && !raisingForDebt) return ActionResult(error = "请在本回合掷骰前发起出售")
                if (s.pendingTrade != null) return ActionResult(error = "已有一条交易正在等待对方回应")
                val tileIdx = action.tile ?: return ActionResult(error = "缺少地块编号")
                if (tileIdx !in map.tiles.indices) return ActionResult(error = "地块不存在")
                val t = map.tile(tileIdx)
                if (t.type != "property" && t.type != "station") return ActionResult(error = "该格不能交易")
                val o = s.owned[tileIdx]
                if (o.owner != p.id) return ActionResult(error = "只能出售自己的地产")
                val buyer = s.players.firstOrNull { it.id == action.targetId } ?: return ActionResult(error = "请选择买家")
                if (buyer.id == p.id) return ActionResult(error = "不能把地产卖给自己")
                if (buyer.bankrupt) return ActionResult(error = "对方已破产")
                val price = action.value ?: return ActionResult(error = "请填写要价")
                if (price <= 0) return ActionResult(error = "要价必须大于 0")
                val split = saleBreakdown(s, sellerId = p.id, buyerId = buyer.id, price = price)
                if (split.cash > buyer.cash) {
                    return ActionResult(error = if (split.offset > 0) "${buyer.name} 现金 ¥${buyer.cash} + 可抵扣欠款 ¥${split.offset}，付不起 ¥$price" else "${buyer.name} 现金不足，付不起 ¥$price")
                }
                s.pendingTrade = TradeOffer(
                    tile = tileIdx, fromId = buyer.id, toId = p.id, price = price, bySeller = true,
                    cashPart = split.cash, offsetPart = split.offset
                )
                s.addLog(
                    if (split.offset > 0) "${p.name} 向 ${buyer.name} 出售「${t.name}」，要价 ¥$price（现金 ¥${split.cash} + 抵扣欠款 ¥${split.offset}）"
                    else "${p.name} 向 ${buyer.name} 出售「${t.name}」，要价 ¥$price",
                    "info", p.id
                )
                events += GameEvent(type = "saleOffer", playerId = p.id, targetId = buyer.id, tile = tileIdx, amount = price)
            }
            "respondTrade" -> {
                val offer = s.pendingTrade ?: return ActionResult(error = "没有待回应的交易请求")
                val isResponder = if (offer.bySeller) p.id == offer.fromId else p.id == offer.toId
                if (!isResponder) return ActionResult(error = if (offer.bySeller) "只有买家可以回应出售请求" else "只有地产主人可以回应求购")
                val accept = (action.value ?: 0) == 1
                respondTrade(s, offer, accept, map, events)
            }
            "declareBankrupt" -> {
                if (p.bankrupt) return ActionResult(error = "你已经破产了")
                val wasCurrent = pIdx == s.current
                val d = s.pendingDebt
                if (d != null && d.debtorId == p.id) s.pendingDebt = null
                val tr = s.pendingTrade
                if (tr != null && (tr.fromId == p.id || tr.toId == p.id)) s.pendingTrade = null
                bankrupt(s, pIdx, map, events, "主动破产")
                s.addLog("💸 ${p.name} 主动申请破产，退出本局", "bad", p.id)
                if (wasCurrent && (s.phase == "awaitingRoll" || s.phase == "awaitingBuy" || s.phase == "awaitingDebt" || s.phase == "awaitingLandingBuild")) {
                    s.phase = "awaitingRoll"
                    s.pendingPurchase = null
                    s.pendingBuildTile = null
                    s.pendingExtraRoll = false
                    s.pendingDebt = null
                    s.pendingTrade = null
                    finishTurn(s, pIdx, map, events, false)
                } else if (s.activeCount() <= 1) {
                    endGame(s, map, events, "仅剩最后一位旅行者")
                }
            }
            else -> return ActionResult(error = "未知操作：${action.type}")
        }

        if (s.pendingTrade != null) autoResolveTrade(s, map, events)
        // 欠债筹钱阶段：售玩家成交（或 AI 即时回应）后，如果现金够了立刻结清
        if (s.phase == "awaitingDebt" && s.pendingDebt != null) trySettleDebt(s, map, events)
        s.seq++
        return ActionResult(state = s, events = events)
    }

    // ---------------------------------------------------------------- 拍卖 / 求购

    private fun auctionStart(s: GameState, pIdx: Int, tileIdx: Int, rawPrice: Int?, map: BoardMap, events: MutableList<GameEvent>, resumeBuy: Boolean = false, resumeDebt: Boolean = false) {
        val p = s.players[pIdx]
        val t = map.tile(tileIdx)
        val o = s.owned[tileIdx]
        // 有楼先按 50% 自动拆完返给卖家，拍卖的是净地
        var guard = 0
        while (o.houses > 0 && guard++ < 20) {
            val g = map.group(t.groupId)
            o.houses--
            val refund = (g?.houseCost ?: 0) / 2
            p.cash += refund
            events += GameEvent(type = "sellBuilding", playerId = p.id, tile = tileIdx, houses = o.houses, amount = refund, reason = "auction")
            events += GameEvent(type = "money", playerId = p.id, delta = refund, tile = tileIdx, reason = "拍卖前拆除建筑")
        }
        val step = ((t.price / 10) / 10 * 10).coerceAtLeast(10)
        val minPrice = ((t.price / 10) / 10 * 10).coerceAtLeast(10)
        val maxPrice = t.price * 3
        val startPrice = (rawPrice ?: (t.price / 2)).coerceIn(minPrice, maxPrice)
        val order = mutableListOf<String>()
        for (k in 1 until s.players.size) {
            val q = s.players[(pIdx + k) % s.players.size]
            if (q.id != p.id && !q.bankrupt) order += q.id
        }
        require(order.isNotEmpty())
        s.auction = AuctionState(tile = tileIdx, sellerId = p.id, startPrice = startPrice, step = step, order = order, resumeBuy = resumeBuy, resumeDebt = resumeDebt)
        s.phase = "auction"
        s.pendingTrade = null
        s.addLog("${p.name} 拍卖「${t.name}」，起拍价 ¥$startPrice，每次加价 ¥$step", "gold", p.id)
        events += GameEvent(type = "auctionStart", playerId = p.id, tile = tileIdx, amount = startPrice, value = step)
    }

    private fun auctionBid(s: GameState, pIdx: Int, map: BoardMap, events: MutableList<GameEvent>): String? {
        val a = s.auction ?: return "当前没有进行中的拍卖"
        val p = s.players[pIdx]
        if (a.currentBidderId() != p.id) return "还没轮到你出价"
        val bid = a.nextBid()
        if (p.cash < bid) return "现金不足，无法加价到 ¥$bid"
        a.highBid = bid
        a.highBidder = p.id
        events += GameEvent(type = "auctionBid", playerId = p.id, tile = a.tile, amount = bid)
        s.addLog("${p.name} 出价 ¥$bid", "info", p.id)
        advanceAuction(s, map, events)
        return null
    }

    private fun auctionPass(s: GameState, pIdx: Int, map: BoardMap, events: MutableList<GameEvent>): String? {
        val a = s.auction ?: return "当前没有进行中的拍卖"
        val p = s.players[pIdx]
        if (a.currentBidderId() != p.id) return "还没轮到你表态"
        if (p.id !in a.passed) a.passed += p.id
        events += GameEvent(type = "auctionPass", playerId = p.id, tile = a.tile)
        s.addLog("${p.name} 放弃竞拍", "info", p.id)
        advanceAuction(s, map, events)
        return null
    }

    private fun advanceAuction(s: GameState, map: BoardMap, events: MutableList<GameEvent>) {
        val a = s.auction ?: return
        a.order.removeAll { s.players.none { pl -> pl.id == it && !pl.bankrupt } }
        if (a.order.isEmpty()) { settleAuction(s, map, events, sold = a.highBidder != null); return }
        val remaining = a.order.filter { it !in a.passed }
        if (remaining.isEmpty() || (a.highBidder != null && remaining == listOf(a.highBidder))) {
            settleAuction(s, map, events, sold = a.highBidder != null)
            return
        }
        var guard = 0
        var idx = a.turnIdx
        while (guard++ <= a.order.size + 1) {
            idx = (idx + 1) % a.order.size
            val id = a.order[idx]
            if (id in a.passed) continue
            if (a.highBidder != null && id == a.highBidder) {
                settleAuction(s, map, events, sold = true)
                return
            }
            a.turnIdx = idx
            return
        }
        settleAuction(s, map, events, sold = a.highBidder != null)
    }

    private fun settleAuction(s: GameState, map: BoardMap, events: MutableList<GameEvent>, sold: Boolean) {
        val a = s.auction ?: return
        val t = map.tile(a.tile)
        val seller = s.players.firstOrNull { it.id == a.sellerId }
        val buyer = s.players.firstOrNull { it.id == a.highBidder }
        if (sold && buyer != null && !buyer.bankrupt && seller != null) {
            val price = a.highBid
            buyer.cash -= price
            seller.cash += price
            s.owned[a.tile].owner = buyer.id
            s.owned[a.tile].houses = 0
            events += GameEvent(type = "money", playerId = buyer.id, delta = -price, tile = a.tile, reason = "拍得 ${t.name}")
            events += GameEvent(type = "money", playerId = seller.id, delta = price, tile = a.tile, reason = "拍卖 ${t.name} 收入")
            events += GameEvent(type = "auctionSold", playerId = buyer.id, targetId = seller.id, tile = a.tile, amount = price, value = price)
            s.addLog("🔨 ${buyer.name} 以 ¥$price 拍得 ${seller.name} 的「${t.name}」", "gold", buyer.id)
        } else {
            events += GameEvent(type = "auctionFailed", tile = a.tile)
            s.addLog("「${t.name}」无人出价，流拍归原主", "info", a.sellerId)
        }
        s.auction = null
        if (a.resumeBuy && s.pendingPurchase != null) {
            s.phase = "awaitingBuy"
        } else if (a.resumeDebt && s.pendingDebt != null) {
            // 欠债筹钱期间发起：拍卖所得入账后若已够还债立即结清并继续回合，否则回到欠债筹钱
            s.phase = "awaitingDebt"
            trySettleDebt(s, map, events)
        } else {
            s.phase = "awaitingRoll"
        }
    }

    /**
     * 向其他玩家售地的金额拆分（v1.4.7）：
     * 仅当卖家正处于欠款筹钱阶段，且买家就是该笔欠款的收款人（债主）时，
     * 成交价 **优先抵扣欠款**，抵扣后剩余部分才由买家现金支付。
     * 无欠款关系时 offset = 0，全部由买家现金支付。
     */
    fun saleBreakdown(s: GameState, sellerId: String, buyerId: String, price: Int): SaleBreakdown {
        val safePrice = price.coerceAtLeast(0)
        val d = s.pendingDebt
        val canOffset = s.phase == "awaitingDebt" && d != null && d.debtorId == sellerId &&
            d.kind == "player" && d.payeeId == buyerId && d.amount > 0
        if (!canOffset) return SaleBreakdown(safePrice, 0, safePrice, 0, false)
        val offset = minOf(safePrice, d!!.amount)
        return SaleBreakdown(
            price = safePrice,
            offset = offset,
            cash = safePrice - offset,
            remainingDebt = (d.amount - offset).coerceAtLeast(0),
            canOffsetDebt = true
        )
    }

    internal fun tradeEstimate(s: GameState, map: BoardMap, tileIdx: Int): Int {
        val t = map.tile(tileIdx)
        val g = map.group(t.groupId)
        return t.price + (g?.houseCost ?: 0) * s.owned[tileIdx].houses / 2
    }

    private fun tradeDefaultPrice(s: GameState, map: BoardMap, tileIdx: Int): Int = tradeEstimate(s, map, tileIdx)

    private fun respondTrade(s: GameState, offer: TradeOffer, accept: Boolean, map: BoardMap, events: MutableList<GameEvent>) {
        val buyer = s.players.firstOrNull { it.id == offer.fromId }
        val seller = s.players.firstOrNull { it.id == offer.toId }
        val t = map.tile(offer.tile)
        val stillOwned = s.owned.getOrNull(offer.tile)?.owner == seller?.id
        val split = if (offer.bySeller && seller != null && buyer != null) {
            saleBreakdown(s, seller.id, buyer.id, offer.price)
        } else {
            SaleBreakdown(offer.price, 0, offer.price, 0, false)
        }
        val canAfford = buyer != null && buyer.cash >= split.cash
        if (!accept || buyer == null || seller == null || buyer.bankrupt || seller.bankrupt || !canAfford || !stillOwned) {
            s.pendingTrade = null
            if (offer.bySeller) {
                s.addLog("${buyer?.name ?: "买家"} 婉拒了出售「${t.name}」¥${offer.price}", "info", offer.fromId)
                events += GameEvent(type = "saleRejected", playerId = offer.toId, targetId = offer.fromId, tile = offer.tile, amount = offer.price)
            } else {
                s.addLog("${seller?.name ?: "卖家"} 拒绝了求购「${t.name}」", "info", offer.toId)
                events += GameEvent(type = "tradeRejected", playerId = offer.fromId, targetId = offer.toId, tile = offer.tile, amount = offer.price)
            }
            return
        }
        doAcceptTrade(s, offer, buyer, seller, t, map, events, split)
    }

    private fun doAcceptTrade(
        s: GameState, offer: TradeOffer, buyer: Player, seller: Player, t: TileDef,
        map: BoardMap, events: MutableList<GameEvent>, split: SaleBreakdown
    ) {
        val o = s.owned[offer.tile]
        val g = map.group(t.groupId)
        // 同意后先自动拆完该地所有房屋（按造价 50% 返给卖家），再完成交易
        var guard = 0
        while (o.houses > 0 && guard++ < 20) {
            o.houses--
            val refund = (g?.houseCost ?: 0) / 2
            seller.cash += refund
            events += GameEvent(type = "sellBuilding", playerId = seller.id, tile = offer.tile, houses = o.houses, amount = refund, reason = "trade")
            events += GameEvent(type = "money", playerId = seller.id, delta = refund, tile = offer.tile, reason = "交易前拆除建筑")
        }
        buyer.cash -= split.cash
        seller.cash += split.cash
        // v1.4.7：成交价优先抵扣卖家欠买家的欠款
        if (split.offset > 0) {
            val d = s.pendingDebt
            if (d != null && d.debtorId == seller.id && d.payeeId == buyer.id && d.kind == "player") {
                val left = (d.amount - split.offset).coerceAtLeast(0)
                s.pendingDebt = d.copy(amount = left)
                events += GameEvent(
                    type = "debtOffset", playerId = seller.id, targetId = buyer.id, tile = offer.tile,
                    amount = split.offset, value = left, reason = "售地抵扣欠款"
                )
                s.addLog("「${t.name}」成交价 ¥${offer.price}：优先抵扣欠款 ¥${split.offset}，买家现金支付 ¥${split.cash}", "info", seller.id)
            }
        }
        o.owner = buyer.id
        o.houses = 0
        if (split.cash > 0) {
            events += GameEvent(type = "money", playerId = buyer.id, delta = -split.cash, tile = offer.tile, reason = "购买 ${t.name}")
            events += GameEvent(type = "money", playerId = seller.id, delta = split.cash, tile = offer.tile, reason = "出售 ${t.name}")
        }
        events += GameEvent(type = "tradeDone", playerId = buyer.id, targetId = seller.id, tile = offer.tile, amount = offer.price, value = offer.price)
        s.addLog(
            if (split.offset > 0) "🤝 ${seller.name} 将「${t.name}」卖给 ${buyer.name}，成交价 ¥${offer.price}（抵扣欠款 ¥${split.offset} + 现金 ¥${split.cash}）"
            else "🤝 ${seller.name} 同意出售「${t.name}」给 ${buyer.name}，成交价 ¥${offer.price}",
            "gold", buyer.id
        )
        s.pendingTrade = null
    }

    /** AI 或已破产的地产主人自动回应求购（报价 ≥ 估值 × 1.1 即同意）；AI 买家按「抵扣欠款后现金足够」判断。 */
    private fun autoResolveTrade(s: GameState, map: BoardMap, events: MutableList<GameEvent>) {
        val offer = s.pendingTrade ?: return
        val owner = s.players.firstOrNull { it.id == offer.toId } ?: run { s.pendingTrade = null; return }
        val buyer = s.players.firstOrNull { it.id == offer.fromId } ?: run { s.pendingTrade = null; return }
        if (owner.bankrupt || buyer.bankrupt) { s.pendingTrade = null; return }
        // 求购由卖家（地产主人）回应；卖家主动出售由买家回应
        val responder = if (offer.bySeller) buyer else owner
        if (!responder.isAI) return
        val est = tradeEstimate(s, map, offer.tile)
        val split = if (offer.bySeller) saleBreakdown(s, owner.id, buyer.id, offer.price)
        else SaleBreakdown(offer.price, 0, offer.price, 0, false)
        val accept = if (offer.bySeller) {
            // AI 买家：要价不超过估值，且抵扣欠款后的现金部分付得起
            buyer.cash >= split.cash && offer.price <= est
        } else {
            // AI 卖家：出价 ≥ 估值 × 1.1 即同意
            offer.price * 10 >= est * 11
        }
        respondTrade(s, offer, accept, map, events)
    }

    // ---------------------------------------------------------------- 欠款手动变现

    /** 现金够还债时自动结清并继续回合流程。 */
    private fun trySettleDebt(s: GameState, map: BoardMap, events: MutableList<GameEvent>) {
        val d = s.pendingDebt ?: return
        val pIdx = s.players.indexOfFirst { it.id == d.debtorId }
        if (pIdx < 0) { s.pendingDebt = null; return }
        val p = s.players[pIdx]
        if (p.bankrupt) { s.pendingDebt = null; return }
        if (d.amount <= 0) {
            s.pendingDebt = null
            s.phase = "awaitingRoll"
            finishTurn(s, pIdx, map, events, d.extraRoll)
            return
        }
        if (p.cash < d.amount) {
            // 已经没有任何可拆可卖的地产，仍不够还债 → 自动破产
            val hasAssets = s.owned.any { it.owner == p.id }
            if (!hasAssets) {
                s.pendingDebt = null
                s.phase = "awaitingRoll"
                bankrupt(s, pIdx, map, events, d.reason.ifBlank { "欠款" })
                finishTurn(s, pIdx, map, events, d.extraRoll)
            }
            return
        }
        settleDebt(s, pIdx, d, map, events)
    }

    private fun settleDebt(s: GameState, pIdx: Int, d: DebtInfo, map: BoardMap, events: MutableList<GameEvent>) {
        val p = s.players[pIdx]
        val amount = d.amount
        s.pendingDebt = null
        when (d.kind) {
            "player" -> {
                val payee = s.players.firstOrNull { it.id == d.payeeId }
                p.cash -= amount
                if (payee != null && !payee.bankrupt) payee.cash += amount
                events += GameEvent(type = "rent", playerId = p.id, targetId = payee?.id, tile = d.tile, amount = amount, value = amount, reason = d.reason, text = payee?.name ?: "")
                s.addLog("${p.name} 凑齐 ¥$amount，支付给 ${payee?.name ?: d.payeeName}", "info", p.id)
            }
            "each" -> {
                val others = s.players.indices.filter { it != pIdx && !s.players[it].bankrupt }
                val each = if (others.isEmpty()) 0 else amount / others.size
                var total = 0
                for (oi in others) {
                    p.cash -= each
                    s.players[oi].cash += each
                    total += each
                    events += GameEvent(type = "rent", playerId = p.id, targetId = s.players[oi].id, tile = d.tile, amount = each, value = each, reason = d.reason, text = s.players[oi].name)
                }
                s.addLog("${p.name} 凑齐 ¥$total 分给其他玩家", "info", p.id)
            }
            else -> {
                p.cash -= amount
                if (!isStandard(s)) s.freeParkingPot += amount
                events += GameEvent(type = "money", playerId = p.id, delta = -amount, tile = d.tile, reason = d.reason)
                s.addLog("${p.name} 凑齐 ¥$amount，缴纳${d.reason}", "info", p.id)
            }
        }
        s.phase = "awaitingRoll"
        finishTurn(s, pIdx, map, events, d.extraRoll)
    }

    // ---------------------------------------------------------------- 掷骰与移动

    private fun doRoll(s: GameState, pIdx: Int, map: BoardMap, events: MutableList<GameEvent>, rng: Random) {
        val p = s.players[pIdx]
        val single = s.settings.diceCount == 1
        val dice: List<Int>
        if (s.settings.debug && s.forcedDiceSum != null) {
            val raw = s.forcedDiceSum!!
            s.forcedDiceSum = null
            if (single) {
                dice = listOf(raw.coerceIn(1, 6))
            } else {
                val sum = raw.coerceIn(2, 12)
                val a = (sum / 2).coerceIn(1, 6)
                val b = (sum - a).coerceIn(1, 6)
                dice = listOf(a, b)
            }
        } else if (single) {
            dice = listOf(rng.nextInt(1, 7))
        } else {
            dice = listOf(rng.nextInt(1, 7), rng.nextInt(1, 7))
        }
        val sum = dice.sum()
        // 单骰规则：只有一颗骰子，不设「双数」——掷出任何点数（包括 6）都不会再掷、不能靠双数越狱、也不触发连三双数入狱
        val isDouble = !single && dice[0] == dice[1]
        s.dice = dice
        events += GameEvent(type = "dice", playerId = p.id, dice = dice)
        val diceText = if (single) "${dice[0]} 点" else "${dice[0]}+${dice[1]} = $sum"

        if (p.inJail) {
            if (isDouble) {
                p.inJail = false
                p.jailTurns = 0
                p.doublesCount = 0
                events += GameEvent(type = "jailRelease", playerId = p.id, reason = "double")
                s.addLog("${p.name} 掷出 $diceText，成功越狱！", "good", p.id)
                moveBy(s, pIdx, sum, map, events, rng, extraRoll = false, depth = 0)
            } else {
                p.jailTurns++
                if (p.jailTurns >= 3) {
                    s.addLog("${p.name} ${if (single) "服刑满 3 次" else "三次未掷出双数"}，强制缴纳保释金", "bad", p.id)
                    payBank(s, pIdx, bailCostOf(s), map, events, "保释金", manual = false)
                    p.inJail = false
                    p.jailTurns = 0
                    events += GameEvent(type = "jailRelease", playerId = p.id, reason = "forced")
                    if (p.bankrupt) finishTurn(s, pIdx, map, events, false)
                    else moveBy(s, pIdx, sum, map, events, rng, extraRoll = false, depth = 0)
                } else {
                    events += GameEvent(type = "jailStay", playerId = p.id, attempt = p.jailTurns, dice = dice)
                    s.addLog("${p.name} 在监狱掷出 $diceText，还需等待（第 ${p.jailTurns}/3 次）", "bad", p.id)
                    finishTurn(s, pIdx, map, events, false)
                }
            }
            return
        }

        if (isDouble) {
            p.doublesCount++
            if (p.doublesCount >= 3 && s.settings.tripleDoublesJail) {
                s.addLog("${p.name} 连续三次掷出双数，被送进监狱", "bad", p.id)
                sendToJail(s, pIdx, map, events)
                finishTurn(s, pIdx, map, events, false)
                return
            }
        } else {
            p.doublesCount = 0
        }
        s.addLog("${p.name} 掷出 $diceText", "info", p.id)
        moveBy(s, pIdx, sum, map, events, rng, extraRoll = isDouble, depth = 0)
    }

    private fun moveBy(
        s: GameState, pIdx: Int, steps: Int, map: BoardMap, events: MutableList<GameEvent>,
        rng: Random, extraRoll: Boolean, depth: Int
    ) {
        val p = s.players[pIdx]
        val n = map.tileCount
        val from = p.pos
        val path = mutableListOf<Int>()
        var passedStart = false
        if (steps > 0) {
            repeat(steps) {
                p.pos = (p.pos + 1) % n
                if (p.pos == 0) passedStart = true
                path += p.pos
            }
        } else if (steps < 0) {
            repeat(-steps) {
                p.pos = (p.pos - 1 + n) % n
                path += p.pos
            }
        }
        events += GameEvent(type = "move", playerId = p.id, path = path, from = from, to = p.pos, bonus = passedStart)
        if (passedStart) {
            val base = startSalaryOf(s)
            val salary = if (p.salaryDouble) base * 2 else base
            if (p.salaryDouble) {
                p.salaryDouble = false
                events += GameEvent(type = "salaryCoupon", playerId = p.id, amount = salary)
                s.addLog("${p.name} 的双倍工资券生效！经过起点领取 ¥$salary", "gold", p.id)
            } else {
                s.addLog("${p.name} 经过起点，领取 ¥$salary", "good", p.id)
            }
            addMoney(s, pIdx, salary, events, "经过起点")
        }

        val result = resolveLanding(s, pIdx, map, events, rng, depth)
        when (result) {
            "offer" -> {
                s.phase = "awaitingBuy"
                s.pendingPurchase = p.pos
                s.pendingExtraRoll = extraRoll && !p.inJail && !p.bankrupt
            }
            "handled" -> { /* 卡牌移动已经结算了回合 */ }
            "landingBuild" -> {
                // 停在提前已归自己的城市：进入「落地建房」窗口，双数奖励留到完成后继续再掷
                s.pendingExtraRoll = extraRoll && !p.inJail && !p.bankrupt
                val li = events.indexOfLast { it.type == "landingBuild" && it.tile == p.pos }
                if (li >= 0) events[li] = events[li].copy(bonus = s.pendingExtraRoll)
            }
            "debt" -> {
                s.pendingDebt = s.pendingDebt?.copy(extraRoll = extraRoll && !p.inJail && !p.bankrupt)
            }
            "jail" -> finishTurn(s, pIdx, map, events, false)
            else -> finishTurn(s, pIdx, map, events, extraRoll && !p.inJail && !p.bankrupt)
        }
    }

    /**
     * 落地建房：规则为 landing、且本次落地的城市在落地前就已归当前玩家所有、未达本局等级上限且付得起一级造价时，
     * 进入 awaitingLandingBuild 阶段（买下那一跳 owner 为空/刚买入，不会触发；求购/拍卖到手当刻也不算，之后第一次落到才触发）。
     */
    private fun tryStartLandingBuild(
        s: GameState, pIdx: Int, idx: Int, map: BoardMap, events: MutableList<GameEvent>
    ): Boolean {
        if (!isLanding(s)) return false
        val p = s.players[pIdx]
        if (p.bankrupt) return false
        val t = map.tile(idx)
        if (t.type != "property") return false
        val o = s.owned.getOrNull(idx) ?: return false
        if (o.owner != p.id) return false
        val g = map.group(t.groupId) ?: return false
        if (o.houses >= MAX_HOUSES) return false
        if (p.cash < g.houseCost) return false
        s.phase = "awaitingLandingBuild"
        s.pendingBuildTile = idx
        s.landingBuildCount = 0
        events += GameEvent(type = "landingBuild", playerId = p.id, tile = idx, houses = o.houses)
        s.addLog("${p.name} 落在自己的「${t.name}」，可落地建房", "gold", p.id)
        return true
    }

    private fun resolveLanding(
        s: GameState, pIdx: Int, map: BoardMap, events: MutableList<GameEvent>,
        rng: Random, depth: Int
    ): String {
        val p = s.players[pIdx]
        val idx = p.pos
        val t = map.tile(idx)
        return when (t.type) {
            "property" -> {
                val o = s.owned[idx]
                val owner = o.owner
                if (owner == null) {
                    if (depth > 2) return "done"
                    s.phase = "awaitingBuy"
                    s.pendingPurchase = idx
                    events += GameEvent(type = "offer", playerId = p.id, tile = idx)
                    s.addLog("${p.name} 抵达「${t.name}」，售价 ¥${t.price}", "info", p.id)
                    "offer"
                } else if (owner == p.id) {
                    s.addLog("${p.name} 回到自己的「${t.name}」", "info", p.id)
                    events += GameEvent(type = "landSelf", playerId = p.id, tile = idx)
                    if (tryStartLandingBuild(s, pIdx, idx, map, events)) "landingBuild" else "done"
                } else {
                    val ownerIdx = s.players.indexOfFirst { it.id == owner }
                    if (ownerIdx < 0 || s.players[ownerIdx].bankrupt) {
                        o.owner = null
                        o.houses = 0
                        s.phase = "awaitingBuy"
                        s.pendingPurchase = idx
                        events += GameEvent(type = "offer", playerId = p.id, tile = idx)
                        "offer"
                    } else {
                        val rent = computeRent(s, idx)
                        val ownerName = s.players[ownerIdx].name
                        if (p.rentShield > 0) {
                            p.rentShield--
                            events += GameEvent(type = "shieldBlock", playerId = p.id, tile = idx, targetId = owner, amount = rent)
                            s.addLog("${p.name} 的护身符生效，免付 $ownerName 的「${t.name}」过路费 ¥$rent", "good", p.id)
                            "done"
                        } else {
                            s.addLog("${p.name} 踩到 $ownerName 的「${t.name}」，支付过路费 ¥$rent", "bad", p.id)
                            payToPlayer(s, pIdx, ownerIdx, rent, map, events, idx)
                            if (s.pendingDebt != null) "debt" else "done"
                        }
                    }
                }
            }
            "station" -> {
                val o = s.owned[idx]
                val owner = o.owner
                if (!s.settings.stationEnabled) {
                    s.addLog("「${t.name}」暂停营业（设置中未启用）", "info", p.id)
                    "done"
                } else if (owner == null) {
                    if (depth > 2) return "done"
                    s.phase = "awaitingBuy"
                    s.pendingPurchase = idx
                    events += GameEvent(type = "offer", playerId = p.id, tile = idx)
                    s.addLog("${p.name} 抵达「${t.name}」，售价 ¥${t.price}（每点过路费 ¥${t.baseRent}）", "info", p.id)
                    "offer"
                } else if (owner == p.id) {
                    events += GameEvent(type = "landSelf", playerId = p.id, tile = idx)
                    s.addLog("${p.name} 巡视自己的「${t.name}」", "info", p.id)
                    "done"
                } else {
                    val ownerIdx = s.players.indexOfFirst { it.id == owner }
                    if (ownerIdx < 0 || s.players[ownerIdx].bankrupt) {
                        o.owner = null
                        o.houses = 0
                        s.phase = "awaitingBuy"
                        s.pendingPurchase = idx
                        events += GameEvent(type = "offer", playerId = p.id, tile = idx)
                        "offer"
                    } else {
                        val pips = rollStationPips(s, p.id, t, events, rng)
                        chargeStation(s, pIdx, idx, t, pips, map, events)
                        if (s.pendingDebt != null) "debt" else "done"
                    }
                }
            }
            "chance", "destiny" -> {
                if (depth >= 2) {
                    s.addLog("连续触发卡牌，本次不再追加", "info", p.id)
                    return "done"
                }
                drawCard(s, pIdx, t.type, map, events, rng, depth)
            }
            "tax" -> {
                s.addLog("${p.name} 缴纳${t.name} ¥${t.amount}", "bad", p.id)
                payBank(s, pIdx, t.amount, map, events, t.name)
                if (s.pendingDebt != null) "debt" else "done"
            }
            "parking" -> {
                val pot = s.freeParkingPot
                if (pot > 0) {
                    s.freeParkingPot = 0
                    addMoney(s, pIdx, pot, events, "免费停车奖池")
                    s.addLog("${p.name} 领走免费停车奖池 ¥$pot！", "gold", p.id)
                    events += GameEvent(type = "jackpot", playerId = p.id, amount = pot)
                } else {
                    s.addLog("${p.name} 在免费停车场休息片刻", "info", p.id)
                }
                "done"
            }
            "start" -> {
                if (isStandard(s)) {
                    s.addLog("${p.name} 回到起点，稍作休整（标准规则：停留无额外奖励）", "info", p.id)
                } else {
                    s.addLog("${p.name} 停在起点，领取停留奖励 ¥1000", "good", p.id)
                    addMoney(s, pIdx, 1000, events, "起点停留奖励")
                }
                "done"
            }
            "gotojail" -> {
                s.addLog("${p.name} 误入禁区，被送往监狱！", "bad", p.id)
                sendToJail(s, pIdx, map, events)
                "jail"
            }
            "jail" -> {
                s.addLog("${p.name} 路过监狱，探监一下继续旅行", "info", p.id)
                "done"
            }
            else -> "done"
        }
    }

    private fun rollStationPips(s: GameState, payerId: String, t: TileDef, events: MutableList<GameEvent>, rng: Random): Int {
        val single = s.settings.diceCount == 1
        val dice: List<Int>
        if (s.settings.stationReroll) {
            dice = if (single) listOf(rng.nextInt(1, 7)) else listOf(rng.nextInt(1, 7), rng.nextInt(1, 7))
        } else {
            dice = s.dice.ifEmpty { listOf(1, 1) }
        }
        val pips = dice.sum().coerceAtLeast(1)
        events += GameEvent(type = "stationRoll", playerId = payerId, tile = t.index, dice = dice, amount = pips)
        val nm = s.players.firstOrNull { it.id == payerId }?.name ?: ""
        val txt = if (dice.size == 1) "${dice[0]} 点" else "${dice[0]}+${dice[1]} = $pips 点"
        s.addLog("$nm 为「${t.name}」过路费投骰：$txt", "info", payerId)
        return pips
    }

    private fun chargeStation(s: GameState, payerIdx: Int, tileIdx: Int, t: TileDef, pips: Int, map: BoardMap, events: MutableList<GameEvent>) {
        val payer = s.players[payerIdx]
        val ownerId = s.owned[tileIdx].owner ?: return
        if (ownerId == payer.id) return
        val ownerIdx = s.players.indexOfFirst { it.id == ownerId }
        if (ownerIdx < 0 || s.players[ownerIdx].bankrupt) return
        val rent = computeStationRent(s, tileIdx, pips)
        if (payer.rentShield > 0) {
            payer.rentShield--
            events += GameEvent(type = "shieldBlock", playerId = payer.id, tile = tileIdx, targetId = ownerId, amount = rent)
            s.addLog("${payer.name} 的护身符生效，免付「${t.name}」过路费 ¥$rent", "good", payer.id)
            return
        }
        val ownerName = s.players[ownerIdx].name
        s.addLog("${payer.name} 踩到 $ownerName 的「${t.name}」，$pips 点 × ¥${t.baseRent}，过路费 ¥$rent", "bad", payer.id)
        payToPlayer(s, payerIdx, ownerIdx, rent, map, events, tileIdx, reason = "水电站过路费")
    }

    private fun drawCard(
        s: GameState, pIdx: Int, deck: String, map: BoardMap, events: MutableList<GameEvent>,
        rng: Random, depth: Int
    ): String {
        val p = s.players[pIdx]
        val cards = if (deck == "chance") map.chanceCards else map.destinyCards
        if (cards.isEmpty()) return "done"
        val order = s.decks.getOrPut(deck) { (0 until cards.size).shuffled(rng).toMutableList() }
        if (order.isEmpty()) {
            order.addAll((0 until cards.size).shuffled(rng))
        }
        var cursor = (s.deckPos[deck] ?: 0) % order.size
        val card = cards[order[cursor].coerceIn(0, cards.size - 1)]
        cursor = (cursor + 1) % order.size
        if (cursor < order.size) {
            val rest = order.subList(cursor, order.size).shuffled(rng)
            for (i in rest.indices) order[cursor + i] = rest[i]
        }
        s.deckPos[deck] = cursor
        events += GameEvent(
            type = "card", playerId = p.id, deck = deck, title = card.title,
            text = card.text, icon = card.icon
        )
        s.addLog("${p.name} 抽到${if (deck == "chance") "机会" else "命运"}：${card.title}", "info", p.id)

        when (card.effect) {
            "gain" -> addMoney(s, pIdx, card.value, events, card.title)
            "lose" -> {
                payBank(s, pIdx, card.value, map, events, card.title)
                if (s.pendingDebt != null) return "debt"
            }
            "moveSteps" -> {
                moveBy(s, pIdx, card.value, map, events, rng, extraRoll = false, depth = depth + 1)
                return "handled"
            }
            "moveTo" -> {
                val dest = card.value.coerceIn(0, map.tileCount - 1)
                p.pos = dest
                events += GameEvent(type = "teleport", playerId = p.id, to = dest, reason = card.title)
                s.addLog("${p.name} 前往「${map.tile(dest).name}」", "info", p.id)
                if (dest == 0) grantSalaryAtStart(s, pIdx, events, "起点工资")
                val res = resolveLanding(s, pIdx, map, events, rng, depth + 1)
                when (res) {
                    "offer" -> {
                        s.phase = "awaitingBuy"
                        s.pendingPurchase = p.pos
                        s.pendingExtraRoll = false
                    }
                    "landingBuild" -> { s.pendingExtraRoll = false }
                    "handled", "debt" -> { /* 更深层已接管流程 */ }
                    else -> finishTurn(s, pIdx, map, events, false)
                }
                return "handled"
            }
            "goToJail" -> {
                sendToJail(s, pIdx, map, events)
                return "jail"
            }
            "jailFree" -> {
                p.jailFree++
                events += GameEvent(type = "jailFree", playerId = p.id, value = p.jailFree)
            }
            "collectEach" -> {
                val others = s.players.indices.filter { it != pIdx && !s.players[it].bankrupt }
                var total = 0
                for (oi in others) {
                    val amount = min(card.value, s.players[oi].cash)
                    if (amount <= 0) continue
                    s.players[oi].cash -= amount
                    s.players[pIdx].cash += amount
                    total += amount
                    events += GameEvent(
                        type = "rent", playerId = s.players[oi].id, targetId = p.id,
                        amount = card.value, value = amount, reason = card.title
                    )
                }
                s.addLog("${p.name} 共收取 ¥$total", "good", p.id)
            }
            "payEach" -> {
                val others = s.players.indices.filter { it != pIdx && !s.players[it].bankrupt }
                if (others.isEmpty()) {
                    // 无人可付
                } else {
                    val total = card.value * others.size
                    if (p.cash < total && !p.isAI) {
                        if (enterDebt(s, pIdx, null, total, card.title, p.pos, "each")) return "debt"
                    }
                    if (s.pendingDebt == null) {
                        for (oi in others) {
                            if (s.players[pIdx].bankrupt) break
                            payToPlayer(s, pIdx, oi, card.value, map, events, p.pos, reason = card.title, manual = false)
                        }
                    }
                }
            }
            "teleportUnowned" -> {
                val unowned = map.tiles.filter { it.type == "property" && s.owned[it.index].owner == null }.map { it.index }
                if (unowned.isEmpty()) {
                    addMoney(s, pIdx, 1500, events, "无主城市补贴")
                    s.addLog("已无无主城市，${p.name} 获得补贴 ¥1500", "good", p.id)
                } else {
                    val dest = unowned[rng.nextInt(unowned.size)]
                    p.pos = dest
                    events += GameEvent(type = "teleport", playerId = p.id, to = dest, reason = card.title)
                    s.addLog("${p.name} 传送到「${map.tile(dest).name}」", "info", p.id)
                    val res = resolveLanding(s, pIdx, map, events, rng, depth + 1)
                    when (res) {
                        "offer" -> {
                            s.phase = "awaitingBuy"
                            s.pendingPurchase = p.pos
                            s.pendingExtraRoll = false
                        }
                        "handled", "debt" -> { /* 更深层卡牌已经完成回合结算 */ }
                        else -> finishTurn(s, pIdx, map, events, false)
                    }
                    return "handled"
                }
            }
            "nearestUnowned" -> {
                var dest = -1
                for (k in 1..map.tileCount) {
                    val j = (p.pos + k) % map.tileCount
                    if (map.tile(j).type == "property" && s.owned[j].owner == null) { dest = j; break }
                }
                if (dest < 0) {
                    addMoney(s, pIdx, 1000, events, "无主城市补贴")
                    s.addLog("已无无主城市，${p.name} 获得补贴 ¥1000", "good", p.id)
                } else {
                    p.pos = dest
                    events += GameEvent(type = "teleport", playerId = p.id, to = dest, reason = card.title)
                    s.addLog("${p.name} 前往最近的无主城市「${map.tile(dest).name}」", "info", p.id)
                    val res = resolveLanding(s, pIdx, map, events, rng, depth + 1)
                    when (res) {
                        "offer" -> {
                            s.phase = "awaitingBuy"
                            s.pendingPurchase = p.pos
                            s.pendingExtraRoll = false
                        }
                        "handled", "debt" -> { }
                        else -> finishTurn(s, pIdx, map, events, false)
                    }
                }
                return "handled"
            }
            "freeBuild" -> {
                val std = isStandard(s)
                val candidates = map.tiles.filter {
                    if (it.type != "property" || s.owned[it.index].owner != p.id || s.owned[it.index].houses >= MAX_HOUSES) return@filter false
                    if (!std) return@filter true
                    val gt = map.groupTiles[it.groupId] ?: emptyList()
                    gt.isNotEmpty() && gt.all { k -> s.owned[k].owner == p.id } && gt.none { k -> s.owned[k].houses < s.owned[it.index].houses }
                }.sortedWith(compareBy<TileDef> { s.owned[it.index].houses }.thenByDescending { it.price })
                if (candidates.isEmpty()) {
                    addMoney(s, pIdx, card.value, events, "免费升房替代奖励")
                    s.addLog("没有可加盖的地产，${p.name} 获得 ¥${card.value}", "good", p.id)
                } else {
                    val t = candidates.first()
                    s.owned[t.index].houses++
                    events += GameEvent(type = "build", playerId = p.id, tile = t.index, houses = s.owned[t.index].houses, amount = 0, reason = "free")
                    s.addLog("${p.name} 免费为「${t.name}」加盖 1 层！", "gold", p.id)
                }
            }
            "perPropGain" -> {
                val count = s.owned.count { it.owner == p.id }
                val gain = count * card.value
                addMoney(s, pIdx, gain, events, card.title)
                s.addLog("拥有 $count 处地产，${p.name} 获得 ¥$gain", "good", p.id)
            }
            "perPropLose" -> {
                val count = s.owned.count { it.owner == p.id }
                val loss = count * card.value
                if (loss > 0) {
                    s.addLog("拥有 $count 处地产，${p.name} 需支付 ¥$loss", "bad", p.id)
                    payBank(s, pIdx, loss, map, events, card.title)
                    if (s.pendingDebt != null) return "debt"
                } else s.addLog("名下没有地产，无需支付", "info", p.id)
            }
            "perHouseGain" -> {
                val houses = s.owned.filter { it.owner == p.id }.sumOf { it.houses }
                val gain = houses * card.value
                if (gain > 0) {
                    addMoney(s, pIdx, gain, events, card.title)
                    s.addLog("名下有 $houses 栋房屋，${p.name} 获得 ¥$gain", "good", p.id)
                } else s.addLog("名下没有房屋，未获得分红", "info", p.id)
            }
            "perHouseLose" -> {
                val houses = s.owned.filter { it.owner == p.id }.sumOf { it.houses }
                val loss = houses * card.value
                if (loss > 0) {
                    s.addLog("名下有 $houses 栋房屋，${p.name} 需支付 ¥$loss 检修费", "bad", p.id)
                    payBank(s, pIdx, loss, map, events, card.title)
                    if (s.pendingDebt != null) return "debt"
                } else s.addLog("名下没有房屋，无需支付", "info", p.id)
            }
            "stealFromRichest" -> {
                val richest = s.players.indices.filter { it != pIdx && !s.players[it].bankrupt }.maxByOrNull { s.players[it].cash }
                if (richest == null) {
                    addMoney(s, pIdx, card.value, events, card.title)
                } else {
                    val amt = min(card.value, s.players[richest].cash)
                    if (amt <= 0) {
                        s.addLog("现金最多的对手身无分文，未收到钱", "info", p.id)
                    } else {
                        s.players[richest].cash -= amt
                        s.players[pIdx].cash += amt
                        events += GameEvent(type = "rent", playerId = s.players[richest].id, targetId = p.id, amount = card.value, value = amt, reason = card.title, text = p.name)
                        s.addLog("${p.name} 向 ${s.players[richest].name} 收取 ¥$amt", "good", p.id)
                    }
                }
            }
            "donateToPoorest" -> {
                val poorest = s.players.indices.filter { it != pIdx && !s.players[it].bankrupt }.minByOrNull { s.players[it].cash }
                if (poorest == null) {
                    payBank(s, pIdx, card.value, map, events, card.title)
                    if (s.pendingDebt != null) return "debt"
                } else {
                    s.addLog("${p.name} 向 ${s.players[poorest].name} 捐赠 ¥${card.value}", "info", p.id)
                    payToPlayer(s, pIdx, poorest, card.value, map, events, p.pos, reason = card.title)
                    if (s.pendingDebt != null) return "debt"
                }
            }
            "rentShield" -> {
                p.rentShield++
                events += GameEvent(type = "shieldGain", playerId = p.id, value = p.rentShield)
                s.addLog("${p.name} 获得免过路费护身符（现有 ${p.rentShield} 枚）", "good", p.id)
            }
            "salaryDouble" -> {
                p.salaryDouble = true
                events += GameEvent(type = "salaryCouponGain", playerId = p.id)
                s.addLog("${p.name} 获得双倍工资券：下次经过起点工资 ×2", "good", p.id)
            }
            "extraRoll" -> {
                s.pendingExtraRoll = true
                events += GameEvent(type = "extraRoll", playerId = p.id)
                s.addLog("${p.name} 运气正旺，立刻再掷一次骰子！", "good", p.id)
            }
            "giftJailFree" -> {
                val others = s.players.indices.filter { it != pIdx && !s.players[it].bankrupt }
                if (others.isEmpty()) {
                    s.addLog("没有其他玩家可以赠送免罪卡", "info", p.id)
                } else {
                    val oi = others[rng.nextInt(others.size)]
                    s.players[oi].jailFree++
                    events += GameEvent(type = "gift", playerId = s.players[oi].id, targetId = p.id, value = s.players[oi].jailFree)
                    s.addLog("${p.name} 送给 ${s.players[oi].name} 一张免罪卡", "info", p.id)
                }
            }
            "swapPosition" -> {
                val target = s.players.indices.filter { it != pIdx && !s.players[it].bankrupt }.maxByOrNull { s.players[it].cash }
                if (target == null) {
                    s.addLog("没有可以互换位置的对手", "info", p.id)
                } else {
                    val other = s.players[target]
                    val myPos = p.pos
                    p.pos = other.pos
                    other.pos = myPos
                    events += GameEvent(type = "swap", playerId = p.id, targetId = other.id, from = myPos, to = p.pos, reason = card.title)
                    s.addLog("${p.name} 与 ${other.name} 互换位置：${map.tile(myPos).name} ⇄ ${map.tile(p.pos).name}", "info", p.id)
                }
            }
        }
        return "done"
    }

    /** 卡牌直达起点时发放工资（双倍工资券生效并消耗）。 */
    private fun grantSalaryAtStart(s: GameState, pIdx: Int, events: MutableList<GameEvent>, reason: String) {
        val p = s.players[pIdx]
        val base = startSalaryOf(s)
        val salary = if (p.salaryDouble) base * 2 else base
        if (p.salaryDouble) {
            p.salaryDouble = false
            events += GameEvent(type = "salaryCoupon", playerId = p.id, amount = salary)
            s.addLog("${p.name} 的双倍工资券生效！领取 $reason ¥$salary", "gold", p.id)
        }
        addMoney(s, pIdx, salary, events, reason)
    }

    // ---------------------------------------------------------------- 回合推进与结算

    private fun finishTurn(s: GameState, pIdx: Int, map: BoardMap, events: MutableList<GameEvent>, extraRoll: Boolean) {
        if (s.gameOver) return
        val p = s.players[pIdx]
        if (s.activeCount() <= 1) {
            endGame(s, map, events, "仅剩最后一位旅行者")
            return
        }
        val wantExtra = extraRoll || s.pendingExtraRoll
        if (wantExtra && !p.inJail && !p.bankrupt) {
            s.phase = "awaitingRoll"
            s.pendingPurchase = null
            s.pendingBuildTile = null
            s.pendingExtraRoll = false
            s.landingBuildCount = 0
            events += GameEvent(type = "extraRoll", playerId = p.id)
            s.addLog("${p.name} 可以再掷一次！", "good", p.id)
            return
        }
        s.players[pIdx].doublesCount = 0
        s.pendingPurchase = null
        s.pendingBuildTile = null
        s.pendingExtraRoll = false
        s.turnBuilds = 0
        s.turnTileBuilds.clear()
        s.landingBuildCount = 0
        s.phase = "awaitingRoll"

        var next = (pIdx + 1) % s.players.size
        var guard = 0
        while (s.players[next].bankrupt && guard <= s.players.size) {
            next = (next + 1) % s.players.size
            guard++
        }
        if (s.activeCount() <= 1) {
            endGame(s, map, events, "仅剩最后一位旅行者")
            return
        }
        if (next <= pIdx) {
            s.round++
            if (s.settings.maxRounds > 0 && s.round > s.settings.maxRounds) {
                endGame(s, map, events, "达到 ${s.settings.maxRounds} 回合上限，按总资产结算")
                return
            }
        }
        s.current = next
        s.players[next].doublesCount = 0
        events += GameEvent(type = "turn", playerId = s.players[next].id, round = s.round)
        s.addLog("第 ${s.round} 回合 · 轮到 ${s.players[next].name}", "info", s.players[next].id)
    }

    private fun endGame(s: GameState, map: BoardMap, events: MutableList<GameEvent>, reason: String) {
        val sorted = s.players.sortedWith(
            compareByDescending<Player> { if (it.bankrupt) -1 else netWorth(s, it) }
                .thenByDescending { it.cash }
                .thenBy { it.colorIndex }
        )
        val winner = sorted.firstOrNull { !it.bankrupt } ?: sorted.first()
        s.gameOver = true
        s.phase = "gameOver"
        s.winnerId = winner.id
        s.ranking = sorted.map { it.id }.toMutableList()
        s.pendingPurchase = null
        s.pendingBuildTile = null
        s.pendingExtraRoll = false
        s.addLog("🏆 ${winner.name} 赢得本局！$reason", "gold", winner.id)
        events += GameEvent(type = "gameOver", playerId = winner.id, text = reason, round = s.round)
    }

    private fun sendToJail(s: GameState, pIdx: Int, map: BoardMap, events: MutableList<GameEvent>) {
        val p = s.players[pIdx]
        val jail = map.jailIndex()
        p.pos = jail
        p.inJail = true
        p.jailTurns = 0
        p.doublesCount = 0
        events += GameEvent(type = "teleport", playerId = p.id, to = jail, reason = "jail")
        events += GameEvent(type = "jail", playerId = p.id, to = jail)
    }

    // ---------------------------------------------------------------- 金钱与破产

    private fun addMoney(s: GameState, pIdx: Int, delta: Int, events: MutableList<GameEvent>, reason: String) {
        if (delta == 0) return
        val p = s.players[pIdx]
        p.cash += delta
        events += GameEvent(type = "money", playerId = p.id, delta = delta, reason = reason)
    }

    /** 进入「欠债筹钱」状态（仅人类玩家；AI / 掉线托管走自动变现）。返回是否已进入。 */
    private fun enterDebt(s: GameState, pIdx: Int, payeeIdx: Int?, amount: Int, reason: String, tile: Int?, kind: String): Boolean {
        val p = s.players[pIdx]
        if (p.isAI || amount <= 0 || p.bankrupt) return false
        s.pendingDebt = DebtInfo(
            debtorId = p.id,
            payeeId = payeeIdx?.let { s.players[it].id },
            payeeName = payeeIdx?.let { s.players[it].name } ?: "银行",
            amount = amount, reason = reason, tile = tile, kind = kind
        )
        s.phase = "awaitingDebt"
        s.addLog("💸 ${p.name} 现金不足（现有 ¥${p.cash}，需付 ¥$amount · $reason），请拆楼或卖地凑钱", "bad", p.id)
        return true
    }

    /** 向银行/奖池付款；不足时人类玩家进入手动变现，AI 自动变卖，仍不足则破产。返回实际支付金额。 */
    private fun payBank(
        s: GameState, pIdx: Int, amount: Int, map: BoardMap, events: MutableList<GameEvent>,
        reason: String, manual: Boolean = true
    ): Int {
        if (amount <= 0) return 0
        val p = s.players[pIdx]
        if (p.bankrupt) return 0
        if (p.cash < amount) {
            if (manual && enterDebt(s, pIdx, null, amount, reason, null, "bank")) return 0
            liquidate(s, pIdx, amount, map, events)
        }
        val paid = min(amount, p.cash)
        if (paid > 0) {
            p.cash -= paid
            if (!isStandard(s)) s.freeParkingPot += paid
            events += GameEvent(type = "money", playerId = p.id, delta = -paid, reason = reason)
        }
        if (paid < amount) bankrupt(s, pIdx, map, events, reason)
        return paid
    }

    /** 向另一位玩家付款（租金/卡牌/水电站）。返回实际支付金额。 */
    private fun payToPlayer(
        s: GameState, payerIdx: Int, payeeIdx: Int, amount: Int, map: BoardMap,
        events: MutableList<GameEvent>, tile: Int? = null, reason: String = "过路费", manual: Boolean = true
    ): Int {
        if (amount <= 0) return 0
        val payer = s.players[payerIdx]
        val payee = s.players[payeeIdx]
        if (payer.bankrupt || payee.bankrupt) return 0
        if (payer.cash < amount) {
            if (manual && enterDebt(s, payerIdx, payeeIdx, amount, reason, tile, "player")) return 0
            liquidate(s, payerIdx, amount, map, events)
        }
        val paid = min(amount, payer.cash)
        if (paid > 0) {
            payer.cash -= paid
            payee.cash += paid
        }
        events += GameEvent(
            type = "rent", playerId = payer.id, targetId = payee.id, tile = tile,
            amount = amount, value = paid, reason = reason, text = payee.name
        )
        if (paid < amount) bankrupt(s, payerIdx, map, events, reason)
        return paid
    }

    /** 自动按“先拆建筑（造价 50%）、再卖地（地价原价）”的顺序变现。 */
    private fun liquidate(s: GameState, pIdx: Int, need: Int, map: BoardMap, events: MutableList<GameEvent>) {
        val p = s.players[pIdx]
        var guard = 0
        while (p.cash < need && guard++ < 400) {
            val buildingIdx = s.owned.indices.filter { s.owned[it].owner == p.id && s.owned[it].houses > 0 }
                .sortedWith(compareByDescending<Int> { s.owned[it].houses }.thenBy { map.tile(it).price })
                .firstOrNull()
            if (buildingIdx != null) {
                val o = s.owned[buildingIdx]
                val g = map.group(map.tile(buildingIdx).groupId) ?: continue
                o.houses--
                val refund = g.houseCost / 2
                p.cash += refund
                events += GameEvent(
                    type = "sellBuilding", playerId = p.id, tile = buildingIdx,
                    houses = o.houses, amount = refund, reason = "auto"
                )
                s.addLog("${p.name} 自动拆除「${map.tile(buildingIdx).name}」一层，回收 ¥$refund", "bad", p.id)
                continue
            }
            val propertyIdx = s.owned.indices.filter { s.owned[it].owner == p.id && s.owned[it].houses == 0 }
                .minByOrNull { map.tile(it).price }
            if (propertyIdx != null) {
                val t = map.tile(propertyIdx)
                s.owned[propertyIdx].owner = null
                s.owned[propertyIdx].houses = 0
                val refund = t.price
                p.cash += refund
                events += GameEvent(
                    type = "sellProperty", playerId = p.id, tile = propertyIdx,
                    amount = refund, reason = "auto"
                )
                s.addLog("${p.name} 自动出售「${t.name}」，回收 ¥$refund", "bad", p.id)
                continue
            }
            break
        }
    }

    private fun bankrupt(s: GameState, pIdx: Int, map: BoardMap, events: MutableList<GameEvent>, reason: String) {
        val p = s.players[pIdx]
        if (p.bankrupt) return
        p.bankrupt = true
        p.cash = 0
        p.inJail = false
        p.jailTurns = 0
        p.jailFree = 0
        p.doublesCount = 0
        p.rentShield = 0
        p.salaryDouble = false
        s.owned.forEach { o -> if (o.owner == p.id) { o.owner = null; o.houses = 0 } }
        events += GameEvent(type = "bankrupt", playerId = p.id, text = reason)
        s.addLog("💸 ${p.name} 资金耗尽，退出本局", "bad", p.id)
    }

    // ---------------------------------------------------------------- 查询与 AI

    fun computeRent(state: GameState, tileIndex: Int): Int {
        val o = state.owned.getOrNull(tileIndex) ?: return 0
        return computeRentAt(state, tileIndex, o.houses)
    }

    /** 指定城市在指定建筑等级下的过路费（按当前归属地区集齐情况计算，可用于展示「建房后可收过路费」）。 */
    fun computeRentAt(state: GameState, tileIndex: Int, houses: Int): Int {
        val map = state.map()
        val t = map.tileIndexOrNull(tileIndex) ?: return 0
        if (t.type != "property") return 0
        val o = state.owned.getOrNull(t.index) ?: return 0
        val owner = o.owner ?: return 0
        val safeHouses = houses.coerceIn(0, MAX_HOUSES)
        val base = t.baseRent.coerceAtLeast(1)
        val groupTiles = map.groupTiles[t.groupId] ?: emptyList()
        val ownsAll = groupTiles.isNotEmpty() && groupTiles.all { state.owned.getOrNull(it)?.owner == owner }
        val regionBonus = regionBonusFor(state, safeHouses, ownsAll)
        val houseMult = rentMultFor(state, safeHouses)
        return base * houseMult * regionBonus
    }

    /** 水电站过路费 = 每点价 × 投骰点数 × 持站数量系数（1 座 ×1，2 座 ×1.25，3 座及以上 ×1.5）。 */
    fun computeStationRent(state: GameState, tileIndex: Int, pips: Int): Int {
        val map = state.map()
        val t = map.tileIndexOrNull(tileIndex) ?: return 0
        if (t.type != "station") return 0
        val owner = state.owned.getOrNull(tileIndex)?.owner ?: return 0
        val count = map.tiles.count { it.type == "station" && state.owned.getOrNull(it.index)?.owner == owner }
        val multPct = when { count >= 3 -> 150; count == 2 -> 125; else -> 100 }
        return (t.baseRent * pips.coerceAtLeast(1) * multPct + 50) / 100
    }

    /** 某玩家持有的水电站数量与过路费系数（百分比），用于界面展示。 */
    fun stationMultPct(state: GameState, ownerId: String?): Int {
        if (ownerId == null) return 100
        val count = state.map().tiles.count { it.type == "station" && state.owned.getOrNull(it.index)?.owner == ownerId }
        return when { count >= 3 -> 150; count == 2 -> 125; else -> 100 }
    }

    /** 默认求购价 = 地价 + 造价 × 层数 × 50%。 */
    fun defaultTradePrice(state: GameState, tileIndex: Int): Int = tradeEstimate(state, state.map(), tileIndex)

    /** 拍卖每次加价步长（地价 10%，向下取整到 10 元，最低 10 元）。 */
    fun auctionStepFor(state: GameState, tileIndex: Int): Int {
        val t = state.map().tileIndexOrNull(tileIndex) ?: return 10
        return ((t.price / 10) / 10 * 10).coerceAtLeast(10)
    }

    fun netWorth(state: GameState, player: Player): Int {
        if (player.bankrupt) return 0
        val map = state.map()
        var total = player.cash
        state.owned.forEachIndexed { idx, o ->
            if (o.owner == player.id) {
                val t = map.tile(idx)
                val g = map.group(t.groupId)
                total += t.price + o.houses * (g?.houseCost ?: 0)
            }
        }
        return total
    }

    fun ownsGroup(state: GameState, playerId: String, groupId: String?): Boolean {
        val tiles = state.map().groupTiles[groupId] ?: return false
        return tiles.isNotEmpty() && tiles.all { state.owned.getOrNull(it)?.owner == playerId }
    }

    fun currentRentForDisplay(state: GameState, tileIndex: Int): Int = computeRent(state, tileIndex)

    /** 电脑玩家 / 托管决策。返回 null 表示当前无需自动操作。 */
    fun chooseAIAction(state: GameState): GameAction? {
        if (state.gameOver || state.phase == "lobby" || state.phase == "gameOver") return null
        if (state.phase == "orderRoll") {
            if (!state.orderRollFinished) {
                val pid = state.orderRollPending.firstOrNull() ?: return null
                val pl = state.players.firstOrNull { it.id == pid } ?: return null
                return if (pl.isAI) GameAction("orderRoll", playerId = pid) else null
            }
            // 全电脑对局（自动测试）时由房主身份自动点「开始对局」
            val host = state.players.firstOrNull { it.id == state.hostToken }
            return if (host != null && host.isAI) GameAction("confirmOrder", playerId = host.id) else null
        }
        val p = state.currentPlayer() ?: return null
        val map = state.map()
        if (state.phase == "auction") {
            val a = state.auction ?: return null
            val bidder = state.players.firstOrNull { it.id == a.currentBidderId() } ?: return null
            val t = map.tile(a.tile)
            val gTiles = map.groupTiles[t.groupId] ?: emptyList()
            val completes = gTiles.isNotEmpty() && gTiles.count { state.owned.getOrNull(it)?.owner == bidder.id } == gTiles.size - 1
            val value = when {
                t.type == "station" -> (t.price * 105) / 100
                completes -> (t.price * 140) / 100
                else -> (t.price * 85) / 100
            }
            val bid = a.nextBid()
            return if (bid <= value && bidder.cash - bid >= AI_RESERVE_SINGLE) GameAction("auctionBid", bidder.id)
            else GameAction("auctionPass", bidder.id)
        }
        if (state.phase == "awaitingDebt") {
            val d = state.pendingDebt ?: return null
            val debtor = state.players.firstOrNull { it.id == d.debtorId } ?: return null
            return GameAction("debtAuto", debtor.id)
        }
        if (state.phase == "awaitingBuy") {
            val idx = state.pendingPurchase ?: return null
            val t = map.tile(idx)
            val gTiles = map.groupTiles[t.groupId] ?: emptyList()
            val already = gTiles.count { state.owned.getOrNull(it)?.owner == p.id }
            val completes = gTiles.isNotEmpty() && already == gTiles.size - 1
            val reserve = if (completes) AI_RESERVE_COMPLETE else AI_RESERVE_SINGLE
            return if (p.cash - t.price >= reserve) GameAction("buy", p.id) else GameAction("pass", p.id)
        }
        if (state.phase == "awaitingLandingBuild") {
            // 落地建房窗口：给刚落地的城市加盖，直到现金缓冲不足 / 到等级上限后点「完成」结束回合
            val tileIdx = state.pendingBuildTile
            val o = tileIdx?.let { state.owned.getOrNull(it) }
            val g = tileIdx?.let { map.tile(it).groupId }?.let { map.group(it) }
            if (tileIdx != null && o != null && o.owner == p.id && g != null &&
                o.houses < MAX_HOUSES && state.landingBuildCount < buildPerVisitOf(state) &&
                p.cash - g.houseCost >= AI_BUILD_BUFFER) {
                return GameAction("build", p.id, tile = tileIdx)
            }
            return GameAction("finishLandingBuild", p.id)
        }
        if (state.phase != "awaitingRoll") return null
        if (p.inJail) {
            if (p.jailFree > 0) return GameAction("useJailFree", p.id)
            if (p.cash > bailCostOf(state) + 9000) return GameAction("payBail", p.id)
            return GameAction("roll", p.id)
        }
        val landingRule = state.settings.buildRule == BUILD_RULE_LANDING
        val standardRule = state.settings.buildRule == BUILD_RULE_STANDARD
        // 落地建房不允许掷骰前建楼（只能在再次落到自家城市时的落地建房窗口里建）
        if (state.turnBuilds < 1 && !landingRule) {
            val cap = buildPerVisitOf(state)
            var best: TileDef? = null
            for (ti in map.tiles.filter { it.type == "property" }) {
                if (state.owned.getOrNull(ti.index)?.owner != p.id) continue
                val g = map.group(ti.groupId) ?: continue
                val houses = state.owned[ti.index].houses
                if (standardRule) {
                    // 标准大富翁：必须集齐同区，且只能给楼层最低的城市加盖（均衡建造）
                    val gt = map.groupTiles[ti.groupId] ?: emptyList()
                    if (gt.isEmpty() || gt.any { state.owned.getOrNull(it)?.owner != p.id }) continue
                    if (gt.any { state.owned[it].houses < houses }) continue
                }
                if (houses >= MAX_HOUSES || (state.turnTileBuilds[ti.index] ?: 0) >= cap || p.cash - g.houseCost < AI_BUILD_BUFFER) continue
                val cur = best
                if (cur == null) {
                    best = ti
                } else {
                    val curHouses = state.owned[cur.index].houses
                    val curRent = cur.baseRent * rentMultFor(state, houses)
                    val newRent = ti.baseRent * rentMultFor(state, houses)
                    if (houses < curHouses || (houses == curHouses && newRent > curRent)) best = ti
                }
            }
            if (best != null) return GameAction("build", p.id, tile = best!!.index)
        }
        return GameAction("roll", p.id)
    }

    private fun BoardMap.tileIndexOrNull(index: Int): TileDef? = tiles.getOrNull(index)
}
