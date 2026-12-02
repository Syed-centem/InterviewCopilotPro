package com.interviewcopilot.core.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Engine A: Zero-cost on-device speech recognition with partial results
 * and a resilient restart loop that bypasses Android's ~5-second timeout limit.
 */
@Singleton
class OnDeviceSpeechEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var running = false
    private var paused = false
    private var lastPartialText = ""

    private var onPartialCallback: ((String) -> Unit)? = null
    private var onFinalCallback: ((String) -> Unit)? = null
    private var onRmsCallback: ((Float) -> Unit)? = null
    private var onStatusCallback: ((String) -> Unit)? = null

    private val restartRunnable = Runnable {
        if (running && !paused) {
            beginListeningSession()
        }
    }

    fun start(
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onRms: (Float) -> Unit,
        onStatus: (String) -> Unit
    ) {
        mainHandler.post {
            onPartialCallback = onPartial
            onFinalCallback = onFinal
            onRmsCallback = onRms
            onStatusCallback = onStatus
            running = true
            paused = false

            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onStatus("On-device recognizer unavailable")
                return@post
            }
            recreateRecognizer()
            beginListeningSession()
        }
    }

    fun setPaused(isPaused: Boolean) {
        mainHandler.post {
            paused = isPaused
            mainHandler.removeCallbacks(restartRunnable)
            if (isPaused) {
                runCatching { speechRecognizer?.stopListening() }
                onStatusCallback?.invoke("Paused")
            } else if (running) {
                beginListeningSession()
            }
        }
    }

    fun stop() {
        mainHandler.post {
            running = false
            paused = false
            lastPartialText = ""
            mainHandler.removeCallbacks(restartRunnable)
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
        }
    }

    private fun recreateRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(createListener())
        }
    }

    private fun beginListeningSession() {
        if (!running || paused) return
        val recognizer = speechRecognizer ?: run {
            recreateRecognizer()
            speechRecognizer
        } ?: return

        lastPartialText = ""
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        }
        runCatching {
            recognizer.startListening(intent)
            onStatusCallback?.invoke("On-Device Listening")
        }.onFailure {
            scheduleRestart(delayMs = 400L, rebuild = true)
        }
    }

    private fun scheduleRestart(delayMs: Long, rebuild: Boolean = false) {
        mainHandler.removeCallbacks(restartRunnable)
        if (!running || paused) return
        mainHandler.postDelayed({
            if (running && !paused) {
                if (rebuild) recreateRecognizer()
                beginListeningSession()
            }
        }, delayMs)
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            onStatusCallback?.invoke("On-Device Ready")
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            onRmsCallback?.invoke(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            if (lastPartialText.isNotBlank() &&
                (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
            ) {
                onFinalCallback?.invoke(lastPartialText)
                lastPartialText = ""
            }
            val needsRebuild = error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                error == SpeechRecognizer.ERROR_AUDIO ||
                error == SpeechRecognizer.ERROR_CLIENT
            val delay = if (needsRebuild) 350L else 120L
            scheduleRestart(delayMs = delay, rebuild = needsRebuild)
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val finalText = matches?.firstOrNull()?.trim().orEmpty()
            if (finalText.isNotEmpty()) {
                onFinalCallback?.invoke(finalText)
            } else if (lastPartialText.isNotBlank()) {
                onFinalCallback?.invoke(lastPartialText)
            }
            lastPartialText = ""
            scheduleRestart(delayMs = 120L, rebuild = false)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                lastPartialText = partial
                onPartialCallback?.invoke(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
