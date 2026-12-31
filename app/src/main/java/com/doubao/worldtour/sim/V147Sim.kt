package com.doubao.worldtour.sim

import com.doubao.worldtour.game.DebtInfo
import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.PLAYER_COLORS
import com.doubao.worldtour.game.SaleBreakdown
import kotlin.random.Random

/**
 * v1.4.7 回归自检：
 * 1) 售地给债主时成交价优先抵扣欠款，现金部分才由买家支付；
 * 2) 联机/大厅自定义颜色（房主带颜色、访客带颜色、可重色校验与游戏内改色）；
 * 3) 建房后可收过路费的预览计算与正式结算一致。
 */
fun main() {
    val rng = Random(20261231)
    val map = MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
    val tileA = map.tiles.first { it.type == "property" }.index
    val tileB = map.tiles.first { it.type == "property" && it.index != tileA }.index

    fun baseGame(aIsAI: Boolean = false, buyerCash: Int = 2000): GameState {
        var lob = Engine.createLobby(
            "V147-$aIsAI-$buyerCash", "a", "甲",
            GameSettings(rollForOrder = false, mapId = map.id, startCash = 25000, maxRounds = 30, debug = false, buildRule = "free", diceCount = 1)
        )
        lob = Engine.addHumanToLobby(lob, "b", "乙")!!
        if (aIsAI) lob = Engine.applyLobbyAction(lob, GameAction("addAI", playerId = "a"), rng).state!!
        val st = Engine.applyLobbyAction(lob, GameAction("start", playerId = "a"), rng).state!!
        st.phase = "awaitingDebt"
        st.current = 0
        st.pendingExtraRoll = false
        st.pendingBuildTile = null
        st.players[0].cash = 100
        st.players[1].cash = buyerCash
        return st
    }

    fun debtState(amount: Int, buyerCash: Int, backup: Boolean): GameState {
        val st = baseGame(buyerCash = buyerCash)
        st.owned[tileA].owner = "a"; st.owned[tileA].houses = 0
        if (backup) { st.owned[tileB].owner = "a"; st.owned[tileB].houses = 0 }
        st.pendingDebt = DebtInfo(debtorId = "a", payeeId = "b", payeeName = "乙", amount = amount, reason = "测试欠款", kind = "player")
        return st
    }

    // 1) 成交价 = 欠款：全部抵扣，债主不出现金，欠款清零
    run {
        val st = debtState(amount = 3000, buyerCash = 2000, backup = true)
        val split = Engine.saleBreakdown(st, "a", "b", 3000)
        check(split.offset == 3000 && split.cash == 0 && split.remainingDebt == 0) { "拆分错误：$split" }
        val offer = Engine.applyAction(st, GameAction("proposeSale", playerId = "a", tile = tileA, value = 3000, targetId = "b"), rng)
        check(offer.error == null) { "欠款抵扣应允许要价 3000（买家现金仅 2000）：${offer.error}" }
        val so = offer.state!!
        check(so.pendingTrade?.cashPart == 0 && so.pendingTrade?.offsetPart == 3000) { "报价拆分应存入 TradeOffer：${so.pendingTrade}" }
        val acc = Engine.applyAction(so, GameAction("respondTrade", playerId = "b", value = 1), rng)
        check(acc.error == null) { "买家同意失败：${acc.error}" }
        val s = acc.state!!
        check(s.owned[tileA].owner == "b" && s.owned[tileA].houses == 0) { "成交后地产应净地过户给买家" }
        check(s.pendingDebt == null && s.phase == "awaitingRoll") { "欠款应全部抵扣并结清：debt=${s.pendingDebt} phase=${s.phase}" }
        check(s.players[0].cash == 100) { "卖家不应多出现金：${s.players[0].cash}" }
        check(s.players[1].cash == 2000) { "债主现金不应减少：${s.players[1].cash}" }
        check(acc.events.any { it.type == "debtOffset" && it.amount == 3000 }) { "应发 debtOffset 事件" }
    }

    // 2) 成交价 > 欠款：先抵扣全部欠款，剩余由买家现金支付
    run {
        val st = debtState(amount = 3000, buyerCash = 2000, backup = true)
        val split = Engine.saleBreakdown(st, "a", "b", 3500)
        check(split.offset == 3000 && split.cash == 500 && split.remainingDebt == 0) { "拆分错误：$split" }
        val offer = Engine.applyAction(st, GameAction("proposeSale", playerId = "a", tile = tileA, value = 3500, targetId = "b"), rng)
        check(offer.error == null) { "${offer.error}" }
        val so = offer.state!!
        val acc = Engine.applyAction(so, GameAction("respondTrade", playerId = "b", value = 1), rng)
        check(acc.error == null) { "${acc.error}" }
        val s = acc.state!!
        check(s.owned[tileA].owner == "b" && s.pendingDebt == null && s.phase == "awaitingRoll") { "应成交并结清：${s.phase} ${s.pendingDebt}" }
        check(s.players[0].cash == 100 + 500) { "卖家只应收到现金部分 500，实际 ${s.players[0].cash}" }
        check(s.players[1].cash == 2000 - 500) { "买家现金应扣 500，实际 ${s.players[1].cash}" }
    }

    // 3) 成交价 < 欠款：全部抵扣，剩余欠款继续筹钱；卖家仍保留另一块地不会立刻破产
    run {
        val st = debtState(amount = 3000, buyerCash = 100, backup = true)
        val offer = Engine.applyAction(st, GameAction("proposeSale", playerId = "a", tile = tileA, value = 2000, targetId = "b"), rng)
        check(offer.error == null) { "${offer.error}" }
        val acc = Engine.applyAction(offer.state!!, GameAction("respondTrade", playerId = "b", value = 1), rng)
        check(acc.error == null) { "${acc.error}" }
        val s = acc.state!!
        check(s.owned[tileA].owner == "b") { "应过户" }
        check(s.phase == "awaitingDebt" && s.pendingDebt?.amount == 1000) { "应剩 1000 欠款继续筹钱：phase=${s.phase} debt=${s.pendingDebt}" }
        check(s.players[0].cash == 100 && s.players[1].cash == 100) { "双方均不出现金：a=${s.players[0].cash} b=${s.players[1].cash}" }
    }

    // 4) 超出「欠款 + 买家现金」上限必须拒绝
    run {
        val st = debtState(amount = 3000, buyerCash = 100, backup = true)
        val split = Engine.saleBreakdown(st, "a", "b", 3101)
        check(split.offset == 3000 && split.cash == 101) { "拆分错误：$split" }
        val bad = Engine.applyAction(st, GameAction("proposeSale", playerId = "a", tile = tileA, value = 3101, targetId = "b"), rng)
        check(bad.error != null) { "超过上限应被拒绝" }
        val ok = Engine.applyAction(st, GameAction("proposeSale", playerId = "a", tile = tileA, value = 3100, targetId = "b"), rng)
        check(ok.error == null) { "上限值 3100 应允许：${ok.error}" }
    }

    // 5) AI 买家也按优先抵扣：AI 现金不因抵扣部分减少
    run {
        var lob = Engine.createLobby(
            "V147-AI", "a", "甲",
            GameSettings(rollForOrder = false, mapId = map.id, startCash = 25000, maxRounds = 30, debug = false, buildRule = "free", diceCount = 1)
        ).let { Engine.applyLobbyAction(it, GameAction("addAI", playerId = "a"), rng).state!! }
        val st = Engine.applyLobbyAction(lob, GameAction("start", playerId = "a"), rng).state!!
        val ai = st.players.first { it.isAI }
        val ask = map.tile(tileA).price
        st.phase = "awaitingDebt"; st.current = 0; st.players[0].cash = 100; ai.cash = 100
        st.owned[tileA].owner = "a"; st.owned[tileB].owner = "a"
        st.pendingDebt = DebtInfo(debtorId = "a", payeeId = ai.id, payeeName = ai.name, amount = ask, reason = "测试欠款", kind = "player")
        val r = Engine.applyAction(st, GameAction("proposeSale", playerId = "a", tile = tileA, value = ask, targetId = ai.id), rng)
        check(r.error == null) { "${r.error}" }
        val s = r.state!!
        check(s.owned[tileA].owner == ai.id && s.pendingDebt == null && s.phase == "awaitingRoll") { "AI 应同意并结清：owner=${s.owned[tileA].owner} debt=${s.pendingDebt} phase=${s.phase}" }
        check(s.players.first { it.id == ai.id }.cash == 100) { "AI 现金只支付现金部分（0）：${s.players.first { it.id == ai.id }.cash}" }
    }

    // 6) 联机 / 大厅自定义颜色
    run {
        var lob = Engine.createLobby("COL1", "a", "房主", GameSettings(rollForOrder = false), hostColor = 5)
        check(lob.players[0].colorIndex == 5) { "房主应使用自定义颜色 5：${lob.players[0].colorIndex}" }
        lob = Engine.addHumanToLobby(lob, "b", "乙", 5)!!
        check(lob.players[1].colorIndex != 5) { "已被占用的颜色不能重复，应自动分配其他颜色" }
        lob = Engine.addHumanToLobby(lob, "c", "丙", 7)!!
        check(lob.player("c")?.colorIndex == 7) { "访客带颜色 7 应生效" }
        val setOk = Engine.applyLobbyAction(lob, GameAction("setColor", playerId = "b", value = 8), rng)
        check(setOk.error == null && setOk.state!!.player("b")?.colorIndex == 8) { "玩家应能改自己的颜色：${setOk.error}" }
        val setBad = Engine.applyLobbyAction(lob, GameAction("setColor", playerId = "b", value = 5), rng)
        check(setBad.error != null) { "不能选择别人已用的颜色" }
        val setBad2 = Engine.applyLobbyAction(lob, GameAction("setColor", playerId = "b", value = PLAYER_COLORS.size), rng)
        check(setBad2.error != null) { "越界颜色应被拒绝" }
        val hostSet = Engine.applyLobbyAction(lob, GameAction("setColor", playerId = "a", value = 9), rng)
        check(hostSet.error == null && hostSet.state!!.player("a")?.colorIndex == 9) { "房主也应能改自己的颜色" }
    }

    // 7) 建房后可收过路费预览 = 建成后的正式过路费
    run {
        val st = baseGame(buyerCash = 25000)
        st.phase = "awaitingRoll"; st.pendingDebt = null
        st.owned[tileA].owner = "a"; st.owned[tileA].houses = 2
        val cur = Engine.computeRentAt(st, tileA, 2)
        check(cur == Engine.computeRent(st, tileA)) { "computeRentAt 当前等级应与 computeRent 一致：$cur vs ${Engine.computeRent(st, tileA)}" }
        val after = Engine.computeRentAt(st, tileA, 3)
        st.owned[tileA].houses = 3
        check(after == Engine.computeRent(st, tileA)) { "建房后预览应与正式结算一致：$after vs ${Engine.computeRent(st, tileA)}" }
        check(after >= cur) { "建房后过路费不应降低：$cur -> $after" }
    }

    println("[PASS] v1.4.7 欠款售地优先抵扣（等额/超额/不足/上限拒绝/AI 同步）· 联机自定义颜色（房主/访客/改色/重色校验）· 建房后过路费预览与结算一致")
}
