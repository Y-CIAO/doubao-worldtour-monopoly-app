package com.doubao.worldtour

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.doubao.worldtour.game.Engine
import com.doubao.worldtour.game.GameAction
import com.doubao.worldtour.game.GameEvent
import com.doubao.worldtour.game.GameSettings
import com.doubao.worldtour.game.GameState
import com.doubao.worldtour.game.LocalSession
import com.doubao.worldtour.game.MapRegistry
import com.doubao.worldtour.game.Player
import com.doubao.worldtour.net.DiscoveredRoom
import com.doubao.worldtour.net.LanClient
import com.doubao.worldtour.net.LanClientListener
import com.doubao.worldtour.net.LanDiscovery
import com.doubao.worldtour.net.LanServer
import com.doubao.worldtour.net.LanServerListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.random.Random

enum class Screen { Home, SoloSetup, LanMenu, Lobby, Game }

data class RoomUi(
    val code: String,
    val host: String? = null,
    val port: Int = 0,
    val addresses: List<String> = emptyList()
)

data class UiToast(val id: Long, val text: String, val tone: String = "info")

/** 发给 GameScreen 的状态批次。events == null 表示直接同步快照，不需要回放动画。 */
data class IncomingBatch(val state: GameState, val events: List<GameEvent>?)

data class JoinTarget(val host: String, val port: Int, val code: String, val name: String)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("wtm_prefs", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    val playerToken: String = prefs.getString("token", null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString("token", it).apply()
    }

    var screen by mutableStateOf(Screen.Home)
        private set
    var state by mutableStateOf<GameState?>(null)
        private set
    var myId by mutableStateOf("")
    var isHost by mutableStateOf(false)
        private set
    var isSolo by mutableStateOf(false)
        private set
    var roomInfo by mutableStateOf<RoomUi?>(null)
        private set
    var toast by mutableStateOf<UiToast?>(null)
        private set
    var discovered by mutableStateOf<List<DiscoveredRoom>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var joining by mutableStateOf(false)
        private set
    var connectionLost by mutableStateOf<String?>(null)
        private set
    var leaving by mutableStateOf(false)
        private set

    var playerName by mutableStateOf(prefs.getString("name", "旅行者") ?: "旅行者")
    var playerColor by mutableIntStateOf(prefs.getInt("color", 0).coerceIn(0, 11))

    val batches = Channel<IncomingBatch>(Channel.UNLIMITED)

    private var soloSession: LocalSession? = null
    private var server: LanServer? = null
    private var client: LanClient? = null
    private var lastJoin: JoinTarget? = null
    private var toastSeq = 0L
    @Volatile private var welcomed = false
    /** 已交付给界面的最新权威状态序号：用于丢弃迟到的旧 sync，并让心跳 sync 在“漏收广播”时自动补齐。 */
    private var lastAppliedSeq = -1
    /** 客人端尚未确认生效的操作：超时没看到状态推进就自动重发（同一 actionId 服务端只会执行一次）。 */
    private var pendingAction: GameAction? = null
    private var pendingSeqAtSend: Int = -1
    private var pendingTries = 0
    private var pendingToken = 0

    init {
        // 启动时预热一次地图注册表
        MapRegistry.all()
    }

    // ------------------------------------------------------------- 通用 UI 事件

    fun navigate(target: Screen) {
        if (screen == Screen.Game || screen == Screen.Lobby) return
        screen = target
    }

    fun backToHome() {
        if (screen == Screen.Game) leaveGame()
        else { screen = Screen.Home; resetLocalSession() }
    }

    fun showToast(text: String, tone: String = "info") {
        val id = ++toastSeq
        toast = UiToast(id, text, tone)
    }

    fun consumeToast(id: Long) {
        if (toast?.id == id) toast = null
    }

    fun clearConnectionLost() {
        connectionLost = null
    }

    fun saveProfile(name: String, color: Int) {
        val n = name.trim().ifBlank { "旅行者" }.take(10)
        val c = color.coerceIn(0, 11)
        playerName = n
        playerColor = c
        prefs.edit().putString("name", n).putInt("color", c).apply()
    }

    // ------------------------------------------------------------- 单机

    fun startSolo(name: String, color: Int, aiCount: Int, settings: GameSettings) {
        saveProfile(name, color)
        resetLocalSession()
        leaving = false
        isSolo = true
        isHost = false
        myId = LocalSession.HUMAN_ID
        roomInfo = null
        connectionLost = null
        state = null
        screen = Screen.Game
        val cfg = settings.copy(mapId = settings.mapId, debug = true)
        soloSession = LocalSession(
            humanName = playerName, humanColor = playerColor, aiCount = aiCount, settings = cfg,
            onBatch = { st, evs -> main.post { handleSoloBatch(st, evs) } },
            onError = { msg -> main.post { if (!leaving) showToast(msg, "bad") } }
        )
    }

    private fun handleSoloBatch(st: GameState, evs: List<GameEvent>) {
        if (!isSolo || leaving) return
        if (state == null || state?.phase == "lobby") {
            drainBatches()
            state = st
            batches.trySend(IncomingBatch(st, null))
        } else {
            batches.trySend(IncomingBatch(st, evs))
        }
    }

    private fun drainBatches() {
        while (batches.tryReceive().isSuccess) { /* 清掉上一局残留的动画批次 */ }
    }

    private fun resetLocalSession() {
        drainBatches()
        soloSession?.dispose()
        soloSession = null
        client?.close()
        client = null
        server?.stop("房间已关闭")
        server = null
        isSolo = false
        isHost = false
        welcomed = false
        joining = false
        connectionLost = null
        lastAppliedSeq = -1
        pendingAction = null
        pendingToken++
    }

    // ------------------------------------------------------------- 房间号 & 联机

    private fun newRoomCode(): String {
        return Random.nextInt(1000, 10000).toString()
    }

    fun createRoom(name: String, settings: GameSettings) {
        saveProfile(name, playerColor)
        resetLocalSession()
        leaving = false
        val code = newRoomCode()
        val listener = object : LanServerListener {
            override fun onState(state: GameState, events: List<GameEvent>?) {
                main.post {
                    if (leaving || server == null) return@post
                    this@MainViewModel.state = state
                    if (state.phase == "lobby") {
                        screen = Screen.Lobby
                        roomInfo = roomInfo?.copy(code = state.roomCode)
                    } else {
                        deliverGame(IncomingBatch(state, events))
                    }
                }
            }
            override fun onError(message: String) {
                main.post { if (!leaving) showToast(message, "bad") }
            }
            override fun onClosed(reason: String) {
                main.post {
                    if (leaving) return@post
                    showToast(reason, "bad")
                    resetAndHome()
                }
            }
        }
        val srv = LanServer(
            hostToken = playerToken, hostName = playerName, roomCode = code,
            settings = settings.copy(debug = false), listener = listener,
            hostColor = playerColor
        )
        if (!srv.start()) {
            resetAndHome()
            return
        }
        server = srv
        client = null
        isHost = true
        isSolo = false
        myId = playerToken
        lastJoin = null
        state = srv.state
        roomInfo = RoomUi(code = code, host = srv.addresses.firstOrNull(), port = srv.port, addresses = srv.addresses)
        screen = Screen.Lobby
        showToast("房间已创建，同一 Wi-Fi 的朋友可自动发现或输入房间地址", "good")
    }

    fun scanRooms() {
        if (scanning) return
        scanning = true
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { LanDiscovery.scan(1800L) }
            discovered = list
            scanning = false
        }
    }

    fun joinRoom(target: JoinTarget) {
        saveProfile(target.name, playerColor)
        resetLocalSession()
        leaving = false
        connectionLost = null
        joining = true
        welcomed = false
        lastJoin = target
        val listener = object : LanClientListener {
            override fun onWelcome(state: GameState, you: Player, host: String, port: Int) {
                main.post {
                    if (leaving) return@post
                    joining = false
                    welcomed = true
                    connectionLost = null
                    myId = you.id
                    isHost = false
                    isSolo = false
                    lastAppliedSeq = state.seq
                    client?.appliedSeq = state.seq
                    this@MainViewModel.state = state
                    roomInfo = RoomUi(code = state.roomCode, host = host, port = port, addresses = listOf(host))
                    if (state.phase == "lobby") {
                        screen = Screen.Lobby
                    } else {
                        screen = Screen.Game
                        batches.trySend(IncomingBatch(state, null))
                    }
                }
            }
            override fun onBatch(state: GameState, events: List<GameEvent>) {
                main.post {
                    if (leaving) return@post
                    if (state.seq <= lastAppliedSeq) return@post
                    deliverGame(IncomingBatch(state, events))
                }
            }
            override fun onSync(state: GameState) {
                main.post {
                    if (leaving) return@post
                    // 心跳校准回包：已处理过的序号直接忽略；序号更大说明漏收了广播，用快照自动追上
                    if (state.seq <= lastAppliedSeq) return@post
                    if (state.phase == "lobby") {
                        lastAppliedSeq = state.seq
                        client?.appliedSeq = state.seq
                        this@MainViewModel.state = state
                        if (screen != Screen.Lobby) screen = Screen.Lobby
                    } else {
                        deliverGame(IncomingBatch(state, null))
                    }
                }
            }
            override fun onError(message: String) {
                main.post {
                    if (leaving) return@post
                    showToast(message, "bad")
                    pendingAction = null
                    if (!welcomed) joining = false
                }
            }
            override fun onDisconnected(reason: String) {
                main.post {
                    if (leaving) return@post
                    joining = false
                    if (welcomed && screen == Screen.Game) {
                        connectionLost = reason
                    } else if (welcomed && screen == Screen.Lobby) {
                        showToast(reason, "bad")
                        resetAndHome()
                    } else {
                        showToast(reason, "bad")
                    }
                }
            }
        }
        val c = LanClient(target.host, target.port, playerToken, playerName, listener, playerColor)
        client = c
        c.connect()
        viewModelScope.launch {
            kotlinx.coroutines.delay(9000)
            if (joining && !welcomed) {
                joining = false
                showToast("连接超时，请确认与房主在同一个 Wi-Fi 并核对房间地址", "bad")
            }
        }
    }

    fun reconnect() {
        val t = lastJoin ?: return
        connectionLost = null
        joinRoom(t)
    }

    private fun deliverGame(incoming: IncomingBatch) {
        val st = incoming.state
        if (st.seq > lastAppliedSeq) lastAppliedSeq = st.seq
        // 把“已交给界面播放”的序号告诉心跳线程：万一后面有批次丢掉，房主会按序号补发带事件的批次而不是只发快照
        client?.appliedSeq = lastAppliedSeq
        val pa = pendingAction
        if (pa != null && lastAppliedSeq > pendingSeqAtSend) pendingAction = null
        if (state == null || state?.phase == "lobby") {
            state = st
            if (screen != Screen.Game) screen = Screen.Game
            batches.trySend(IncomingBatch(st, null))
        } else {
            if (screen != Screen.Game) screen = Screen.Game
            batches.trySend(incoming)
        }
    }

    fun updateCommittedState(st: GameState) {
        state = st
    }

    // ------------------------------------------------------------- 游戏操作

    fun submitAction(action: GameAction) {
        when {
            isSolo -> soloSession?.submit(action) ?: showToast("单机对局已结束", "bad")
            isHost -> server?.submitHostAction(action) ?: showToast("房间已关闭", "bad")
            else -> {
                val c = client
                if (c == null) { showToast("尚未连接房间", "bad"); return }
                // 每次操作带唯一操作号：网络抖动时可安全重发，房主端按操作号去重，不会重复掷骰或重复购买
                val tagged = if (action.actionId == null) action.copy(actionId = UUID.randomUUID().toString()) else action
                pendingAction = tagged
                pendingSeqAtSend = lastAppliedSeq
                pendingTries = 0
                val tk = ++pendingToken
                c.sendAction(tagged)
                scheduleActionRetry(tk)
            }
        }
    }

    /** 客人端操作回执看门狗：1.5 秒内没看到房主推进状态就重发同一操作（同一操作号，不会重复执行）。 */
    private fun scheduleActionRetry(token: Int) {
        main.postDelayed({
            if (token != pendingToken) return@postDelayed
            val act = pendingAction ?: return@postDelayed
            if (isSolo || isHost || leaving || client == null) return@postDelayed
            if (lastAppliedSeq > pendingSeqAtSend) { pendingAction = null; return@postDelayed }
            if (pendingTries >= 5) {
                pendingAction = null
                showToast("操作没有送达房主，请检查两台手机是否还在同一个 Wi-Fi", "bad")
                return@postDelayed
            }
            pendingTries++
            client?.sendAction(act)
            scheduleActionRetry(token)
        }, 1500L)
    }

    fun setSoloSpeed(speed: String) {
        soloSession?.setAiSpeed(speed)
    }

    fun leaveGame() {
        leaving = true
        showToast("已离开对局", "info")
        resetAndHome()
    }

    private fun resetAndHome() {
        leaving = true
        resetLocalSession()
        state = null
        roomInfo = null
        connectionLost = null
        screen = Screen.Home
        main.postDelayed({ leaving = false }, 250)
    }

    fun leaveLobby() {
        if (screen == Screen.Game) { leaveGame(); return }
        leaving = true
        resetLocalSession()
        state = null
        roomInfo = null
        connectionLost = null
        screen = Screen.LanMenu
        main.postDelayed({ leaving = false }, 250)
    }

    fun finishGameToHome() {
        leaveGame()
    }

    override fun onCleared() {
        soloSession?.dispose()
        client?.close()
        server?.stop()
        super.onCleared()
    }
}