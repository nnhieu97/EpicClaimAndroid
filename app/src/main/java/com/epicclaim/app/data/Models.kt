package com.epicclaim.app.data

enum class SearchStrategy(val key: String, val label: String) {
    ALL("all", "Tất cả (Weekly + Promotion)"),
    WEEKLY("weekly", "Chỉ Free hàng tuần (Weekly)"),
    PROMOTION("promotion", "Chỉ giảm giá 100% (Catalog)")
    ;

    companion object {
        fun fromKey(key: String?): SearchStrategy =
            entries.firstOrNull { it.key == key } ?: ALL
    }
}

enum class ClaimStatus(val label: String) {
    CLAIMED("Đã nhận"),
    ALREADY_OWNED("Đã sở hữu"),
    NEEDS_CAPTCHA("Cần Captcha"),
    MANUAL_PENDING("Chờ nhận Chrome"),
    NEEDS_LOGIN("Cần đăng nhập"),
    FAILED("Thất bại")
}

enum class RunStatus(val label: String) {
    IDLE("Chưa chạy"),
    RUNNING("Đang chạy..."),
    SUCCESS("Hoàn tất"),
    ACTION_REQUIRED("Cần thao tác"),
    ERROR("Lỗi")
}

enum class LogLevel {
    INFO,
    SUCCESS,
    WARN,
    ERROR
}

data class AppSettings(
    val scheduleEnabled: Boolean = true,
    val scheduleIntervalHours: Int = 24,
    val searchStrategy: SearchStrategy = SearchStrategy.ALL,
    val countryCode: String = "VN",
    val blacklistedGames: String = "",
    val autoAcceptEula: Boolean = true,
    val useHeadlessWebViewClaim: Boolean = true,
    val telegramToken: String = "",
    val telegramChatId: String = "",
    val telegramTopicId: String = "",
    val telegramApiUrl: String = "https://api.telegram.org",
    val notifyWhenNoGames: Boolean = false
) {
    fun parsedBlacklist(): Set<String> =
        blacklistedGames.split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

    fun hasTelegramConfigured(): Boolean =
        telegramToken.isNotBlank() && telegramChatId.isNotBlank()
}

data class OfferInfo(
    val offerId: String,
    val offerNamespace: String,
    val productName: String,
    val productSlug: String? = null
) {
    fun storeUrl(): String {
        val slug = productSlug?.trim('/')?.takeIf { it.isNotEmpty() }
        return if (slug != null) {
            "https://store.epicgames.com/en-US/p/$slug"
        } else {
            "https://store.epicgames.com/en-US/free-games"
        }
    }
}

data class ClaimedGameRecord(
    val offerId: String,
    val offerNamespace: String,
    val title: String,
    val productSlug: String?,
    val status: ClaimStatus,
    val message: String,
    val timestampMs: Long
)

data class RunSummary(
    val lastRunMs: Long = 0L,
    val status: RunStatus = RunStatus.IDLE,
    val message: String = "Chưa có lần chạy nào",
    val foundCount: Int = 0,
    val claimedCount: Int = 0,
    val pendingCheckoutUrl: String? = null
)

data class LogEntry(
    val timestampMs: Long,
    val level: LogLevel,
    val message: String
)

data class EpicAccountInfo(
    val isLoggedIn: Boolean,
    val hasPersistentSession: Boolean,
    val accountId: String?,
    val displayName: String?,
    val eg1ExpiresAtMs: Long?
)
