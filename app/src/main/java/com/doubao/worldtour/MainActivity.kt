package com.doubao.worldtour

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.doubao.worldtour.audio.Sfx
import com.doubao.worldtour.ui.C
import com.doubao.worldtour.ui.GameScreen
import com.doubao.worldtour.ui.HomeScreen
import com.doubao.worldtour.ui.LanMenuScreen
import com.doubao.worldtour.ui.LobbyScreen
import com.doubao.worldtour.ui.SoloSetupScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var sfx: Sfx? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false

        // 打开组播锁，保证同一 Wi-Fi 下 UDP 广播能收到房间广告
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifi?.createMulticastLock("wtm-lan")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }

        val audio = Sfx(applicationContext)
        sfx = audio
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = C.Gold,
                    onPrimary = Color(0xFF151B2D),
                    secondary = C.GoldBright,
                    background = C.Bg,
                    surface = C.Panel2,
                    onSurface = C.Text,
                    onBackground = C.Text
                )
            ) {
                AppRoot(vm, audio)
            }
        }
    }

    override fun onDestroy() {
        try {
            multicastLock?.release()
        } catch (_: Exception) {
        }
        multicastLock = null
        sfx?.release()
        sfx = null
        super.onDestroy()
    }
}

@Composable
private fun AppRoot(vm: MainViewModel, sfx: Sfx) {
    Box(Modifier.fillMaxSize().background(C.Bg)) {
        val screen = vm.screen
        AnimatedContent(
            targetState = screen,
            transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(110)) },
            label = "screen"
        ) { s ->
            when (s) {
                Screen.Home -> HomeScreen(vm, sfx)
                Screen.SoloSetup -> {
                    BackHandler { vm.backToHome() }
                    SoloSetupScreen(vm)
                }
                Screen.LanMenu -> {
                    BackHandler { vm.backToHome() }
                    LanMenuScreen(vm)
                }
                Screen.Lobby -> {
                    BackHandler { vm.leaveLobby() }
                    LobbyScreen(vm)
                }
                Screen.Game -> GameScreen(vm, sfx)
            }
        }

        // 全局轻提示
        val toast = vm.toast
        var shown by remember { mutableStateOf<UiToast?>(null) }
        LaunchedEffect(toast?.id) {
            if (toast != null) {
                shown = toast
                delay(2600)
                vm.consumeToast(toast.id)
            }
        }
        AnimatedVisibility(
            visible = toast != null,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = if (screen == Screen.Game) 136.dp else 26.dp, start = 16.dp, end = 16.dp),
            enter = fadeIn(tween(150)) + slideInVertically(tween(220)) { it },
            exit = fadeOut(tween(200))
        ) {
            shown?.let { ToastPill(it) }
        }
    }
}

@Composable
private fun ToastPill(t: UiToast) {
    val pair: Pair<Color, ImageVector> = when (t.tone) {
        "good" -> C.Good to Icons.Rounded.Check
        "bad", "error" -> C.Bad to Icons.Rounded.Warning
        else -> C.Info to Icons.Rounded.Info
    }
    val color = pair.first
    val icon = pair.second
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xF2101A33))
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(13.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(t.text, color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
    }
}