package com.epicclaim.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/**
 * Opens URLs in Chrome Custom Tabs when available, falling back to the system browser.
 */
object ChromeLauncher {
    private const val CHROME_PACKAGE = "com.android.chrome"
    private const val EXTRA_CUSTOM_TABS_SESSION = "android.support.customtabs.extra.SESSION"
    private const val EXTRA_CUSTOM_TABS_TITLE_VISIBILITY =
        "android.support.customtabs.extra.TITLE_VISIBILITY"
    private const val EXTRA_CUSTOM_TABS_SHARE_STATE = "android.support.customtabs.extra.SHARE_STATE"

    fun openUrl(context: Context, url: String) {
        val uri = Uri.parse(url)
        val activity = context.findActivity()
        val launchContext = activity ?: context

        val customTabsExtras = Bundle().apply {
            putBinder(EXTRA_CUSTOM_TABS_SESSION, null)
        }

        val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(CHROME_PACKAGE)
            putExtras(customTabsExtras)
            putExtra(EXTRA_CUSTOM_TABS_TITLE_VISIBILITY, 1)
            putExtra(EXTRA_CUSTOM_TABS_SHARE_STATE, 1)
            if (activity == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        try {
            launchContext.startActivity(chromeIntent)
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to default browser
        }

        val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (activity == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        try {
            launchContext.startActivity(fallbackIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                "Không tìm thấy trình duyệt Chrome hoặc trình duyệt mặc định để mở link.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
