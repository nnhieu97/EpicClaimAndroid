package com.epicclaim.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import com.epicclaim.app.epic.EpicConstants
import com.epicclaim.app.ui.ChromeLauncher
import com.epicclaim.app.ui.DashboardScreen
import com.epicclaim.app.ui.EpicClaimTheme
import com.epicclaim.app.ui.EpicWebViewScreen
import com.epicclaim.app.ui.MainViewModel
import com.epicclaim.app.ui.SettingsScreen
import com.epicclaim.app.worker.NotificationHelper
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val requestNotificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private var pendingWebViewLaunch by mutableStateOf<Pair<String, Boolean>?>(null)
    private var pendingChromeLaunch by mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        handleIntentExtras(intent)

        setContent {
            EpicClaimTheme {
                val settings by viewModel.settings.collectAsState()
                val runSummary by viewModel.runSummary.collectAsState()
                val gameHistory by viewModel.gameHistory.collectAsState()
                val logs by viewModel.logs.collectAsState()
                val accountInfo by viewModel.accountInfo.collectAsState()
                val isBatteryIgnored by viewModel.isBatteryIgnored.collectAsState()
                val telegramTestMsg by viewModel.telegramTestMessage.collectAsState()
                val isTestingTelegram by viewModel.isTestingTelegram.collectAsState()

                var activeTab by remember { mutableIntStateOf(0) }
                var webViewRoute by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()

                LaunchedEffect(pendingWebViewLaunch) {
                    pendingWebViewLaunch?.let { route ->
                        webViewRoute = route
                        pendingWebViewLaunch = null
                    }
                }

                LaunchedEffect(pendingChromeLaunch) {
                    pendingChromeLaunch?.let { url ->
                        ChromeLauncher.openUrl(this@MainActivity, url)
                        pendingChromeLaunch = null
                    }
                }

                val currentWebView = webViewRoute
                if (currentWebView != null) {
                    EpicWebViewScreen(
                        initialUrl = currentWebView.first,
                        isLoginMode = currentWebView.second,
                        onClose = {
                            webViewRoute = null
                            viewModel.refreshAccountStatus()
                        }
                    )
                } else {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            TopAppBar(
                                title = {
                                    Text(
                                        text = if (activeTab == 0) "EpicClaim" else "Cài đặt",
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                )
                            )
                        },
                        bottomBar = {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                NavigationBarItem(
                                    selected = activeTab == 0,
                                    onClick = { activeTab = 0 },
                                    icon = { Icon(Icons.Default.Home, contentDescription = "Trang chủ") },
                                    label = { Text("Trang chủ") }
                                )
                                NavigationBarItem(
                                    selected = activeTab == 1,
                                    onClick = {
                                        viewModel.clearTelegramTestStatus()
                                        activeTab = 1
                                    },
                                    icon = { Icon(Icons.Default.Settings, contentDescription = "Cài đặt") },
                                    label = { Text("Cài đặt") }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (activeTab == 0) {
                                DashboardScreen(
                                    accountInfo = accountInfo,
                                    settings = settings,
                                    runSummary = runSummary,
                                    gameHistory = gameHistory,
                                    logs = logs,
                                    isBatteryIgnored = isBatteryIgnored,
                                    onOpenLogin = {
                                        webViewRoute = EpicConstants.buildLoginUrl() to true
                                    },
                                    onOpenCheckoutUrl = { url ->
                                        if (url.contains("/id/login")) {
                                            webViewRoute = url to true
                                        } else {
                                            ChromeLauncher.openUrl(this@MainActivity, url)
                                        }
                                    },
                                    onLogout = {
                                        viewModel.logoutEpic()
                                    },
                                    onRunNow = {
                                        viewModel.runClaimNow()
                                    },
                                    onClearLogs = {
                                        viewModel.clearLogs()
                                    }
                                )
                            } else {
                                SettingsScreen(
                                    settings = settings,
                                    isTestingTelegram = isTestingTelegram,
                                    telegramTestMessage = telegramTestMsg,
                                    onSaveSettings = { newSettings ->
                                        viewModel.saveSettings(newSettings)
                                    },
                                    onTestTelegram = { draft ->
                                        viewModel.testTelegram(draft)
                                    },
                                    onSavedFeedback = {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Đã lưu cài đặt!")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAccountStatus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentExtras(intent)
    }

    private fun handleIntentExtras(intent: Intent?) {
        if (intent?.getBooleanExtra(NotificationHelper.EXTRA_OPEN_WEBVIEW, false) == true) {
            val targetUrl = intent.getStringExtra(NotificationHelper.EXTRA_WEBVIEW_URL)
                ?: EpicConstants.buildLoginUrl()
            if (targetUrl.contains("/id/login")) {
                pendingWebViewLaunch = targetUrl to true
            } else {
                pendingChromeLaunch = targetUrl
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
