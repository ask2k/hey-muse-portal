package io.github.pgodlews.heymuse

import android.content.Context
import android.content.SharedPreferences
import android.os.Build

/**
 * What the owner chooses, kept in the app's private preferences. The Muse SDK token and the speech
 * key are secrets: they never go into a log or onto the screen in full.
 */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var sdkToken: String
        get() = prefs.getString("sdk_token", "") ?: ""
        set(v) = prefs.edit().putString("sdk_token", v.trim()).apply()

    /** What the Muse app calls this Portal. */
    var displayName: String
        get() = prefs.getString("display_name", null) ?: defaultDisplayName()
        set(v) = prefs.edit().putString("display_name", v.trim().ifEmpty { defaultDisplayName() }).apply()

    /** [BUILT_IN], or one of the cloud voices. */
    var voice: String
        get() = prefs.getString("voice", BUILT_IN) ?: BUILT_IN
        set(v) = prefs.edit().putString("voice", v).apply()

    var speechKey: String
        get() = prefs.getString("speech_key", "") ?: ""
        set(v) = prefs.edit().putString("speech_key", v.trim()).apply()

    /** An OpenAI-style endpoint, like https://api.openai.com/v1; empty is OpenAI's. */
    var speechBase: String
        get() = prefs.getString("speech_base", "") ?: ""
        set(v) = prefs.edit().putString("speech_base", v.trim()).apply()

    /** Empty is gpt-4o-mini-tts. */
    var speechModel: String
        get() = prefs.getString("speech_model", "") ?: ""
        set(v) = prefs.edit().putString("speech_model", v.trim()).apply()

    /** How to say it, for a model that takes directions, like "warmly, and not too fast". */
    var speechStyle: String
        get() = prefs.getString("speech_style", "") ?: ""
        set(v) = prefs.edit().putString("speech_style", v.trim()).apply()

    /** "Hey Muse" starts a live call with Muse, in Muse's own voice, rather than a voice note. */
    var conversation: Boolean
        get() = prefs.getBoolean("conversation", true)
        set(v) = prefs.edit().putBoolean("conversation", v).apply()

    /** Calls are video calls: Muse's avatar talks on screen. Voice-only calls when Muse won't. */
    var videoCall: Boolean
        get() = prefs.getBoolean("video_call", true)
        set(v) = prefs.edit().putBoolean("video_call", v).apply()

    /** Outside a call, answers are spoken in Muse's own voice when Muse gives it. */
    var museVoice: Boolean
        get() = prefs.getBoolean("muse_voice", true)
        set(v) = prefs.edit().putBoolean("muse_voice", v).apply()

    /** Show the owner's own Muse, as the Muse app does, fetched from their Muse. */
    var myMuse: Boolean
        get() = prefs.getBoolean("my_muse", true)
        set(v) = prefs.edit().putBoolean("my_muse", v).apply()

    var wakeWord: Boolean
        get() = prefs.getBoolean("wake_word", true)
        set(v) = prefs.edit().putBoolean("wake_word", v).apply()

    /** 0 to 1; 0.5 is the model's trained cutoff, higher wakes more readily. */
    var sensitivity: Float
        get() = prefs.getFloat("sensitivity", defaultSensitivity())
        set(v) = prefs.edit().putFloat("sensitivity", v.coerceIn(0f, 1f)).apply()

    /**
     * Whether the microphone goes through the Portal's own voice processing (beamforming, noise
     * suppression and echo cancellation in the DSP), or comes raw.
     */
    var voiceProcessing: Boolean
        get() = prefs.getBoolean("voice_processing", true)
        set(v) = prefs.edit().putBoolean("voice_processing", v).apply()

    /** Software microphone gain multiplier (1f = off). */
    var micGain: Float
        get() = prefs.getFloat("mic_gain", defaultMicGain())
        set(v) = prefs.edit().putFloat("mic_gain", v.coerceIn(1f, 32f)).apply()

    /** Always-on ambient dashboard mode (clock, weather, news, Muse schedule). */
    var dashboardMode: Boolean
        get() = prefs.getBoolean("dashboard_mode", true)
        set(v) = prefs.edit().putBoolean("dashboard_mode", v).apply()

    var weatherLocation: String
        get() = prefs.getString("weather_location", "静岡県駿東郡清水町") ?: "静岡県駿東郡清水町"
        set(v) = prefs.edit().putString("weather_location", v.trim().ifEmpty { "静岡県駿東郡清水町" }).apply()

    var weatherLat: String
        get() = prefs.getString("weather_lat", "35.0990") ?: "35.0990"
        set(v) = prefs.edit().putString("weather_lat", v.trim()).apply()

    var weatherLon: String
        get() = prefs.getString("weather_lon", "138.9027") ?: "138.9027"
        set(v) = prefs.edit().putString("weather_lon", v.trim()).apply()

    /** JMA (気象庁) forecast codes: 220000 = 静岡県, 220030 = 東部 */
    var jmaOfficeCode: String
        get() = prefs.getString("jma_office_code", "220000") ?: "220000"
        set(v) = prefs.edit().putString("jma_office_code", v.trim()).apply()

    var jmaAreaCode: String
        get() = prefs.getString("jma_area_code", "220030") ?: "220030"
        set(v) = prefs.edit().putString("jma_area_code", v.trim()).apply()

    /** Workspace file path on Muse for today's schedule & reminders. */
    var schedulePath: String
        get() = prefs.getString("schedule_path", DEFAULT_SCHEDULE_PATH) ?: DEFAULT_SCHEDULE_PATH
        set(v) = prefs.edit().putString("schedule_path", v.trim()).apply()

    /** Workspace file path on Muse for token usage JSON. */
    var usagePath: String
        get() = prefs.getString("usage_path", DEFAULT_USAGE_PATH) ?: DEFAULT_USAGE_PATH
        set(v) = prefs.edit().putString("usage_path", v.trim()).apply()

    /** Workspace file path on Muse for busy status JSON. */
    var statusPath: String
        get() = prefs.getString("status_path", DEFAULT_STATUS_PATH) ?: DEFAULT_STATUS_PATH
        set(v) = prefs.edit().putString("status_path", v.trim()).apply()

    /** Workspace file path on Muse for visual/text choice card JSON. */
    var choicePath: String
        get() = prefs.getString("choice_path", DEFAULT_CHOICE_PATH) ?: DEFAULT_CHOICE_PATH
        set(v) = prefs.edit().putString("choice_path", v.trim()).apply()

    /** Last choice card id that was answered or dismissed. */
    var dismissedChoiceId: String
        get() = prefs.getString("dismissed_choice_id", "") ?: ""
        set(v) = prefs.edit().putString("dismissed_choice_id", v).apply()

    /** auto, clear, rain, snow, wind, sakura, leaves, off */
    var weatherEffectMode: String
        get() = prefs.getString("weather_effect_mode", "auto") ?: "auto"
        set(v) = prefs.edit().putString("weather_effect_mode", v).apply()

    /** Automatic night screen dimming. */
    var nightDimEnabled: Boolean
        get() = prefs.getBoolean("night_dim_enabled", true)
        set(v) = prefs.edit().putBoolean("night_dim_enabled", v).apply()

    var nightDimStartHour: Int
        get() = prefs.getInt("night_dim_start_hour", 23).coerceIn(0, 23)
        set(v) = prefs.edit().putInt("night_dim_start_hour", v.coerceIn(0, 23)).apply()

    var nightDimEndHour: Int
        get() = prefs.getInt("night_dim_end_hour", 6).coerceIn(0, 23)
        set(v) = prefs.edit().putInt("night_dim_end_hour", v.coerceIn(0, 23)).apply()

    /** 0 = mild, 1 = normal, 2 = deep */
    var nightDimLevel: Int
        get() = prefs.getInt("night_dim_level", 1).coerceIn(0, 2)
        set(v) = prefs.edit().putInt("night_dim_level", v.coerceIn(0, 2)).apply()

    /** Muse voice volume multiplier (0..100%). Applied on top of master STREAM_MUSIC volume. */
    var museVolume: Int
        get() = prefs.getInt("muse_volume", 100).coerceIn(0, 100)
        set(v) = prefs.edit().putInt("muse_volume", v.coerceIn(0, 100)).apply()

    /** Media (future YouTube / music) volume multiplier (0..100%). Applied on top of master volume. */
    var mediaVolume: Int
        get() = prefs.getInt("media_volume", 100).coerceIn(0, 100)
        set(v) = prefs.edit().putInt("media_volume", v.coerceIn(0, 100)).apply()

    var startOnBoot: Boolean
        get() = prefs.getBoolean("start_on_boot", true)
        set(v) = prefs.edit().putBoolean("start_on_boot", v).apply()

    /** Bring the app to the front when the wake word is heard while it is in the background. */
    var openOnWake: Boolean
        get() = prefs.getBoolean("open_on_wake", true)
        set(v) = prefs.edit().putBoolean("open_on_wake", v).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", false)
        set(v) = prefs.edit().putBoolean("keep_screen_on", v).apply()

    /** Whether answers are written on the screen as well as spoken. */
    var captions: Boolean
        get() = prefs.getBoolean("captions", true)
        set(v) = prefs.edit().putBoolean("captions", v).apply()

    /** The voice that will actually speak: without a key there is no endpoint to ask. */
    val effectiveVoice: String
        get() = if (speechKey.isEmpty()) BUILT_IN else voice

    companion object {
        const val BUILT_IN = "builtin"
        const val DEFAULT_SCHEDULE_PATH = "workspace/dashboard/today.md"
        const val DEFAULT_USAGE_PATH = "workspace/dashboard/usage.json"
        const val DEFAULT_STATUS_PATH = "workspace/dashboard/status.json"
        const val DEFAULT_CHOICE_PATH = "workspace/dashboard/choice.json"

        fun isMeePet(): Boolean =
            Build.MODEL.equals("MeePet", ignoreCase = true) || Build.DEVICE.equals("MeePet", ignoreCase = true)

        fun defaultMicGain(): Float = 1f

        fun defaultSensitivity(): Float = if (isMeePet()) 1.0f else 0.5f

        fun defaultDisplayName(): String = when (Build.DEVICE.lowercase()) {
            "ohana", "alohaplus" -> "Portal+"
            "aloha" -> "Portal"
            "cipher" -> "Portal+"
            "omni" -> "Portal"
            "atlas" -> "Portal Mini"
            "terry" -> "Portal Go"
            "ripley" -> "Portal TV"
            "meepet" -> "MeePet"
            else -> "Portal"
        }
    }
}
