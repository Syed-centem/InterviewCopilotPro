package com.interviewcopilot.feature.overlay

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import com.interviewcopilot.core.audio.CopilotCommand
import com.interviewcopilot.core.audio.SessionBus
import com.interviewcopilot.feature.teleprompter.SnapAndSolveDialog
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class BubbleSnapActivity : ComponentActivity() {

    @Inject lateinit var sessionBus: SessionBus
    private var hasPermission by mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            hasPermission = true
        } else {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
            ) {
                if (hasPermission) {
                    SnapAndSolveDialog(
                        hasScreenProjection = sessionBus.captureState.value.systemAudioActive,
                        onBitmapCaptured = { bitmap ->
                            sessionBus.sendCommand(CopilotCommand.SolveSnapBitmap(bitmap))
                            finish()
                        },
                        onScreenSnapRequested = {
                            sessionBus.sendCommand(CopilotCommand.RequestScreenSnap)
                            finish()
                        },
                        onDismiss = { finish() }
                    )
                }
            }
        }
    }
}
