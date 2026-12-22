package com.epicclaim.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.epicclaim.app.MainActivity
import com.epicclaim.app.R

object NotificationHelper {
    private const val CHANNEL_CLAIMS = "epicclaim_claims"
    private const val CHANNEL_ALERTS = "epicclaim_alerts"

    const val EXTRA_OPEN_WEBVIEW = "open_webview"
    const val EXTRA_WEBVIEW_URL = "webview_url"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val claimsChannel = NotificationChannel(
                CHANNEL_CLAIMS,
                "Game miễn phí đã nhận",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Thông báo khi app tự động nhận thành công game miễn phí trên Epic Games"
            }
            val alertsChannel = NotificationChannel(
                CHANNEL_ALERTS,
                "Cần đăng nhập / Captcha",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Thông báo khi cần đăng nhập lại hoặc xác minh Captcha"
            }
            nm.createNotificationChannel(claimsChannel)
            nm.createNotificationChannel(alertsChannel)
        }
    }

    fun showClaimedNotification(context: Context, titles: List<String>) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (titles.size == 1) {
            "Đã nhận: ${titles.first()}"
        } else {
            "Đã nhận ${titles.size} game: ${titles.joinToString(", ")}"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_CLAIMS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("EpicClaim - Nhận game thành công!")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(2001, notification)
    }

    fun showActionRequiredNotification(
        context: Context,
        title: String,
        message: String,
        targetUrl: String? = null
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_WEBVIEW, true)
            if (targetUrl != null) {
                putExtra(EXTRA_WEBVIEW_URL, targetUrl)
            }
        }
        val pi = PendingIntent.getActivity(
            context,
            1002,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(2002, notification)
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
