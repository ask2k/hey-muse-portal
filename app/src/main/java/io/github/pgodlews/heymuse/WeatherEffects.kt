package io.github.pgodlews.heymuse

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class AmbientEffect {
    CLEAR_DAY,
    CLEAR_NIGHT,
    CLOUDY,
    RAIN,
    STORM,
    SNOW,
    KARAKKAZE, // Winter dry gusty wind
    SAKURA,    // Spring petals
    LEAVES,    // Autumn leaves
    OFF,
}

fun resolveAmbientEffect(mode: String, weather: WeatherInfo?, nowMs: Long): AmbientEffect {
    when (mode.lowercase()) {
        "off" -> return AmbientEffect.OFF
        "rain" -> return AmbientEffect.RAIN
        "snow" -> return AmbientEffect.SNOW
        "wind" -> return AmbientEffect.KARAKKAZE
        "sakura" -> return AmbientEffect.SAKURA
        "leaves" -> return AmbientEffect.LEAVES
        "clear" -> return AmbientEffect.CLEAR_DAY
    }
    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
    val month = cal.get(Calendar.MONTH) + 1 // 1..12
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val isNight = hour >= 18 || hour < 5

    val code = weather?.weatherCode ?: -1
    val wind = weather?.windKmh ?: 0.0

    return when {
        code in listOf(95, 96, 99) -> AmbientEffect.STORM
        code in listOf(71, 73, 75, 77, 85, 86) -> AmbientEffect.SNOW
        code in listOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82) -> AmbientEffect.RAIN
        wind >= 18.0 -> when (month) {
            in 3..5 -> AmbientEffect.SAKURA
            in 9..11 -> AmbientEffect.LEAVES
            else -> AmbientEffect.KARAKKAZE
        }
        month in listOf(12, 1, 2) && wind >= 9.0 -> AmbientEffect.KARAKKAZE
        isNight -> AmbientEffect.CLEAR_NIGHT
        month in 3..5 && code in 0..2 -> AmbientEffect.SAKURA
        month in 9..11 && code in 0..2 -> AmbientEffect.LEAVES
        month in listOf(12, 1, 2) && code in 0..2 -> AmbientEffect.KARAKKAZE
        code in listOf(3, 45, 48) -> AmbientEffect.CLOUDY
        else -> AmbientEffect.CLEAR_DAY
    }
}

fun ambientBackgroundColors(effect: AmbientEffect, inCall: Boolean): List<Color> {
    if (inCall) return listOf(Color(0xFF1E2E3A), Night)
    return when (effect) {
        AmbientEffect.RAIN, AmbientEffect.STORM -> listOf(Color(0xFF162436), Color(0xFF0A0F1A))
        AmbientEffect.SNOW -> listOf(Color(0xFF1A2940), Color(0xFF0C1220))
        AmbientEffect.KARAKKAZE -> listOf(Color(0xFF19263D), Color(0xFF0B0E18))
        AmbientEffect.SAKURA -> listOf(Color(0xFF2E1E36), Color(0xFF110D1B))
        AmbientEffect.LEAVES -> listOf(Color(0xFF2D1E18), Color(0xFF110D16))
        AmbientEffect.CLOUDY -> listOf(Color(0xFF1E2230), Color(0xFF0D0E16))
        AmbientEffect.CLEAR_NIGHT -> listOf(Color(0xFF141B38), Color(0xFF080A14))
        AmbientEffect.CLEAR_DAY -> listOf(Color(0xFF1D2847), Color(0xFF0D1020))
        AmbientEffect.OFF -> listOf(Color(0xFF221B42), Night)
    }
}

private data class Particle(
    val x: Float,
    val y: Float,
    val speed: Float,
    val size: Float,
    val phase: Float,
    val drift: Float,
    val alpha: Float,
    val tint: Int,
)

/**
 * Lightweight animated seasonal & weather particle backdrop (rain, snow, winter karakkaze gusts,
 * spring sakura petals, autumn leaves, or starry night sky).
 */
@Composable
fun WeatherEffectOverlay(effect: AmbientEffect, modifier: Modifier = Modifier) {
    if (effect == AmbientEffect.OFF) return

    val particles = remember(effect) {
        val rng = Random(effect.ordinal * 997 + 42)
        val count = when (effect) {
            AmbientEffect.RAIN, AmbientEffect.STORM -> 68
            AmbientEffect.SNOW -> 52
            AmbientEffect.KARAKKAZE -> 26
            AmbientEffect.SAKURA, AmbientEffect.LEAVES -> 30
            AmbientEffect.CLEAR_NIGHT -> 45
            AmbientEffect.CLEAR_DAY, AmbientEffect.CLOUDY -> 20
            AmbientEffect.OFF -> 0
        }
        List(count) {
            Particle(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                speed = 0.45f + rng.nextFloat() * 0.95f,
                size = 0.5f + rng.nextFloat() * 1.0f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                drift = (rng.nextFloat() - 0.5f) * 2f,
                alpha = 0.25f + rng.nextFloat() * 0.55f,
                tint = rng.nextInt(3),
            )
        }
    }

    var elapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(effect) {
        var start = 0L
        while (true) {
            withFrameMillis { frameMs ->
                if (start == 0L) start = frameMs
                elapsedMs = frameMs - start
            }
        }
    }

    val sec = elapsedMs / 1000f
    Canvas(modifier.fillMaxSize()) {
        when (effect) {
            AmbientEffect.RAIN -> drawRain(particles, sec, storm = false)
            AmbientEffect.STORM -> drawRain(particles, sec, storm = true)
            AmbientEffect.SNOW -> drawSnow(particles, sec)
            AmbientEffect.KARAKKAZE -> drawKarakkaze(particles, sec)
            AmbientEffect.SAKURA -> drawPetals(particles, sec, sakura = true)
            AmbientEffect.LEAVES -> drawPetals(particles, sec, sakura = false)
            AmbientEffect.CLEAR_NIGHT -> drawStars(particles, sec)
            AmbientEffect.CLEAR_DAY, AmbientEffect.CLOUDY -> drawSoftGlow(particles, sec, cloudy = effect == AmbientEffect.CLOUDY)
            AmbientEffect.OFF -> Unit
        }
    }
}

private fun DrawScope.drawRain(particles: List<Particle>, sec: Float, storm: Boolean) {
    val w = size.width
    val h = size.height
    if (storm) {
        val cycle = sec % 9f
        if (cycle in 0.0f..0.14f || cycle in 0.22f..0.30f) {
            drawRect(Color.White.copy(alpha = 0.09f))
        }
    }
    val slant = if (storm) 0.24f else 0.14f
    for (p in particles) {
        val progress = (p.y + sec * (0.85f + p.speed * 0.75f)) % 1.15f - 0.08f
        val px = ((p.x + progress * slant) % 1.1f - 0.05f) * w
        val py = progress * h
        val len = (18f + p.size * 22f) * (h / 720f)
        drawLine(
            color = Color(0xFF9EC5FF).copy(alpha = p.alpha * 0.55f),
            start = Offset(px, py),
            end = Offset(px + len * slant, py + len),
            strokeWidth = (1.2f + p.size * 1.1f),
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawSnow(particles: List<Particle>, sec: Float) {
    val w = size.width
    val h = size.height
    for (p in particles) {
        val py = ((p.y + sec * (0.06f + p.speed * 0.08f)) % 1.08f - 0.04f) * h
        val sway = sin(sec * (0.8f + p.speed * 0.6f) + p.phase) * (18f + p.size * 16f)
        val px = (((p.x + sec * 0.012f * p.drift) % 1f + 1f) % 1f) * w + sway
        val r = (2.2f + p.size * 3.8f) * (h / 720f)
        drawCircle(
            color = Color(0xFFEAF4FF).copy(alpha = p.alpha * 0.72f),
            radius = r,
            center = Offset(px, py),
        )
    }
}

private fun DrawScope.drawKarakkaze(particles: List<Particle>, sec: Float) {
    val w = size.width
    val h = size.height
    val scale = h / 720f
    // Gusty horizontal wind streaks sweeping right-to-left or left-to-right (west-to-east).
    for (i in particles.indices) {
        val p = particles[i]
        if (i < 10) {
            val progress = (p.x + sec * (0.42f + p.speed * 0.45f)) % 1.45f - 0.25f
            val x0 = progress * w
            val y0 = (0.08f + p.y * 0.84f) * h
            val len = (110f + p.size * 170f) * scale
            val wave = sin(sec * 2.2f + p.phase) * 14f * scale
            val path = Path().apply {
                moveTo(x0, y0)
                quadraticTo(x0 + len * 0.5f, y0 + wave, x0 + len, y0 - wave * 0.6f)
            }
            val fade = sin(((progress + 0.25f) / 1.45f).coerceIn(0f, 1f) * PI.toFloat())
            drawPath(
                path = path,
                color = Color(0xFFCDE2FF).copy(alpha = (0.10f + p.alpha * 0.22f) * fade),
                style = Stroke(width = (1.5f + p.size * 1.4f) * scale, cap = StrokeCap.Round),
            )
        } else {
            // Crisp blowing winter dust / frost specks carried by the gust.
            val px = ((p.x + sec * (0.28f + p.speed * 0.35f)) % 1.15f - 0.07f) * w
            val py = (p.y * h + sin(sec * 2.8f + p.phase) * 18f * scale + sec * 24f * scale) % h
            drawCircle(
                color = Color(0xFFD8E9FF).copy(alpha = p.alpha * 0.42f),
                radius = (1.5f + p.size * 2.0f) * scale,
                center = Offset(px, py),
            )
        }
    }
}

private fun DrawScope.drawPetals(particles: List<Particle>, sec: Float, sakura: Boolean) {
    val w = size.width
    val h = size.height
    val scale = h / 720f
    val colors = if (sakura) {
        listOf(Color(0xFFFFC1DC), Color(0xFFFFDAE9), Color(0xFFF6A8C9))
    } else {
        listOf(Color(0xFFE87A3E), Color(0xFFD94F30), Color(0xFFEBB44B))
    }
    for (p in particles) {
        val py = ((p.y + sec * (0.07f + p.speed * 0.07f)) % 1.12f - 0.06f) * h
        val px = ((p.x + sec * (0.05f + p.speed * 0.04f)) % 1.12f - 0.06f) * w +
            sin(sec * 1.7f + p.phase) * 24f * scale
        val r = (4.5f + p.size * 4.5f) * scale
        val tilt = cos(sec * 2.4f + p.phase)
        val c = colors[p.tint % colors.size].copy(alpha = p.alpha * 0.72f)
        drawOval(
            color = c,
            topLeft = Offset(px - r, py - r * (0.45f + 0.35f * kotlin.math.abs(tilt))),
            size = androidx.compose.ui.geometry.Size(r * 2f, r * (0.9f + 0.7f * kotlin.math.abs(tilt))),
        )
    }
}

private fun DrawScope.drawStars(particles: List<Particle>, sec: Float) {
    val w = size.width
    val h = size.height
    val scale = h / 720f
    for (p in particles) {
        val twinkle = 0.35f + 0.65f * ((sin(sec * (0.9f + p.speed * 1.2f) + p.phase) + 1f) * 0.5f)
        drawCircle(
            color = Color(0xFFE5ECFF).copy(alpha = p.alpha * twinkle * 0.65f),
            radius = (1.1f + p.size * 1.7f) * scale,
            center = Offset(p.x * w, p.y * h * 0.72f),
        )
    }
}

private fun DrawScope.drawSoftGlow(particles: List<Particle>, sec: Float, cloudy: Boolean) {
    val w = size.width
    val h = size.height
    val scale = h / 720f
    val color = if (cloudy) Color(0xFFAAB8D0) else Color(0xFFFFE7B0)
    for (p in particles) {
        val py = (((p.y - sec * (0.015f + p.speed * 0.015f)) % 1f) + 1f) % 1f * h
        val px = p.x * w + sin(sec * 0.6f + p.phase) * 14f * scale
        val r = (if (cloudy) 18f else 4f + p.size * 5f) * scale
        drawCircle(
            brush = Brush.radialGradient(
                listOf(color.copy(alpha = p.alpha * (if (cloudy) 0.07f else 0.25f)), Color.Transparent),
                center = Offset(px, py),
                radius = r,
            ),
            radius = r,
            center = Offset(px, py),
        )
    }
}
