package com.interviewcopilot.core.network.diagnostics

import com.interviewcopilot.core.common.IoDispatcher
import com.interviewcopilot.core.model.LatencyDiagnostics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConnectionDiagnosticsClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun testConnections(
        geminiApiKey: String?,
        deepgramApiKey: String?
    ): LatencyDiagnostics = withContext(ioDispatcher) {
        val (geminiOk, geminiMs, geminiMsg) = testGemini(geminiApiKey)
        val (deepgramOk, deepgramMs, deepgramMsg) = testDeepgram(deepgramApiKey)
        LatencyDiagnostics(
            geminiSuccess = geminiOk,
            geminiLatencyMs = geminiMs,
            geminiMessage = geminiMsg,
            deepgramSuccess = deepgramOk,
            deepgramLatencyMs = deepgramMs,
            deepgramMessage = deepgramMsg
        )
    }

    private fun testGemini(apiKey: String?): Triple<Boolean, Long?, String> {
        if (apiKey.isNullOrBlank()) {
            return Triple(false, null, "Missing Gemini API Key")
        }
        val body = buildJsonObject {
            putJsonArray("contents") {
                addJsonObject {
                    putJsonArray("parts") {
                        addJsonObject { put("text", "Reply with OK") }
                    }
                }
            }
        }.toString()

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val start = System.currentTimeMillis()
        return runCatching {
            okHttpClient.newCall(request).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - start
                if (resp.isSuccessful) {
                    Triple(true, elapsed, "Gemini 2.5 Flash ready (${elapsed}ms)")
                } else {
                    Triple(false, elapsed, "HTTP ${resp.code}: ${resp.message}")
                }
            }
        }.getOrElse { err ->
            Triple(false, null, err.localizedMessage ?: "Gemini connection failed")
        }
    }

    private suspend fun testDeepgram(apiKey: String?): Triple<Boolean, Long?, String> {
        if (apiKey.isNullOrBlank()) {
            return Triple(false, null, "Optional key not set (On-Device active)")
        }
        val deferred = CompletableDeferred<Triple<Boolean, Long?, String>>()
        val start = System.currentTimeMillis()
        val request = Request.Builder()
            .url("wss://api.deepgram.com/v1/listen?model=nova-3&encoding=linear16&sample_rate=16000&channels=1")
            .addHeader("Authorization", "Token $apiKey")
            .build()

        val ws = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val elapsed = System.currentTimeMillis() - start
                webSocket.send("""{"type":"CloseStream"}""")
                webSocket.close(1000, "Diagnostics complete")
                deferred.complete(Triple(true, elapsed, "Deepgram Nova-3 WS ready (${elapsed}ms)"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = response?.let { "HTTP ${it.code}: ${it.message}" }
                    ?: (t.localizedMessage ?: "WebSocket failed")
                deferred.complete(Triple(false, null, msg))
            }
        })

        return withTimeoutOrNull(8000L) {
            deferred.await()
        } ?: run {
            ws.cancel()
            Triple(false, null, "Deepgram handshake timed out")
        }
    }
}
