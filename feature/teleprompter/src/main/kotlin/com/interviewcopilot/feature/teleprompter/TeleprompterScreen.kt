package com.interviewcopilot.feature.teleprompter

import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.interviewcopilot.core.common.FillerWordAnalyzer
import com.interviewcopilot.core.model.AiAnswerState
import com.interviewcopilot.core.model.AnswerToneMode
import com.interviewcopilot.core.model.AudioEngineMode
import com.interviewcopilot.core.model.QuestionCategory
import com.interviewcopilot.core.model.SpeakerRole
import com.interviewcopilot.core.ui.RichAnswerBody
import com.interviewcopilot.core.ui.estimateSpokenSeconds
import kotlinx.coroutines.delay

@Composable
fun TeleprompterScreen(
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onToggleOverlay: () -> Unit,
    onRequestScreenAudioConsent: () -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: TeleprompterViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showCameraSnap by remember { mutableStateOf(false) }
    var showSliders by remember { mutableStateOf(false) }
    var showSimulateDialog by remember { mutableStateOf(false) }
    var focusMode by remember { mutableStateOf(false) }
    var useSerifFont by remember { mutableStateOf(false) }
    var quickQuestionInput by remember { mutableStateOf("") }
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

    LaunchedEffect(state.bookmarkedToast) {
        if (state.bookmarkedToast != null) {
            delay(2000L)
            viewModel.clearBookmarkToast()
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
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TopControlBar(
            state = state,
            elapsedSec = elapsedSec,
            showSliders = showSliders,
            focusMode = focusMode,
            onToggleSliders = { showSliders = !showSliders },
            onToggleFocusMode = { focusMode = !focusMode },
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
                selectedTone = state.preferences.answerToneMode,
                useSerifFont = useSerifFont,
                onFontSizeChange = viewModel::updateFontSize,
                onScrollSpeedChange = viewModel::updateScrollSpeed,
                onToneSelected = viewModel::setAnswerToneMode,
                onToggleSerif = { useSerifFont = !useSerifFont }
            )
        }

        AnimatedVisibility(visible = !focusMode) {
            TopTranscriptZone(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp),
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
        }

        state.bookmarkedToast?.let { msg ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF064E3B),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    color = Color(0xFF6EE7B7),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        HeroTeleprompterZone(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            aiState = state.displayedAnswerState,
            hasGeminiKey = state.hasGeminiKey,
            overlayGranted = Settings.canDrawOverlays(context),
            personaName = state.activePersona?.name ?: "Default Persona",
            selectedTone = state.preferences.answerToneMode,
            historyCount = state.answerHistory.size,
            historyIndex = state.selectedHistoryIndex,
            onPrevAnswer = viewModel::showPreviousAnswer,
            onNextAnswer = viewModel::showNextAnswer,
            onRefineDirective = viewModel::refineWithDirective,
            onBookmarkStar = viewModel::bookmarkCurrentAnswerToVault,
            onToneSelected = viewModel::setAnswerToneMode,
            onSimulateQuestion = viewModel::simulateQuestion,
            onOpenSettings = onOpenSettings,
            onOpenOverlaySettings = onToggleOverlay,
            fontSizeSp = state.preferences.teleprompterFontSizeSp,
            scrollSpeed = state.preferences.teleprompterScrollSpeed,
            fontFamily = if (useSerifFont) FontFamily.Serif else FontFamily.SansSerif
        )

        AnimatedVisibility(visible = !focusMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = quickQuestionInput,
                    onValueChange = { quickQuestionInput = it },
                    placeholder = { Text("Ask any interview question…", fontSize = 13.sp, color = Color(0xFF64748B)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color(0xFFE2E8F0),
                        focusedBorderColor = Color(0xFF34D399),
                        unfocusedBorderColor = Color(0xFF1E293B),
                        focusedContainerColor = Color(0xFF05070B),
                        unfocusedContainerColor = Color(0xFF05070B)
                    ),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = {
                        if (quickQuestionInput.isNotBlank()) {
                            viewModel.simulateQuestion(quickQuestionInput)
                            quickQuestionInput = ""
                        }
                    },
                    shape = CircleShape,
                    color = Color(0xFF34D399),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send question", tint = Color.Black, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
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
    focusMode: Boolean,
    onToggleSliders: () -> Unit,
    onToggleFocusMode: () -> Unit,
    onToggleCapture: () -> Unit,
    onTogglePause: () -> Unit,
    onToggleEngine: () -> Unit,
    onToggleOverlay: () -> Unit,
    onRequestSystemAudio: () -> Unit
) {
    val isCapturing = state.captureState.isCapturing
    val engineLabel = if (state.captureState.engineMode == AudioEngineMode.DEEPGRAM_NOVA3) {
        "Nova-3"
    } else {
        "On-Device"
    }
    val timerText = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60)
    val pillColor by animateColorAsState(
        targetValue = if (isCapturing) Color(0xFFEF4444) else Color(0xFF34D399),
        label = "captureBtn"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Surface(
                onClick = onToggleCapture,
                shape = CircleShape,
                color = pillColor
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isCapturing) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(15.dp)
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
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF111827))
                ) {
                    Icon(
                        imageVector = if (state.captureState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = "Pause or Resume",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Surface(
                onClick = onToggleEngine,
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0B1120),
                modifier = Modifier.border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
            ) {
                Text(
                    text = engineLabel,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    color = Color(0xFF38BDF8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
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
                        fontSize = 10.sp
                    )
                }
            }

            IconButton(
                onClick = onToggleFocusMode,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (focusMode) Color(0xFF065F46) else Color(0xFF111827))
            ) {
                Icon(
                    imageVector = if (focusMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    contentDescription = "Focus Mode",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(
                onClick = onToggleOverlay,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (state.overlayVisible) Color(0xFF0284C7) else Color(0xFF111827))
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = "Floating Overlay",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(
                onClick = onToggleSliders,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (showSliders) Color(0xFF1E293B) else Color(0xFF111827))
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Teleprompter Settings",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun TeleprompterTuningBar(
    fontSizeSp: Float,
    scrollSpeed: Float,
    selectedTone: AnswerToneMode,
    useSerifFont: Boolean,
    onFontSizeChange: (Float) -> Unit,
    onScrollSpeedChange: (Float) -> Unit,
    onToneSelected: (AnswerToneMode) -> Unit,
    onToggleSerif: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF090D16),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = useSerifFont,
                        onClick = onToggleSerif,
                        label = { Text(if (useSerifFont) "Font: Serif" else "Font: Sans", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF0F2942),
                            selectedLabelColor = Color(0xFF38BDF8),
                            containerColor = Color(0xFF111827),
                            labelColor = Color(0xFF94A3B8)
                        )
                    )
                }
                items(AnswerToneMode.entries) { mode ->
                    FilterChip(
                        selected = mode == selectedTone,
                        onClick = { onToneSelected(mode) },
                        label = { Text(mode.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF065F46),
                            selectedLabelColor = Color(0xFF6EE7B7),
                            containerColor = Color(0xFF111827),
                            labelColor = Color(0xFF94A3B8)
                        )
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Font: ${fontSizeSp.toInt()}sp", color = Color(0xFFE2E8F0), fontSize = 11.sp)
                Slider(
                    value = fontSizeSp,
                    onValueChange = onFontSizeChange,
                    valueRange = 14f..30f,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF34D399), activeTrackColor = Color(0xFF34D399))
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (scrollSpeed <= 0.05f) "Scroll: Off" else "Scroll: ${"%.1f".format(scrollSpeed)}x",
                    color = Color(0xFFE2E8F0),
                    fontSize = 11.sp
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
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    Surface(
        modifier = modifier.border(1.dp, Color(0xFF18181B), RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF05070B)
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
                val candidateFillerCount = remember(turns) {
                    FillerWordAnalyzer.analyze(
                        turns.filter { it.speaker == SpeakerRole.CANDIDATE }.map { it.text }
                    ).sumOf { it.count }
                }
                Text(
                    text = "${state.captureState.sttStatusText} • $personaLabel" +
                        (state.captureState.sttLatencyMs?.let { " • ${it}ms" } ?: ""),
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                )
                if (candidateFillerCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF2B1803),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text(
                            text = "Fillers: $candidateFillerCount",
                            color = Color(0xFFFBBF24),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                DynamicWaveformCanvas(rms = state.captureState.audioLevelRms)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (turns.isEmpty() && partial == null) {
                    item {
                        Text(
                            text = "Tap LISTEN for live STT or pick a warmup question below…",
                            color = Color(0xFF52525B),
                            fontSize = 12.sp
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
                item { ActionPill("Force", Icons.Default.Bolt, Color(0xFF34D399), onForceAnswer) }
                item { ActionPill("Follow-Up", Icons.Default.AutoAwesome, Color(0xFF38BDF8), onFollowUp) }
                item { ActionPill("Snap & Solve", Icons.Default.CameraAlt, Color(0xFFF59E0B), onOpenSnap) }
                item { ActionPill("Simulate", Icons.Default.Quiz, Color(0xFF34D399), onSimulateClick) }
                item { ActionPill("Swap", Icons.Default.SwapHoriz, Color(0xFFA78BFA), onSwapSpeakers) }
            }
        }
    }
}

@Composable
private fun DynamicWaveformCanvas(rms: Float) {
    val animatedRms by animateFloatAsState(targetValue = rms, animationSpec = tween(90), label = "rms")
    Canvas(modifier = Modifier.width(54.dp).height(16.dp)) {
        val bars = 7
        val barWidth = size.width / (bars * 2f - 1f)
        val factors = listOf(0.4f, 0.7f, 0.95f, 1.0f, 0.85f, 0.65f, 0.45f)
        val brush = Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF34D399)))
        for (i in 0 until bars) {
            val h = (3.dp.toPx() + animatedRms * size.height * factors[i]).coerceIn(3.dp.toPx(), size.height)
            val top = (size.height - h) / 2f
            drawRoundRect(
                brush = if (animatedRms > 0.05f) brush else Brush.verticalGradient(listOf(Color(0xFF27272A), Color(0xFF27272A))),
                topLeft = Offset(i * barWidth * 2f, top),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(4f, 4f)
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
        Text("[$tag] ", color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(
            text = text,
            color = if (isPartial) Color(0xFF94A3B8) else Color(0xFFE2E8F0),
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActionPill(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp)) },
        colors = AssistChipDefaults.assistChipColors(containerColor = Color(0xFF0F172A)),
        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = Color(0xFF1E293B))
    )
}

@Composable
private fun HeroTeleprompterZone(
    modifier: Modifier,
    aiState: AiAnswerState,
    hasGeminiKey: Boolean,
    overlayGranted: Boolean,
    personaName: String,
    selectedTone: AnswerToneMode,
    historyCount: Int,
    historyIndex: Int?,
    onPrevAnswer: () -> Unit,
    onNextAnswer: () -> Unit,
    onRefineDirective: (String) -> Unit,
    onBookmarkStar: () -> Unit,
    onToneSelected: (AnswerToneMode) -> Unit,
    onSimulateQuestion: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    fontSizeSp: Float,
    scrollSpeed: Float,
    fontFamily: FontFamily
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
    LaunchedEffect(questionKey, historyIndex) { scrollState.scrollTo(0) }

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
        modifier = modifier.border(1.dp, Color(0xFF1E293B), RoundedCornerShape(18.dp)),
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
                    ReadyStateDashboard(
                        hasGeminiKey = hasGeminiKey,
                        overlayGranted = overlayGranted,
                        personaName = personaName,
                        selectedTone = selectedTone,
                        onToneSelected = onToneSelected,
                        onSimulateQuestion = onSimulateQuestion,
                        onOpenSettings = onOpenSettings,
                        onOpenOverlaySettings = onOpenOverlaySettings
                    )
                }

                is AiAnswerState.Suppressed -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Quiet Mode — ${aiState.reason}", color = Color(0xFF52525B), fontSize = 14.sp)
                    }
                }

                is AiAnswerState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(aiState.message, color = Color(0xFFF87171), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            if (!hasGeminiKey) {
                                Button(onClick = onOpenSettings) { Text("Add Gemini Key in Settings") }
                            }
                        }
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (historyCount > 1) {
                                IconButton(onClick = onPrevAnswer, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Prev", tint = Color(0xFF94A3B8))
                                }
                                Text(
                                    text = if (historyIndex != null) "${historyIndex + 1}/$historyCount" else "Live",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 10.sp
                                )
                                IconButton(onClick = onNextAnswer, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next", tint = Color(0xFF94A3B8))
                                }
                            }
                            if (latencyMs != null) {
                                val readSec = estimateSpokenSeconds(currentBody)
                                val paceLabel = if (readSec > 0) "${latencyMs}ms • ~${readSec}s" else "${latencyMs}ms"
                                Text(paceLabel, color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            if (!isStreaming) {
                                IconButton(onClick = onBookmarkStar, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Default.BookmarkAdd, contentDescription = "Save to STAR Bank", tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                                }
                            }
                            if (currentBody.isNotBlank()) {
                                IconButton(
                                    onClick = { clipboard.setText(AnnotatedString(currentBody)) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = Color(0xFF94A3B8), modifier = Modifier.size(15.dp))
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
                                        fontSize = (fontSizeSp * 0.84f).coerceAtLeast(14f).sp,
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
                        RichAnswerBody(
                            text = currentBody.ifBlank { "Thinking & streaming…" },
                            fontSizeSp = fontSizeSp,
                            fontFamily = fontFamily,
                            showCodeCopyButton = true
                        )
                        Spacer(Modifier.height(24.dp))
                    }

                    // Tactical Post-Answer Refinement Bar
                    if (!isStreaming) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                RefineChip("+ Metrics") {
                                    onRefineDirective("Inject concrete quantified metrics and business impact from the Resume.")
                                }
                            }
                            item {
                                RefineChip("30s Crisp") {
                                    onRefineDirective("Condense into a punchy 30-second version without losing key substance.")
                                }
                            }
                            item {
                                RefineChip("Trade-offs") {
                                    onRefineDirective("Add architectural trade-offs, failure modes, and scalability limits.")
                                }
                            }
                            item {
                                RefineChip("Simplify") {
                                    onRefineDirective("Explain more simply and conversationally for spoken delivery.")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RefineChip(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF0B1120),
        modifier = Modifier.border(1.dp, Color(0xFF1E293B), RoundedCornerShape(999.dp))
    ) {
        Text(
            text = label,
            color = Color(0xFF38BDF8),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ReadyStateDashboard(
    hasGeminiKey: Boolean,
    overlayGranted: Boolean,
    personaName: String,
    selectedTone: AnswerToneMode,
    onToneSelected: (AnswerToneMode) -> Unit,
    onSimulateQuestion: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "COPILOT READINESS",
            color = Color(0xFF34D399),
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )

        if (!hasGeminiKey) {
            Surface(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0A1424),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF1E3A5F), RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Quick Setup (30 seconds)", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = "1. Add your free Gemini API key in Settings (encrypted locally AES-256-GCM).\n2. Import your PDF/TXT Resume in Vault → Ready!",
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Text("Tap here to add Gemini Key →", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                ReadinessPill(
                    label = if (hasGeminiKey) "Gemini Key ✓" else "Add Gemini Key",
                    ready = hasGeminiKey,
                    onClick = onOpenSettings
                )
            }
            item {
                ReadinessPill(
                    label = if (overlayGranted) "Overlay ✓" else "Enable Overlay",
                    ready = overlayGranted,
                    onClick = onOpenOverlaySettings
                )
            }
            item {
                ReadinessPill(
                    label = personaName,
                    ready = true,
                    onClick = {}
                )
            }
        }

        Text(
            text = "RESPONSE DEPTH & TONE",
            color = Color(0xFF94A3B8),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(AnswerToneMode.entries) { mode ->
                FilterChip(
                    selected = mode == selectedTone,
                    onClick = { onToneSelected(mode) },
                    label = { Text(mode.label, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF065F46),
                        selectedLabelColor = Color(0xFF6EE7B7),
                        containerColor = Color(0xFF0B1120),
                        labelColor = Color(0xFF94A3B8)
                    )
                )
            }
        }

        Text(
            text = "INSTANT WARMUP QUESTIONS",
            color = Color(0xFF94A3B8),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )

        WarmupQuestionCard(
            category = "BEHAVIORAL",
            prompt = "Tell me about a time you solved a high-stakes production latency issue.",
            onClick = { onSimulateQuestion("Tell me about a time you solved a high-stakes production latency issue.") }
        )
        WarmupQuestionCard(
            category = "TECHNICAL",
            prompt = "How would you architect a zero-drop Foreground Service audio streaming pipeline?",
            onClick = { onSimulateQuestion("How would you architect a zero-drop Foreground Service audio streaming pipeline?") }
        )
        WarmupQuestionCard(
            category = "CODING",
            prompt = "Design a thread-safe O(1) LRU Cache in Kotlin and explain its complexity.",
            onClick = { onSimulateQuestion("Design a thread-safe O(1) LRU Cache in Kotlin and explain its complexity.") }
        )
    }
}

@Composable
private fun ReadinessPill(label: String, ready: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (ready) Color(0xFF031A13) else Color(0xFF2B1803),
        modifier = Modifier.border(
            1.dp,
            if (ready) Color(0xFF065F46) else Color(0xFFD97706),
            RoundedCornerShape(999.dp)
        )
    ) {
        Text(
            text = label,
            color = if (ready) Color(0xFF6EE7B7) else Color(0xFFFBBF24),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun WarmupQuestionCard(category: String, prompt: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF070A0F),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(category, color = Color(0xFF38BDF8), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
            Text(prompt, color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun SimulateQuestionDialog(onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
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
        confirmButton = { Button(onClick = { onSubmit(input) }) { Text("Stream Answer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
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
    val pulseTransition = rememberInfiniteTransition(label = "streamPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
        label = "pulseAlpha"
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background((if (isStreaming) Color(0xFF34D399) else color).copy(alpha = if (isStreaming) pulseAlpha else 1f))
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
