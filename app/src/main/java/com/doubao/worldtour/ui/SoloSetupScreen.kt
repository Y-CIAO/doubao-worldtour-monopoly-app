package com.doubao.worldtour.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doubao.worldtour.MainViewModel
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.MapRegistry

@Composable
fun SoloSetupScreen(vm: MainViewModel) {
    var name by remember { mutableStateOf(vm.playerName) }
    var color by remember { mutableIntStateOf(vm.playerColor) }
    var aiCount by remember { mutableIntStateOf(9) }
    val maps = remember { MapRegistry.all() }
    var settings by remember {
        val first = maps.firstOrNull() ?: MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID)
        mutableStateOf(
            GameSettings(
                mapId = first.id,
                startCash = first.defaultStartCash, maxRounds = first.defaultMaxRounds, aiSpeed = "normal", debug = true
            )
        )
    }
    val total = aiCount + 1
    val map = MapRegistry.byId(settings.mapId)

    AppBackground {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(8.dp))
            TopBar(title = "单人试玩", subtitle = "和电脑对手对战 · 内置测试工具", onBack = { vm.backToHome() })
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 地图卡
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    SectionTitle("选择地图", trailing = "已注册 ${maps.size} 张 · 可继续扩展")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(62.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1B4E82)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Public, null, tint = C.GoldBright, modifier = Modifier.size(34.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(map.name, color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.height(2.dp))
                            Text(map.subtitle, color = C.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Pill("${map.tileCount} 格", C.Chip, C.GoldBright, 11.sp)
                                Pill("${map.groups.size} 地区", C.Chip, C.GoldBright, 11.sp)
                                Pill("${map.propertyCount} 城", C.Chip, C.GoldBright, 11.sp)
                            }
                        }
                    }
                    if (maps.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        ChipRow(options = maps.map { it.name }, selected = maps.indexOfFirst { it.id == settings.mapId }, onSelect = {
                            // 换地图时套用该地图的推荐初始资金 / 回合上限（之后仍可在下方任意微调）
                            val m = maps[it]
                            settings = settings.copy(
                                mapId = m.id,
                                startCash = m.defaultStartCash,
                                maxRounds = m.defaultMaxRounds,
                                startSalary = 0,
                                bailCost = 0
                            )
                        })
                    }
                }

                // 身份
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    SectionTitle("你的旅行者档案")
                    Spacer(Modifier.height(10.dp))
                    WtmTextField(name, { name = it }, label = "昵称", placeholder = "旅行者", modifier = Modifier.fillMaxWidth(), maxLength = 10)
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(color, isAI = false, size = 42.dp, ring = true)
                        Spacer(Modifier.width(10.dp))
                        Text("挑选你的棋子颜色", color = C.Muted, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    ColorPicker(color, { color = it })
                }

                // 人数
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    SectionTitle("对局人数", trailing = "1 名玩家 + 电脑 · 最多 12 人")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("电脑对手", color = C.Muted, fontSize = 12.sp)
                            Text("共 $total 人同局", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        Stepper(aiCount, 1, 11, { aiCount = it })
                    }
                    Spacer(Modifier.height(10.dp))
                    val presets = listOf(4, 8, 10, 12)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.forEach { n ->
                            val active = total == n
                            Box(
                                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(11.dp))
                                    .background(if (active) C.Chip else Color(0x6615213F))
                                    .border(1.dp, if (active) C.Gold else C.Border, RoundedCornerShape(11.dp))
                                    .clickable { aiCount = n - 1 },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("$n 人", color = if (active) C.GoldBright else C.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // 规则设置（全部规则均可调）
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    SectionTitle("规则设置", trailing = "全部规则可调 · 开局前生效")
                    Spacer(Modifier.height(10.dp))
                    RuleSettingsSection(settings = settings, editable = true, onChange = { settings = it })
                }

                InfoNote("每局都有一个电脑对手会先手准备；轮到你时点「掷骰子」。单机模式内置测试面板：可以加款、固定下一次骰子点数、调整电脑速度，方便逐项验证购买、建楼、卡牌、破产等流程。")

                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(8.dp))
            GoldButton(
                text = "开始试玩 · 共 $total 人",
                icon = Icons.Rounded.PlayArrow,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    vm.startSolo(
                        name = name,
                        color = color,
                        aiCount = aiCount,
                        settings = settings.copy(debug = true)
                    )
                }
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}