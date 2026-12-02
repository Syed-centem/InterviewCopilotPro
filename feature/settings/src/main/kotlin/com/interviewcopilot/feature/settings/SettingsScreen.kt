package com.interviewcopilot.feature.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.interviewcopilot.core.model.AudioEngineMode

@Composable
fun SettingsScreen(
    onOpenOverlayPermission: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val overlayGranted = Settings.canDrawOverlays(context)
    var showGemini by remember { mutableStateOf(false) }
    var showDeepgram by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color(0xFFE2E8F0),
        focusedBorderColor = Color(0xFF34D399),
        unfocusedBorderColor = Color(0xFF27272A),
        focusedLabelColor = Color(0xFF34D399),
        unfocusedLabelColor = Color(0xFF94A3B8)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "BYOK Vault & Engine Settings",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0A0A0A),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(14.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(18.dp))
                    Text("Encrypted API Key Vault (AES-256-GCM)", color = Color(0xFF6EE7B7), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                OutlinedTextField(
                    value = state.geminiKeyInput,
                    onValueChange = viewModel::updateGeminiInput,
                    label = { Text("Gemini 2.5 Flash API Key (Required)") },
                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF34D399)) },
                    trailingIcon = {
                        IconButton(onClick = { showGemini = !showGemini }) {
                            Icon(if (showGemini) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                        }
                    },
                    visualTransformation = if (showGemini) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                OutlinedTextField(
                    value = state.deepgramKeyInput,
                    onValueChange = viewModel::updateDeepgramInput,
                    label = { Text("Deepgram Nova-3 API Key (Optional Pro STT)") },
                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF38BDF8)) },
                    trailingIcon = {
                        IconButton(onClick = { showDeepgram = !showDeepgram }) {
                            Icon(if (showDeepgram) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                        }
                    },
                    visualTransformation = if (showDeepgram) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = viewModel::saveKeys,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399), contentColor = Color.Black)
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = viewModel::runLatencyDiagnostics,
                        enabled = !state.isTesting,
                        modifier = Modifier.weight(1.4f)
                    ) {
                        if (state.isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(" Testing…")
                        } else {
                            Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(" Test Latency")
                        }
                    }

                    IconButton(onClick = viewModel::clearKeys) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Clear keys", tint = Color(0xFFF87171))
                    }
                }

                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                        )
                    }
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color(0xFF38BDF8))
                    Text(" Get free Gemini API Key at Google AI Studio", color = Color(0xFF38BDF8), fontSize = 12.sp)
                }

                state.savedBanner?.let { banner ->
                    Text(banner, color = Color(0xFF34D399), fontSize = 12.sp)
                }

                state.diagnostics?.let { diag ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF0F172A),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Gemini: ${diag.geminiMessage}",
                                color = if (diag.geminiSuccess) Color(0xFF34D399) else Color(0xFFF87171),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Deepgram: ${diag.deepgramMessage}",
                                color = if (diag.deepgramSuccess) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Speech Recognition Engine Selection
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0A0A0A),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(14.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Dual-Mode Audio Pipeline", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = state.preferences.audioEngineMode == AudioEngineMode.ON_DEVICE,
                        onClick = { viewModel.setEngineMode(AudioEngineMode.ON_DEVICE) }
                    )
                    Column {
                        Text("Engine A: Zero-Cost On-Device", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Android SpeechRecognizer with auto-restart loop", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = state.preferences.audioEngineMode == AudioEngineMode.DEEPGRAM_NOVA3,
                        onClick = { viewModel.setEngineMode(AudioEngineMode.DEEPGRAM_NOVA3) }
                    )
                    Column {
                        Text("Engine B: Deepgram Nova-3 WebSocket", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Live speaker diarization + 1200ms endpointing", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                }
            }
        }

        // Hardware Stealth Trigger
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0A0A0A),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Volume-Down Hands-Free Trigger", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("Press Volume Down during capture to Force Answer without touching screen", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(
                    checked = state.preferences.volumeKeyTrigger,
                    onCheckedChange = viewModel::setVolumeKeyTrigger
                )
            }
        }

        // System Overlay Permission Shortcut + Status Badge
        OutlinedButton(
            onClick = onOpenOverlayPermission,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (overlayGranted) "Floating Overlay Permission: Granted ✓" else "Grant Stealth Floating Overlay Permission",
                color = if (overlayGranted) Color(0xFF34D399) else Color(0xFFF59E0B)
            )
        }
    }
}
