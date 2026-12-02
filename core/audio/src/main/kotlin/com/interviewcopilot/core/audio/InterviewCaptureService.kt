package com.interviewcopilot.core.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.interviewcopilot.core.ai.GeminiReasoningEngine
import com.interviewcopilot.core.common.IoDispatcher
import com.interviewcopilot.core.database.repository.SessionHistoryRepository
import com.interviewcopilot.core.database.repository.UserPreferencesRepository
import com.interviewcopilot.core.database.repository.VaultRepository
import com.interviewcopilot.core.model.AiAnswerState
import com.interviewcopilot.core.model.AnswerTriggerMode
import com.interviewcopilot.core.model.AudioEngineMode
import com.interviewcopilot.core.model.SpeakerRole
import com.interviewcopilot.core.model.TranscriptTurn
import com.interviewcopilot.core.network.deepgram.DeepgramEvent
import com.interviewcopilot.core.network.deepgram.DeepgramStreamingClient
import com.interviewcopilot.core.security.ApiKeyVault
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@AndroidEntryPoint
class InterviewCaptureService : LifecycleService() {

    @Inject lateinit var sessionBus: SessionBus
    @Inject lateinit var audioRouter: AudioSourceRouter
    @Inject lateinit var onDeviceEngine: OnDeviceSpeechEngine
    @Inject lateinit var deepgramClient: DeepgramStreamingClient
    @Inject lateinit var reasoningEngine: GeminiReasoningEngine
    @Inject lateinit var projectionStore: MediaProjectionTokenStore
    @Inject lateinit var apiKeyVault: ApiKeyVault
    @Inject lateinit var prefsRepository: UserPreferencesRepository
    @Inject lateinit var vaultRepository: VaultRepository
    @Inject lateinit var sessionHistoryRepository: SessionHistoryRepository
    @Inject @IoDispatcher lateinit var ioDispatcher: CoroutineDispatcher

    private var activeSessionId: Long? = null
    private var aiJob: Job? = null
    private var deepgramCollectJob: Job? = null
    private var lastDeepgramFinalBuffer = StringBuilder()
    private var lastDeepgramSpeakerIndex = 0
    private var currentEngineMode = AudioEngineMode.ON_DEVICE
    private var speakerSwapped = false

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        observeCommands()
        observePreferences()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> startSession()
            ACTION_STOP -> stopSession()
            ACTION_TOGGLE_PAUSE -> togglePause()
            ACTION_RESTORE_OVERLAY -> {
                sessionBus.setOverlayPanicHidden(false)
                sessionBus.setOverlayVisible(true)
            }
            ACTION_UPGRADE_PROJECTION -> upgradeWithProjection()
        }
        return START_STICKY
    }

    private fun observePreferences() {
        lifecycleScope.launch {
            prefsRepository.preferences.collect { prefs ->
                speakerSwapped = prefs.swapSpeakers
                val previousEngine = currentEngineMode
                currentEngineMode = prefs.audioEngineMode
                sessionBus.updateCaptureState {
                    it.copy(
                        engineMode = prefs.audioEngineMode,
                        speakerSwapped = prefs.swapSpeakers
                    )
                }
                if (sessionBus.captureState.value.isCapturing && previousEngine != prefs.audioEngineMode) {
                    restartAudioPipeline()
                }
            }
        }
    }

    private fun observeCommands() {
        lifecycleScope.launch {
            sessionBus.commands.collect { cmd ->
                when (cmd) {
                    CopilotCommand.ForceAnswer -> triggerManualAnswer(AnswerTriggerMode.FORCE_ANSWER)
                    CopilotCommand.FollowUpElaborate -> triggerManualAnswer(AnswerTriggerMode.FOLLOW_UP)
                    is CopilotCommand.RefineAnswer -> triggerManualAnswer(
                        mode = AnswerTriggerMode.FOLLOW_UP,
                        customDirective = cmd.directive
                    )
                    is CopilotCommand.SimulateQuestion -> {
                        handleFinalUtterance(
                            text = cmd.question,
                            speaker = SpeakerRole.INTERVIEWER,
                            speakerIndex = null
                        )
                    }
                    is CopilotCommand.SolveSnapBitmap -> solveSnapBitmap(cmd.bitmap)
                    CopilotCommand.SwapSpeakers -> {
                        val next = !speakerSwapped
                        prefsRepository.setSwapSpeakers(next)
                    }
                    CopilotCommand.TogglePause -> togglePause()
                    CopilotCommand.StopSession -> stopSession()
                    CopilotCommand.RequestScreenSnap -> captureScreenAndSolve()
                }
            }
        }
    }

    private fun startSession() {
        promoteForeground(withMediaProjection = projectionStore.hasConsent())
        if (sessionBus.captureState.value.isCapturing) return

        lifecycleScope.launch {
            val prefs = prefsRepository.preferences.first()
            currentEngineMode = prefs.audioEngineMode
            speakerSwapped = prefs.swapSpeakers

            val personaId = vaultRepository.ensureSeededDefaultPersona()
            val persona = vaultRepository.getPersona(prefs.activePersonaId)
                ?: vaultRepository.getPersona(personaId)

            val sessionId = sessionHistoryRepository.startSession(
                personaId = persona?.id ?: personaId,
                personaName = persona?.name ?: "Interview Session",
                engineMode = currentEngineMode
            )
            activeSessionId = sessionId
            sessionBus.clearTranscripts()
            sessionBus.setAiAnswerState(AiAnswerState.Listening)
            sessionBus.updateCaptureState {
                it.copy(
                    isCapturing = true,
                    isPaused = false,
                    engineMode = currentEngineMode,
                    activeSessionId = sessionId,
                    sttStatusText = "Starting..."
                )
            }
            startAudioPipeline()
        }
    }

    private fun upgradeWithProjection() {
        if (projectionStore.hasConsent()) {
            promoteForeground(withMediaProjection = true)
            if (sessionBus.captureState.value.isCapturing) {
                restartAudioPipeline()
            }
        }
    }

    private fun promoteForeground(withMediaProjection: Boolean) {
        val notification = buildNotification(isPaused = sessionBus.captureState.value.isPaused)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (withMediaProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun restartAudioPipeline() {
        stopAudioPipeline()
        if (sessionBus.captureState.value.isCapturing && !sessionBus.captureState.value.isPaused) {
            startAudioPipeline()
        }
    }

    private fun startAudioPipeline() {
        val projection = resolveMediaProjection()
        sessionBus.updateCaptureState {
            it.copy(systemAudioActive = projection != null)
        }

        if (currentEngineMode == AudioEngineMode.DEEPGRAM_NOVA3) {
            val dgKey = apiKeyVault.getDeepgramApiKey()
            if (dgKey.isNullOrBlank()) {
                sessionBus.updateCaptureState {
                    it.copy(sttStatusText = "No Deepgram key — fallback On-Device")
                }
                startOnDevicePipeline()
                return
            }
            startDeepgramPipeline(dgKey, projection)
        } else {
            startOnDevicePipeline()
        }
    }

    private fun resolveMediaProjection(): MediaProjection? {
        projectionStore.activeProjection?.let { return it }
        val code = projectionStore.resultCode ?: return null
        val data = projectionStore.resultData ?: return null
        val mgr = getSystemService(MediaProjectionManager::class.java) ?: return null
        return runCatching { mgr.getMediaProjection(code, data) }.getOrNull()?.also {
            projectionStore.activeProjection = it
        }
    }

    private fun startOnDevicePipeline() {
        onDeviceEngine.start(
            onPartial = { text ->
                sessionBus.setLivePartial(
                    TranscriptTurn(
                        id = "partial",
                        speaker = SpeakerRole.INTERVIEWER,
                        text = text,
                        isFinal = false
                    )
                )
            },
            onFinal = { text ->
                handleFinalUtterance(text = text, speaker = SpeakerRole.INTERVIEWER, speakerIndex = null)
            },
            onRms = { rms ->
                sessionBus.updateCaptureState { it.copy(audioLevelRms = rms) }
            },
            onStatus = { status ->
                sessionBus.updateCaptureState { it.copy(sttStatusText = status) }
            }
        )
    }

    private fun startDeepgramPipeline(apiKey: String, mediaProjection: MediaProjection?) {
        lastDeepgramFinalBuffer.clear()
        deepgramCollectJob?.cancel()
        deepgramCollectJob = lifecycleScope.launch {
            deepgramClient.events.collect { event ->
                when (event) {
                    is DeepgramEvent.Connected -> {
                        sessionBus.updateCaptureState {
                            it.copy(
                                sttStatusText = "Deepgram Nova-3 Live",
                                sttLatencyMs = event.handshakeLatencyMs
                            )
                        }
                    }
                    is DeepgramEvent.Transcript -> {
                        val mappedRole = mapSpeakerRole(event.speakerIndex)
                        if (!event.isFinal) {
                            sessionBus.setLivePartial(
                                TranscriptTurn(
                                    id = "partial-dg",
                                    speaker = mappedRole,
                                    text = event.text,
                                    isFinal = false,
                                    speakerIndex = event.speakerIndex
                                )
                            )
                        } else {
                            if (lastDeepgramFinalBuffer.isNotEmpty()) {
                                lastDeepgramFinalBuffer.append(' ')
                            }
                            lastDeepgramFinalBuffer.append(event.text)
                            lastDeepgramSpeakerIndex = event.speakerIndex

                            if (event.speechFinal) {
                                flushDeepgramBuffer()
                            }
                        }
                    }
                    DeepgramEvent.UtteranceEnd -> {
                        flushDeepgramBuffer()
                    }
                    is DeepgramEvent.Error -> {
                        sessionBus.updateCaptureState {
                            it.copy(sttStatusText = "DG Error: ${event.message}")
                        }
                    }
                    DeepgramEvent.Disconnected -> {
                        sessionBus.updateCaptureState {
                            it.copy(sttStatusText = "Deepgram Disconnected")
                        }
                    }
                }
            }
        }

        deepgramClient.connect(apiKey = apiKey, utteranceEndMs = 1200)
        audioRouter.startPcmCapture(
            scope = lifecycleScope,
            mediaProjection = mediaProjection,
            onPcmFrame = { pcm -> deepgramClient.sendPcmFrame(pcm) },
            onRmsLevel = { rms ->
                sessionBus.updateCaptureState { it.copy(audioLevelRms = rms) }
            }
        )
    }

    private fun flushDeepgramBuffer() {
        val text = lastDeepgramFinalBuffer.toString().trim()
        lastDeepgramFinalBuffer.clear()
        if (text.isEmpty()) return
        val role = mapSpeakerRole(lastDeepgramSpeakerIndex)
        handleFinalUtterance(text = text, speaker = role, speakerIndex = lastDeepgramSpeakerIndex)
    }

    private fun mapSpeakerRole(speakerIndex: Int): SpeakerRole {
        val baseIsInterviewer = (speakerIndex % 2 == 0)
        val isInterviewer = if (speakerSwapped) !baseIsInterviewer else baseIsInterviewer
        return if (isInterviewer) SpeakerRole.INTERVIEWER else SpeakerRole.CANDIDATE
    }

    private fun handleFinalUtterance(
        text: String,
        speaker: SpeakerRole,
        speakerIndex: Int?
    ) {
        val turn = TranscriptTurn(
            id = UUID.randomUUID().toString(),
            speaker = speaker,
            text = text,
            isFinal = true,
            speakerIndex = speakerIndex
        )
        sessionBus.appendFinalTurn(turn)

        val sid = activeSessionId
        if (sid != null) {
            lifecycleScope.launch(ioDispatcher) {
                sessionHistoryRepository.recordTranscriptTurn(sid, turn)
            }
        }

        val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }
        if (speaker != SpeakerRole.CANDIDATE && wordCount >= 3) {
            launchAiStream(question = text, mode = AnswerTriggerMode.AUTO_TURN)
        }
    }

    private fun triggerManualAnswer(
        mode: AnswerTriggerMode,
        customDirective: String? = null
    ) {
        val partial = sessionBus.livePartialTurn.value?.text.orEmpty()
        val lastInterviewer = sessionBus.transcriptTurns.value
            .lastOrNull { it.speaker != SpeakerRole.CANDIDATE }?.text
            ?: sessionBus.transcriptTurns.value.lastOrNull()?.text.orEmpty()

        val question = partial.ifBlank { lastInterviewer }
        if (question.isBlank()) {
            sessionBus.setAiAnswerState(
                AiAnswerState.Error("No transcript question detected yet.")
            )
            return
        }
        val prevBody = when (val curr = sessionBus.aiAnswerState.value) {
            is AiAnswerState.Complete -> curr.body
            is AiAnswerState.Streaming -> curr.body
            else -> null
        }
        launchAiStream(
            question = question,
            mode = mode,
            previousAnswer = prevBody,
            customDirective = customDirective
        )
    }

    private fun launchAiStream(
        question: String,
        mode: AnswerTriggerMode,
        previousAnswer: String? = null,
        customDirective: String? = null
    ) {
        aiJob?.cancel()
        aiJob = lifecycleScope.launch {
            val prefs = prefsRepository.preferences.first()
            val persona = vaultRepository.getPersona(prefs.activePersonaId)
            val stories = persona?.let { vaultRepository.getStarStories(it.id) }.orEmpty()
            val recent = sessionBus.transcriptTurns.value

            reasoningEngine.streamAnswer(
                question = question,
                recentTurns = recent,
                persona = persona,
                starStories = stories,
                triggerMode = mode,
                toneMode = prefs.answerToneMode,
                previousAnswer = previousAnswer,
                customDirective = customDirective
            ).collect { state ->
                sessionBus.setAiAnswerState(state)
                if (state is AiAnswerState.Complete) {
                    activeSessionId?.let { sid ->
                        sessionHistoryRepository.recordAiSuggestion(
                            sessionId = sid,
                            questionText = state.questionText,
                            category = state.category,
                            anchors = state.anchors,
                            fullAnswer = state.body,
                            latencyMs = state.latencyMs
                        )
                    }
                }
            }
        }
    }

    private fun solveSnapBitmap(bitmap: Bitmap) {
        aiJob?.cancel()
        aiJob = lifecycleScope.launch {
            val prefs = prefsRepository.preferences.first()
            val persona = vaultRepository.getPersona(prefs.activePersonaId)
            val stories = persona?.let { vaultRepository.getStarStories(it.id) }.orEmpty()
            val recent = sessionBus.transcriptTurns.value

            reasoningEngine.streamMultimodalSnap(
                bitmap = bitmap,
                recentTurns = recent,
                persona = persona,
                starStories = stories
            ).collect { state ->
                sessionBus.setAiAnswerState(state)
                if (state is AiAnswerState.Complete) {
                    activeSessionId?.let { sid ->
                        sessionHistoryRepository.recordAiSuggestion(
                            sessionId = sid,
                            questionText = state.questionText,
                            category = state.category,
                            anchors = state.anchors,
                            fullAnswer = state.body,
                            latencyMs = state.latencyMs
                        )
                    }
                }
            }
        }
    }

    private fun captureScreenAndSolve() {
        lifecycleScope.launch {
            val projection = resolveMediaProjection()
            if (projection == null) {
                sessionBus.setAiAnswerState(
                    AiAnswerState.Error("Enable Meeting Audio/Screen Consent or use Camera Snap.")
                )
                return@launch
            }
            val bitmap = audioRouter.captureScreenSnapshot(projection)
            if (bitmap != null) {
                solveSnapBitmap(bitmap)
            } else {
                sessionBus.setAiAnswerState(AiAnswerState.Error("Screen capture failed."))
            }
        }
    }

    private fun togglePause() {
        if (!sessionBus.captureState.value.isCapturing) return
        val nextPaused = !sessionBus.captureState.value.isPaused
        sessionBus.updateCaptureState {
            it.copy(
                isPaused = nextPaused,
                sttStatusText = if (nextPaused) "Paused" else "Resuming..."
            )
        }
        if (currentEngineMode == AudioEngineMode.ON_DEVICE) {
            onDeviceEngine.setPaused(nextPaused)
        } else {
            if (nextPaused) {
                audioRouter.stopPcmCapture()
            } else {
                startAudioPipeline()
            }
        }
        val mgr = getSystemService(NotificationManager::class.java)
        mgr?.notify(NOTIFICATION_ID, buildNotification(isPaused = nextPaused))
    }

    private fun stopAudioPipeline() {
        onDeviceEngine.stop()
        audioRouter.stopPcmCapture()
        deepgramCollectJob?.cancel()
        deepgramCollectJob = null
        deepgramClient.disconnect()
    }

    private fun stopSession() {
        aiJob?.cancel()
        stopAudioPipeline()
        val sid = activeSessionId
        activeSessionId = null
        if (sid != null) {
            lifecycleScope.launch(ioDispatcher) {
                sessionHistoryRepository.endSession(sid)
            }
        }
        sessionBus.updateCaptureState {
            it.copy(
                isCapturing = false,
                isPaused = false,
                audioLevelRms = 0f,
                sttStatusText = "Standby",
                activeSessionId = null
            )
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopAudioPipeline()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Interview Capture Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps live interview listening and AI teleprompter active"
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(isPaused: Boolean): Notification {
        val pauseIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, InterviewCaptureService::class.java).apply { action = ACTION_TOGGLE_PAUSE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, InterviewCaptureService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val restoreIntent = PendingIntent.getService(
            this,
            103,
            Intent(this, InterviewCaptureService::class.java).apply { action = ACTION_RESTORE_OVERLAY },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("InterviewCopilot Pro Active")
            .setContentText(if (isPaused) "Listening paused" else "Listening & streaming answers")
            .setOngoing(true)
            .addAction(0, if (isPaused) "Resume" else "Pause", pauseIntent)
            .addAction(0, "Overlay", restoreIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "interview_copilot_capture"
        private const val NOTIFICATION_ID = 4401

        const val ACTION_START = "com.interviewcopilot.action.START"
        const val ACTION_STOP = "com.interviewcopilot.action.STOP"
        const val ACTION_TOGGLE_PAUSE = "com.interviewcopilot.action.TOGGLE_PAUSE"
        const val ACTION_RESTORE_OVERLAY = "com.interviewcopilot.action.RESTORE_OVERLAY"
        const val ACTION_UPGRADE_PROJECTION = "com.interviewcopilot.action.UPGRADE_PROJECTION"

        fun startIntent(context: Context): Intent =
            Intent(context, InterviewCaptureService::class.java).apply { action = ACTION_START }

        fun stopIntent(context: Context): Intent =
            Intent(context, InterviewCaptureService::class.java).apply { action = ACTION_STOP }

        fun upgradeProjectionIntent(context: Context): Intent =
            Intent(context, InterviewCaptureService::class.java).apply { action = ACTION_UPGRADE_PROJECTION }
    }
}
