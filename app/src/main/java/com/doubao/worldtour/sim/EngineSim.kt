package com.doubao.worldtour.sim

import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MAX_PLAYERS
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.Owned
import com.doubao.worldtour.game.RENT_MULT
import com.doubao.worldtour.game.Player
import com.doubao.worldtour.game.tileGrid
import kotlin.random.Random

/**
 * 纯 JVM 规则引擎模拟测试（不依赖 Android）：
 * 1) 地图契约与几何检查
 * 2) 12 人 × 多局全自动对局 + 不变量断言
 * 3) 关键规则定向用例（购买、垄断、建造、卡牌、监狱、破产、回合上限、测试工具）
 */
fun main() {
    val map = MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
    check(MapRegistry.validate(map).isEmpty()) { "地图契约校验失败：${MapRegistry.validate(map)}" }
    check(map.tileCount == 52) { "世界之旅应为 52 格" }
    check(map.propertyCount == 36) { "世界之旅应为 36 座城市" }
    check(map.groups.size == 12) { "世界之旅应为 12 个地区" }
    check(map.groups.sumOf { (map.groupTiles[it.id] ?: emptyList()).size } == 36)

    // 外圈坐标连续性：相邻格在网格上必须相邻（含首尾）
    val grid = (0 until map.tileCount).map { tileGrid(it, map.cols, map.rows) }
    check(grid.toSet().size == 52) { "外圈坐标出现重复" }
    for (i in 0 until map.tileCount) {
        val a = grid[i]; val b = grid[(i + 1) % map.tileCount]
        val d = kotlin.math.abs(a[0] - b[0]) + kotlin.math.abs(a[1] - b[1])
        check(d == 1) { "第 $i 格与下一格不相邻：${a.toList()} -> ${b.toList()}" }
    }
    println("[PASS] 地图契约与几何：52 格 / 12 地区 / 36 城市，外圈闭合")

    directedTests()

    val seeds = (1..80).toList()
    var totalTurns = 0L
    var totalBankrupt = 0
    var gameOverByLimit = 0
    var totalActions = 0
    val actionCounts = HashMap<String, Int>()
    val winnerCounts = HashMap<String, Int>()
    var maxRoundsSeen = 0

    for (seed in seeds) {
        val rng = Random(seed * 7919 + 13)
        val lobby = Engine.createLobby("T$seed", "host", "房主", GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 30, aiSpeed = "fast"))
            .let { l ->
                var s = l
                repeat(MAX_PLAYERS - 1) {
                    val r = Engine.applyLobbyAction(s, GameAction("addAI", playerId = s.hostToken), rng)
                    s = r.state ?: error("addAI 失败：${r.error}")
                }
                s
            }
        check(lobby.players.size == MAX_PLAYERS) { "应能加入 12 名玩家" }
        val started = Engine.applyLobbyAction(lobby, GameAction("start", playerId = lobby.hostToken), rng)
        var state = started.state ?: error("start 失败：${started.error}")
        check(state.phase == "awaitingRoll")
        var steps = 0
        while (!state.gameOver && steps < 30000) {
            val action = Engine.chooseAIAction(state) ?: break
            val res = Engine.applyAction(state, action, rng)
            check(res.error == null) { "seed=$seed step=$steps action=$action error=${res.error}" }
            val next = res.state ?: error("无状态返回")
            validateState(next, seed, steps)
            actionCounts[action.type] = (actionCounts[action.type] ?: 0) + 1
            totalActions++
            state = next
            steps++
        }
        check(state.gameOver) { "seed=$seed 在 30000 步内未结束（可能死循环）" }
        check(state.phase == "gameOver")
        check(state.winnerId != null)
        check(state.ranking.size == state.players.size)
        totalTurns += state.seq.toLong()
        totalBankrupt += state.players.count { it.bankrupt }
        maxRoundsSeen = maxOf(maxRoundsSeen, state.round)
        if (state.round > state.settings.maxRounds) gameOverByLimit++
        val wname = state.player(state.winnerId)?.name ?: "?"
        winnerCounts[wname] = (winnerCounts[wname] ?: 0) + 1
        if (seed <= 3) println("  seed=$seed 结束：回合 ${state.round}，步数 $steps，赢家 $wname，破产 ${state.players.count { it.bankrupt }}")
    }
    println("[PASS] 80 局 × 12 人全自动对局，共 $totalActions 步，平均 ${totalActions / seeds.size} 步/局，平均 ${totalTurns / seeds.size} seq/局")
    println("       动作分布：${actionCounts.toSortedMap()}")
    println("       破产总计 $totalBankrupt 人次，最大回合数 $maxRoundsSeen，赢家分布 ${winnerCounts.size} 种")

    println("ALL ENGINE CHECKS PASSED")
}

private fun validateState(s: GameState, seed: Int, step: Int) {
    fun fail(msg: String): Nothing = error("seed=$seed step=$step seq=${s.seq}: $msg")
    val map = s.map()
    if (s.players.isEmpty() || s.players.size > MAX_PLAYERS) fail("玩家数量异常 ${s.players.size}")
    if (s.current !in s.players.indices) fail("current 越界 ${s.current}")
    if (!s.gameOver && s.players[s.current].bankrupt) fail("轮到已破产玩家 ${s.players[s.current].name}")
    if (s.owned.size != map.tileCount) fail("owned 长度 ${s.owned.size} != ${map.tileCount}")
    if (s.phase !in setOf("lobby", "awaitingRoll", "awaitingBuy", "awaitingDebt", "auction", "gameOver")) fail("未知阶段 ${s.phase}")
    if (s.phase == "awaitingBuy") {
        val idx = s.pendingPurchase ?: fail("awaitingBuy 缺少 pendingPurchase")
        val o = s.owned[idx]
        if (map.tile(idx).type != "property") fail("pendingPurchase 不是城市格 $idx")
        if (o.owner != null) fail("待购买城市已有主人：$idx -> ${o.owner}")
        if (s.players[s.current].bankrupt) fail("破产玩家待购买")
    }
    val ids = s.players.map { it.id }.toSet()
    if (ids.size != s.players.size) fail("玩家 id 重复")
    s.players.forEach { p ->
        if (p.cash < 0) fail("${p.name} 现金为负 ${p.cash}")
        if (p.pos !in 0 until map.tileCount) fail("${p.name} 位置越界 ${p.pos}")
        if (p.jailTurns !in 0..3) fail("${p.name} jailTurns 异常 ${p.jailTurns}")
        if (p.jailFree < 0) fail("${p.name} jailFree 为负")
        if (p.bankrupt && p.cash != 0) fail("${p.name} 已破产但现金 ${p.cash}")
        if (p.bankrupt && s.owned.any { it.owner == p.id }) fail("${p.name} 已破产但仍有地产")
        if (!p.bankrupt && p.colorIndex !in 0 until 12) fail("${p.name} 颜色越界 ${p.colorIndex}")
    }
    s.owned.forEachIndexed { idx, o ->
        val t = map.tile(idx)
        if (t.type != "property") {
            if (o.owner != null || o.houses != 0) fail("非城市格被占用 $idx")
        } else {
            if (o.owner != null && o.owner !in ids) fail("地产主人不存在 $idx -> ${o.owner}")
            if (o.owner == null && o.houses != 0) fail("无主地产上有建筑 $idx")
            if (o.houses !in 0..5) fail("建筑层数越界 $idx -> ${o.houses}")
            // 说明：机会卡「免费升房」允许在未集齐地区时出现建筑，因此不强制建筑必须属于垄断组
        }
    }
    if (s.freeParkingPot < 0) fail("奖池为负")
    if (s.round < 1) fail("回合数异常 ${s.round}")
    if (s.gameOver) {
        if (s.winnerId == null || s.winnerId !in ids) fail("gameOver 但无有效赢家")
        if (s.ranking.size != s.players.size) fail("ranking 不完整")
        if (s.ranking.toSet().size != s.players.size) fail("ranking 有重复")
        if (s.players.count { !it.bankrupt } > 1 && s.settings.maxRounds > 0 && s.round <= s.settings.maxRounds) {
            fail("多人存活却提前结束（回合 ${s.round}/${s.settings.maxRounds}）")
        }
    }
}

private fun directedTests() {
    val rng = Random(42)
    val map = MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
    // 1) 大厅人数上限 12 与设置更新
    var lobby = Engine.createLobby("1234", "host", "测试员", GameSettings(rollForOrder = false, startCash = 20000, maxRounds = 20, debug = true))
    repeat(11) {
        val r = Engine.applyLobbyAction(lobby, GameAction("addAI", playerId = "host"), rng)
        check(r.error == null) { "addAI 第 ${it + 1} 次失败：${r.error}" }
        lobby = r.state!!
    }
    val overflow = Engine.applyLobbyAction(lobby, GameAction("addAI", playerId = "host"), rng)
    check(overflow.error != null) { "满 12 人后应拒绝继续加人" }
    val rm = Engine.applyLobbyAction(lobby, GameAction("removeAI", playerId = "host", targetId = lobby.players.last().id), rng)
    check(rm.error == null && rm.state!!.players.size == 11)
    val upd = Engine.applyLobbyAction(rm.state!!, GameAction("updateSettings", playerId = "host", settings = GameSettings(rollForOrder = false, startCash = 30000, maxRounds = 0)), rng)
    check(upd.error == null && upd.state!!.settings.startCash == 30000 && upd.state!!.settings.maxRounds == 0)
    val guestTry = Engine.applyLobbyAction(upd.state!!, GameAction("addAI", playerId = "guest"), rng)
    check(guestTry.error != null) { "非房主不能添加电脑玩家" }

    // 2) 购买、集齐地区、建造条件
    val two = Engine.createLobby("2222", "p0", "甲", GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 30, debug = true)).let {
        Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
    }
    var st = Engine.applyLobbyAction(two, GameAction("start", playerId = "p0"), rng).state!!
    val g1 = map.groupTiles["sea"]!!
    // 未拥有的地产不能建造
    val earlyBuild = Engine.applyAction(st, GameAction("build", playerId = "p0", tile = g1[0]), rng)
    check(earlyBuild.error != null) { "未拥有地产不应允许建造" }
    // 单块自有城市即可建造（大富翁式），集齐地区后过路费 ×2
    run {
        val sSingle = st.deepCopy()
        sSingle.owned[g1[0]].owner = "p0"
        val b1 = Engine.applyAction(sSingle, GameAction("build", playerId = "p0", tile = g1[0]), rng)
        check(b1.error == null) { "拥有单块城市应允许建造：${b1.error}" }
        check(b1.state!!.owned[g1[0]].houses == 1)
        check(Engine.computeRent(b1.state!!, g1[0]) == map.tile(g1[0]).baseRent * RENT_MULT[1]) { "未集齐地区的单栋建筑租金错误" }

        val s = st.deepCopy()
        g1.forEach { s.owned[it].owner = "p0" }
        val fullRent = Engine.computeRent(s, g1[0])
        check(fullRent == map.tile(g1[0]).baseRent * 2) { "无建筑集齐地区租金应为 2 倍，实际 $fullRent" }
        val b = Engine.applyAction(s, GameAction("build", playerId = "p0", tile = g1[0]), rng)
        check(b.error == null) { "建造失败：${b.error}" }
        val s2 = b.state!!
        check(s2.owned[g1[0]].houses == 1)
        check(s2.players[0].cash == 25000 - map.group("sea")!!.houseCost)
        check(Engine.computeRent(s2, g1[0]) == map.tile(g1[0]).baseRent * RENT_MULT[1] * 2) { "集齐地区后 1 层建筑租金应为 2 倍地区加成" }
        var s3 = s2
        repeat(4) {
            val r = Engine.applyAction(s3, GameAction("build", playerId = "p0", tile = g1[0]), rng)
            check(r.error == null) { "连续建造失败：${r.error}" }
            s3 = r.state!!
        }
        check(s3.owned[g1[0]].houses == 5)
        val maxed = Engine.applyAction(s3, GameAction("build", playerId = "p0", tile = g1[0]), rng)
        check(maxed.error != null) { "5 级后不应继续建造" }
        check(Engine.computeRent(s3, g1[0]) == map.tile(g1[0]).baseRent * 20 * 2) { "地标酒店 + 地区加成租金错误" }
        // 拆除建筑返还一半
        val before = s3.players[0].cash
        val sell = Engine.applyAction(s3, GameAction("sellBuilding", playerId = "p0", tile = g1[0]), rng)
        check(sell.error == null) { "拆除失败：${sell.error}" }
        check(sell.state!!.players[0].cash == before + map.group("sea")!!.houseCost / 2)
        check(sell.state!!.owned[g1[0]].houses == 4)
        // 同一地区其他城市有建筑时仍可直接出售无建筑空地与建筑
        val sBreak = s.deepCopy()
        sBreak.owned[g1[0]].houses = 2
        val sellEmpty = Engine.applyAction(sBreak, GameAction("sellProperty", playerId = "p0", tile = g1[1]), rng)
        check(sellEmpty.error == null) { "空地产应可出售：${sellEmpty.error}" }
        val sellBuilt = Engine.applyAction(sBreak, GameAction("sellProperty", playerId = "p0", tile = g1[0]), rng)
        check(sellBuilt.error != null) { "有建筑的地产必须先拆建筑" }
        check(Engine.computeRent(sellEmpty.state!!, g1[0]) == map.tile(g1[0]).baseRent * RENT_MULT[2])
    }

    // 3) 固定骰子、经过起点工资、购买决定、双数追加回合
    run {
        val s = st.deepCopy()
        val startCash = s.players[0].cash
        // 甲在 51 号格（旅行税），固定掷 3 -> 经过起点到 2 号格（东南亚河内）
        s.players[0].pos = 51
        s.forcedDiceSum = 3
        val r = Engine.applyAction(s, GameAction("roll", playerId = "p0"), rng)
        check(r.error == null) { "固定骰子投掷失败：${r.error}" }
        val ns = r.state!!
        val moveEv = r.events.firstOrNull { it.type == "move" }
        check(moveEv?.path == listOf(0, 1, 2)) { "移动路径错误：${moveEv?.path}" }
        check(moveEv?.bonus == true) { "经过起点应标记 bonus" }
        check(ns.phase == "awaitingBuy" && ns.pendingPurchase == 2) { "落地无主城市应进入购买阶段" }
        check(ns.players[0].cash == startCash + 3000) { "经过起点工资结算错误 cash=${ns.players[0].cash}" }
        // 非当前玩家不能购买
        val spoof = Engine.applyAction(ns, GameAction("buy", playerId = ns.players[1].id), rng)
        check(spoof.error != null) { "非当前玩家不应能购买" }
        val buy = Engine.applyAction(ns, GameAction("buy", playerId = "p0"), rng)
        check(buy.error == null) { "购买失败：${buy.error}" }
        val bs = buy.state!!
        check(bs.owned[2].owner == "p0")
        check(bs.phase == "awaitingRoll" && bs.current == 1) { "未掷双数购买后应轮到下一位" }
    }
    // 双数追加回合
    run {
        val s = st.deepCopy()
        s.players[0].pos = 30
        // 用两张相同点数：10 -> 5+5
        s.forcedDiceSum = 10
        val r = Engine.applyAction(s, GameAction("roll", playerId = "p0"), usingDoubles(rng))
        // 5+5 双数，若落在可购买城市则先处于 awaitingBuy，需要处理
        var ns = r.state!!
        check(r.events.firstOrNull { it.type == "dice" }?.dice == listOf(5, 5))
        if (ns.phase == "awaitingBuy") {
            val pass = Engine.applyAction(ns, GameAction("pass", playerId = "p0"), rng)
            check(pass.error == null)
            ns = pass.state!!
        }
        if (!ns.gameOver) {
            check(ns.current == 0 && ns.phase == "awaitingRoll") { "掷出双数后应仍由当前玩家行动 current=${ns.current} phase=${ns.phase}" }
        }
    }

    // 4) 监狱：缴纳保释金 / 三次未双数强制付款
    run {
        val s = st.deepCopy()
        s.players[0].pos = map.jailIndex()
        s.players[0].inJail = true
        s.players[0].jailTurns = 0
        val cash = s.players[0].cash
        val bail = Engine.applyAction(s, GameAction("payBail", playerId = "p0"), rng)
        check(bail.error == null) { "保释失败：${bail.error}" }
        check(!bail.state!!.players[0].inJail && bail.state!!.players[0].cash == cash - map.bailCost)
        check(bail.state!!.freeParkingPot == map.bailCost)
    }
    run {
        // 第三次未掷出双数：强制付款并移动
        val s = st.deepCopy()
        s.players[0].pos = map.jailIndex()
        s.players[0].inJail = true
        s.players[0].jailTurns = 2
        // 用计数随机让 (1,1) 以外的点数出现；直接构造 d1!=d2 的骰子难以控制，改为重复尝试直到 not double
        var tries = 0
        while (tries++ < 30) {
            val rr = Engine.applyAction(s, GameAction("roll", playerId = "p0"), Random(tries * 31 + 7))
            val ev = rr.events.firstOrNull { it.type == "dice" }!!
            val d = ev.dice!!
            if (d[0] != d[1]) {
                val ns = rr.state!!
                check(!ns.players[0].inJail) { "第三次关押后应强制出狱" }
                check(rr.events.any { it.type == "money" && it.reason == "保释金" && it.delta == -map.bailCost }) { "第三次应强制扣保释金" }
                check(rr.events.any { it.type == "jailRelease" && it.reason == "forced" })
                break
            }
        }
        check(tries < 30) { "未能构造非双数骰子" }
    }

    // 5) 免罪卡
    run {
        val s = st.deepCopy()
        s.players[0].pos = map.jailIndex()
        s.players[0].inJail = true
        s.players[0].jailFree = 1
        val r = Engine.applyAction(s, GameAction("useJailFree", playerId = "p0"), rng)
        check(r.error == null) { "免罪卡失败：${r.error}" }
        check(!r.state!!.players[0].inJail && r.state!!.players[0].jailFree == 0)
    }

    // 6) 自动变卖与破产
    run {
        val s = st.deepCopy()
        g1.forEach { s.owned[it].owner = "p0" }
        s.players[0].cash = 100
        // 让乙踩到甲的地，甲收租没事；测试甲缴纳高额税
        s.players[0].pos = 12 // 所得税 1500
        s.forcedDiceSum = 2 // 12+2=14 -> 14 号中东城市
        // 先直接付款测试：用 debug 扣款 5000
        s.players[0].cash = 300
        val r = Engine.applyAction(s, GameAction("debugCash", playerId = "p0", amount = -5000), rng)
        check(r.error == null) { "测试扣款失败：${r.error}" }
        val ns = r.state!!
        check(ns.players[0].bankrupt) { "资不抵债应破产" }
        check(ns.owned.none { it.owner == "p0" }) { "破产后地产应回归银行" }
        check(ns.owned.all { it.houses == 0 }) { "破产后建筑应清空" }
        // 买家不足但资产足够：自动卖楼不破产
        val s2 = st.deepCopy()
        g1.forEach { s2.owned[it].owner = "p0" }
        s2.owned[g1[0]].houses = 4
        s2.players[0].cash = 2500
        val r2 = Engine.applyAction(s2, GameAction("debugCash", playerId = "p0", amount = -3000), rng)
        check(r2.error == null)
        val ns2 = r2.state!!
        check(!ns2.players[0].bankrupt) { "有资产时不应直接破产" }
        check(r2.events.any { it.type == "sellBuilding" } || ns2.owned[g1[0]].houses < 4) { "应触发自动拆楼" }
        check(ns2.players[0].cash >= 0)
    }

    // 7) 回合上限结算
    run {
        var s = Engine.createLobby("3333", "p0", "甲", GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 10)).let {
            Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
        }
        s = Engine.applyLobbyAction(s, GameAction("start", playerId = "p0"), rng).state!!
        var guard = 0
        while (!s.gameOver && guard++ < 5000) {
            val a = Engine.chooseAIAction(s) ?: break
            val r = Engine.applyAction(s, a, rng)
            check(r.error == null) { "回合上限对局失败：${r.error}" }
            s = r.state!!
            validateState(s, 0, guard)
        }
        check(s.gameOver) { "达到回合上限后应结束" }
        check(s.round == 11) { "应在第 11 回合开始时结算（round=${s.round}）" }
        check(s.ranking.first() == s.winnerId)
    }

    // 8) 房主发起对局校验
    run {
        val solo = Engine.createLobby("4444", "p0", "独行", GameSettings(rollForOrder = false, ))
        val r = Engine.applyLobbyAction(solo, GameAction("start", playerId = "p0"), rng)
        check(r.error != null) { "单人无电脑玩家时不应开局" }
    }

    println("[PASS] 定向规则用例：人数上限/设置、购买、垄断租金、建楼/酒店/拆除、双数与额外回合、监狱与保释、免罪卡、自动变卖与破产、回合上限")
}

/** 生成一个尽量让下一对随机数为双数的 RNG 包装（仅用于测试双数逻辑）。 */
private fun usingDoubles(base: Random): Random = object : Random() {
    override fun nextBits(bitCount: Int): Int = base.nextBits(bitCount)
    override fun nextInt(until: Int): Int = if (until == 7) 4 else base.nextInt(until)
}