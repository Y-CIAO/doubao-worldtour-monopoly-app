package com.doubao.worldtour.sim

import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.MapRegistry
import kotlin.random.Random

/** 中国之旅地图自检：契约校验 + 多局 12 人全自动对局。 */
fun main() {
    val china = MapRegistry.byId("china-tour")
    val errs = MapRegistry.validate(china)
    check(errs.isEmpty()) { "中国之旅校验失败：$errs" }
    check(china.tiles.size == 48 && china.groups.size == 10 && china.propertyCount == 30) {
        "中国之旅格数/地区/城市数不符：${china.tiles.size}/${china.groups.size}/${china.propertyCount}"
    }
    check(MapRegistry.all().size >= 2) { "地图注册中心应有至少两张图" }
    val games = 30
    var totalSteps = 0
    for (g in 0 until games) {
        val rng = Random(5000L + g)
        var st = Engine.createLobby("8888", "host", "测试员", GameSettings(rollForOrder = false, mapId = "china-tour", startCash = 25000, maxRounds = 30))
        repeat(11) {
            st = Engine.applyLobbyAction(st, GameAction("addAI", playerId = "host"), rng).state!!
        }
        st = Engine.applyLobbyAction(st, GameAction("start", playerId = "host"), rng).state!!
        var guard = 0
        while (!st.gameOver && guard < 80000) {
            val act = Engine.chooseAIAction(st) ?: break
            val r = Engine.applyAction(st, act, rng)
            check(r.error == null) { "第 $g 局出错：${r.error}" }
            st = r.state!!
            guard++
        }
        check(st.gameOver) { "第 $g 局未在步数上限内结束" }
        check(st.players.none { it.cash < 0 }) { "第 $g 局出现负现金" }
        totalSteps += guard
    }
    println("[PASS] 中国之旅：48 格 / 10 地区 / 30 城，契约校验通过；$games 局 × 12 人自动对局通过，平均 ${totalSteps / games} 步/局")
    println("已注册地图：${MapRegistry.all().joinToString { "${it.name}(${it.tileCount}格)" }}")
}
