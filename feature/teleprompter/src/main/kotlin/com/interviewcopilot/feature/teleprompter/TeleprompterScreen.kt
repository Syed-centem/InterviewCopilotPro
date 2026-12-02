package com.interviewcopilot.feature.teleprompter

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.interviewcopilot.core.model.AiAnswerState
import com.interviewcopilot.core.model.AudioEngineMode
import com.interviewcopilot.core.model.QuestionCategory
import com.interviewcopilot.core.model.SpeakerRole
import kotlinx.coroutines.delay

@Composable
fun TeleprompterScreen(
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onToggleOverlay: () -> Unit,
    onRequestScreenAudioConsent: () -> Unit,
    viewModel: TeleprompterViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showCameraSnap by remember { mutableStateOf(false) }
    var showSliders by remember { mutableStateOf(false) }
    var showSimulateDialog by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(state.captureState.isCapturing, state.captureState.isPaused) {
        if (!state.captureState.isCapturing) {
            elapsedSec = 0
        } else {
            while (state.captureState.isCapturing) {
                delay(1000L)
                if (!state.captureState.isPaused) elapsedSec++
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showCameraSnap = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TopControlBar(
            state = state,
            elapsedSec = elapsedSec,
            showSliders = showSliders,
            onToggleSliders = { showSliders = !showSliders },
            onToggleCapture = {
                if (state.captureState.isCapturing) onStopCapture() else onStartCapture()
            },
            onTogglePause = viewModel::onTogglePause,
            onToggleEngine = viewModel::toggleAudioEngine,
            onToggleOverlay = onToggleOverlay,
            onRequestSystemAudio = onRequestScreenAudioConsent
        )

        AnimatedVisibility(visible = showSliders) {
            TeleprompterTuningBar(
                fontSizeSp = state.preferences.teleprompterFontSizeSp,
                scrollSpeed = state.preferences.teleprompterScrollSpeed,
                onFontSizeChange = viewModel::updateFontSize,
                onScrollSpeedChange = viewModel::updateScrollSpeed
            )
        }

        // TOP ZONE (~22%): Live Rolling Transcript + Quick Action Pills
        TopTranscriptZone(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.23f),
            state = state,
            onForceAnswer = viewModel::onForceAnswer,
            onFollowUp = viewModel::onFollowUp,
            onSimulateClick = { showSimulateDialog = true },
            onSwapSpeakers = viewModel::onSwapSpeakers,
            onOpenSnap = {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) showCameraSnap = true
                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        )

        // HERO ZONE (~77%): Pinned Anchor Bullet Summary + Rich Auto-Scrolling Script
        HeroTeleprompterZone(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.77f),
            aiState = state.displayedAnswerState,
            historyCount = state.answerHistory.size,
            historyIndex = state.selectedHistoryIndex,
            onPrevAnswer = viewModel::showPreviousAnswer,
            onNextAnswer = viewModel::showNextAnswer,
            onSimulateSample = {
                viewModel.simulateQuestion(
                    "Tell me about a time you diagnosed and solved a difficult production latency bottleneck."
                )
            },
            fontSizeSp = state.preferences.teleprompterFontSizeSp,
            scrollSpeed = state.preferences.teleprompterScrollSpeed
        )
    }

    if (showCameraSnap) {
        SnapAndSolveDialog(
            hasScreenProjection = state.captureState.systemAudioActive,
            onBitmapCaptured = viewModel::onSolveSnapBitmap,
            onScreenSnapRequested = viewModel::onScreenSnap,
            onDismiss = { showCameraSnap = false }
        )
    }

    if (showSimulateDialog) {
        SimulateQuestionDialog(
            onSubmit = { q ->
                viewModel.simulateQuestion(q)
                showSimulateDialog = false
            },
            onDismiss = { showSimulateDialog = false }
        )
    }
}

@Composable
private fun TopControlBar(
    state: TeleprompterUiState,
    elapsedSec: Int,
    showSliders: Boolean,
    onToggleSliders: () -> Unit,
    onToggleCapture: () -> Unit,
    onTogglePause: () -> Unit,
    onToggleEngine: () -> Unit,
    onToggleOverlay: () -> Unit,
    onRequestSystemAudio: () -> Unit
) {
    val isCapturing = state.captureState.isCapturing
    val engineLabel = if (state.captureState.engineMode == AudioEngineMode.DEEPGRAM_NOVA3) {
        "Nova-3 WS"
    } else {
        "On-Device"
    }
    val timerText = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                onClick = onToggleCapture,
                shape = CircleShape,
                color = if (isCapturing) Color(0xFFEF4444) else Color(0xFF10B981)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isCapturing) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isCapturing) "STOP $timerText" else "LISTEN",
                        color = Color.Black,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp
                    )
                }
            }

            if (isCapturing) {
                IconButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF111827))
                ) {
                    Icon(
                        imageVector = if (state.captureState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = "Pause or Resume",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Surface(
                onClick = onToggleEngine,
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0F172A),
                modifier = Modifier.border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
            ) {
                Text(
                    text = engineLabel,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    color = Color(0xFF38BDF8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!state.captureState.systemAudioActive) {
                Surface(
                    onClick = onRequestSystemAudio,
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF0A0A0A),
                    modifier = Modifier.border(1.dp, Color(0xFF27272A), RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = "+Meet",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                        color = Color(0xFFA1A1AA),
                        fontSize = 11.sp
                    )
                }
            }

            IconButton(
                onClick = onToggleOverlay,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (state.overlayVisible) Color(0xFF0284C7) else Color(0xFF111827))
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = "Floating Overlay",
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }

            IconButton(
                onClick = onToggleSliders,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (showSliders) Color(0xFF1E293B) else Color(0xFF111827))
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Teleprompter Settings",
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun TeleprompterTuningBar(
    fontSizeSp: Float,
    scrollSpeed: Float,
    onFontSizeChange: (Float) -> Unit,
    onScrollSpeedChange: (Float) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0B0B0B),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Font: ${fontSizeSp.toInt()}sp", color = Color(0xFFE2E8F0), fontSize = 12.sp)
                Slider(
                    value = fontSizeSp,
                    onValueChange = onFontSizeChange,
                    valueRange = 14f..30f,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF34D399), activeTrackColor = Color(0xFF34D399))
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (scrollSpeed <= 0.05f) "Scroll: Off" else "Scroll: ${"%.1f".format(scrollSpeed)}x",
                    color = Color(0xFFE2E8F0),
                    fontSize = 12.sp
                )
                Slider(
                    value = scrollSpeed,
                    onValueChange = onScrollSpeedChange,
                    valueRange = 0f..2.5f,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8))
                )
            }
        }
    }
}

@Composable
private fun TopTranscriptZone(
    modifier: Modifier,
    state: TeleprompterUiState,
    onForceAnswer: () -> Unit,
    onFollowUp: () -> Unit,
    onSimulateClick: () -> Unit,
    onSwapSpeakers: () -> Unit,
    onOpenSnap: () -> Unit
) {
    val listState = rememberLazyListState()
    val turns = state.transcriptTurns
    val partial = state.livePartialTurn

    LaunchedEffect(turns.size, partial?.text) {
        val total = turns.size + if (partial != null) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Surface(
        modifier = modifier.border(1.dp, Color(0xFF18181B), RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF050505)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val personaLabel = state.activePersona?.name ?: "Default Persona"
                Text(
                    text = "${state.captureState.sttStatusText} • $personaLabel" +
                        (state.captureState.sttLatencyMs?.let { " • ${it}ms" } ?: ""),
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                AudioEqualizerBars(rms = state.captureState.audioLevelRms)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (turns.isEmpty() && partial == null) {
                    item {
                        Text(
                            text = "Tap LISTEN for live STT or tap Simulate to test a question…",
                            color = Color(0xFF52525B),
                            fontSize = 13.sp
                        )
                    }
                }
                items(turns, key = { it.id }) { turn ->
                    TranscriptLine(speaker = turn.speaker, text = turn.text, isPartial = false)
                }
                if (partial != null) {
                    item(key = "live-partial") {
                        TranscriptLine(speaker = partial.speaker, text = partial.text, isPartial = true)
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(top = 2.dp)
            ) {
                item {
                    ActionPill("Force", Icons.Default.Bolt, Color(0xFF34D399), onForceAnswer)
                }
                item {
                    ActionPill("Follow-Up", Icons.Default.AutoAwesome, Color(0xFF38BDF8), onFollowUp)
                }
                item {
                    ActionPill("Snap & Solve", Icons.Default.CameraAlt, Color(0xFFF59E0B), onOpenSnap)
                }
                item {
                    ActionPill("Simulate", Icons.Default.Quiz, Color(0xFF34D399), onSimulateClick)
                }
                item {
                    ActionPill("Swap", Icons.Default.SwapHoriz, Color(0xFFA78BFA), onSwapSpeakers)
                }
            }
        }
    }
}

@Composable
private fun AudioEqualizerBars(rms: Float) {
    val weights = listOf(0.45f, 0.85f, 1.0f, 0.7f, 0.5f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(14.dp)
    ) {
        weights.forEach { w ->
            val h = (4f + rms * 10f * w).coerceIn(3f, 14f)
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(h.dp)
                    .clip(CircleShape)
                    .background(if (rms > 0.08f) Color(0xFF34D399) else Color(0xFF27272A))
            )
        }
    }
}

@Composable
private fun TranscriptLine(speaker: SpeakerRole, text: String, isPartial: Boolean) {
    val badgeColor = when (speaker) {
        SpeakerRole.INTERVIEWER -> Color(0xFF38BDF8)
        SpeakerRole.CANDIDATE -> Color(0xFFA78BFA)
        SpeakerRole.UNKNOWN -> Color(0xFF94A3B8)
    }
    val tag = when (speaker) {
        SpeakerRole.INTERVIEWER -> "INT"
        SpeakerRole.CANDIDATE -> "YOU"
        SpeakerRole.UNKNOWN -> "MIC"
    }
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = "[$tag] ",
            color = badgeColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = text,
            color = if (isPartial) Color(0xFF94A3B8) else Color(0xFFE2E8F0),
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActionPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp)) },
        colors = AssistChipDefaults.assistChipColors(containerColor = Color(0xFF111827)),
        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = Color(0xFF1F2937))
    )
}

@Composable
private fun HeroTeleprompterZone(
    modifier: Modifier,
    aiState: AiAnswerState,
    historyCount: Int,
    historyIndex: Int?,
    onPrevAnswer: () -> Unit,
    onNextAnswer: () -> Unit,
    onSimulateSample: () -> Unit,
    fontSizeSp: Float,
    scrollSpeed: Float
) {
    val scrollState = rememberScrollState()
    val isDragged by scrollState.interactionSource.collectIsDraggedAsState()
    val clipboard = LocalClipboardManager.current

    val currentBody = when (aiState) {
        is AiAnswerState.Streaming -> aiState.body
        is AiAnswerState.Complete -> aiState.body
        else -> ""
    }

    val questionKey = when (aiState) {
        is AiAnswerState.Streaming -> aiState.questionText
        is AiAnswerState.Complete -> aiState.questionText
        else -> ""
    }
    LaunchedEffect(questionKey, historyIndex) {
        scrollState.scrollTo(0)
    }

    LaunchedEffect(scrollSpeed, currentBody.length, isDragged) {
        if (scrollSpeed > 0.05f && !isDragged && currentBody.isNotEmpty()) {
            while (true) {
                delay(32L)
                if (scrollState.value < scrollState.maxValue) {
                    val step = (2f * scrollSpeed).toInt().coerceAtLeast(1)
                    scrollState.scrollTo((scrollState.value + step).coerceAtMost(scrollState.maxValue))
                }
            }
        }
    }

    Surface(
        modifier = modifier.border(1.dp, Color(0xFF18181B), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = Color.Black
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (aiState) {
                AiAnswerState.Idle, AiAnswerState.Listening -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = "EYE-CONTACT TELEPROMPTER READY",
                                color = Color(0xFF34D399),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                            Text(
                                text = "3-bullet glanceable anchors + tailored scripts stream here at sub-second latency when an interviewer finishes speaking.",
                                color = Color(0xFF71717A),
                                fontSize = 14.sp
                            )
                            Button(
                                onClick = onSimulateSample,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF065F46),
                                    contentColor = Color(0xFF6EE7B7)
                                )
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" Run Sample Interview Question", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                is AiAnswerState.Suppressed -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Quiet Mode — ${aiState.reason}",
                            color = Color(0xFF52525B),
                            fontSize = 14.sp
                        )
                    }
                }

                is AiAnswerState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = aiState.message,
                            color = Color(0xFFF87171),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                is AiAnswerState.Streaming, is AiAnswerState.Complete -> {
                    val category = if (aiState is AiAnswerState.Streaming) aiState.category else (aiState as AiAnswerState.Complete).category
                    val anchors = if (aiState is AiAnswerState.Streaming) aiState.anchors else (aiState as AiAnswerState.Complete).anchors
                    val latencyMs = if (aiState is AiAnswerState.Streaming) aiState.latencyMs else (aiState as AiAnswerState.Complete).latencyMs
                    val isStreaming = aiState is AiAnswerState.Streaming

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryBadge(category = category, isStreaming = isStreaming)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (historyCount > 1) {
                                IconButton(onClick = onPrevAnswer, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous answer", tint = Color(0xFF94A3B8))
                                }
                                Text(
                                    text = if (historyIndex != null) "${historyIndex + 1}/$historyCount" else "Live",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                                IconButton(onClick = onNextAnswer, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next answer", tint = Color(0xFF94A3B8))
                                }
                            }
                            if (latencyMs != null) {
                                Text(
                                    text = "${latencyMs}ms",
                                    color = Color(0xFF34D399),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (currentBody.isNotBlank()) {
                                IconButton(
                                    onClick = { clipboard.setText(AnnotatedString(currentBody)) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy answer", tint = Color(0xFF94A3B8), modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }

                    if (anchors.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0xFF065F46), RoundedCornerShape(14.dp)),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF031A13)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                anchors.forEach { bullet ->
                                    Text(
                                        text = "• $bullet",
                                        color = Color(0xFF6EE7B7),
                                        fontSize = (fontSizeSp * 0.85f).coerceAtLeast(14f).sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FormattedTeleprompterBody(
                            body = currentBody.ifBlank { "Generating response…" },
                            fontSizeSp = fontSizeSp,
                            onCopyCode = { code -> clipboard.setText(AnnotatedString(code)) }
                        )
                        Spacer(Modifier.height(48.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FormattedTeleprompterBody(
    body: String,
    fontSizeSp: Float,
    onCopyCode: (String) -> Unit
) {
    val segments = remember(body) { splitCodeBlocks(body) }
    segments.forEach { (isCode, content) ->
        if (isCode) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0B1120),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("CLEAN CODE", color = Color(0xFFF59E0B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { onCopyCode(content) }, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy code", tint = Color(0xFF94A3B8), modifier = Modifier.size(14.dp))
                        }
                    }
                    Text(
                        text = content,
                        color = Color(0xFFE2E8F0),
                        fontSize = (fontSizeSp * 0.78f).coerceAtLeast(12f).sp,
                        lineHeight = (fontSizeSp * 1.15f).sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        } else {
            Text(
                text = formatRichSpokenText(content),
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp * 1.42f).sp
            )
        }
    }
}

private fun splitCodeBlocks(text: String): List<Pair<Boolean, String>> {
    val out = mutableListOf<Pair<Boolean, String>>()
    val regex = Regex("```[a-zA-Z]*\\n?([\\s\\S]*?)```")
    var lastEnd = 0
    for (match in regex.findAll(text)) {
        if (match.range.first > lastEnd) {
            val prose = text.substring(lastEnd, match.range.first).trim()
            if (prose.isNotEmpty()) out.add(false to prose)
        }
        out.add(true to match.groupValues[1].trim())
        lastEnd = match.range.last + 1
    }
    if (lastEnd < text.length) {
        val tail = text.substring(lastEnd).trim()
        if (tail.isNotEmpty()) out.add(false to tail)
    }
    return if (out.isEmpty()) listOf(false to text) else out
}

private fun formatRichSpokenText(text: String): AnnotatedString = buildAnnotatedString {
    val lines = text.lines()
    lines.forEachIndexed { idx, line ->
        val trimmed = line.trimStart()
        val starTag = listOf("[S]", "[T]", "[A]", "[R]").firstOrNull { trimmed.startsWith(it) }
        if (starTag != null) {
            withStyle(SpanStyle(color = Color(0xFF34D399), fontWeight = FontWeight.ExtraBold)) {
                append(starTag)
            }
            appendBoldMarkdown(trimmed.removePrefix(starTag))
        } else {
            appendBoldMarkdown(line)
        }
        if (idx < lines.lastIndex) append("\n")
    }
}

private fun AnnotatedString.Builder.appendBoldMarkdown(segment: String) {
    val boldRegex = Regex("\\*\\*(.*?)\\*\\*")
    var cursor = 0
    for (match in boldRegex.findAll(segment)) {
        if (match.range.first > cursor) {
            withStyle(SpanStyle(color = Color.White)) {
                append(segment.substring(cursor, match.range.first))
            }
        }
        withStyle(SpanStyle(color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)) {
            append(match.groupValues[1])
        }
        cursor = match.range.last + 1
    }
    if (cursor < segment.length) {
        withStyle(SpanStyle(color = Color.White)) {
            append(segment.substring(cursor))
        }
    }
}

@Composable
private fun SimulateQuestionDialog(
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = { Text("Simulate Interview Question", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Type or paste question") },
                minLines = 3
            )
        },
        confirmButton = {
            Button(onClick = { onSubmit(input) }) { Text("Stream Answer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun CategoryBadge(category: QuestionCategory, isStreaming: Boolean) {
    val color = when (category) {
        QuestionCategory.BEHAVIORAL -> Color(0xFF34D399)
        QuestionCategory.TECHNICAL -> Color(0xFF38BDF8)
        QuestionCategory.CODING -> Color(0xFFF59E0B)
        QuestionCategory.SMALL_TALK -> Color(0xFF71717A)
        QuestionCategory.GENERAL -> Color(0xFFA78BFA)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isStreaming) Color(0xFF34D399) else color)
        )
        Text(
            text = if (isStreaming) "${category.name} • STREAMING" else category.name,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
    }
}
