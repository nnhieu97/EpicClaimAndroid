package com.epicclaim.app.epic

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.epicclaim.app.data.OfferInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

sealed class ClaimOutcome {
    data object Claimed : ClaimOutcome()
    data object NeedsLogin : ClaimOutcome()
    data object NeedsCaptcha : ClaimOutcome()
    data class Failed(val reason: String) : ClaimOutcome()
}

class HeadlessWebViewRunner(private val context: Context) {

    private var webView: WebView? = null
    private val pendingFetches = ConcurrentHashMap<String, CompletableDeferred<FetchResult>>()
    private val fetchSeq = AtomicInteger(0)

    @Volatile
    private var currentUrl: String = ""

    @Volatile
    private var pageLoadDeferred: CompletableDeferred<Boolean>? = null

    data class FetchResult(val ok: Boolean, val status: Int, val body: String, val error: String? = null)

    private inner class JsBridge {
        @JavascriptInterface
        fun onFetchResult(reqId: String, ok: Boolean, status: Int, body: String, error: String) {
            pendingFetches.remove(reqId)?.complete(
                FetchResult(ok = ok, status = status, body = body, error = error.ifEmpty { null })
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun init() = withContext(Dispatchers.Main) {
        if (webView != null) return@withContext
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)

        val wv = WebView(context.applicationContext)
        cm.setAcceptThirdPartyCookies(wv, true)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // Strip "; wv" token so sites see a standard Android Chrome User-Agent
            userAgentString = userAgentString.replace("; wv)", ")").replace("; wv ", " ")
        }
        wv.addJavascriptInterface(JsBridge(), "EpicClaimBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null) currentUrl = url
                pageLoadDeferred?.complete(true)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    pageLoadDeferred?.complete(false)
                }
            }
        }
        wv.onResume()
        wv.resumeTimers()
        webView = wv
    }

    suspend fun ensureSessionAndStorePage(
        onLog: (String) -> Unit
    ): Boolean {
        init()
        val deferred = CompletableDeferred<Boolean>()
        pageLoadDeferred = deferred

        withContext(Dispatchers.Main) {
            webView?.loadUrl(EpicConstants.STORE_CART_EN)
        }

        // Wait for page load or EG1 cookie refresh (up to 25 seconds)
        val deadline = System.currentTimeMillis() + 25_000L
        while (System.currentTimeMillis() < deadline) {
            if (CookieSessionHelper.isEg1Valid(bufferMs = 60_000L) &&
                currentUrl.startsWith(EpicConstants.STORE_HOMEPAGE)
            ) {
                CookieSessionHelper.flushCookies()
                return true
            }
            if (currentUrl.contains("/id/login")) {
                onLog("Trang giỏ hàng chuyển hướng về trang đăng nhập.")
                return false
            }
            delay(500)
        }

        val valid = CookieSessionHelper.isEg1Valid(bufferMs = 30_000L)
        if (valid) CookieSessionHelper.flushCookies()
        return valid
    }

    suspend fun fetchInStoreContext(url: String, timeoutMs: Long = 25_000L): FetchResult {
        init()
        val reqId = "req_${fetchSeq.incrementAndGet()}"
        val deferred = CompletableDeferred<FetchResult>()
        pendingFetches[reqId] = deferred

        val quotedUrl = JSONObject.quote(url)
        val quotedId = JSONObject.quote(reqId)
        val js = """
            (function() {
                fetch($quotedUrl, { method: 'GET', credentials: 'include' })
                    .then(async function(resp) {
                        var text = await resp.text();
                        EpicClaimBridge.onFetchResult($quotedId, resp.ok, resp.status, text, '');
                    })
                    .catch(function(err) {
                        EpicClaimBridge.onFetchResult($quotedId, false, 0, '', String(err));
                    });
            })();
        """.trimIndent()

        withContext(Dispatchers.Main) {
            webView?.evaluateJavascript(js, null)
        }

        val result = withTimeoutOrNull(timeoutMs) { deferred.await() }
        if (result == null) {
            pendingFetches.remove(reqId)
            return FetchResult(ok = false, status = 0, body = "", error = "WebView fetch timeout")
        }
        return result
    }

    suspend fun claimOffer(offer: OfferInfo, onLog: (String) -> Unit): ClaimOutcome {
        init()
        val purchaseUrl = EpicConstants.buildPurchaseUrl(offer)
        onLog("Mở trang thanh toán $0.00 cho: ${offer.productName}")

        pageLoadDeferred = CompletableDeferred()
        currentUrl = ""
        withContext(Dispatchers.Main) {
            webView?.loadUrl(purchaseUrl)
        }

        // Wait briefly for initial load
        withTimeoutOrNull(15_000L) { pageLoadDeferred?.await() }

        val probeJs = """
            (function() {
                try {
                    var href = window.location.href || '';
                    var hash = document.location.hash || '';
                    if (href.indexOf('/id/login') !== -1 || href.indexOf('/id/authorize') !== -1) {
                        return JSON.stringify({ state: 'LOGIN' });
                    }
                    if (hash.indexOf('/purchase/receipt') !== -1 || href.indexOf('/purchase/receipt') !== -1) {
                        return JSON.stringify({ state: 'RECEIPT' });
                    }
                    var receiptHeading = document.querySelector('[data-testid="receipt-container"], .receipt-container');
                    if (receiptHeading) {
                        return JSON.stringify({ state: 'RECEIPT' });
                    }

                    // Check visible hCaptcha / Talon challenge
                    var captchaFrames = document.querySelectorAll('.h_captcha_challenge iframe[src*="hcaptcha"], iframe[src*="hcaptcha.com"], iframe[title*="hCaptcha"], iframe[src*="talon"]');
                    for (var i = 0; i < captchaFrames.length; i++) {
                        var rect = captchaFrames[i].getBoundingClientRect();
                        if (rect.width > 50 && rect.height > 50) {
                            return JSON.stringify({ state: 'CAPTCHA' });
                        }
                    }

                    // Check error alert
                    var errEl = document.querySelector('.payment-alert--ERROR > span.payment-alert__content, .payment-alert--ERROR');
                    if (errEl && errEl.innerText && errEl.innerText.trim().length > 0) {
                        return JSON.stringify({ state: 'ERROR', detail: errEl.innerText.trim() });
                    }

                    // Dismiss OneTrust cookie banner if visible
                    var cookieBtn = document.querySelector('button#onetrust-accept-btn-handler');
                    if (cookieBtn && cookieBtn.offsetParent !== null) {
                        cookieBtn.click();
                    }

                    // EU refund confirm dialog button
                    var euBtn = document.querySelector('div.payment-confirm__actions > button.payment-btn.payment-confirm__btn.payment-btn--primary');
                    if (euBtn && !euBtn.disabled && euBtn.offsetParent !== null) {
                        if (!euBtn.getAttribute('data-ec-clicked')) {
                            euBtn.setAttribute('data-ec-clicked', '1');
                            euBtn.click();
                            return JSON.stringify({ state: 'CLICKED_EU_CONFIRM' });
                        }
                        return JSON.stringify({ state: 'WAITING_AFTER_EU' });
                    }

                    // Main Place Order button (matches epicgames-freegames-node v4 selector + text fallback)
                    var orderBtn = document.querySelector('button.payment-btn:not([disabled])');
                    if (!orderBtn) {
                        var allBtns = document.querySelectorAll('button:not([disabled])');
                        for (var b = 0; b < allBtns.length; b++) {
                            var txt = (allBtns[b].innerText || '').trim().toLowerCase();
                            if (txt === 'place order' || txt === 'đặt hàng' || txt === 'complete order') {
                                orderBtn = allBtns[b];
                                break;
                            }
                        }
                    }
                    if (orderBtn && orderBtn.offsetParent !== null) {
                        var lastClick = parseInt(orderBtn.getAttribute('data-ec-clicked-at') || '0', 10);
                        var now = Date.now();
                        if (now - lastClick > 8000) {
                            orderBtn.setAttribute('data-ec-clicked-at', String(now));
                            orderBtn.click();
                            return JSON.stringify({ state: 'CLICKED_ORDER' });
                        }
                        return JSON.stringify({ state: 'WAITING_AFTER_ORDER' });
                    }

                    // Cross-origin payment iframe check
                    var payIframe = document.querySelector('iframe[src*="payment-website"]');
                    if (payIframe && payIframe.src) {
                        return JSON.stringify({ state: 'IFRAME', detail: payIframe.src });
                    }

                    return JSON.stringify({ state: 'LOADING', detail: href });
                } catch (e) {
                    return JSON.stringify({ state: 'JS_ERR', detail: String(e) });
                }
            })();
        """.trimIndent()

        var switchedToIframe = false
        var deadline = System.currentTimeMillis() + 45_000L
        var iframeWaitStartedAt = System.currentTimeMillis()

        while (System.currentTimeMillis() < deadline) {
            val rawResult = evaluateJsSuspend(probeJs)
            if (rawResult != null) {
                val parsed = parseProbeJson(rawResult)
                val state = parsed?.optString("state") ?: ""
                val detail = parsed?.optString("detail") ?: ""

                when (state) {
                    "RECEIPT" -> {
                        CookieSessionHelper.flushCookies()
                        return ClaimOutcome.Claimed
                    }
                    "LOGIN" -> {
                        return ClaimOutcome.NeedsLogin
                    }
                    "CAPTCHA" -> {
                        return ClaimOutcome.NeedsCaptcha
                    }
                    "ERROR" -> {
                        return ClaimOutcome.Failed(detail.ifEmpty { "Lỗi thanh toán từ Epic Games" })
                    }
                    "CLICKED_ORDER" -> {
                        onLog("Đã tự động bấm nút Place Order cho ${offer.productName}...")
                    }
                    "CLICKED_EU_CONFIRM" -> {
                        onLog("Đã xác nhận điều khoản thanh toán...")
                    }
                    "IFRAME" -> {
                        if (!switchedToIframe &&
                            detail.startsWith("https://") &&
                            System.currentTimeMillis() - iframeWaitStartedAt > 6_000L
                        ) {
                            switchedToIframe = true
                            onLog("Chuyển trực tiếp vào khung thanh toán Epic...")
                            pageLoadDeferred = CompletableDeferred()
                            withContext(Dispatchers.Main) {
                                webView?.loadUrl(detail)
                            }
                            withTimeoutOrNull(12_000L) { pageLoadDeferred?.await() }
                            deadline = System.currentTimeMillis() + 30_000L
                        }
                    }
                }
            }
            delay(800)
        }

        CookieSessionHelper.flushCookies()
        return ClaimOutcome.Failed("Quá thời gian chờ xác nhận đơn hàng (45s)")
    }

    private suspend fun evaluateJsSuspend(script: String): String? {
        val deferred = CompletableDeferred<String?>()
        withContext(Dispatchers.Main) {
            val wv = webView
            if (wv == null) {
                deferred.complete(null)
            } else {
                wv.evaluateJavascript(script) { value ->
                    deferred.complete(value)
                }
            }
        }
        return withTimeoutOrNull(5_000L) { deferred.await() }
    }

    private fun parseProbeJson(rawJsReturn: String): JSONObject? {
        return try {
            // evaluateJavascript wraps string return values in JSON string quotes
            val unquoted = if (rawJsReturn.startsWith("\"") && rawJsReturn.endsWith("\"")) {
                org.json.JSONTokener(rawJsReturn).nextValue() as? String ?: return null
            } else {
                rawJsReturn
            }
            if (unquoted == "null" || unquoted.isBlank()) null else JSONObject(unquoted)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun destroy() {
        pendingFetches.values.forEach { it.cancel() }
        pendingFetches.clear()
        CookieSessionHelper.flushCookies()
        withContext(Dispatchers.Main) {
            webView?.apply {
                stopLoading()
                removeJavascriptInterface("EpicClaimBridge")
                destroy()
            }
            webView = null
        }
    }
}
