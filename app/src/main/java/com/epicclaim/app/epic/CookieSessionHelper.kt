package com.epicclaim.app.epic

import android.util.Base64
import android.webkit.CookieManager
import com.epicclaim.app.data.EpicAccountInfo
import org.json.JSONObject

object CookieSessionHelper {

    data class Eg1TokenInfo(
        val rawCookieValue: String,
        val jwtToken: String,
        val accountId: String?,
        val displayName: String?,
        val expiresAtMs: Long
    )

    fun getCookieMap(url: String): Map<String, String> {
        val cookieHeader = CookieManager.getInstance().getCookie(url) ?: return emptyMap()
        return cookieHeader.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else part.substring(0, idx).trim() to part.substring(idx + 1).trim()
            }
            .toMap()
    }

    fun getEg1TokenInfo(): Eg1TokenInfo? {
        val cookies = getCookieMap(EpicConstants.STORE_HOMEPAGE)
        val rawEg1 = cookies["EPIC_EG1"] ?: return null
        val parts = rawEg1.split("~", limit = 2)
        if (parts.size < 2) return null
        val jwt = parts[1]
        val jwtSegments = jwt.split(".")
        if (jwtSegments.size < 2) return null

        return try {
            val payloadBytes = Base64.decode(
                jwtSegments[1],
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val payloadJson = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val expSeconds = payloadJson.optLong("exp", 0L)
            if (expSeconds <= 0L) return null
            val accountId = payloadJson.optString("sub").takeIf { it.isNotBlank() }
            val displayName = payloadJson.optString("dn").takeIf { it.isNotBlank() }
            Eg1TokenInfo(
                rawCookieValue = rawEg1,
                jwtToken = jwt,
                accountId = accountId,
                displayName = displayName,
                expiresAtMs = expSeconds * 1000L
            )
        } catch (_: Exception) {
            null
        }
    }

    fun isEg1Valid(bufferMs: Long = 2 * 60 * 1000L): Boolean {
        val info = getEg1TokenInfo() ?: return false
        return info.expiresAtMs > (System.currentTimeMillis() + bufferMs)
    }

    fun hasPersistentSessionCookie(): Boolean {
        val epicCookies = getCookieMap("https://www.epicgames.com")
        val storeCookies = getCookieMap(EpicConstants.STORE_HOMEPAGE)
        val all = epicCookies + storeCookies
        return all.containsKey("EPIC_SESSION_AP") ||
            all.containsKey("EPIC_SSO_RM") ||
            all.containsKey("EPIC_SSO")
    }

    fun getAccountInfo(): EpicAccountInfo {
        val eg1 = getEg1TokenInfo()
        val persistent = hasPersistentSessionCookie()
        val validEg1 = eg1 != null && eg1.expiresAtMs > System.currentTimeMillis()
        return EpicAccountInfo(
            isLoggedIn = validEg1 || persistent,
            hasPersistentSession = persistent,
            accountId = eg1?.accountId,
            displayName = eg1?.displayName,
            eg1ExpiresAtMs = eg1?.expiresAtMs
        )
    }

    fun flushCookies() {
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
    }

    fun clearAllCookies() {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null)
        cm.flush()
    }
}
