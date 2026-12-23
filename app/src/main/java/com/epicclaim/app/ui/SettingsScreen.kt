package com.epicclaim.app.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.epicclaim.app.data.AppSettings
import com.epicclaim.app.data.SearchStrategy

@Composable
fun SettingsScreen(
    settings: AppSettings,
    isTestingTelegram: Boolean,
    telegramTestMessage: Pair<Boolean, String>?,
    onSaveSettings: (AppSettings) -> Unit,
    onTestTelegram: (AppSettings) -> Unit,
    onSavedFeedback: () -> Unit
) {
    var scheduleEnabled by remember(settings) { mutableStateOf(settings.scheduleEnabled) }
    var intervalHours by remember(settings) { mutableIntStateOf(settings.scheduleIntervalHours) }
    var searchStrategy by remember(settings) { mutableStateOf(settings.searchStrategy) }
    var countryCode by remember(settings) { mutableStateOf(settings.countryCode) }
    var blacklistedGames by remember(settings) { mutableStateOf(settings.blacklistedGames) }
    var autoAcceptEula by remember(settings) { mutableStateOf(settings.autoAcceptEula) }
    var useHeadlessWebViewClaim by remember(settings) { mutableStateOf(settings.useHeadlessWebViewClaim) }
    var telegramToken by remember(settings) { mutableStateOf(settings.telegramToken) }
    var telegramChatId by remember(settings) { mutableStateOf(settings.telegramChatId) }
    var telegramTopicId by remember(settings) { mutableStateOf(settings.telegramTopicId) }
    var telegramApiUrl by remember(settings) { mutableStateOf(settings.telegramApiUrl) }
    var notifyWhenNoGames by remember(settings) { mutableStateOf(settings.notifyWhenNoGames) }

    fun buildDraft(): AppSettings = AppSettings(
        scheduleEnabled = scheduleEnabled,
        scheduleIntervalHours = intervalHours,
        searchStrategy = searchStrategy,
        countryCode = countryCode,
        blacklistedGames = blacklistedGames,
        autoAcceptEula = autoAcceptEula,
        useHeadlessWebViewClaim = useHeadlessWebViewClaim,
        telegramToken = telegramToken,
        telegramChatId = telegramChatId,
        telegramTopicId = telegramTopicId,
        telegramApiUrl = telegramApiUrl,
        notifyWhenNoGames = notifyWhenNoGames
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        // Background Schedule Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Lịch chạy nền tự động",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))

                    SwitchRow(
                        title = "Bật tự động kiểm tra & nhận game",
                        subtitle = "Chạy ngầm qua WorkManager, không làm phiền tác vụ khác",
                        checked = scheduleEnabled,
                        onCheckedChange = { scheduleEnabled = it }
                    )

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Chu kỳ kiểm tra:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            6 to "6 giờ",
                            12 to "12 giờ",
                            24 to "Hàng ngày (24h)"
                        ).forEach { (hours, label) ->
                            FilterChip(
                                selected = intervalHours == hours,
                                onClick = { intervalHours = hours },
                                label = { Text(label) }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    SwitchRow(
                        title = "Tự động nhận qua WebView ẩn",
                        subtitle = "Bật: dùng HeadlessWebViewRunner tự đặt đơn $0.00 ngầm (lỗi/Captcha sẽ mở Chrome). Tắt: chỉ tìm game chưa nhận và mở trực tiếp bằng Chrome.",
                        checked = useHeadlessWebViewClaim,
                        onCheckedChange = { useHeadlessWebViewClaim = it }
                    )
                }
            }
        }

        // Telegram Bot Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Thông báo Telegram Bot",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    OutlinedTextField(
                        value = telegramToken,
                        onValueChange = { telegramToken = it },
                        label = { Text("Bot Token (từ @BotFather)") },
                        placeholder = { Text("123456789:ABCdef...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = telegramChatId,
                        onValueChange = { telegramChatId = it },
                        label = { Text("Chat ID (cá nhân hoặc group)") },
                        placeholder = { Text("987654321 hoặc -100...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = telegramTopicId,
                            onValueChange = { telegramTopicId = it },
                            label = { Text("Topic ID (tùy chọn)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = telegramApiUrl,
                            onValueChange = { telegramApiUrl = it },
                            label = { Text("API URL") },
                            singleLine = true,
                            modifier = Modifier.weight(1.5f)
                        )
                    }

                    SwitchRow(
                        title = "Báo cả khi không có game mới",
                        subtitle = "Gửi tin nhắn xác nhận sau mỗi lần kiểm tra",
                        checked = notifyWhenNoGames,
                        onCheckedChange = { notifyWhenNoGames = it }
                    )

                    OutlinedButton(
                        onClick = { onTestTelegram(buildDraft()) },
                        enabled = !isTestingTelegram,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isTestingTelegram) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Đang gửi tin nhắn thử...")
                        } else {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Gửi tin nhắn thử Telegram")
                        }
                    }

                    if (telegramTestMessage != null) {
                        val (ok, msg) = telegramTestMessage
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Epic Store Config Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Cấu hình tìm game Epic Store",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    SearchStrategy.entries.forEach { strategy ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = searchStrategy == strategy,
                                onClick = { searchStrategy = strategy }
                            )
                            Text(
                                text = strategy.label,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    OutlinedTextField(
                        value = countryCode,
                        onValueChange = { countryCode = it },
                        label = { Text("Mã quốc gia lọc blacklist (VD: VN, US)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = blacklistedGames,
                        onValueChange = { blacklistedGames = it },
                        label = { Text("Bỏ qua game (phân cách bằng dấu phẩy)") },
                        placeholder = { Text("VD: Gigabash Demo, Test Game") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    SwitchRow(
                        title = "Tự động chấp nhận EULA",
                        subtitle = "Tự đồng ý điều khoản Epic Store nếu có cập nhật mới",
                        checked = autoAcceptEula,
                        onCheckedChange = { autoAcceptEula = it }
                    )
                }
            }
        }

        item {
            Button(
                onClick = {
                    onSaveSettings(buildDraft())
                    onSavedFeedback()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Lưu cài đặt")
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
