package com.interviewcopilot.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.interviewcopilot.app.theme.InterviewCopilotOledTheme
import com.interviewcopilot.core.audio.CopilotCommand
import com.interviewcopilot.core.audio.InterviewCaptureService
import com.interviewcopilot.core.audio.MediaProjectionTokenStore
import com.interviewcopilot.core.audio.SessionBus
import com.interviewcopilot.core.database.repository.UserPreferencesRepository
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
    @Inject lateinit var prefsRepository: UserPreferencesRepository

    private var volumeTriggerEnabled = false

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
        lifecycleScope.launch {
            prefsRepository.preferences.collect { prefs ->
                volumeTriggerEnabled = prefs.volumeKeyTrigger
            }
        }

        setContent {
            InterviewCopilotOledTheme {
                val navController = rememberNavController()
                val tabs = listOf(NavTab.Copilot, NavTab.Vault, NavTab.History, NavTab.Settings)
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDest = navBackStackEntry?.destination
                val captureState by sessionBus.captureState.collectAsStateWithLifecycle()

                Scaffold(
                    containerColor = Color.Black,
                    bottomBar = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = Color(0xFF070A0F),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(24.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    tabs.forEach { tab ->
                                        val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                                        Surface(
                                            onClick = {
                                                navController.navigate(tab.route) {
                                                    popUpTo(navController.graph.findStartDestination().id) {
                                                        saveState = true
                                                    }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            shape = RoundedCornerShape(18.dp),
                                            color = if (selected) Color(0xFF064E3B) else Color.Transparent
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Box {
                                                    Icon(
                                                        imageVector = tab.icon,
                                                        contentDescription = tab.label,
                                                        tint = if (selected) Color(0xFF6EE7B7) else Color(0xFF71717A),
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                    if (tab == NavTab.Copilot && captureState.isCapturing) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(7.dp)
                                                                .align(Alignment.TopEnd)
                                                                .clip(CircleShape)
                                                                .background(Color(0xFF34D399))
                                                        )
                                                    }
                                                }
                                                if (selected) {
                                                    Text(
                                                        text = tab.label,
                                                        color = Color(0xFF6EE7B7),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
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
                                    onRequestScreenAudioConsent = ::requestMediaProjectionConsent,
                                    onOpenSettings = {
                                        navController.navigate(NavTab.Settings.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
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

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeTriggerEnabled &&
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN &&
            sessionBus.captureState.value.isCapturing
        ) {
            sessionBus.sendCommand(CopilotCommand.ForceAnswer)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }
}
