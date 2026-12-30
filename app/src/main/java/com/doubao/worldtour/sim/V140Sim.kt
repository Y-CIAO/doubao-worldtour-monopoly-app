package com.doubao.worldtour.sim

import com.doubao.worldtour.game.AuctionState
import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.ZhaotongTourMap
import kotlin.random.Random

/**
 * v1.4.0 新功能回归自检：单骰、水电站、手动变现欠债、拍卖、求购、任意时刻破产。
 */
private fun hostLobby(mapId: String, settings: GameSettings = GameSettings(rollForOrder = false, mapId = mapId), rng: Random): com.doubao.worldtour.game.GameState {
    var st = Engine.createLobby("7777", "h1", "甲", settings)
    st = Engine.addHumanToLobby(st, "h2", "乙")!!
    st = Engine.addHumanToLobby(st, "h3", "丙")!!
    return Engine.startGame(st, rng).state!!
}

fun main() {
    val rng = Random(20261226)
    val map = MapRegistry.byId(ZhaotongTourMap.MAP_ID)

    // ---------- 1. 单骰：只有 1 颗骰子，不设双数 ----------
    run {
        var st = hostLobby(map.id, GameSettings(rollForOrder = false, mapId = map.id, diceCount = 1, debug = true), rng)
        check(st.dice == listOf(1)) { "单骰初始骰子视图应为 1 颗：${st.dice}" }
        st.owned[6].owner = "h1"   // 6 号格已有主，落地只付租，便于验证“掷 6 点也不会再掷”
        st = Engine.applyAction(st, GameAction("debugDice", playerId = "h1", value = 6), rng).state!!
        val r = Engine.applyAction(st, GameAction("roll", playerId = "h1"), rng)
        check(r.error == null) { "单骰掷骰失败：${r.error}" }
        val s = r.state!!
        check(s.dice == listOf(6)) { "单骰 6 点异常：${s.dice}" }
        check(r.events.none { it.type == "extraRoll" }) { "单骰不设双数：不应出现再掷一次事件" }
        check(s.pendingExtraRoll.not()) { "单骰 6 点不应标记再掷" }
        check(s.players[0].doublesCount == 0) { "单骰不应累计双数次数" }
        check(s.phase == "awaitingRoll" && s.current == 1) { "单骰掷完应直接轮到下一位，实际 phase=${s.phase} current=${s.current}" }
        val bad = Engine.applyAction(s, GameAction("debugDice", playerId = "h2", value = 12), rng)
        check(bad.error != null) { "单骰不允许固定 12 点" }
        // 单骰监狱：掷出任何点数都不会越狱，服刑计数 +1
        var sj = hostLobby(map.id, GameSettings(rollForOrder = false, mapId = map.id, diceCount = 1, debug = true), rng)
        sj.players[0].inJail = true
        sj.players[0].pos = map.jailIndex()
        sj.forcedDiceSum = 6
        val rj = Engine.applyAction(sj, GameAction("roll", playerId = "h1"), rng)
        check(rj.error == null) { rj.error!! }
        val js = rj.state!!
        check(js.players[0].inJail && js.players[0].jailTurns == 1) { "单骰监狱掷 6 点不应越狱：inJail=${js.players[0].inJail} turns=${js.players[0].jailTurns}" }
        check(rj.events.none { it.type == "jailRelease" }) { "单骰不应有双数越狱" }
        println("[PASS] 单骰：1 颗骰子、不设双数（6 点不再掷 / 不累计双数 / 不能双数越狱）")
    }

    // ---------- 2. 水电站（昭通） ----------
    run {
        val stations = map.tiles.filter { it.type == "station" }.map { it.index }
        var st = hostLobby(map.id, GameSettings(rollForOrder = false, mapId = map.id, debug = true), rng)
        // h1 买下 17 号水电站，h2 从 15 号出发走 2 步落到 17 号
        st.owned[17].owner = "h1"
        st.players[1].pos = 15
        st.current = 1
        st.dice = listOf(1, 1)
        st.forcedDiceSum = 2
        val before = st.players[1].cash
        val r = Engine.applyAction(st, GameAction("roll", playerId = "h2"), rng)
        check(r.error == null) { "水电站落地失败：${r.error}" }
        val ns = r.state!!
        val roll = r.events.firstOrNull { it.type == "stationRoll" }
        check(roll != null) { "落到水电站应触发投骰决定过路费：${r.events.map { it.type }}" }
        val pips = roll!!.amount ?: 0
        check(pips in 2..12) { "双骰水电站点数越界：$pips" }
        val expect = 150 * pips
        val paid = r.events.filter { it.type == "rent" && it.targetId == "h1" }.sumOf { it.value ?: 0 }
        check(paid == expect) { "水电站过路费应为 150×$pips=$expect，实际 $paid" }
        check(ns.players[1].cash == before - expect) { "付款方扣款不符" }
        check(stations.size == 3)
        // 关闭水电站开关 → 不收费
        var st2 = hostLobby(map.id, GameSettings(rollForOrder = false, mapId = map.id, stationEnabled = false, debug = true), rng)
        st2.owned[17].owner = "h1"
        st2.players[1].pos = 15
        st2.current = 1
        st2.forcedDiceSum = 2
        val before2 = st2.players[1].cash
        val r2 = Engine.applyAction(st2, GameAction("roll", playerId = "h2"), rng)
        check(r2.state!!.players[1].cash == before2) { "关闭水电站后不应收费" }
        check(r2.events.none { it.type == "stationRoll" }) { "关闭水电站后不应投骰" }
        // 用移动点数
        var st3 = hostLobby(map.id, GameSettings(rollForOrder = false, mapId = map.id, stationReroll = false, debug = true), rng)
        st3.owned[17].owner = "h1"
        st3.players[1].pos = 15
        st3.current = 1
        st3.forcedDiceSum = 2
        val r3 = Engine.applyAction(st3, GameAction("roll", playerId = "h2"), rng)
        check(r3.state!!.players[1].cash == st3.players[1].cash - 150 * 2) { "用移动点数应固定 2 点 → ¥300" }
    }

    // ---------- 3. 欠债手动变现 ----------
    run {
        var st = hostLobby(MapRegistry.DEFAULT_MAP_ID, GameSettings(rollForOrder = false, debug = true), rng)
        st.owned[5].owner = "h1"; st.owned[5].houses = 5      // 5 号格 5 层酒店
        val rent = Engine.computeRent(st, 5)
        check(rent > 1200) { "测试前提：租金应较高，实际 $rent" }
        st.players[1].cash = 100
        st.owned[3].owner = "h2"; st.owned[3].houses = 2      // h2 有一块 2 层楼的地可拆可卖
        val hc = st.map().group(st.map().tile(3).groupId)!!.houseCost
        st.players[1].pos = 3
        st.current = 1
        st.forcedDiceSum = 2                                  // 3 → 5
        val r = Engine.applyAction(st, GameAction("roll", playerId = "h2"), rng)
        check(r.error == null) { "落租金流程出错：${r.error}" }
        var s = r.state!!
        check(s.phase == "awaitingDebt") { "现金不足应进入 awaitingDebt，实际 ${s.phase}" }
        check(s.pendingDebt?.debtorId == "h2" && s.pendingDebt!!.amount == rent) { "欠款信息不符：${s.pendingDebt}" }
        val blocked = Engine.applyAction(s, GameAction("roll", playerId = "h1"), rng)
        check(blocked.error != null) { "欠债筹钱时其他人不应能操作" }
        // 拆一层
        val s1 = Engine.applyAction(s, GameAction("sellBuilding", playerId = "h2", tile = 3), rng)
        check(s1.error == null) { "欠债中拆楼失败：${s1.error}" }
        s = s1.state!!
        check(s.owned[3].houses == 1) { "应拆掉 1 层" }
        check(s.players[1].cash == 100 + hc / 2) { "拆楼应回收造价 50%" }
        if (s.players[1].cash < rent) check(s.phase == "awaitingDebt") { "未凑够应继续欠债" }
        // 自动变现兜底（卖光仍不足则自动破产）
        val s2 = Engine.applyAction(s, GameAction("debtAuto", playerId = "h2"), rng)
        check(s2.error == null) { "自动变现失败：${s2.error}" }
        s = s2.state!!
        check(s.phase != "awaitingDebt" && s.pendingDebt == null) { "自动变现后应离开欠债阶段" }
        check(s.players[1].cash >= 0 && s.players[0].cash >= 0) { "现金为负" }
        check(s.owned[3].owner == null) { "自动变现应卖掉无楼地产" }
        println("[PASS] 欠债手动变现 + 自动兜底：rent=$rent, 拆楼回收=${hc / 2}, 结束后 phase=${s.phase}, h2 破产=${s.players[1].bankrupt}, h1 收到=${s.players[0].cash - 25000}")
    }

    // ---------- 4. 拍卖 ----------
    run {
        var st = hostLobby(MapRegistry.DEFAULT_MAP_ID, rng = rng)
        st.owned[5].owner = "h1"; st.owned[5].houses = 2
        val hc = st.map().group(st.map().tile(5).groupId)!!.houseCost
        val cash1 = st.players[0].cash
        val cost = 1000
        val r0 = Engine.applyAction(st, GameAction("auctionStart", playerId = "h1", tile = 5, value = cost), rng)
        check(r0.error == null) { "发起拍卖失败：${r0.error}" }
        var s = r0.state!!
        val step = Engine.auctionStepFor(s, 5)
        check(s.phase == "auction" && s.auction != null) { "应进入拍卖阶段" }
        check(s.owned[5].houses == 0 && s.players[0].cash == cash1 + 2 * (hc / 2)) { "拍卖前应先拆完按 50% 返款" }
        check(s.auction!!.order == listOf("h2", "h3")) { "出价顺序应为 h2 → h3，实际 ${s.auction!!.order}" }
        // 非当前出价人不能出价
        check(Engine.applyAction(s, GameAction("auctionBid", playerId = "h3"), rng).error != null)
        // 拍卖中不能掷骰
        check(Engine.applyAction(s, GameAction("roll", playerId = "h1"), rng).error != null)
        // h2 出价 1000
        s = Engine.applyAction(s, GameAction("auctionBid", playerId = "h2"), rng).state!!
        check(s.auction!!.highBid == 1000 && s.auction!!.highBidder == "h2")
        // h3 加价到 1100
        s = Engine.applyAction(s, GameAction("auctionBid", playerId = "h3"), rng).state!!
        check(s.auction!!.highBid == 1000 + step && s.auction!!.highBidder == "h3") { "第二口应为 1000+步长$step，实际 ${s.auction!!.highBid}" }
        // h2 放弃 → 只剩 h3 → 成交
        s = Engine.applyAction(s, GameAction("auctionPass", playerId = "h2"), rng).state!!
        check(s.phase == "awaitingRoll" && s.auction == null) { "应成交并回到当前玩家掷骰阶段：${s.phase}" }
        check(s.owned[5].owner == "h3" && s.owned[5].houses == 0) { "地产应归 h3 且为净地" }
        check(s.players[2].cash == 25000 - (1000 + step) && s.players[0].cash == cash1 + 2 * (hc / 2) + (1000 + step)) { "成交金额不对" }
        // 流拍
        var st2 = hostLobby(MapRegistry.DEFAULT_MAP_ID, rng = rng)
        st2.owned[5].owner = "h1"
        st2 = Engine.applyAction(st2, GameAction("auctionStart", playerId = "h1", tile = 5, value = 800), rng).state!!
        st2 = Engine.applyAction(st2, GameAction("auctionPass", playerId = "h2"), rng).state!!
        st2 = Engine.applyAction(st2, GameAction("auctionPass", playerId = "h3"), rng).state!!
        check(st2.phase == "awaitingRoll" && st2.owned[5].owner == "h1") { "无人出价应流拍归原主" }
        println("[PASS] 拍卖：1010 起拍/加价/成交、流拍归原主、拍卖期间掷骰被拦截")
    }

    // ---------- 5. 求购 ----------
    run {
        var st = hostLobby(MapRegistry.DEFAULT_MAP_ID, rng = rng)
        st.owned[3].owner = "h2"; st.owned[3].houses = 2
        val hc = st.map().group(st.map().tile(3).groupId)!!.houseCost
        val def = Engine.defaultTradePrice(st, 3)
        check(def == st.map().tile(3).price + 2 * (hc / 2)) { "默认求购价应为地价 + 造价×层数×50%，实际 $def" }
        val price = 3000
        val r = Engine.applyAction(st, GameAction("proposeTrade", playerId = "h1", tile = 3, value = price), rng)
        check(r.error == null) { "发起求购失败：${r.error}" }
        var s = r.state!!
        check(s.pendingTrade?.toId == "h2" && s.pendingTrade!!.price == price)
        // 非地产主人不能回应
        check(Engine.applyAction(s, GameAction("respondTrade", playerId = "h3", value = 1), rng).error != null)
        // 主人同意：拆楼返款 + 过户
        val sellerCash = s.players[1].cash
        s = Engine.applyAction(s, GameAction("respondTrade", playerId = "h2", value = 1), rng).state!!
        check(s.owned[3].owner == "h1" && s.owned[3].houses == 0) { "同意后应先拆完房屋再过户为净地" }
        check(s.players[1].cash == sellerCash + price + 2 * (hc / 2)) { "卖家应收成交价 + 拆楼返款" }
        check(s.players[0].cash == 25000 - price) { "买家应扣成交价" }
        check(s.pendingTrade == null)
        // 拒绝
        var st2 = hostLobby(MapRegistry.DEFAULT_MAP_ID, rng = rng)
        st2.owned[3].owner = "h2"
        st2 = Engine.applyAction(st2, GameAction("proposeTrade", playerId = "h1", tile = 3, value = 1000), rng).state!!
        st2 = Engine.applyAction(st2, GameAction("respondTrade", playerId = "h2", value = 0), rng).state!!
        check(st2.pendingTrade == null && st2.owned[3].owner == "h2") { "拒绝后应保持原状" }
        println("[PASS] 求购：默认价=$def、同意先拆楼再过户、拒绝不变、非卖家不能回应")
    }

    // ---------- 6. 任意时刻主动破产 ----------
    run {
        var st = hostLobby(MapRegistry.DEFAULT_MAP_ID, rng = rng)
        st.owned[1].owner = "h3"; st.owned[2].owner = "h3"
        // 非当前回合（当前是 h1）玩家 h3 也能破产
        val r = Engine.applyAction(st, GameAction("declareBankrupt", playerId = "h3"), rng)
        check(r.error == null) { "非当前回合主动破产失败：${r.error}" }
        var s = r.state!!
        check(s.players[2].bankrupt && s.owned[1].owner == null && s.owned[2].owner == null) { "破产后应清空地产" }
        check(s.phase == "awaitingRoll" && s.current == 0) { "其他人回合不应被打断" }
        // 当前回合玩家破产 → 轮到下一位
        val r2 = Engine.applyAction(s, GameAction("declareBankrupt", playerId = "h1"), rng)
        check(r2.error == null) { "当前玩家主动破产失败：${r2.error}" }
        s = r2.state!!
        check(s.gameOver) { "只剩一人应立即结算" }
        check(s.winnerId == "h2")
        println("[PASS] 主动破产：非当前回合 / 当前回合 / 只剩一人立即结算")
    }

    // ---------- 7. 护身符 / 双倍工资券 ----------
    run {
        var s = hostLobby(map.id, GameSettings(rollForOrder = false, mapId = map.id, debug = true), rng)
        s.owned[47].owner = "h1"          // 昭阳·大山包（¥4300，过路费 ¥430）
        s.players[1].rentShield = 1
        s.players[1].pos = 45
        s.current = 1
        s.forcedDiceSum = 2               // 45 → 47
        val before = s.players[1].cash
        val rr = Engine.applyAction(s, GameAction("roll", playerId = "h2"), rng)
        check(rr.error == null) { rr.error!! }
        check(rr.state!!.players[1].rentShield == 0 && rr.state!!.players[1].cash == before) { "护身符应免除一次过路费并消耗" }
        check(rr.events.any { it.type == "shieldBlock" }) { "应有护身符生效事件" }
        // 双倍工资券：h2 停在 46 走 2 步经过起点，工资 ×2 并消耗
        var s2 = hostLobby(map.id, GameSettings(rollForOrder = false, mapId = map.id, debug = true), rng)
        s2.players[1].salaryDouble = true
        s2.players[1].pos = 46
        s2.current = 1
        s2.forcedDiceSum = 2
        val cashBefore = s2.players[1].cash
        val r2 = Engine.applyAction(s2, GameAction("roll", playerId = "h2"), rng)
        check(r2.error == null) { r2.error!! }
        val salary = Engine.startSalaryOf(s2)
        check(r2.state!!.players[1].salaryDouble.not()) { "双倍工资券应已消耗" }
        // 停在起点还会另得「起点停留奖励 ¥1000」
        check(r2.state!!.players[1].cash == cashBefore + salary * 2 + 1000) { "经过起点应领双倍工资 ${salary * 2} + 停留奖励 1000，实际增加 ${r2.state!!.players[1].cash - cashBefore}" }
        println("[PASS] 护身符免过路费、双倍工资券经过起点 ×2（¥${salary}→¥${salary * 2}）")
    }

    println("V140 SIM DONE")
}