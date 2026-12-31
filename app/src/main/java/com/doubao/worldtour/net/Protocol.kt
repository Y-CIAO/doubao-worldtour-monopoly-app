package com.doubao.worldtour.net

import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameEvent
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.Player
import com.google.gson.Gson
import com.google.gson.GsonBuilder

val NetGson: Gson = GsonBuilder().disableHtmlEscaping().create()

/** 局域网 TCP 文本协议：一行一条 JSON。 */
data class NetMessage(
    val type: String,
    val token: String? = null,
    val name: String? = null,
    val state: GameState? = null,
    val events: List<GameEvent>? = null,
    val action: GameAction? = null,
    /** 客户端 hello 携带：玩家选择的棋子颜色下标（0–11）。 */
    val color: Int? = null,
    val error: String? = null,
    val you: Player? = null,
    val host: String? = null,
    val port: Int? = null,
    val roomCode: String? = null,
    val addresses: List<String>? = null,
    /** 客户端心跳 status 携带：客户端已应用到的状态序号，服务端据此补发漏掉的批次（重放事件动画）。 */
    val lastSeq: Int? = null
)

const val DISCOVERY_MAGIC = "WTM_DISCOVER_V1"
const val ROOM_ADV_MAGIC = "WTM_ROOM_V1"
const val PROTOCOL_VERSION = 1

/** UDP 局域网房间广播（用于自动发现，不需要玩家手动输入 IP）。 */
data class RoomAdvertise(
    val magic: String = ROOM_ADV_MAGIC,
    val code: String = "",
    val roomName: String = "",
    val hostName: String = "",
    val players: Int = 0,
    val maxPlayers: Int = 0,
    val mapName: String = "",
    val started: Boolean = false,
    val port: Int = 0
)

data class DiscoveredRoom(
    val host: String,
    val port: Int,
    val code: String,
    val roomName: String,
    val hostName: String,
    val players: Int,
    val maxPlayers: Int,
    val mapName: String,
    val started: Boolean
)

interface LanServerListener {
    /** events 为 null 或空表示状态同步（大厅/重连）；非空表示需要播放动画的批次。 */
    fun onState(state: GameState, events: List<GameEvent>?)
    fun onError(message: String)
    fun onClosed(reason: String)
}

interface LanClientListener {
    fun onWelcome(state: GameState, you: Player, host: String, port: Int)
    fun onBatch(state: GameState, events: List<GameEvent>)
    fun onSync(state: GameState)
    fun onError(message: String)
    fun onDisconnected(reason: String)
}