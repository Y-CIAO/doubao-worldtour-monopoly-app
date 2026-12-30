package com.doubao.worldtour.sim

import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.YunnanLoopMap
import kotlin.random.Random

/**
 * 云南小环线（快局地图）自检：
 * 1) 契约校验与格数 / 地区 / 城市数；
 * 2) 按地图推荐设置（初始资金 ¥10,000、20 回合上限）跑 3 人 / 4 人各 30 局全自动对局，
 *    统计每局掷骰次数、回合数、破产结束 vs 回合到点结束的比例——用来确认「3–4 人约 1 小时能玩完」。
 *    估算口径：真人每步（掷骰 + 看动画 + 买地决策）约 15 秒，4 人局 1 回合 ≈ 1 分钟。
 */
fun main() {
    val map = MapRegistry.byId(YunnanLoopMap.MAP_ID)
    val errs = MapRegistry.validate(map)
    check(errs.isEmpty()) { "云南小环线校验失败：$errs" }
    check(map.tiles.size == 28 && map.groups.size == 8 && map.propertyCount == 16) {
        "云南小环线格数/地区/城市数不符：${map.tiles.size}/${map.groups.size}/${map.propertyCount}"
    }
    check(map.groups.all { (map.groupTiles[it.id]?.size ?: 0) == 2 }) { "每个地区应为 2 座城市（快局：好集齐）" }
    check(map.tiles.filter { it.type == "property" }.all { it.baseRent == it.price / 10 }) { "云南小环线过路费应为地价的 10%" }
    check(map.chanceCards.size == 14 && map.destinyCards.size == 14) { "云南小环线机会/命运应各 14 张" }
    check(map.defaultStartCash == 10000 && map.defaultMaxRounds == 20) { "快局默认设置不符" }
    check(MapRegistry.all().size == 4) { "地图注册中心应有 4 张地图" }

    for (players in intArrayOf(3, 4)) {
        val games = 30
        var sumTurns = 0
        var sumRolls = 0
        var sumRounds = 0
        var bankruptEnd = 0
        var maxTurns = 0
        for (g in 0 until games) {
            val rng = Random(9000L + players * 100L + g)
            var st = Engine.createLobby(
                "8888", "host", "测试员",
                GameSettings(rollForOrder = false, mapId = map.id, startCash = map.defaultStartCash, maxRounds = map.defaultMaxRounds)
            )
            repeat(players - 1) {
                st = Engine.applyLobbyAction(st, GameAction("addAI", playerId = "host"), rng).state!!
            }
            st = Engine.applyLobbyAction(st, GameAction("start", playerId = "host"), rng).state!!
            var guard = 0
            var rolls = 0
            var lastRound = 1
            while (!st.gameOver && guard < 60000) {
                val act = Engine.chooseAIAction(st) ?: break
                if (act.type == "roll") rolls++
                val r = Engine.applyAction(st, act, rng)
                check(r.error == null) { "$players 人第 $g 局出错：${r.error}" }
                st = r.state!!
                lastRound = maxOf(lastRound, st.round)
                guard++
            }
            check(st.gameOver) { "$players 人第 $g 局未在步数上限内结束" }
            check(st.players.none { it.cash < 0 }) { "$players 人第 $g 局出现负现金" }
            val alive = st.players.count { !it.bankrupt }
            if (alive <= 1) bankruptEnd++
            sumTurns += guard
            sumRolls += rolls
            sumRounds += lastRound
            maxTurns = maxOf(maxTurns, guard)
        }
        val avgTurns = sumTurns / games
        val avgRolls = sumRolls / games
        val avgRounds = sumRounds.toDouble() / games
        // 按真人每步约 15 秒估算一局时长
        val estMinutes = avgTurns * 15 / 60
        println(
            "[PASS] 云南小环线 · $players 人 × $games 局：平均 $avgRounds 回合 / $avgTurns 步（其中掷骰 $avgRolls 次），" +
                "约 $estMinutes 分钟/局；打崩对手结束 $bankruptEnd 局，回合到点结算 ${games - bankruptEnd} 局；单局最多 $maxTurns 步"
        )
        check(estMinutes <= 75) { "$players 人局估算时长 $estMinutes 分钟偏长，应控制在 1 小时左右" }
    }
    println("已注册地图：${MapRegistry.all().joinToString { "${it.name}(${it.tileCount}格, 默认¥${it.defaultStartCash}/${it.defaultMaxRounds}回合)" }}")
    println("YUNNAN SIM DONE")
}