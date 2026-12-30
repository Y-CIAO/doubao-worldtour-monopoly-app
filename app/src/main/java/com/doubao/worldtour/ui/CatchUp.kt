package com.doubao.worldtour.ui

import com.doubao.worldtour.game.BoardMap
import com.doubao.worldtour.game.GameEvent
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MAX_HOUSES

/**
 * 当联机客人只拿到一份“状态快照”（重连 / 心跳补齐 / 漏收广播降级为 sync）而没有事件列表时，
 * 通过对比前后两份状态，合成等价的事件序列交给 GameAnimator 播放：
 * 骰子翻滚、棋子逐格跳动或传送入狱、买地 / 建楼 / 拆楼 / 卖地、金钱飘字、回合切换、破产与终局。
 * 这样即使某个广播批次丢了，客人也能看到与房主一致的过渡动画，而不是画面“瞬移”。
 */
fun synthCatchUpEvents(prev: GameState, next: GameState, map: BoardMap): List<GameEvent> {
    if (prev.mapId != next.mapId || next.seq <= prev.seq || prev.gameOver) return emptyList()
    val n = map.tileCount
    if (n <= 0) return emptyList()
    val out = ArrayList<GameEvent>()

    val newlyBankrupt = next.players.filter { p -> p.bankrupt && prev.player(p.id)?.bankrupt == false }
    val bankruptIds = newlyBankrupt.map { it.id }.toSet()

    // 1) 位置发生变化的玩家（未破产）
    val moved = next.players.filter { p ->
        !p.bankrupt && bankruptIds.none { it == p.id } && prev.player(p.id)?.pos != p.pos
    }
    // 2) 骰子：点数变化即视为有人掷了骰子；掷骰者优先取移动的玩家，否则取上一状态的当前玩家（原地入狱/监狱停留）
    val rollerId = moved.firstOrNull()?.id ?: prev.currentPlayer()?.id
    if (next.dice != prev.dice && next.dice.size >= 1 && rollerId != null) {
        out += GameEvent(type = "dice", playerId = rollerId, dice = next.dice)
    }

    // 3) 移动 / 传送 / 监狱停留
    for (p in moved) {
        val old = prev.player(p.id) ?: continue
        if (p.inJail && !old.inJail) {
            // 直接进监狱：跳到监狱格
            out += GameEvent(type = "teleport", playerId = p.id, to = p.pos, reason = "jail")
            out += GameEvent(type = "jail", playerId = p.id, to = p.pos)
            continue
        }
        val path = forwardPath(old.pos, p.pos, n)
        if (path.isNotEmpty()) {
            out += GameEvent(type = "move", playerId = p.id, path = path, from = old.pos, to = p.pos, bonus = false)
        }
        if (p.inJail && p.jailTurns != old.jailTurns) {
            out += GameEvent(type = "jailStay", playerId = p.id, attempt = p.jailTurns, dice = next.dice)
        }
        if (old.inJail && !p.inJail) {
            out += GameEvent(type = "jailRelease", playerId = p.id, reason = "double")
        }
    }
    // 原地不动但监狱次数变化（掷骰没掷出双数）
    for (p in next.players) {
        if (p.bankrupt || p.id in bankruptIds) continue
        val old = prev.player(p.id) ?: continue
        if (old.pos == p.pos && p.inJail && old.inJail && p.jailTurns != old.jailTurns) {
            out += GameEvent(type = "jailStay", playerId = p.id, attempt = p.jailTurns, dice = next.dice)
        }
        if (old.pos == p.pos && p.inJail && !old.inJail) {
            out += GameEvent(type = "jail", playerId = p.id, to = p.pos)
        }
        if (old.pos == p.pos && old.inJail && !p.inJail) {
            // 缴保释金 / 使用免罪卡出狱（没有移动）
            out += GameEvent(type = "jailRelease", playerId = p.id, reason = "bail")
        }
    }

    // 4) 破产（会清空其全部地产与现金，后面的地产 / 金钱比对要跳过这些玩家）
    for (b in newlyBankrupt) {
        // 破产前若所在格变了，先让它走到最终位置；在监狱里掷出双数越狱后破产的，要先补一条出狱事件
        val old = prev.player(b.id)
        if (old != null && old.inJail && !b.inJail) {
            out += GameEvent(type = "jailRelease", playerId = b.id, reason = "double")
        }
        if (old != null && old.pos != b.pos && !(old.inJail && b.inJail)) {
            val path = forwardPath(old.pos, b.pos, n)
            if (path.isNotEmpty()) out += GameEvent(type = "move", playerId = b.id, path = path, from = old.pos, to = b.pos, bonus = false)
        }
        out += GameEvent(type = "bankrupt", playerId = b.id)
    }

    // 5) 地产归属与建筑变化
    val boughtTiles = HashSet<Int>()
    for (i in 0 until n) {
        val po = prev.owned.getOrNull(i) ?: continue
        val no = next.owned.getOrNull(i) ?: continue
        val prevOwner = po.owner
        val nextOwner = no.owner
        if (prevOwner != null && prevOwner in bankruptIds) continue // 已由 bankrupt 事件清空
        if (prevOwner != nextOwner) {
            if (nextOwner != null) {
                boughtTiles.add(i)
                out += GameEvent(type = "buy", playerId = nextOwner, tile = i, amount = map.tile(i).price)
            } else if (prevOwner != null) {
                out += GameEvent(type = "sellProperty", playerId = prevOwner, tile = i, amount = 0, reason = "sync")
            }
        } else if (nextOwner != null && po.houses != no.houses) {
            if (no.houses > po.houses) {
                for (h in (po.houses + 1)..minOf(no.houses, MAX_HOUSES)) {
                    out += GameEvent(type = "build", playerId = nextOwner, tile = i, houses = h, amount = 0, reason = "sync")
                }
            } else {
                for (h in (po.houses - 1) downTo no.houses.coerceAtLeast(0)) {
                    out += GameEvent(type = "sellBuilding", playerId = nextOwner, tile = i, houses = h, amount = 0, reason = "sync")
                }
            }
        }
    }

    // 6) 现金变化（简化为一条汇总飘字；买地 / 建筑的扣款已在总差额里，不会再重复扣）
    for (p in next.players) {
        if (p.bankrupt) continue
        val old = prev.player(p.id) ?: continue
        val delta = p.cash - old.cash
        if (delta != 0) {
            out += GameEvent(type = "money", playerId = p.id, delta = delta, tile = p.pos, reason = "同步结算")
        }
    }

    // 7) 回合切换 / 双数再掷 / 待购买
    val prevCur = prev.currentPlayer()?.id
    val nextCur = next.currentPlayer()?.id
    val prevPending = prev.pendingPurchase
    if (prevPending != null && next.pendingPurchase == null && prevPending !in boughtTiles) {
        // 放弃了购买：关掉购买弹窗并回到可掷骰状态
        out += GameEvent(type = "pass", playerId = prevCur, tile = prevPending)
    }
    // 落地建房：进入 / 退出落地建房窗口（无事件快照时用状态差异补齐）
    if (!next.gameOver && next.phase == "awaitingLandingBuild" && next.pendingBuildTile != null &&
        (prev.phase != "awaitingLandingBuild" || prev.pendingBuildTile != next.pendingBuildTile)) {
        out += GameEvent(type = "landingBuild", playerId = nextCur, tile = next.pendingBuildTile, bonus = next.pendingExtraRoll)
    } else if (prev.phase == "awaitingLandingBuild" && next.phase != "awaitingLandingBuild" && !next.gameOver) {
        out += GameEvent(type = "landingDone", playerId = prevCur)
    }
    // 落地建房窗口里保留的双数再掷权在点「完成」时兑现：同一玩家继续掷骰（引擎此时已清 pendingExtraRoll，但会发 extraRoll 事件）
    val landingGaveExtraRoll = prev.phase == "awaitingLandingBuild" && prev.pendingExtraRoll && !next.gameOver &&
        next.phase == "awaitingRoll" && nextCur == prevCur
    if (nextCur != null && (next.round != prev.round || prevCur != nextCur)) {
        out += GameEvent(type = "turn", playerId = nextCur, round = next.round)
    } else if (nextCur != null && (landingGaveExtraRoll || (next.pendingExtraRoll && !prev.pendingExtraRoll && next.phase != "awaitingLandingBuild"))) {
        out += GameEvent(type = "extraRoll", playerId = nextCur)
    }
    if (!next.gameOver && next.phase == "awaitingBuy" && next.pendingPurchase != null && next.pendingPurchase != prev.pendingPurchase) {
        out += GameEvent(type = "offer", tile = next.pendingPurchase, playerId = nextCur)
    }

    // 8) 终局
    if (next.gameOver && !prev.gameOver) {
        out += GameEvent(type = "gameOver", playerId = next.winnerId, round = next.round)
    }
    return out
}

/** 从 from 沿棋盘前进方向走到 to 经过的所有格子（不含起点，含终点）。 */
internal fun forwardPath(from: Int, to: Int, count: Int): List<Int> {
    if (count <= 0) return emptyList()
    val start = ((from % count) + count) % count
    val target = ((to % count) + count) % count
    if (start == target) return emptyList()
    val out = ArrayList<Int>()
    var q = start
    var guard = 0
    while (q != target && guard < count) {
        q = (q + 1) % count
        out.add(q)
        guard++
    }
    return out
}
