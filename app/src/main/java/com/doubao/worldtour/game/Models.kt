package com.doubao.worldtour.game

const val MAX_PLAYERS = 12
const val MIN_PLAYERS = 2
const val TCP_PORT_BASE = 45873
const val DISCOVERY_PORT = 45874
const val GO_SALARY_DEFAULT = 3000
const val BAIL_DEFAULT = 1500
const val MIN_START_CASH = 5000
const val MAX_START_CASH = 200000
const val START_CASH_STEP = 1000
const val BUILD_RULE_FREE = "free"
const val BUILD_RULE_LANDING = "landing"
const val BUILD_RULE_STANDARD = "standard"
/** 标准大富翁过路费倍率：空地 1×，1–4 级小楼 5/15/45/80×，5 级地标酒店 100×（相对地图的基础过路费）。 */
val STANDARD_RENT_MULT = intArrayOf(1, 5, 15, 45, 80, 100)
const val MAX_HOUSES = 5
const val RENT_MULTIPLIERS = "1,3,6,10,14,20"
val RENT_MULT = intArrayOf(1, 3, 6, 10, 14, 20)

/** 12 个高区分度玩家颜色（ARGB） */
val PLAYER_COLORS = longArrayOf(
    0xFFFF5D73, 0xFF4DA3FF, 0xFFFFC857, 0xFF32D583,
    0xFFB784FF, 0xFF39D5E8, 0xFFFF8B4D, 0xFFFF7AD9,
    0xFFC6E35A, 0xFF9AA8FF, 0xFFF26B5B, 0xFF5FE0B7
)

val AI_NAMES = listOf(
    "小旅", "阿游", "球球", "米娅", "老K", "飞飞",
    "小满", "途途", "木木", "星野", "可可", "船长"
)

/** 地区（颜色组）定义 */
data class GroupDef(
    val id: String,
    val name: String,
    val colorArgb: Long,
    val houseCost: Int
)

/**
 * 地图格定义。支持的类型：
 * start / property / chance / destiny / tax / jail / parking / gotojail / station（水电站）
 * 水电站：price = 购买价，baseRent = 每点过路费（落在上面由付款方投骰决定点数）
 */
data class TileDef(
    val index: Int,
    val type: String,
    val name: String,
    val shortName: String = name,
    val nameEn: String = "",
    val price: Int = 0,
    val baseRent: Int = 0,
    val groupId: String? = null,
    val amount: Int = 0,
    val note: String = ""
)

/**
 * 机会 / 命运卡。effect 支持的基础效果原语：
 * gain, lose, moveSteps, moveTo, collectEach, payEach, goToJail, jailFree,
 * teleportUnowned, freeBuild, perPropGain, perPropLose
 */
data class CardDef(
    val id: String,
    val deck: String,
    val title: String,
    val text: String,
    val icon: String,
    val effect: String,
    val value: Int = 0
)

/**
 * 地图接口。新增地图只需构造一个 BoardMap 并调用 MapRegistry.register(...)：
 * 引擎、棋盘渲染、房间设置都会自动适配，无需改动规则代码。
 */
data class BoardMap(
    val id: String,
    val name: String,
    val subtitle: String,
    val cols: Int,
    val rows: Int,
    val accentArgb: Long,
    val groups: List<GroupDef>,
    val tiles: List<TileDef>,
    val chanceCards: List<CardDef>,
    val destinyCards: List<CardDef>,
    val defaultStartCash: Int = 25000,
    val defaultMaxRounds: Int = 30,
    val startSalary: Int = GO_SALARY_DEFAULT,
    val bailCost: Int = BAIL_DEFAULT
) {
    val tileCount: Int get() = tiles.size
    val propertyCount: Int get() = tiles.count { it.type == "property" }
    val groupTiles: Map<String, List<Int>> by lazy {
        tiles.filter { it.type == "property" && it.groupId != null }.groupBy { it.groupId!! }.mapValues { e -> e.value.map { it.index } }
    }

    fun tile(index: Int): TileDef = tiles[((index % tileCount) + tileCount) % tileCount]
    fun group(id: String?): GroupDef? = groups.firstOrNull { it.id == id }
    fun chance(): List<CardDef> = chanceCards
    fun destiny(): List<CardDef> = destinyCards
    fun jailIndex(): Int = tiles.firstOrNull { it.type == "jail" }?.index ?: 0
    fun cornerIndices(): List<Int> = listOf(0, cols - 1, cols + rows - 2, 2 * cols + rows - 3)
}

data class GameSettings(
    val mapId: String = MapRegistry.DEFAULT_MAP_ID,
    val startCash: Int = 25000,
    val maxRounds: Int = 30,
    val aiSpeed: String = "normal",
    val debug: Boolean = false,
    /**
     * 规则模式：
     * free     = 环游规则（现规则，掷骰前随时给任意自有城市建房，集齐同区全体过路费 ×2）
     * landing  = 落地建房（买下那一跳不算；之后再次落到自己的城市时弹出「落地建房」窗口，可连续为这一格加盖，完成后结束回合）
     * standard = 标准大富翁（每张地图按自身地价/基础过路费/造价套用：集齐同区才能建房、同区均衡建造、
     *            过路费 1/5/15/45/80/100×、空地集齐 ×2、免费停车不设奖池、起点停留无额外奖励、三次双数入狱）
     */
    val buildRule: String = BUILD_RULE_FREE,
    /** 经过起点领取的工资；0 表示跟随地图默认（通常 ¥3000） */
    val startSalary: Int = 0,
    /** 保释金；0 表示跟随地图默认（通常 ¥1500） */
    val bailCost: Int = 0,
    /** 集齐同一地区全部城市后，该地区过路费是否 ×2 */
    val regionBonus: Boolean = true,
    /** 连续三次掷出双数是否送进监狱 */
    val tripleDoublesJail: Boolean = true,
    /** 骰子数量：2 = 双骰（默认），1 = 单骰（1–6 步，不设双数：不会再掷、不能双数越狱、不触发连三双数入狱） */
    val diceCount: Int = 2,
    /**
     * 单次连建上限（1–5，默认 5 = 不限，可一路建到 5 级地标酒店）。
     * 落到自家城市的「落地建房」窗口 / 掷骰前自由建楼时每回合每格，一次机会内最多连续建这么多级；下个机会重置。
     * 地图本身的最高等级固定为 5 级，不由设置改变。
     */
    val buildPerVisit: Int = MAX_HOUSES,
    /** 水电站过路费方式：true = 落在上面后由付款方重掷骰子决定点数；false = 直接用刚才移动的点数 */
    val stationReroll: Boolean = true,
    /** 是否启用「水电站」格：关闭后水电站格不可购买、不产生过路费 */
    val stationEnabled: Boolean = true,
    /** 开局是否先由每位玩家摇骰子决定出手顺序（默认开启；关闭则按入座顺序开局） */
    val rollForOrder: Boolean = true
)

data class Player(
    val id: String,
    var name: String,
    var colorIndex: Int,
    val isAI: Boolean = false,
    var isHost: Boolean = false,
    var connected: Boolean = true,
    var pos: Int = 0,
    var cash: Int = 0,
    var inJail: Boolean = false,
    var jailTurns: Int = 0,
    var jailFree: Int = 0,
    var doublesCount: Int = 0,
    var bankrupt: Boolean = false,
    /** 免过路费护身符：下次停在他人地产/水电站时自动免除一次并消耗 */
    var rentShield: Int = 0,
    /** 双倍工资券：下次经过/回到起点时工资 ×2 并消耗 */
    var salaryDouble: Boolean = false
)

/** 资金不足时的待结清欠款（玩家手动拆楼/卖地凑钱，或申请破产）。 */
data class DebtInfo(
    val debtorId: String,
    val payeeId: String? = null,      // null = 付给银行/奖池
    val payeeName: String = "银行",
    val amount: Int,
    val reason: String = "",
    val tile: Int? = null,
    /** bank = 付银行；player = 付给某位玩家；each = 平分付给所有其他玩家 */
    val kind: String = "bank",
    /** 结清后本回合是否还有「再掷一次」 */
    val extraRoll: Boolean = false
)

/** 拍卖会（地产拍卖期间全局暂停：不能掷骰/建房/交易）。 */
data class AuctionState(
    val tile: Int,
    val sellerId: String,
    val startPrice: Int,
    val step: Int,
    val order: MutableList<String> = mutableListOf(),
    var turnIdx: Int = 0,
    var highBid: Int = 0,
    var highBidder: String? = null,
    val passed: MutableList<String> = mutableListOf(),
    /** true = 在待购买阶段为凑钱发起的拍卖，结束后回到 awaitingBuy 继续决定是否购买。 */
    val resumeBuy: Boolean = false,
    /** true = 在欠债筹钱阶段为还债发起的拍卖，结束后回到 awaitingDebt 继续筹钱 / 自动结清。 */
    val resumeDebt: Boolean = false
) {
    fun currentBidderId(): String? = order.getOrNull(turnIdx)
    fun nextBid(): Int = if (highBidder == null) startPrice else highBid + step
}

/**
 * 玩家之间的地产交易请求（需对方同意）。
 * bySeller = false：fromId 是买家、toId 是地产主人（买家求购，卖家回应）；
 * bySeller = true ：卖家主动出售，fromId 是买家、toId 是卖家（卖家要价，买家回应）。
 */
data class TradeOffer(
    val tile: Int,
    val fromId: String,   // 买家
    val toId: String,     // 地产主人（卖家）
    val price: Int,
    val bySeller: Boolean = false,
    /** 买家实际支付的现金部分（v1.4.7：向债主售地时，成交价优先抵扣欠款，剩余才由现金支付）。 */
    val cashPart: Int = 0,
    /** 从卖家欠买家的待结清欠款中抵扣的金额。 */
    val offsetPart: Int = 0
)

/** 玩家间地产交易的金额拆分：先抵扣欠款，再由买家现金支付。 */
data class SaleBreakdown(
    val price: Int,
    val offset: Int,
    val cash: Int,
    val remainingDebt: Int,
    val canOffsetDebt: Boolean = false
)

data class Owned(
    var owner: String? = null,
    var houses: Int = 0
)

data class GameLog(
    val id: Int,
    val text: String,
    val tone: String = "info",
    val playerId: String? = null
)

/**
 * 扁平化事件，便于 Gson 序列化与客户端统一播放动画。
 */
data class GameEvent(
    val type: String,
    val playerId: String? = null,
    val dice: List<Int>? = null,
    val path: List<Int>? = null,
    val from: Int? = null,
    val to: Int? = null,
    val tile: Int? = null,
    val amount: Int? = null,
    val value: Int? = null,
    val delta: Int? = null,
    val houses: Int? = null,
    val deck: String? = null,
    val title: String? = null,
    val text: String? = null,
    val icon: String? = null,
    val reason: String? = null,
    val attempt: Int? = null,
    val round: Int? = null,
    val bonus: Boolean? = null,
    val targetId: String? = null
)

data class GameAction(
    val type: String,
    val playerId: String? = null,
    val tile: Int? = null,
    val amount: Int? = null,
    val value: Int? = null,
    val targetId: String? = null,
    val settings: GameSettings? = null,
    /** 客户端生成的唯一操作号：用于联机重试去重（同一操作号只会被服务端执行一次）。 */
    val actionId: String? = null
)

data class ActionResult(
    val state: GameState? = null,
    val events: List<GameEvent> = emptyList(),
    val error: String? = null
)

data class GameState(
    var phase: String = "lobby", // lobby / awaitingRoll / awaitingBuy / awaitingDebt / auction / gameOver
    var mapId: String = MapRegistry.DEFAULT_MAP_ID,
    var roomCode: String = "",
    var hostToken: String = "",
    var players: MutableList<Player> = mutableListOf(),
    var current: Int = 0,
    var round: Int = 1,
    var owned: MutableList<Owned> = mutableListOf(),
    var dice: List<Int> = listOf(1, 1),
    var pendingPurchase: Int? = null,
    /** 落地建房阶段（awaitingLandingBuild）中本轮可建楼的格子；其他阶段为 null。 */
    var pendingBuildTile: Int? = null,
    var pendingExtraRoll: Boolean = false,
    var freeParkingPot: Int = 0,
    var log: MutableList<GameLog> = mutableListOf(),
    var logSeq: Int = 1,
    var seq: Int = 0,
    var gameOver: Boolean = false,
    var winnerId: String? = null,
    var ranking: MutableList<String> = mutableListOf(),
    var settings: GameSettings = GameSettings(),
    var decks: MutableMap<String, MutableList<Int>> = mutableMapOf(),
    var deckPos: MutableMap<String, Int> = mutableMapOf(),
    var forcedDiceSum: Int? = null,
    var nextAiId: Int = 1,
    var turnBuilds: Int = 0,
    /** 掷骰前自由建楼：本回合每块地已连建的级数（下回合清空）。 */
    var turnTileBuilds: MutableMap<Int, Int> = mutableMapOf(),
    /** 落地建房窗口内本次已连续建的级数（进入窗口时归零）。 */
    var landingBuildCount: Int = 0,
    var pendingDebt: DebtInfo? = null,
    var auction: AuctionState? = null,
    var pendingTrade: TradeOffer? = null,
    /** 开局定出手顺序：待定顺序的分组（队首为当前正在摇骰子的组，组内按点数从高到低排出） */
    var orderRollBlocks: MutableList<MutableList<String>> = mutableListOf(),
    /** 当前组里还没摇骰子的人（按顺序轮到自己摇） */
    var orderRollPending: MutableList<String> = mutableListOf(),
    /** 当前组已摇出的骰子（playerId -> dice） */
    var orderRollRolls: MutableMap<String, List<Int>> = mutableMapOf(),
    /** 已确定的出手顺序（playerId 从先手到后手） */
    var orderRollOrder: MutableList<String> = mutableListOf(),
    /** 定顺序阶段每人摇出的骰子（保留用于结果展示） */
    var orderRollDice: MutableMap<String, List<Int>> = mutableMapOf(),
    /** 第几轮（1 = 初赛，2 起 = 同点加赛） */
    var orderRollRound: Int = 1,
    /** 所有人摇完、顺序已定，等待房主点「开始对局」 */
    var orderRollFinished: Boolean = false
) {
    fun map(): BoardMap = MapRegistry.byId(mapId)
    fun currentPlayer(): Player? = players.getOrNull(current)
    fun player(id: String?): Player? = players.firstOrNull { it.id == id }
    fun isActive(player: Player): Boolean = !player.bankrupt
    fun activeCount(): Int = players.count { !it.bankrupt }

    fun deepCopy(): GameState = copy(
        players = players.map { it.copy() }.toMutableList(),
        owned = owned.map { it.copy() }.toMutableList(),
        dice = dice.toList(),
        log = log.map { it.copy() }.toMutableList(),
        ranking = ranking.toMutableList(),
        settings = settings.copy(),
        decks = decks.map { (k, v) -> k to v.toMutableList() }.toMap().toMutableMap(),
        deckPos = deckPos.toMutableMap(),
        turnTileBuilds = turnTileBuilds.toMutableMap(),
        pendingDebt = pendingDebt?.copy(),
        auction = auction?.let { a ->
            a.copy(order = a.order.toMutableList(), passed = a.passed.toMutableList())
        },
        pendingTrade = pendingTrade?.copy(),
        orderRollBlocks = orderRollBlocks.map { it.toMutableList() }.toMutableList(),
        orderRollPending = orderRollPending.toMutableList(),
        orderRollRolls = orderRollRolls.mapValues { it.value.toList() }.toMutableMap(),
        orderRollDice = orderRollDice.mapValues { it.value.toList() }.toMutableMap(),
        orderRollOrder = orderRollOrder.toMutableList()
    )

    fun addLog(text: String, tone: String = "info", playerId: String? = null) {
        log.add(GameLog(logSeq++, text, tone, playerId))
        while (log.size > 140) log.removeAt(0)
    }
}

/** 棋盘几何：按顺时针方向从右下角（起点）沿矩形外圈编号。 */
fun tileGrid(index: Int, cols: Int, rows: Int): IntArray {
    val n = 2 * cols + 2 * rows - 4
    val i = ((index % n) + n) % n
    return when {
        i < cols -> intArrayOf(cols - 1 - i, rows - 1)
        i < cols + rows - 1 -> intArrayOf(0, rows - 1 - (i - cols) - 1)
        i < 2 * cols + rows - 2 -> intArrayOf(1 + (i - (cols + rows - 1)), 0)
        else -> intArrayOf(cols - 1, 1 + (i - (2 * cols + rows - 2)))
    }
}