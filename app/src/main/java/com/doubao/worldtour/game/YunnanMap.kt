package com.doubao.worldtour.game

/**
 * 第三张地图：大富翁 · 云南小环线（28 格 · 8×8 外圈 · 8 州市 · 16 处招牌地标）。
 *
 * 定位「快局地图」：3–4 人一局正好一小时左右玩完——
 *  - 棋盘只有 28 格，绕一圈只要 4 次左右掷骰，踩到别人地产的频率是大地图的两倍；
 *  - 每个州市只有 2 处地标，集齐很快，过路费 ×2 来得早；
 *  - 地价 200–950（每档 50），基础过路费 = 地价 × 10%（与中国之旅一致），
 *    造价 120–300，初始资金 10,000、起点工资 2,000，回合上限默认 20 回合。
 *
 * 通过 MapRegistry.register(...) 挂载；规则引擎、棋盘渲染、联机协议、AI 都无需任何改动。
 */
object YunnanLoopMap {
    const val MAP_ID = "yunnan-loop"

    private data class Region(
        val id: String, val name: String, val color: Long, val houseCost: Int,
        val cities: List<Triple<String, String, String>> // shortName, fullName, English
    )

    private val regions = listOf(
        Region("zhaotong", "昭通", 0xFFE25B4A, 120, listOf(
            Triple("大山包", "昭通·大山包", "Dashanbao"), Triple("昭通古城", "昭通·昭通古城", "Zhaotong Old Town")
        )),
        Region("qujing", "曲靖", 0xFFE3A12F, 150, listOf(
            Triple("罗平油菜花", "曲靖·罗平油菜花海", "Luoping Rapeseed"), Triple("彩色沙林", "曲靖·彩色沙林", "Colored Sand Forest")
        )),
        Region("kunming", "昆明", 0xFF16B3A3, 180, listOf(
            Triple("石林", "昆明·石林", "Stone Forest"), Triple("滇池", "昆明·滇池", "Dianchi Lake")
        )),
        Region("honghe", "红河", 0xFF3E9C6B, 200, listOf(
            Triple("元阳梯田", "红河·元阳梯田", "Yuanyang Terraces"), Triple("建水古城", "红河·建水古城", "Jianshui Old Town")
        )),
        Region("banna", "西双版纳", 0xFF4C7DF0, 220, listOf(
            Triple("野象谷", "西双版纳·野象谷", "Wild Elephant Valley"), Triple("告庄西双景", "西双版纳·告庄西双景", "Gaozhuang Night Market")
        )),
        Region("dali", "大理", 0xFF9B63E8, 250, listOf(
            Triple("洱海", "大理·洱海", "Erhai Lake"), Triple("崇圣寺三塔", "大理·崇圣寺三塔", "Three Pagodas")
        )),
        Region("lijiang", "丽江", 0xFF35B4D6, 280, listOf(
            Triple("丽江古城", "丽江·丽江古城", "Lijiang Old Town"), Triple("玉龙雪山", "丽江·玉龙雪山", "Jade Dragon Snow Mountain")
        )),
        Region("diqing", "迪庆", 0xFFE45C93, 300, listOf(
            Triple("梅里雪山", "迪庆·梅里雪山", "Meili Snow Mountain"), Triple("普达措", "迪庆·普达措", "Potatso National Park")
        ))
    )

    private val econ = CardPacks.Econ(
        gainBig = 1000, gainMid = 800, loseBig = 600, loseMid = 400,
        each = 100, perProp = 80, perHouse = 60, steal = 400, donate = 200, freeBuild = 800
    )

    fun build(): BoardMap {
        val groups = regions.map { r -> GroupDef(r.id, r.name, r.color, r.houseCost) }
        val queues = regions.associate { r -> r.id to ArrayDeque(r.cities) }
        val tiles = mutableListOf<TileDef>()
        val accent = 0xFFF0C667

        fun corner(type: String, name: String, en: String, note: String) {
            tiles += TileDef(index = tiles.size, type = type, name = name, shortName = name, nameEn = en, note = note)
        }
        fun city(groupId: String, price: Int) {
            val r = regions.first { it.id == groupId }
            val c = queues[groupId]!!.removeFirst()
            val rent = price / 10
            tiles += TileDef(
                index = tiles.size, type = "property", name = c.second, shortName = c.first, nameEn = c.third,
                price = price, baseRent = rent, groupId = groupId,
                note = "${r.name} · 过路费 ¥$rent · 造价 ¥${r.houseCost}"
            )
        }
        fun special(type: String, name: String, amount: Int = 0, note: String = "", short: String = name) {
            tiles += TileDef(index = tiles.size, type = type, name = name, shortName = short, amount = amount, note = note)
        }

        // 0 起点（右下角）
        corner("start", "起点", "START", "经过或停留可领取起点工资")
        // 底边 1..6：昭通 → 机会 → 曲靖 → 命运
        city("zhaotong", 200); city("zhaotong", 250)
        special("chance", "机会", note = "抽一张机会卡")
        city("qujing", 300); city("qujing", 350)
        special("destiny", "命运", note = "抽一张命运卡")
        // 7 监狱（左下角）
        corner("jail", "监狱", "JAIL", "路过探监，无需停留")
        // 左边 8..13：昆明 → 景区门票 → 红河 → 机会
        city("kunming", 400); city("kunming", 450)
        special("tax", "景区门票", 400, "缴纳景区门票 ¥400", short = "门票")
        city("honghe", 500); city("honghe", 550)
        special("chance", "机会", note = "抽一张机会卡")
        // 14 免费停车（左上角）
        corner("parking", "免费停车", "PARKING", "领走全部奖池")
        // 上边 15..20：西双版纳 → 命运 → 大理 → 机会
        city("banna", 600); city("banna", 650)
        special("destiny", "命运", note = "抽一张命运卡")
        city("dali", 700); city("dali", 750)
        special("chance", "机会", note = "抽一张机会卡")
        // 21 前往监狱（右上角）
        corner("gotojail", "前往监狱", "GO TO JAIL", "立即前往监狱")
        // 右边 22..27：丽江 → 高原环保费 → 迪庆 → 命运
        city("lijiang", 800); city("lijiang", 850)
        special("tax", "高原环保费", 500, "缴纳高原环保费 ¥500", short = "环保费")
        city("diqing", 900); city("diqing", 950)
        special("destiny", "命运", note = "抽一张命运卡")

        return BoardMap(
            id = MAP_ID,
            name = "大富翁 · 云南小环线",
            subtitle = "28 格快局地图 · 8 州市 · 16 处招牌地标 · 3–4 人约 1 小时",
            cols = 8, rows = 8,
            accentArgb = accent,
            groups = groups,
            tiles = tiles,
            chanceCards = CardPacks.chance("y", "彩云之南", econ),
            destinyCards = CardPacks.destiny("y", "彩云之南", econ, parkingIndex = 14),
            defaultStartCash = 10000,
            defaultMaxRounds = 20,
            startSalary = 2000,
            bailCost = 800
        )
    }
}