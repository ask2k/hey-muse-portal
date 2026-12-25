package io.github.pgodlews.heymuse

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

data class WeatherInfo(
    val location: String,
    val tempC: Double,
    val maxC: Double,
    val minC: Double,
    val rainProb: Int,
    val windMs: Double,
    val weatherCode: Int,
    val labelJa: String,
    val icon: String,
    val updatedAtMs: Long,
)

data class NewsItem(
    val category: String,
    val title: String,
)

data class BatteryInfo(
    val percent: Int = -1,
    val charging: Boolean = false,
    val pluggedAc: Boolean = false,
)

data class ScheduleInfo(
    val items: List<String> = emptyList(),
    val status: String = "",
    val updatedAtMs: Long = 0L,
)

data class UsageInfo(
    val planName: String = "無料プラン",
    val usedPercent: Int = -1,
    val resetDate: String = "",
    val extraUsedPercent: Int = -1,
    val extraRemaining: String = "",
    val updatedAtMs: Long = 0L,
)

data class DashboardState(
    val weather: WeatherInfo? = null,
    val weatherError: String = "",
    val newsByCategory: Map<String, List<NewsItem>> = emptyMap(),
    val battery: BatteryInfo = BatteryInfo(),
    val schedule: ScheduleInfo = ScheduleInfo(),
    val usage: UsageInfo = UsageInfo(),
)

/**
 * Fetches and holds ambient dashboard data: Open-Meteo weather (m/s wind), Yahoo! News Japan RSS
 * (top-picks, entertainment, sports), device battery status, Muse workspace schedule & token usage.
 */
object DashboardStore {
    private const val TAG = "HeyMuseDash"
    private const val WEATHER_INTERVAL_MS = 20 * 60_000L
    private const val NEWS_INTERVAL_MS = 15 * 60_000L
    private const val SCHEDULE_INTERVAL_MS = 5 * 60_000L
    private const val USAGE_INTERVAL_MS = 5 * 60_000L

    val NEWS_CATEGORIES = listOf("主要", "エンタメ", "スポーツ")

    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    @Volatile private var started = false
    @Volatile private var running = false
    private lateinit var appContext: Context
    private var batteryReceiver: BroadcastReceiver? = null
    private var lastWeatherAt = 0L
    private var lastNewsAt = 0L
    private var lastScheduleAt = 0L
    private var lastUsageAt = 0L

    fun start(ctx: Context) {
        if (started) return
        started = true
        running = true
        appContext = ctx.applicationContext
        registerBattery()
        thread(name = "dashboard-loop", isDaemon = true) {
            while (running) {
                val now = System.currentTimeMillis()
                if (now - lastWeatherAt >= WEATHER_INTERVAL_MS) {
                    lastWeatherAt = now
                    fetchWeatherNow()
                }
                if (now - lastNewsAt >= NEWS_INTERVAL_MS) {
                    lastNewsAt = now
                    fetchNewsNow()
                }
                if (now - lastScheduleAt >= SCHEDULE_INTERVAL_MS) {
                    lastScheduleAt = now
                    fetchScheduleNow()
                }
                if (now - lastUsageAt >= USAGE_INTERVAL_MS) {
                    lastUsageAt = now
                    fetchUsageNow()
                }
                try {
                    Thread.sleep(15_000L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    fun refreshWeather() {
        if (!started) return
        lastWeatherAt = System.currentTimeMillis()
        thread(name = "dash-weather", isDaemon = true) { fetchWeatherNow() }
    }

    fun refreshNews() {
        if (!started) return
        lastNewsAt = System.currentTimeMillis()
        thread(name = "dash-news", isDaemon = true) { fetchNewsNow() }
    }

    fun refreshSchedule(delayMs: Long = 0L) {
        if (!started) return
        lastScheduleAt = System.currentTimeMillis()
        thread(name = "dash-schedule", isDaemon = true) {
            if (delayMs > 0L) runCatching { Thread.sleep(delayMs) }
            fetchScheduleNow()
        }
    }

    fun refreshUsage(delayMs: Long = 0L) {
        if (!started) return
        lastUsageAt = System.currentTimeMillis()
        thread(name = "dash-usage", isDaemon = true) {
            if (delayMs > 0L) runCatching { Thread.sleep(delayMs) }
            fetchUsageNow()
        }
    }

    private fun registerBattery() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                intent?.let { updateBattery(it) }
            }
        }
        batteryReceiver = receiver
        val sticky = runCatching {
            appContext.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        sticky?.let { updateBattery(it) }
    }

    private fun updateBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) (level * 100 / scale).coerceIn(0, 100) else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged != 0
        val pluggedAc = plugged == BatteryManager.BATTERY_PLUGGED_AC
        _state.update { it.copy(battery = BatteryInfo(pct, charging, pluggedAc)) }
    }

    private fun fetchWeatherNow() {
        val s = runCatching { Assistant.settings }.getOrNull() ?: return
        val lat = s.weatherLat.toDoubleOrNull() ?: 35.0990
        val lon = s.weatherLon.toDoubleOrNull() ?: 138.9027
        val loc = s.weatherLocation.ifBlank { "静岡県駿東郡清水町" }
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                "&current=temperature_2m,weather_code,wind_speed_10m" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&wind_speed_unit=ms&timezone=Asia%%2FTokyo&forecast_days=1",
            lat, lon,
        )
        runCatching {
            val body = httpGet(url)
            val root = JSONObject(body)
            val cur = root.getJSONObject("current")
            val daily = root.getJSONObject("daily")
            val temp = cur.getDouble("temperature_2m")
            val code = cur.getInt("weather_code")
            val wind = cur.optDouble("wind_speed_10m", 0.0)
            val maxT = daily.getJSONArray("temperature_2m_max").getDouble(0)
            val minT = daily.getJSONArray("temperature_2m_min").getDouble(0)
            val rainProb = daily.getJSONArray("precipitation_probability_max").optInt(0, 0)
            val (icon, label) = describeWmo(code)
            val info = WeatherInfo(
                location = loc,
                tempC = temp,
                maxC = maxT,
                minC = minT,
                rainProb = rainProb,
                windMs = wind,
                weatherCode = code,
                labelJa = label,
                icon = icon,
                updatedAtMs = System.currentTimeMillis(),
            )
            _state.update { it.copy(weather = info, weatherError = "") }
            Log.i(TAG, "weather updated: $loc $label ${temp}C rain=$rainProb% wind=${wind}m/s code=$code")
        }.onFailure { e ->
            Log.w(TAG, "weather fetch failed: ${e.message}")
            _state.update { it.copy(weatherError = "天気取得エラー") }
        }
    }

    private fun fetchNewsNow() {
        val feeds = listOf(
            "主要" to "https://news.yahoo.co.jp/rss/topics/top-picks.xml",
            "エンタメ" to "https://news.yahoo.co.jp/rss/topics/entertainment.xml",
            "スポーツ" to "https://news.yahoo.co.jp/rss/topics/sports.xml",
        )
        val map = LinkedHashMap<String, List<NewsItem>>()
        var total = 0
        for ((cat, url) in feeds) {
            val list = runCatching { parseRssTitles(httpGet(url), cat, limit = 6) }
                .onFailure { Log.w(TAG, "news fetch failed ($cat): ${it.message}") }
                .getOrDefault(emptyList())
            if (list.isNotEmpty()) {
                map[cat] = list
                total += list.size
            }
        }
        if (total > 0) {
            _state.update { it.copy(newsByCategory = map) }
            Log.i(TAG, "news updated: $total items across ${map.size} categories")
        }
    }

    private fun normalizeVmPath(path: String): String {
        val trimmed = path.trim().trimStart('/')
        return when {
            trimmed.startsWith("home/hatch/") -> trimmed.removePrefix("home/hatch/")
            !trimmed.startsWith("workspace/") && trimmed.isNotEmpty() -> "workspace/$trimmed"
            else -> trimmed
        }
    }

    private fun fetchScheduleNow() {
        val s = runCatching { Assistant.settings }.getOrNull() ?: return
        val path = normalizeVmPath(s.schedulePath)
        if (path.isEmpty()) {
            _state.update { it.copy(schedule = ScheduleInfo(emptyList(), "予定ファイル未設定", System.currentTimeMillis())) }
            return
        }
        if (!Assistant.state.value.status.online) return
        val result = Assistant.readWorkspaceText(path)
        if (result.isSuccess) {
            val text = result.getOrDefault("")
            val lines = parseScheduleLines(text)
            val status = if (lines.isEmpty()) "予定はまだ登録されていません" else ""
            _state.update { it.copy(schedule = ScheduleInfo(lines, status, System.currentTimeMillis())) }
            Log.i(TAG, "schedule updated from $path: ${lines.size} items")
        } else {
            val msg = result.exceptionOrNull()?.message ?: ""
            val status = when {
                msg.contains("404") -> "「Hey Muse」で予定を伝えると表示されます"
                else -> "予定を読み込み中…"
            }
            Log.d(TAG, "schedule read ($path): $msg")
            _state.update { cur ->
                if (cur.schedule.items.isEmpty()) cur.copy(schedule = ScheduleInfo(emptyList(), status, cur.schedule.updatedAtMs))
                else cur
            }
        }
    }

    private fun fetchUsageNow() {
        val s = runCatching { Assistant.settings }.getOrNull() ?: return
        val path = normalizeVmPath(s.usagePath)
        if (path.isEmpty() || !Assistant.state.value.status.online) return
        val result = Assistant.readWorkspaceText(path)
        if (result.isSuccess) {
            val raw = result.getOrDefault("").trim()
            runCatching {
                // Tolerate optional markdown code fences around JSON.
                val start = raw.indexOf('{')
                val end = raw.lastIndexOf('}')
                val jsonStr = if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
                val o = JSONObject(jsonStr)
                val info = UsageInfo(
                    planName = o.optString("plan_name", "無料プラン").ifBlank { "無料プラン" },
                    usedPercent = if (o.has("used_percent")) o.optDouble("used_percent", -1.0).toInt().coerceIn(0, 100) else -1,
                    resetDate = o.optString("reset_date", ""),
                    extraUsedPercent = if (o.has("extra_used_percent")) o.optDouble("extra_used_percent", -1.0).toInt().coerceIn(0, 100) else -1,
                    extraRemaining = o.optString("extra_remaining", ""),
                    updatedAtMs = System.currentTimeMillis(),
                )
                _state.update { it.copy(usage = info) }
                Log.i(TAG, "usage updated: ${info.planName} ${info.usedPercent}% reset=${info.resetDate}")
            }.onFailure { e ->
                Log.w(TAG, "usage parse failed ($path): ${e.message}")
            }
        } else {
            Log.d(TAG, "usage read ($path): ${result.exceptionOrNull()?.message}")
        }
    }

    private fun parseScheduleLines(markdown: String): List<String> {
        val out = mutableListOf<String>()
        for (rawLine in markdown.lines()) {
            val t = rawLine.trim()
            if (t.isEmpty()) continue
            if (t.startsWith("#") || t.startsWith("---") || t.startsWith("===")) continue
            val cleaned = when {
                t.startsWith("- [x] ", ignoreCase = true) || t.startsWith("* [x] ", ignoreCase = true) ->
                    "☑ " + t.substring(6).trim()
                t.startsWith("- [ ] ") || t.startsWith("* [ ] ") ->
                    "☐ " + t.substring(6).trim()
                t.startsWith("- ") || t.startsWith("* ") || t.startsWith("・") ->
                    "・" + t.substring(1).trim().removePrefix("- ").removePrefix("* ").trim()
                else -> "・$t"
            }
            if (cleaned.length > 1) out += cleaned
            if (out.size >= 8) break
        }
        return out
    }

    private fun parseRssTitles(xml: String, category: String, limit: Int): List<NewsItem> {
        val out = mutableListOf<NewsItem>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))
        var inItem = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && out.size < limit) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name
                    if (name == "item") inItem = true
                    else if (inItem && name == "title") {
                        val title = parser.nextText().trim()
                        if (title.isNotEmpty()) out += NewsItem(category, title)
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "item") inItem = false
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "HeyMuse-MeePet/1.0")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun describeWmo(code: Int): Pair<String, String> = when (code) {
        0 -> "☀" to "快晴"
        1 -> "🌤" to "晴れ"
        2 -> "⛅" to "晴れ時々曇り"
        3 -> "☁" to "曇り"
        45, 48 -> "🌫" to "霧"
        51, 53, 55 -> "🌦" to "霧雨"
        56, 57 -> "🌧" to "氷雨"
        61 -> "🌦" to "小雨"
        63 -> "🌧" to "雨"
        65 -> "🌧" to "強い雨"
        66, 67 -> "🌧" to "みぞれ"
        71 -> "🌨" to "小雪"
        73 -> "❄" to "雪"
        75 -> "❄" to "大雪"
        77 -> "🌨" to "雪あられ"
        80, 81, 82 -> "🌧" to "にわか雨"
        85, 86 -> "❄" to "にわか雪"
        95, 96, 99 -> "⛈" to "雷雨"
        else -> "🌤" to "天気($code)"
    }
}
