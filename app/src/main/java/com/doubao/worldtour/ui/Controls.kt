package com.doubao.worldtour.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doubao.worldtour.game.MAX_START_CASH
import com.doubao.worldtour.game.MIN_START_CASH
import com.doubao.worldtour.game.PLAYER_COLORS
import com.doubao.worldtour.game.START_CASH_STEP

@Composable
fun WtmTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    maxLength: Int = 20
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= maxLength) onValueChange(it) },
        modifier = modifier,
        label = { Text(label, fontSize = 13.sp) },
        placeholder = placeholder?.let { { Text(it, color = C.Faint, fontSize = 13.sp) } },
        singleLine = singleLine,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = C.Text, unfocusedTextColor = C.Text,
            focusedContainerColor = C.Panel2, unfocusedContainerColor = C.Panel2,
            cursorColor = C.Gold, focusedBorderColor = C.Gold, unfocusedBorderColor = C.BorderStrong,
            focusedLabelColor = C.Gold, unfocusedLabelColor = C.Muted,
            focusedPlaceholderColor = C.Faint, unfocusedPlaceholderColor = C.Faint,
            disabledTextColor = C.Faint, disabledBorderColor = C.Border
        )
    )
}

@Composable
fun SectionTitle(text: String, trailing: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, color = C.Muted, fontSize = 12.sp)
    }
}

@Composable
fun ChipRow(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val active = idx == selected
            Box(
                Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) C.Gold else C.Panel2)
                    .border(1.dp, if (active) C.GoldBright else C.BorderStrong, RoundedCornerShape(12.dp))
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (active) Color(0xFF171D2F) else C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
fun Stepper(value: Int, min: Int, max: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RoundIconButton(Icons.Rounded.Remove, onClick = { if (value > min) onChange(value - 1) }, enabled = value > min, size = 38.dp, bg = C.Panel2)
        Text("$value", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(38.dp))
        RoundIconButton(Icons.Rounded.Add, onClick = { if (value < max) onChange(value + 1) }, enabled = value < max, size = 38.dp, bg = C.Panel2)
    }
}

@Composable
fun Avatar(colorIndex: Int, isAI: Boolean, size: Dp = 38.dp, dim: Boolean = false, ring: Boolean = false) {
    val color = playerColor(colorIndex)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (dim) Color(0xFF2B3550) else color)
            .then(if (ring) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (isAI) Icons.Rounded.Casino else Icons.Rounded.Person,
            contentDescription = null,
            tint = if (dim) C.Faint else Color(0xFF111827),
            modifier = Modifier.size(size * 0.56f)
        )
    }
}

@Composable
fun ColorPicker(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    usedByOthers: Set<Int> = emptySet(),
    enabled: Boolean = true
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PLAYER_COLORS.toList().chunked(6).forEachIndexed { _, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { argb ->
                    val idx = PLAYER_COLORS.indexOf(argb).toInt()
                    val active = idx == selected
                    val blocked = !enabled || (idx in usedByOthers && !active)
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .border(if (active) 2.5.dp else 0.dp, if (active) Color.White else Color.Transparent, CircleShape)
                            .clickable(enabled = !blocked) { onSelect(idx) }
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(Color(argb).copy(alpha = if (blocked) 0.20f else 1f))
                    )
                }
            }
        }
    }
}

@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Rounded.Info, tint: Color = C.Info) {
    Row(
        modifier.fillMaxWidth().glass(radius = 14.dp, color = Color(0xB3101930)).padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
fun TopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            RoundIconButton(
                androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack,
                onClick = onBack, size = 40.dp, contentDescription = "返回"
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Black)
            if (subtitle != null) Text(subtitle, color = C.Muted, fontSize = 12.sp, maxLines = 1)
        }
        if (trailing != null) trailing()
    }
}

/** 统一风格的弹窗容器：占满可用宽度（留出边距），内容居中、最大宽度可配置、不受系统默认窄弹窗宽度限制。 */
@Composable
fun WtmDialog(
    onDismissRequest: () -> Unit,
    maxWidth: Dp = 460.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp).safeDrawingPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier.fillMaxWidth().widthIn(max = maxWidth).glass(radius = 24.dp, color = Color(0xF7101A33)).padding(18.dp),
                content = content
            )
        }
    }
}


/**
 * 全值可调的整数输入：可直接键入任意整数，也可用两侧 ± 按钮按步长微调；
 * 超出范围时右侧提示“生效值”，引擎侧同样会按边界兜底裁剪。
 * zeroAsBlank = true 时表示 0 显示为空白（例如回合上限“不限”）。
 */
@Composable
fun IntInput(
    value: Int,
    onChange: (Int) -> Unit,
    min: Int,
    max: Int,
    step: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prefix: String? = null,
    suffix: String? = null,
    zeroAsBlank: Boolean = false,
    hint: String? = null,
    contentDescription: String = "数值调节"
) {
    fun display(v: Int): String = if (zeroAsBlank && v <= 0) "" else v.toString()
    var text by remember { mutableStateOf(display(value.coerceIn(min, max).let { if (zeroAsBlank) it else it })) }
    LaunchedEffect(value) {
        val typed = text.toIntOrNull()
        val eff = when {
            zeroAsBlank && text.isEmpty() -> 0
            typed == null -> value
            else -> typed.coerceIn(min, max)
        }
        if (eff != value) text = display(value)
        if (zeroAsBlank && value <= 0 && text.toIntOrNull() != null) text = ""
    }
    fun base(): Int = when {
        zeroAsBlank && text.isEmpty() -> 0
        else -> text.toIntOrNull()?.coerceIn(min, max) ?: value.coerceIn(min, max)
    }
    fun push(n: Int) {
        val c = n.coerceIn(min, max)
        text = c.toString()
        onChange(c)
    }
    val minusEnabled = enabled && (if (zeroAsBlank) (base() <= 0 || base() > min) else base() > min)
    val plusEnabled = enabled && base() < max

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RoundIconButton(
                Icons.Rounded.Remove,
                onClick = { if (zeroAsBlank && base() <= 0) push(max) else push(base() - step) },
                enabled = minusEnabled, size = 44.dp, bg = C.Panel2, contentDescription = "$contentDescription 减少"
            )
            OutlinedTextField(
                value = text,
                onValueChange = { raw ->
                    if (!enabled) return@OutlinedTextField
                    val digits = raw.filter { it.isDigit() }.take(7)
                    text = digits
                    if (digits.isEmpty()) {
                        if (zeroAsBlank) onChange(0)
                    } else {
                        digits.toIntOrNull()?.let { onChange(it.coerceIn(min, max)) }
                    }
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                enabled = enabled,
                textStyle = TextStyle(color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center),
                prefix = prefix?.let { { Text(it, color = C.GoldBright, fontSize = 16.sp, fontWeight = FontWeight.Bold) } },
                suffix = suffix?.let { { Text(it, color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold) } },
                placeholder = if (zeroAsBlank) ({ Text("不限", color = C.Faint, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }) else null,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = C.Text, unfocusedTextColor = C.Text, disabledTextColor = C.Muted,
                    focusedContainerColor = C.Panel2, unfocusedContainerColor = C.Panel2, disabledContainerColor = C.Panel2,
                    cursorColor = C.Gold, focusedBorderColor = C.Gold, unfocusedBorderColor = C.BorderStrong, disabledBorderColor = C.Border,
                    focusedPrefixColor = C.GoldBright, unfocusedPrefixColor = C.GoldBright, disabledPrefixColor = C.Muted,
                    focusedSuffixColor = C.Muted, unfocusedSuffixColor = C.Muted, disabledSuffixColor = C.Faint
                )
            )
            RoundIconButton(
                Icons.Rounded.Add,
                onClick = { if (zeroAsBlank && base() <= 0) push(min) else push(base() + step) },
                enabled = plusEnabled, size = 44.dp, bg = C.Panel2, contentDescription = "$contentDescription 增加"
            )
        }
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(hint, color = C.Faint, fontSize = 10.5.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f))
                val raw = text.toIntOrNull()
                if (enabled && ((raw == null && !zeroAsBlank) || (raw != null && raw !in min..max))) {
                    Text("生效 ${if (prefix == null) value.toString() else prefix + value}", color = C.GoldBright, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** 初始资金输入（¥5,000 – ¥200,000，任意金额可调，每步 ±¥1,000）。 */
@Composable
fun CashInput(value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    IntInput(
        value = value, onChange = onChange, min = MIN_START_CASH, max = MAX_START_CASH, step = START_CASH_STEP,
        modifier = modifier, enabled = enabled, prefix = "¥",
        hint = "任意金额可调 · ${formatFullMoney(MIN_START_CASH)} – ${formatFullMoney(MAX_START_CASH)} · 每步 ±${formatFullMoney(START_CASH_STEP)}",
        contentDescription = "初始资金"
    )
}
