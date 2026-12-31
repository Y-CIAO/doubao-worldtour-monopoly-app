package com.doubao.worldtour.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.doubao.worldtour.JoinTarget
import com.doubao.worldtour.MainViewModel
import com.doubao.worldtour.Screen
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.MAX_PLAYERS
import com.doubao.worldtour.game.Player
import com.doubao.worldtour.net.DiscoveredRoom

@Composable
fun LanMenuScreen(vm: MainViewModel) {
    var name by remember { mutableStateOf(vm.playerName) }
    var ip by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.scanRooms() }

    AppBackground {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(8.dp))
            TopBar(
                title = "局域网联机",
                subtitle = "同一 Wi-Fi 即可联机 · 无需外网服务器",
                onBack = { vm.backToHome() },
                trailing = {
                    RoundIconButton(Icons.Rounded.Refresh, onClick = { vm.scanRooms() }, contentDescription = "刷新房间", size = 40.dp)
                }
            )
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                WtmTextField(name, { name = it }, label = "你的昵称（创建 / 加入房间都用它）", placeholder = "旅行者", modifier = Modifier.fillMaxWidth(), maxLength = 10)

                // 棋子颜色（联机同样可自定义；进房间后还能再改，实时同步给所有人）
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    SectionTitle("棋子颜色", trailing = "创建 / 加入时带进房间")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(vm.playerColor, false, size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("挑一个你喜欢的颜色，房间里所有人都会看到同一个棋子颜色；房间内也可以继续更换。", color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    ColorPicker(
                        selected = vm.playerColor,
                        onSelect = { idx ->
                            vm.playerColor = idx
                            vm.saveProfile(name.trim().ifBlank { vm.playerName }, idx)
                        }
                    )
                }

                // 创建房间
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF16304F)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Wifi, null, tint = C.Good, modifier = Modifier.size(25.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("创建房间（我来当房主）", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Text("房间设在这台设备上，朋友加入后在大厅一起开局", color = C.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    GoldButton(
                        text = "创建房间",
                        icon = Icons.Rounded.Add,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val n = name.trim()
                            if (n.isBlank()) { vm.showToast("先填一个昵称", "bad"); return@GoldButton }
                            vm.saveProfile(n, vm.playerColor)
                            vm.createRoom(n, GameSettings(mapId = MapRegistry.DEFAULT_MAP_ID, startCash = 25000, maxRounds = 30, aiSpeed = "normal"))
                        }
                    )
                }

                // 附近的房间
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("附近的房间", trailing = if (vm.scanning) "正在搜索…" else "共 ${vm.discovered.size} 个")
                }
                if (vm.scanning && vm.discovered.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().glass(radius = 18.dp).padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = C.Gold, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("正在搜索同一 Wi-Fi 下的房间…", color = C.Muted, fontSize = 13.sp)
                    }
                } else if (vm.discovered.isEmpty()) {
                    Column(Modifier.fillMaxWidth().glass(radius = 18.dp).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Wifi, null, tint = C.Faint, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("还没有发现房间", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text("确认所有人在同一个 Wi-Fi 下；让房主先点「创建房间」，再点右上角刷新。自动发现失败时可以用下方手动地址连接。", color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                } else {
                    vm.discovered.forEach { room ->
                        RoomCard(room, vm.joining) {
                            val n = name.trim()
                            if (n.isBlank()) { vm.showToast("先填一个昵称", "bad"); return@RoomCard }
                            vm.saveProfile(n, vm.playerColor)
                            vm.joinRoom(JoinTarget(room.host, room.port, room.code, n))
                        }
                    }
                }

                // 手动连接
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    SectionTitle("手动连接", trailing = "自动发现失败时使用")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WtmTextField(ip, { ip = it }, label = "房主 IP 地址", placeholder = "192.168.1.20", modifier = Modifier.weight(1f), maxLength = 40)
                        Spacer(Modifier.width(8.dp))
                        WtmTextField(port, { port = it.filter { ch -> ch.isDigit() } }, label = "端口", placeholder = "45873", modifier = Modifier.width(96.dp), keyboardType = KeyboardType.Number, maxLength = 5)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("房主进入大厅后，顶部会显示形如 192.168.x.x:45873 的房间地址，照填即可。", color = C.Faint, fontSize = 11.sp, lineHeight = 15.sp)
                    Spacer(Modifier.height(10.dp))
                    GlassButton(
                        text = "连接房主",
                        icon = Icons.Rounded.Wifi,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !vm.joining,
                        tint = C.GoldBright,
                        onClick = {
                        val n = name.trim()
                        val p = port.toIntOrNull()
                        if (n.isBlank()) { vm.showToast("先填一个昵称", "bad"); return@GlassButton }
                        if (ip.isBlank()) { vm.showToast("请填写房主 IP 地址", "bad"); return@GlassButton }
                        if (p == null || p !in 1..65535) { vm.showToast("端口号不正确，应为 1–65535", "bad"); return@GlassButton }
                        vm.saveProfile(n, vm.playerColor)
                        vm.joinRoom(JoinTarget(ip.trim(), p, "", n))
                    }
                    )
                }
                InfoNote("联机由房主设备统一裁决，其他人实时同步。对局中掉线的玩家会由电脑自动托管，同一个昵称 / 设备重新加入即可接管原来的座位。")
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (vm.joining) {
        WtmDialog(onDismissRequest = {}, maxWidth = 300.dp) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = C.Gold, strokeWidth = 3.dp, modifier = Modifier.size(42.dp))
                Spacer(Modifier.height(16.dp))
                Text("正在连接房主…", color = C.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("确认手机和房主连接同一个 Wi-Fi，通常 1 秒内完成", color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun RoomCard(room: DiscoveredRoom, joining: Boolean, onJoin: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass(radius = 18.dp, color = C.Panel2).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(if (room.started) C.Panel3 else Color(0xFF14323F)),
            contentAlignment = Alignment.Center
        ) {
            Text(room.code.ifBlank { "房" }, color = if (room.started) C.Muted else C.Good, fontSize = 13.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(room.roomName, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text("房主 ${room.hostName} · ${room.mapName}", color = C.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text("${room.players}/${room.maxPlayers} 人 · 房间号 ${room.code} · ${room.host}:${room.port}", color = C.Faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (room.started) {
            GlassButton("已开局", onClick = {}, enabled = false, height = 38.dp, fontSize = 12.sp)
        } else {
            GoldButton("加入", onClick = onJoin, enabled = !joining, height = 38.dp, fontSize = 13.sp)
        }
    }
}

@Composable
fun LobbyScreen(vm: MainViewModel) {
    val state = vm.state
    val room = vm.roomInfo
    if (state == null) {
        AppBackground {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = C.Gold, strokeWidth = 3.dp, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("正在进入房间…", color = C.Muted, fontSize = 14.sp)
                }
            }
        }
        return
    }
    val host = vm.isHost
    val context = LocalContext.current
    val players = state.players
    val settings = state.settings
    val map = MapRegistry.byId(state.mapId)
    val me = players.firstOrNull { it.id == vm.myId }

    AppBackground {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(8.dp))
            TopBar(
                title = if (host) "房间大厅" else "等待开局",
                subtitle = "房间号 ${state.roomCode} · 你叫 ${me?.name ?: vm.playerName}",
                onBack = { vm.leaveLobby() },
                trailing = { Pill("${players.size}/$MAX_PLAYERS 人", C.Chip, C.GoldBright, 13.sp, icon = Icons.Rounded.Casino) }
            )
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 房间地址
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    if (host) {
                        SectionTitle("房间地址", trailing = "同一 Wi-Fi 自动发现，或手输地址")
                        Spacer(Modifier.height(8.dp))
                        if (room == null || room.addresses.isEmpty()) {
                            Text("正在获取本机地址…", color = C.Muted, fontSize = 13.sp)
                        } else {
                            val addr = "${room.addresses.first()}:${room.port}"
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xFF0D1830)).padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(addr, color = C.GoldBright, fontSize = 18.sp, fontWeight = FontWeight.Black)
                                    if (room.addresses.size > 1) {
                                        Text("备用：" + room.addresses.drop(1).joinToString(" / ") + ":${room.port}", color = C.Faint, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                RoundIconButton(Icons.Rounded.ContentCopy, onClick = {
                                    copyText(context, addr)
                                    vm.showToast("已复制房间地址 $addr", "good")
                                }, size = 34.dp, contentDescription = "复制地址")
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("朋友打开「局域网联机」会在「附近的房间」看到这个房间，点加入即可；也可以让他们填上面的 IP 和端口。房间号：${state.roomCode}", color = C.Muted, fontSize = 11.5.sp, lineHeight = 16.sp)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF14323F)),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Rounded.Check, null, tint = C.Good, modifier = Modifier.size(22.dp)) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("已连接房主 ${room?.host ?: ""}", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text("房间号 ${state.roomCode} · 地图：${map.name}", color = C.Muted, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("房主开始游戏后会自动进入棋盘，请稍等片刻。", color = C.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }

                // 玩家席位
                SectionTitle("玩家席位", trailing = "最多 $MAX_PLAYERS 人 · 蓝色标签是你")
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cols = if (maxWidth >= 720.dp) 3 else 2
                    val slots = ((players.size + cols - 1) / cols) * cols
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (rowStart in 0 until slots step cols) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (c in 0 until cols) {
                                    val idx = rowStart + c
                                    val p = players.getOrNull(idx)
                                    Box(Modifier.weight(1f)) {
                                        if (p != null) {
                                            PlayerSlotCard(
                                                p = p,
                                                isMe = p.id == vm.myId,
                                                canRemove = host && p.isAI,
                                                onRemove = { vm.submitAction(GameAction("removeAI", targetId = p.id)) }
                                            )
                                        } else {
                                            EmptySlot()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 我的棋子颜色（房间内随时可改，同步给房间内所有人）
                if (me != null) {
                    Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                        SectionTitle("我的棋子颜色", trailing = "选中即同步给房间内所有人")
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(me.colorIndex, me.isAI, size = 34.dp, dim = !me.connected)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(me.name, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                Text("其他玩家已用的颜色会变暗，不能重复选择", color = C.Faint, fontSize = 11.sp, lineHeight = 15.sp)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        ColorPicker(
                            selected = me.colorIndex,
                            onSelect = { idx ->
                                if (idx != me.colorIndex) vm.submitAction(GameAction("setColor", playerId = vm.myId, value = idx))
                            },
                            usedByOthers = players.filter { it.id != me.id }.map { it.colorIndex }.toSet()
                        )
                    }
                }

                // 设置
                Column(Modifier.fillMaxWidth().glass(radius = 20.dp).padding(14.dp)) {
                    SectionTitle("房间规则", trailing = if (host) "房主可修改，实时同步" else "由房主设置")
                    Spacer(Modifier.height(10.dp))
                    Text("地图", color = C.Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    val maps = remember { MapRegistry.all() }
                    if (host && maps.size > 1) {
                        ChipRow(maps.map { it.name }, maps.indexOfFirst { it.id == settings.mapId }, { idx ->
                            val m = maps[idx]
                            vm.submitAction(GameAction("updateSettings", settings = settings.copy(
                                mapId = m.id,
                                startCash = m.defaultStartCash,
                                maxRounds = m.defaultMaxRounds,
                                startSalary = 0,
                                bailCost = 0
                            )))
                        })
                    } else {
                        Pill("${map.name} · ${map.tileCount} 格", C.Chip, C.GoldBright, 12.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    RuleSettingsSection(
                        settings = settings, editable = host,
                        onChange = { ns -> vm.submitAction(GameAction("updateSettings", settings = ns)) }
                    )
                }

                InfoNote("同一 Wi-Fi 下，所有人看到的是同一局游戏：房主设备负责计算和广播，其他人的每次操作都会立刻同步。人齐后由房主点「开始游戏」。")

                LaunchedEffect(me?.colorIndex) {
                    val c = me?.colorIndex
                    if (c != null && c != vm.playerColor) vm.saveProfile(vm.playerName, c)
                }

                if (!host) {
                    Row(
                        Modifier.fillMaxWidth().glass(radius = 18.dp).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = C.Gold, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("等待房主开始游戏…", color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            if (host) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton(
                        text = "添加电脑",
                        icon = Icons.Rounded.Casino,
                        modifier = Modifier.weight(1f),
                        enabled = players.size < MAX_PLAYERS,
                        tint = C.GoldBright,
                        onClick = { vm.submitAction(GameAction("addAI")) }
                    )
                    GlassButton(
                        text = "补到 10 人",
                        icon = Icons.Rounded.Add,
                        modifier = Modifier.weight(1f),
                        enabled = players.size < 10,
                        tint = C.Good,
                        onClick = {
                        repeat((10 - players.size).coerceAtLeast(0)) { vm.submitAction(GameAction("addAI")) }
                    }
                    )
                }
                Spacer(Modifier.height(8.dp))
                GoldButton(
                    text = if (players.size < 2) "至少 2 人才能开局" else "开始游戏 · ${players.size} 人",
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = players.size in 2..MAX_PLAYERS,
                    onClick = { vm.submitAction(GameAction("start")) }
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun PlayerSlotCard(p: Player, isMe: Boolean, canRemove: Boolean, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(68.dp)
            .glass(radius = 16.dp, color = if (isMe) Color(0xE6142447) else C.Panel2, borderColor = if (isMe) C.Info else C.Border)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Avatar(p.colorIndex, p.isAI, size = 36.dp, dim = !p.connected)
            if (p.connected) {
                Box(Modifier.align(Alignment.BottomEnd).size(11.dp).clip(CircleShape).background(C.Good).border(1.5.dp, C.Panel2, CircleShape))
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = C.Text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (p.isHost) Tag("房主", C.Gold)
                if (p.isAI) Tag("电脑", C.Muted)
                if (isMe) Tag("我", C.Info)
                if (!p.connected) Tag("离线", C.Bad)
            }
        }
        if (canRemove) {
            RoundIconButton(Icons.Rounded.Close, onClick = onRemove, size = 26.dp, bg = Color(0x33FF6B7A), tint = C.Bad, contentDescription = "移除电脑")
        }
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.18f)).padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text(text, color = color, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EmptySlot() {
    Row(
        Modifier.fillMaxWidth().height(68.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x0AFFFFFF))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(16.dp)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Text("空位", color = C.Faint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun copyText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("room-address", text))
}