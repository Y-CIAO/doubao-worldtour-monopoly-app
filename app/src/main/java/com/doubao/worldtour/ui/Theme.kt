package com.doubao.worldtour.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Attractions
import androidx.compose.material.icons.rounded.Bed
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalPolice
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doubao.worldtour.game.PLAYER_COLORS
import kotlin.random.Random

/** 视觉规范：深海军蓝 + 暖金 + 毛玻璃圆角，不使用渐变。 */
object C {
    val Bg = Color(0xFF070C1A)
    val BgSoft = Color(0xFF0A1226)
    val Panel = Color(0xE6101930)
    val Panel2 = Color(0xFF15213F)
    val Panel3 = Color(0xFF1C2A4E)
    val Border = Color(0x2EFFFFFF)
    val BorderStrong = Color(0x59FFFFFF)
    val Gold = Color(0xFFF5C45F)
    val GoldBright = Color(0xFFFFDE96)
    val GoldDeep = Color(0xFFB88A2F)
    val Cream = Color(0xFFF6EEDF)
    val Ink = Color(0xFF1A2035)
    val Text = Color(0xFFF2F5FC)
    val Muted = Color(0xFF9AA8C7)
    val Faint = Color(0xFF62708F)
    val Good = Color(0xFF3DDC97)
    val Bad = Color(0xFFFF6B7A)
    val Info = Color(0xFF6DB8FF)
    val Chance = Color(0xFF1B7C89)
    val Destiny = Color(0xFF6543A6)
    val Chip = Color(0xFF22325A)
}

fun playerColor(index: Int): Color = Color(PLAYER_COLORS[index.coerceIn(0, PLAYER_COLORS.lastIndex)])
fun argbColor(argb: Long): Color = Color(argb)

fun Modifier.glass(
    radius: Dp = 20.dp,
    color: Color = C.Panel,
    borderColor: Color = C.Border,
    borderWidth: Dp = 1.dp
): Modifier = this
    .clip(RoundedCornerShape(radius))
    .background(color)
    .border(borderWidth, borderColor, RoundedCornerShape(radius))

@Composable
fun AppBackground(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val stars = remember {
        val r = Random(20261222)
        List(70) { Triple(r.nextFloat(), r.nextFloat(), 1.2f + r.nextFloat() * 2.2f) }
    }
    Box(modifier.fillMaxSize().background(C.Bg)) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color(0x143E6BD6), radius = size.minDimension * 0.62f, center = Offset(size.width * 0.88f, size.height * 0.08f))
            drawCircle(Color(0x10F5C45F), radius = size.minDimension * 0.45f, center = Offset(size.width * 0.06f, size.height * 0.92f))
            drawCircle(Color(0x0D3DDC97), radius = size.minDimension * 0.30f, center = Offset(size.width * 0.14f, size.height * 0.12f))
            stars.forEach { (fx, fy, rad) ->
                drawCircle(Color(0x66FFFFFF), radius = rad, center = Offset(size.width * fx, size.height * fy))
            }
            // 罗盘装饰线
            val cx = size.width * 0.86f
            val cy = size.height * 0.1f
            drawCircle(Color(0x22F5C45F), radius = size.minDimension * 0.25f, center = Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
            drawCircle(Color(0x14F5C45F), radius = size.minDimension * 0.32f, center = Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4f))
        }
        content()
    }
}

@Composable
fun GoldButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 52.dp,
    fontSize: TextUnit = 16.sp
) {
    val bg = if (enabled) C.Gold else Color(0xFF39425A)
    val fg = if (enabled) Color(0xFF141A2C) else Color(0xFF8A94AC)
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(height * 0.42f))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    tint: Color = C.Text,
    height: Dp = 50.dp,
    fontSize: TextUnit = 15.sp,
    bg: Color = C.Panel2
) {
    val fg = if (enabled) tint else C.Faint
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, if (enabled) C.BorderStrong else C.Border, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(height * 0.40f))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, color = fg, fontSize = fontSize, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = C.Text,
    bg: Color = C.Panel,
    size: Dp = 42.dp,
    contentDescription: String? = null,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, C.Border, CircleShape)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = if (enabled) tint else C.Faint, modifier = Modifier.size(size * 0.48f))
    }
}

@Composable
fun ColorDot(color: Color, size: Dp = 10.dp, ring: Boolean = false) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
            .then(if (ring) Modifier.border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape) else Modifier)
    )
}

@Composable
fun Pill(text: String, color: Color = C.Chip, textColor: Color = C.Text, fontSize: TextUnit = 11.sp, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = textColor, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, color = textColor, fontSize = fontSize, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

fun iconForCard(name: String?): ImageVector = when (name) {
    "plane" -> Icons.Rounded.Flight
    "ticket" -> Icons.Rounded.ConfirmationNumber
    "map" -> Icons.Rounded.Map
    "compass" -> Icons.Rounded.Explore
    "coins" -> Icons.Rounded.Savings
    "luggage" -> Icons.Rounded.Luggage
    "shield" -> Icons.Rounded.LocalPolice
    "camera" -> Icons.Rounded.PhotoCamera
    "pin" -> Icons.Rounded.AddLocationAlt
    "hotel" -> Icons.Rounded.Hotel
    "wallet" -> Icons.Rounded.AccountBalanceWallet
    "key" -> Icons.Rounded.Key
    "gift" -> Icons.Rounded.CardGiftcard
    "bell" -> Icons.Rounded.Notifications
    "fork" -> Icons.Rounded.Restaurant
    "users" -> Icons.Rounded.Groups
    "banquet" -> Icons.Rounded.Restaurant
    "bed" -> Icons.Rounded.Bed
    "landmark" -> Icons.Rounded.Apartment
    "flag" -> Icons.Rounded.Flag
    "car" -> Icons.Rounded.DirectionsCar
    "route" -> Icons.AutoMirrored.Rounded.AltRoute
    else -> Icons.Rounded.Casino
}

fun formatMoney(amount: Int): String = when {
    amount >= 10000 -> "¥" + (amount / 1000.0).let { if (it == it.toInt().toDouble()) it.toInt().toString() else String.format(java.util.Locale.US, "%.1f", it) } + "k"
    else -> "¥$amount"
}

fun formatFullMoney(amount: Int): String = "¥" + amount.toString().reversed().chunked(3).joinToString(",").reversed()