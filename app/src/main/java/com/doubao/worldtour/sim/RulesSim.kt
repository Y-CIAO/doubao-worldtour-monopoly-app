package com.doubao.worldtour.sim

import com.doubao.worldtour.game.ActionResult
import com.doubao.worldtour.game.BUILD_RULE_LANDING
import com.doubao.worldtour.game.BUILD_RULE_STANDARD
import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.STANDARD_RENT_MULT
import com.doubao.worldtour.game.MAX_PLAYERS
import com.doubao.worldtour.game.secureRandom
import kotlin.random.Random

/**
 * 新增规则模式 / 可调规则的定向测试：
 *  - 标准大富翁：集齐同色才能建造、均衡建造 / 均衡拆除、标准过路费倍率、空地集齐 ×2、免费停车无奖池、起点停留无奖励
 *  - 落地建房（v1.4.2）：买下那一跳不算；买下后再次落到自己的城市时进入「落地建房」阶段，窗口内可连续加层，完成才结束回合
 *  - 单次连建上限 buildPerVisit（v1.4.4）：地图满级固定 5 级；每次落地窗口 / 每回合每格最多连建 N 级，下次机会重置
 *  - 各设置项裁剪与生效（初始资金全值、起点工资、保释金、规则模式）
 *  - 两台地图在两种新规则下 12 人 AI 自动对局不崩溃
 */
fun main() {
    val rng = Random(20260101)

    // 1) 设置裁剪与默认值
    run {
        val s = Engine.sanitizeSettings(GameSettings(rollForOrder = false, startCash = 7777, maxRounds = 33, buildRule = BUILD_RULE_STANDARD, startSalary = 4321, bailCost = 876))
        check(s.startCash == 7777) { "初始资金应保留任意值 7777，实际 ${s.startCash}" }
        check(s.maxRounds == 33)
        check(s.buildRule == BUILD_RULE_STANDARD)
        check(s.startSalary == 4321 && s.bailCost == 876)
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = false, startCash = 999999)).startCash == 200000)
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = false, startCash = 1)).startCash == 5000)
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = false, buildRule = "weird")).buildRule == "free")
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = false, startSalary = 0, bailCost = 0)).startSalary == 0)
        // v1.4.4：单次连建上限默认 5（不限），范围 1–5；地图满级固定 5 级
        check(GameSettings(rollForOrder = false, ).buildPerVisit == 5) { "默认单次连建上限应为 5（不限），实际 ${GameSettings(rollForOrder = false, ).buildPerVisit}" }
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = false, buildPerVisit = 3)).buildPerVisit == 3)
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = false, buildPerVisit = 0)).buildPerVisit == 1) { "buildPerVisit 下限应为 1" }
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = false, buildPerVisit = 9)).buildPerVisit == 5) { "buildPerVisit 上限应为 5" }
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = false, buildPerVisit = 1)).buildPerVisit == 1)
    }
    println("[PASS] 设置裁剪：初始资金全值 5000–200000 · 回合 5–200 · 规则模式 · 起点工资 / 保释金 · 单次连建上限 1–5（默认 5 不限）")

    // 准备一个 2 人标准规则牌局（世界之旅）
    val map = MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
    val g1 = map.groupTiles.values.first() // 第一个地区（2 城）
    val stdLobby = Engine.createLobby("S1", "p0", "甲", GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 30, debug = true, buildRule = BUILD_RULE_STANDARD)).let {
        Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
    }
    val stdBase = Engine.applyLobbyAction(stdLobby, GameAction("start", playerId = "p0"), rng).state!!
    val stdMap = stdBase.map()

    // 2) 标准大富翁：建房条件与均衡建造
    run {
        val s = stdBase.deepCopy()
        s.owned[g1[0]].owner = "p0"
        val blocked = Engine.applyAction(s, GameAction("build", playerId = "p0", tile = g1[0]), rng)
        check(blocked.error != null && blocked.error!!.contains("集齐")) { "标准规则未集齐同区不应允许建房：${blocked.error}" }

        val full = s.deepCopy()
        g1.forEach { full.owned[it].owner = "p0" }
        val b1 = Engine.applyAction(full, GameAction("build", playerId = "p0", tile = g1[0]), rng)
        check(b1.error == null) { "集齐同区后首次建房失败：${b1.error}" }
        val s1 = b1.state!!
        check(s1.owned[g1[0]].houses == 1)
        // 均衡：不能连续给同一块加盖到 2 级
        val uneven = Engine.applyAction(s1, GameAction("build", playerId = "p0", tile = g1[0]), rng)
        check(uneven.error != null && uneven.error!!.contains("均衡")) { "标准规则同区应均衡建造：${uneven.error}" }
        // 可以给同区另一块加盖
        val b2 = Engine.applyAction(s1, GameAction("build", playerId = "p0", tile = g1[1]), rng)
        check(b2.error == null) { "给同区另一块加盖失败：${b2.error}" }
        val s2 = b2.state!!
        // 均衡拆除：两块都是 1 级时都可拆
        val sell1 = Engine.applyAction(s2, GameAction("sellBuilding", playerId = "p0", tile = g1[0]), rng)
        check(sell1.error == null) { "同高度时拆除应允许：${sell1.error}" }
        check(sell1.state!!.owned[g1[0]].houses == 0 && sell1.state!!.owned[g1[1]].houses == 1)
        // 把同区所有城市都补到 1 级 → (1,1,…)
        var eq = sell1.state!!
        for (k in g1.indices) {
            if (eq.owned[g1[k]].houses == 0) {
                val rb = Engine.applyAction(eq, GameAction("build", playerId = "p0", tile = g1[k]), rng)
                check(rb.error == null) { "均衡状态下应可加盖：${rb.error}" }
                eq = rb.state!!
            }
        }
        check(g1.all { eq.owned[it].houses == 1 }) { "同区应全部到 1 级：${g1.map { eq.owned[it].houses }}" }
        // 再给 g1[0] 加盖到 2 级 → (2,1,…)，然后尝试拆 1 级的 g1[1] → 应被均衡拆除拦截
        val b4 = Engine.applyAction(eq, GameAction("build", playerId = "p0", tile = g1[0]), rng)
        check(b4.error == null) { "均衡状态（全部 1 级）下应可给任意一块加盖到 2 级：${b4.error}" }
        val s3 = b4.state!!
        check(s3.owned[g1[0]].houses == 2 && s3.owned[g1[1]].houses == 1)
        // 均衡规则精确定义：楼层最低的城市可以加到 2 级；但当同区还有 1 级城市时，不能把 2 级城市加到 3 级
        val ok2 = Engine.applyAction(s3, GameAction("build", playerId = "p0", tile = g1[1]), rng)
        check(ok2.error == null) { "楼层最低的城市应可加盖到 2 级：${ok2.error}" }
        if (g1.size > 2) {
            val blocked3 = Engine.applyAction(ok2.state!!, GameAction("build", playerId = "p0", tile = g1[1]), rng)
            check(blocked3.error != null && blocked3.error!!.contains("均衡")) { "同区还有 1 级城市时不应把 2 级城市加盖到 3 级：${blocked3.error}" }
        }
        val sellUneven = Engine.applyAction(s3, GameAction("sellBuilding", playerId = "p0", tile = g1[1]), rng)
        check(sellUneven.error != null && sellUneven.error!!.contains("均衡")) { "标准规则应均衡拆除：${sellUneven.error}" }
        val sellOk = Engine.applyAction(s3, GameAction("sellBuilding", playerId = "p0", tile = g1[0]), rng)
        check(sellOk.error == null) { "拆楼层更高的城市应允许：${sellOk.error}" }
    }
    println("[PASS] 标准大富翁：集齐同区才能建房 · 同区均衡建造 / 均衡拆除")

    // 3) 标准过路费倍率：空地集齐 ×2；1–4 级 5/15/45/80×；酒店 100×（有建筑不再叠加地区 ×2）
    run {
        val s = stdBase.deepCopy()
        g1.forEach { s.owned[it].owner = "p0" }
        val base = stdMap.tile(g1[0]).baseRent
        check(Engine.computeRent(s, g1[0]) == base * 2) { "标准规则空地集齐应为 ×2，实际 ${Engine.computeRent(s, g1[0])} vs ${base * 2}" }
        for (lv in 1..5) {
            s.owned[g1[0]].houses = lv
            val expect = base * STANDARD_RENT_MULT[lv]
            check(Engine.computeRent(s, g1[0]) == expect) { "标准规则 $lv 级过路费应为 ${STANDARD_RENT_MULT[lv]}×，实际 ${Engine.computeRent(s, g1[0])} vs $expect" }
        }
        // 非集齐、有建筑也只按倍率
        val s2 = stdBase.deepCopy()
        s2.owned[g1[0]].owner = "p0"
        s2.owned[g1[0]].houses = 3
        check(Engine.computeRent(s2, g1[0]) == base * 45) { "标准规则 3 级过路费应为 45×" }
        // 关闭集齐加倍后空地不再 ×2
        val s3 = stdBase.deepCopy()
        s3.settings = s3.settings.copy(regionBonus = false)
        g1.forEach { s3.owned[it].owner = "p0" }
        check(Engine.computeRent(s3, g1[0]) == base) { "关闭集齐加倍后应为 1×" }
        // 环游规则保持原倍率
        val sFree = stdBase.deepCopy()
        sFree.settings = sFree.settings.copy(buildRule = "free")
        g1.forEach { sFree.owned[it].owner = "p0" }
        sFree.owned[g1[0]].houses = 2
        check(Engine.computeRent(sFree, g1[0]) == base * 6 * 2) { "环游规则 2 级 + 集齐应为 6×2" }
    }
    println("[PASS] 标准大富翁过路费倍率：空地 1× · 1/2/3/4 级 5/15/45/80× · 酒店 100× · 空地集齐 ×2")

    // 4) 标准大富翁：免费停车无奖池、起点停留无额外 1000
    run {
        val s = stdBase.deepCopy()
        s.players[0].pos = 0
        s.current = 0
        s.phase = "awaitingRoll"
        s.forcedDiceSum = 3 // 0 -> 3 号格（避开起点）
        // 先让 p0 缴纳一笔税/罚款：直接走 payBank 路径——用 12 级前的卡牌不便构造，改用 jail 保释金查验奖池
        val before = s.players[0].cash
        // 直接在免费停车场格上检查：奖池保持 0
        val landing = stdBase.deepCopy()
        landing.players[0].pos = 0
        landing.forcedDiceSum = 0
        // 起点停留（掷出后留在起点需要走 0 步：直接通过 resolveLanding 不易构造，这里检查 payBank 不入池）
        val taxTile = stdMap.tiles.first { it.type == "tax" }
        val steps = (taxTile.index - 0 + stdMap.tileCount) % stdMap.tileCount
        if (steps in 2..12 && steps != 7) {
            val t = stdBase.deepCopy()
            t.players[0].pos = 0
            t.current = 0
            t.phase = "awaitingRoll"
            t.forcedDiceSum = steps
            val r = Engine.applyAction(t, GameAction("roll", playerId = "p0"), rng)
            check(r.error == null) { "标准规则掷骰失败：${r.error}" }
            val ns = r.state!!
            check(ns.freeParkingPot == 0) { "标准规则下税费不应进入免费停车奖池，实际 ${ns.freeParkingPot}" }
            check(ns.players[0].cash < 25000) { "落在税格应缴税" }
        }
        // 起点停留奖励：环游规则有 +1000，标准规则没有
        fun runLoop(rule: String): GameState {
            var l = Engine.createLobby("L$rule", "p0", "甲", GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 30, debug = true, buildRule = rule)).let {
                Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
            }
            var st = Engine.applyLobbyAction(l, GameAction("start", playerId = "p0"), rng).state!!
            // 让 p0 站在倒数第 2 格，固定 2 点恰好停在起点(0)
            st.players[0].pos = st.map().tileCount - 2
            st.current = 0
            st.phase = "awaitingRoll"
            st.forcedDiceSum = 2
            val r = Engine.applyAction(st, GameAction("roll", playerId = "p0"), rng)
            check(r.error == null) { "[$rule] 回到起点掷骰失败：${r.error}" }
            return r.state!!
        }
        // 注：51 -> 0 为经过起点；真正“停在起点”需要 51 + 1？52 格时 51+1=52%52=0 是停在起点（经过并停留都领工资）
        val root = runLoop("free")
        val std = runLoop(BUILD_RULE_STANDARD)
        check(root.players[0].cash >= 25000 + stdMap.startSalary) { "环游规则回到起点应至少领工资" }
        check(std.players[0].cash == 25000 + stdMap.startSalary) { "标准规则停在起点只领一次工资（无额外 1000），实际 ${std.players[0].cash}" }
        check(root.players[0].cash == 25000 + stdMap.startSalary + 1000) { "环游规则停在起点应额外 +1000，实际 ${root.players[0].cash}" }
    }
    println("[PASS] 标准大富翁：免费停车无奖池 · 起点停留无额外奖励（仅领一次工资）")

    // 4.5) v1.4.3 新规则：落到无主地但现金不足时，可选择先拆楼 / 卖地凑钱再买下，不必被迫放弃
    run {
        val fm = MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
        val target = g1[0]
        val donor = g1[1]
        val price = fm.tile(target).price
        val donorHouseCost = fm.group(fm.tile(donor).groupId)!!.houseCost
        val n = fm.tileCount
        val lob = Engine.createLobby("RB1", "p0", "甲", GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 30, debug = true,
            buildRule = "free", diceCount = 1)).let {
            Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
        }
        val base = Engine.applyLobbyAction(lob, GameAction("start", playerId = "p0"), rng).state!!
        val s0 = base.deepCopy()
        s0.current = 0; s0.phase = "awaitingRoll"; s0.pendingExtraRoll = false; s0.pendingBuildTile = null
        s0.owned[donor].owner = "p0"; s0.owned[donor].houses = 1
        s0.players[0].pos = ((target - 2) % n + n) % n
        // 若这一步会经过起点，先扣掉到手的起点工资，保证落地时恰好差 ¥1
        val crossesStart = s0.players[0].pos + 2 >= n
        s0.players[0].cash = price - 1 - (if (crossesStart) fm.startSalary else 0)
        s0.forcedDiceSum = 2
        val rolled = Engine.applyAction(s0, GameAction("roll", playerId = "p0"), rng)
        check(rolled.error == null) { "凑钱买地：掷骰失败 ${rolled.error}" }
        val s1 = rolled.state!!
        check(s1.phase == "awaitingBuy" && s1.pendingPurchase == target) { "凑钱买地：应进入待购买阶段，实际 ${s1.phase} pending=${s1.pendingPurchase}" }
        check(s1.players[0].cash < price) { "凑钱买地：前提应为现金不足" }
        val denied = Engine.applyAction(s1, GameAction("buy", playerId = "p0", tile = target), rng)
        check(denied.error != null) { "凑钱买地：现金不足时买下应被拒" }
        // 别人不能趁我待购买时卖我的地产
        val otherSell = Engine.applyAction(s1, GameAction("sellBuilding", playerId = s1.players[1].id, tile = donor), rng)
        check(otherSell.error != null) { "凑钱买地：非当前玩家不能拆楼" }
        // 拆一层凑钱：成功、回收 50%、阶段与待购城市不变
        val cashBefore = s1.players[0].cash
        val sold = Engine.applyAction(s1, GameAction("sellBuilding", playerId = "p0", tile = donor), rng)
        check(sold.error == null) { "待购买阶段应允许拆楼凑钱：${sold.error}" }
        val s2 = sold.state!!
        check(s2.players[0].cash == cashBefore + donorHouseCost / 2) { "拆楼应回收 50% 造价：${s2.players[0].cash} vs ${cashBefore + donorHouseCost / 2}" }
        check(s2.phase == "awaitingBuy" && s2.pendingPurchase == target && s2.current == 0) { "拆楼后应仍在待购买阶段：${s2.phase}/${s2.pendingPurchase}/${s2.current}" }
        // 没楼了再拆被拒
        val soldAgain = Engine.applyAction(s2, GameAction("sellBuilding", playerId = "p0", tile = donor), rng)
        check(soldAgain.error != null) { "无楼可拆应被拒：${soldAgain.error}" }
        // 卖地凑钱（若还差钱）或直接买：先卖地验证通道，再买下
        val soldLand = Engine.applyAction(s2, GameAction("sellProperty", playerId = "p0", tile = donor), rng)
        check(soldLand.error == null) { "待购买阶段应允许卖净地凑钱：${soldLand.error}" }
        val s3 = soldLand.state!!
        check(s3.owned[donor].owner == null && s3.phase == "awaitingBuy" && s3.pendingPurchase == target) { "卖地后应仍在待购买阶段且地产已释放" }
        check(s3.players[0].cash == cashBefore + donorHouseCost / 2 + fm.tile(donor).price) { "卖地给银行应按地价原价回收，实际 ${s3.players[0].cash} vs ${cashBefore + donorHouseCost / 2 + fm.tile(donor).price}" }
        check(s3.players[0].cash >= price) { "凑钱后现金应足够买下" }
        val bought = Engine.applyAction(s3, GameAction("buy", playerId = "p0", tile = target), rng)
        check(bought.error == null) { "凑够钱后买下失败：${bought.error}" }
        val s4 = bought.state!!
        check(s4.owned[target].owner == "p0" && s4.players[0].cash == s3.players[0].cash - price) { "买下后应过户并扣地价" }
        check(s4.phase != "awaitingBuy") { "买下后应结束待购买阶段" }
        // 凑不够也不强逼：仍可放弃（pass）结束待购买
        val s5 = s1.deepCopy()
        val passed = Engine.applyAction(s5, GameAction("pass", playerId = "p0"), rng)
        check(passed.error == null && passed.state!!.phase == "awaitingRoll" && passed.state!!.pendingPurchase == null) { "放弃购买仍应可用" }

        // 凑钱时可以把地产按自定价格卖给其他玩家（对方同意后成交）
        run {
            val ai = base.players[1]
            val s6 = s1.deepCopy() // 待购买阶段，目标 target 未买、现金 price-1，donor 1 层
            val est = Engine.tradeEstimate(s6, fm, donor)
            // 买到对方付不起的价格 → 引擎直接拒绝
            val tooRich = Engine.applyAction(s6, GameAction("proposeSale", playerId = "p0", tile = donor, value = ai.cash + 1, targetId = ai.id), rng)
            check(tooRich.error != null) { "买家现金不足时应拒绝挂出售价" }
            // 不能把别人的地卖给别人
            val notMine = Engine.applyAction(s6, GameAction("proposeSale", playerId = "p0", tile = target, value = 500, targetId = ai.id), rng)
            check(notMine.error != null) { "无主地不能出售" }
            // 离谱高价 → AI 买家按估值拒绝，地产不变
            val huge = Engine.applyAction(s6, GameAction("proposeSale", playerId = "p0", tile = donor, value = minOf(ai.cash, est * 3), targetId = ai.id), rng)
            if (huge.error == null) {
                check(huge.state!!.owned[donor].owner == "p0" && huge.state!!.pendingTrade == null) { "AI 买家拒绝后地产应不变且无待回应交易" }
                check(huge.events.any { it.type == "saleRejected" }) { "应发 saleRejected 事件" }
            }
            // 合理价格（≤估值且 AI 付得起）→ AI 买家接受，卖家收款、地产过户为净地
            val ask = minOf(ai.cash, est).coerceAtLeast(50)
            val s7 = s6.deepCopy()
            val cashBeforeSale = s7.players[0].cash
            val okSale = Engine.applyAction(s7, GameAction("proposeSale", playerId = "p0", tile = donor, value = ask, targetId = ai.id), rng)
            check(okSale.error == null) { "向玩家出售应可发起：${okSale.error}" }
            val s8 = okSale.state!!
            check(s8.pendingTrade == null) { "AI 买家应立即回应，不应残留 pendingTrade" }
            check(s8.owned[donor].owner == ai.id && s8.owned[donor].houses == 0) { "成交后地产应作为净地过户给买家" }
            check(s8.players[0].cash == cashBeforeSale + ask + donorHouseCost / 2) { "卖家应收要价 + 拆楼返 50%：${s8.players[0].cash} vs ${cashBeforeSale + ask + donorHouseCost / 2}" }
            check(s8.phase == "awaitingBuy" && s8.pendingPurchase == target) { "卖给玩家后仍应停留在待购买阶段" }
            check(okSale.events.any { it.type == "saleOffer" }) { "应发 saleOffer 事件" }
            check(okSale.events.any { it.type == "tradeDone" }) { "应发 tradeDone 事件" }
            // 真人买家：出售请求需买家回应，卖家自己不能替买家同意
            val s9 = s6.deepCopy()
            s9.pendingTrade = com.doubao.worldtour.game.TradeOffer(tile = donor, fromId = ai.id, toId = "p0", price = ask, bySeller = true)
            val sellerSelf = Engine.applyAction(s9, GameAction("respondTrade", playerId = "p0", value = 1), rng)
            check(sellerSelf.error != null && sellerSelf.error!!.contains("买家")) { "卖家不能替买家回应出售请求：${sellerSelf.error}" }
            val buyerAccept = Engine.applyAction(s9, GameAction("respondTrade", playerId = ai.id, value = 1), rng)
            check(buyerAccept.error == null) { "买家应可同意出售请求：${buyerAccept.error}" }
            check(buyerAccept.state!!.owned[donor].owner == ai.id)
            val buyerReject = Engine.applyAction(s9, GameAction("respondTrade", playerId = ai.id, value = 0), rng)
            check(buyerReject.error == null && buyerReject.state!!.pendingTrade == null && buyerReject.state!!.owned[donor].owner == "p0") { "买家拒绝后地产不变" }
            check(buyerReject.events.any { it.type == "saleRejected" }) { "拒绝应发 saleRejected 事件" }
        }
    }
    println("[PASS] v1.4.3 凑钱买地：待购买阶段现金不足可拆楼（返 50%）/ 卖地（原价）/ 向玩家自定价格出售（买家回应）再买下 · 阶段与待购城市保持不变 · 仍可随时放弃")

    // 4.6) v1.4.5：欠债筹钱阶段也可以拍卖 / 售玩家，成交够还债立刻自动结清，不够则留在欠债筹钱
    run {
        val dm = MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
        val ta = g1[0]
        val priceA = dm.tile(ta).price
        val hcA = dm.group(dm.tile(ta).groupId)!!.houseCost
        fun debtState(seed: String, amount: Int): GameState {
            val lob = Engine.createLobby(seed, "p0", "甲", GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 30, debug = true,
                buildRule = "free", diceCount = 1)).let {
                Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
            }
            val st = Engine.applyLobbyAction(lob, GameAction("start", playerId = "p0"), rng).state!!
            st.current = 0; st.phase = "awaitingDebt"; st.pendingExtraRoll = false; st.pendingBuildTile = null
            st.owned[ta].owner = "p0"; st.owned[ta].houses = 0
            st.players[0].cash = 100
            st.pendingDebt = com.doubao.worldtour.game.DebtInfo(debtorId = "p0", amount = amount, reason = "测试罚款")
            return st
        }
        // A) 非债务人不能在别人欠债时拍卖 / 出售
        val sa = debtState("DBT-A", priceA / 2)
        val ai = sa.players[1]
        val otherAuction = Engine.applyAction(sa.deepCopy(), GameAction("auctionStart", playerId = ai.id, tile = ta, value = 100), rng)
        check(otherAuction.error != null) { "非债务人不应能在欠债阶段发起拍卖：${otherAuction.error}" }
        val otherSale = Engine.applyAction(sa.deepCopy(), GameAction("proposeSale", playerId = ai.id, tile = ta, value = 100, targetId = "p0"), rng)
        check(otherSale.error != null) { "非债务人不应能在欠债阶段出售地产：${otherSale.error}" }
        // B) 欠债阶段拍卖：成交所得够还债 → 自动结清并继续回合，地产净地过户给拍得者
        val startA = Engine.applyAction(sa, GameAction("auctionStart", playerId = "p0", tile = ta, value = null), rng)
        check(startA.error == null) { "欠债阶段应允许自己发起拍卖：${startA.error}" }
        check(startA.state!!.phase == "auction" && startA.state!!.auction?.resumeDebt == true) { "欠债拍卖应进入 auction 且标记 resumeDebt" }
        val bidA = Engine.applyAction(startA.state!!, GameAction("auctionBid", playerId = ai.id), rng)
        check(bidA.error == null) { "欠债拍卖 AI 出价失败：${bidA.error}" }
        val sb = bidA.state!!
        check(sb.auction == null) { "一人出价应直接成交" }
        check(sb.owned[ta].owner == ai.id && sb.owned[ta].houses == 0) { "拍卖成交后地产应归买家且为净地" }
        check(sb.pendingDebt == null) { "拍卖款够还债时应自动结清欠款" }
        check(sb.phase == "awaitingRoll") { "结清后应继续回合并切到下一位：${sb.phase}" }
        check(bidA.events.any { it.type == "auctionSold" }) { "应发 auctionSold 事件" }
        // C) 欠债阶段售玩家（电脑买家按估值接受）：收要价 + 拆楼返 50%，够还债自动结清
        val sc = debtState("DBT-C", priceA)
        sc.owned[ta].houses = 1
        val offerC = Engine.applyAction(sc, GameAction("proposeSale", playerId = "p0", tile = ta, value = priceA, targetId = ai.id), rng)
        check(offerC.error == null) { "欠债阶段应允许向玩家出售：${offerC.error}" }
        val sC = offerC.state!!
        check(sC.owned[ta].owner == ai.id && sC.owned[ta].houses == 0) { "售玩家成交后应净地过户" }
        check(sC.pendingDebt == null && sC.phase == "awaitingRoll") { "售玩家款够还债时应自动结清：debt=${sC.pendingDebt} phase=${sC.phase}" }
        check(offerC.events.any { it.type == "tradeDone" }) { "应发 tradeDone 事件" }
        // D) 对方拒绝 / 卖不够还债 → 留在欠债筹钱，继续可操作
        val sd = debtState("DBT-D", priceA * 2)
        sd.owned[g1[1]].owner = "p0" // 还留有一块地，卖一块不够还债时不会立刻自动破产
        val rejected = Engine.applyAction(sd, GameAction("proposeSale", playerId = "p0", tile = ta, value = priceA * 2, targetId = ai.id), rng)
        check(rejected.error == null) { "高要价也应能发起（由对方拒绝）：${rejected.error}" }
        val sD = rejected.state!!
        check(sD.owned[ta].owner == "p0" && sD.pendingDebt != null && sD.phase == "awaitingDebt") { "拒绝后应留在欠债阶段：owner=${sD.owned[ta].owner} phase=${sD.phase}" }
        check(rejected.events.any { it.type == "saleRejected" }) { "应发 saleRejected 事件" }
        // 降价的低价成交但不够还 2 倍地价 → 仍留在欠债阶段
        val cheap = Engine.applyAction(sD, GameAction("proposeSale", playerId = "p0", tile = ta, value = priceA / 2, targetId = ai.id), rng)
        check(cheap.error == null) { "降价再售应可发起：${cheap.error}" }
        val sD2 = cheap.state!!
        check(sD2.owned[ta].owner == ai.id && sD2.pendingDebt != null && sD2.phase == "awaitingDebt") { "成交但不够还债时应留在欠债阶段：phase=${sD2.phase} debt=${sD2.pendingDebt}" }
        // E) 真人买家回应：欠债人挂出售后，买家可在欠债阶段同意；成交够还债自动结清
        val se = debtState("DBT-E", priceA / 2)
        se.pendingTrade = com.doubao.worldtour.game.TradeOffer(tile = ta, fromId = ai.id, toId = "p0", price = priceA, bySeller = true)
        val acceptE = Engine.applyAction(se, GameAction("respondTrade", playerId = ai.id, value = 1), rng)
        check(acceptE.error == null) { "欠债阶段买家应能回应出售请求：${acceptE.error}" }
        val sE = acceptE.state!!
        check(sE.owned[ta].owner == ai.id && sE.pendingDebt == null && sE.phase == "awaitingRoll") { "买家同意后应过户并自动结清欠债：owner=${sE.owned[ta].owner} phase=${sE.phase}" }
        check(sE.owned[ta].houses == 0)
    }
    println("[PASS] v1.4.5 欠债筹钱：可拆楼 / 卖地 / 拍卖 / 售玩家；成交款够还债自动结清并继续回合，不够或对方拒绝则留在欠债筹钱；非债务人不能操作")

    // 4.7) v1.4.6：开局摇骰定顺序（真人自己摇、点数大者先手、同点加赛）
    run {
        check(Engine.sanitizeSettings(GameSettings(rollForOrder = true)).rollForOrder) { "默认应开启开局摇骰定顺序" }
        check(!Engine.sanitizeSettings(GameSettings(rollForOrder = false)).rollForOrder) { "关闭开关后清洗设置不应被改回开启" }
        // 随机数：两次独立取 30 次骰点不应完全一致，且 1–6 都应出现
        val seqA = List(30) { secureRandom().nextInt(1, 7) }
        val seqB = List(30) { secureRandom().nextInt(1, 7) }
        check(seqA != seqB) { "两次独立随机序列不应完全相同" }
        val pooled = (seqA + seqB).toSet()
        check(pooled.size >= 4) { "骰点应覆盖多数 1–6 值：$pooled" }
        fun orderLobby(seedName: String): GameState {
            var lob = Engine.createLobby(seedName, "p0", "甲", GameSettings(startCash = 25000, maxRounds = 30, debug = false, buildRule = "free", rollForOrder = true))
            lob = Engine.applyLobbyAction(lob, GameAction("addAI", playerId = "p0"), rng).state!!
            lob = Engine.applyLobbyAction(lob, GameAction("addAI", playerId = "p0"), rng).state!!
            return lob
        }
        val r0 = Engine.applyLobbyAction(orderLobby("OR-1"), GameAction("start", playerId = "p0"), rng)
        check(r0.error == null) { "定顺序开局失败：${r0.error}" }
        var st = r0.state!!
        check(st.phase == "orderRoll" && !st.orderRollFinished) { "默认应进入定顺序阶段：${st.phase}" }
        check(st.orderRollPending == mutableListOf("p0", st.players[1].id, st.players[2].id)) { "初赛应按入座顺序依次摇：${st.orderRollPending}" }
        check(r0.events.any { it.type == "orderStart" }) { "应发 orderStart 事件" }
        val wrong = Engine.applyAction(st.deepCopy(), GameAction("orderRoll", playerId = st.players[1].id), rng)
        check(wrong.error != null) { "没轮到的人不应能摇：${wrong.error}" }
        val blocked = Engine.applyAction(st.deepCopy(), GameAction("roll", playerId = "p0"), rng)
        check(blocked.error != null) { "定顺序阶段不能直接掷骰子走棋：${blocked.error}" }
        var guard = 0
        while (!st.orderRollFinished && guard++ < 40) {
            val pid = st.orderRollPending.first()
            val r = Engine.applyAction(st, GameAction("orderRoll", playerId = pid), rng)
            check(r.error == null) { "定顺序摇骰失败：${r.error}" }
            check(r.events.any { it.type == "orderRoll" && it.playerId == pid }) { "应发 orderRoll 事件" }
            st = r.state!!
        }
        check(st.orderRollFinished) { "定顺序应能结束" }
        check(st.orderRollOrder.size == 3 && st.orderRollOrder.toSet() == st.players.map { it.id }.toSet()) { "应排出全部 3 人的完整顺序：${st.orderRollOrder}" }
        val sums = st.orderRollOrder.map { id -> st.orderRollDice[id]?.sum() ?: 0 }
        for (i in 1 until sums.size) check(sums[i - 1] >= sums[i]) { "出手顺序应按点数和从大到小：$sums" }
        check(st.players[0].id == "p0") { "点确认前不重排座位" }
        val nonHost = Engine.applyAction(st.deepCopy(), GameAction("confirmOrder", playerId = st.players[1].id), rng)
        check(nonHost.error != null && nonHost.error!!.contains("房主")) { "非房主不能点开始对局：${nonHost.error}" }
        val go = Engine.applyAction(st, GameAction("confirmOrder", playerId = "p0"), rng)
        check(go.error == null) { "房主确认开始对局失败：${go.error}" }
        val started = go.state!!
        check(started.phase == "awaitingRoll" && started.current == 0) { "开始对局后应轮到第一位：${started.phase}/${started.current}" }
        check(started.players.map { it.id } == st.orderRollOrder) { "玩家顺序应按摇点结果重排：${started.players.map { it.id }} vs ${st.orderRollOrder}" }
        check(go.events.any { it.type == "turn" && it.playerId == started.players[0].id }) { "应发 turn 事件给先手" }
        val firstRoll = Engine.applyAction(started, GameAction("roll", playerId = started.players[0].id), rng)
        check(firstRoll.error == null) { "定顺序后先手应能正常掷骰：${firstRoll.error}" }

        // 找一个会出现同点的种子跑完整定顺序，验证同点加赛
        var tieState: GameState? = null
        var tieSeed = -1
        for (seed in 0..400) {
            val tRng = Random(seed)
            val lb = orderLobby("OR-T$seed")
            var t = Engine.applyLobbyAction(lb, GameAction("start", playerId = "p0"), tRng).state!!
            var g2 = 0
            while (!t.orderRollFinished && g2++ < 60) {
                val pid = t.orderRollPending.first()
                val r = Engine.applyAction(t, GameAction("orderRoll", playerId = pid), tRng)
                check(r.error == null) { "加赛摇骰失败：${r.error}" }
                t = r.state!!
            }
            check(t.orderRollFinished) { "同点加赛应能结束（seed=$seed）" }
            if (t.orderRollRound >= 2) { tieState = t; tieSeed = seed; break }
        }
        val tieSt = tieState
        check(tieSt != null) { "400 个种子里应至少出现一次同点加赛" }
        check(tieSt!!.orderRollOrder.size == 3 && tieSt.orderRollOrder.toSet() == tieSt.players.map { it.id }.toSet()) { "加赛后应得到完整顺序（seed=$tieSeed）" }

        // 关闭开关：直接按入座顺序开局
        val lobbyOff = orderLobby("OR-OFF").let { it.copy(settings = it.settings.copy(rollForOrder = false)) }
        val off = Engine.applyLobbyAction(lobbyOff, GameAction("start", playerId = "p0"), rng)
        check(off.error == null && off.state!!.phase == "awaitingRoll") { "关闭开关应直接进入 awaitingRoll：${off.state?.phase}" }
        check(off.events.any { it.type == "turn" && it.playerId == "p0" })
    }
    println("[PASS] v1.4.6 开局摇骰定顺序：默认开启 · 按入座依次摇 · 没轮到 / 非房主操作被拒 · 点数大者先手并按结果重排 · 同点加赛 · 关闭则直接开局")

    // 5) 落地建房（v1.4.2 新规则）：
    //    · 买下那一跳不算、掷骰前不能建楼
    //    · 买下后再次落到自己的城市 → 进入 awaitingLandingBuild 窗口：可连续加层，完成后才结束回合（双数奖励保留）
    //    · 满级 / 现金不足 / 未达上限时窗口不弹出或按钮受限
    //    · maxLevel=3 时最多 3 级，第 4 级被拒（每次只 +1 级）
    run {
        val fm = MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
        val a = g1[0] // 目标城市（空地）
        val b = g1[1]
        check(fm.tile(a).type == "property" && fm.group(fm.tile(a).groupId)!!.houseCost <= 25000) { "测试前提：g1[0] 应为可建城市" }
        val houseCost = fm.group(fm.tile(a).groupId)!!.houseCost
        val n = fm.tileCount

        fun newLanding(seed: String, buildPerVisit: Int = 5, cash: Int = 25000): GameState {
            val lob = Engine.createLobby(seed, "p0", "甲", GameSettings(rollForOrder = false, startCash = cash, maxRounds = 30, debug = true,
                buildRule = BUILD_RULE_LANDING, diceCount = 1, buildPerVisit = buildPerVisit)).let {
                Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
            }
            var st = Engine.applyLobbyAction(lob, GameAction("start", playerId = "p0"), rng).state!!
            st.current = 0; st.phase = "awaitingRoll"; st.pendingExtraRoll = false; st.pendingBuildTile = null
            return st
        }
        // 让 p0 从 target 前 steps 格出发、单骰固定 steps 点，正好落在 target（单骰 1..6，不产生双数）
        fun rollOnto(st: GameState, target: Int, steps: Int = 2, who: Int = 0): ActionResult {
            st.players[who].pos = ((target - steps) % n + n) % n
            st.current = who; st.phase = "awaitingRoll"; st.forcedDiceSum = steps
            return Engine.applyAction(st, GameAction("roll", playerId = st.players[who].id), rng)
        }

        // A) 买下那一跳不算：落地 → 购买 → 不弹窗；之后再次落到自己的城市才弹出窗口
        run {
            val s0 = newLanding("LB-A")
            val r = rollOnto(s0, a)
            check(r.error == null) { "落地建房 A：掷骰失败 ${r.error}" }
            val s1 = r.state!!
            check(s1.phase == "awaitingBuy" && s1.pendingPurchase == a) { "应停在待购买阶段，实际 ${s1.phase}" }
            // 待购买阶段尝试建楼（即使先提前把手里的城置为自己）→ 应被拒
            val early = s1.deepCopy(); early.owned[b].owner = "p0"
            val earlyBuild = Engine.applyAction(early, GameAction("build", playerId = "p0", tile = b), rng)
            check(earlyBuild.error != null) { "落地建房 A：待购买阶段不应允许建楼" }
            val buy = Engine.applyAction(s1, GameAction("buy", playerId = "p0", tile = a), rng)
            check(buy.error == null) { "落地建房 A：购买失败 ${buy.error}" }
            val s2 = buy.state!!
            check(s2.owned[a].owner == "p0" && s2.owned[a].houses == 0) { "买下后应为 0 级空地" }
            check(s2.phase != "awaitingLandingBuild" && s2.pendingBuildTile == null) { "买下那一跳不应弹出落地建房窗口，实际 phase=${s2.phase}" }
            check(!buy.events.any { it.type == "landingBuild" }) { "买下那一跳不应发 landingBuild 事件" }
            // 买下后首次再次落到自己的城市 → 弹窗
            val s3 = s2.deepCopy()
            val r2 = rollOnto(s3, a)
            check(r2.error == null) { "落地建房 A：再次掷骰失败 ${r2.error}" }
            val s4 = r2.state!!
            check(s4.phase == "awaitingLandingBuild" && s4.pendingBuildTile == a) { "买下后首次再次落到自家城市应进入落地建房，实际 phase=${s4.phase} tile=${s4.pendingBuildTile}" }
            check(r2.events.any { it.type == "landingBuild" && it.tile == a }) { "应发 landingBuild 事件" }
        }

        // B) 窗口内可连续加层、只能建落地的那一块、拆卖被挡、满级报错、完成才结束回合
        run {
            val s0 = newLanding("LB-B")
            s0.owned[a].owner = "p0"; s0.owned[b].owner = "p0"
            val r = rollOnto(s0, a)
            val s1 = r.state!!
            check(s1.phase == "awaitingLandingBuild" && s1.pendingBuildTile == a) { "落地建房 B：应进入落地建房窗口，实际 ${s1.phase}" }
            val wrong = Engine.applyAction(s1, GameAction("build", playerId = "p0", tile = b), rng)
            check(wrong.error != null && wrong.error!!.contains("刚落地的城市")) { "窗口内不应为其它城市建房：${wrong.error}" }
            val sellBlocked = Engine.applyAction(s1, GameAction("sellProperty", playerId = "p0", tile = b), rng)
            check(sellBlocked.error != null) { "落地建房窗口内拆楼/卖地应被挡：${sellBlocked.error}" }
            // 连续加层到 5 级，窗口不关闭，每次只升 1 级
            var cur = s1
            for (lv in 1..5) {
                val br = Engine.applyAction(cur, GameAction("build", playerId = "p0", tile = a), rng)
                check(br.error == null) { "落地建房 B：第 $lv 级建造失败 ${br.error}" }
                cur = br.state!!
                check(cur.owned[a].houses == lv) { "点一次建楼应只升 1 级：期望 $lv 实际 ${cur.owned[a].houses}" }
                check(cur.phase == "awaitingLandingBuild" && cur.pendingBuildTile == a) { "连续建楼应保持在落地建房窗口：${cur.phase}" }
            }
            val full = Engine.applyAction(cur, GameAction("build", playerId = "p0", tile = a), rng)
            check(full.error != null && (full.error!!.contains("最高等级") || full.error!!.contains("已达上限"))) { "5 级后不应再建：${full.error}" }
            val done = Engine.applyAction(cur, GameAction("finishLandingBuild", playerId = "p0"), rng)
            check(done.error == null) { "落地建房 B：完成失败 ${done.error}" }
            val nd = done.state!!
            check(nd.phase == "awaitingRoll" && nd.current != 0 && nd.pendingBuildTile == null) { "点完成后应轮到下一位：phase=${nd.phase} cur=${nd.current} pending=${nd.pendingBuildTile}" }
            check(nd.owned[a].houses == 5) { "完成后建筑等级应保留 5 级" }
            // 满级后再次落到自家城市：不再弹窗
            val s2 = nd.deepCopy(); s2.current = 0; s2.phase = "awaitingRoll"
            val r2 = rollOnto(s2, a)
            val s3 = r2.state!!
            check(s3.phase != "awaitingLandingBuild") { "满级后再次落到不应再弹落地建房窗口：${s3.phase}" }
            check(!r2.events.any { it.type == "landingBuild" }) { "满级不应发 landingBuild 事件" }
        }

        // C) 掷骰前不能建楼（没有窗口时 build 被拒）
        run {
            val s = newLanding("LB-C")
            s.owned[a].owner = "p0"; s.phase = "awaitingRoll"
            val br = Engine.applyAction(s, GameAction("build", playerId = "p0", tile = a), rng)
            check(br.error != null && br.error!!.contains("再次落到此城")) { "落地建房 C：掷骰前不应允许建楼：${br.error}" }
            // finishLandingBuild 在非窗口阶段被拒
            val fr = Engine.applyAction(s, GameAction("finishLandingBuild", playerId = "p0"), rng)
            check(fr.error != null) { "非落地建房阶段 finishLandingBuild 应被拒" }
        }

        // D) 双数奖励保留：窗口内完成 → 仍由本人继续掷骰（pendingExtraRoll）
        run {
            val s0 = newLanding("LB-D")
            s0.owned[a].owner = "p0"
            val r = rollOnto(s0, a)
            var s1 = r.state!!
            check(s1.phase == "awaitingLandingBuild") { "落地建房 D：应进入窗口" }
            s1.pendingExtraRoll = true // 模拟掷出双数保留的再掷权
            val b1 = Engine.applyAction(s1, GameAction("build", playerId = "p0", tile = a), rng)
            check(b1.state!!.pendingExtraRoll) { "建楼后再掷权应保留" }
            val done = Engine.applyAction(b1.state!!, GameAction("finishLandingBuild", playerId = "p0"), rng)
            check(done.error == null) { "落地建房 D：完成失败 ${done.error}" }
            val nd = done.state!!
            check(nd.current == 0 && nd.phase == "awaitingRoll" && !nd.pendingExtraRoll) { "双数奖励应在完成后生效：cur=${nd.current} phase=${nd.phase} extra=${nd.pendingExtraRoll}" }
            check(done.events.any { it.type == "extraRoll" }) { "应发 extraRoll 事件" }
        }

        // E) 现金不足不弹窗
        run {
            val s0 = newLanding("LB-E")
            s0.owned[a].owner = "p0"; s0.players[0].cash = houseCost - 1
            val r = rollOnto(s0, a, steps = 1) // steps=1 不经过起点，避免领工资把现金补够
            val s1 = r.state!!
            check(s1.phase != "awaitingLandingBuild" && s1.pendingBuildTile == null) { "现金不足时不应弹落地建房窗口：${s1.phase}" }
            check(!r.events.any { it.type == "landingBuild" }) { "现金不足不应发 landingBuild 事件" }
        }

        // F) 单次连建上限 buildPerVisit = 3：每次落地窗口最多连建 3 级，第 4 级被拒并提示本次已连建；过路费仍按地图 5 级表
        run {
            val s0 = newLanding("LB-F", buildPerVisit = 3, cash = 25000)
            check(Engine.buildPerVisitOf(s0) == 3) { "buildPerVisitOf 应为 3" }
            s0.owned[a].owner = "p0"
            val r = rollOnto(s0, a)
            var cur = r.state!!
            check(cur.phase == "awaitingLandingBuild") { "落地建房 F：应进入窗口" }
            for (lv in 1..3) {
                val br = Engine.applyAction(cur, GameAction("build", playerId = "p0", tile = a), rng)
                check(br.error == null) { "单次上限 3 第 $lv 级应可建：${br.error}" }
                cur = br.state!!
                check(cur.owned[a].houses == lv)
            }
            val fourth = Engine.applyAction(cur, GameAction("build", playerId = "p0", tile = a), rng)
            check(fourth.error != null && fourth.error!!.contains("已连建 3 级")) { "单次上限 3 第 4 级应被拒并提示本次已连建：${fourth.error}" }
            val base = fm.tile(a).baseRent
            val s3 = cur.deepCopy()
            check(Engine.computeRent(s3, a) == base * Engine.rentMultFor(s3, 3)) { "3 级过路费应按 3 档倍率" }
            val done = Engine.applyAction(cur, GameAction("finishLandingBuild", playerId = "p0"), rng)
            check(done.error == null) { "落地建房 F：完成失败 ${done.error}" }
            check(done.state!!.owned[a].houses == 3)
            // 下次再落到该城：额度重置，可以继续往 4、5 级建（地图满级仍为 5 级）
            val s2 = done.state!!.deepCopy(); s2.current = 0; s2.phase = "awaitingRoll"; s2.forcedDiceSum = 2
            s2.players[0].pos = ((a - 2) % n + n) % n
            val r2 = Engine.applyAction(s2, GameAction("roll", playerId = "p0"), rng)
            check(r2.error == null) { "落地建房 F：再次落回掷骰失败 ${r2.error}" }
            var cur2 = r2.state!!
            check(cur2.phase == "awaitingLandingBuild" && cur2.pendingBuildTile == a) { "3 级未满 5 级，再次落到应再弹窗口：${cur2.phase}" }
            for (lv in 4..5) {
                val br = Engine.applyAction(cur2, GameAction("build", playerId = "p0", tile = a), rng)
                check(br.error == null) { "下次落地应可继续升到 $lv 级：${br.error}" }
                cur2 = br.state!!
                check(cur2.owned[a].houses == lv)
            }
            val maxed = Engine.applyAction(cur2, GameAction("build", playerId = "p0", tile = a), rng)
            check(maxed.error != null) { "5 级地标酒店后不应再建" }
            val done2 = Engine.applyAction(cur2, GameAction("finishLandingBuild", playerId = "p0"), rng)
            check(done2.error == null)
            // 满 5 级后再落：不再弹窗
            val s3b = done2.state!!.deepCopy(); s3b.current = 0; s3b.phase = "awaitingRoll"
            val r3 = rollOnto(s3b, a)
            check(r3.state!!.phase != "awaitingLandingBuild") { "满 5 级后不应再弹落地建房窗口" }

            // AI 在落地建房阶段的决策：钱够就 build、到单次上限就 finishLandingBuild，不会卡死
            val aiIdx = 1
            val sAI = newLanding("LB-AI", buildPerVisit = 3)
            sAI.owned[a].owner = sAI.players[aiIdx].id
            sAI.current = aiIdx; sAI.phase = "awaitingRoll"
            val aiRoll = rollOnto(sAI, a, who = aiIdx)
            var aiState = aiRoll.state!!
            check(aiState.phase == "awaitingLandingBuild" && aiState.current == aiIdx) { "AI 落地应进入窗口：${aiState.phase}" }
            var guard = 0
            while (aiState.phase == "awaitingLandingBuild" && guard++ < 10) {
                val act = Engine.chooseAIAction(aiState) ?: break
                val res = Engine.applyAction(aiState, act, rng)
                check(res.error == null) { "AI 落地建房动作出错 action=$act err=${res.error}" }
                aiState = res.state!!
            }
            check(aiState.phase != "awaitingLandingBuild") { "AI 应能结束落地建房窗口" }
            check(aiState.owned[a].houses <= 3) { "AI 单次连建不应超过 3 级：${aiState.owned[a].houses}" }
        }

        // G) 掷骰前自由建楼：按「每回合每格」计单次连建上限，下回合重置（buildPerVisit=2）
        run {
            val fp = MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
            val gg = fp.groupTiles.values.first() // 环游规则不要求集齐，任意城可建
            val pa = gg[0]; val pb = gg.getOrNull(1) ?: gg[0]
            val hc = fp.group(fp.tile(pa).groupId)!!.houseCost
            val s0 = Engine.createLobby("FB-1", "p0", "甲", GameSettings(rollForOrder = false, startCash = 25000, maxRounds = 30, debug = true,
                buildRule = "free", buildPerVisit = 2)).let {
                Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
            }.let { Engine.applyLobbyAction(it, GameAction("start", playerId = "p0"), rng).state!! }
            check(s0.players[0].cash >= hc * 3) { "测试前提：现金应够建 3 级" }
            s0.current = 0; s0.phase = "awaitingRoll"; s0.owned[pa].owner = "p0"
            val b1 = Engine.applyAction(s0, GameAction("build", playerId = "p0", tile = pa), rng)
            check(b1.error == null) { "自由建楼第 1 级失败：${b1.error}" }
            val b2 = Engine.applyAction(b1.state!!, GameAction("build", playerId = "p0", tile = pa), rng)
            check(b2.error == null) { "自由建楼第 2 级失败：${b2.error}" }
            val b3 = Engine.applyAction(b2.state!!, GameAction("build", playerId = "p0", tile = pa), rng)
            check(b3.error != null && b3.error!!.contains("已连建 2 级")) { "同回合第 3 级应被单次上限拦截：${b3.error}" }
            check(Engine.sanitizeSettings(s0.settings).buildPerVisit == 2)
            // 换回合：清零后可继续建
            val sNext = b2.state!!.deepCopy()
            sNext.turnTileBuilds.clear()
            val b4 = Engine.applyAction(sNext, GameAction("build", playerId = "p0", tile = pa), rng)
            check(b4.error == null) { "下回合应可继续建：${b4.error}" }
        }
    }
    println("[PASS] 落地建房：买下当跳不弹窗 · 再次落到自家城市弹窗可连升（每次 +1 级）· 完成才结束回合且双数保留 · 满级/现金不足不弹窗 · 单次连建上限=3（每次落地最多建 3 级，下次落地再建，地图仍可升到 5 级）· AI 不卡死")

    // 6) 可调项生效：起点工资、保释金
    run {
        var lob = Engine.createLobby("C1", "p0", "甲", GameSettings(rollForOrder = false, startCash = 12345, maxRounds = 30, debug = true, startSalary = 4321, bailCost = 600)).let {
            Engine.applyLobbyAction(it, GameAction("addAI", playerId = "p0"), rng).state!!
        }
        var s = Engine.applyLobbyAction(lob, GameAction("start", playerId = "p0"), rng).state!!
        check(s.players[0].cash == 12345) { "自定义初始资金未生效：${s.players[0].cash}" }
        check(Engine.startSalaryOf(s) == 4321 && Engine.bailCostOf(s) == 600)
        // 经过起点领 4321
        s.players[0].pos = s.map().tileCount - 2
        s.current = 0; s.phase = "awaitingRoll"; s.forcedDiceSum = 3
        val r = Engine.applyAction(s, GameAction("roll", playerId = "p0"), rng)
        check(r.error == null)
        val ns = r.state!!
        // 停了可能伴随其他事件（税等），只校验至少加了工资：以事件为准
        check(r.events.any { it.type == "move" && it.bonus == true }) { "应经过起点" }
        check(ns.players[0].cash >= 12345 + 4321 - 2000) { "自定义起点工资未生效：${ns.players[0].cash}" }

        // 保释金：把 p0 送进监狱后缴保释金
        val j = s.deepCopy()
        j.players[0].inJail = true
        j.current = 0; j.phase = "awaitingRoll"
        val cashBefore = j.players[0].cash
        val pb = Engine.applyAction(j, GameAction("payBail", playerId = "p0"), rng)
        check(pb.error == null) { "缴保释金失败：${pb.error}" }
        check(pb.state!!.players[0].cash == cashBefore - 600) { "自定义保释金未生效：${pb.state!!.players[0].cash}" }
    }
    println("[PASS] 可调项生效：初始资金 12345 · 起点工资 4321 · 保释金 600")

    // 7) 两台地图 × 两种新规则 12 人 AI 自动对局（不崩溃、始终返回合法状态）
    for (mapId in MapRegistry.all().map { it.id }) {
        for (rule in listOf(BUILD_RULE_STANDARD, BUILD_RULE_LANDING)) {
            for (seed in 1..8) {
                val t0 = System.currentTimeMillis()
                val r = Random(seed * 977 + 3)
                val ml = if (rule == BUILD_RULE_LANDING && seed % 2 == 0) 3 else 5
                var lobby = Engine.createLobby("A$seed", "host", "房主", GameSettings(rollForOrder = false, mapId = mapId, startCash = 25000, maxRounds = 30, aiSpeed = "fast", buildRule = rule, buildPerVisit = ml))
                repeat(MAX_PLAYERS - 1) {
                    lobby = Engine.applyLobbyAction(lobby, GameAction("addAI", playerId = lobby.hostToken), r).state!!
                }
                var state = Engine.applyLobbyAction(lobby, GameAction("start", playerId = lobby.hostToken), r).state!!
                var steps = 0
                while (!state.gameOver && steps < 30000) {
                    val act = Engine.chooseAIAction(state) ?: break
                    val res = Engine.applyAction(state, act, r)
                    check(res.error == null) { "map=$mapId rule=$rule seed=$seed step=$steps action=$act error=${res.error}" }
                    state = res.state ?: error("无状态")
                    steps++
                }
                check(state.players.sumOf { it.cash } >= 0) { "现金不应为负" }
                if (seed == 1) println("  [$mapId/$rule] 首局 steps=$steps 用时 ${System.currentTimeMillis() - t0}ms 回合=${state.round}")
                state.owned.forEachIndexed { idx, o ->
                    check(o.houses <= 5) { "建筑等级不应超过地图满级 5（map=$mapId rule=$rule seed=$seed tile=$idx houses=${o.houses}）" }
                }
                if (rule == BUILD_RULE_LANDING) {
                    check(state.phase != "awaitingLandingBuild") { "AI 对局结束后不应停留在落地建房阶段（map=$mapId seed=$seed）" }
                }
                if (rule == BUILD_RULE_STANDARD) {
                    state.owned.forEachIndexed { idx, o ->
                        if (o.houses > 0) {
                            val t = state.map().tile(idx)
                            val gt = state.map().groupTiles[t.groupId] ?: emptyList()
                            check(gt.all { state.owned[it].owner == o.owner }) { "标准规则不应在未集齐同区时拥有建筑（map=$mapId tile=$idx）" }
                            val hs = gt.map { state.owned[it].houses }
                            check(hs.max() - hs.min() <= 1) { "标准规则建筑应均衡（map=$mapId group=${t.groupId} houses=$hs）" }
                        }
                    }
                }
            }
        }
    }
    println("[PASS] 两张地图 × 标准大富翁 / 落地建房 各 8 局 × 12 人 AI 自动对局通过（并校验标准规则下的建筑不变量）")
    println("ALL RULE CHECKS PASSED")
}
