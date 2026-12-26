package io.github.pgodlews.heymuse

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay

/**
 * The one screen: Muse's face, and behind the gear, the settings. Opening it starts the service,
 * which goes on listening after the screen is gone.
 *
 * Settings can also be handed over with adb, which beats typing a long token on the Portal:
 *
 *     adb shell am start -n io.github.pgodlews.heymuse/.MainActivity --es sdk_token mgst_...
 *
 * and likewise speech_key, voice, speech_base, speech_model, speech_style and display_name.
 */
class MainActivity : ComponentActivity() {
    private var showSettings by mutableStateOf(false)
    private var avatar by mutableStateOf<Avatar?>(null)
    private var lastInteractionMs by mutableLongStateOf(0L)

    private var dismissRunnable: Runnable? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        )

        MuseService.start(this)
        // The service starts the assistant on its own thread of events; the screen needs its settings now.
        Assistant.start(applicationContext)
        takeExtras(intent)
        askForMicrophone()
        avatar = Avatar.load(this)

        lifecycleScope.launch {
            var prevPhase = Phase.IDLE
            Assistant.state.collect { s ->
                if (s.ringing != null) {
                    cancelAutoDismiss()
                } else if (s.phase == Phase.IDLE) {
                    if (prevPhase == Phase.SPEAKING || prevPhase == Phase.LISTENING) {
                        scheduleAutoDismiss()
                    }
                } else {
                    cancelAutoDismiss()
                }
                prevPhase = s.phase
            }
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Accent,
                background = Night,
                surface = Panel,
                surfaceVariant = PanelHigh,
                onSurface = Ink,
                onSurfaceVariant = InkMuted,
            )) {
                val state by Assistant.state.collectAsState()
                val dashboard by DashboardStore.state.collectAsState()
                var dimClockMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        dimClockMs = System.currentTimeMillis()
                        delay(5_000)
                    }
                }
                val s = Assistant.settings
                val recentlyTouched = dimClockMs - lastInteractionMs < NIGHT_WAKE_MS
                val activeTalk = state.inCall || state.phase != Phase.IDLE || state.ringing != null
                val nightDimActive = s.nightDimEnabled && !showSettings && !activeTalk && !recentlyTouched &&
                    isInNightWindow(s.nightDimStartHour, s.nightDimEndHour, dimClockMs)
                val nightDimAlpha = if (!nightDimActive) 0f else when (s.nightDimLevel) {
                    0 -> 0.16f
                    2 -> 0.52f
                    else -> 0.32f
                }
                LaunchedEffect(nightDimActive, s.nightDimLevel) {
                    applyNightBrightness(nightDimActive, s.nightDimLevel)
                }
                if (showSettings) {
                    BackHandler {
                        showSettings = false
                        avatar = Avatar.load(this)
                        scheduleAutoDismiss()
                    }
                    SettingsScreen(
                        state = state,
                        settings = Assistant.settings,
                        avatarLoaded = avatar != null,
                        avatarPath = Avatar.dir(this)?.absolutePath ?: "",
                        canOverlay = AndroidSettings.canDrawOverlays(this),
                        onAllowOverlay = ::askForOverlay,
                        onKeepScreenOn = ::applyKeepScreenOn,
                        onClose = {
                            showSettings = false
                            avatar = Avatar.load(this)
                            scheduleAutoDismiss()
                        },
                    )
                } else {
                    if (Assistant.settings.dashboardMode) {
                        BackHandler { /* Stay on always-on dashboard instead of returning to launcher */ }
                    }
                    val myMuse = remember(state.avatarVersion, Assistant.settings.myMuse) {
                        if (Assistant.settings.myMuse) MyMuseAssets.load(java.io.File(filesDir, "avatar")) else null
                    }
                    HomeScreen(
                        state = state,
                        dashboard = dashboard,
                        settings = Assistant.settings,
                        nightDimActive = nightDimActive,
                        nightDimAlpha = nightDimAlpha,
                        avatar = avatar,
                        myMuse = myMuse,
                        captions = Assistant.settings.captions,
                        wakeWord = Assistant.settings.wakeWord,
                        onSettings = {
                            cancelAutoDismiss()
                            showSettings = true
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeExtras(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setTurnScreenOn(true)
        }
    }

    override fun onResume() {
        super.onResume()
        Assistant.visible = true
        applyKeepScreenOn()
    }

    override fun onPause() {
        cancelAutoDismiss()
        Assistant.visible = false
        super.onPause()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastInteractionMs = System.currentTimeMillis()
        cancelAutoDismiss()
        if (!showSettings && Assistant.state.value.phase == Phase.IDLE && Assistant.state.value.ringing == null) {
            scheduleAutoDismiss()
        }
    }

    private fun applyNightBrightness(dimmed: Boolean, level: Int) {
        val lp = window.attributes
        val target = if (!dimmed) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            when (level) {
                0 -> 0.20f
                2 -> 0.02f
                else -> 0.08f
            }
        }
        if (lp.screenBrightness != target) {
            lp.screenBrightness = target
            window.attributes = lp
        }
    }

    private fun scheduleAutoDismiss() {
        cancelAutoDismiss()
        if (showSettings || Assistant.settings.dashboardMode) return
        dismissRunnable = Runnable {
            val current = Assistant.state.value
            if (!showSettings && !Assistant.settings.dashboardMode && current.phase == Phase.IDLE && current.ringing == null) {
                Log.i("HeyMuse", "Inactivity timeout (10s) reached; moving to background")
                moveTaskToBack(true)
            }
        }
        handler.postDelayed(dismissRunnable!!, AUTO_DISMISS_DELAY_MS)
    }

    private fun cancelAutoDismiss() {
        dismissRunnable?.let {
            handler.removeCallbacks(it)
            dismissRunnable = null
        }
    }

    private fun applyKeepScreenOn() {
        if (Assistant.settings.keepScreenOn || Assistant.settings.dashboardMode) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun takeExtras(intent: Intent?) {
        val extras = intent?.extras ?: return
        if (BuildConfig.DEBUG && extras.containsKey("probe_voice")) {
            Assistant.probeVoice(call = extras.getBoolean("probe_call", false))
        }
        if (BuildConfig.DEBUG && extras.containsKey("sync_avatar")) Assistant.syncAvatar()
        val s = Assistant.settings
        var changed = false
        extras.getString("sdk_token")?.let { s.sdkToken = it; changed = true }
        extras.getString("speech_key")?.let { s.speechKey = it; changed = true }
        extras.getString("voice")?.let { s.voice = it; changed = true }
        extras.getString("speech_base")?.let { s.speechBase = it; changed = true }
        extras.getString("speech_model")?.let { s.speechModel = it; changed = true }
        extras.getString("speech_style")?.let { s.speechStyle = it; changed = true }
        extras.getString("display_name")?.let { s.displayName = it; changed = true }
        if (changed) {
            Log.i("HeyMuse", "settings taken from the intent")
            Assistant.settingsChanged()
        }
    }

    private fun askForMicrophone() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
    }

    private fun askForOverlay() {
        runCatching {
            startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
    }

    companion object {
        const val AUTO_DISMISS_DELAY_MS = 10_000L
        const val NIGHT_WAKE_MS = 15_000L
    }
}

fun isInNightWindow(startHour: Int, endHour: Int, nowMs: Long): Boolean {
    val hour = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }.get(java.util.Calendar.HOUR_OF_DAY)
    return when {
        startHour > endHour -> hour >= startHour || hour < endHour
        startHour < endHour -> hour in startHour until endHour
        else -> false
    }
}

val Night = Color(0xFF120F1F)
val Panel = Color(0xFF17152A)
val PanelHigh = Color(0xFF221F3B)
val Edge = Color(0xFF2E2A4D)
val Accent = Color(0xFFB9A4FF)
val AccentWarm = Color(0xFFFF9E80)
val Ink = Color(0xFFF2F0FA)
val InkMuted = Color(0xFF9D98B8)
/** Secondary text that still reads from across the room (4.5:1 on Night). */
val InkSoft = Color(0xFFB9B2D6)
/** A translucent fill for pills, cards and quiet buttons. */
val Glass = Color(0x14FFFFFF)
val Good = Color(0xFF7DE2A6)
val Hangup = Color(0xFFFF8A6B)
val Warning = Color(0xFFFFC46B)
