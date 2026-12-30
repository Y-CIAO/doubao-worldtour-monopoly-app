package com.doubao.worldtour.game

/**
 * 地图注册中心。
 * 后续增加地图：新建一个构造 BoardMap 的 Kotlin 文件，并在 init 中调用 MapRegistry.register(map)。
 * 规则引擎、选图界面、联机协议以及棋盘渲染都不需要改动。
 */
object MapRegistry {
    const val DEFAULT_MAP_ID = "world-tour"
    private val maps = LinkedHashMap<String, BoardMap>()

    init {
        register(WorldTourMap.build())
        register(ChinaTourMap.build())
        register(YunnanLoopMap.build())
        register(ZhaotongTourMap.build())
    }

    fun register(map: BoardMap) {
        val errors = validate(map)
        require(errors.isEmpty()) { "地图 ${map.id} 校验失败：${errors.joinToString("；")}" }
        maps[map.id] = map
    }

    fun byId(id: String?): BoardMap = maps[id] ?: maps[DEFAULT_MAP_ID] ?: maps.values.first()
    fun all(): List<BoardMap> = maps.values.toList()
    fun exists(id: String?): Boolean = id != null && maps.containsKey(id)

    /** 地图接口契约检查，保证新地图能被引擎与棋盘正确渲染。 */
    fun validate(map: BoardMap): List<String> {
        val err = mutableListOf<String>()
        if (map.id.isBlank()) err += "id 不能为空"
        if (map.cols < 5 || map.rows < 5) err += "棋盘至少为 5×5"
        val expected = 2 * map.cols + 2 * map.rows - 4
        if (map.tiles.size != expected) err += "格数应为 $expected（四周外圈），实际 ${map.tiles.size}"
        if (map.tiles.indices.any { map.tiles[it].index != it }) err += "tiles 的 index 必须从 0 连续递增"
        if (map.tiles.firstOrNull()?.type != "start") err += "0 号格必须是 start"
        if (map.tiles.none { it.type == "jail" }) err += "缺少 jail 格"
        val allowed = setOf("start", "property", "chance", "destiny", "tax", "jail", "parking", "gotojail", "station")
        map.tiles.filter { it.type !in allowed }.forEach { err += "不支持的格子类型：${it.type}（${it.name}）" }
        val groupIds = map.groups.map { it.id }.toSet()
        map.tiles.filter { it.type == "property" }.forEach { t ->
            if (t.groupId == null || t.groupId !in groupIds) err += "${t.name} 的 groupId 未注册"
            if (t.price <= 0) err += "${t.name} 的 price 必须大于 0"
        }
        map.tiles.filter { it.type == "station" }.forEach { t ->
            if (t.price <= 0) err += "${t.name} 的 price 必须大于 0"
            if (t.baseRent <= 0) err += "${t.name} 的每点过路费 baseRent 必须大于 0"
        }
        if (map.groups.any { g -> (map.groupTiles[g.id]?.size ?: 0) < 2 }) err += "每个地区至少包含 2 座城市"
        if (map.chanceCards.isEmpty() || map.destinyCards.isEmpty()) err += "机会与命运卡组不能为空"
        val effects = setOf(
            "gain", "lose", "moveSteps", "moveTo", "collectEach", "payEach", "goToJail",
            "jailFree", "teleportUnowned", "freeBuild", "perPropGain", "perPropLose",
            "perHouseLose", "perHouseGain", "stealFromRichest", "donateToPoorest", "rentShield",
            "salaryDouble", "extraRoll", "nearestUnowned", "giftJailFree", "swapPosition"
        )
        (map.chanceCards + map.destinyCards).filter { it.effect !in effects }.forEach {
            err += "卡牌「${it.title}」使用了未知效果 ${it.effect}"
        }
        (map.chanceCards + map.destinyCards).filter { it.effect == "moveTo" }.forEach {
            if (it.value !in 0 until map.tileCount) err += "卡牌「${it.title}」的目标格越界"
        }
        return err
    }
}

/** 第一张地图：环游世界 · 世界之旅（52 格，12 地区，36 座城市） */
object WorldTourMap {
    private data class Region(
        val id: String, val name: String, val color: Long, val houseCost: Int,
        val cities: List<Triple<String, String, String>> // shortName, fullName, English
    )

    private val regions = listOf(
        Region("sea", "东南亚", 0xFF16B3A3, 400, listOf(
            Triple("曼谷", "曼谷", "Bangkok"), Triple("河内", "河内", "Hanoi"), Triple("巴厘岛", "巴厘岛", "Bali")
        )),
        Region("east-asia", "东亚", 0xFFE25B4A, 500, listOf(
            Triple("首尔", "首尔", "Seoul"), Triple("上海", "上海", "Shanghai"), Triple("京都", "京都", "Kyoto")
        )),
        Region("south-asia", "南亚", 0xFFE3A12F, 600, listOf(
            Triple("孟买", "孟买", "Mumbai"), Triple("新德里", "新德里", "New Delhi"), Triple("科伦坡", "科伦坡", "Colombo")
        )),
        Region("middle-east", "中东", 0xFF3E9C6B, 700, listOf(
            Triple("迪拜", "迪拜", "Dubai"), Triple("多哈", "多哈", "Doha"), Triple("伊斯坦", "伊斯坦布尔", "Istanbul")
        )),
        Region("africa", "非洲", 0xFFB5773A, 800, listOf(
            Triple("开罗", "开罗", "Cairo"), Triple("内罗毕", "内罗毕", "Nairobi"), Triple("开普敦", "开普敦", "Cape Town")
        )),
        Region("south-europe", "南欧", 0xFF4C7DF0, 900, listOf(
            Triple("里斯本", "里斯本", "Lisbon"), Triple("马德里", "马德里", "Madrid"), Triple("罗马", "罗马", "Rome")
        )),
        Region("west-europe", "西欧", 0xFF9B63E8, 1000, listOf(
            Triple("布鲁塞尔", "布鲁塞尔", "Brussels"), Triple("巴黎", "巴黎", "Paris"), Triple("伦敦", "伦敦", "London")
        )),
        Region("north-europe", "北欧", 0xFF35B4D6, 1100, listOf(
            Triple("哥本哈根", "哥本哈根", "Copenhagen"), Triple("奥斯陆", "奥斯陆", "Oslo"), Triple("赫尔辛基", "赫尔辛基", "Helsinki")
        )),
        Region("north-america", "北美", 0xFFE45C93, 1200, listOf(
            Triple("温哥华", "温哥华", "Vancouver"), Triple("纽约", "纽约", "New York"), Triple("洛杉矶", "洛杉矶", "Los Angeles")
        )),
        Region("latin-america", "拉美", 0xFFF0803C, 1300, listOf(
            Triple("墨西哥城", "墨西哥城", "Mexico City"), Triple("里约", "里约热内卢", "Rio"), Triple("布宜诺斯", "布宜诺斯艾利斯", "Buenos Aires")
        )),
        Region("caribbean", "加勒比", 0xFF7FAF3C, 1400, listOf(
            Triple("坎昆", "坎昆", "Cancun"), Triple("拿骚", "拿骚", "Nassau"), Triple("哈瓦那", "哈瓦那", "Havana")
        )),
        Region("oceania", "大洋洲", 0xFF8A7BF0, 1500, listOf(
            Triple("墨尔本", "墨尔本", "Melbourne"), Triple("奥克兰", "奥克兰", "Auckland"), Triple("悉尼", "悉尼", "Sydney")
        ))
    )

    fun build(): BoardMap {
        val groups = regions.mapIndexed { gi, r ->
            GroupDef(r.id, r.name, r.color, r.houseCost)
        }
        val citiesByGroup = mutableMapOf<String, ArrayDeque<Triple<String, String, String>>>()
        regions.forEach { r -> citiesByGroup[r.id] = ArrayDeque(r.cities) }

        val tiles = mutableListOf<TileDef>()
        var priceCursor = 800
        fun addCorner(type: String, name: String, en: String, note: String) {
            val idx = tiles.size
            tiles += TileDef(index = idx, type = type, name = name, shortName = name, nameEn = en, note = note)
        }
        fun addProperty(groupId: String) {
            val r = regions.first { it.id == groupId }
            val c = citiesByGroup[groupId]!!.removeFirst()
            val price = priceCursor
            priceCursor += 100
            tiles += TileDef(
                index = tiles.size, type = "property", name = c.second, shortName = c.first, nameEn = c.third,
                price = price, baseRent = price / 10, groupId = groupId,
                note = "${r.name} · 过路费 ¥${price / 10}"
            )
        }
        fun addSpecial(type: String, name: String, amount: Int = 0, note: String = "") {
            tiles += TileDef(index = tiles.size, type = type, name = name, shortName = name, amount = amount, note = note)
        }

        // 0 起点（右下角）
        addCorner("start", "起点", "START", "经过或停留可领取起点工资")
        // 底边 1..12
        addProperty("sea"); addProperty("sea"); addProperty("sea")
        addProperty("east-asia"); addProperty("east-asia"); addProperty("east-asia")
        addSpecial("chance", "机会", note = "抽一张机会卡")
        addProperty("south-asia"); addProperty("south-asia"); addProperty("south-asia")
        addSpecial("destiny", "命运", note = "抽一张命运卡")
        addSpecial("tax", "所得税", amount = 1500, note = "缴纳所得税 ¥1500")
        // 13 监狱（左下角）
        addCorner("jail", "监狱", "JAIL", "路过探监，无需停留")
        // 左边 14..25
        addProperty("middle-east"); addProperty("middle-east"); addProperty("middle-east")
        addSpecial("destiny", "命运", note = "抽一张命运卡")
        addProperty("africa"); addProperty("africa"); addProperty("africa")
        addSpecial("chance", "机会", note = "抽一张机会卡")
        addProperty("south-europe"); addProperty("south-europe"); addProperty("south-europe")
        addSpecial("tax", "旅行税", amount = 1500, note = "缴纳旅行税 ¥1500")
        // 26 免费停车（左上角）
        addCorner("parking", "免费停车", "PARKING", "领走全部奖池")
        // 上边 27..38
        addProperty("west-europe"); addProperty("west-europe"); addProperty("west-europe")
        addProperty("north-europe"); addProperty("north-europe"); addProperty("north-europe")
        addSpecial("chance", "机会", note = "抽一张机会卡")
        addProperty("north-america"); addProperty("north-america"); addProperty("north-america")
        addSpecial("destiny", "命运", note = "抽一张命运卡")
        addSpecial("tax", "所得税", amount = 1800, note = "缴纳所得税 ¥1800")
        // 39 前往监狱（右上角）
        addCorner("gotojail", "前往监狱", "GO TO JAIL", "立即前往监狱")
        // 右边 40..51
        addProperty("latin-america"); addProperty("latin-america"); addProperty("latin-america")
        addSpecial("destiny", "命运", note = "抽一张命运卡")
        addProperty("caribbean"); addProperty("caribbean"); addProperty("caribbean")
        addSpecial("chance", "机会", note = "抽一张机会卡")
        addProperty("oceania"); addProperty("oceania"); addProperty("oceania")
        addSpecial("tax", "旅行税", amount = 2000, note = "缴纳旅行税 ¥2000")

        return BoardMap(
            id = MapRegistry.DEFAULT_MAP_ID,
            name = "环游世界 · 世界之旅",
            subtitle = "52 格大地图 · 12 地区 · 36 座城市",
            cols = 14, rows = 14,
            accentArgb = 0xFFF5C45F,
            groups = groups,
            tiles = tiles,
            chanceCards = chanceCards(),
            destinyCards = destinyCards(),
            defaultStartCash = 25000,
            defaultMaxRounds = 30
        )
    }

    private val econ = CardPacks.Econ(
        gainBig = 2000, gainMid = 1500, loseBig = 1200, loseMid = 800,
        each = 200, perProp = 200, perHouse = 120, steal = 800, donate = 300, freeBuild = 1500
    )

    private fun chanceCards(): List<CardDef> = CardPacks.chance("c", "环游世界", econ)
    private fun destinyCards(): List<CardDef> = CardPacks.destiny("d", "环游世界", econ, parkingIndex = 26)
}