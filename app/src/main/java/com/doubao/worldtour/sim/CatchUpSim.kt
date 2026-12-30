package com.doubao.worldtour.sim

import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.ui.synthCatchUpEvents
import kotlin.random.Random

/** 用与 GameAnimator 相同的语义，把合成事件“播”到一个工作状态上，检查能否还原快照。 */
private fun mirror(work: GameState, events: List<com.doubao.worldtour.game.GameEvent>) {
    for (ev in events) {
        when (ev.type) {
            "dice" -> {}
            "move" -> {
                val p = work.player(ev.playerId) ?: continue
                ev.path?.forEach { p.pos = it }
                ev.to?.let { p.pos = it }
            }
            "teleport" -> { work.player(ev.playerId)?.pos = ev.to ?: continue }
            "jail" -> { work.player(ev.playerId)?.let { it.inJail = true; it.jailTurns = 0 } }
            "jailRelease" -> { work.player(ev.playerId)?.let { it.inJail = false; it.jailTurns = 0 } }
            "jailStay" -> { work.player(ev.playerId)?.let { it.jailTurns = ev.attempt ?: it.jailTurns } }
            "bankrupt" -> {
                val p = work.player(ev.playerId) ?: continue
                p.bankrupt = true; p.cash = 0; p.inJail = false; p.jailTurns = 0; p.jailFree = 0
                work.owned.forEach { o -> if (o.owner == p.id) { o.owner = null; o.houses = 0 } }
            }
            "buy" -> {
                val i = ev.tile ?: continue
                work.owned[i].owner = ev.playerId; work.owned[i].houses = 0
                work.pendingPurchase = null; work.phase = "awaitingRoll"
            }
            "sellProperty" -> {
                val i = ev.tile ?: continue
                work.owned[i].owner = null; work.owned[i].houses = 0
            }
            "build" -> {
                val i = ev.tile ?: continue
                work.owned[i].houses = ev.houses ?: continue
            }
            "sellBuilding" -> {
                val i = ev.tile ?: continue
                work.owned[i].houses = ev.houses ?: continue
            }
            "money" -> { work.player(ev.playerId)?.let { it.cash = (it.cash + (ev.delta ?: 0)).coerceAtLeast(0) } }
            "turn" -> {
                val idx = work.players.indexOfFirst { it.id == ev.playerId }
                if (idx >= 0) work.current = idx
                ev.round?.let { work.round = it }
                work.pendingPurchase = null; work.pendingExtraRoll = false; work.phase = "awaitingRoll"
            }
            "extraRoll" -> { work.pendingPurchase = null; work.pendingExtraRoll = true; work.phase = "awaitingRoll" }
            "landingBuild" -> { work.pendingBuildTile = ev.tile; work.phase = "awaitingLandingBuild"; work.pendingExtraRoll = ev.bonus == true }
            "landingDone" -> { work.pendingBuildTile = null; work.pendingExtraRoll = false; work.phase = "awaitingRoll" }
            "offer" -> { work.pendingPurchase = ev.tile; work.phase = "awaitingBuy" }
            "pass" -> { work.pendingPurchase = null; work.phase = "awaitingRoll" }
            "gameOver" -> { work.gameOver = true; work.phase = "gameOver"; work.winnerId = ev.playerId; work.pendingPurchase = null }
        }
    }
}

fun main() {
    var batches = 0
    var withDice = 0
    var withMove = 0
    for (mapId in MapRegistry.all().map { it.id }) {
        for (rule in listOf("free", "landing", "standard")) {
            repeat(3) { game ->
                val rng = Random(1000 + game * 17 + rule.length)
                val map = MapRegistry.byId(mapId)
                var lobby = Engine.createLobby("9999", "host", "房主", GameSettings(rollForOrder = false, mapId = mapId, startCash = 25000, maxRounds = 0, aiSpeed = "fast", buildRule = rule))
                lobby = Engine.addHumanToLobby(lobby, "h1", "甲")!!
                lobby = Engine.addHumanToLobby(lobby, "h2", "乙")!!
                lobby.players.add(lobby.players[0].copy(id = "ai-1", name = "电脑", isAI = true, isHost = false))
                var st = Engine.startGame(lobby, rng).state!!
                var steps = 0
                while (!st.gameOver && steps < 600) {
                    val act = Engine.chooseAIAction(st) ?: break
                    val res = Engine.applyAction(st.copy(), act, rng)
                    val next = res.state ?: break
                    val synth = synthCatchUpEvents(st, next, map)
                    batches++
                    if (synth.any { it.type == "dice" }) withDice++
                    if (synth.any { it.type == "move" }) withMove++
                    val work = st.deepCopy()
                    mirror(work, synth)
                    // 对比还原度
                    for (p in next.players) {
                        val w = work.player(p.id)!!
                        check(w.pos == p.pos) { "$mapId/$rule: pos mismatch ${p.name} work=${w.pos} next=${p.pos} act=${act.type} synth=${synth.map { it.type }}" }
                        check(w.cash == p.cash) { "$mapId/$rule: cash mismatch ${p.name} work=${w.cash} next=${p.cash} act=${act.type} synth=${synth.map { it.type }}" }
                        check(w.bankrupt == p.bankrupt) { "$mapId/$rule: bankrupt mismatch ${p.name} act=${act.type}" }
                        check(w.inJail == p.inJail) { "$mapId/$rule: inJail mismatch ${p.name} work=${w.inJail} next=${p.inJail} act=${act.type} synth=${synth.map { it.type }}" }
                    }
                    for (i in 0 until map.tileCount) {
                        check(work.owned[i].owner == next.owned[i].owner) { "$mapId/$rule: owner mismatch tile=$i work=${work.owned[i].owner} next=${next.owned[i].owner} act=${act.type} synth=${synth.map { it.type }}" }
                        check(work.owned[i].houses == next.owned[i].houses) { "$mapId/$rule: houses mismatch tile=$i work=${work.owned[i].houses} next=${next.owned[i].houses} act=${act.type} synth=${synth.map { it.type }}" }
                    }
                    check(work.current == next.current) { "$mapId/$rule: current mismatch work=${work.current} next=${next.current} act=${act.type} synth=${synth.map { it.type }}" }
                    check(work.round == next.round) { "$mapId/$rule: round mismatch work=${work.round} next=${next.round} act=${act.type}" }
                    check(work.gameOver == next.gameOver) { "$mapId/$rule: gameOver mismatch" }
                    // 欠债筹钱 / 拍卖属于交互暂停阶段，快照追赶不合成这类停留态（界面直接采用权威快照）
                    if (st.phase !in setOf("awaitingDebt", "auction") && next.phase !in setOf("awaitingDebt", "auction")) {
                        check(work.phase == next.phase) { "$mapId/$rule: phase mismatch work=${work.phase} next=${next.phase} act=${act.type} synth=${synth.map { it.type }}" }
                    }
                    if (next.phase == "awaitingBuy" || st.phase == "awaitingBuy") {
                        check(work.pendingPurchase == next.pendingPurchase) { "$mapId/$rule: pending mismatch work=${work.pendingPurchase} next=${next.pendingPurchase} act=${act.type}" }
                    }
                    if (next.phase == "awaitingLandingBuild" || st.phase == "awaitingLandingBuild") {
                        check(work.pendingBuildTile == next.pendingBuildTile) { "$mapId/$rule: pendingBuildTile mismatch work=${work.pendingBuildTile} next=${next.pendingBuildTile} act=${act.type}" }
                    }
                    st = next
                    steps++
                }
            }
        }
    }
    println("[PASS] 快照追赶动画合成：共验证 $batches 个状态转移（含骰子 $withDice / 移动 $withMove），合成事件还原出的状态与权威状态完全一致")
}
