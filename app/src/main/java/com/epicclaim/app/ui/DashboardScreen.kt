package com.epicclaim.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.epicclaim.app.data.AppSettings
import com.epicclaim.app.data.ClaimStatus
import com.epicclaim.app.data.ClaimedGameRecord
import com.epicclaim.app.data.EpicAccountInfo
import com.epicclaim.app.data.LogEntry
import com.epicclaim.app.data.LogLevel
import com.epicclaim.app.data.RunStatus
import com.epicclaim.app.data.RunSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    accountInfo: EpicAccountInfo,
    settings: AppSettings,
    runSummary: RunSummary,
    gameHistory: List<ClaimedGameRecord>,
    logs: List<LogEntry>,
    isBatteryIgnored: Boolean,
    onOpenLogin: () -> Unit,
    onOpenCheckoutUrl: (String) -> Unit,
    onLogout: () -> Unit,
    onRunNow: () -> Unit,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val isRunning = runSummary.status == RunStatus.RUNNING

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        // Account status card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (accountInfo.isLoggedIn) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = if (accountInfo.isLoggedIn) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            }
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (accountInfo.isLoggedIn) {
                                    "Tài khoản Epic Games: ${accountInfo.displayName ?: "Đã đăng nhập"}"
                                } else {
                                    "Chưa đăng nhập Epic Games"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            val subText = when {
                                !accountInfo.isLoggedIn ->
                                    "Đăng nhập 1 lần qua WebView để app tự nhận game hàng ngày."
                                accountInfo.accountId != null ->
                                    "ID: ${accountInfo.accountId} • Cookie phiên sẵn sàng"
                                else ->
                                    "Đã lưu cookie phiên đăng nhập"
                            }
                            Text(
                                text = subText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenLogin,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (accountInfo.isLoggedIn) "Đăng nhập lại" else "Đăng nhập Epic")
                        }
                        if (accountInfo.isLoggedIn) {
                            OutlinedButton(onClick = onLogout) {
                                Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Thoát")
                            }
                        }
                    }
                }
            }
        }

        // Battery optimization warning for Samsung S8
        if (!isBatteryIgnored && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.BatteryAlert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Tối ưu chạy nền trên Samsung S8",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Hãy tắt tối ưu pin cho EpicClaim để hệ thống không ngủ đông tiến trình chạy ngầm hàng ngày.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            }
                        ) {
                            Text("Cho phép chạy nền không giới hạn")
                        }
                    }
                }
            }
        }

        // Run & Schedule Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Tự động nhận game",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    if (settings.scheduleEnabled) {
                                        "Mỗi ${settings.scheduleIntervalHours}h • Mọi mạng"
                                    } else {
                                        "Đã tắt"
                                    }
                                )
                            }
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    val statusColor = when (runSummary.status) {
                        RunStatus.SUCCESS -> MaterialTheme.colorScheme.secondary
                        RunStatus.ACTION_REQUIRED -> MaterialTheme.colorScheme.tertiary
                        RunStatus.ERROR -> MaterialTheme.colorScheme.error
                        RunStatus.RUNNING -> MaterialTheme.colorScheme.primary
                        RunStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Text(
                        text = "Trạng thái: ${runSummary.status.label}" +
                            if (runSummary.lastRunMs > 0) " (${formatTime(runSummary.lastRunMs)})" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = runSummary.message,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    if (!settings.hasTelegramConfigured()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "💡 Mẹo: Vào tab Cài đặt để nhập Telegram Bot Token & Chat ID nhận thông báo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    if (runSummary.status == RunStatus.ACTION_REQUIRED &&
                        !runSummary.pendingCheckoutUrl.isNullOrBlank()
                    ) {
                        val isLoginUrl = runSummary.pendingCheckoutUrl.contains("/id/login")
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onOpenCheckoutUrl(runSummary.pendingCheckoutUrl) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (isLoginUrl) {
                                    "Mở trang đăng nhập Epic Games"
                                } else {
                                    "Mở Chrome nhận game thủ công"
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onRunNow,
                        enabled = !isRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Đang kiểm tra & nhận game...")
                        } else {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Kiểm tra & Nhận game ngay")
                        }
                    }
                }
            }
        }

        // Tabs for History vs Logs
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Game đã xử lý (${gameHistory.size})") },
                    leadingIcon = {
                        Icon(Icons.Default.SportsEsports, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Nhật ký (${logs.size})") }
                )
                Spacer(Modifier.weight(1f))
                if (selectedTab == 1 && logs.isNotEmpty()) {
                    IconButton(onClick = onClearLogs) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa nhật ký")
                    }
                }
            }
        }

        if (selectedTab == 0) {
            if (gameHistory.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Text(
                            text = "Chưa có lịch sử nhận game. Hãy đăng nhập Epic Games và nhấn 'Kiểm tra & Nhận game ngay'.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(gameHistory, key = { "${it.offerNamespace}:${it.offerId}" }) { record ->
                    GameHistoryRow(record)
                }
            }
        } else {
            if (logs.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Text(
                            text = "Nhật ký trống.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(logs) { entry ->
                    LogEntryRow(entry)
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun GameHistoryRow(record: ClaimedGameRecord) {
    val badgeColor = when (record.status) {
        ClaimStatus.CLAIMED -> MaterialTheme.colorScheme.secondary
        ClaimStatus.ALREADY_OWNED -> MaterialTheme.colorScheme.primary
        ClaimStatus.NEEDS_CAPTCHA,
        ClaimStatus.MANUAL_PENDING,
        ClaimStatus.NEEDS_LOGIN -> MaterialTheme.colorScheme.tertiary
        ClaimStatus.FAILED -> MaterialTheme.colorScheme.error
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when (record.status) {
                    ClaimStatus.CLAIMED, ClaimStatus.ALREADY_OWNED -> Icons.Default.CheckCircle
                    ClaimStatus.FAILED -> Icons.Default.ErrorOutline
                    else -> Icons.Default.WarningAmber
                },
                contentDescription = null,
                tint = badgeColor
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${record.status.label} • ${record.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = badgeColor
                )
                Text(
                    text = formatTime(record.timestampMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LogEntryRow(entry: LogEntry) {
    val color = when (entry.level) {
        LogLevel.SUCCESS -> MaterialTheme.colorScheme.secondary
        LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
        LogLevel.ERROR -> MaterialTheme.colorScheme.error
        LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Text(
                text = "${formatTime(entry.timestampMs)} [${entry.level.name}]",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = entry.message,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = color
            )
        }
    }
}

private fun formatTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val sdf = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
    return sdf.format(Date(timestampMs))
}
