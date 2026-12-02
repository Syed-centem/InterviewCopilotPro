package com.interviewcopilot.core.network.gemini

import com.interviewcopilot.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages Gemini 2.5 Flash explicit Context Caching (v1beta/cachedContents) for large
 * Resume + JD + STAR Vault payloads, and executes SSE streaming requests against cached contexts.
 */
@Singleton
class GeminiContextCacheManager @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private data class CacheEntry(
        val cacheName: String,
        val payloadHash: Int,
        val expiresAtMs: Long
    )

    @Volatile
    private var activeCache: CacheEntry? = null

    suspend fun getOrCreateContextCache(
        apiKey: String,
        systemInstructionText: String,
        vaultContextText: String
    ): String? = withContext(ioDispatcher) {
        val combined = "$systemInstructionText\n$vaultContextText"
        // Gemini Context Caching requires a minimum token count (~4096 chars+); skip network call if small
        if (combined.length < MIN_CHARS_FOR_CACHE) {
            return@withContext null
        }

        val hash = (apiKey + combined).hashCode()
        val existing = activeCache
        if (existing != null && existing.payloadHash == hash && System.currentTimeMillis() < existing.expiresAtMs - 60_000L) {
            return@withContext existing.cacheName
        }

        val payload = buildJsonObject {
            put("model", "models/gemini-2.5-flash")
            putJsonObject("systemInstruction") {
                putJsonArray("parts") {
                    addJsonObject { put("text", systemInstructionText) }
                }
            }
            putJsonArray("contents") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        addJsonObject { put("text", vaultContextText) }
                    }
                }
            }
            put("ttl", "3600s")
        }.toString()

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/cachedContents?key=$apiKey")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@runCatching null
                }
                val parsed = json.parseToJsonElement(bodyStr).jsonObject
                val cacheName = parsed["name"]?.jsonPrimitive?.content ?: return@runCatching null
                activeCache = CacheEntry(
                    cacheName = cacheName,
                    payloadHash = hash,
                    expiresAtMs = System.currentTimeMillis() + 3_500_000L
                )
                cacheName
            }
        }.getOrNull()
    }

    fun streamWithCachedContent(
        apiKey: String,
        cachedContentName: String,
        userPrompt: String
    ): Flow<String> = flow {
        val payload = buildJsonObject {
            put("cachedContent", cachedContentName)
            putJsonArray("contents") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        addJsonObject { put("text", userPrompt) }
                    }
                }
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.35)
                put("maxOutputTokens", 1200)
            }
        }.toString()

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse&key=$apiKey")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw IllegalStateException("Gemini cache stream error ${response.code}: $errBody")
            }
            val stream = response.body?.byteStream() ?: return@use
            BufferedReader(InputStreamReader(stream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val current = line ?: continue
                    if (current.startsWith("data:")) {
                        val jsonPayload = current.removePrefix("data:").trim()
                        if (jsonPayload.isEmpty() || jsonPayload == "[DONE]") continue
                        val chunkText = extractTextFromSseChunk(jsonPayload)
                        if (!chunkText.isNullOrEmpty()) {
                            emit(chunkText)
                        }
                    }
                }
            }
        }
    }.flowOn(ioDispatcher)

    private fun extractTextFromSseChunk(raw: String): String? {
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            val candidates = root["candidates"]?.jsonArray ?: return@runCatching null
            val first = candidates.firstOrNull()?.jsonObject ?: return@runCatching null
            val content = first["content"]?.jsonObject ?: return@runCatching null
            val parts = content["parts"]?.jsonArray ?: return@runCatching null
            parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }.joinToString("")
        }.getOrNull()
    }

    private companion object {
        const val MIN_CHARS_FOR_CACHE = 4500
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
