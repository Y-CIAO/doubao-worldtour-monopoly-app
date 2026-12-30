package com.doubao.worldtour.game

/**
 * 第二张地图：大富翁 · 中国之旅（48 格，13×13 外圈，10 地区，30 座城市）。
 * 通过 MapRegistry.register(...) 挂载，规则引擎、棋盘渲染与联机协议无需任何改动。
 */
object ChinaTourMap {
    private data class Region(
        val id: String, val name: String, val color: Long, val houseCost: Int,
        val cities: List<Triple<String, String, String>> // shortName, fullName, English
    )

    private val regions = listOf(
        Region("east-china", "华东", 0xFF4C7DF0, 500, listOf(
            Triple("上海", "上海", "Shanghai"), Triple("杭州", "杭州", "Hangzhou"), Triple("苏州", "苏州", "Suzhou")
        )),
        Region("south-china", "华南", 0xFFE25B4A, 600, listOf(
            Triple("广州", "广州", "Guangzhou"), Triple("深圳", "深圳", "Shenzhen"), Triple("厦门", "厦门", "Xiamen")
        )),
        Region("southwest", "西南", 0xFF16B3A3, 700, listOf(
            Triple("重庆", "重庆", "Chongqing"), Triple("成都", "成都", "Chengdu"), Triple("昆明", "昆明", "Kunming")
        )),
        Region("central-china", "华中", 0xFFE3A12F, 800, listOf(
            Triple("武汉", "武汉", "Wuhan"), Triple("长沙", "长沙", "Changsha"), Triple("郑州", "郑州", "Zhengzhou")
        )),
        Region("northwest", "西北", 0xFFB5773A, 900, listOf(
            Triple("西安", "西安", "Xi'an"), Triple("兰州", "兰州", "Lanzhou"), Triple("敦煌", "敦煌", "Dunhuang")
        )),
        Region("north-china", "华北", 0xFF9B63E8, 1000, listOf(
            Triple("北京", "北京", "Beijing"), Triple("天津", "天津", "Tianjin"), Triple("济南", "济南", "Jinan")
        )),
        Region("northeast", "东北", 0xFF35B4D6, 1100, listOf(
            Triple("沈阳", "沈阳", "Shenyang"), Triple("大连", "大连", "Dalian"), Triple("哈尔滨", "哈尔滨", "Harbin")
        )),
        Region("gang-aotai", "港澳台", 0xFFE45C93, 1200, listOf(
            Triple("香港", "香港", "Hong Kong"), Triple("澳门", "澳门", "Macau"), Triple("台北", "台北", "Taipei")
        )),
        Region("southeast", "东南", 0xFF3E9C6B, 1300, listOf(
            Triple("福州", "福州", "Fuzhou"), Triple("南昌", "南昌", "Nanchang"), Triple("武夷山", "武夷山", "Wuyishan")
        )),
        Region("plateau", "高原", 0xFF8A7BF0, 1400, listOf(
            Triple("拉萨", "拉萨", "Lhasa"), Triple("西宁", "西宁", "Xining"), Triple("九寨沟", "九寨沟", "Jiuzhaigou")
        ))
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
            tiles += TileDef(
                index = tiles.size, type = "property", name = c.second, shortName = c.first, nameEn = c.third,
                price = price, baseRent = price / 10, groupId = groupId,
                note = "${r.name} · 过路费 ¥${price / 10}"
            )
        }
        fun special(type: String, name: String, amount: Int = 0, note: String = "", short: String = name) {
            tiles += TileDef(index = tiles.size, type = type, name = name, shortName = short, amount = amount, note = note)
        }

        // 0 起点（右下角）
        corner("start", "起点", "START", "经过或停留可领取起点工资")
        // 底边 1..11：华东 → 机会 → 华南 → 命运 → 西南
        city("east-china", 800); city("east-china", 900); city("east-china", 1000)
        special("chance", "机会", note = "抽一张机会卡")
        city("south-china", 1100); city("south-china", 1200); city("south-china", 1300)
        special("destiny", "命运", note = "抽一张命运卡")
        city("southwest", 1400); city("southwest", 1500); city("southwest", 1600)
        // 12 监狱（左下角）
        corner("jail", "监狱", "JAIL", "路过探监，无需停留")
        // 左边 13..23：华中 → 命运 → 西北 → 机会 → 华北
        city("central-china", 1700); city("central-china", 1800); city("central-china", 1900)
        special("destiny", "命运", note = "抽一张命运卡")
        city("northwest", 2000); city("northwest", 2100); city("northwest", 2200)
        special("chance", "机会", note = "抽一张机会卡")
        city("north-china", 2300); city("north-china", 2400); city("north-china", 2500)
        // 24 免费停车（左上角）
        corner("parking", "免费停车", "PARKING", "领走全部奖池")
        // 上边 25..35：东北 → 机会 → 港澳台 → 命运 → 税 → 机会 → 税
        city("northeast", 2600); city("northeast", 2700); city("northeast", 2800)
        special("chance", "机会", note = "抽一张机会卡")
        city("gang-aotai", 2900); city("gang-aotai", 3000); city("gang-aotai", 3100)
        special("destiny", "命运", note = "抽一张命运卡")
        special("tax", "海关税", 1500, "缴纳海关税 ¥1500")
        special("chance", "机会", note = "抽一张机会卡")
        special("tax", "景区门票", 1200, "缴纳景区门票 ¥1200", short = "门票")
        // 36 前往监狱（右上角）
        corner("gotojail", "前往监狱", "GO TO JAIL", "立即前往监狱")
        // 右边 37..47：东南 → 机会 → 高原 → 命运 → 税 → 机会 → 命运
        city("southeast", 3200); city("southeast", 3300); city("southeast", 3400)
        special("chance", "机会", note = "抽一张机会卡")
        city("plateau", 3500); city("plateau", 3600); city("plateau", 3700)
        special("destiny", "命运", note = "抽一张命运卡")
        special("tax", "生态保护费", 1800, "缴纳生态保护费 ¥1800", short = "保护费")
        special("chance", "机会", note = "抽一张机会卡")
        special("destiny", "命运", note = "抽一张命运卡")

        return BoardMap(
            id = MAP_ID,
            name = "大富翁 · 中国之旅",
            subtitle = "48 格 · 10 地区 · 30 座城市 · 山河水墨",
            cols = 13, rows = 13,
            accentArgb = accent,
            groups = groups,
            tiles = tiles,
            chanceCards = chanceCards(),
            destinyCards = destinyCards(),
            defaultStartCash = 25000,
            defaultMaxRounds = 30
        )
    }

    const val MAP_ID = "china-tour"

    private val econ = CardPacks.Econ(
        gainBig = 2000, gainMid = 1500, loseBig = 1200, loseMid = 800,
        each = 200, perProp = 200, perHouse = 120, steal = 800, donate = 300, freeBuild = 1500
    )

    private fun chanceCards(): List<CardDef> = CardPacks.chance("cc", "神州大地", econ)
    private fun destinyCards(): List<CardDef> = CardPacks.destiny("cd", "神州大地", econ, parkingIndex = 24)
}