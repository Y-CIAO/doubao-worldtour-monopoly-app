package com.doubao.worldtour.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Attractions
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doubao.worldtour.audio.Sfx

private fun iconForSfx(key: String): ImageVector = when (key) {
    "dice" -> Icons.Rounded.Casino
    "hop" -> Icons.Rounded.DirectionsRun
    "coin" -> Icons.Rounded.Savings
    "build" -> Icons.Rounded.Apartment
    "card" -> Icons.Rounded.Attractions
    "turn" -> Icons.Rounded.Notifications
    "ui" -> Icons.Rounded.TouchApp
    else -> Icons.Rounded.EmojiEvents
}

@Composable
private fun GoldSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color(0xFF151B2D),
            checkedTrackColor = C.Gold,
            checkedBorderColor = C.Gold,
            uncheckedThumbColor = if (enabled) C.Muted else C.Faint,
            uncheckedTrackColor = Color(0xFF22325A),
            uncheckedBorderColor = C.Border,
            disabledCheckedTrackColor = C.GoldDeep,
            disabledCheckedThumbColor = Color(0xFF2A3248),
            disabledUncheckedTrackColor = Color(0xFF1A2338),
            disabledUncheckedThumbColor = C.Faint,
            disabledUncheckedBorderColor = C.Border
        )
    )
}

/**
 * 音效设置：一个总开关 + 每类游戏音效单独的开关（骰子、跳动、金币交易、买地建房、卡牌事件、回合提示、按钮点击、胜负结算）。
 * 设置通过 Sfx 写入 SharedPreferences，重启后保留；点左侧图标可以试听该类音效。
 */
@Composable
fun SoundSettingsDialog(sfx: Sfx, onChanged: () -> Unit = {}, onDismiss: () -> Unit) {
    var rev by remember { mutableIntStateOf(0) }
    val master = remember(rev) { sfx.enabled }
    val states = remember(rev) { sfx.categories.associate { it.key to sfx.isOn(it.key) } }
    WtmDialog(onDismissRequest = onDismiss, maxWidth = 440.dp) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(C.Gold.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = C.GoldBright, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("音效设置", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    Text("每类音效可单独开关，设置自动保存", color = C.Muted, fontSize = 11.5.sp)
                }
                RoundIconButton(Icons.Rounded.Close, onClick = onDismiss, size = 36.dp, contentDescription = "关闭音效设置")
            }
            Spacer(Modifier.height(12.dp))

            // 总开关
            Row(
                Modifier.fillMaxWidth()
                    .glass(radius = 16.dp, color = Color(0xFF16223F), borderColor = if (master) C.Gold else C.Border, borderWidth = if (master) 1.4.dp else 1.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(if (master) C.Gold else Color(0xFF1E2B4A)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = if (master) Color(0xFF151B2D) else C.Faint, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("总开关", color = C.Text, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (master) "全部音效正常播放" else "已全局静音，下面的分类设置保留", color = if (master) C.Good else C.Muted, fontSize = 11.sp)
                }
                GoldSwitch(checked = master, onChange = { on ->
                    sfx.enabled = on
                    rev++; onChanged()
                    if (on) sfx.play("click", 0.6f)
                })
            }
            Spacer(Modifier.height(10.dp))

            Column(
                Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sfx.categories.forEach { c ->
                    val on = states[c.key] ?: true
                    val active = on && master
                    Row(
                        Modifier.fillMaxWidth()
                            .glass(radius = 13.dp, color = if (active) Color(0xFF101B34) else Color(0xFF0D1528), borderColor = C.Border)
                            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 点左侧图标试听这一类的代表音效
                        Box(
                            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (active) C.Chip else Color(0xFF1A2338))
                                .clickable {
                                    if (!master) {
                                        sfx.enabled = true
                                        rev++; onChanged()
                                    }
                                    sfx.setOn(c.key, true)
                                    rev++; onChanged()
                                    sfx.preview(c.key)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(iconForSfx(c.key), null, tint = if (active) C.GoldBright else C.Faint, modifier = Modifier.size(19.dp))
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.label, color = if (active) C.Text else C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(c.desc, color = C.Faint, fontSize = 10.5.sp, lineHeight = 14.sp, maxLines = 2)
                        }
                        Spacer(Modifier.width(6.dp))
                        GoldSwitch(checked = on, enabled = master, onChange = { v ->
                            sfx.setOn(c.key, v)
                            rev++; onChanged()
                            if (v) sfx.preview(c.key)
                        })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    "全部开启", modifier = Modifier.weight(1f), height = 42.dp, fontSize = 13.sp, tint = C.Good,
                    onClick = {
                        sfx.enabled = true
                        sfx.setAll(true)
                        rev++; onChanged()
                        sfx.play("click", 0.6f)
                    }
                )
                GlassButton(
                    "全部分类关闭", modifier = Modifier.weight(1f), height = 42.dp, fontSize = 13.sp, tint = C.Muted,
                    onClick = {
                        sfx.setAll(false)
                        rev++; onChanged()
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            GoldButton("完成", modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 15.sp, onClick = onDismiss)
        }
    }
}
