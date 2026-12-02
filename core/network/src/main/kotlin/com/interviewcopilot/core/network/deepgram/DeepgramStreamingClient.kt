package com.interviewcopilot.core.network.deepgram

import com.interviewcopilot.core.common.ApplicationScope
import com.interviewcopilot.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DeepgramEvent {
    data class Connected(val handshakeLatencyMs: Long) : DeepgramEvent
    data class Transcript(
        val text: String,
        val speakerIndex: Int,
        val isFinal: Boolean,
        val speechFinal: Boolean,
        val receivedAtMs: Long
    ) : DeepgramEvent

    data object UtteranceEnd : DeepgramEvent
    data class Error(val message: String) : DeepgramEvent
    data object Disconnected : DeepgramEvent
}

@Serializable
private data class DeepgramEnvelope(
    val type: String = "",
    @SerialName("is_final") val isFinal: Boolean = false,
    @SerialName("speech_final") val speechFinal: Boolean = false,
    val channel: DeepgramChannel? = null
)

@Serializable
private data class DeepgramChannel(
    val alternatives: List<DeepgramAlternative> = emptyList()
)

@Serializable
private data class DeepgramAlternative(
    val transcript: String = "",
    val words: List<DeepgramWord> = emptyList()
)

@Serializable
private data class DeepgramWord(
    val word: String = "",
    val speaker: Int = 0
)

@Singleton
class DeepgramStreamingClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val appScope: CoroutineScope
) {
    private val _events = MutableSharedFlow<DeepgramEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<DeepgramEvent> = _events.asSharedFlow()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var isConnected: Boolean = false

    private var keepAliveJob: Job? = null
    private var lastFrameSentMs: Long = 0L

    fun connect(apiKey: String, utteranceEndMs: Int = 1200) {
        disconnect()
        val url = buildString {
            append("wss://api.deepgram.com/v1/listen")
            append("?model=nova-3")
            append("&encoding=linear16")
            append("&sample_rate=16000")
            append("&channels=1")
            append("&punctuate=true")
            append("&interim_results=true")
            append("&diarize=true")
            append("&utterance_end_ms=").append(utteranceEndMs)
            append("&vad_events=true")
            append("&endpointing=300")
        }

        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Token $apiKey")
            .build()

        val connectStartMs = System.currentTimeMillis()
        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isConnected = true
                lastFrameSentMs = System.currentTimeMillis()
                val handshakeMs = lastFrameSentMs - connectStartMs
                _events.tryEmit(DeepgramEvent.Connected(handshakeMs))
                startKeepAliveLoop()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                parseMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isConnected = false
                keepAliveJob?.cancel()
                val detail = response?.message ?: t.localizedMessage ?: "WebSocket connection failed"
                _events.tryEmit(DeepgramEvent.Error(detail))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isConnected = false
                keepAliveJob?.cancel()
                _events.tryEmit(DeepgramEvent.Disconnected)
            }
        })
    }

    fun sendPcmFrame(pcmBytes: ByteArray) {
        val ws = webSocket ?: return
        if (!isConnected || pcmBytes.isEmpty()) return
        lastFrameSentMs = System.currentTimeMillis()
        ws.send(pcmBytes.toByteString(0, pcmBytes.size))
    }

    fun disconnect() {
        keepAliveJob?.cancel()
        keepAliveJob = null
        val ws = webSocket
        webSocket = null
        isConnected = false
        if (ws != null) {
            runCatching { ws.send("""{"type":"CloseStream"}""") }
            runCatching { ws.close(1000, "Session stopped") }
        }
    }

    private fun startKeepAliveLoop() {
        keepAliveJob?.cancel()
        keepAliveJob = appScope.launch(ioDispatcher) {
            while (isActive && isConnected) {
                delay(4000L)
                val idleMs = System.currentTimeMillis() - lastFrameSentMs
                if (idleMs >= 7500L) {
                    webSocket?.send("""{"type":"KeepAlive"}""")
                    lastFrameSentMs = System.currentTimeMillis()
                }
            }
        }
    }

    private fun parseMessage(rawJson: String) {
        val envelope = runCatching { json.decodeFromString<DeepgramEnvelope>(rawJson) }.getOrNull()
            ?: return

        when (envelope.type) {
            "UtteranceEnd" -> {
                _events.tryEmit(DeepgramEvent.UtteranceEnd)
            }
            "Results" -> {
                val alt = envelope.channel?.alternatives?.firstOrNull() ?: return
                val text = alt.transcript.trim()
                if (text.isEmpty()) return
                val dominantSpeaker = alt.words
                    .groupingBy { it.speaker }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key ?: 0
                _events.tryEmit(
                    DeepgramEvent.Transcript(
                        text = text,
                        speakerIndex = dominantSpeaker,
                        isFinal = envelope.isFinal,
                        speechFinal = envelope.speechFinal,
                        receivedAtMs = System.currentTimeMillis()
                    )
                )
            }
        }
    }
}
