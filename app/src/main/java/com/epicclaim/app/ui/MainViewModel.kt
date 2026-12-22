package com.epicclaim.app.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.epicclaim.app.data.AppPreferences
import com.epicclaim.app.data.AppSettings
import com.epicclaim.app.data.EpicAccountInfo
import com.epicclaim.app.data.LogLevel
import com.epicclaim.app.epic.CookieSessionHelper
import com.epicclaim.app.telegram.TelegramNotifier
import com.epicclaim.app.worker.ClaimRunCoordinator
import com.epicclaim.app.worker.WorkScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AppPreferences.getInstance(application)
    private val telegram = TelegramNotifier()

    val settings = prefs.settings
    val runSummary = prefs.runSummary
    val gameHistory = prefs.gameHistory
    val logs = prefs.logs

    private val _accountInfo = MutableStateFlow(CookieSessionHelper.getAccountInfo())
    val accountInfo: StateFlow<EpicAccountInfo> = _accountInfo.asStateFlow()

    private val _isBatteryIgnored = MutableStateFlow(checkBatteryOptimizationIgnored())
    val isBatteryIgnored: StateFlow<Boolean> = _isBatteryIgnored.asStateFlow()

    private val _telegramTestMessage = MutableStateFlow<Pair<Boolean, String>?>(null)
    val telegramTestMessage: StateFlow<Pair<Boolean, String>?> = _telegramTestMessage.asStateFlow()

    private val _isTestingTelegram = MutableStateFlow(false)
    val isTestingTelegram: StateFlow<Boolean> = _isTestingTelegram.asStateFlow()

    fun refreshAccountStatus() {
        _accountInfo.value = CookieSessionHelper.getAccountInfo()
        _isBatteryIgnored.value = checkBatteryOptimizationIgnored()
    }

    fun runClaimNow() {
        viewModelScope.launch(Dispatchers.IO) {
            ClaimRunCoordinator.executeRun(getApplication())
            _accountInfo.value = CookieSessionHelper.getAccountInfo()
        }
    }

    fun saveSettings(newSettings: AppSettings) {
        prefs.updateSettings(newSettings)
        WorkScheduler.syncSchedule(getApplication(), newSettings)
        prefs.appendLog(LogLevel.INFO, "Đã cập nhật cài đặt & đồng bộ lịch chạy nền")
    }

    fun testTelegram(currentDraftSettings: AppSettings) {
        viewModelScope.launch(Dispatchers.IO) {
            _isTestingTelegram.value = true
            _telegramTestMessage.value = null
            val res = telegram.sendTestMessage(currentDraftSettings)
            _telegramTestMessage.value = if (res.success) {
                true to "Đã gửi tin nhắn thử thành công!"
            } else {
                false to (res.errorMessage ?: "Gửi thất bại")
            }
            _isTestingTelegram.value = false
        }
    }

    fun clearTelegramTestStatus() {
        _telegramTestMessage.value = null
    }

    fun logoutEpic() {
        CookieSessionHelper.clearAllCookies()
        _accountInfo.value = CookieSessionHelper.getAccountInfo()
        prefs.appendLog(LogLevel.INFO, "Đã đăng xuất tài khoản Epic Games (xóa cookie)")
    }

    fun clearLogs() {
        prefs.clearLogs()
    }

    private fun checkBatteryOptimizationIgnored(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = getApplication<Application>().getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(getApplication<Application>().packageName)
    }
}
