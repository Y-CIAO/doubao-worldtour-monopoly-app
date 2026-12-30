package com.doubao.worldtour.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doubao.worldtour.game.BoardMap
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.TileDef
import com.doubao.worldtour.game.tileGrid
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class TokenView(val x: Float, val z: Float, val hop: Float = 0f)
data class DiceView(
    val d1: Int = 1, val d2: Int = 1,
    val rolling: Boolean = false, val progress: Float = 1f,
    val seed: Int = 0
)

private const val B = 52f
private const val YAW = 0.50f
private const val ELEV = 0.92f
private val CY = cos(YAW)
private val SY = sin(YAW)
private val SE = sin(ELEV)
private val CE = cos(ELEV)
private const val GOLDEN = 2.3999632f
private const val TILE_TOP_Y = 0.16f          // 地产格顶面高度（棋子 / 建筑 / 点击基准）
private const val TILE_BASE_Y = 0.02f
private const val FLOOR_Y = -0.20f            // 内场凹槽底面（下沉一级）
private const val STATION_GLOW = 0xFF57E0FF

/**
 * 四级格子高度（对照效果图「游戏内棋盘样式 · 层次感升级」）：
 * 地产 0.14 / 特殊格 0.20 / 角格 0.24–0.26 / 水电站 0.36，全部叠在甲板面 y=0.02 之上。
 */
private fun tileFaceY(type: String): Float = TILE_BASE_Y + when (type) {
    "property" -> 0.14f
    "chance", "destiny", "tax" -> 0.20f
    "start" -> 0.26f
    "jail", "parking", "gotojail" -> 0.24f
    "station" -> 0.36f
    else -> 0.14f
}
private const val MIN_ZOOM = 1f
private const val FOCUS_ZOOM = 3.05f
private const val MAX_ZOOM = 4.5f

fun tileWorldCenter(index: Int, map: BoardMap): Offset {
    val g = tileGrid(index, map.cols, map.rows)
    return Offset(g[0] - (map.cols - 1) / 2f, g[1] - (map.rows - 1) / 2f)
}

fun outerDir(index: Int, map: BoardMap): Offset {
    val g = tileGrid(index, map.cols, map.rows)
    return when {
        g[0] == 0 -> Offset(-1f, 0f)
        g[0] == map.cols - 1 -> Offset(1f, 0f)
        g[1] == 0 -> Offset(0f, -1f)
        else -> Offset(0f, 1f)
    }
}

/** 玩家在格子上的站位（按黄金角散开，12 人同格也不至于完全重叠）。 */
fun tokenTarget(playerIndex: Int, tileIndex: Int, map: BoardMap, playerCount: Int): Offset {
    val c = tileWorldCenter(tileIndex, map)
    val ang = playerIndex * GOLDEN + 0.45f
    val r = if (playerCount > 6) 0.34f else 0.28f
    return Offset(c.x + cos(ang) * r, c.y + sin(ang) * r)
}

private fun proj(x: Float, y: Float, z: Float): Offset {
    val rx = x * CY - z * SY
    val rz = x * SY + z * CY
    return Offset(rx * B, (rz * SE - y * CE) * B)
}

private fun depthOf(x: Float, z: Float): Float = x * SY + z * CY
private fun dark(c: Color, f: Float): Color = lerp(c, Color(0xFF070C1A), f)
private fun light(c: Color, f: Float): Color = lerp(c, Color.White, f)

private class CamSnapshot {
    var camScale: Float = 1f
    var origin: Offset = Offset.Zero
    var size: Size = Size.Zero
}

/** 棋子标签：全部在屏幕空间直立绘制（不随等距投影倾斜），保证字大、清晰、互不挤压。 */
private class TileArt(
    val type: String,
    val name: TextLayoutResult,
    val price: TextLayoutResult? = null,
    val owned: TextLayoutResult? = null,
    val sub: TextLayoutResult? = null,
    val accent: Color = Color.White
)

private fun labelAccent(type: String): Color = when (type) {
    "chance" -> Color(0xFF6FE3EE)
    "destiny" -> Color(0xFFCDB8FF)
    "tax" -> Color(0xFFFFB0A6)
    "start" -> Color(0xFFFFD979)
    "jail" -> Color(0xFFB9C8E8)
    "parking" -> Color(0xFF86EDC4)
    "gotojail" -> Color(0xFFFF9FAB)
    "station" -> Color(0xFF6FE4FF)
    else -> Color(0xFFFFF8EA)
}

private fun labelNamePx(t: TileDef): Int {
    val len = t.shortName.length
    return if (t.type == "property") when {
        len <= 2 -> 34
        len == 3 -> 28
        len == 4 -> 23
        else -> 20
    } else when {
        len <= 2 -> 33
        len == 3 -> 28
        len == 4 -> 23
        else -> 20
    }
}

private class BoardArt(
    val tiles: Map<Int, TileArt>,
    val title: TextLayoutResult,
    val titleSub: TextLayoutResult,
    val caption: TextLayoutResult
)

@Composable
private fun rememberBoardArt(map: BoardMap, startSalary: Int): BoardArt {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(map.id, startSalary, measurer, density) { buildArt(map, startSalary, measurer, density) }
}

private fun buildArt(map: BoardMap, startSalary: Int, m: TextMeasurer, d: Density): BoardArt {
    val tiles = HashMap<Int, TileArt>()
    for (t in map.tiles) {
        val accent = labelAccent(t.type)
        val nameColor = if (t.type == "property") Color(0xFFFFF8EA) else light(accent, 0.50f)
        val name = measure(m, d, t.shortName, labelNamePx(t), nameColor, FontWeight.ExtraBold)
        val art: TileArt = when (t.type) {
            "property" -> TileArt(
                type = t.type, name = name,
                price = measure(m, d, "¥${t.price}", 21, C.GoldBright, FontWeight.Bold),
                owned = measure(m, d, "已购", 19, C.GoldBright, FontWeight.Bold),
                accent = map.group(t.groupId)?.let { Color(it.colorArgb) } ?: C.Gold
            )
            "station" -> TileArt(
                type = t.type, name = name,
                price = measure(m, d, "¥${t.price}", 21, Color(0xFF9BE9FF), FontWeight.Bold),
                owned = measure(m, d, "已购", 19, Color(0xFF9BE9FF), FontWeight.Bold),
                accent = Color(STATION_GLOW)
            )
            "tax" -> TileArt(
                type = t.type, name = name,
                sub = measure(m, d, "−¥${t.amount}", 19, accent, FontWeight.Bold),
                accent = accent
            )
            "start" -> TileArt(
                type = t.type, name = name,
                sub = measure(m, d, "+¥$startSalary", 19, C.GoldBright, FontWeight.Bold),
                accent = accent
            )
            else -> TileArt(type = t.type, name = name, sub = null, accent = accent)
        }
        tiles[t.index] = art
    }
    val world = map.id == MapRegistry.DEFAULT_MAP_ID
    return BoardArt(
        tiles = tiles,
        title = if (world) measure(m, d, "环游大富翁", 44, C.Gold, FontWeight.Black, letterSpacingPx = 2f)
        else measure(m, d, map.name.replace("大富翁 · ", ""), 48, C.Gold, FontWeight.Black, letterSpacingPx = 3f),
        titleSub = measure(
            m, d, when (map.id) {
                MapRegistry.DEFAULT_MAP_ID -> "WORLD TOUR · 3D BOARD"
                "china-tour" -> "CHINA TOUR · 3D BOARD"
                "yunnan-loop" -> "YUNNAN LOOP · 3D BOARD"
                else -> "FAST BOARD · 3D BOARD"
            },
            12, Color(0xFFC8D2EA), FontWeight.Bold, letterSpacingPx = 2.6f
        ),
        caption = measure(m, d, "${map.tileCount} 格 · ${map.groups.size} 地区 · ${map.propertyCount} 座城市", 14, Color(0xFFA8B8DC), FontWeight.SemiBold)
    )
}

private fun measure(
    m: TextMeasurer, d: Density, text: String, px: Int, color: Color,
    weight: FontWeight, letterSpacingPx: Float = 0f
): TextLayoutResult {
    val sp = (px / d.density / d.fontScale).sp
    val ls = (letterSpacingPx / d.density / d.fontScale).sp
    return m.measure(
        text = AnnotatedString(text),
        style = TextStyle(
            color = color, fontSize = sp, fontWeight = weight,
            textAlign = TextAlign.Center, letterSpacing = ls,
            lineHeight = sp
        ),
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = 170),
        density = d
    )
}

@OptIn(ExperimentalTextApi::class)
@Composable
fun BoardCanvas(
    state: GameState,
    map: BoardMap,
    tokens: Map<String, TokenView>,
    diceState: State<DiceView>,
    floaters: List<Floater> = emptyList(),
    selectedTile: Int?,
    followTarget: Offset,
    followTokenId: String? = null,
    startSalary: Int = map.startSalary,
    modifier: Modifier = Modifier,
    onTileTap: (Int) -> Unit
) {
    val art = rememberBoardArt(map, startSalary)
    val floaterMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val floaterLayouts: Map<Long, TextLayoutResult> = remember(floaters, density.density, density.fontScale) {
        val fs = (24f / density.density / density.fontScale).sp
        floaters.associate { f ->
            f.id to floaterMeasurer.measure(
                text = AnnotatedString(f.text),
                style = TextStyle(color = Color.White, fontSize = fs, fontWeight = FontWeight.Black, lineHeight = fs),
                maxLines = 1, softWrap = false, density = density
            )
        }
    }
    // 默认聚焦当前玩家（放大 1.85 倍）；点「全览」一键缩到整张棋盘；手动拖动/缩放后停留在当前位置
    var zoom by remember(map.id) { mutableFloatStateOf(FOCUS_ZOOM) }
    var pan by remember(map.id) { mutableStateOf(Offset.Zero) }
    var follow by remember(map.id) { mutableStateOf(true) }
    var fullView by remember(map.id) { mutableStateOf(false) }
    // 实时跟随：优先取当前行动玩家棋子的实时坐标（跳跃过程中每帧更新），棋子缺席时退回状态格心
    val liveFollow: Offset = followTokenId?.let { tokens[it] }?.let { Offset(it.x, it.z) } ?: followTarget
    var focus by remember(map.id) { mutableStateOf(liveFollow) }
    LaunchedEffect(liveFollow) { if (follow) focus = liveFollow }
    val cam = remember { CamSnapshot() }
    val animZoom by animateFloatAsState(zoom, tween(380), label = "camZoom")
    val followSpec = remember { spring<Float>(dampingRatio = 0.92f, stiffness = Spring.StiffnessMediumLow) }
    val targetX by animateFloatAsState(if (follow) liveFollow.x else focus.x, if (follow) followSpec else tween(480), label = "camX")
    val targetZ by animateFloatAsState(if (follow) liveFollow.y else focus.y, if (follow) followSpec else tween(480), label = "camZ")
    // 环境动效时钟：星星闪烁 / 湖水波光 / 当前格呼吸金边（只在绘制阶段读取，不触发重组）
    val amb = rememberInfiniteTransition(label = "amb")
    val ambTime by amb.animateFloat(0f, 1f, infiniteRepeatable(tween(7200, easing = LinearEasing), RepeatMode.Restart), label = "ambT")

    fun goFullView() {
        focus = Offset(0f, 0.35f)
        follow = false
        fullView = true
        zoom = 1f
        pan = Offset.Zero
    }
    fun goFollow() {
        follow = true
        fullView = false
        zoom = maxOf(zoom, FOCUS_ZOOM)
        pan = Offset.Zero
    }
    fun stopFollow() {
        if (follow) {
            focus = Offset(targetX, targetZ)
            follow = false
        }
    }

    // clipToBounds：聚焦放大到 3 倍时地图内容也会超出本区域，必须裁剪，否则会画到顶栏 / 玩家条 / 底部按钮上面
    Box(modifier.clipToBounds()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(map.id) {
                    detectTransformGestures { _, panChange, zoomChange, _ ->
                        if (abs(zoomChange - 1f) > 0.001f || panChange.getDistanceSquared() > 1f) stopFollow()
                        zoom = (zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                        fullView = zoom <= MIN_ZOOM + 0.02f
                        val limit = cam.size.width.coerceAtLeast(cam.size.height) * 1.25f
                        pan = Offset((pan.x + panChange.x).coerceIn(-limit, limit), (pan.y + panChange.y).coerceIn(-limit, limit))
                    }
                }
                .pointerInput(map.id, art) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (fullView) goFollow() else goFullView()
                        },
                        onTap = { tap ->
                            val idx = pickTile(tap, cam, map)
                            if (idx != null) onTileTap(idx)
                        }
                    )
                }
        ) {
            // 底座双层台阶加大后（+1.42 格托盘），全览留出 2.4 格边距，保证托盘四角在「全览」时完整可见
            val fw = 1150f * (map.cols + 2.4f) / 15.6f
            val fh = 960f * (map.rows + 2.4f) / 15.6f
            val fit = min(size.width / fw, size.height / fh) * 0.985f
            val camScale = fit * animZoom
            val tp = proj(targetX, 0.6f, targetZ)
            val origin = Offset(
                size.width / 2f + pan.x - tp.x * camScale,
                size.height / 2f + pan.y - tp.y * camScale
            )
            cam.camScale = camScale
            cam.origin = origin
            cam.size = size
            withTransform({
                translate(origin.x, origin.y)
                scale(camScale, camScale, pivot = Offset.Zero)
            }) {
                val labelAlpha = ((animZoom - 1.25f) / 0.75f).coerceIn(0f, 1f)
                // 以 3x 屏（1080p）为基准做 dp 适配，再随镜头放大略微放大，保证任何机型都不挤
                val ui = (density.density / 3f).coerceIn(0.72f, 1.35f)
                val labelScale = ((animZoom / FOCUS_ZOOM) * ui).coerceIn(0.85f * ui, 1.45f * ui)
                drawScene(state, map, art, tokens, diceState.value, floaters, floaterLayouts, selectedTile, camScale, labelScale, labelAlpha, ambTime)
            }
        }

        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).zIndex(3f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CamChip("全览", active = fullView) {
                if (fullView) goFollow() else goFullView()
            }
            CamChip("−") { stopFollow(); zoom = (zoom / 1.22f).coerceIn(MIN_ZOOM, MAX_ZOOM); fullView = zoom <= MIN_ZOOM + 0.02f }
            CamChip("${(animZoom * 100).roundToInt()}%") { goFollow() }
            CamChip("+") { stopFollow(); zoom = (zoom * 1.22f).coerceIn(MIN_ZOOM, MAX_ZOOM); fullView = false }
            CamChip(if (follow) "聚焦中" else "聚焦", active = follow) {
                if (follow) { stopFollow(); zoom = 1f; pan = Offset.Zero } else goFollow()
            }
        }
    }
}

@Composable
private fun CamChip(text: String, active: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (active) C.Gold else C.Panel)
            .border(1.dp, if (active) C.Gold else C.BorderStrong, RoundedCornerShape(11.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (active) Color(0xFF151B2D) else C.Text,
            fontSize = 12.sp, fontWeight = FontWeight.Bold
        )
    }
}

private fun pickTile(tap: Offset, cam: CamSnapshot, map: BoardMap): Int? {
    if (cam.camScale <= 0.01f) return null
    val v = (tap - cam.origin) / cam.camScale
    var best = -1
    var bestD = 43f
    for (t in map.tiles) {
        val c = tileWorldCenter(t.index, map)
        val p = proj(c.x, TILE_TOP_Y, c.y)
        val d = hypot((p.x - v.x).toDouble(), (p.y - v.y).toDouble()).toFloat()
        if (d < bestD) {
            bestD = d
            best = t.index
        }
    }
    return if (best >= 0) best else null
}

private fun DrawScope.drawScene(
    state: GameState, map: BoardMap, art: BoardArt,
    tokens: Map<String, TokenView>, dice: DiceView, floaters: List<Floater>,
    floaterLayouts: Map<Long, TextLayoutResult>, selectedTile: Int?,
    camScale: Float, labelScale: Float, labelAlpha: Float, ambTime: Float
) {
    val pulse = 0.5f + 0.5f * sin(ambTime * 2f * PI.toFloat() * 4f)   // 约 1.8 秒一次呼吸
    drawBoardBase(map)
    drawCompassFloor(map, ambTime)
    drawPonds(map, ambTime)
    val cells = map.tiles.map { it to tileWorldCenter(it.index, map) }
        .sortedBy { (_, c) -> depthOf(c.x, c.y) }
    val currentId = if (!state.gameOver && state.phase != "lobby") state.currentPlayer()?.id else null
    // 当前格高亮跟随棋子实时位置（移动过程中也会逐格点亮）
    val liveCurTile = currentId?.let { id -> tokens[id]?.let { nearestTile(it, map) } } ?: state.currentPlayer()?.pos
    for ((tile, c) in cells) {
        drawTileCell(tile, c, map, state, selectedTile, if (state.gameOver) null else liveCurTile, pulse)
        drawTileBuildings(tile, c, map, state)
        drawTileLabel(tile, c, map, state, art, selectedTile, camScale, labelScale, labelAlpha)
    }
    drawTrees(map, front = false)
    drawGlobe(map, art)
    drawTrees(map, front = true)
    drawTokens(state, map, tokens, currentId, pulse)
    drawFloaters(map, tokens, floaters, floaterLayouts)
    drawDice(dice)
}

private fun DrawScope.drawFloaters(
    map: BoardMap, tokens: Map<String, TokenView>, floaters: List<Floater>,
    layouts: Map<Long, TextLayoutResult>
) {
    floaters.takeLast(6).forEachIndexed { i, f ->
        val layout = layouts[f.id] ?: return@forEachIndexed
        val tv = tokens[f.playerId]
        val base = if (tv != null) Offset(tv.x, tv.z) else tileWorldCenter(f.tile.coerceIn(0, map.tileCount - 1), map)
        val anchor = proj(base.x, 0.92f + i * 0.30f, base.y)
        val w = layout.size.width + 24f
        val h = layout.size.height + 13f
        val x = anchor.x
        val y = anchor.y - 26f
        drawRoundRect(Color(0xEE0B1328), topLeft = Offset(x - w / 2f, y - h / 2f), size = Size(w, h), cornerRadius = CornerRadius(h / 2f))
        drawRoundRect(f.color, topLeft = Offset(x - w / 2f, y - h / 2f), size = Size(w, h), cornerRadius = CornerRadius(h / 2f), style = Stroke(width = 2.2f))
        val ptr = Path().apply {
            moveTo(x, y + h / 2f + 9f); lineTo(x - 8f, y + h / 2f); lineTo(x + 8f, y + h / 2f); close()
        }
        drawPath(ptr, f.color)
        val ptrIn = Path().apply {
            moveTo(x, y + h / 2f + 5f); lineTo(x - 5f, y + h / 2f); lineTo(x + 5f, y + h / 2f); close()
        }
        drawPath(ptrIn, Color(0xEE0B1328))
        drawText(layout, topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f - 1f))
    }
}

private fun quadPath(a: Offset, b: Offset, c: Offset, d: Offset): Path = Path().apply {
    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
}

private fun DrawScope.drawBoardBase(map: BoardMap) {
    // ── 第一层台阶：最底层大托盘 ──
    val hx1 = map.cols / 2f + 1.42f
    val hz1 = map.rows / 2f + 1.42f
    val yb1 = -1.00f
    val yt1 = -0.72f
    // 地面大投影
    drawPath(
        quadPath(
            proj(-hx1 + 0.5f, yb1 - 0.02f, -hz1 + 0.5f), proj(hx1 + 0.5f, yb1 - 0.02f, -hz1 + 0.5f),
            proj(hx1 + 0.5f, yb1 - 0.02f, hz1 + 0.5f), proj(-hx1 + 0.5f, yb1 - 0.02f, hz1 + 0.5f)
        ), Color(0x78000000)
    )
    val tNW = proj(-hx1, yt1, -hz1); val tNE = proj(hx1, yt1, -hz1); val tSE = proj(hx1, yt1, hz1); val tSW = proj(-hx1, yt1, hz1)
    val bSW = proj(-hx1, yb1, hz1); val bSE = proj(hx1, yb1, hz1); val bNE = proj(hx1, yb1, -hz1)
    drawPath(quadPath(tSW, tSE, bSE, bSW), Color(0xFF081024))
    drawPath(quadPath(tSE, tNE, bNE, bSE), Color(0xFF050A18))
    val trayTop = quadPath(tNW, tNE, tSE, tSW)
    drawPath(trayTop, Color(0xFF111E3E))
    drawPath(trayTop, Color(0x5A586894), style = Stroke(width = 2f))

    // ── 第二层台阶：主甲板 ──
    val hx2 = map.cols / 2f + 0.86f
    val hz2 = map.rows / 2f + 0.86f
    val yb2 = yt1
    val yt2 = 0f
    // 主甲板投在托盘上的影子
    drawPath(
        quadPath(
            proj(-hx2 + 0.35f, yb2, -hz2 + 0.35f), proj(hx2 + 0.35f, yb2, -hz2 + 0.35f),
            proj(hx2 + 0.35f, yb2, hz2 + 0.35f), proj(-hx2 + 0.35f, yb2, hz2 + 0.35f)
        ), Color(0x6E000000)
    )
    val aNW = proj(-hx2, yt2, -hz2); val aNE = proj(hx2, yt2, -hz2); val aSE = proj(hx2, yt2, hz2); val aSW = proj(-hx2, yt2, hz2)
    val aSWB = proj(-hx2, yb2, hz2); val aSEB = proj(hx2, yb2, hz2); val aNEB = proj(hx2, yb2, -hz2)
    drawPath(quadPath(aSW, aSE, aSEB, aSWB), Color(0xFF0A132A))
    drawPath(quadPath(aSE, aNE, aNEB, aSEB), Color(0xFF070E20))
    val deckTop = quadPath(aNW, aNE, aSE, aSW)
    drawPath(deckTop, Color(0xFF0E1B3A))
    drawLine(Color(0x7896A8D2), aNW, aNE, strokeWidth = 2f)
    drawPath(deckTop, Color(0x7AF0C466), style = Stroke(width = 3f))

    // ── 内场：下沉一级的凹槽（看得见远侧两面内壁 + 底面细网格） ──
    val hxi = map.cols / 2f - 0.50f
    val hzi = map.rows / 2f - 0.50f
    val yRim = -0.004f
    val iNW = proj(-hxi, yRim, -hzi); val iNE = proj(hxi, yRim, -hzi); val iSW = proj(-hxi, yRim, hzi)
    val fNW = proj(-hxi, FLOOR_Y, -hzi); val fNE = proj(hxi, FLOOR_Y, -hzi)
    val fSE = proj(hxi, FLOOR_Y, hzi); val fSW = proj(-hxi, FLOOR_Y, hzi)
    drawPath(quadPath(iNW, iNE, fNE, fNW), Color(0xFF060C1C))   // 北内壁
    drawPath(quadPath(iNW, iSW, fSW, fNW), Color(0xFF080F22))   // 西内壁
    val floorPath = quadPath(fNW, fNE, fSE, fSW)
    drawPath(floorPath, Color(0xFF0B1630))
    drawPath(floorPath, Color(0x46F0C466), style = Stroke(width = 2f))
    clipPath(floorPath) {
        val n = (min(hxi, hzi).toInt() - 1).coerceAtLeast(0)
        for (g in -n..n) {
            val gf = g.toFloat()
            drawLine(Color(0x284664A0), proj(gf, FLOOR_Y + 0.002f, -hzi), proj(gf, FLOOR_Y + 0.002f, hzi), strokeWidth = 1f)
            drawLine(Color(0x284664A0), proj(-hxi, FLOOR_Y + 0.002f, gf), proj(hxi, FLOOR_Y + 0.002f, gf), strokeWidth = 1f)
        }
    }
}

private fun planeCircle(cx: Float, cz: Float, r: Float, y: Float, seg: Int = 48): Path {
    val p = Path()
    for (i in 0..seg) {
        val a = i / seg.toFloat() * 2f * PI.toFloat()
        val o = proj(cx + cos(a) * r, y, cz + sin(a) * r)
        if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y)
    }
    p.close(); return p
}

private fun DrawScope.drawCompassFloor(map: BoardMap, ambTime: Float) {
    val y = FLOOR_Y + 0.012f
    val k = (min(map.cols, map.rows) - 2) / 12f   // 14 格时为 1，随棋盘缩放
    fun circlePath(r: Float): Path = planeCircle(0f, 0f, r * k, y, 84)
    // 中央区域铺一层深色地毯，衬托罗盘
    drawPath(circlePath(4.95f), Color(0x33071126))
    drawPath(circlePath(4.92f), Color(0x40F5C45F), style = Stroke(width = 2f))
    drawPath(circlePath(4.15f), Color(0x26FFFFFF), style = Stroke(width = 1.2f))
    drawPath(circlePath(3.35f), Color(0x1EF5C45F), style = Stroke(width = 1f))
    drawPath(circlePath(2.5f), Color(0x2EF5C45F), style = Stroke(width = 1.4f))
    for (i in 0 until 32) {
        val a = i / 32f * 2f * PI.toFloat()
        val r1 = if (i % 4 == 0) 4.60f else 4.78f
        val p1 = proj(cos(a) * r1 * k, y, sin(a) * r1 * k)
        val p2 = proj(cos(a) * 4.92f * k, y, sin(a) * 4.92f * k)
        drawLine(Color(0x44F5C45F), p1, p2, strokeWidth = if (i % 4 == 0) 1.8f else 1f)
    }
    // 罗盘八芒星
    for (i in 0 until 8) {
        val a = i / 8f * 2f * PI.toFloat() + (PI / 8f).toFloat()
        val long = i % 2 == 0
        val r1 = if (long) 2.2f else 1.4f
        val tip = proj(cos(a) * 3.9f * k, y, sin(a) * 3.9f * k)
        val l = proj(cos(a - 0.12f) * r1 * k, y, sin(a - 0.12f) * r1 * k)
        val r = proj(cos(a + 0.12f) * r1 * k, y, sin(a + 0.12f) * r1 * k)
        drawPath(Path().apply { moveTo(tip.x, tip.y); lineTo(l.x, l.y); lineTo(r.x, r.y); close() },
            if (long) Color(0x3AF5C45F) else Color(0x1FFFFFFF))
        drawLine(Color(0x2EF5C45F), proj(cos(a) * 2.7f * k, y, sin(a) * 2.7f * k), tip, strokeWidth = 1.2f)
    }
    // 星光：围绕罗盘缓慢闪烁的小光点，让棋盘中心不会死板
    val sparkles = listOf(
        0.6f to 0.8f, 1.9f to 2.2f, 3.1f to 1.3f, 4.5f to 2.6f, 2.6f to 4.1f,
        0.2f to 3.6f, 5.4f to 0.4f, 3.9f to 3.4f, 1.2f to 4.6f, 4.9f to 4.3f, 5.9f to 2.9f, 2.2f to 0.2f
    )
    sparkles.forEachIndexed { i, (a, r) ->
        val tw = 0.5f + 0.5f * sin(ambTime * 2f * PI.toFloat() * (2 + i % 3) + i * 1.7f)
        val alpha = 0.12f + 0.62f * tw * tw
        val p = proj(cos(a) * r * k, y + 0.01f, sin(a) * r * k)
        val rad = 2.2f + 2.6f * tw
        drawCircle(Color(0xFFFFE9AE).copy(alpha = alpha * 0.30f), radius = rad * 2.6f, center = p)
        drawLine(Color(0xFFFFF3D0).copy(alpha = alpha), Offset(p.x - rad * 1.9f, p.y), Offset(p.x + rad * 1.9f, p.y), strokeWidth = 1.5f, cap = StrokeCap.Round)
        drawLine(Color(0xFFFFF3D0).copy(alpha = alpha), Offset(p.x, p.y - rad * 1.9f), Offset(p.x, p.y + rad * 1.9f), strokeWidth = 1.5f, cap = StrokeCap.Round)
        drawCircle(Color.White.copy(alpha = alpha), radius = rad * 0.55f, center = p)
    }
}

/** 中央景观：两汪小湖，给棋盘一点生机。 */
private fun DrawScope.drawPonds(map: BoardMap, ambTime: Float) {
    val k = (min(map.cols, map.rows) - 2) / 12f
    val y = FLOOR_Y + 0.022f
    val ponds = listOf(Triple(-3.1f * k, 2.35f * k, 0.78f * k), Triple(3.05f * k, -2.2f * k, 0.66f * k))
    ponds.forEachIndexed { pi, (px, pz, r) ->
        drawPath(planeCircle(px, pz, r * 1.14f, y), Color(0x333BA7A0))
        drawPath(planeCircle(px, pz, r, y), Color(0xFF17527A))
        drawPath(planeCircle(px, pz, r * 0.72f, y), Color(0xFF1E6C99))
        drawPath(planeCircle(px, pz, r, y), Color(0x66A8E6FF), style = Stroke(width = 1.4f))
        // 缓缓漂动的波光：三条高光横向来回摆动，亮度随呼吸变化
        for (j in 0 until 3) {
            val phase = ambTime * 2f * PI.toFloat() * (2 + pi) + j * 2.1f
            val sway = sin(phase) * r * 0.30f
            val fade = 0.35f + 0.55f * (0.5f + 0.5f * sin(phase * 1.7f + 0.8f))
            val lx = px - r * 0.25f + sway
            val lz = pz - r * 0.22f + j * r * 0.30f
            val hl = proj(lx, y + 0.002f, lz)
            val half = (r * (0.42f - j * 0.09f) + 2f)
            drawLine(Color(0xCCD6F4FF).copy(alpha = fade), Offset(hl.x - half, hl.y), Offset(hl.x + half, hl.y), strokeWidth = 2.4f, cap = StrokeCap.Round)
        }
    }
}

/** 中央景观树：按前后景分别绘制在球体前后。 */
private fun DrawScope.drawTrees(map: BoardMap, front: Boolean) {
    val inner = (min(map.cols, map.rows) / 2f - 1.42f)
    val spots = listOf(
        Triple(-0.86f, -0.42f, 1.0f), Triple(0.88f, -0.40f, 0.92f),
        Triple(-0.92f, 0.30f, 0.86f), Triple(0.92f, 0.34f, 1.0f),
        Triple(-0.42f, -0.92f, 0.78f), Triple(0.44f, -0.92f, 0.74f),
        Triple(-0.46f, 0.92f, 0.80f), Triple(0.48f, 0.92f, 0.84f),
        Triple(-0.66f, 0.70f, 0.66f), Triple(0.68f, -0.72f, 0.62f)
    )
    val list = spots.map { (fx, fz, sc) -> Triple(Offset(fx * inner, fz * inner), sc, depthOf(fx * inner, fz * inner)) }
        .filter { if (front) it.third >= 0f else it.third < 0f }
        .sortedBy { it.third }
    for ((pos, sc, _) in list) drawTree(pos.x, pos.y, sc)
}

private fun DrawScope.drawTree(x: Float, z: Float, sc: Float) {
    val base = proj(x, FLOOR_Y + 0.022f, z)
    // 树影
    drawOval(Color(0x55000000), topLeft = Offset(base.x - 14f * sc, base.y - 4f * sc), size = Size(28f * sc, 9f * sc))
    // 树干
    val topY = base.y - 24f * sc
    val trunk = Path().apply {
        moveTo(base.x - 4.2f * sc, base.y)
        lineTo(base.x - 2.4f * sc, topY)
        lineTo(base.x + 2.4f * sc, topY)
        lineTo(base.x + 4.2f * sc, base.y)
        close()
    }
    drawPath(trunk, Color(0xFF6B4A2E))
    drawLine(Color(0xFF8B623F), Offset(base.x - 1.2f * sc, base.y - 2f * sc), Offset(base.x - 1.0f * sc, topY + 2f * sc), strokeWidth = 2f * sc, cap = StrokeCap.Round)
    // 三层树冠
    val greens = listOf(Color(0xFF1F7A55), Color(0xFF2C9A67), Color(0xFF49BE82))
    val layer = listOf(Triple(base.x, topY - 4f * sc, 13.5f), Triple(base.x - 3f * sc, topY - 15f * sc, 12f), Triple(base.x + 2f * sc, topY - 26f * sc, 10f))
    layer.forEachIndexed { i, (cx, cy, r) ->
        val rad = r * sc
        drawCircle(dark(greens[i], 0.35f), radius = rad, center = Offset(cx + 2f * sc, cy + 3f * sc))
        drawCircle(greens[i], radius = rad, center = Offset(cx, cy))
        drawCircle(light(greens[i], 0.28f), radius = rad * 0.56f, center = Offset(cx - rad * 0.26f, cy - rad * 0.28f))
    }
}

private fun DrawScope.drawTileCell(
    tile: TileDef, center: Offset, map: BoardMap, state: GameState,
    selectedTile: Int?, currentTile: Int?, pulse: Float = 0f
) {
    val type = tile.type
    val baseTop = when (type) {
        "property" -> C.Cream
        "chance" -> Color(0xFF1A7C89)
        "destiny" -> Color(0xFF6242A3)
        "tax" -> Color(0xFF82404A)
        "start" -> Color(0xFFF0C667)
        "jail" -> Color(0xFF33456F)
        "parking" -> Color(0xFF1E6658)
        "gotojail" -> Color(0xFF7C3040)
        "station" -> Color(0xFF0F4157)
        else -> Color(0xFF33415F)
    }
    val group = map.group(tile.groupId)
    val groupColor = group?.let { Color(it.colorArgb) }
    // 有「屋檐带」的格子：地产用地区色，水电站用青色
    val bandColor: Color? = when (type) {
        "property" -> groupColor
        "station" -> Color(STATION_GLOW)
        else -> null
    }
    val outer = outerDir(tile.index, map)
    val pending = state.pendingPurchase == tile.index && state.phase == "awaitingBuy"
    val lift = when {
        selectedTile == tile.index -> 0.075f
        pending -> 0.05f
        else -> 0f
    }
    // 四级格子高度：地产最矮、特殊格略高、角格更高、水电站高台最高
    val yT = tileFaceY(type) + lift
    val yB = TILE_BASE_Y
    val s = 0.46f
    val cx = center.x; val cz = center.y
    val nw = proj(cx - s, yT, cz - s)
    val ne = proj(cx + s, yT, cz - s)
    val se = proj(cx + s, yT, cz + s)
    val sw = proj(cx - s, yT, cz + s)
    val swB = proj(cx - s, yB, cz + s)
    val seB = proj(cx + s, yB, cz + s)
    val neB = proj(cx + s, yB, cz - s)

    // 双层接触阴影：一层宽软影 + 一层紧贴影，让格子像“立”在甲板上
    for ((off, alpha) in listOf(0.17f to 0.24f, 0.08f to 0.34f)) {
        val sy = yB - 0.01f
        drawPath(
            quadPath(
                proj(cx - s + off * 0.7f, sy, cz - s + off * 0.9f),
                proj(cx + s + off, sy, cz - s + off * 0.9f),
                proj(cx + s + off, sy, cz + s + off),
                proj(cx - s + off * 0.7f, sy, cz + s + off)
            ), Color.Black.copy(alpha = alpha)
        )
    }

    // 侧面颜色：朝外的南 / 东两面染上地区色（水电站染青色），其余用底色压暗
    val southColor = if (bandColor != null && outer.y > 0.5f) dark(bandColor, 0.22f) else dark(baseTop, 0.50f)
    val eastColor = if (bandColor != null && outer.x > 0.5f) dark(bandColor, 0.34f) else dark(baseTop, 0.62f)

    // 立体侧面：上半段倒角亮层 + 下半段暗角层
    val bev = 0.05f
    val sw2 = proj(cx - s, yT - bev, cz + s); val se2 = proj(cx + s, yT - bev, cz + s); val ne2 = proj(cx + s, yT - bev, cz - s)
    drawPath(quadPath(sw, se, se2, sw2), light(southColor, 0.30f))
    drawPath(quadPath(se, ne, ne2, se2), light(eastColor, 0.20f))
    drawPath(quadPath(sw2, se2, seB, swB), Color(0x2E000000))
    drawPath(quadPath(se2, ne2, neB, seB), Color(0x3C000000))

    // 顶面
    val topPath = quadPath(nw, ne, se, sw)
    drawPath(topPath, baseTop)
    // 顶面内投影：沿四边内缩一条暗线，顶面显得内嵌
    val ins0 = 0.045f
    val gi = quadPath(
        proj(cx - s + ins0, yT + 0.002f, cz - s + ins0), proj(cx + s - ins0, yT + 0.002f, cz - s + ins0),
        proj(cx + s - ins0, yT + 0.002f, cz + s - ins0), proj(cx - s + ins0, yT + 0.002f, cz + s - ins0)
    )
    drawPath(gi, Color(0x2A000000), style = Stroke(width = 2f))
    drawPath(topPath, Color(0x4EFFFFFF), style = Stroke(width = 1.1f))

    // 特殊格（无屋檐带的格子）：顶面两道内嵌描边，比纯色块更精致
    if (bandColor == null) {
        for ((inset, al) in listOf(0.08f to 0.28f, 0.15f to 0.15f)) {
            val y = yT + 0.003f
            drawPath(
                quadPath(
                    proj(cx - s + inset, y, cz - s + inset), proj(cx + s - inset, y, cz - s + inset),
                    proj(cx + s - inset, y, cz + s - inset), proj(cx - s + inset, y, cz + s - inset)
                ), Color.White.copy(alpha = al), style = Stroke(width = if (inset < 0.1f) 2f else 1.2f)
            )
        }
    }

    // 屋檐带：沿外沿抬高一小层（有高度就有层次），并把带子厚度画出来
    if (bandColor != null) {
        val bw = 0.17f
        val e = 0.030f
        var bx0 = cx - s; var bz0 = cz - s; var bx1 = cx + s; var bz1 = cz + s
        when {
            outer.y > 0.5f -> bz0 = cz + s - bw
            outer.y < -0.5f -> bz1 = cz - s + bw
            outer.x > 0.5f -> bx0 = cx + s - bw
            else -> bx1 = cx - s + bw
        }
        val bt0 = proj(bx0, yT + e, bz1); val bt1 = proj(bx1, yT + e, bz1)
        val bt2 = proj(bx1, yT + e, bz0); val bt3 = proj(bx0, yT + e, bz0)
        drawPath(quadPath(bt0, bt1, bt2, bt3), light(bandColor, 0.06f))
        // 带子朝向内场的一面（厚度）
        val f = when {
            outer.y > 0.5f -> quadPath(proj(bx0, yT + e, bz0), proj(bx1, yT + e, bz0), proj(bx1, yT, bz0), proj(bx0, yT, bz0))
            outer.y < -0.5f -> quadPath(proj(bx0, yT, bz1), proj(bx1, yT, bz1), proj(bx1, yT + e, bz1), proj(bx0, yT + e, bz1))
            outer.x > 0.5f -> quadPath(proj(bx0, yT, bz0), proj(bx0, yT, bz1), proj(bx0, yT + e, bz1), proj(bx0, yT + e, bz0))
            else -> quadPath(proj(bx1, yT, bz0), proj(bx1, yT, bz1), proj(bx1, yT + e, bz1), proj(bx1, yT + e, bz0))
        }
        drawPath(f, dark(bandColor, 0.45f))
        drawPath(quadPath(bt0, bt1, bt2, bt3), Color(0x46FFFFFF), style = Stroke(width = 1f))
        // 带子在顶面投下的细暗影
        val y = yT + 0.004f
        when {
            outer.y > 0.5f -> drawLine(Color(0x46000000), proj(bx0, y, bz0), proj(bx1, y, bz0), strokeWidth = 3f)
            outer.y < -0.5f -> drawLine(Color(0x46000000), proj(bx0, y, bz1), proj(bx1, y, bz1), strokeWidth = 3f)
            outer.x > 0.5f -> drawLine(Color(0x46000000), proj(bx0, y, bz0), proj(bx0, y, bz1), strokeWidth = 3f)
            else -> drawLine(Color(0x46000000), proj(bx1, y, bz0), proj(bx1, y, bz1), strokeWidth = 3f)
        }
    }

    // 水电站：高台 + 地面青色辉光 + 顶面青边 + 闪电徽记
    if (type == "station") {
        drawPath(planeCircle(cx, cz, 0.60f, yB - 0.012f), Color(STATION_GLOW).copy(alpha = 0.18f), style = Stroke(width = 14f))
        drawPath(planeCircle(cx, cz, 0.58f, yB - 0.012f), Color(STATION_GLOW).copy(alpha = 0.43f), style = Stroke(width = 4f))
        drawPath(topPath, Color(STATION_GLOW).copy(alpha = 0.74f), style = Stroke(width = 2f))
        val sc = proj(cx, yT + 0.01f, cz)
        val bolt = Path().apply {
            moveTo(sc.x - 3.5f, sc.y - 19f); lineTo(sc.x + 9f, sc.y - 19f); lineTo(sc.x + 1.5f, sc.y - 4f)
            lineTo(sc.x + 9.5f, sc.y - 4f); lineTo(sc.x - 6f, sc.y + 18f); lineTo(sc.x - 0.5f, sc.y + 2.5f)
            lineTo(sc.x - 9f, sc.y + 2.5f); close()
        }
        drawPath(bolt, Color(0xB4F0FF))
        drawPath(bolt, Color(0x553BC8E8), style = Stroke(width = 1.2f))
    }

    val owner = state.owned.getOrNull(tile.index)?.owner
    val houses = state.owned.getOrNull(tile.index)?.houses ?: 0
    val isLand = type == "property" || type == "station"

    // 拥有者染色 + 边框 + 徽标（地产与水电站通用）
    if (isLand && owner != null) {
        val ownColor = playerColor(state.player(owner)?.colorIndex ?: 0)
        drawPath(topPath, ownColor.copy(alpha = 0.10f))
        val iw = 0.03f
        val insetPath = quadPath(
            proj(cx - s + iw, yT + 0.006f, cz - s + iw), proj(cx + s - iw, yT + 0.006f, cz - s + iw),
            proj(cx + s - iw, yT + 0.006f, cz + s - iw), proj(cx - s + iw, yT + 0.006f, cz + s - iw)
        )
        drawPath(insetPath, ownColor, style = Stroke(width = 2.2f))
        val tangent = Offset(-outer.y, outer.x)
        val dotW = Offset(cx - outer.x * 0.34f + tangent.x * 0.31f, cz - outer.y * 0.34f + tangent.y * 0.31f)
        val dot = proj(dotW.x, yT + 0.03f, dotW.y)
        drawCircle(Color(0x55000000), radius = 6.4f, center = Offset(dot.x, dot.y + 1.4f))
        drawCircle(ownColor, radius = 5.2f, center = dot)
        drawCircle(Color.White, radius = 5.2f, center = dot, style = Stroke(width = 1.3f))
        drawCircle(light(ownColor, 0.5f), radius = 1.6f, center = Offset(dot.x - 1.4f, dot.y - 1.5f))
    }

    // 特殊格徽章（水电站已有闪电，不重复画）
    if (!isLand) {
        drawSpecialBadge(type, cx, cz, outer, yT, baseTop)
    }

    // 选中 / 待购买高亮
    if (pending || selectedTile == tile.index) {
        val glow = if (pending) C.GoldBright else Color.White
        drawPath(topPath, Color(glow.red, glow.green, glow.blue, 0.22f), style = Stroke(width = 8f))
        drawPath(topPath, glow, style = Stroke(width = 3f))
    }

    // 当前行动玩家所在格：呼吸金边 + 外发光，聚焦时一眼锁定位置
    if (currentTile == tile.index && selectedTile != tile.index) {
        val glow = 0.35f + 0.55f * pulse
        drawPath(topPath, C.GoldBright.copy(alpha = 0.16f + 0.20f * pulse), style = Stroke(width = 13f))
        drawPath(topPath, C.GoldBright.copy(alpha = glow), style = Stroke(width = 3.2f))
        val corners = listOf(nw, ne, se, sw)
        for (k in corners.indices) {
            val p = corners[k]
            val prev = corners[(k + corners.size - 1) % corners.size]
            val next = corners[(k + 1) % corners.size]
            val d1 = (prev - p).let { it / it.getDistance().coerceAtLeast(1f) }
            val d2 = (next - p).let { it / it.getDistance().coerceAtLeast(1f) }
            drawLine(C.GoldBright.copy(alpha = glow), p + d1 * 16f, p, strokeWidth = 4.2f, cap = StrokeCap.Round)
            drawLine(C.GoldBright.copy(alpha = glow), p + d2 * 16f, p, strokeWidth = 4.2f, cap = StrokeCap.Round)
        }
    }
}

/** 地产上的 3D 建筑：先画建筑再画直立标签牌，保证楼体在标签四周完整露出。 */
private fun DrawScope.drawTileBuildings(tile: TileDef, center: Offset, map: BoardMap, state: GameState) {
    if (tile.type != "property") return
    val slot = state.owned.getOrNull(tile.index) ?: return
    val owner = slot.owner ?: return
    if (slot.houses <= 0) return
    val ownColor = playerColor(state.player(owner)?.colorIndex ?: 0)
    drawBuildings(center.x, center.y, outerDir(tile.index, map), tileFaceY(tile.type), slot.houses, ownColor)
}

/**
 * 屏幕空间直立标签牌：始终水平、字号大、深色底牌 + 彩色描边，避免等距投影把字压扁挤在一起。
 * alpha 随缩放淡入：全览时只留棋盘与色带，放大到玩家附近时清晰可读。
 */
private fun DrawScope.drawTileLabel(
    tile: TileDef, center: Offset, map: BoardMap, state: GameState, art: BoardArt,
    selectedTile: Int?, camScale: Float, labelScale: Float, alpha: Float
) {
    if (alpha <= 0.01f || camScale <= 0.01f) return
    val ta = art.tiles[tile.index] ?: return
    val outer = outerDir(tile.index, map)
    val ownedSlot = state.owned.getOrNull(tile.index)
    val ownerId = ownedSlot?.owner
    val houses = ownedSlot?.houses ?: 0
    val isProperty = tile.type == "property"
    val isStation = tile.type == "station"
    val isLand = isProperty || isStation
    val pending = state.pendingPurchase == tile.index && state.phase == "awaitingBuy"
    val selected = selectedTile == tile.index

    // 标签放在格子靠棋盘中心一侧，把外沿让给 3D 建筑，避免互相遮挡
    val shift = if (isProperty) {
        when {
            ownerId != null && houses > 0 -> 0.26f
            ownerId != null -> 0.14f
            else -> 0.10f
        }
    } else 0.10f
    // 浮空名牌跟着格子高度走（水电站高台最高，名牌也最高）
    val anchor = proj(center.x - outer.x * shift, tileFaceY(tile.type) + 0.02f, center.y - outer.y * shift)

    // 已建楼的地产只显示一行大字城名（楼体本身已经表达等级、房主色与层数），把版面让给 3D 建筑
    val subLayout: TextLayoutResult? = if (isLand) {
        when {
            ownerId == null -> ta.price
            houses > 0 -> null
            else -> ta.owned
        }
    } else ta.sub
    val withDot = isLand && ownerId != null
    val name = ta.name
    val dotSpace = if (withDot) 10f else 0f
    val subW = (subLayout?.size?.width?.toFloat() ?: 0f) + dotSpace
    val contentW = maxOf(name.size.width.toFloat(), subW)
    val padX = 7f
    val padTop = 6f
    val padBottom = 6f
    val lineGap = 2f
    val barW = if (isLand) 4f else 0f
    val plateW = contentW + padX * 2f + barW + 2f
    val subH = subLayout?.size?.height?.toFloat() ?: 0f
    val plateH = name.size.height + (if (subLayout != null) lineGap + subH else 0f) + padTop + padBottom

    val borderColor = when {
        selected || pending -> C.GoldBright
        isLand && ownerId != null -> playerColor(state.player(ownerId)?.colorIndex ?: 0)
        else -> ta.accent
    }
    val barColor = when {
        isLand && ownerId != null -> playerColor(state.player(ownerId)?.colorIndex ?: 0)
        else -> ta.accent
    }
    val inv = labelScale / camScale
    withTransform({
        translate(anchor.x, anchor.y)
        scale(inv, inv, pivot = Offset.Zero)
    }) {
        val left = -plateW / 2f
        val top = -plateH / 2f
        val radius = CornerRadius(10f, 10f)
        // 指向格子的指针小三角（效果图同款浮空名牌）
        drawPath(Path().apply {
            moveTo(-5.5f, plateH / 2f - 1f); lineTo(5.5f, plateH / 2f - 1f); lineTo(0f, plateH / 2f + 6.5f); close()
        }, Color(0xEE6C8ACD).copy(alpha = alpha))
        // 浮空投影
        drawRoundRect(Color(0xFF020A18).copy(alpha = 0.40f * alpha), topLeft = Offset(left + 1.5f, top + 3.5f), size = Size(plateW, plateH), cornerRadius = radius)
        // 深色底牌
        drawRoundRect(Color(0x0A1326).copy(alpha = 0.95f * alpha), topLeft = Offset(left, top), size = Size(plateW, plateH), cornerRadius = radius)
        // 顶部微高光
        drawLine(Color.White.copy(alpha = 0.20f * alpha), Offset(left + 10f, top + 2f), Offset(left + plateW - 10f, top + 2f), strokeWidth = 1.6f, cap = StrokeCap.Round)
        // 彩色侧条（地区色 / 房主色）
        if (barW > 0f) {
            drawRoundRect(barColor.copy(alpha = alpha), topLeft = Offset(left + 4f, top + 6f), size = Size(barW, plateH - 12f), cornerRadius = CornerRadius(barW / 2f))
        }
        // 描边
        drawRoundRect(borderColor.copy(alpha = alpha), topLeft = Offset(left, top), size = Size(plateW, plateH), cornerRadius = radius, style = Stroke(width = if (selected || pending) 2.6f else 1.8f))

        val cx = 1f + barW / 2f
        drawText(name, topLeft = Offset(cx - name.size.width / 2f, top + padTop), alpha = alpha)
        if (subLayout != null) {
            val subTop = top + padTop + name.size.height + lineGap
            val subCenterY = subTop + subLayout.size.height / 2f
            var textLeft = cx - subW / 2f
            if (withDot) {
                val dotC = Offset(textLeft + 4f, subCenterY)
                drawCircle(barColor.copy(alpha = alpha), radius = 4.2f, center = dotC)
                drawCircle(Color.White.copy(alpha = 0.9f * alpha), radius = 4.2f, center = dotC, style = Stroke(width = 1.2f))
                textLeft += dotSpace
            }
            drawText(subLayout, topLeft = Offset(textLeft, subTop), alpha = alpha)
        }
    }
}

/** 特殊格角落的小徽章：机会星星、命运宝石、税务金币、监狱栅栏、停车标志、前往监狱警示、起点棋盘旗。 */
private fun DrawScope.drawSpecialBadge(type: String, cx: Float, cz: Float, outer: Offset, yT: Float, baseTop: Color) {
    val bx = cx + outer.x * 0.325f
    val bz = cz + outer.y * 0.325f
    val y = yT + 0.03f
    val c = proj(bx, y, bz)
    val r = hypot(proj(bx + 0.12f, y, bz).x - c.x, proj(bx + 0.12f, y, bz).y - c.y).coerceAtLeast(4f)
    when (type) {
        "chance" -> {
            // 四角星
            val star = Path().apply {
                moveTo(c.x, c.y - r * 1.25f); lineTo(c.x + r * 0.32f, c.y - r * 0.32f); lineTo(c.x + r * 1.25f, c.y)
                lineTo(c.x + r * 0.32f, c.y + r * 0.32f); lineTo(c.x, c.y + r * 1.25f); lineTo(c.x - r * 0.32f, c.y + r * 0.32f)
                lineTo(c.x - r * 1.25f, c.y); lineTo(c.x - r * 0.32f, c.y - r * 0.32f); close()
            }
            drawPath(star, C.GoldBright)
            drawPath(star, Color(0x66000000), style = Stroke(width = 1f))
        }
        "destiny" -> {
            val d = Path().apply {
                moveTo(c.x, c.y - r); lineTo(c.x + r * 0.8f, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r * 0.8f, c.y); close()
            }
            drawPath(d, Color(0xFFD9C7FF))
            drawPath(d, Color(0x88000000), style = Stroke(width = 1f))
            drawCircle(Color(0xAAFFFFFF), radius = r * 0.22f, center = Offset(c.x - r * 0.16f, c.y - r * 0.12f))
        }
        "tax" -> {
            drawCircle(Color(0x55000000), radius = r, center = Offset(c.x + 1f, c.y + 1.6f))
            drawCircle(C.GoldBright, radius = r, center = c)
            drawCircle(Color(0xFF8A6420), radius = r, center = c, style = Stroke(width = 1f))
            drawLine(Color(0xFF5D4518), Offset(c.x, c.y - r * 0.5f), Offset(c.x, c.y + r * 0.55f), strokeWidth = 1.4f, cap = StrokeCap.Round)
            drawLine(Color(0xFF5D4518), Offset(c.x - r * 0.42f, c.y - r * 0.18f), Offset(c.x, c.y + r * 0.06f), strokeWidth = 1.4f, cap = StrokeCap.Round)
            drawLine(Color(0xFF5D4518), Offset(c.x + r * 0.42f, c.y - r * 0.18f), Offset(c.x, c.y + r * 0.06f), strokeWidth = 1.4f, cap = StrokeCap.Round)
        }
        "jail" -> {
            val w = r * 1.3f; val h = r * 1.05f
            drawRoundRect(Color(0xFF0B1222), topLeft = Offset(c.x - w, c.y - h * 0.75f), size = Size(w * 2, h * 1.6f), cornerRadius = CornerRadius(3f))
            for (i in -1..1) {
                val x = c.x + i * r * 0.62f
                drawLine(Color(0xFF9FB6E0), Offset(x, c.y - h * 0.62f), Offset(x, c.y + h * 0.62f), strokeWidth = 2f, cap = StrokeCap.Round)
            }
            drawLine(Color(0xFF9FB6E0), Offset(c.x - w, c.y), Offset(c.x + w, c.y), strokeWidth = 2f, cap = StrokeCap.Round)
        }
        "parking" -> {
            val rr = r * 1.05f
            drawRoundRect(Color(0x55000000), topLeft = Offset(c.x - rr + 1f, c.y - rr + 1.4f), size = Size(rr * 2, rr * 2), cornerRadius = CornerRadius(4f))
            drawRoundRect(Color(0xFF2FA98C), topLeft = Offset(c.x - rr, c.y - rr), size = Size(rr * 2, rr * 2), cornerRadius = CornerRadius(4f))
            drawRoundRect(Color(0xCCFFFFFF), topLeft = Offset(c.x - rr, c.y - rr), size = Size(rr * 2, rr * 2), cornerRadius = CornerRadius(4f), style = Stroke(width = 1.1f))
            drawLine(Color.White, Offset(c.x - rr * 0.35f, c.y + rr * 0.62f), Offset(c.x - rr * 0.35f, c.y - rr * 0.62f), strokeWidth = 2.2f, cap = StrokeCap.Round)
            drawArc(Color.White, startAngle = -90f, sweepAngle = 180f, useCenter = false, topLeft = Offset(c.x - rr * 0.36f, c.y - rr * 0.66f), size = Size(rr * 0.92f, rr * 0.72f), style = Stroke(width = 2.2f, cap = StrokeCap.Round))
        }
        "gotojail" -> {
            val tri = Path().apply {
                moveTo(c.x, c.y - r * 1.1f); lineTo(c.x + r * 1.05f, c.y + r * 0.8f); lineTo(c.x - r * 1.05f, c.y + r * 0.8f); close()
            }
            drawPath(tri, Color(0xFFFF6B7A))
            drawPath(tri, Color(0x99000000), style = Stroke(width = 1f))
            drawLine(Color.White, Offset(c.x, c.y - r * 0.42f), Offset(c.x, c.y + r * 0.22f), strokeWidth = 2.2f, cap = StrokeCap.Round)
            drawCircle(Color.White, radius = 1.4f, center = Offset(c.x, c.y + r * 0.52f))
        }
        "start" -> {
            // 小棋盘旗
            val w = r * 1.1f; val cell = w * 0.62f
            val px = c.x - w; val py = c.y - w * 0.72f
            drawRoundRect(Color(0xFF151B2D), topLeft = Offset(px - 1f, py - 1f), size = Size(w * 2 + 2f, cell * 2 + 2f), cornerRadius = CornerRadius(2.5f))
            for (row in 0..1) for (col in 0..2) {
                val on = (row + col) % 2 == 0
                drawRoundRect(
                    if (on) Color.White else Color(0xFF1F2A44),
                    topLeft = Offset(px + col * (w * 2 / 3f), py + row * cell), size = Size(w * 2 / 3f, cell)
                )
            }
            drawLine(Color(0xFF3A2B10), Offset(px - 2f, py - 2f), Offset(px - 4f, c.y + r * 0.9f), strokeWidth = 1.8f, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawBuildings(cx: Float, cz: Float, outer: Offset, yTop: Float, houses: Int, ownerColor: Color) {
    val tangent = Offset(-outer.y, outer.x)
    if (houses >= 5) {
        // 地标酒店：主塔 + 两侧配楼 + 门前广场
        val side = 0.27f
        drawHouse(cx + outer.x * 0.27f + tangent.x * side, cz + outer.y * 0.27f + tangent.y * side, yTop, 0.17f, 0.14f, 0.17f, ownerColor, false)
        drawHouse(cx + outer.x * 0.27f - tangent.x * side, cz + outer.y * 0.27f - tangent.y * side, yTop, 0.17f, 0.14f, 0.17f, ownerColor, false)
        drawHouse(cx + outer.x * 0.30f, cz + outer.y * 0.30f, yTop, 0.34f, 0.25f, 0.30f, ownerColor, true)
    } else {
        val n = houses.coerceAtLeast(1)
        val spacing = 0.205f
        val start = -(n - 1) * spacing / 2f
        for (i in 0 until n) {
            val along = start + i * spacing
            val wx = cx + outer.x * 0.274f + tangent.x * along
            val wz = cz + outer.y * 0.274f + tangent.y * along
            val h = 0.15f + i * 0.012f
            drawHouse(wx, wz, yTop, 0.165f, 0.135f, h, ownerColor, false)
        }
    }
}

private fun DrawScope.drawHouse(
    cx: Float, cz: Float, yBase: Float, w: Float, d: Float, h: Float,
    ownerColor: Color, hotel: Boolean
) {
    val hw = w / 2f; val hd = d / 2f
    val yB = yBase + 0.015f
    val yT = yB + h
    // 地面阴影
    val sh = proj(cx, yB, cz)
    drawOval(Color(0x66000000), topLeft = Offset(sh.x - w * B * 0.68f + 2f, sh.y - w * B * 0.24f + 3f), size = Size(w * B * 1.44f, w * B * 0.56f))

    val bSW = proj(cx - hw, yB, cz + hd); val bSE = proj(cx + hw, yB, cz + hd)
    val bNE = proj(cx + hw, yB, cz - hd)
    val tSW = proj(cx - hw, yT, cz + hd); val tSE = proj(cx + hw, yT, cz + hd)
    val tNE = proj(cx + hw, yT, cz - hd); val tNW = proj(cx - hw, yT, cz - hd)
    val apex = proj(cx, yT + h * 0.62f, cz)

    // 墙面：带玩家色的浅色墙体
    val wall = light(ownerColor, if (hotel) 0.52f else 0.60f)
    drawPath(quadPath(tSW, tSE, bSE, bSW), dark(wall, 0.10f))
    drawPath(quadPath(tSE, tNE, bNE, bSE), dark(wall, 0.30f))
    // 墙脚线
    drawLine(dark(ownerColor, 0.35f), bSW, bSE, strokeWidth = 1.6f)
    drawLine(dark(ownerColor, 0.45f), bSE, bNE, strokeWidth = 1.4f)

    // 屋顶
    val roof = if (hotel) C.Gold else ownerColor
    drawPath(Path().apply { moveTo(tSW.x, tSW.y); lineTo(tSE.x, tSE.y); lineTo(apex.x, apex.y); close() }, dark(roof, 0.06f))
    drawPath(Path().apply { moveTo(tSE.x, tSE.y); lineTo(tNE.x, tNE.y); lineTo(apex.x, apex.y); close() }, dark(roof, 0.30f))
    // 屋檐高光与檐口阴影
    drawLine(light(roof, 0.35f), tSW, tSE, strokeWidth = 1.6f)
    drawLine(light(roof, 0.18f), tSE, tNE, strokeWidth = 1.4f)
    drawLine(Color(0x44000000), Offset(tSW.x, tSW.y + 1.5f), Offset(tSE.x, tSE.y + 1.5f), strokeWidth = 1.4f)
    drawLine(Color(0x44000000), Offset(tSE.x, tSE.y + 1.5f), Offset(tNE.x, tNE.y + 1.5f), strokeWidth = 1.4f)
    // 屋脊高光
    drawLine(light(roof, 0.55f), tSE, apex, strokeWidth = 1f, cap = StrokeCap.Round)

    // 窗户 / 门
    fun windowOnSouth(fx: Float, fy: Float, ww: Float, hh: Float) {
        val c = proj(cx + hw * fx, yB + h * fy, cz + hd + 0.002f)
        drawRoundRect(Color(0xFF23304D), topLeft = Offset(c.x - ww, c.y - hh), size = Size(ww * 2, hh * 2), cornerRadius = CornerRadius(1f))
        drawRoundRect(Color(0xFFFFE9A8), topLeft = Offset(c.x - ww + 0.8f, c.y - hh + 0.8f), size = Size(ww * 1.1f, hh * 0.9f), cornerRadius = CornerRadius(0.8f))
    }
    fun windowOnEast(fz: Float, fy: Float, ww: Float, hh: Float) {
        val c = proj(cx + hw + 0.002f, yB + h * fy, cz + hd * fz)
        drawRoundRect(Color(0xFF1B2740), topLeft = Offset(c.x - ww, c.y - hh), size = Size(ww * 2, hh * 2), cornerRadius = CornerRadius(1f))
        drawRoundRect(Color(0xFFE8CE8E), topLeft = Offset(c.x - ww + 0.7f, c.y - hh + 0.7f), size = Size(ww * 1.1f, hh * 0.9f), cornerRadius = CornerRadius(0.8f))
    }
    if (hotel) {
        // 多层窗户
        for (row in 0..2) {
            val fy = 0.16f + row * 0.25f
            windowOnSouth(-0.5f, fy, 2.2f, 2.9f)
            windowOnSouth(0.0f, fy, 1.6f, 2.9f)
            windowOnSouth(0.5f, fy, 2.2f, 2.9f)
            windowOnEast(0.45f, fy, 2.0f, 2.9f)
            windowOnEast(-0.05f, fy, 2.0f, 2.9f)
            windowOnEast(-0.5f, fy, 2.0f, 2.9f)
        }
        // 大门
        val door = proj(cx, yB, cz + hd + 0.002f)
        drawRoundRect(Color(0xFF3A2A16), topLeft = Offset(door.x - 3.2f, door.y - 8.5f), size = Size(6.4f, 8.5f), cornerRadius = CornerRadius(2.6f))
        drawRoundRect(C.GoldBright, topLeft = Offset(door.x - 3.2f, door.y - 8.5f), size = Size(6.4f, 8.5f), cornerRadius = CornerRadius(2.6f), style = Stroke(width = 1f))
        // 顶部金边 + 旗帜
        drawLine(C.GoldBright, tSW, tSE, strokeWidth = 2f)
        drawLine(C.GoldBright, tSE, tNE, strokeWidth = 2f)
        drawLine(Color.White, Offset(apex.x, apex.y - 1f), Offset(apex.x, apex.y - 16f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawPath(Path().apply {
            moveTo(apex.x, apex.y - 16f); lineTo(apex.x + 12f, apex.y - 12f); lineTo(apex.x, apex.y - 8f); close()
        }, C.GoldBright)
        drawCircle(C.GoldBright, radius = 2.2f, center = Offset(apex.x, apex.y - 17f))
        // 塔顶灯
        drawCircle(Color(0x55FFE9A8), radius = 6f, center = Offset(apex.x, apex.y - 5f))
    } else {
        windowOnSouth(-0.18f, 0.42f, 1.9f, 2.7f)
        windowOnSouth(0.18f, 0.42f, 1.9f, 2.7f)
        windowOnEast(0.0f, 0.42f, 1.8f, 2.7f)
        // 小门
        val door = proj(cx, yB, cz + hd + 0.002f)
        drawRoundRect(Color(0xFF3A2A16), topLeft = Offset(door.x - 2f, door.y - 5.6f), size = Size(4f, 5.6f), cornerRadius = CornerRadius(1.6f))
    }
}

private fun DrawScope.drawGlobe(map: BoardMap, art: BoardArt) {
    val c = proj(0f, 1.9f + FLOOR_Y, 0f)
    val r = 72f
    // 底部光晕
    drawOval(Color(0x2EF5C45F), topLeft = Offset(c.x - 128f, c.y + 66f), size = Size(256f, 72f))
    drawOval(Color(0x55F5C45F), topLeft = Offset(c.x - 108f, c.y + 78f), size = Size(216f, 46f), style = Stroke(width = 2f))
    // 轨道环（后半）
    rotate(-16f, pivot = c) {
        drawOval(Color(0x40F5C45F), topLeft = Offset(c.x - 112f, c.y - 34f), size = Size(224f, 68f), style = Stroke(width = 2.2f))
    }
    // 球体
    val clip = Path().apply { addOval(Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }
    clipPath(clip) {
        drawCircle(Color(0xFF143F6B), radius = r + 1f, center = c)
        drawCircle(Color(0xFF1C5B92), radius = r * 0.88f, center = Offset(c.x - r * 0.13f, c.y - r * 0.16f))
        val cx = c.x; val cy = c.y
        // 风格化大陆剪影
        val asia = Path().apply {
            moveTo(cx - 10f, cy - 60f)
            cubicTo(cx + 28f, cy - 66f, cx + 62f, cy - 36f, cx + 46f, cy - 8f)
            cubicTo(cx + 34f, cy + 12f, cx + 14f, cy + 8f, cx + 4f, cy + 24f)
            cubicTo(cx - 10f, cy + 40f, cx - 6f, cy + 52f, cx - 24f, cy + 58f)
            cubicTo(cx - 40f, cy + 34f, cx - 28f, cy + 18f, cx - 42f, cy + 2f)
            cubicTo(cx - 54f, cy - 20f, cx - 40f, cy - 48f, cx - 10f, cy - 60f)
            close()
        }
        drawPath(asia, Color(0xFF2FA88C))
        val africa = Path().apply {
            moveTo(cx - 38f, cy + 4f)
            cubicTo(cx - 18f, cy - 8f, cx - 2f, cy + 6f, cx - 10f, cy + 24f)
            cubicTo(cx - 16f, cy + 42f, cx - 30f, cy + 54f, cx - 42f, cy + 38f)
            cubicTo(cx - 52f, cy + 24f, cx - 52f, cy + 10f, cx - 38f, cy + 4f)
            close()
        }
        drawPath(africa, Color(0xFF3DB893))
        val america = Path().apply {
            moveTo(cx - 64f, cy - 40f)
            cubicTo(cx - 48f, cy - 56f, cx - 34f, cy - 40f, cx - 44f, cy - 22f)
            cubicTo(cx - 52f, cy - 8f, cx - 50f, cy + 18f, cx - 60f, cy + 36f)
            cubicTo(cx - 76f, cy + 14f, cx - 72f, cy - 12f, cx - 64f, cy - 40f)
            close()
        }
        drawPath(america, Color(0xFF3AB596))
        drawCircle(Color(0xFF49C2A0), radius = 7f, center = Offset(cx + 44f, cy + 36f))
        drawCircle(Color(0xFF49C2A0), radius = 4.5f, center = Offset(cx + 56f, cy + 46f))
        drawCircle(Color(0xFF49C2A0), radius = 5.5f, center = Offset(cx - 58f, cy + 48f))
        // 经纬线
        drawOval(Color(0x3DFFFFFF), topLeft = Offset(cx - r, cy - 26f), size = Size(r * 2f, 52f), style = Stroke(width = 1.2f))
        drawOval(Color(0x30FFFFFF), topLeft = Offset(cx - r, cy + 20f), size = Size(r * 2f, 44f), style = Stroke(width = 1.1f))
        drawOval(Color(0x30FFFFFF), topLeft = Offset(cx - r * 0.42f, cy - r), size = Size(r * 0.84f, r * 2f), style = Stroke(width = 1.1f))
        drawOval(Color(0x26FFFFFF), topLeft = Offset(cx - r * 0.72f, cy - r), size = Size(r * 1.44f, r * 2f), style = Stroke(width = 1.0f))
        drawLine(Color(0x2EFFFFFF), Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = 1.1f)
    }
    // 球体边缘与高光
    drawCircle(Color(0x66FFFFFF), radius = r, center = c, style = Stroke(width = 1.5f))
    drawArc(Color(0xAAFFE6A8), startAngle = 203f, sweepAngle = 78f, useCenter = false, topLeft = Offset(c.x - r + 6f, c.y - r + 6f), size = Size(r * 2f - 12f, r * 2f - 12f), style = Stroke(width = 3f, cap = StrokeCap.Round))
    // 轨道前半 + 小卫星
    rotate(-16f, pivot = c) {
        drawArc(Color(0x66F5C45F), startAngle = 12f, sweepAngle = 156f, useCenter = false, topLeft = Offset(c.x - 112f, c.y - 34f), size = Size(224f, 68f), style = Stroke(width = 2.2f))
        drawCircle(C.GoldBright, radius = 5.5f, center = Offset(c.x + 104f, c.y + 12f))
        drawCircle(Color(0x66000000), radius = 8f, center = Offset(c.x + 106f, c.y + 15f))
    }
    // 星点与云朵，让中央区域更有层次
    val twinkles = listOf(
        -138f to -88f, 128f to -74f, -150f to 8f, 148f to 22f, -92f to -116f, 88f to -112f,
        -122f to 74f, 122f to 78f, -58f to -132f, 60f to -130f
    )
    twinkles.forEachIndexed { i, (dx, dy) ->
        val rad = if (i % 3 == 0) 4.2f else 2.6f
        val col = if (i % 2 == 0) Color(0xCCFFE6A8) else Color(0x99FFFFFF)
        val sx = c.x + dx; val sy = c.y + dy
        drawPath(Path().apply {
            moveTo(sx, sy - rad * 2.2f); lineTo(sx + rad * 0.5f, sy - rad * 0.5f); lineTo(sx + rad * 2.2f, sy)
            lineTo(sx + rad * 0.5f, sy + rad * 0.5f); lineTo(sx, sy + rad * 2.2f); lineTo(sx - rad * 0.5f, sy + rad * 0.5f)
            lineTo(sx - rad * 2.2f, sy); lineTo(sx - rad * 0.5f, sy - rad * 0.5f); close()
        }, col)
    }
    // 云朵
    fun cloud(x: Float, y: Float, sc: Float, alpha: Float) {
        val cc = Color(0xD8DCEBFF)
        drawRoundRect(cc.copy(alpha = alpha), topLeft = Offset(x - 30f * sc, y - 7f * sc), size = Size(60f * sc, 14f * sc), cornerRadius = CornerRadius(8f * sc))
        drawCircle(cc.copy(alpha = alpha), radius = 11f * sc, center = Offset(x - 12f * sc, y - 6f * sc))
        drawCircle(cc.copy(alpha = alpha), radius = 14f * sc, center = Offset(x + 4f * sc, y - 9f * sc))
        drawCircle(cc.copy(alpha = alpha), radius = 10f * sc, center = Offset(x + 18f * sc, y - 4f * sc))
    }
    cloud(c.x - 96f, c.y - 34f, 0.9f, 0.16f)
    cloud(c.x + 98f, c.y - 52f, 0.7f, 0.13f)
    // 标题（下方加一层柔光底衬，保证任何地图上都能看清）
    val tw = art.title.size.width + 44f
    drawRoundRect(
        Color(0x66071126),
        topLeft = Offset(-tw / 2f, c.y - r - 62f + art.title.size.height / 2f - 20f),
        size = Size(tw, 40f), cornerRadius = CornerRadius(20f)
    )
    drawRoundRect(
        Color(0x55F5C45F),
        topLeft = Offset(-tw / 2f, c.y - r - 62f + art.title.size.height / 2f - 20f),
        size = Size(tw, 40f), cornerRadius = CornerRadius(20f), style = Stroke(width = 1.4f)
    )
    drawText(art.title, topLeft = Offset(-art.title.size.width / 2f, c.y - r - 62f))
    drawText(art.titleSub, topLeft = Offset(-art.titleSub.size.width / 2f, c.y - r - 19f))
    drawText(art.caption, topLeft = Offset(-art.caption.size.width / 2f, c.y + r + 22f))
}

private fun DrawScope.drawTokens(state: GameState, map: BoardMap, tokens: Map<String, TokenView>, currentId: String?, pulse: Float = 0f) {
    val visible = state.players.filter { !it.bankrupt }
    // 估算同格人数，用于微调棋子大小
    val counts = HashMap<Int, Int>()
    val resolved = visible.mapIndexed { idx, p ->
        val tv = tokens[p.id] ?: run {
            val target = tokenTarget(idx, p.pos, map, visible.size)
            TokenView(target.x, target.y)
        }
        val cell = nearestTile(tv, map)
        counts[cell] = (counts[cell] ?: 0) + 1
        Triple(p, tv, cell)
    }
    val sorted = resolved.sortedBy { (_, tv, _) -> depthOf(tv.x, tv.z) }
    for ((p, tv, cell) in sorted) {
        val cnt = counts[cell] ?: 1
        val scale = when {
            cnt >= 9 -> 0.68f
            cnt >= 6 -> 0.76f
            else -> 0.86f
        }
        // 棋子站在格子顶面上：水电站高台 / 特殊格 / 地产各自高度不同
        val standY = tileFaceY(map.tiles.getOrNull(cell)?.type ?: "property")
        drawToken(tv, playerColor(p.colorIndex), p.id == currentId, scale, standY)
    }
}

private fun nearestTile(tv: TokenView, map: BoardMap): Int {
    var best = 0
    var bestD = Float.MAX_VALUE
    for (t in map.tiles) {
        val c = tileWorldCenter(t.index, map)
        val d = (c.x - tv.x) * (c.x - tv.x) + (c.y - tv.z) * (c.y - tv.z)
        if (d < bestD) { bestD = d; best = t.index }
    }
    return best
}

private fun DrawScope.drawToken(tv: TokenView, color: Color, active: Boolean, scale: Float, standY: Float = TILE_TOP_Y) {
    val ground = proj(tv.x, standY, tv.z)
    val air = proj(tv.x, standY + tv.hop, tv.z)
    val s = scale * (1f + tv.hop * 0.16f)
    val hopFactor = (tv.hop * 2.2f).coerceIn(0f, 1f)

    // 落地点阴影
    drawOval(
        Color(0x66000000),
        topLeft = Offset(ground.x - 10f * s * (1f - hopFactor * 0.35f), ground.y - 4.2f * s),
        size = Size(20f * s * (1f - hopFactor * 0.35f), 8.4f * s)
    )
    // 当前玩家光环
    if (active) {
        drawCircle(Color(0x55F5C45F), radius = 13f * s, center = Offset(ground.x, ground.y))
        drawCircle(C.GoldBright, radius = 12f * s, center = Offset(ground.x, ground.y), style = Stroke(width = 2f))
    }

    val bx = air.x; val by = air.y
    // 底座
    drawOval(dark(color, 0.35f), topLeft = Offset(bx - 9f * s, by - 4f * s), size = Size(18f * s, 9f * s))
    drawOval(color, topLeft = Offset(bx - 8.4f * s, by - 6.2f * s), size = Size(16.8f * s, 8.6f * s))
    drawOval(Color(0xCCFFFFFF), topLeft = Offset(bx - 8.4f * s, by - 6.2f * s), size = Size(16.8f * s, 8.6f * s), style = Stroke(width = 1.1f))
    // 棋子身体
    val body = Path().apply {
        moveTo(bx - 7.4f * s, by - 3.5f * s)
        cubicTo(bx - 6.6f * s, by - 11f * s, bx - 4.4f * s, by - 17f * s, bx - 4.0f * s, by - 24f * s)
        lineTo(bx + 4.0f * s, by - 24f * s)
        cubicTo(bx + 4.4f * s, by - 17f * s, bx + 6.6f * s, by - 11f * s, bx + 7.4f * s, by - 3.5f * s)
        close()
    }
    drawPath(body, color)
    drawPath(body, Color(0x55000000), style = Stroke(width = 1.2f))
    // 身体高光
    drawLine(light(color, 0.45f), Offset(bx - 3.4f * s, by - 20f * s), Offset(bx - 5.2f * s, by - 8f * s), strokeWidth = 2.2f * s, cap = StrokeCap.Round)
    // 头部
    val head = Offset(bx, by - 30f * s)
    drawCircle(dark(color, 0.28f), radius = 8f * s, center = Offset(head.x, head.y + 1.2f * s))
    drawCircle(color, radius = 7.7f * s, center = head)
    drawCircle(light(color, 0.35f), radius = 4.6f * s, center = Offset(head.x - 2.2f * s, head.y - 2.4f * s))
    drawCircle(Color(0xCCFFFFFF), radius = 1.8f * s, center = Offset(head.x - 3.2f * s, head.y - 3.4f * s))
    // 当前玩家指示三角
    if (active) {
        val ty = head.y - 17f * s
        val tri = Path().apply {
            moveTo(bx, ty + 8f * s); lineTo(bx - 6f * s, ty - 2f * s); lineTo(bx + 6f * s, ty - 2f * s); close()
        }
        drawPath(tri, C.GoldBright)
        drawPath(tri, Color(0xAA000000), style = Stroke(width = 1f))
    }
}

private fun hashPip(seed: Int, k: Int): Int {
    var x = seed xor (k * -1640531535)   // 0x9E3779B1
    x = (x xor (x ushr 16)) * -2048144789  // 0x85EBCA6B
    x = (x xor (x ushr 13)) * -1028477387  // 0xC2B2AE35
    x = x xor (x ushr 16)
    return ((x ushr 1) % 6) + 1
}

private fun DrawScope.drawDice(dice: DiceView) {
    val t = if (dice.rolling) dice.progress.coerceIn(0f, 1f) else 1f
    val size = 46f
    val cx = 0f
    // 落地阴影：骰子腾空越高，影子越小越淡
    val lift = if (dice.rolling) abs(sin(t * PI * 3).toFloat()) * (1f - t) * 46f + sin(t * PI).toFloat() * 18f else 0f
    val shadowW = (64f - lift * 0.45f).coerceAtLeast(28f)
    drawOval(Color(0x44000000), topLeft = Offset(cx - shadowW, 124f - 10f), size = Size(shadowW * 2f, 22f))
    val cy = 92f - lift

    // 翻滚：两段互相垂直的旋转 + 落地回弹
    val spinDeg = if (dice.rolling) (1f - t) * (1f - t) * 900f else 0f
    val settle = if (dice.rolling) 1f + sin(t * PI * 4).toFloat() * 0.07f * (1f - t) else 1f
    val tilt = if (dice.rolling) sin(t * 46f).toFloat() * 14f * (1f - t) else 0f

    val frame = (t * 46f).toInt()
    val single = dice.d2 <= 0
    val v1 = if (dice.rolling && t < 0.94f) hashPip(dice.seed, frame * 2) else dice.d1
    val v2 = if (dice.rolling && t < 0.94f) hashPip(dice.seed xor 0x5F3759DF, frame * 2 + 1) else dice.d2

    if (single) {
        // 单骰模式：一颗更大的骰子居中
        withTransform({
            translate(cx, cy)
            rotate(spinDeg + tilt, pivot = Offset.Zero)
            scale(settle, settle, pivot = Offset.Zero)
            rotate(-tilt * 0.4f, pivot = Offset.Zero)
        }) {
            drawDie(Offset.Zero, size * 1.3f, v1, 0f)
        }
    } else {
        // 左边骰子
        withTransform({
            translate(cx - 31f, cy)
            rotate(spinDeg + tilt, pivot = Offset.Zero)
            scale(settle, settle, pivot = Offset.Zero)
            rotate(-tilt * 0.4f, pivot = Offset.Zero)
        }) {
            drawDie(Offset.Zero, size, v1, 0f)
        }
        // 右边骰子（反向旋转）
        withTransform({
            translate(cx + 31f, cy)
            rotate(-spinDeg * 0.86f - tilt, pivot = Offset.Zero)
            scale(settle, settle, pivot = Offset.Zero)
            rotate(tilt * 0.4f, pivot = Offset.Zero)
        }) {
            drawDie(Offset.Zero, size, v2, 0f)
        }
    }
    // 落定时的光圈提示
    if (!dice.rolling) {
        drawOval(C.GoldBright.copy(alpha = 0.35f), topLeft = Offset(cx - 74f, 104f), size = Size(148f, 30f), style = Stroke(width = 2f))
    }
}

private fun DrawScope.drawDie(center: Offset, size: Float, value: Int, rotationDeg: Float) {
    val half = size / 2f
    rotate(rotationDeg, pivot = center) {
        val tl = Offset(center.x - half, center.y - half)
        // 立体厚度（右下方两层侧面 + 柔影）
        drawRoundRect(Color(0x44000000), topLeft = Offset(tl.x + 5f, tl.y + 8f), size = Size(size, size), cornerRadius = CornerRadius(11f))
        drawRoundRect(Color(0xFF9C8E70), topLeft = Offset(tl.x + 4.5f, tl.y + 5.5f), size = Size(size, size), cornerRadius = CornerRadius(10f))
        drawRoundRect(Color(0xFFCBBE9F), topLeft = Offset(tl.x + 2.5f, tl.y + 3.5f), size = Size(size, size), cornerRadius = CornerRadius(10f))
        drawRoundRect(Color(0xFFFBF6EA), topLeft = tl, size = Size(size, size), cornerRadius = CornerRadius(10f))
        drawRoundRect(Color(0xFFB6A88B), topLeft = tl, size = Size(size, size), cornerRadius = CornerRadius(10f), style = Stroke(width = 1.4f))
        // 内凹面与高光
        drawRoundRect(Color(0x22FFFFFF), topLeft = Offset(tl.x + 4f, tl.y + 4f), size = Size(size - 8f, size - 8f), cornerRadius = CornerRadius(7f))
        drawLine(Color(0xCCFFFFFF), Offset(tl.x + 9f, tl.y + 4.5f), Offset(tl.x + size - 11f, tl.y + 4.5f), strokeWidth = 2.2f, cap = StrokeCap.Round)
        // 点数（1 点用红色大点）
        val pip = if (value == 1) size * 0.115f else size * 0.078f
        fun p(fx: Float, fy: Float) = Offset(tl.x + size * fx, tl.y + size * fy)
        val pipColor = if (value == 1) Color(0xFFD9414F) else Color(0xFF1B2233)
        val positions: List<Pair<Float, Float>> = when (value.coerceIn(1, 6)) {
            1 -> listOf(0.5f to 0.5f)
            2 -> listOf(0.28f to 0.28f, 0.72f to 0.72f)
            3 -> listOf(0.27f to 0.27f, 0.5f to 0.5f, 0.73f to 0.73f)
            4 -> listOf(0.28f to 0.28f, 0.72f to 0.28f, 0.28f to 0.72f, 0.72f to 0.72f)
            5 -> listOf(0.27f to 0.27f, 0.73f to 0.27f, 0.5f to 0.5f, 0.27f to 0.73f, 0.73f to 0.73f)
            else -> listOf(0.29f to 0.26f, 0.71f to 0.26f, 0.29f to 0.5f, 0.71f to 0.5f, 0.29f to 0.74f, 0.71f to 0.74f)
        }
        positions.forEach { (fx, fy) ->
            val o = p(fx, fy)
            drawCircle(Color(0x22000000), radius = pip + 0.8f, center = Offset(o.x + 0.6f, o.y + 0.9f))
            drawCircle(pipColor, radius = pip, center = o)
            drawCircle(Color(0x55FFFFFF), radius = pip * 0.34f, center = Offset(o.x - pip * 0.26f, o.y - pip * 0.28f))
        }
    }
}

/**
 * 常驻骰子面板：固定在棋盘区域底部绘制（不受镜头缩放/跟随影响），
 * 聚焦查看某位玩家时也能清楚看到骰子翻滚与点数。
 */
@Composable
fun DiceHud(diceState: State<DiceView>, hasRolled: Boolean, myTurn: Boolean, modifier: Modifier = Modifier) {
    val dice = diceState.value
    val rolling = dice.rolling
    val single = dice.d2 <= 0
    val sum = if (single) dice.d1 else dice.d1 + dice.d2
    // 单骰不设双数：只有双骰两颗点数相同才高亮「双数」
    val isDouble = !single && dice.d1 == dice.d2
    val sumColor = if (!rolling && hasRolled && isDouble) C.GoldBright else C.Text
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xE60B1428))
            .border(1.2.dp, if (rolling) C.GoldBright else Color(0x66F5C45F), RoundedCornerShape(20.dp))
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(if (rolling) "骰子滚动中" else "骰子点数", color = C.GoldBright, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(1.dp))
            when {
                rolling -> Text("…", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Black)
                hasRolled -> Text(
                    if (single) "${dice.d1} 点" else "${dice.d1} + ${dice.d2} = $sum",
                    color = sumColor, fontSize = 15.sp, fontWeight = FontWeight.Black
                )
                else -> Text(if (myTurn) "轮到你掷骰" else "等待投掷", color = C.Muted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(8.dp))
        Canvas(Modifier.size(width = 86.dp, height = 40.dp)) {
            val t = if (dice.rolling) dice.progress.coerceIn(0f, 1f) else 1f
            val u = size.height / 46f
            val frame = (t * 46f).toInt()
            val v1 = if (dice.rolling && t < 0.94f) hashPip(dice.seed, frame * 2) else dice.d1
            val v2 = if (dice.rolling && t < 0.94f) hashPip(dice.seed xor 0x5F3759DF, frame * 2 + 1) else dice.d2
            val lift = if (dice.rolling) abs(sin(t * PI * 3).toFloat()) * (1f - t) * 8f + sin(t * PI).toFloat() * 5f else 0f
            val spin = if (dice.rolling) (1f - t) * (1f - t) * 720f else 0f
            val tilt = if (dice.rolling) sin(t * 46f).toFloat() * 16f * (1f - t) else 0f
            val settle = if (dice.rolling) 1f + sin(t * PI * 4).toFloat() * 0.06f * (1f - t) else 1f
            withTransform({ scale(u, u, pivot = Offset.Zero) }) {
                val ds = 30f
                val cy = 23f - lift
                if (single) {
                    withTransform({
                        translate(43f, cy)
                        rotate(spin + tilt, pivot = Offset.Zero)
                        scale(settle, settle, pivot = Offset.Zero)
                        rotate(-tilt * 0.4f, pivot = Offset.Zero)
                    }) { drawDie(Offset.Zero, ds * 1.25f, v1, 0f) }
                } else {
                    withTransform({
                        translate(24f, cy)
                        rotate(spin + tilt, pivot = Offset.Zero)
                        scale(settle, settle, pivot = Offset.Zero)
                        rotate(-tilt * 0.4f, pivot = Offset.Zero)
                    }) { drawDie(Offset.Zero, ds, v1, 0f) }
                    withTransform({
                        translate(62f, cy)
                        rotate(-(spin * 0.86f) - tilt, pivot = Offset.Zero)
                        scale(settle, settle, pivot = Offset.Zero)
                        rotate(tilt * 0.4f, pivot = Offset.Zero)
                    }) { drawDie(Offset.Zero, ds, v2, 0f) }
                }
            }
        }
    }
}
