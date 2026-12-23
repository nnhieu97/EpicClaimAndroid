package com.epicclaim.app.epic

import android.content.Context
import com.epicclaim.app.data.AppPreferences
import com.epicclaim.app.data.AppSettings
import com.epicclaim.app.data.ClaimStatus
import com.epicclaim.app.data.ClaimedGameRecord
import com.epicclaim.app.data.LogLevel
import com.epicclaim.app.data.OfferInfo
import com.epicclaim.app.data.RunStatus
import com.epicclaim.app.data.RunSummary
import com.epicclaim.app.data.SearchStrategy
import com.epicclaim.app.telegram.TelegramNotifier
import com.epicclaim.app.worker.NotificationHelper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class EpicFreeGamesClient(
    private val context: Context,
    private val prefs: AppPreferences = AppPreferences.getInstance(context),
    private val telegram: TelegramNotifier = TelegramNotifier()
) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun log(level: LogLevel, msg: String) {
        prefs.appendLog(level, msg)
    }

    suspend fun runClaimCycle(): RunSummary {
        val settings = prefs.settings.value
        val startedAt = System.currentTimeMillis()
        prefs.updateRunSummary(
            prefs.runSummary.value.copy(
                lastRunMs = startedAt,
                status = RunStatus.RUNNING,
                message = "Đang kiểm tra phiên đăng nhập & game miễn phí..."
            )
        )
        log(LogLevel.INFO, "Bắt đầu chu kỳ kiểm tra game miễn phí Epic Games")

        val runner = HeadlessWebViewRunner(context)
        try {
            if (!CookieSessionHelper.hasPersistentSessionCookie() &&
                !CookieSessionHelper.isEg1Valid(bufferMs = 30_000L)
            ) {
                return handleNeedsLogin(settings, startedAt, "Chưa có phiên đăng nhập Epic Games")
            }

            log(LogLevel.INFO, "Đang làm mới phiên Epic Store trong WebView nền...")
            val sessionOk = runner.ensureStoreAndSessionCompat { detail ->
                log(LogLevel.WARN, detail)
            }
            if (!sessionOk) {
                return handleNeedsLogin(
                    settings,
                    startedAt,
                    "Phiên đăng nhập Epic Games đã hết hạn. Vui lòng đăng nhập lại."
                )
            }

            val accountInfo = CookieSessionHelper.getAccountInfo()
            val accountLabel = accountInfo.displayName ?: accountInfo.accountId ?: "Epic Account"
            log(LogLevel.SUCCESS, "Phiên hợp lệ ($accountLabel)")

            if (settings.autoAcceptEula) {
                checkAndAcceptEulaBestEffort(accountInfo.accountId)
            }

            val allFreeGames = discoverFreeGames(runner, settings)
            log(LogLevel.INFO, "Tìm thấy ${allFreeGames.size} game miễn phí hợp lệ trên Store")

            val purchasableGames = mutableListOf<OfferInfo>()
            for (offer in allFreeGames) {
                val canBuy = try {
                    canPurchase(runner, offer.offerId, offer.offerNamespace)
                } catch (e: Exception) {
                    log(LogLevel.WARN, "Không kiểm tra được sở hữu '${offer.productName}': ${e.message}")
                    false
                }
                if (canBuy) {
                    purchasableGames.add(offer)
                } else {
                    log(LogLevel.INFO, "Đã sở hữu hoặc chưa đủ điều kiện: ${offer.productName}")
                }
            }

            if (purchasableGames.isEmpty()) {
                val msg = if (allFreeGames.isEmpty()) {
                    "Không có game miễn phí nào đang phát hành."
                } else {
                    "Tất cả ${allFreeGames.size} game miễn phí hiện tại đã có trong thư viện."
                }
                log(LogLevel.INFO, msg)
                if (settings.notifyWhenNoGames && settings.hasTelegramConfigured()) {
                    telegram.sendNoNewGamesNotification(settings, accountLabel)
                }
                val summary = RunSummary(
                    lastRunMs = System.currentTimeMillis(),
                    status = RunStatus.SUCCESS,
                    message = msg,
                    foundCount = allFreeGames.size,
                    claimedCount = 0,
                    pendingCheckoutUrl = null
                )
                prefs.updateRunSummary(summary)
                return summary
            }

            log(
                LogLevel.INFO,
                "Có ${purchasableGames.size} game chưa nhận: ${purchasableGames.joinToString { it.productName }}"
            )

            if (!settings.useHeadlessWebViewClaim) {
                log(
                    LogLevel.INFO,
                    "Đã tắt tự động nhận qua WebView ẩn — chuẩn bị link mở Chrome cho ${purchasableGames.size} game."
                )
                val manualPairs = purchasableGames.map { it to "Chờ mở Chrome để nhận" }
                for (offer in purchasableGames) {
                    prefs.recordGameResult(
                        ClaimedGameRecord(
                            offerId = offer.offerId,
                            offerNamespace = offer.offerNamespace,
                            title = offer.productName,
                            productSlug = offer.productSlug,
                            status = ClaimStatus.MANUAL_PENDING,
                            message = "Chờ nhận thủ công trên Chrome",
                            timestampMs = System.currentTimeMillis()
                        )
                    )
                }
                if (settings.hasTelegramConfigured()) {
                    val tgRes = telegram.sendClaimedGamesNotification(
                        settings = settings,
                        accountLabel = accountLabel,
                        claimedGames = emptyList(),
                        failedGames = manualPairs,
                        manualOnly = true
                    )
                    if (!tgRes.success) {
                        log(LogLevel.WARN, "Gửi Telegram thất bại: ${tgRes.errorMessage}")
                    } else {
                        log(LogLevel.INFO, "Đã gửi thông báo Telegram")
                    }
                }
                val manualCheckoutUrl = EpicConstants.buildBatchCheckoutUrl(purchasableGames)
                val names = purchasableGames.joinToString { it.productName }
                val detail = "Có ${purchasableGames.size} game chưa nhận (đã tắt WebView ẩn): $names"
                NotificationHelper.showActionRequiredNotification(
                    context = context,
                    title = "EpicClaim có game miễn phí chưa nhận",
                    message = "Chạm để mở Chrome nhận: $names",
                    targetUrl = manualCheckoutUrl
                )
                val summary = RunSummary(
                    lastRunMs = System.currentTimeMillis(),
                    status = RunStatus.ACTION_REQUIRED,
                    message = detail,
                    foundCount = purchasableGames.size,
                    claimedCount = 0,
                    pendingCheckoutUrl = manualCheckoutUrl
                )
                prefs.updateRunSummary(summary)
                return summary
            }

            val claimed = mutableListOf<OfferInfo>()
            val failed = mutableListOf<Pair<OfferInfo, String>>()
            val needsCaptchaOffers = mutableListOf<OfferInfo>()
            var needsLoginTriggered = false

            for ((index, offer) in purchasableGames.withIndex()) {
                val outcome = runner.claimOffer(offer) { stepMsg ->
                    log(LogLevel.INFO, stepMsg)
                }
                when (outcome) {
                    is ClaimOutcome.Claimed -> {
                        val verifiedOwned = verifyNowOwned(runner, offer)
                        if (verifiedOwned) {
                            log(LogLevel.SUCCESS, "Đã nhận & xác minh sở hữu: ${offer.productName}")
                        } else {
                            log(LogLevel.SUCCESS, "Đã hoàn tất nhận game: ${offer.productName}")
                        }
                        claimed.add(offer)
                        prefs.recordGameResult(
                            ClaimedGameRecord(
                                offerId = offer.offerId,
                                offerNamespace = offer.offerNamespace,
                                title = offer.productName,
                                productSlug = offer.productSlug,
                                status = ClaimStatus.CLAIMED,
                                message = "Đã nhận thành công",
                                timestampMs = System.currentTimeMillis()
                            )
                        )
                    }
                    is ClaimOutcome.NeedsCaptcha -> {
                        log(LogLevel.WARN, "Gặp Captcha khi nhận: ${offer.productName}")
                        needsCaptchaOffers.add(offer)
                        failed.add(offer to "Bị chặn bởi Captcha")
                        prefs.recordGameResult(
                            ClaimedGameRecord(
                                offerId = offer.offerId,
                                offerNamespace = offer.offerNamespace,
                                title = offer.productName,
                                productSlug = offer.productSlug,
                                status = ClaimStatus.NEEDS_CAPTCHA,
                                message = "Cần xác minh Captcha",
                                timestampMs = System.currentTimeMillis()
                            )
                        )
                    }
                    is ClaimOutcome.NeedsLogin -> {
                        needsLoginTriggered = true
                        val remaining = purchasableGames.drop(index)
                        for (rem in remaining) {
                            failed.add(rem to "Phiên đăng nhập hết hạn")
                            prefs.recordGameResult(
                                ClaimedGameRecord(
                                    offerId = rem.offerId,
                                    offerNamespace = rem.offerNamespace,
                                    title = rem.productName,
                                    productSlug = rem.productSlug,
                                    status = ClaimStatus.NEEDS_LOGIN,
                                    message = "Cần đăng nhập lại",
                                    timestampMs = System.currentTimeMillis()
                                )
                            )
                        }
                        log(LogLevel.WARN, "Bị yêu cầu đăng nhập lại khi thanh toán: ${offer.productName}")
                        break
                    }
                    is ClaimOutcome.Failed -> {
                        // Double-check in case order succeeded right before timeout
                        if (verifyNowOwned(runner, offer)) {
                            log(LogLevel.SUCCESS, "Xác minh đã sở hữu sau thanh toán: ${offer.productName}")
                            claimed.add(offer)
                            prefs.recordGameResult(
                                ClaimedGameRecord(
                                    offerId = offer.offerId,
                                    offerNamespace = offer.offerNamespace,
                                    title = offer.productName,
                                    productSlug = offer.productSlug,
                                    status = ClaimStatus.CLAIMED,
                                    message = "Đã nhận thành công",
                                    timestampMs = System.currentTimeMillis()
                                )
                            )
                        } else {
                            log(LogLevel.ERROR, "Nhận thất bại '${offer.productName}': ${outcome.reason}")
                            failed.add(offer to outcome.reason)
                            prefs.recordGameResult(
                                ClaimedGameRecord(
                                    offerId = offer.offerId,
                                    offerNamespace = offer.offerNamespace,
                                    title = offer.productName,
                                    productSlug = offer.productSlug,
                                    status = ClaimStatus.FAILED,
                                    message = outcome.reason,
                                    timestampMs = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
            }

            if (claimed.isNotEmpty()) {
                NotificationHelper.showClaimedNotification(context, claimed.map { it.productName })
            }

            if (claimed.isNotEmpty() || failed.isNotEmpty()) {
                if (settings.hasTelegramConfigured()) {
                    val tgRes = telegram.sendClaimedGamesNotification(
                        settings = settings,
                        accountLabel = accountLabel,
                        claimedGames = claimed,
                        failedGames = failed
                    )
                    if (!tgRes.success) {
                        log(LogLevel.WARN, "Gửi Telegram thất bại: ${tgRes.errorMessage}")
                    } else {
                        log(LogLevel.INFO, "Đã gửi thông báo Telegram")
                    }
                }
            }

            if (needsLoginTriggered) {
                val manualUrl = EpicConstants.buildBatchCheckoutUrl(failed.map { it.first })
                return handleNeedsLogin(
                    settings,
                    startedAt,
                    "Phiên đăng nhập hết hạn khi thanh toán. Vui lòng mở app đăng nhập lại.",
                    checkoutUrl = manualUrl,
                    sendTelegram = false
                )
            }

            val failedOffers = failed.map { it.first }
            val manualCheckoutUrl = if (failedOffers.isNotEmpty()) {
                EpicConstants.buildBatchCheckoutUrl(failedOffers)
            } else {
                null
            }

            if (needsCaptchaOffers.isNotEmpty()) {
                val names = needsCaptchaOffers.joinToString { it.productName }
                val detail = "Cần xác minh Captcha để nhận: $names"
                NotificationHelper.showActionRequiredNotification(
                    context = context,
                    title = "EpicClaim cần giải Captcha",
                    message = detail,
                    targetUrl = manualCheckoutUrl
                )
                val summary = RunSummary(
                    lastRunMs = System.currentTimeMillis(),
                    status = RunStatus.ACTION_REQUIRED,
                    message = detail,
                    foundCount = purchasableGames.size,
                    claimedCount = claimed.size,
                    pendingCheckoutUrl = manualCheckoutUrl
                )
                prefs.updateRunSummary(summary)
                return summary
            }

            val summaryMsg = when {
                claimed.isNotEmpty() && failed.isEmpty() ->
                    "Đã nhận thành công ${claimed.size} game: ${claimed.joinToString { it.productName }}"
                claimed.isNotEmpty() ->
                    "Đã nhận ${claimed.size}/${purchasableGames.size} game (${failed.size} thất bại)"
                else ->
                    "Không nhận được game nào (${failed.size} thất bại)"
            }
            val summary = RunSummary(
                lastRunMs = System.currentTimeMillis(),
                status = if (failed.isEmpty()) RunStatus.SUCCESS else RunStatus.ACTION_REQUIRED,
                message = summaryMsg,
                foundCount = purchasableGames.size,
                claimedCount = claimed.size,
                pendingCheckoutUrl = manualCheckoutUrl
            )
            prefs.updateRunSummary(summary)
            return summary
        } catch (e: Exception) {
            val errMsg = e.message ?: "Lỗi không xác định"
            log(LogLevel.ERROR, "Lỗi chu kỳ chạy: $errMsg")
            if (settings.hasTelegramConfigured()) {
                telegram.sendErrorNotification(settings, errMsg)
            }
            val summary = RunSummary(
                lastRunMs = System.currentTimeMillis(),
                status = RunStatus.ERROR,
                message = errMsg,
                foundCount = 0,
                claimedCount = 0,
                pendingCheckoutUrl = null
            )
            prefs.updateRunSummary(summary)
            return summary
        } finally {
            runner.destroy()
        }
    }

    private suspend fun HeadlessWebViewRunner.ensureStoreAndSessionCompat(
        onLog: (String) -> Unit
    ): Boolean = ensureSessionAndStorePage(onLog)

    private fun handleNeedsLogin(
        settings: AppSettings,
        startedAt: Long,
        message: String,
        checkoutUrl: String? = EpicConstants.buildLoginUrl(),
        sendTelegram: Boolean = true
    ): RunSummary {
        log(LogLevel.WARN, message)
        if (sendTelegram && settings.hasTelegramConfigured()) {
            telegram.sendActionRequiredNotification(
                settings = settings,
                accountLabel = CookieSessionHelper.getAccountInfo().displayName ?: "Epic Account",
                reasonTitle = "Cần đăng nhập Epic Games",
                detail = message,
                checkoutUrl = checkoutUrl
            )
        }
        NotificationHelper.showActionRequiredNotification(
            context = context,
            title = "EpicClaim cần đăng nhập lại",
            message = message,
            targetUrl = checkoutUrl ?: EpicConstants.buildLoginUrl()
        )
        val summary = RunSummary(
            lastRunMs = startedAt,
            status = RunStatus.ACTION_REQUIRED,
            message = message,
            foundCount = 0,
            claimedCount = 0,
            pendingCheckoutUrl = checkoutUrl
        )
        prefs.updateRunSummary(summary)
        return summary
    }

    private fun checkAndAcceptEulaBestEffort(accountId: String?) {
        val eg1 = CookieSessionHelper.getEg1TokenInfo() ?: return
        val resolvedAccountId = accountId ?: eg1.accountId ?: return
        val bearer = eg1.rawCookieValue

        for (key in EpicConstants.REQUIRED_EULAS) {
            try {
                val checkUrl = "${EpicConstants.EULA_AGREEMENTS_ENDPOINT}/$key/account/$resolvedAccountId"
                val checkReq = Request.Builder()
                    .url(checkUrl)
                    .header("Authorization", "Bearer $bearer")
                    .get()
                    .build()
                httpClient.newCall(checkReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string()?.trim().orEmpty()
                    if (body.isEmpty() || body == "null") return@use
                    val json = JSONObject(body)
                    val version = json.optInt("version", -1)
                    val locale = json.optString("locale", "en")
                    if (version > 0) {
                        val acceptUrl =
                            "${EpicConstants.EULA_AGREEMENTS_ENDPOINT}/$key/version/$version/account/$resolvedAccountId/accept?locale=${URLEncoder.encode(locale, "UTF-8")}"
                        val acceptReq = Request.Builder()
                            .url(acceptUrl)
                            .header("Authorization", "Bearer $bearer")
                            .post("".toRequestBody("application/json".toMediaType()))
                            .build()
                        httpClient.newCall(acceptReq).execute().close()
                        log(LogLevel.INFO, "Đã tự động chấp nhận EULA: $key v$version")
                    }
                }
            } catch (_: Exception) {
                // Best-effort only
            }
        }
    }

    private suspend fun discoverFreeGames(
        runner: HeadlessWebViewRunner,
        settings: AppSettings
    ): List<OfferInfo> {
        val rawOffers = when (settings.searchStrategy) {
            SearchStrategy.WEEKLY -> getWeeklyFreeGames(runner)
            SearchStrategy.PROMOTION -> getCatalogFreeGames(runner)
            SearchStrategy.ALL -> {
                val weekly = try {
                    getWeeklyFreeGames(runner)
                } catch (e: Exception) {
                    log(LogLevel.WARN, "Lỗi lấy danh sách Weekly: ${e.message}")
                    null
                }
                val catalog = try {
                    getCatalogFreeGames(runner)
                } catch (e: Exception) {
                    log(LogLevel.WARN, "Lỗi lấy danh sách Catalog: ${e.message}")
                    null
                }
                if (weekly == null && catalog == null) {
                    throw IllegalStateException("Cả hai API tìm game miễn phí đều thất bại")
                }
                ((weekly ?: emptyList()) + (catalog ?: emptyList()))
                    .distinctBy { it.offerId }
            }
        }

        val blacklist = settings.parsedBlacklist()
        val country = settings.countryCode.trim().uppercase()

        val validated = mutableListOf<OfferInfo>()
        for (offer in rawOffers) {
            val valid = validateOffer(runner, offer.offerId, offer.offerNamespace, country, blacklist)
            if (valid != null) {
                validated.add(valid)
            }
        }
        return validated.distinctBy { "${it.offerNamespace}:${it.offerId}" }
    }

    private suspend fun getWeeklyFreeGames(runner: HeadlessWebViewRunner): List<OfferInfo> {
        val url = "${EpicConstants.FREE_GAMES_PROMOTIONS_ENDPOINT}?locale=en-US&country=US&allowCountries=US"
        val body = fetchJsonText(runner, url, allowOkHttpFallback = true)
        val json = JSONObject(body)
        val elements = json.optJSONObject("data")
            ?.optJSONObject("Catalog")
            ?.optJSONObject("searchStore")
            ?.optJSONArray("elements")
            ?: throw IllegalStateException("Không đọc được danh sách freeGamesPromotions")

        val nowMs = System.currentTimeMillis()
        val result = mutableListOf<OfferInfo>()

        for (i in 0 until elements.length()) {
            val el = elements.getJSONObject(i)
            val promotions = el.optJSONObject("promotions") ?: continue
            val promoGroups = promotions.optJSONArray("promotionalOffers") ?: continue
            var isFreeNow = false
            for (g in 0 until promoGroups.length()) {
                val innerOffers = promoGroups.getJSONObject(g).optJSONArray("promotionalOffers") ?: continue
                for (p in 0 until innerOffers.length()) {
                    val pOffer = innerOffers.getJSONObject(p)
                    val startMs = parseIsoUtcMs(pOffer.optString("startDate"))
                    val endMs = parseIsoUtcMs(pOffer.optString("endDate"))
                    val discountPct = pOffer.optJSONObject("discountSetting")?.optInt("discountPercentage", -1) ?: -1
                    if (startMs != null && endMs != null && startMs <= nowMs && nowMs <= endMs && discountPct == 0) {
                        isFreeNow = true
                        break
                    }
                }
                if (isFreeNow) break
            }
            if (!isFreeNow) continue

            val title = el.optString("title")
            var offerId = el.optString("id")
            var namespace = el.optString("namespace")
            val productSlug = el.optString("productSlug").takeIf { it.isNotBlank() && it != "null" }
            val offerType = el.optString("offerType").takeIf { it.isNotBlank() && it != "null" }

            var pageSlug: String? = null
            val mappings = el.optJSONObject("catalogNs")?.optJSONArray("mappings")
            if (mappings != null) {
                for (m in 0 until mappings.length()) {
                    val mapObj = mappings.getJSONObject(m)
                    if (mapObj.optString("pageType") == "productHome") {
                        pageSlug = mapObj.optString("pageSlug").takeIf { it.isNotBlank() }
                        break
                    }
                }
            }
            if (pageSlug == null) pageSlug = productSlug

            if (pageSlug != null && productSlug != null) {
                try {
                    val mapping = getPageSlugMapping(runner, pageSlug)
                    if (mapping != null) {
                        offerId = mapping.first
                        namespace = mapping.second
                    } else {
                        val cmsOffers = getCmsProduct(runner, pageSlug, offerType)
                        if (cmsOffers.isNotEmpty()) {
                            for ((cmsNs, cmsId) in cmsOffers) {
                                result.add(OfferInfo(cmsId, cmsNs, title, pageSlug))
                            }
                            continue
                        }
                    }
                } catch (_: Exception) {
                    // Fall back to element's own id & namespace
                }
            }

            result.add(OfferInfo(offerId, namespace, title, pageSlug))
        }
        return result
    }

    private suspend fun getCatalogFreeGames(runner: HeadlessWebViewRunner): List<OfferInfo> {
        val pageLimit = 1000
        val nowIso = formatIsoUtc(System.currentTimeMillis())
        var start = 0
        val allElements = mutableListOf<JSONObject>()

        val extensions = JSONObject().apply {
            put(
                "persistedQuery",
                JSONObject().apply {
                    put("version", 1)
                    put("sha256Hash", EpicConstants.HASH_SEARCH_STORE)
                }
            )
        }.toString()

        do {
            val variables = JSONObject().apply {
                put("allowCountries", "US")
                put("category", "games/edition/base|software/edition/base|editors|bundles/games")
                put("count", pageLimit)
                put("country", "US")
                put("effectiveDate", "[,$nowIso]")
                put("keywords", "")
                put("locale", "en-US")
                put("onSale", true)
                put("sortBy", "relevancy")
                put("sortDir", "DESC")
                put("start", start)
                put("tag", "")
                put("withPrice", true)
            }.toString()

            val url = buildGraphQlUrl("searchStoreQuery", variables, extensions)
            val body = fetchJsonText(runner, url, allowOkHttpFallback = false)
            val json = JSONObject(body)
            val elements = json.optJSONObject("data")
                ?.optJSONObject("Catalog")
                ?.optJSONObject("searchStore")
                ?.optJSONArray("elements")
                ?: throw IllegalStateException("Lỗi phân trang catalog searchStoreQuery")

            for (i in 0 until elements.length()) {
                allElements.add(elements.getJSONObject(i))
            }
            val keepGoing = elements.length() == pageLimit
            if (keepGoing) start += pageLimit
        } while (keepGoing)

        val seenSlugs = HashSet<String>()
        val offers = mutableListOf<OfferInfo>()
        for (el in allElements) {
            val discountPrice = el.optJSONObject("price")
                ?.optJSONObject("totalPrice")
                ?.optInt("discountPrice", -1) ?: -1
            if (discountPrice != 0) continue

            val productSlug = el.optString("productSlug").takeIf { it.isNotBlank() && it != "null" }
            val urlSlug = el.optString("urlSlug").takeIf { it.isNotBlank() && it != "null" }
            val slugKey = productSlug ?: urlSlug ?: el.optString("id")
            if (seenSlugs.add(slugKey)) {
                offers.add(
                    OfferInfo(
                        offerId = el.optString("id"),
                        offerNamespace = el.optString("namespace"),
                        productName = el.optString("title"),
                        productSlug = productSlug ?: urlSlug
                    )
                )
            }
        }
        return offers
    }

    private suspend fun getPageSlugMapping(
        runner: HeadlessWebViewRunner,
        pageSlug: String
    ): Pair<String, String>? {
        val variables = JSONObject().apply {
            put("pageSlug", pageSlug)
            put("locale", "en-US")
        }.toString()
        val extensions = JSONObject().apply {
            put(
                "persistedQuery",
                JSONObject().apply {
                    put("version", 1)
                    put("sha256Hash", EpicConstants.HASH_PAGE_SLUG_MAPPING)
                }
            )
        }.toString()

        val url = buildGraphQlUrl("getMappingByPageSlug", variables, extensions)
        val body = fetchJsonText(runner, url, allowOkHttpFallback = false)
        val mapping = JSONObject(body)
            .optJSONObject("data")
            ?.optJSONObject("StorePageMapping")
            ?.optJSONObject("mapping")
            ?: return null

        val offer = mapping.optJSONObject("mappings")?.optJSONObject("offer")
        return if (offer != null && offer.optString("id").isNotBlank()) {
            offer.getString("id") to offer.getString("namespace")
        } else {
            null
        }
    }

    private suspend fun getCmsProduct(
        runner: HeadlessWebViewRunner,
        productSlug: String,
        offerType: String?
    ): List<Pair<String, String>> {
        val isBundle = offerType == "BUNDLE"
        val itemPath = if (isBundle) "bundles" else "products"
        val url = "${EpicConstants.STORE_CONTENT}/$itemPath/$productSlug"
        val body = fetchJsonText(runner, url, allowOkHttpFallback = true)
        val json = JSONObject(body)
        val out = mutableListOf<Pair<String, String>>()
        if (isBundle) {
            val offer = json.optJSONObject("offer")
            if (offer != null && offer.optBoolean("hasOffer", false)) {
                out.add(offer.getString("namespace") to offer.getString("id"))
            }
        } else {
            val pages = json.optJSONArray("pages") ?: JSONArray()
            for (i in 0 until pages.length()) {
                val offer = pages.getJSONObject(i).optJSONObject("offer") ?: continue
                if (offer.optBoolean("hasOffer", false)) {
                    out.add(offer.getString("namespace") to offer.getString("id"))
                }
            }
        }
        return out
    }

    private suspend fun validateOffer(
        runner: HeadlessWebViewRunner,
        offerId: String,
        namespace: String,
        countryCode: String,
        blacklist: Set<String>
    ): OfferInfo? {
        val variables = JSONObject().apply {
            put("locale", "en-US")
            put("country", "US")
            put("offerId", offerId)
            put("sandboxId", namespace)
        }.toString()
        val extensions = JSONObject().apply {
            put(
                "persistedQuery",
                JSONObject().apply {
                    put("version", 1)
                    put("sha256Hash", EpicConstants.HASH_CATALOG_OFFER)
                }
            )
        }.toString()

        val url = buildGraphQlUrl("getCatalogOffer", variables, extensions)
        val body = fetchJsonText(runner, url, allowOkHttpFallback = false)
        val offer = JSONObject(body)
            .optJSONObject("data")
            ?.optJSONObject("Catalog")
            ?.optJSONObject("catalogOffer")
            ?: return null

        val discountPrice = offer.optJSONObject("price")
            ?.optJSONObject("totalPrice")
            ?.optInt("discountPrice", -1) ?: -1
        if (discountPrice != 0) return null

        if (countryCode.isNotEmpty()) {
            val countriesBlacklist = offer.optJSONArray("countriesBlacklist")
            if (countriesBlacklist != null) {
                for (i in 0 until countriesBlacklist.length()) {
                    if (countriesBlacklist.optString(i).equals(countryCode, ignoreCase = true)) {
                        return null
                    }
                }
            }
        }

        val expiryStr = offer.optString("expiryDate")
        if (expiryStr.isNotBlank() && expiryStr != "null") {
            val expiryMs = parseIsoUtcMs(expiryStr)
            if (expiryMs != null && expiryMs < System.currentTimeMillis()) return null
        }

        val title = offer.optString("title")
        if (blacklist.contains(title.trim().lowercase())) return null

        val slug = offer.optString("productSlug").takeIf { it.isNotBlank() && it != "null" }
            ?: offer.optString("urlSlug").takeIf { it.isNotBlank() && it != "null" }

        return OfferInfo(
            offerId = offer.getString("id"),
            offerNamespace = offer.getString("namespace"),
            productName = title,
            productSlug = slug
        )
    }

    private suspend fun canPurchase(
        runner: HeadlessWebViewRunner,
        offerId: String,
        namespace: String
    ): Boolean {
        val variables = JSONObject().apply {
            put(
                "offers",
                JSONArray().put(
                    JSONObject().apply {
                        put("offerId", offerId)
                        put("namespace", namespace)
                    }
                )
            )
        }.toString()
        val extensions = JSONObject().apply {
            put(
                "persistedQuery",
                JSONObject().apply {
                    put("version", 1)
                    put("sha256Hash", EpicConstants.HASH_OFFERS_VALIDATION)
                }
            )
        }.toString()

        val url = buildGraphQlUrl("getOffersValidation", variables, extensions)
        val body = fetchJsonText(runner, url, allowOkHttpFallback = false)
        val json = JSONObject(body)
        if (json.has("errors")) {
            val errMsg = json.optJSONArray("errors")
                ?.optJSONObject(0)
                ?.optString("message", "GraphQL validation error")
            throw IllegalStateException(errMsg)
        }
        val validations = json.optJSONObject("data")
            ?.optJSONObject("Entitlements")
            ?.optJSONObject("cartOffersValidation")
            ?: return false

        val hasMissingPrereq = (validations.optJSONArray("missingPrerequisites")?.length() ?: 0) > 0
        val hasConflicts = (validations.optJSONArray("conflictingOffers")?.length() ?: 0) > 0
        val hasFullyOwned = (validations.optJSONArray("fullyOwnedOffers")?.length() ?: 0) > 0
        val hasPartial = (validations.optJSONArray("unablePartiallyUpgradeOffers")?.length() ?: 0) > 0

        return !(hasMissingPrereq || hasConflicts || hasFullyOwned || hasPartial)
    }

    private suspend fun verifyNowOwned(runner: HeadlessWebViewRunner, offer: OfferInfo): Boolean {
        return try {
            // If canPurchase returns false specifically because it's now in fullyOwnedOffers
            val variables = JSONObject().apply {
                put(
                    "offers",
                    JSONArray().put(
                        JSONObject().apply {
                            put("offerId", offer.offerId)
                            put("namespace", offer.offerNamespace)
                        }
                    )
                )
            }.toString()
            val extensions = JSONObject().apply {
                put(
                    "persistedQuery",
                    JSONObject().apply {
                        put("version", 1)
                        put("sha256Hash", EpicConstants.HASH_OFFERS_VALIDATION)
                    }
                )
            }.toString()
            val url = buildGraphQlUrl("getOffersValidation", variables, extensions)
            // Ensure store origin before GraphQL fetch (in case checkout navigated away)
            runner.ensureSessionAndStorePage { }
            val body = fetchJsonText(runner, url, allowOkHttpFallback = false)
            val validations = JSONObject(body)
                .optJSONObject("data")
                ?.optJSONObject("Entitlements")
                ?.optJSONObject("cartOffersValidation")
                ?: return false
            (validations.optJSONArray("fullyOwnedOffers")?.length() ?: 0) > 0
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun fetchJsonText(
        runner: HeadlessWebViewRunner,
        url: String,
        allowOkHttpFallback: Boolean
    ): String {
        val wvRes = runner.fetchInStoreContext(url)
        if (wvRes.ok && wvRes.body.isNotBlank()) {
            return wvRes.body
        }
        if (allowOkHttpFallback) {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    return resp.body?.string() ?: ""
                }
                throw IllegalStateException("HTTP ${resp.code} khi gọi $url")
            }
        }
        throw IllegalStateException(
            wvRes.error ?: "HTTP ${wvRes.status} từ WebView khi gọi $url"
        )
    }

    private fun buildGraphQlUrl(
        operationName: String,
        variablesJson: String,
        extensionsJson: String
    ): String {
        val op = URLEncoder.encode(operationName, "UTF-8")
        val vars = URLEncoder.encode(variablesJson, "UTF-8")
        val ext = URLEncoder.encode(extensionsJson, "UTF-8")
        return "${EpicConstants.GRAPHQL_ENDPOINT}?operationName=$op&variables=$vars&extensions=$ext"
    }

    private fun parseIsoUtcMs(iso: String?): Long? {
        if (iso.isNullOrBlank() || iso == "null") return null
        val cleaned = iso.trim()
            .replace(Regex("\\.\\d+"), "")
            .removeSuffix("Z")
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            sdf.parse(cleaned)?.time
        } catch (_: Exception) {
            null
        }
    }

    private fun formatIsoUtc(timeMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(timeMs))
    }
}
