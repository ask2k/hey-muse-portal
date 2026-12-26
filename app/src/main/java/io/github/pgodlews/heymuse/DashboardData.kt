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
    val detailJa: String = "",
    val source: String = "Open-Meteo",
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

data class BusyStatusInfo(
    val busy: Boolean = false,
    val task: String = "",
    val kind: String = "",
    val startedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
)

data class ChoiceOption(
    val label: String,
    val desc: String = "",
    val imagePath: String = "",
    val reply: String = "",
    val localImagePath: String = "",
)

data class ChoiceInfo(
    val id: String = "",
    val title: String = "",
    val options: List<ChoiceOption> = emptyList(),
    val dismissed: Boolean = false,
    val updatedAtMs: Long = 0L,
)

data class DashboardState(
    val weather: WeatherInfo? = null,
    val weatherError: String = "",
    val newsByCategory: Map<String, List<NewsItem>> = emptyMap(),
    val battery: BatteryInfo = BatteryInfo(),
    val schedule: ScheduleInfo = ScheduleInfo(),
    val usage: UsageInfo = UsageInfo(),
    val busyStatus: BusyStatusInfo = BusyStatusInfo(),
    val choice: ChoiceInfo? = null,
    val doneToast: String = "",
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
    private const val STATUS_INTERVAL_MS = 15_000L
    private const val CHOICE_INTERVAL_MS = 20_000L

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
    private var lastStatusAt = 0L
    private var lastChoiceAt = 0L
    private var lastChoiceId = ""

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
                if (now - lastStatusAt >= STATUS_INTERVAL_MS) {
                    lastStatusAt = now
                    fetchStatusNow()
                }
                if (now - lastChoiceAt >= CHOICE_INTERVAL_MS) {
                    lastChoiceAt = now
                    fetchChoiceNow()
                }
                try {
                    Thread.sleep(5_000L)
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

    fun refreshStatus(delayMs: Long = 0L) {
        if (!started) return
        lastStatusAt = System.currentTimeMillis()
        thread(name = "dash-status", isDaemon = true) {
            if (delayMs > 0L) runCatching { Thread.sleep(delayMs) }
            fetchStatusNow()
        }
    }

    fun refreshChoice(delayMs: Long = 0L) {
        if (!started) return
        lastChoiceAt = System.currentTimeMillis()
        thread(name = "dash-choice", isDaemon = true) {
            if (delayMs > 0L) runCatching { Thread.sleep(delayMs) }
            fetchChoiceNow()
        }
    }

    fun dismissChoice() {
        val cur = _state.value.choice ?: return
        runCatching { Assistant.settings.dismissedChoiceId = cur.id }
        _state.update { it.copy(choice = cur.copy(dismissed = true)) }
    }

    fun reopenChoice() {
        val cur = _state.value.choice ?: return
        _state.update { it.copy(choice = cur.copy(dismissed = false)) }
    }

    fun clearDoneToast() {
        _state.update { it.copy(doneToast = "") }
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
            val (wmoIcon, wmoLabel) = describeWmo(code)
            var icon = wmoIcon
            var label = wmoLabel
            var detail = ""
            var finalRainProb = rainProb
            var source = "Open-Meteo"

            // Hybrid: enrich Japanese forecast text/icons/pop from JMA (気象庁) when available.
            val jma = fetchJmaForecast(s.jmaOfficeCode, s.jmaAreaCode)
            if (jma != null) {
                icon = jma.icon
                label = jma.label
                detail = jma.detail
                if (jma.maxPop != null) finalRainProb = jma.maxPop
                source = "JMA(${jma.code})+OM"
            }

            val info = WeatherInfo(
                location = loc,
                tempC = temp,
                maxC = maxT,
                minC = minT,
                rainProb = finalRainProb,
                windMs = wind,
                weatherCode = code,
                labelJa = label,
                icon = icon,
                detailJa = detail,
                source = source,
                updatedAtMs = System.currentTimeMillis(),
            )
            _state.update { it.copy(weather = info, weatherError = "") }
            Log.i(TAG, "weather updated [$source]: $loc $label ($detail) ${temp}C rain=$finalRainProb% wind=${wind}m/s wmo=$code")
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

    private fun extractJsonObject(raw: String): JSONObject {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        val jsonStr = if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
        return JSONObject(jsonStr)
    }

    private fun fetchStatusNow() {
        val s = runCatching { Assistant.settings }.getOrNull() ?: return
        val path = normalizeVmPath(s.statusPath)
        if (path.isEmpty() || !Assistant.state.value.status.online) return
        val result = Assistant.readWorkspaceText(path)
        if (result.isFailure) {
            return
        }
        runCatching {
            val o = extractJsonObject(result.getOrDefault(""))
            val busy = o.optBoolean("busy", false)
            val task = o.optString("task", "").trim()
            val kind = o.optString("kind", "").trim().lowercase(Locale.US)
            val rawStarted = o.optLong("started_at", 0L)
            val startedMs = when {
                rawStarted <= 0L -> if (busy) (_state.value.busyStatus.takeIf { it.busy }?.startedAtMs ?: System.currentTimeMillis()) else 0L
                rawStarted < 10_000_000_000L -> rawStarted * 1000L // seconds -> ms
                else -> rawStarted
            }
            val prevBusy = _state.value.busyStatus.busy
            val info = BusyStatusInfo(busy, task, kind, startedMs, System.currentTimeMillis())
            _state.update { it.copy(busyStatus = info) }
            if (prevBusy && !busy) {
                Log.i(TAG, "busy finished -> notify & refresh choice/schedule/usage")
                runCatching { Sound.play(appContext, R.raw.wake_chime) }
                _state.update { it.copy(doneToast = "お待たせ！処理が完了しました") }
                refreshChoice(delayMs = 800L)
                refreshSchedule(delayMs = 1200L)
                refreshUsage(delayMs = 1800L)
            } else if (busy && !prevBusy) {
                Log.i(TAG, "busy started: $task (kind=$kind)")
            }
        }.onFailure { e ->
            Log.w(TAG, "status parse failed ($path): ${e.message}")
        }
    }

    private fun fetchChoiceNow() {
        val s = runCatching { Assistant.settings }.getOrNull() ?: return
        val path = normalizeVmPath(s.choicePath)
        if (path.isEmpty() || !Assistant.state.value.status.online) return
        val result = Assistant.readWorkspaceText(path)
        if (result.isFailure) return
        runCatching {
            val o = extractJsonObject(result.getOrDefault(""))
            val arr = o.optJSONArray("options") ?: return@runCatching
            if (arr.length() == 0) return@runCatching
            val id = o.optString("id", "").ifBlank {
                o.optString("title", "") + ":" + arr.length() + ":" + arr.optJSONObject(0)?.optString("label", "")
            }
            if (id == lastChoiceId && _state.value.choice != null) return@runCatching
            val title = o.optString("title", "どちらがいいですか？")
            val cacheDir = java.io.File(appContext.cacheDir, "choice_imgs").apply { mkdirs() }
            val opts = mutableListOf<ChoiceOption>()
            for (i in 0 until minOf(arr.length(), 4)) {
                val item = arr.optJSONObject(i) ?: continue
                val label = item.optString("label", "").trim()
                if (label.isEmpty()) continue
                val desc = item.optString("desc", "").trim()
                val reply = item.optString("reply", label).trim().ifEmpty { label }
                val imgPath = item.optString("image", "").trim()
                var localPath = ""
                if (imgPath.isNotEmpty()) {
                    val normImg = normalizeVmPath(imgPath)
                    val imgRes = Assistant.readWorkspaceBytes(normImg, 12 shl 20)
                    if (imgRes.isSuccess) {
                        val bytes = imgRes.getOrNull()
                        if (bytes != null && bytes.isNotEmpty()) {
                            val ext = normImg.substringAfterLast('.', "png").lowercase(Locale.US)
                                .takeIf { it in listOf("png", "jpg", "jpeg", "webp") } ?: "png"
                            val safeName = "opt_${id.hashCode()}_$i.$ext"
                            val f = java.io.File(cacheDir, safeName)
                            f.writeBytes(bytes)
                            localPath = f.absolutePath
                            Log.i(TAG, "choice image saved: $safeName (${bytes.size} bytes)")
                        }
                    } else {
                        Log.w(TAG, "choice image read failed ($normImg): ${imgRes.exceptionOrNull()?.message}")
                    }
                }
                opts += ChoiceOption(label, desc, imgPath, reply, localPath)
            }
            if (opts.isEmpty()) return@runCatching
            lastChoiceId = id
            val dismissed = (s.dismissedChoiceId == id)
            _state.update {
                it.copy(choice = ChoiceInfo(id, title, opts, dismissed, System.currentTimeMillis()))
            }
            Log.i(TAG, "choice updated: id=$id title=$title options=${opts.size} dismissed=$dismissed")
        }.onFailure { e ->
            Log.w(TAG, "choice parse failed ($path): ${e.message}")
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

    private data class JmaForecast(
        val code: String,
        val icon: String,
        val label: String,
        val detail: String,
        val maxPop: Int?,
    )

    private fun fetchJmaForecast(officeCode: String, areaCode: String): JmaForecast? {
        if (officeCode.isBlank() || areaCode.isBlank()) return null
        return runCatching {
            val url = "https://www.jma.go.jp/bosai/forecast/data/forecast/$officeCode.json"
            val arr = org.json.JSONArray(httpGet(url))
            val today = arr.getJSONObject(0)
            val timeSeries = today.getJSONArray("timeSeries")

            // timeSeries[0]: weatherCodes & Japanese forecast text
            val ts0 = timeSeries.getJSONObject(0)
            val areas0 = ts0.getJSONArray("areas")
            var target0: JSONObject? = null
            for (i in 0 until areas0.length()) {
                val a = areas0.getJSONObject(i)
                if (a.getJSONObject("area").optString("code") == areaCode) {
                    target0 = a
                    break
                }
            }
            if (target0 == null && areas0.length() > 0) target0 = areas0.getJSONObject(0)
            if (target0 == null) return null

            val wCode = target0.getJSONArray("weatherCodes").optString(0, "")
            val rawText = target0.getJSONArray("weathers").optString(0, "")
                .replace('　', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            val (jmaIcon, jmaLabel) = describeJmaCode(wCode, rawText)
            val detail = extractJmaDetail(rawText)

            // timeSeries[1]: today's precipitation probabilities (6h slots)
            var maxPop: Int? = null
            if (timeSeries.length() > 1) {
                val ts1 = timeSeries.getJSONObject(1)
                val times1 = ts1.getJSONArray("timeDefines")
                val todayPrefix = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.JAPAN).format(java.util.Date())
                val areas1 = ts1.getJSONArray("areas")
                var target1: JSONObject? = null
                for (i in 0 until areas1.length()) {
                    val a = areas1.getJSONObject(i)
                    if (a.getJSONObject("area").optString("code") == areaCode) {
                        target1 = a
                        break
                    }
                }
                if (target1 != null && target1.has("pops")) {
                    val pops = target1.getJSONArray("pops")
                    for (i in 0 until minOf(pops.length(), times1.length())) {
                        val t = times1.optString(i, "")
                        if (t.startsWith(todayPrefix)) {
                            val p = pops.optString(i, "").toIntOrNull()
                            if (p != null) {
                                maxPop = if (maxPop == null) p else maxOf(maxPop!!, p)
                            }
                        }
                    }
                }
            }
            JmaForecast(wCode, jmaIcon, jmaLabel, detail, maxPop)
        }.onFailure { e ->
            Log.w(TAG, "JMA forecast fetch failed: ${e.message}")
        }.getOrNull()
    }

    private fun extractJmaDetail(rawText: String): String {
        val idx = rawText.indexOf("所により")
        if (idx >= 0) return rawText.substring(idx).replace(" ", "")
        return ""
    }

    fun describeJmaCode(code: String, fallbackText: String): Pair<String, String> = when (code) {
        // 100s: Sunny
        "100" -> "☀" to "晴れ"
        "101" -> "☀⛅" to "晴時々曇"
        "102" -> "☀🌦" to "晴一時雨"
        "103" -> "☀🌦" to "晴時々雨"
        "104" -> "☀🌨" to "晴一時雪"
        "105" -> "☀🌨" to "晴時々雪"
        "110" -> "☀→☁" to "晴のち曇"
        "111" -> "☀→☁" to "晴のち曇"
        "112" -> "☀→🌧" to "晴のち雨"
        "113" -> "☀→🌧" to "晴のち雨"
        "114" -> "☀→🌧" to "晴のち雨"
        "115" -> "☀→❄" to "晴のち雪"
        "116" -> "☀→❄" to "晴のち雪"
        "117" -> "☀→❄" to "晴のち雪"
        "118" -> "☀→🌧" to "晴のち雨か雪"
        "119" -> "☀→⛈" to "晴のち雷雨"
        // 200s: Cloudy
        "200" -> "☁" to "曇り"
        "201" -> "☁🌤" to "曇時々晴"
        "202" -> "☁🌦" to "曇一時雨"
        "203" -> "☁🌧" to "曇時々雨"
        "204" -> "☁🌨" to "曇一時雪"
        "205" -> "☁❄" to "曇時々雪"
        "206" -> "☁🌦" to "曇一時雨"
        "207" -> "☁🌧" to "曇時々雨"
        "208" -> "☁⛈" to "曇一時雷雨"
        "209" -> "🌫" to "霧"
        "210" -> "☁→☀" to "曇のち晴"
        "211" -> "☁→☀" to "曇のち晴"
        "212" -> "☁→🌧" to "曇のち雨"
        "213" -> "☁→🌧" to "曇のち雨"
        "214" -> "☁→🌧" to "曇のち雨"
        "215" -> "☁→❄" to "曇のち雪"
        "216" -> "☁→❄" to "曇のち雪"
        "217" -> "☁→❄" to "曇のち雪"
        "218" -> "☁→🌧" to "曇のち雨か雪"
        "219" -> "☁→⛈" to "曇のち雷雨"
        "220" -> "☁→🌧" to "曇時々雨"
        "222" -> "☁→🌧" to "曇時々雨"
        // 300s: Rain
        "300" -> "🌧" to "雨"
        "301" -> "🌧☀" to "雨時々晴"
        "302" -> "🌧☁" to "雨時々止む"
        "303" -> "🌧❄" to "雨時々雪"
        "304" -> "🌧" to "雨か雪"
        "308" -> "⛈" to "大雨・暴風雨"
        "311" -> "🌧→☀" to "雨のち晴"
        "313" -> "🌧→☁" to "雨のち曇"
        "314" -> "🌧→❄" to "雨のち雪"
        "315" -> "🌧→❄" to "雨のち雪"
        "316" -> "🌧→☀" to "雨のち晴"
        "317" -> "🌧→☁" to "雨のち曇"
        // 400s: Snow
        "400" -> "❄" to "雪"
        "401" -> "❄☀" to "雪時々晴"
        "402" -> "❄☁" to "雪時々止む"
        "403" -> "❄🌧" to "雪時々雨"
        "411" -> "❄→☀" to "雪のち晴"
        "413" -> "❄→☁" to "雪のち曇"
        "414" -> "❄→🌧" to "雪のち雨"
        else -> {
            val short = fallbackText.replace(" ", "").take(8).ifEmpty { "天気($code)" }
            val fallbackIcon = when {
                code.startsWith("1") -> "☀"
                code.startsWith("2") -> "☁"
                code.startsWith("3") -> "🌧"
                code.startsWith("4") -> "❄"
                else -> "🌤"
            }
            fallbackIcon to short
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
