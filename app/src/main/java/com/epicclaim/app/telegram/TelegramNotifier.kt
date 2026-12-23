package com.epicclaim.app.telegram

import com.epicclaim.app.data.AppSettings
import com.epicclaim.app.data.OfferInfo
import com.epicclaim.app.epic.EpicConstants
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class TelegramNotifier(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    data class SendResult(val success: Boolean, val errorMessage: String? = null)

    fun sendTestMessage(settings: AppSettings): SendResult {
        val text = buildString {
            append("🤖 <b>EpicClaim Android</b>\n")
            append("Kết nối Telegram Bot thành công!\n")
            append("Ứng dụng sẽ tự động kiểm tra và nhận game miễn phí hàng ngày cho bạn.")
        }
        return sendHtmlMessage(settings, text)
    }

    fun sendClaimedGamesNotification(
        settings: AppSettings,
        accountLabel: String,
        claimedGames: List<OfferInfo>,
        failedGames: List<Pair<OfferInfo, String>>,
        manualOnly: Boolean = false
    ): SendResult {
        val text = buildString {
            append("🎮 <b>EpicClaim - Báo cáo nhận game miễn phí</b>\n")
            append("👤 Tài khoản: <code>${escapeHtml(accountLabel)}</code>\n\n")
            if (claimedGames.isNotEmpty()) {
                append("✅ <b>Đã nhận thành công (${claimedGames.size}):</b>\n")
                for (game in claimedGames) {
                    append("• <a href=\"${escapeHtml(game.storeUrl())}\">${escapeHtml(game.productName)}</a>\n")
                }
            }
            if (failedGames.isNotEmpty()) {
                if (claimedGames.isNotEmpty()) append("\n")
                if (manualOnly) {
                    append("🛒 <b>Game miễn phí chưa nhận (${failedGames.size}) — Mở Chrome để nhận:</b>\n")
                } else {
                    append("❌ <b>Nhận thất bại / Bị chặn (${failedGames.size}) — Nhận thủ công:</b>\n")
                }
                for ((game, reason) in failedGames) {
                    val manualUrl = EpicConstants.buildBatchCheckoutUrl(listOf(game))
                    append("• <b>${escapeHtml(game.productName)}</b> — <i>${escapeHtml(reason)}</i>\n")
                    append("  👉 <a href=\"${escapeHtml(manualUrl)}\">Mở link nhận thủ công</a>\n")
                }
                if (failedGames.size > 1) {
                    val batchUrl = EpicConstants.buildBatchCheckoutUrl(failedGames.map { it.first })
                    append("\n🔗 <a href=\"${escapeHtml(batchUrl)}\">Nhận tất cả ${failedGames.size} game trong 1 link</a>")
                }
            }
        }
        return sendHtmlMessage(settings, text)
    }

    fun sendNoNewGamesNotification(settings: AppSettings, accountLabel: String): SendResult {
        val text = buildString {
            append("ℹ️ <b>EpicClaim</b>\n")
            append("👤 Tài khoản: <code>${escapeHtml(accountLabel)}</code>\n")
            append("Hôm nay không có game miễn phí mới nào chưa sở hữu.")
        }
        return sendHtmlMessage(settings, text)
    }

    fun sendActionRequiredNotification(
        settings: AppSettings,
        accountLabel: String,
        reasonTitle: String,
        detail: String,
        checkoutUrl: String?
    ): SendResult {
        val text = buildString {
            append("⚠️ <b>EpicClaim cần bạn hỗ trợ</b>\n")
            append("👤 Tài khoản: <code>${escapeHtml(accountLabel)}</code>\n")
            append("📌 <b>${escapeHtml(reasonTitle)}</b>\n")
            append("${escapeHtml(detail)}\n")
            if (!checkoutUrl.isNullOrBlank()) {
                append("\n🔗 <a href=\"${escapeHtml(checkoutUrl)}\">Mở link nhận game thủ công</a>")
            }
        }
        return sendHtmlMessage(settings, text)
    }

    fun sendErrorNotification(settings: AppSettings, errorDetail: String): SendResult {
        val text = buildString {
            append("❌ <b>EpicClaim gặp lỗi</b>\n")
            append("<code>${escapeHtml(errorDetail.take(600))}</code>")
        }
        return sendHtmlMessage(settings, text)
    }

    fun sendHtmlMessage(settings: AppSettings, htmlText: String): SendResult {
        if (!settings.hasTelegramConfigured()) {
            return SendResult(false, "Chưa cấu hình Telegram Bot Token hoặc Chat ID")
        }
        val baseUrl = settings.telegramApiUrl.trimEnd('/')
        val url = "$baseUrl/bot${settings.telegramToken}/sendMessage"

        val payload = JSONObject().apply {
            put("chat_id", settings.telegramChatId)
            put("text", htmlText)
            put("parse_mode", "HTML")
            put("disable_web_page_preview", true)
            settings.telegramTopicId.toIntOrNull()?.let { topicId ->
                put("message_thread_id", topicId)
            }
        }

        return try {
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    SendResult(true)
                } else {
                    val desc = try {
                        JSONObject(body).optString("description", body)
                    } catch (_: Exception) {
                        body
                    }
                    SendResult(false, "HTTP ${response.code}: $desc")
                }
            }
        } catch (e: Exception) {
            SendResult(false, e.message ?: "Lỗi kết nối Telegram")
        }
    }

    private fun escapeHtml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}
