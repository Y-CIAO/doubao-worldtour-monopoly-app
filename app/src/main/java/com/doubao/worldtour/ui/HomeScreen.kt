package com.doubao.worldtour.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.doubao.worldtour.MainViewModel
import com.doubao.worldtour.audio.Sfx
import com.doubao.worldtour.Screen
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.tileGrid
import kotlin.math.min

@Composable
fun HomeScreen(vm: MainViewModel, sfx: Sfx) {
    var showRules by remember { mutableStateOf(false) }
    var showSound by remember { mutableStateOf(false) }
    var soundTick by remember { mutableIntStateOf(0) }
    val soundOn = remember(soundTick) { sfx.enabled }
    AppBackground {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 10.dp)) {
            val wide = maxWidth >= 840.dp
            if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1.15f).padding(start = 12.dp)) {
                        HeroText()
                        Spacer(Modifier.height(18.dp))
                        HeroBoardArt(Modifier.size(300.dp))
                    }
                    Column(Modifier.weight(0.85f).widthIn(max = 430.dp), verticalArrangement = Arrangement.Center) {
                        HomeMenu(vm, onRules = { showRules = true })
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(6.dp))
                    HeroText(compact = true)
                    Spacer(Modifier.height(8.dp))
                    HeroBoardArt(Modifier.size(215.dp))
                    Spacer(Modifier.height(12.dp))
                    HomeMenu(vm, onRules = { showRules = true }, modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp))
                }
            }
            // 首页右上角音效设置入口
            RoundIconButton(
                icon = if (soundOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                onClick = { showSound = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp),
                size = 40.dp, tint = if (soundOn) C.Good else C.Faint, bg = C.Panel, contentDescription = "音效设置"
            )
        }
    }
    if (showRules) RulesDialog(onClose = { showRules = false })
    if (showSound) {
        SoundSettingsDialog(
            sfx = sfx,
            onChanged = { soundTick++ },
            onDismiss = { showSound = false; soundTick++ }
        )
    }
}

@Composable
private fun HeroText(compact: Boolean = false) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(if (compact) 34.dp else 40.dp).clip(CircleShape).background(C.Gold),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Public, null, tint = Color(0xFF16203A), modifier = Modifier.size(if (compact) 21.dp else 25.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text("WORLD TOUR MONOPOLY", color = C.Gold, fontSize = if (compact) 11.sp else 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
        }
        Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
        Text(
            "环游大富翁",
            color = C.Text,
            fontSize = if (compact) 42.sp else 58.sp,
            fontWeight = FontWeight.Black,
            lineHeight = if (compact) 46.sp else 64.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "一张更大的世界地图，10 个人也能一起玩。",
            color = C.Muted,
            fontSize = if (compact) 14.sp else 17.sp,
            lineHeight = 22.sp
        )
        Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("${remember { MapRegistry.all() }.size} 张地图可选", C.Chip, C.GoldBright, 12.sp, icon = Icons.Rounded.Map)
            Pill("最多 12 人", C.Chip, C.GoldBright, 12.sp, icon = Icons.Rounded.Groups)
        }
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("局域网联机", C.Chip, C.Good, 12.sp, icon = Icons.Rounded.Wifi)
            Pill("原生 3D 棋盘", C.Chip, C.Info, 12.sp, icon = Icons.Rounded.Casino)
        }
    }
}

@Composable
private fun HeroBoardArt(modifier: Modifier = Modifier) {
    val map = remember { MapRegistry.byId(MapRegistry.DEFAULT_MAP_ID) }
    Canvas(modifier) {
        val s = min(size.width, size.height)
        val board = s * 0.78f
        val left = (size.width - board) / 2f
        val top = (size.height - board) / 2f + 4f
        rotate(-11f, pivot = Offset(size.width / 2f, size.height / 2f)) {
            drawRoundRect(Color(0x66000000), topLeft = Offset(left + 8f, top + 12f), size = Size(board, board), cornerRadius = CornerRadius(28f))
            drawRoundRect(Color(0xFF0D1934), topLeft = Offset(left, top), size = Size(board, board), cornerRadius = CornerRadius(28f))
            drawRoundRect(C.Gold, topLeft = Offset(left, top), size = Size(board, board), cornerRadius = CornerRadius(28f), style = Stroke(width = 3f))
            val inner = 16f
            val gridSize = board - inner * 2
            val cell = gridSize / map.cols
            val accentByGroup = map.groups.associate { it.id to Color(it.colorArgb) }
            for (t in map.tiles) {
                val g = tileGrid(t.index, map.cols, map.rows)
                val x = left + inner + g[0] * cell
                val y = top + inner + g[1] * cell
                val color = when (t.type) {
                    "property" -> accentByGroup[t.groupId] ?: C.Muted
                    "chance" -> Color(0xFF2CA1AE)
                    "destiny" -> Color(0xFF8B68D6)
                    "tax" -> Color(0xFFB45864)
                    "start" -> C.GoldBright
                    "jail" -> Color(0xFF4A608E)
                    "parking" -> Color(0xFF36A28B)
                    "gotojail" -> Color(0xFFB04A5C)
                    else -> C.Muted
                }
                val gap = 1.6f
                drawRoundRect(Color(0xFFF5EFE3), topLeft = Offset(x + gap, y + gap), size = Size(cell - gap * 2, cell - gap * 2), cornerRadius = CornerRadius(3.5f))
                if (t.type == "property") {
                    drawRoundRect(color, topLeft = Offset(x + gap + 1f, y + gap + 1f), size = Size(cell - gap * 2 - 2f, (cell - gap * 2) * 0.46f), cornerRadius = CornerRadius(2.5f))
                } else {
                    drawRoundRect(color.copy(alpha = 0.82f), topLeft = Offset(x + gap + 1.5f, y + gap + 1.5f), size = Size(cell - gap * 2 - 3f, cell - gap * 2 - 3f), cornerRadius = CornerRadius(2.5f))
                }
            }
            // 中央球体
            val cc = Offset(left + board / 2f, top + board / 2f)
            val cr = gridSize * 0.26f
            drawCircle(Color(0xFF12284E), radius = cr * 1.55f, center = cc, style = Stroke(width = 2f))
            drawCircle(Color(0x55F5C45F), radius = cr * 1.22f, center = cc, style = Stroke(width = 1.6f))
            drawCircle(Color(0xFF1B4E82), radius = cr, center = cc)
            drawCircle(Color(0xFF2B75B3), radius = cr * 0.82f, center = Offset(cc.x - cr * 0.14f, cc.y - cr * 0.16f))
            drawCircle(Color(0xFF35AD91), radius = cr * 0.32f, center = Offset(cc.x - cr * 0.18f, cc.y - cr * 0.22f))
            drawCircle(Color(0xFF35AD91), radius = cr * 0.24f, center = Offset(cc.x + cr * 0.28f, cc.y + cr * 0.12f))
            drawCircle(Color(0xFF35AD91), radius = cr * 0.19f, center = Offset(cc.x - cr * 0.28f, cc.y + cr * 0.34f))
            drawCircle(C.Gold, radius = cr, center = cc, style = Stroke(width = 2.4f))
        }
        // 两颗装饰骰子
        drawMiniDie(Offset(size.width * 0.78f, size.height * 0.84f), s * 0.16f, 5, 12f)
        drawMiniDie(Offset(size.width * 0.9f, size.height * 0.73f), s * 0.125f, 3, -14f)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMiniDie(center: Offset, size: Float, value: Int, rotation: Float) {
    rotate(rotation, pivot = center) {
        val h = size / 2f
        val tl = Offset(center.x - h, center.y - h)
        drawRoundRect(Color(0x55000000), topLeft = Offset(tl.x + 4f, tl.y + 6f), size = Size(size, size), cornerRadius = CornerRadius(size * 0.24f))
        drawRoundRect(Color(0xFFB8A986), topLeft = Offset(tl.x + 2.5f, tl.y + 3.5f), size = Size(size, size), cornerRadius = CornerRadius(size * 0.22f))
        drawRoundRect(Color(0xFFF8F2E6), topLeft = tl, size = Size(size, size), cornerRadius = CornerRadius(size * 0.22f))
        val pip = size * 0.085f
        val color = Color(0xFF1B2233)
        fun p(fx: Float, fy: Float) = Offset(tl.x + size * fx, tl.y + size * fy)
        val pts = when (value) {
            5 -> listOf(p(0.28f, 0.28f), p(0.72f, 0.28f), p(0.5f, 0.5f), p(0.28f, 0.72f), p(0.72f, 0.72f))
            3 -> listOf(p(0.27f, 0.27f), p(0.5f, 0.5f), p(0.73f, 0.73f))
            else -> listOf(p(0.5f, 0.5f))
        }
        pts.forEach { drawCircle(color, radius = pip, center = it) }
    }
}

@Composable
private fun HomeMenu(vm: MainViewModel, onRules: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MenuCard(
            title = "单人试玩",
            subtitle = "和 1–11 个电脑对手同局 · 内置查 BUG 工具",
            icon = Icons.Rounded.PlayArrow,
            accent = C.Gold,
            primary = true
        ) { vm.navigate(Screen.SoloSetup) }
        MenuCard(
            title = "局域网联机",
            subtitle = "同一 Wi-Fi 自动发现房间 · 最多 12 人",
            icon = Icons.Rounded.Wifi,
            accent = C.Good,
            primary = false
        ) { vm.navigate(Screen.LanMenu) }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onRules() }.padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Rounded.Info, null, tint = C.Muted, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("玩法说明 · 1 分钟上手", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            "同一 Wi-Fi 下无需服务器，房主设备就是房间。后续新地图会通过地图接口自动出现在选图列表。",
            color = C.Faint, fontSize = 11.sp, lineHeight = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
        )
    }
}

@Composable
private fun MenuCard(
    title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color, primary: Boolean, onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(if (primary) C.Gold else C.Panel)
            .border(1.dp, if (primary) C.GoldBright else C.BorderStrong, RoundedCornerShape(22.dp))
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(15.dp))
                .background(if (primary) Color(0xFF1B2338) else Color(0xFF1B2949)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = if (primary) C.GoldBright else accent, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (primary) Color(0xFF151B2D) else C.Text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = if (primary) Color(0xFF4D442C) else C.Muted, fontSize = 12.5.sp, lineHeight = 17.sp)
        }
        Icon(Icons.Rounded.PlayArrow, null, tint = if (primary) Color(0xFF151B2D) else C.Muted, modifier = Modifier.size(24.dp))
    }
}

@Composable
fun RulesDialog(onClose: () -> Unit) {
    WtmDialog(onDismissRequest = onClose, maxWidth = 560.dp) {
        run {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("玩法规则 · 1 分钟上手", color = C.Text, fontSize = 21.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                RoundIconButton(Icons.Rounded.Close, onClick = onClose, size = 36.dp)
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().heightIn(max = 470.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RuleItem("目标", "成为最后一位没有破产的旅行者；达到回合上限时按总资产（现金 + 地产 + 建筑）排名。")
                RuleItem("开局定顺序", "默认开启：点「开始游戏」后先定出手顺序，每位真人自己点一次骰子（电脑自动摇），双骰比点数和、单骰模式 1 颗，点数大者先手；点数相同的人进入加赛，直到分出先后；全部摇完后由房主点「开始对局」再正式开打。这一摇不移动、不触发双数再掷；可在设置里关闭改为按入座顺序开局。")
                RuleItem("移动", "轮到你时点「掷骰子」。经过或停在起点领取起点工资（默认 ¥3000，可在设置里调）；停在起点再奖 ¥1000。双骰：掷出双数可再掷一次；「连续三次双数入狱」开启时，连续三次双数会被送进监狱。单骰（1 颗，走 1–6 步）：不设双数，掷出任何点数都只走对应步数，不再掷、不能靠双数越狱。")
                RuleItem("买地与过路费", "停在无主城市可按标价买下。别人停在你的城市要付过路费；集齐同一地区的全部城市，该地区过路费 ×2。")
                RuleItem("产权证", "点棋盘上任意城市（或点上方玩家头像）都能打开产权证：上面写着这张图的 0–5 级过路费表、房主、当前建筑和每级造价，其他玩家的地产也能随时查看。")
                RuleItem("建楼（自由建房）", "默认规则：掷骰前可在自己的任意城市加盖建筑，每次点一次升 1 级、扣 1 级造价；地图满级固定 5 级（1–4 级小楼，5 级地标酒店）。开局前可在「单次连建上限」里设每次建房机会最多连建几级（1–5 级，默认 5 级不限）：同一回合对同一座城最多连建这么多级，下回合重置。每级都会提高过路费；拆楼返造价 50%，卖地给银行按地价原价回收。")
                RuleItem("落地建房（可选规则）", "开局前在「规则模式」里可切换：选「落地建房」后，买下那一跳不算（买下后不能立刻建）；之后再次落到自己的城市时，会自动弹出「落地建房」窗口，可连续点「建楼」为这一格加层（每次建房机会最多连建「单次连建上限」级，默认 5 级不限；达到上限或现金不足时按钮置灰，下次落到再建），点「完成」结束回合（掷出双数奖励保留，完成后继续再掷）。掷骰前不能建楼；拆楼、卖地、拍卖、求购仍在掷骰前操作；求购 / 拍卖到手的地产到手当刻不算，之后第一次落到即可建；没有第 2 回合限制。")
                RuleItem("标准大富翁（可选规则）", "开局前在「规则模式」里选「标准大富翁」，每张地图都会按自己的地价、基础过路费、每级造价套用标准规则：必须集齐同色地区全部城市才能建房；同地区均衡建造 / 均衡拆除（楼层差不超过 1）；过路费倍率 空地 1×、1–4 级小楼 5/15/45/80×、地标酒店 100×，空地集齐同区再 ×2；免费停车不设奖池、起点停留无额外奖励；双数再掷、连续三次双数入狱（单骰模式无此机制）；现金不足时仍需手动拆楼 / 卖地 / 拍卖或申请破产。")
                RuleItem("机会与命运", "停在机会 / 命运格会弹出牌堆：轮到你时亲手点击牌堆抽一张，洗牌后翻面亮牌，再点「确认并继续」才会结算卡牌效果；电脑或别的玩家由系统自动抽取并短暂展示。每次抽牌后剩余牌堆都会重新打乱，抽完一轮再整副重洗。机会、命运各 14 张，含按楼收付、向最富者抽成、护身符（免一次过路费）、双倍工资券（下次经过起点工资 ×2）、再掷一次、与最富对手互换位置等新效果。")
                RuleItem("监狱", "在监狱可用免罪卡、缴保释金（默认 ¥1500）；双骰模式可掷出双数提前越狱，第 3 次仍未掷出双数会强制保释并移动；单骰模式没有双数，服刑满 3 次后强制保释并前进。")
                RuleItem("资金不足（欠债筹钱）", "现金不够时不会自动替你卖：进入 60 秒筹钱阶段，由你亲手选拆哪栋楼（退造价 50%）、卖哪块地（按地价原价卖给银行，有楼须先拆），也可以「拍卖」（起拍价自定、其他玩家竞价）或「售玩家」（自定要价卖给指定玩家，对方同意后成交）。拍卖出价和等待买家回应期间倒计时暂停；成交款够还债立刻结清继续回合，不够就继续筹钱。也可点「自动变现」由系统处理或直接「申请破产」，60 秒未处理自动变现，卖光仍不够自动破产。")
                RuleItem("拍卖 · 求购 · 主动破产", "在「我的城市」或产权证里可点「拍卖」：起拍价自己定，其他玩家轮流出价，价高者得（拍卖前先自动拆完房屋并返 50% 造价，成交为净地）；无人出价则流拍归原主。点别人的城市或水电站可「申请购买」，出价自己填，对方 60 秒内同意即先拆楼返款再过户，拒绝或超时则不变；自己也可在「我的城市」点「售玩家」按自定价格把地产卖给指定玩家（对方同意后成交）。停在无主地但现金不足时可不急着放弃：点「拆楼凑钱」先拆楼 / 卖地 / 售玩家凑够再买。任何时候都能在「我的城市」底部「申请破产」（两步确认防误触），破产后地产全部释放。")
                RuleItem("水电站（昭通之旅）", "大富翁 · 昭通之旅含 3 座水电站：白鹤滩（#17）、溪洛渡（#20）、向家坝（#37），分置三处互不相邻；统一售价 ¥2600，过路费由付款方投骰决定（每点 ¥150，双骰 2–12 点 → ¥300–¥1800，单骰 1–6 点），持 1 / 2 / 3 座分别 ×1 / ×1.25 / ×1.5；可在规则设置里关闭水电站，或改为「直接用刚才的移动点数」。")
                RuleItem("棋盘视角", "默认镜头聚焦当前行动玩家并放大；点棋盘右上角「全览」可一键缩小看整张地图，再点「聚焦」回到玩家，双击棋盘也能切换。双指捏合缩放、单指拖动平移。")
                RuleItem("联机", "同一 Wi-Fi 下，房主创建房间后，其他人打开「局域网联机」自动发现并加入；大厅里可切换地图。掉线玩家的回合由电脑托管，重连后恢复。")
                RuleItem("对局设置（开局前可调）", "单人试玩与联机大厅都能调：地图（世界 / 中国 / 云南小环线 / 昭通之旅）、初始资金（任意金额）、回合上限（任意回合或不限）、电脑思考节奏、规则模式（环游规则 / 落地建房 / 标准大富翁）、开局摇骰定顺序（默认开启，真人自己摇）、单次连建上限（每跳/每回合最多连建 1–5 级，默认 5 级不限；地图满级固定 5 级）、起点工资、保释金、集齐同地区过路费是否 ×2、连续三次双数是否入狱、骰子数量（双骰 / 单骰）、水电站过路费点数方式、水电站是否启用。")
                RuleItem("测试工具", "只在单人试玩里出现：可给自己加款、固定下一次骰子点数和，方便逐项检查购买、建楼、卡牌、破产等流程。")
            }
            Spacer(Modifier.height(14.dp))
            GoldButton("知道了", onClick = onClose, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun RuleItem(title: String, body: String) {
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(C.Gold))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = C.GoldBright, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(body, color = C.Muted, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}