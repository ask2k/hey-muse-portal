package io.github.pgodlews.heymuse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import android.graphics.BitmapFactory
import java.io.File
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class Dims(val k: Float, val wide: Boolean) {
    fun d(v: Int): Dp = (v * k).dp
    fun t(v: Int): TextUnit = (v * k).sp
}

val LocalDims = staticCompositionLocalOf { Dims(1f, true) }

fun dimsFor(width: Dp, height: Dp): Dims {
    val short = minOf(width, height).value
    return Dims((short / 720f).coerceIn(0.72f, 1.3f), width.value / height.value >= 1.35f)
}

@Composable
fun HomeScreen(
    state: UiState,
    dashboard: DashboardState,
    settings: Settings,
    nightDimActive: Boolean,
    nightDimAlpha: Float,
    avatar: Avatar?,
    myMuse: MyMuseAssets?,
    captions: Boolean,
    wakeWord: Boolean,
    onSettings: () -> Unit,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(5_000)
        }
    }

    var showVolume by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var masterVol by remember { mutableIntStateOf(Sound.masterVolume(ctx)) }
    val maxMasterVol = remember { Sound.maxMasterVolume(ctx).coerceAtLeast(1) }
    var museVol by remember { mutableIntStateOf(settings.museVolume) }
    var mediaVol by remember { mutableIntStateOf(settings.mediaVolume) }
    LaunchedEffect(showVolume) {
        if (showVolume) {
            masterVol = Sound.masterVolume(ctx)
            museVol = settings.museVolume
            mediaVol = settings.mediaVolume
        }
    }

    val talking = state.inCall || state.phase == Phase.SPEAKING ||
        (state.phase == Phase.THINKING && state.heard.isNotEmpty())
    val showDashboard = !talking && settings.dashboardMode
    val activeEffect = resolveAmbientEffect(settings.weatherEffectMode, dashboard.weather, nowMs)
    val background = ambientBackgroundColors(activeEffect, state.inCall)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(background, radius = 1600f))
            .let { mod ->
                if (showDashboard) mod
                else mod.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { Assistant.tap() }
            }
    ) {
        WeatherEffectOverlay(activeEffect)

        val dims = dimsFor(maxWidth, maxHeight)
        val areaH = maxHeight
        val areaW = maxWidth
        CompositionLocalProvider(LocalDims provides dims) {
            val u = dims
            Column(Modifier.fillMaxSize().padding(horizontal = u.d(28), vertical = u.d(18))) {
                TopBar(
                    state = state,
                    dashboard = dashboard,
                    showDashboard = showDashboard,
                    activeEffect = activeEffect,
                    nightDimActive = nightDimActive,
                    masterVol = masterVol,
                    onVolume = { showVolume = !showVolume },
                    onSettings = onSettings,
                )
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    when {
                        talking && dims.wide -> {
                            val face = minOf(areaH * 0.58f, areaW * 0.36f)
                            Row(
                                Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(u.d(40)),
                            ) {
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                    Face(state, avatar, myMuse, face)
                                }
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                                    Words(state, captions, center = false)
                                }
                            }
                        }
                        talking -> {
                            val face = minOf(areaH * 0.36f, areaW * 0.62f)
                            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Spacer(Modifier.height(u.d(12)))
                                Face(state, avatar, myMuse, face)
                                Box(Modifier.fillMaxWidth().weight(1f).padding(top = u.d(16)), contentAlignment = Alignment.Center) {
                                    Words(state, captions, center = true)
                                }
                            }
                        }
                        showDashboard -> {
                            DashboardContent(
                                state = state,
                                dashboard = dashboard,
                                nowMs = nowMs,
                                avatar = avatar,
                                myMuse = myMuse,
                                wakeWord = wakeWord,
                                areaH = areaH,
                                areaW = areaW,
                            )
                        }
                        else -> {
                            val face = minOf(areaH * 0.46f, areaW * 0.62f)
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u.d(20))) {
                                Face(state, avatar, myMuse, face)
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u.d(6))) {
                                    Text(museName(state), color = Ink, fontSize = u.t(34), fontWeight = FontWeight.SemiBold)
                                    Text(idleHint(state, wakeWord), color = InkSoft, fontSize = u.t(22), textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
                if (showDashboard) {
                    ThreeRowNewsCard(dashboard.newsByCategory, state)
                } else {
                    BottomBar(state)
                }
            }
            state.ringing?.let { Ringing(it, state.phase, state.inCall, state.answer, state.heard) }
            if (dashboard.doneToast.isNotEmpty()) {
                LaunchedEffect(dashboard.doneToast) {
                    delay(6_000)
                    DashboardStore.clearDoneToast()
                }
                Box(
                    Modifier.fillMaxSize().padding(bottom = u.d(128)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Pill("✨ ${dashboard.doneToast}", Color(0xFF102418), Good)
                }
            }
            dashboard.choice?.let { choice ->
                if (!choice.dismissed && state.ringing == null && !showVolume) {
                    ChoiceOverlay(
                        choice = choice,
                        onPick = { opt ->
                            DashboardStore.dismissChoice()
                            Assistant.ask(opt.reply)
                        },
                        onDismiss = { DashboardStore.dismissChoice() },
                    )
                }
            }
            if (showVolume) {
                VolumeOverlay(
                    masterVol = masterVol,
                    maxMasterVol = maxMasterVol,
                    museVol = museVol,
                    mediaVol = mediaVol,
                    onMasterChange = { v ->
                        masterVol = Sound.setMasterVolume(ctx, v)
                    },
                    onMuseChange = { v ->
                        museVol = v.coerceIn(0, 100)
                        settings.museVolume = museVol
                        Assistant.applyMuseVolume()
                    },
                    onMediaChange = { v ->
                        mediaVol = v.coerceIn(0, 100)
                        settings.mediaVolume = mediaVol
                    },
                    onDismiss = { showVolume = false },
                )
            }
        }

        // Software dimming veil on top of hardware brightness reduction during night hours.
        if (nightDimAlpha > 0f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = nightDimAlpha)))
        }
    }
}

@Composable
private fun DashboardContent(
    state: UiState,
    dashboard: DashboardState,
    nowMs: Long,
    avatar: Avatar?,
    myMuse: MyMuseAssets?,
    wakeWord: Boolean,
    areaH: Dp,
    areaW: Dp,
) {
    val u = LocalDims.current
    val faceSize = minOf(areaH * 0.30f, areaW * 0.22f)
    val busyInfo = dashboard.busyStatus
    val isBusy = busyInfo.busy
    var busyTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isBusy) {
        while (isBusy) {
            busyTickMs = System.currentTimeMillis()
            delay(1000)
        }
    }
    val busyElapsedText = if (isBusy && busyInfo.startedAtMs > 0L) {
        countdown((busyTickMs - busyInfo.startedAtMs).coerceAtLeast(0L))
    } else ""
    val borderColor = if (isBusy) Warning.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.09f)
    val borderWidth = if (isBusy) 2.5.dp else 1.dp
    val cardBg = if (isBusy) Color(0x482B1E0D) else Color(0x360D0B18)

    Row(
        Modifier.fillMaxSize().padding(vertical = u.d(10)),
        horizontalArrangement = Arrangement.spacedBy(u.d(16)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left column: Muse character (top) + Token usage bar (bottom)
        Column(
            Modifier.weight(0.35f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(u.d(12)),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(0.73f)
                    .clip(RoundedCornerShape(u.d(26)))
                    .background(cardBg)
                    .border(borderWidth, borderColor, RoundedCornerShape(u.d(26)))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (!isBusy) Assistant.tap()
                    }
                    .padding(u.d(14)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Face(state, avatar, myMuse, faceSize, busy = isBusy, busyKind = busyInfo.kind)
                Spacer(Modifier.height(u.d(10)))
                if (isBusy) {
                    val icon = when (busyInfo.kind) {
                        "image", "art", "create", "make" -> "🎨"
                        "video" -> "🎬"
                        "search", "wait" -> "🔍"
                        else -> "⚙"
                    }
                    Text(
                        "$icon 作業中${if (busyElapsedText.isNotEmpty()) " $busyElapsedText" else ""}",
                        color = Warning,
                        fontSize = u.t(23),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(u.d(2)))
                    Text(
                        busyInfo.task.ifEmpty { "処理中です…しばらくお待ちください" },
                        color = Ink,
                        fontSize = u.t(15),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        museName(state),
                        color = Ink,
                        fontSize = u.t(26),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(u.d(2)))
                    Text(
                        idleHintJa(state, wakeWord),
                        color = InkSoft,
                        fontSize = u.t(15),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            DashCard(
                modifier = Modifier.fillMaxWidth().weight(0.27f),
                onClick = { DashboardStore.refreshUsage() },
                padH = 16,
                padV = 10,
            ) {
                UsageCard(dashboard.usage)
            }
        }

        // Right column: Date/Time + Weather (top) & 1-week schedule/memory (bottom)
        Column(
            Modifier.weight(0.65f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(u.d(12)),
        ) {
            Row(
                Modifier.fillMaxWidth().weight(0.43f),
                horizontalArrangement = Arrangement.spacedBy(u.d(12)),
            ) {
                DashCard(Modifier.weight(1.02f).fillMaxHeight()) {
                    JapaneseClockCard(nowMs)
                }
                DashCard(
                    modifier = Modifier.weight(1.0f).fillMaxHeight(),
                    onClick = { DashboardStore.refreshWeather() },
                ) {
                    WeatherCard(dashboard.weather, dashboard.weatherError)
                }
            }
            DashCard(
                modifier = Modifier.fillMaxWidth().weight(0.57f),
                onClick = { DashboardStore.refreshSchedule() },
            ) {
                ScheduleCard(dashboard.schedule, state)
            }
        }
    }
}

@Composable
private fun DashCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padH: Int = 18,
    padV: Int = 14,
    content: @Composable () -> Unit,
) {
    val u = LocalDims.current
    val shape = RoundedCornerShape(u.d(22))
    Box(
        modifier
            .clip(shape)
            .background(Color(0x5211101E))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = u.d(padH), vertical = u.d(padV)),
    ) {
        content()
    }
}

@Composable
private fun UsageCard(usage: UsageInfo) {
    val u = LocalDims.current
    if (usage.usedPercent < 0) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Text("トークン利用状況", color = Accent, fontSize = u.t(14), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(u.d(4)))
            Text("dashboard/usage.json 待機中", color = InkMuted, fontSize = u.t(14), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    val pct = usage.usedPercent.coerceIn(0, 100)
    val barColor = when {
        pct >= 90 -> Hangup
        pct >= 70 -> Warning
        else -> Color(0xFF3FA4FF)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(usage.planName, color = Ink, fontSize = u.t(15), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${pct}% 使用済み", color = barColor, fontSize = u.t(15), fontWeight = FontWeight.Bold, maxLines = 1)
        }
        // Progress bar
        Box(
            Modifier
                .fillMaxWidth()
                .height(u.d(8))
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(pct / 100f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(barColor)
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val resetText = if (usage.resetDate.isNotEmpty()) "リセット: ${usage.resetDate}" else "トークン利用状況"
            Text(resetText, color = InkSoft, fontSize = u.t(13), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (usage.extraRemaining.isNotEmpty()) {
                Text(usage.extraRemaining, color = InkMuted, fontSize = u.t(12), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun JapaneseClockCard(nowMs: Long) {
    val u = LocalDims.current
    val timeStr = remember(nowMs / 1000) { SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date(nowMs)) }
    val dateStr = remember(nowMs / 60_000) { SimpleDateFormat("yyyy年M月d日(E)", Locale.JAPAN).format(Date(nowMs)) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text(
            timeStr,
            color = Ink,
            fontSize = u.t(62),
            fontWeight = FontWeight.SemiBold,
            lineHeight = u.t(64),
            maxLines = 1,
        )
        Spacer(Modifier.height(u.d(4)))
        Text(
            dateStr,
            color = InkSoft,
            fontSize = u.t(19),
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WeatherCard(weather: WeatherInfo?, error: String) {
    val u = LocalDims.current
    if (weather == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Text(if (error.isNotEmpty()) error else "天気を取得中…", color = InkSoft, fontSize = u.t(18))
        }
        return
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(weather.location, color = Accent, fontSize = u.t(15), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(u.d(6)))
            Text(String.format(Locale.US, "風 %.1fm/s", weather.windMs), color = InkMuted, fontSize = u.t(14), maxLines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u.d(8))) {
            Text(weather.icon, fontSize = u.t(if (weather.icon.length > 2) 26 else 36), maxLines = 1)
            Column(Modifier.weight(1f)) {
                Text("${weather.tempC.roundToInt()}°C", color = Ink, fontSize = u.t(34), fontWeight = FontWeight.SemiBold, lineHeight = u.t(36))
                Text(weather.labelJa, color = InkSoft, fontSize = u.t(16), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (weather.detailJa.isNotEmpty()) {
                    Text(weather.detailJa, color = InkMuted, fontSize = u.t(12), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "最高 ${weather.maxC.roundToInt()}° / 最低 ${weather.minC.roundToInt()}°",
                color = InkSoft,
                fontSize = u.t(15),
                maxLines = 1,
            )
            Text(
                "☂ ${weather.rainProb}%",
                color = if (weather.rainProb >= 50) Color(0xFF8CC8FF) else InkSoft,
                fontSize = u.t(16),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ScheduleCard(schedule: ScheduleInfo, state: UiState) {
    val u = LocalDims.current
    val activeAlarms = state.alarms.filter { it.on }.sortedBy { it.nextMs }
    val alarmLines = activeAlarms.map { a ->
        val t = SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date(a.nextMs))
        "⏰ $t ${a.label.ifEmpty { "アラーム" }}"
    }
    val combined = schedule.items + alarmLines

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u.d(6))) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("今後1週間の予定・記憶", color = Accent, fontSize = u.t(17), fontWeight = FontWeight.SemiBold)
            if (schedule.updatedAtMs > 0L) {
                val up = SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date(schedule.updatedAtMs))
                Text("更新 $up", color = InkMuted, fontSize = u.t(13))
            }
        }
        if (combined.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                Text(
                    schedule.status.ifEmpty { "「Hey Muse」で予定を伝えるとここに表示されます" },
                    color = InkMuted,
                    fontSize = u.t(18),
                    lineHeight = u.t(24),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(u.d(5))) {
                combined.take(5).forEach { line ->
                    Text(
                        line,
                        color = Ink,
                        fontSize = u.t(18),
                        lineHeight = u.t(23),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ThreeRowNewsCard(newsByCategory: Map<String, List<NewsItem>>, state: UiState) {
    val u = LocalDims.current
    val shape = RoundedCornerShape(u.d(20))
    val rows = listOf(
        Triple("主要", Color(0xFFFF6B81), 8_000L),
        Triple("エンタメ", Color(0xFFB98CFF), 9_000L),
        Triple("スポーツ", Color(0xFF4CD4A9), 10_000L),
    )

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0x5211101E))
            .border(1.dp, Color.White.copy(alpha = 0.09f), shape)
            .padding(horizontal = u.d(16), vertical = u.d(8)),
    ) {
        rows.forEachIndexed { rowIdx, (category, badgeColor, intervalMs) ->
            if (rowIdx > 0) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
            }
            val items = newsByCategory[category].orEmpty()
            var idx by remember(items) { mutableIntStateOf(0) }
            LaunchedEffect(items) {
                if (items.size <= 1) return@LaunchedEffect
                while (true) {
                    delay(intervalMs)
                    idx = (idx + 1) % items.size
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(u.d(36))
                    .clickable(enabled = items.isNotEmpty()) { idx = (idx + 1) % items.size },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(u.d(10)),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeColor.copy(alpha = 0.22f),
                    modifier = Modifier.width(u.d(86)),
                ) {
                    Text(
                        category,
                        color = badgeColor,
                        fontSize = u.t(13),
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = u.d(8), vertical = u.d(3)),
                    )
                }
                if (items.isEmpty()) {
                    Text("Yahoo!ニュース（$category）を取得中…", color = InkMuted, fontSize = u.t(16), modifier = Modifier.weight(1f), maxLines = 1)
                } else {
                    val item = items[idx % items.size]
                    AnimatedContent(
                        targetState = item,
                        transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(220)) },
                        modifier = Modifier.weight(1f),
                        label = "news_$category",
                    ) { current ->
                        Text(
                            current.title,
                            color = Ink,
                            fontSize = u.t(17),
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text("${(idx % items.size) + 1}/${items.size}", color = InkMuted, fontSize = u.t(13))
                }
            }
        }
    }
}

@Composable
private fun BatteryPill(battery: BatteryInfo) {
    if (battery.percent < 0) return
    val text = if (battery.charging) "⚡ ${battery.percent}% 充電中" else "🔋 ${battery.percent}% 放電中"
    val color = when {
        battery.charging -> Good
        battery.percent <= 20 -> Hangup
        else -> Ink
    }
    val fill = when {
        battery.charging -> Good.copy(alpha = 0.14f)
        battery.percent <= 20 -> Hangup.copy(alpha = 0.16f)
        else -> Glass
    }
    Pill(text, color, fill)
}

private fun effectBadge(effect: AmbientEffect): String? = when (effect) {
    AmbientEffect.RAIN -> "☂ 雨"
    AmbientEffect.STORM -> "⛈ 雷雨"
    AmbientEffect.SNOW -> "❄ 雪"
    AmbientEffect.KARAKKAZE -> "💨 からっ風"
    AmbientEffect.SAKURA -> "🌸 春風"
    AmbientEffect.LEAVES -> "🍁 秋風"
    else -> null
}

private fun museName(state: UiState) = state.status.agentName.ifEmpty { "Muse" }

private fun idleHint(state: UiState, wakeWord: Boolean): String = when (state.phase) {
    Phase.LISTENING -> "聞いています… 話し終わったらタップ"
    Phase.THINKING -> "考えています…"
    else -> if (wakeWord && state.wakeReady) "「Hey Muse」またはタップで会話" else "タップして会話"
}

private fun idleHintJa(state: UiState, wakeWord: Boolean): String = when (state.phase) {
    Phase.LISTENING -> "聞いています…"
    Phase.THINKING -> "考えています…"
    else -> if (wakeWord && state.wakeReady) "「Hey Muse」またはタップで会話" else "タップして会話"
}

@Composable
private fun Face(state: UiState, avatar: Avatar?, myMuse: MyMuseAssets?, size: Dp, busy: Boolean = false, busyKind: String = "") {
    when {
        myMuse != null -> MyMuse(
            myMuse, state.phase, state.level, state.inCall, Modifier.size(size),
            videoCall = state.videoCall, videoWidth = state.videoWidth, videoHeight = state.videoHeight,
            busy = busy, busyKind = busyKind,
        )
        avatar != null -> {
            val name = when {
                busy -> Avatar.THINKING
                state.phase == Phase.LISTENING -> Avatar.LISTENING
                state.phase == Phase.THINKING -> Avatar.THINKING
                state.phase == Phase.SPEAKING -> Avatar.TALKING
                else -> Avatar.IDLE
            }
            avatar.Show(name, Modifier.size(size))
        }
        else -> Orb(if (busy) Phase.THINKING else state.phase, state.level, Modifier.size(size))
    }
}

@Composable
private fun Words(state: UiState, captions: Boolean, center: Boolean) {
    val u = LocalDims.current
    val align = if (center) TextAlign.Center else TextAlign.Start
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(u.d(16)),
    ) {
        if (captions && state.heard.isNotEmpty()) {
            Text(
                "あなた：「${state.heard}」",
                color = InkSoft,
                fontSize = u.t(20),
                lineHeight = u.t(28),
                textAlign = align,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val answer = state.answer
        when {
            answer.isNotEmpty() && (captions || state.answerIsProblem) -> {
                val long = answer.length > 200
                Text(
                    answer,
                    color = if (state.answerIsProblem) Warning else Ink,
                    fontSize = if (long) u.t(24) else u.t(30),
                    lineHeight = if (long) u.t(33) else u.t(40),
                    fontWeight = FontWeight.Medium,
                    textAlign = align,
                    maxLines = if (u.wide) 8 else 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            state.inCall && state.videoCall -> Text(
                if (state.phase == Phase.SPEAKING) "${museName(state)}が話しています…" else "聞いています…",
                color = InkSoft,
                fontSize = u.t(24),
                textAlign = align,
            )
            state.phase == Phase.THINKING -> Text("考えています…", color = Accent, fontSize = u.t(26), textAlign = align)
            state.inCall -> Text("聞いています…", color = Accent, fontSize = u.t(26), textAlign = align)
        }
    }
}

@Composable
private fun TopBar(
    state: UiState,
    dashboard: DashboardState,
    showDashboard: Boolean,
    activeEffect: AmbientEffect,
    nightDimActive: Boolean,
    masterVol: Int,
    onVolume: () -> Unit,
    onSettings: () -> Unit,
) {
    val u = LocalDims.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.timers.isNotEmpty()) {
        while (state.timers.isNotEmpty()) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth().height(u.d(54)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u.d(10)),
    ) {
        when {
            state.inCall -> {
                CallPill(state)
                if (dashboard.busyStatus.busy) {
                    val busyLabel = dashboard.busyStatus.task.ifEmpty { "作業中" }
                    Pill("⚙ $busyLabel", Warning, Warning.copy(alpha = 0.20f), dot = Warning)
                }
            }
            showDashboard -> {
                StatusPill(state)
                if (dashboard.busyStatus.busy) {
                    Pill("⚙ 作業中", Warning, Warning.copy(alpha = 0.18f), dot = Warning)
                }
                effectBadge(activeEffect)?.let { Pill(it, InkSoft, Glass) }
            }
            else -> Clock()
        }
        Spacer(Modifier.weight(1f))
        dashboard.choice?.let { choice ->
            if (choice.dismissed) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Accent.copy(alpha = 0.22f),
                    modifier = Modifier.clickable { DashboardStore.reopenChoice() },
                ) {
                    Text(
                        "📋 選択",
                        color = Accent,
                        fontSize = u.t(15),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = u.d(12), vertical = u.d(7)),
                    )
                }
            }
        }
        state.timers.take(1).forEach { t ->
            Pill("⏱ ${t.label.ifEmpty { "タイマー" }} ${countdown(t.endMs - now)}", Good, Good.copy(alpha = 0.16f))
        }
        micWarningShort(state)?.let { Pill(it, Warning, Warning.copy(alpha = 0.14f)) }
        if (nightDimActive) Pill("🌙 夜間", InkSoft, Glass)
        BatteryPill(dashboard.battery)
        if (!state.inCall && !showDashboard) StatusPill(state)
        Surface(
            shape = RoundedCornerShape(50),
            color = Glass,
            modifier = Modifier.clickable(onClick = onVolume),
        ) {
            Row(
                Modifier.height(u.d(42)).padding(horizontal = u.d(14)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(u.d(4)),
            ) {
                Text(if (masterVol <= 0) "🔇" else "🔊", fontSize = u.t(16))
                Text("$masterVol", color = Ink, fontSize = u.t(16), fontWeight = FontWeight.SemiBold)
            }
        }
        IconButton(
            onClick = onSettings,
            modifier = Modifier.size(u.d(48)),
            colors = IconButtonDefaults.iconButtonColors(containerColor = Glass, contentColor = Ink),
        ) {
            Icon(Icons.Filled.Settings, contentDescription = "設定", modifier = Modifier.size(u.d(24)))
        }
    }
}

@Composable
private fun Clock() {
    val u = LocalDims.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(10_000)
        }
    }
    Column {
        Text(
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(now)),
            color = Ink,
            fontSize = u.t(44),
            fontWeight = FontWeight.Medium,
            lineHeight = u.t(46),
        )
        Text(SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date(now)), color = InkSoft, fontSize = u.t(18))
    }
}

@Composable
private fun CallPill(state: UiState) {
    var started by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        started = System.currentTimeMillis()
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val what = if (state.videoCall) "${museName(state)}とビデオ通話中" else "${museName(state)}と通話中"
    Pill("$what · ${countdown(now - started + 1000)}", Good, Good.copy(alpha = 0.14f), dot = Good)
}

@Composable
fun StatusPill(state: UiState) {
    val (text, color) = statusLine(state)
    val canReconnect = state.status.paired && !state.status.online && !state.status.pairing
    val u = LocalDims.current
    Surface(
        shape = RoundedCornerShape(50),
        color = Glass,
        modifier = if (canReconnect) Modifier.clickable { Assistant.reconnectNow() } else Modifier,
    ) {
        Row(Modifier.height(u.d(38)).padding(horizontal = u.d(14)), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(u.d(9)).clip(CircleShape).background(color))
            Spacer(Modifier.size(u.d(8)))
            Text(
                if (canReconnect && state.status.phase != heymuse.Heymuse.PhaseConnecting) "$text (再接続)" else text,
                color = Ink,
                fontSize = u.t(15),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun StatusChip(state: UiState) = StatusPill(state)

@Composable
fun Pill(text: String, ink: Color, fill: Color, dot: Color? = null) {
    val u = LocalDims.current
    Surface(shape = RoundedCornerShape(50), color = fill) {
        Row(Modifier.height(u.d(38)).padding(horizontal = u.d(14)), verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) {
                Box(Modifier.size(u.d(9)).clip(CircleShape).background(dot))
                Spacer(Modifier.size(u.d(8)))
            }
            Text(text, color = ink, fontSize = u.t(15), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

fun statusLine(state: UiState): Pair<String, Color> {
    val s = state.status
    return when {
        s.pairing -> "ペアリング中" to Accent
        s.online -> s.agentName.ifEmpty { "Muse" } to Good
        s.phase == heymuse.Heymuse.PhaseConnecting -> "接続中" to Warning
        s.paired -> "オフライン" to Warning
        else -> "未ペアリング" to InkMuted
    }
}

@Composable
private fun BottomBar(state: UiState) {
    val u = LocalDims.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.timers.isNotEmpty()) {
        while (state.timers.isNotEmpty()) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    Row(
        Modifier.fillMaxWidth().height(u.d(76)),
        horizontalArrangement = Arrangement.spacedBy(u.d(14), Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            state.inCall -> {
                if (!state.videoCall && state.phase == Phase.SPEAKING) {
                    BigButton("話すのを止める", Glass, Ink) { Assistant.interrupt() }
                }
                BigButton("会話終了", Hangup, Color(0xFF2A0E06)) { Assistant.hangUp() }
            }
            state.phase == Phase.SPEAKING -> BigButton("停止", Glass, Ink) { Assistant.tap() }
            else -> {
                state.timers.take(3).forEach { t -> Pill("${t.label.ifEmpty { "タイマー" }} · ${countdown(t.endMs - now)}", Ink, Glass) }
                state.alarms.filter { it.on }.minByOrNull { it.nextMs }?.let { a ->
                    Pill("アラーム ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(a.nextMs))}${if (a.label.isNotEmpty()) " · ${a.label}" else ""}", Ink, Glass)
                }
            }
        }
    }
}

@Composable
private fun BigButton(text: String, fill: Color, ink: Color, onClick: () -> Unit) {
    val u = LocalDims.current
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = ink),
        shape = RoundedCornerShape(50),
        modifier = Modifier.height(u.d(68)).widthIn(min = u.d(180)),
    ) {
        Text(text, fontSize = u.t(22), fontWeight = FontWeight.SemiBold)
    }
}

fun micWarningShort(state: UiState): String? = when (state.mic) {
    Mic.State.NO_PERMISSION -> "マイク未許可"
    Mic.State.SILENCED -> "マイク無音"
    Mic.State.FAILED -> "マイク利用不可"
    else -> null
}

fun micWarning(state: UiState): String? = when (state.mic) {
    Mic.State.NO_PERMISSION -> "Muse Portal needs the microphone. Allow it when asked, or install with adb install -g."
    Mic.State.SILENCED -> "The microphone hears nothing. Check the privacy switch, or turn off “Hey Portal” in the Portal's settings."
    Mic.State.FAILED -> "The microphone can't be opened right now. Hey Muse keeps trying."
    else -> null
}

fun countdown(ms: Long): String {
    val s = (ms.coerceAtLeast(0) + 999) / 1000
    val h = s / 3600
    val m = s % 3600 / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

@Composable
private fun Orb(phase: Phase, level: Float, modifier: Modifier) {
    val loop = rememberInfiniteTransition(label = "orb")
    val breath by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "breath")
    val spin by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "spin")
    val loud by animateFloatAsState(if (phase == Phase.LISTENING || phase == Phase.SPEAKING) level else 0f, tween(90), label = "loud")
    val glow by animateFloatAsState(if (phase == Phase.IDLE) 0.35f else 1f, tween(400), label = "glow")
    Canvas(modifier) {
        val r = size.minDimension / 2
        val c = center
        val color = if (phase == Phase.SPEAKING) AccentWarm else Accent
        val core = r * (0.46f + 0.04f * breath + 0.22f * loud)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f * glow), Color.Transparent), c, r), r, c)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * glow), color.copy(alpha = glow), color.copy(alpha = 0.15f)), c, core), core, c)
        if (phase == Phase.THINKING) {
            val ring = r * 0.72f
            for (i in 0 until 3) {
                val a = 2 * PI * (spin + i / 3.0)
                drawCircle(Accent, r * 0.05f, Offset(c.x + ring * cos(a).toFloat(), c.y + ring * sin(a).toFloat()))
            }
        }
        if (phase == Phase.LISTENING) {
            drawCircle(color.copy(alpha = 0.6f), core + r * 0.1f + r * 0.2f * loud, c, style = Stroke(width = r * 0.02f))
        }
    }
}

@Composable
private fun VolumeOverlay(
    masterVol: Int,
    maxMasterVol: Int,
    museVol: Int,
    mediaVol: Int,
    onMasterChange: (Int) -> Unit,
    onMuseChange: (Int) -> Unit,
    onMediaChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val u = LocalDims.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(min = u.d(420), max = u.d(560))
                .clip(RoundedCornerShape(u.d(28)))
                .background(Color(0xEE18152B))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(u.d(28)))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .padding(horizontal = u.d(28), vertical = u.d(24)),
            verticalArrangement = Arrangement.spacedBy(u.d(16)),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("🔊 音量調整", color = Ink, fontSize = u.t(24), fontWeight = FontWeight.SemiBold)
                Button(
                    onClick = { onMasterChange(if (masterVol > 0) 0 else 7) },
                    colors = ButtonDefaults.buttonColors(containerColor = Glass, contentColor = Ink),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.height(u.d(40)),
                ) {
                    Text(if (masterVol > 0) "ミュート" else "解除", fontSize = u.t(15))
                }
            }
            VolumeSliderRow(
                label = "マスター（本体スピーカー）",
                valueText = "$masterVol / $maxMasterVol",
                value = masterVol.toFloat(),
                range = 0f..maxMasterVol.toFloat(),
                onChange = { onMasterChange(it.roundToInt()) },
                onStepMinus = { onMasterChange(masterVol - 1) },
                onStepPlus = { onMasterChange(masterVol + 1) },
            )
            VolumeSliderRow(
                label = "ミューズ音声",
                valueText = "$museVol%",
                value = museVol.toFloat(),
                range = 0f..100f,
                onChange = { onMuseChange(it.roundToInt()) },
                onStepMinus = { onMuseChange(museVol - 10) },
                onStepPlus = { onMuseChange(museVol + 10) },
            )
            VolumeSliderRow(
                label = "メディア（音楽・動画用）",
                valueText = "$mediaVol%",
                value = mediaVol.toFloat(),
                range = 0f..100f,
                onChange = { onMediaChange(it.roundToInt()) },
                onStepMinus = { onMediaChange(mediaVol - 10) },
                onStepPlus = { onMediaChange(mediaVol + 10) },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF1A1330)),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.height(u.d(46)),
                ) {
                    Text("閉じる", fontSize = u.t(17), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun VolumeSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onStepMinus: () -> Unit,
    onStepPlus: () -> Unit,
) {
    val u = LocalDims.current
    Column(verticalArrangement = Arrangement.spacedBy(u.d(4))) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = InkSoft, fontSize = u.t(16), fontWeight = FontWeight.Medium)
            Text(valueText, color = Ink, fontSize = u.t(17), fontWeight = FontWeight.SemiBold)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u.d(10))) {
            Button(
                onClick = onStepMinus,
                colors = ButtonDefaults.buttonColors(containerColor = Glass, contentColor = Ink),
                shape = CircleShape,
                modifier = Modifier.size(u.d(44)),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) {
                Text("－", fontSize = u.t(20), fontWeight = FontWeight.Bold)
            }
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = range,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = Accent,
                    activeTrackColor = Accent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                ),
            )
            Button(
                onClick = onStepPlus,
                colors = ButtonDefaults.buttonColors(containerColor = Glass, contentColor = Ink),
                shape = CircleShape,
                modifier = Modifier.size(u.d(44)),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) {
                Text("＋", fontSize = u.t(20), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ChoiceOverlay(
    choice: ChoiceInfo,
    onPick: (ChoiceOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val u = LocalDims.current
    val hasImages = choice.options.any { it.localImagePath.isNotEmpty() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.90f)
                .clip(RoundedCornerShape(u.d(28)))
                .background(Color(0xF018152B))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(u.d(28)))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .padding(horizontal = u.d(26), vertical = u.d(22)),
            verticalArrangement = Arrangement.spacedBy(u.d(16)),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(choice.title, color = Ink, fontSize = u.t(24), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(u.d(12)))
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Glass, contentColor = InkSoft),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.height(u.d(42)),
                ) {
                    Text("× 後で", fontSize = u.t(15))
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(u.d(14)),
            ) {
                choice.options.forEach { opt ->
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(u.d(22)))
                            .background(Color(0x38FFFFFF))
                            .border(1.dp, Accent.copy(alpha = 0.35f), RoundedCornerShape(u.d(22)))
                            .clickable { onPick(opt) }
                            .padding(u.d(14)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(u.d(8)),
                    ) {
                        if (hasImages && opt.localImagePath.isNotEmpty()) {
                            val bmp = remember(opt.localImagePath) {
                                decodeSampledBitmap(opt.localImagePath, maxDim = 720)
                            }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = opt.label,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(u.d(240))
                                        .clip(RoundedCornerShape(u.d(16)))
                                        .background(Color(0x22000000)),
                                )
                            }
                        }
                        Text(opt.label, color = Ink, fontSize = u.t(20), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (opt.desc.isNotEmpty()) {
                            Text(opt.desc, color = InkSoft, fontSize = u.t(15), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Text(
                "タップすると選んだ内容をそのまま みゅーず に伝えます",
                color = InkMuted,
                fontSize = u.t(14),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun decodeSampledBitmap(path: String, maxDim: Int): android.graphics.Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
        sample *= 2
    }
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

@Composable
private fun Ringing(what: String, phase: Phase, inCall: Boolean, answer: String, heard: String) {
    val u = LocalDims.current
    val isReminder = what.startsWith("🔔")
    val subText = when {
        !isReminder -> ""
        inCall -> "会話が終わったら、みゅーずが声でお知らせします"
        heard == what && answer.isNotBlank() -> answer
        heard == what && phase == Phase.THINKING -> "みゅーずがお知らせを準備中…"
        else -> ""
    }
    Box(
        Modifier.fillMaxSize().background(Night.copy(alpha = 0.94f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { Assistant.stopRinging() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = u.d(48)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(what, color = Ink, fontSize = u.t(48), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (subText.isNotBlank()) {
                Spacer(Modifier.height(u.d(14)))
                Text(subText, color = InkSoft, fontSize = u.t(24), textAlign = TextAlign.Center, lineHeight = u.t(32))
            }
            Spacer(Modifier.height(u.d(28)))
            BigButton(if (isReminder) "閉じる" else "停止", Hangup, Color(0xFF2A0E06)) { Assistant.stopRinging() }
            Spacer(Modifier.height(u.d(16)))
            Text("または「Hey Muse」", color = InkSoft, fontSize = u.t(20))
        }
    }
}
