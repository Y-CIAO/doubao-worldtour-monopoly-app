package com.doubao.worldtour.sim

import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.ZhaotongTourMap
import kotlin.random.Random

/**
 * 昭通之旅（48 格）自检：
 * 1) 契约、格数、11 县 × 3 格、3 座水电站分置、同县错开 2–6 格、价格梯度；
 * 2) 单骰 / 双骰、水电站过路费（每点 ¥150 × 点数 × 持站系数）；
 * 3) 3 人 / 4 人各 20 局全自动对局，检查无负现金、能正常结束。
 */
fun main() {
    val map = MapRegistry.byId(ZhaotongTourMap.MAP_ID)
    val errs = MapRegistry.validate(map)
    check(errs.isEmpty()) { "昭通之旅校验失败：$errs" }
    check(map.tiles.size == 48) { "昭通之旅应为 48 格，实际 ${map.tiles.size}" }
    check(map.groups.size == 11) { "应有 11 个县市区，实际 ${map.groups.size}" }
    check(map.groups.all { (map.groupTiles[it.id]?.size ?: 0) == 3 }) { "每个县市区应有 3 处地产" }
    check(map.propertyCount == 33) { "应有 33 处县市地产，实际 ${map.propertyCount}" }
    check(map.chanceCards.size == 14 && map.destinyCards.size == 14) { "机会/命运应各 14 张" }
    check(map.tiles.filter { it.type == "property" }.all { it.baseRent == it.price / 10 }) { "过路费应为地价 10%" }

    val stations = map.tiles.filter { it.type == "station" }
    check(stations.size == 3) { "应有 3 座水电站" }
    check(stations.all { it.price == 2600 && it.baseRent == 150 }) { "水电站应统一 ¥2600 / 每点 ¥150" }
    val sIdx = stations.map { it.index }.sorted()
    check(sIdx.zipWithNext().all { (a, b) -> b - a >= 3 } && sIdx.first() > 12) { "水电站不能放一起：$sIdx" }

    for (g in map.groups) {
        val idx = map.groupTiles[g.id]!!.sorted()
        val gaps = idx.zipWithNext { a, b -> b - a }
        check(gaps.all { it in 2..6 }) { "${g.name} 同县地块间隔应为 2–6 格：$idx" }
    }
    val prices = map.tiles.filter { it.type == "property" }.map { it.price }
    check(prices.min() == 800 && prices.max() == 4300) { "地价范围应为 800–4300：${prices.min()}..${prices.max()}" }
    check(prices.count { it >= 3500 } >= 2) { "应有 2–3 处超高地价" }

    // 水电站过路费系数
    val rng0 = Random(1)
    var st0 = Engine.createLobby("1", "h", "甲", GameSettings(rollForOrder = false, mapId = map.id))
    st0 = Engine.applyLobbyAction(st0, GameAction("addAI", playerId = "h"), rng0).state!!
    st0 = Engine.applyLobbyAction(st0, GameAction("addAI", playerId = "h"), rng0).state!!
    st0 = Engine.applyLobbyAction(st0, GameAction("start", playerId = "h"), rng0).state!!
    val stOwned = st0.deepCopy()
    val a = stOwned.players[0].id
    stOwned.owned[sIdx[0]].owner = a
    check(Engine.computeStationRent(stOwned, sIdx[0], 7) == 150 * 7) { "1 座水电站过路费错误" }
    stOwned.owned[sIdx[1]].owner = a
    check(Engine.computeStationRent(stOwned, sIdx[0], 8) == 150 * 8 * 125 / 100) { "2 座水电站过路费错误" }
    stOwned.owned[sIdx[2]].owner = a
    check(Engine.computeStationRent(stOwned, sIdx[2], 10) == 150 * 10 * 150 / 100) { "3 座水电站过路费错误" }
    check(Engine.computeRent(stOwned, sIdx[0]) == 0) { "水电站不参与普通过路费" }

    // 单骰对局
    run {
        val rng = Random(77)
        var st = Engine.createLobby("2", "h", "单骰", GameSettings(rollForOrder = false, mapId = map.id, diceCount = 1))
        st = Engine.applyLobbyAction(st, GameAction("addAI", playerId = "h"), rng).state!!
        st = Engine.applyLobbyAction(st, GameAction("start", playerId = "h"), rng).state!!
        val r = Engine.applyAction(st, GameAction("roll", playerId = st.players[0].id), rng)
        check(r.error == null) { "单骰掷骰失败：${r.error}" }
        val d = r.state!!.dice
        check(d.size == 1 && d[0] in 1..6) { "单骰点数异常：$d" }
    }

    for (players in intArrayOf(3, 4)) {
        val games = 20
        var sumTurns = 0
        var sumRounds = 0
        var bankruptEnd = 0
        for (g in 0 until games) {
            val rng = Random(12000L + players * 100L + g)
            var st = Engine.createLobby(
                "9999", "host", "测试员",
                GameSettings(rollForOrder = false, mapId = map.id, startCash = map.defaultStartCash, maxRounds = map.defaultMaxRounds)
            )
            repeat(players - 1) { st = Engine.applyLobbyAction(st, GameAction("addAI", playerId = "host"), rng).state!! }
            st = Engine.applyLobbyAction(st, GameAction("start", playerId = "host"), rng).state!!
            var guard = 0
            var lastRound = 1
            while (!st.gameOver && guard < 80000) {
                val act = Engine.chooseAIAction(st) ?: break
                val r = Engine.applyAction(st, act, rng)
                check(r.error == null) { "$players 人第 $g 局出错（${act.type}）：${r.error}" }
                st = r.state!!
                lastRound = maxOf(lastRound, st.round)
                guard++
            }
            check(st.gameOver) { "$players 人第 $g 局未在步数上限内结束" }
            check(st.players.none { it.cash < 0 }) { "$players 人第 $g 局出现负现金" }
            check(st.players.none { it.isAI && it.cash > 10_000_000 }) { "现金异常膨胀" }
            if (st.players.count { !it.bankrupt } <= 1) bankruptEnd++
            sumTurns += guard
            sumRounds += lastRound
        }
        val avgTurns = sumTurns / games
        val avgRounds = sumRounds.toDouble() / games
        println("[PASS] 昭通之旅 · $players 人 × $games 局：平均 $avgRounds 回合 / $avgTurns 步，打崩结束 $bankruptEnd 局")
    }

    // 新卡效果全部出现在四张地图里
    val newFx = setOf("perHouseLose", "perHouseGain", "stealFromRichest", "donateToPoorest", "rentShield",
        "salaryDouble", "extraRoll", "nearestUnowned", "giftJailFree", "swapPosition")
    for (m in MapRegistry.all()) {
        val fx = (m.chanceCards + m.destinyCards).map { it.effect }.toSet()
        check(fx.containsAll(newFx)) { "${m.name} 缺少新卡效果：${newFx - fx}" }
        check(m.chanceCards.size == 14 && m.destinyCards.size == 14) { "${m.name} 机会/命运应各 14 张" }
        check(m.chanceCards.map { it.id }.toSet().size + m.destinyCards.map { it.id }.toSet().size == 28) { "${m.name} 卡牌 id 重复" }
    }
    println("已注册地图：${MapRegistry.all().joinToString { "${it.name}(${it.tileCount}格)" }}")
    println("ZHAOTONG SIM DONE")
}
