package com.epicclaim.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class AppPreferences private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("epicclaim_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _runSummary = MutableStateFlow(loadRunSummary())
    val runSummary: StateFlow<RunSummary> = _runSummary.asStateFlow()

    private val _gameHistory = MutableStateFlow(loadGameHistory())
    val gameHistory: StateFlow<List<ClaimedGameRecord>> = _gameHistory.asStateFlow()

    private val _logs = MutableStateFlow(loadLogs())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun updateSettings(newSettings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_SCHEDULE_ENABLED, newSettings.scheduleEnabled)
            .putInt(KEY_SCHEDULE_INTERVAL_HOURS, newSettings.scheduleIntervalHours)
            .putString(KEY_SEARCH_STRATEGY, newSettings.searchStrategy.key)
            .putString(KEY_COUNTRY_CODE, newSettings.countryCode.trim().uppercase())
            .putString(KEY_BLACKLISTED_GAMES, newSettings.blacklistedGames)
            .putBoolean(KEY_AUTO_ACCEPT_EULA, newSettings.autoAcceptEula)
            .putBoolean(KEY_USE_HEADLESS_WEBVIEW_CLAIM, newSettings.useHeadlessWebViewClaim)
            .putString(KEY_TELEGRAM_TOKEN, newSettings.telegramToken.trim())
            .putString(KEY_TELEGRAM_CHAT_ID, newSettings.telegramChatId.trim())
            .putString(KEY_TELEGRAM_TOPIC_ID, newSettings.telegramTopicId.trim())
            .putString(
                KEY_TELEGRAM_API_URL,
                newSettings.telegramApiUrl.trim().ifEmpty { "https://api.telegram.org" }
            )
            .putBoolean(KEY_NOTIFY_WHEN_NO_GAMES, newSettings.notifyWhenNoGames)
            .apply()
        _settings.value = loadSettings()
    }

    fun updateRunSummary(summary: RunSummary) {
        prefs.edit()
            .putLong(KEY_LAST_RUN_MS, summary.lastRunMs)
            .putString(KEY_LAST_RUN_STATUS, summary.status.name)
            .putString(KEY_LAST_RUN_MESSAGE, summary.message)
            .putInt(KEY_LAST_FOUND_COUNT, summary.foundCount)
            .putInt(KEY_LAST_CLAIMED_COUNT, summary.claimedCount)
            .putString(KEY_PENDING_CHECKOUT_URL, summary.pendingCheckoutUrl)
            .apply()
        _runSummary.value = summary
    }

    @Synchronized
    fun recordGameResult(record: ClaimedGameRecord) {
        val current = loadGameHistory().toMutableList()
        current.removeAll { it.offerId == record.offerId && it.offerNamespace == record.offerNamespace }
        current.add(0, record)
        val trimmed = current.take(MAX_HISTORY)
        val array = JSONArray()
        for (item in trimmed) {
            array.put(
                JSONObject().apply {
                    put("offerId", item.offerId)
                    put("offerNamespace", item.offerNamespace)
                    put("title", item.title)
                    put("productSlug", item.productSlug ?: JSONObject.NULL)
                    put("status", item.status.name)
                    put("message", item.message)
                    put("timestampMs", item.timestampMs)
                }
            )
        }
        prefs.edit().putString(KEY_GAME_HISTORY, array.toString()).apply()
        _gameHistory.value = trimmed
    }

    @Synchronized
    fun appendLog(level: LogLevel, message: String) {
        val current = loadLogs().toMutableList()
        current.add(0, LogEntry(System.currentTimeMillis(), level, message))
        val trimmed = current.take(MAX_LOGS)
        val array = JSONArray()
        for (entry in trimmed) {
            array.put(
                JSONObject().apply {
                    put("timestampMs", entry.timestampMs)
                    put("level", entry.level.name)
                    put("message", entry.message)
                }
            )
        }
        prefs.edit().putString(KEY_LOGS, array.toString()).apply()
        _logs.value = trimmed
    }

    @Synchronized
    fun clearLogs() {
        prefs.edit().remove(KEY_LOGS).apply()
        _logs.value = emptyList()
    }

    private fun loadSettings(): AppSettings = AppSettings(
        scheduleEnabled = prefs.getBoolean(KEY_SCHEDULE_ENABLED, true),
        scheduleIntervalHours = prefs.getInt(KEY_SCHEDULE_INTERVAL_HOURS, 24),
        searchStrategy = SearchStrategy.fromKey(prefs.getString(KEY_SEARCH_STRATEGY, "all")),
        countryCode = prefs.getString(KEY_COUNTRY_CODE, "VN") ?: "VN",
        blacklistedGames = prefs.getString(KEY_BLACKLISTED_GAMES, "") ?: "",
        autoAcceptEula = prefs.getBoolean(KEY_AUTO_ACCEPT_EULA, true),
        useHeadlessWebViewClaim = prefs.getBoolean(KEY_USE_HEADLESS_WEBVIEW_CLAIM, true),
        telegramToken = prefs.getString(KEY_TELEGRAM_TOKEN, "") ?: "",
        telegramChatId = prefs.getString(KEY_TELEGRAM_CHAT_ID, "") ?: "",
        telegramTopicId = prefs.getString(KEY_TELEGRAM_TOPIC_ID, "") ?: "",
        telegramApiUrl = prefs.getString(KEY_TELEGRAM_API_URL, "https://api.telegram.org")
            ?: "https://api.telegram.org",
        notifyWhenNoGames = prefs.getBoolean(KEY_NOTIFY_WHEN_NO_GAMES, false)
    )

    private fun loadRunSummary(): RunSummary {
        val statusName = prefs.getString(KEY_LAST_RUN_STATUS, RunStatus.IDLE.name)
        val status = RunStatus.entries.firstOrNull { it.name == statusName } ?: RunStatus.IDLE
        return RunSummary(
            lastRunMs = prefs.getLong(KEY_LAST_RUN_MS, 0L),
            status = status,
            message = prefs.getString(KEY_LAST_RUN_MESSAGE, "Chưa có lần chạy nào")
                ?: "Chưa có lần chạy nào",
            foundCount = prefs.getInt(KEY_LAST_FOUND_COUNT, 0),
            claimedCount = prefs.getInt(KEY_LAST_CLAIMED_COUNT, 0),
            pendingCheckoutUrl = prefs.getString(KEY_PENDING_CHECKOUT_URL, null)
        )
    }

    private fun loadGameHistory(): List<ClaimedGameRecord> {
        val raw = prefs.getString(KEY_GAME_HISTORY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val statusName = obj.optString("status", ClaimStatus.FAILED.name)
                    val status = ClaimStatus.entries.firstOrNull { it.name == statusName }
                        ?: ClaimStatus.FAILED
                    add(
                        ClaimedGameRecord(
                            offerId = obj.getString("offerId"),
                            offerNamespace = obj.getString("offerNamespace"),
                            title = obj.getString("title"),
                            productSlug = obj.optString("productSlug").takeIf { it.isNotEmpty() && it != "null" },
                            status = status,
                            message = obj.optString("message", ""),
                            timestampMs = obj.optLong("timestampMs", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadLogs(): List<LogEntry> {
        val raw = prefs.getString(KEY_LOGS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val levelName = obj.optString("level", LogLevel.INFO.name)
                    val level = LogLevel.entries.firstOrNull { it.name == levelName } ?: LogLevel.INFO
                    add(
                        LogEntry(
                            timestampMs = obj.optLong("timestampMs", 0L),
                            level = level,
                            message = obj.optString("message", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val MAX_HISTORY = 50
        private const val MAX_LOGS = 120

        private const val KEY_SCHEDULE_ENABLED = "schedule_enabled"
        private const val KEY_SCHEDULE_INTERVAL_HOURS = "schedule_interval_hours"
        private const val KEY_SEARCH_STRATEGY = "search_strategy"
        private const val KEY_COUNTRY_CODE = "country_code"
        private const val KEY_BLACKLISTED_GAMES = "blacklisted_games"
        private const val KEY_AUTO_ACCEPT_EULA = "auto_accept_eula"
        private const val KEY_USE_HEADLESS_WEBVIEW_CLAIM = "use_headless_webview_claim"
        private const val KEY_TELEGRAM_TOKEN = "telegram_token"
        private const val KEY_TELEGRAM_CHAT_ID = "telegram_chat_id"
        private const val KEY_TELEGRAM_TOPIC_ID = "telegram_topic_id"
        private const val KEY_TELEGRAM_API_URL = "telegram_api_url"
        private const val KEY_NOTIFY_WHEN_NO_GAMES = "notify_when_no_games"

        private const val KEY_LAST_RUN_MS = "last_run_ms"
        private const val KEY_LAST_RUN_STATUS = "last_run_status"
        private const val KEY_LAST_RUN_MESSAGE = "last_run_message"
        private const val KEY_LAST_FOUND_COUNT = "last_found_count"
        private const val KEY_LAST_CLAIMED_COUNT = "last_claimed_count"
        private const val KEY_PENDING_CHECKOUT_URL = "pending_checkout_url"
        private const val KEY_GAME_HISTORY = "game_history"
        private const val KEY_LOGS = "logs"

        @Volatile
        private var instance: AppPreferences? = null

        fun getInstance(context: Context): AppPreferences =
            instance ?: synchronized(this) {
                instance ?: AppPreferences(context).also { instance = it }
            }
    }
}
