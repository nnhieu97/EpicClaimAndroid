package com.epicclaim.app

import android.app.Application
import com.epicclaim.app.data.AppPreferences
import com.epicclaim.app.worker.NotificationHelper
import com.epicclaim.app.worker.WorkScheduler

class EpicClaimApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        val prefs = AppPreferences.getInstance(this)
        WorkScheduler.syncSchedule(this, prefs.settings.value)
    }
}
