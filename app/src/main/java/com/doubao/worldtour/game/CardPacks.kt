package com.doubao.worldtour.game

/**
 * 统一的机会 / 命运卡牌工厂：每张地图 14 张机会 + 14 张命运，
 * 覆盖 10 种新效果（按楼计费、首富征税、扶贫捐赠、护身符、双倍工资、再掷一次、
 * 最近无主地、赠送免罪卡、互换位置、按楼分红），金额按地图经济规模缩放。
 */
object CardPacks {
    data class Econ(
        val gainBig: Int,
        val gainMid: Int,
        val loseBig: Int,
        val loseMid: Int,
        val each: Int,
        val perProp: Int,
        val perHouse: Int,
        val steal: Int,
        val donate: Int,
        val freeBuild: Int
    )

    fun chance(prefix: String, theme: String, e: Econ): List<CardDef> = listOf(
        CardDef("${prefix}c01", "chance", "搭上快车", "前进 3 格，$theme 的下一站更近了。", "plane", "moveSteps", 3),
        CardDef("${prefix}c02", "chance", "文旅消费券", "领取 $theme 消费补贴 ¥${e.gainBig}。", "ticket", "gain", e.gainBig),
        CardDef("${prefix}c03", "chance", "说走就走的旅行", "传送到随机一座无主城市。", "pin", "teleportUnowned", 0),
        CardDef("${prefix}c04", "chance", "请大家吃顿好的", "向每位其他玩家支付 ¥${e.each}。", "banquet", "payEach", e.each),
        CardDef("${prefix}c05", "chance", "违规被查", "被拦在闸机口，直接前往监狱。", "shield", "goToJail", 0),
        CardDef("${prefix}c06", "chance", "免费升房券", "名下一处地产免费加盖 1 层；没有可加盖的地产则获得 ¥${e.freeBuild}。", "hotel", "freeBuild", e.freeBuild),
        CardDef("${prefix}c07", "chance", "特产买太多", "行李超重被罚 ¥${e.loseMid}。", "wallet", "lose", e.loseMid),
        CardDef("${prefix}c08", "chance", "免罪通行证", "获得免罪卡 1 张，可免除一次监狱。", "key", "jailFree", 0),
        CardDef("${prefix}c09", "chance", "顺风车接力", "运气正旺，立刻再掷一次骰子！", "car", "extraRoll", 0),
        CardDef("${prefix}c10", "chance", "新盘开盘", "前进到最近的一座无主城市（可直接购买）。", "compass", "nearestUnowned", 0),
        CardDef("${prefix}c11", "chance", "向首富取经", "向现金最多的对手收取 ¥${e.steal}（不超过其现金）。", "coins", "stealFromRichest", e.steal),
        CardDef("${prefix}c12", "chance", "通行护身符", "获得免过路费护身符 1 枚，下次停在他人地产时自动免付。", "shield", "rentShield", 0),
        CardDef("${prefix}c13", "chance", "物业分红", "每栋房屋获得 ¥${e.perHouse}。", "landmark", "perHouseGain", e.perHouse),
        CardDef("${prefix}c14", "chance", "返程专线", "回到起点，领取一份起点工资并休整。", "map", "moveTo", 0)
    )

    fun destiny(prefix: String, theme: String, e: Econ, parkingIndex: Int): List<CardDef> = listOf(
        CardDef("${prefix}d01", "destiny", "刮刮乐中奖", "手气不错，获得 ¥${e.gainMid}。", "gift", "gain", e.gainMid),
        CardDef("${prefix}d02", "destiny", "意外开支", "临时修整行囊，支付 ¥${e.loseBig}。", "wallet", "lose", e.loseBig),
        CardDef("${prefix}d03", "destiny", "小小团购", "从每位其他玩家处收取 ¥${e.each}。", "users", "collectEach", e.each),
        CardDef("${prefix}d04", "destiny", "民宿分红", "每拥有 1 处地产，获得 ¥${e.perProp}。", "bed", "perPropGain", e.perProp),
        CardDef("${prefix}d05", "destiny", "物业费催缴", "每拥有 1 处地产，支付 ¥${e.perProp}。", "landmark", "perPropLose", e.perProp),
        CardDef("${prefix}d06", "destiny", "常回家看看", "回到起点，领取一份起点工资。", "flag", "moveTo", 0),
        CardDef("${prefix}d07", "destiny", "搭上顺风车", "直达免费停车场，领取全部奖池。", "car", "moveTo", parkingIndex),
        CardDef("${prefix}d08", "destiny", "热心人指路", "前进 2 格。", "route", "moveSteps", 2),
        CardDef("${prefix}d09", "destiny", "双倍工资券", "下次经过或停在起点时，起点工资 ×2。", "bell", "salaryDouble", 0),
        CardDef("${prefix}d10", "destiny", "扶贫济困", "向现金最少的对手捐赠 ¥${e.donate}。", "gift", "donateToPoorest", e.donate),
        CardDef("${prefix}d11", "destiny", "送张免罪卡", "随机一位其他玩家获得免罪卡 1 张。", "key", "giftJailFree", 0),
        CardDef("${prefix}d12", "destiny", "互换座位", "与现金最多的对手互换位置（不触发落地事件）。", "compass", "swapPosition", 0),
        CardDef("${prefix}d13", "destiny", "房屋检修", "每栋房屋支付 ¥${e.perHouse}。", "fork", "perHouseLose", e.perHouse),
        CardDef("${prefix}d14", "destiny", "灵光一现", "立刻再掷一次骰子！", "camera", "extraRoll", 0)
    )
}