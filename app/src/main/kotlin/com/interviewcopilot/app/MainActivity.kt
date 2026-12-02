package com.interviewcopilot.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.interviewcopilot.app.theme.InterviewCopilotOledTheme
import com.interviewcopilot.core.audio.InterviewCaptureService
import com.interviewcopilot.core.audio.MediaProjectionTokenStore
import com.interviewcopilot.core.audio.SessionBus
import com.interviewcopilot.feature.history.HistoryScreen
import com.interviewcopilot.feature.overlay.OverlayService
import com.interviewcopilot.feature.settings.SettingsScreen
import com.interviewcopilot.feature.teleprompter.TeleprompterScreen
import com.interviewcopilot.feature.vault.VaultScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private sealed class NavTab(val route: String, val label: String, val icon: ImageVector) {
    data object Copilot : NavTab("copilot", "Copilot", Icons.Default.GraphicEq)
    data object Vault : NavTab("vault", "Vault", Icons.Default.FolderSpecial)
    data object History : NavTab("history", "Coach", Icons.Default.Analytics)
    data object Settings : NavTab("settings", "Settings", Icons.Default.Settings)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var projectionTokenStore: MediaProjectionTokenStore
    @Inject lateinit var sessionBus: SessionBus

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            ContextCompat.startForegroundService(this, InterviewCaptureService.startIntent(this))
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            projectionTokenStore.saveConsent(result.resultCode, result.data)
            ContextCompat.startForegroundService(
                this,
                InterviewCaptureService.upgradeProjectionIntent(this)
            )
        }
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(this)) {
            startService(OverlayService.showIntent(this))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            InterviewCopilotOledTheme {
                val navController = rememberNavController()
                val tabs = listOf(NavTab.Copilot, NavTab.Vault, NavTab.History, NavTab.Settings)
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDest = navBackStackEntry?.destination

                Scaffold(
                    containerColor = Color.Black,
                    bottomBar = {
                        NavigationBar(containerColor = Color(0xFF050505)) {
                            tabs.forEach { tab ->
                                val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Color(0xFF34D399),
                                        selectedTextColor = Color(0xFF34D399),
                                        unselectedIconColor = Color(0xFF71717A),
                                        unselectedTextColor = Color(0xFF71717A),
                                        indicatorColor = Color(0xFF064E3B)
                                    )
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = NavTab.Copilot.route
                        ) {
                            composable(NavTab.Copilot.route) {
                                TeleprompterScreen(
                                    onStartCapture = ::launchCaptureWithPermissions,
                                    onStopCapture = { startService(InterviewCaptureService.stopIntent(this@MainActivity)) },
                                    onToggleOverlay = ::toggleFloatingOverlay,
                                    onRequestScreenAudioConsent = ::requestMediaProjectionConsent
                                )
                            }
                            composable(NavTab.Vault.route) {
                                VaultScreen(
                                    onPracticeQuestion = { question ->
                                        sessionBus.setPendingPracticeQuestion(question)
                                        navController.navigate(NavTab.Copilot.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                )
                            }
                            composable(NavTab.History.route) {
                                HistoryScreen()
                            }
                            composable(NavTab.Settings.route) {
                                SettingsScreen(
                                    onOpenOverlayPermission = ::openOverlaySettings
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun launchCaptureWithPermissions() {
        val required = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            required.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            required.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (required.isEmpty()) {
            ContextCompat.startForegroundService(this, InterviewCaptureService.startIntent(this))
        } else {
            audioPermissionLauncher.launch(required.toTypedArray())
        }
    }

    private fun requestMediaProjectionConsent() {
        val mgr = getSystemService(MediaProjectionManager::class.java) ?: return
        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    private fun toggleFloatingOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            openOverlaySettings()
            return
        }
        if (sessionBus.overlayVisible.value) {
            startService(OverlayService.hideIntent(this))
        } else {
            startService(OverlayService.showIntent(this))
        }
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }
}
