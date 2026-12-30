package com.doubao.worldtour.game

/**
 * 第四张地图：大富翁 · 昭通之旅（48 格 · 13×13 外圈 · 11 县市区 × 3 处地产 + 3 座水电站）。
 *
 * 每个县市区挑 3 处当地最出名的「小镇 / 县城 / 景区」，同一县的 3 格沿路随机错开 2–6 格；
 * 3 座水电站（白鹤滩 / 溪洛渡 / 向家坝）分置三处、统一价 ¥2,600，每点过路费 ¥150，
 * 过路费点数由付款方投骰决定（持 1/2/3 座分别 ×1 / ×1.25 / ×1.5）。
 * 地价 800–4,300，基础过路费 = 地价 × 10%，造价 500 / 700 / 900 / 1200 / 1300。
 */
object ZhaotongTourMap {
    const val MAP_ID = "zhaotong-tour"

    private const val STATION_PRICE = 2600
    private const val STATION_PER_PIP = 150

    private data class County(
        val id: String, val name: String, val color: Long, val houseCost: Int,
        val tiles: List<Triple<String, String, Int>> // shortName, fullName, price
    )

    private val counties = listOf(
        County("ludian", "鲁甸", 0xFFE25B4A, 500, listOf(
            Triple("龙头山", "鲁甸·龙头山", 800), Triple("鲁甸", "鲁甸·县城", 900), Triple("太阳湖", "鲁甸·太阳湖", 1000)
        )),
        County("yanjin", "盐津", 0xFFE3A12F, 500, listOf(
            Triple("盐井古镇", "盐津·盐井古镇", 800), Triple("盐津", "盐津·县城", 900), Triple("豆沙关", "盐津·豆沙关", 1000)
        )),
        County("daguan", "大关", 0xFFD98A3D, 500, listOf(
            Triple("天星", "大关·天星", 900), Triple("大关", "大关·县城", 1000), Triple("黄连河", "大关·黄连河", 1100)
        )),
        County("suijiang", "绥江", 0xFF16B3A3, 700, listOf(
            Triple("南岸", "绥江·南岸", 1200), Triple("绥江", "绥江·县城", 1400), Triple("长江东转", "绥江·长江东转", 1600)
        )),
        County("qiaojia", "巧家", 0xFF3E9C6B, 700, listOf(
            Triple("蒙姑", "巧家·蒙姑", 1200), Triple("巧家", "巧家·县城", 1400), Triple("药山", "巧家·药山", 1600)
        )),
        County("yongshan", "永善", 0xFF4C7DF0, 700, listOf(
            Triple("桧溪", "永善·桧溪", 1300), Triple("永善", "永善·县城", 1500), Triple("马楠云上草原", "永善·马楠云上草原", 1700)
        )),
        County("yiliang", "彝良", 0xFF9B63E8, 900, listOf(
            Triple("牛街古镇", "彝良·牛街古镇", 1800), Triple("彝良", "彝良·县城", 2100), Triple("小草坝", "彝良·小草坝", 2400)
        )),
        County("weixin", "威信", 0xFFE45C93, 900, listOf(
            Triple("水田", "威信·水田", 1800), Triple("威信", "威信·县城", 2100), Triple("扎西会议", "威信·扎西会议", 2400)
        )),
        County("zhenxiong", "镇雄", 0xFFB05CE0, 900, listOf(
            Triple("泼机", "镇雄·泼机", 2000), Triple("镇雄", "镇雄·县城", 2300), Triple("五德天坑", "镇雄·五德天坑", 2600)
        )),
        County("shuifu", "水富", 0xFF35B4D6, 1200, listOf(
            Triple("太平", "水富·太平", 2700), Triple("水富", "水富·县城", 3100), Triple("西部大峡谷", "水富·西部大峡谷", 3800)
        )),
        County("zhaoyang", "昭阳", 0xFFF0C667, 1300, listOf(
            Triple("洒渔", "昭阳·洒渔", 3000), Triple("昭阳", "昭阳·县城", 3500), Triple("大山包", "昭阳·大山包", 4300)
        ))
    )

    /** 最终 48 格编排：同县三格沿路错开 2–6 格，水电站分置 17 / 20 / 37。 */
    private val layout: List<Pair<String, String>> = listOf(
        "start" to "",
        "city" to "ludian#0", "city" to "yanjin#0", "city" to "ludian#1",
        "chance" to "",
        "city" to "daguan#0", "city" to "yanjin#1",
        "destiny" to "",
        "city" to "daguan#1", "city" to "ludian#2", "city" to "yanjin#2", "city" to "daguan#2",
        "jail" to "",
        "city" to "suijiang#0", "city" to "qiaojia#0", "city" to "yongshan#0", "city" to "suijiang#1",
        "station" to "白鹤滩水电站",
        "city" to "qiaojia#1", "city" to "yongshan#1",
        "station" to "溪洛渡水电站",
        "city" to "qiaojia#2", "city" to "suijiang#2", "city" to "yongshan#2",
        "parking" to "",
        "city" to "yiliang#0", "city" to "weixin#0", "city" to "zhenxiong#0", "city" to "yiliang#1",
        "chance" to "",
        "city" to "weixin#1",
        "destiny" to "",
        "city" to "zhenxiong#1", "city" to "weixin#2", "city" to "yiliang#2", "city" to "zhenxiong#2",
        "gotojail" to "",
        "station" to "向家坝水电站",
        "chance" to "",
        "tax" to "景区门票",
        "city" to "shuifu#0", "city" to "zhaoyang#0", "city" to "shuifu#1",
        "destiny" to "",
        "city" to "zhaoyang#1",
        "tax" to "生态保护费",
        "city" to "shuifu#2", "city" to "zhaoyang#2"
    )

    private val econ = CardPacks.Econ(
        gainBig = 2500, gainMid = 1500, loseBig = 1200, loseMid = 800,
        each = 250, perProp = 150, perHouse = 120, steal = 500, donate = 300, freeBuild = 1500
    )

    fun build(): BoardMap {
        require(layout.size == 48) { "昭通之旅应为 48 格，实际 ${layout.size}" }
        val groups = counties.map { c -> GroupDef(c.id, c.name, c.color, c.houseCost) }
        val tiles = mutableListOf<TileDef>()
        val accent = 0xFFF0C667

        for ((type, arg) in layout) {
            val idx = tiles.size
            when (type) {
                "city" -> {
                    val (gid, n) = arg.split("#")
                    val c = counties.first { it.id == gid }
                    val (short, full, price) = c.tiles[n.toInt()]
                    val rent = price / 10
                    tiles += TileDef(
                        index = idx, type = "property", name = full, shortName = short,
                        price = price, baseRent = rent, groupId = gid,
                        note = "${c.name} · 过路费 ¥$rent · 造价 ¥${c.houseCost}"
                    )
                }
                "station" -> {
                    tiles += TileDef(
                        index = idx, type = "station", name = arg, shortName = arg,
                        price = STATION_PRICE, baseRent = STATION_PER_PIP,
                        note = "水电站 · 每点过路费 ¥$STATION_PER_PIP，落在上面由付款方投骰决定点数"
                    )
                }
                "start" -> tiles += TileDef(idx, "start", "起点", "起点", note = "经过或停留可领取起点工资")
                "jail" -> tiles += TileDef(idx, "jail", "监狱", "监狱", note = "路过探监，无需停留")
                "parking" -> tiles += TileDef(idx, "parking", "免费停车", "免费停车", note = "领走全部奖池")
                "gotojail" -> tiles += TileDef(idx, "gotojail", "前往监狱", "前往监狱", note = "立即前往监狱")
                "chance" -> tiles += TileDef(idx, "chance", "机会", "机会", note = "抽一张机会卡")
                "destiny" -> tiles += TileDef(idx, "destiny", "命运", "命运", note = "抽一张命运卡")
                "tax" -> {
                    val amount = if (arg == "景区门票") 1200 else 1500
                    tiles += TileDef(idx, "tax", arg, arg, amount = amount, note = "缴纳$arg ¥$amount")
                }
            }
        }

        return BoardMap(
            id = MAP_ID,
            name = "大富翁 · 昭通之旅",
            subtitle = "48 格 · 11 县市区 33 处名景 + 3 座水电站 · 3–4 人约 1 小时",
            cols = 13, rows = 13,
            accentArgb = accent,
            groups = groups,
            tiles = tiles,
            chanceCards = CardPacks.chance("z", "昭通", econ),
            destinyCards = CardPacks.destiny("z", "昭通", econ, parkingIndex = 24),
            defaultStartCash = 25000,
            defaultMaxRounds = 30,
            startSalary = 3000,
            bailCost = 1500
        )
    }
}