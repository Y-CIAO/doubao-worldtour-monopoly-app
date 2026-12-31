package com.doubao.worldtour.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doubao.worldtour.game.BUILD_RULE_LANDING
import com.doubao.worldtour.game.BUILD_RULE_STANDARD
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.MapRegistry

private val CASH_PRESETS = listOf(10000, 20000, 25000, 30000, 50000, 100000)
private val ROUND_PRESETS = listOf(20, 30, 50, 0)
private val SPEEDS = listOf("fast", "normal", "slow")
private val SPEED_LABELS = listOf("快", "标准", "慢")
private val SALARY_PRESETS = listOf(1000, 2000, 3000, 5000)
private val BAIL_PRESETS = listOf(500, 1000, 1500, 3000)

@Composable
private fun RuleBlock(label: String, sub: String? = null, content: @Composable () -> Unit) {
    Text(label, color = C.Cream, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
    if (sub != null) {
        Spacer(Modifier.height(2.dp))
        Text(sub, color = C.Muted, fontSize = 11.sp, lineHeight = 15.sp)
    }
    Spacer(Modifier.height(6.dp))
    content()
    Spacer(Modifier.height(14.dp))
}

/**
 * 统一的「对局规则」设置区：单人试玩与联机大厅（房主可改、客人只读）共用同一套控件。
 * 所有数值规则都支持直接输入任意整数或 ± 步进微调；开关型规则用选项块切换。
 */
@Composable
fun RuleSettingsSection(
    settings: GameSettings,
    editable: Boolean,
    onChange: (GameSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val map = remember(settings.mapId) { MapRegistry.byId(settings.mapId) }
    val salary = if (settings.startSalary > 0) settings.startSalary else map.startSalary
    val bail = if (settings.bailCost > 0) settings.bailCost else map.bailCost
    val landing = settings.buildRule == BUILD_RULE_LANDING
    val standard = settings.buildRule == BUILD_RULE_STANDARD
    val ruleLabels = listOf("环游规则（现规则）", "落地建房", "标准大富翁")
    val ruleIndex = when { standard -> 2; landing -> 1; else -> 0 }

    Column(modifier.fillMaxWidth()) {
        // 初始资金
        RuleBlock("初始资金", "直接输入任意金额，或用 ± 按千元微调") {
            if (editable) {
                CashInput(settings.startCash, { onChange(settings.copy(startCash = it)) }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                ChipRow(CASH_PRESETS.map { formatFullMoney(it) }, CASH_PRESETS.indexOf(settings.startCash), { onChange(settings.copy(startCash = CASH_PRESETS[it])) })
            } else {
                Pill(formatFullMoney(settings.startCash), C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 回合上限
        RuleBlock("回合上限", "任意回合数可调；留空或点「不限」表示一直玩到只剩一人") {
            if (editable) {
                IntInput(
                    value = settings.maxRounds, onChange = { onChange(settings.copy(maxRounds = it)) },
                    min = 5, max = 200, step = 5, modifier = Modifier.fillMaxWidth(),
                    suffix = "回合", zeroAsBlank = true,
                    hint = "5 – 200 回合 · 每步 ±5 · 0/空 = 不限",
                    contentDescription = "回合上限"
                )
                Spacer(Modifier.height(8.dp))
                ChipRow(ROUND_PRESETS.map { if (it == 0) "不限" else "$it 回合" }, ROUND_PRESETS.indexOf(settings.maxRounds), {
                    onChange(settings.copy(maxRounds = ROUND_PRESETS[it]))
                })
            } else {
                Pill(if (settings.maxRounds == 0) "不限回合" else "${settings.maxRounds} 回合", C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 电脑思考节奏
        RuleBlock("电脑思考节奏", "离线托管也按这个速度行动") {
            if (editable) {
                ChipRow(SPEED_LABELS, SPEEDS.indexOf(settings.aiSpeed).coerceAtLeast(1), {
                    onChange(settings.copy(aiSpeed = SPEEDS[it]))
                })
            } else {
                Pill(SPEED_LABELS[SPEEDS.indexOf(settings.aiSpeed).coerceAtLeast(1)], C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 规则模式
        RuleBlock(
            "规则模式",
            when {
                standard -> "标准大富翁（每张地图按自身地价 / 基础过路费 / 每级造价套用）：① 必须集齐同色地区全部城市才能建房；② 同地区均衡建造，楼层差不超过 1，拆除也一样；③ 过路费倍率：空地 1×、1 级 5×、2 级 15×、3 级 45×、4 级 80×、酒店 100×，空地集齐同区再 ×2；④ 免费停车不设奖池、起点停留无额外奖励；⑤ 掷出双数再掷、连续三次双数入狱（单骰模式不设双数，无此机制）。"
                landing -> "落地建房：买下那一跳不算（买下后不能立刻建）；之后再次落到自己的城市时自动弹出「落地建房」窗口，可连续点「建楼」为这一格加层，完成后点「完成」结束回合（掷出双数的话奖励保留，完成后继续再掷）。掷骰前不能建楼；拆楼、卖地、拍卖、求购仍在掷骰前操作；没有第 2 回合限制。"
                else -> "环游规则（现规则）：掷骰前可随时给任意自有城市盖楼，不需要停在那里；集齐同区所有城市该地区过路费 ×2。"
            }
        ) {
            if (editable) {
                ChipRow(ruleLabels, ruleIndex, { idx ->
                    onChange(settings.copy(buildRule = when (idx) { 1 -> BUILD_RULE_LANDING; 2 -> BUILD_RULE_STANDARD; else -> "free" }))
                })
            } else {
                Pill(ruleLabels[ruleIndex], C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 开局摇骰定顺序（v1.4.6）
        RuleBlock("开局摇骰定顺序", "开启后，点「开始游戏」先由每位玩家自己点一次骰子（双骰比点数和、单骰模式 1 颗），点数大者先手、小者后手；点数相同的人进入加赛，直到分出先后。这一摇只定顺序，不移动、不触发双数再掷；全部摇完后由房主点「开始对局」。关闭则按当前入座顺序直接开局。") {
            if (editable) {
                ChipRow(listOf("开启（默认）", "关闭"), if (settings.rollForOrder) 0 else 1, {
                    onChange(settings.copy(rollForOrder = it == 0))
                })
            } else {
                Pill(if (settings.rollForOrder) "开启（真人自己摇）" else "关闭（按入座顺序）", C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 单次连建上限（每次建房机会最多连续建几级；地图满级固定 5 级）
        RuleBlock(
            "单次连建上限",
            "每张地图的满级固定为 5 级（4 级小楼 → 5 级地标酒店），所有等级与过路费始终可达。这里设定的是「一次建房机会最多能连续建几级」：落地建房规则下每次落到自家城市弹出的建房窗口内最多连建这么多级；掷骰前自由建楼时同一回合对同一座城市最多连建这么多级；机会用完后「建楼」原地置灰，下次落到 / 下回合再建。默认「不限」（现金够可一次建到 5 级）。拆楼 1 级一拆返 50%，卖地给银行按地价原价回收。AI 与联机客人同用此上限，开局后锁定。"
        ) {
            val cap = settings.buildPerVisit.coerceIn(1, 5)
            if (editable) {
                ChipRow(listOf("每跳 1 级", "每跳 2 级", "每跳 3 级", "每跳 4 级", "不限（默认）"), cap - 1, { idx ->
                    onChange(settings.copy(buildPerVisit = idx + 1))
                })
            } else {
                Pill(if (cap >= 5) "不限（可建到 5 级）" else "每次最多连建 $cap 级", C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 起点工资
        RuleBlock("起点工资", "经过起点领取的工资；停在起点再额外奖 ¥1000。默认 ¥${map.startSalary}") {
            if (editable) {
                IntInput(
                    value = salary, onChange = { onChange(settings.copy(startSalary = it)) },
                    min = 500, max = 20000, step = 500, modifier = Modifier.fillMaxWidth(),
                    prefix = "¥", hint = "¥500 – ¥20,000 · 每步 ±¥500",
                    contentDescription = "起点工资"
                )
                Spacer(Modifier.height(8.dp))
                ChipRow(SALARY_PRESETS.map { formatFullMoney(it) }, SALARY_PRESETS.indexOf(salary), {
                    onChange(settings.copy(startSalary = SALARY_PRESETS[it]))
                })
            } else {
                Pill(formatFullMoney(salary), C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 保释金
        RuleBlock("保释金", "在监狱选择缴保释金出狱时的金额（进入免费停车奖池）。默认 ¥${map.bailCost}") {
            if (editable) {
                IntInput(
                    value = bail, onChange = { onChange(settings.copy(bailCost = it)) },
                    min = 200, max = 10000, step = 100, modifier = Modifier.fillMaxWidth(),
                    prefix = "¥", hint = "¥200 – ¥10,000 · 每步 ±¥100",
                    contentDescription = "保释金"
                )
                Spacer(Modifier.height(8.dp))
                ChipRow(BAIL_PRESETS.map { formatFullMoney(it) }, BAIL_PRESETS.indexOf(bail), {
                    onChange(settings.copy(bailCost = BAIL_PRESETS[it]))
                })
            } else {
                Pill(formatFullMoney(bail), C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 集齐加倍
        RuleBlock("集齐同地区过路费 ×2", "开启后，拥有同一地区全部城市时，该地区所有过路费翻倍") {
            if (editable) {
                ChipRow(listOf("开启（×2）", "关闭"), if (settings.regionBonus) 0 else 1, {
                    onChange(settings.copy(regionBonus = it == 0))
                })
            } else {
                Pill(if (settings.regionBonus) "开启（×2）" else "关闭", C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 三次双数入狱
        RuleBlock("连续三次双数入狱", "开启后连续三次掷出双数会被送进监狱；关闭后双数可以一直再掷（仅双骰模式生效，单骰模式不设双数）") {
            if (editable) {
                ChipRow(listOf("开启", "关闭"), if (settings.tripleDoublesJail) 0 else 1, {
                    onChange(settings.copy(tripleDoublesJail = it == 0))
                })
            } else {
                Pill(if (settings.tripleDoublesJail) "开启" else "关闭", C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 骰子数量
        RuleBlock("骰子数量", "双骰（2 颗）：掷出两颗相同点数（双数）可再掷一次。单骰（1 颗）：每次只掷 1 颗骰子走 1–6 步，不设双数——掷出任何点数都不会再掷，也不能靠双数越狱，不会再显示「双数」提示") {
            if (editable) {
                ChipRow(listOf("双骰（2 颗）", "单骰（1 颗）"), if (settings.diceCount == 1) 1 else 0, {
                    onChange(settings.copy(diceCount = if (it == 1) 1 else 2))
                })
            } else {
                Pill(if (settings.diceCount == 1) "单骰（1 颗）" else "双骰（2 颗）", C.Chip, C.GoldBright, 12.sp)
            }
        }

        // 水电站（仅当地图含 water 电站时显示）
        val hasStation = remember(settings.mapId) { map.tiles.any { it.type == "station" } }
        if (hasStation) {
            RuleBlock("水电站 · 过路费点数", "落在别人水电站上时：重掷骰子＝由付款方当场投骰决定点数（双骰 2–12 点，单骰 1–6 点）；用移动点数＝直接用刚才走到这里掷出的点数") {
                if (editable) {
                    ChipRow(listOf("付款方重掷骰子", "用刚才的移动点数"), if (settings.stationReroll) 0 else 1, {
                        onChange(settings.copy(stationReroll = it == 0))
                    })
                } else {
                    Pill(if (settings.stationReroll) "付款方重掷骰子" else "用移动点数", C.Chip, C.GoldBright, 12.sp)
                }
            }
            RuleBlock("水电站 · 是否启用", "关闭后水电站格暂停营业：不能购买、不产生过路费；水电站不能建房，也不参与集齐加倍") {
                if (editable) {
                    ChipRow(listOf("启用", "关闭"), if (settings.stationEnabled) 0 else 1, {
                        onChange(settings.copy(stationEnabled = it == 0))
                    })
                } else {
                    Pill(if (settings.stationEnabled) "启用" else "关闭", C.Chip, C.GoldBright, 12.sp)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill("⚙ 以上规则开局后即锁定", C.Chip, C.Muted, 10.5.sp)
            Spacer(Modifier.width(6.dp))
            Text("地图默认：起点工资 ¥${map.startSalary} · 保释金 ¥${map.bailCost}", color = C.Faint, fontSize = 10.sp)
        }
    }
}
