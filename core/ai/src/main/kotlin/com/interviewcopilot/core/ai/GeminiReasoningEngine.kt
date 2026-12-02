package com.interviewcopilot.core.ai

import android.graphics.Bitmap
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import com.google.ai.client.generativeai.type.generationConfig
import com.interviewcopilot.core.common.BitmapCompressor
import com.interviewcopilot.core.common.IoDispatcher
import com.interviewcopilot.core.model.AiAnswerState
import com.interviewcopilot.core.model.AnswerToneMode
import com.interviewcopilot.core.model.AnswerTriggerMode
import com.interviewcopilot.core.model.PersonaProfile
import com.interviewcopilot.core.model.QuestionCategory
import com.interviewcopilot.core.model.StarStory
import com.interviewcopilot.core.model.TranscriptTurn
import com.interviewcopilot.core.network.gemini.GeminiContextCacheManager
import com.interviewcopilot.core.security.ApiKeyVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GeminiReasoningEngine @Inject constructor(
    private val apiKeyVault: ApiKeyVault,
    private val cacheManager: GeminiContextCacheManager,
    private val bitmapCompressor: BitmapCompressor,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    fun streamAnswer(
        question: String,
        recentTurns: List<TranscriptTurn>,
        persona: PersonaProfile?,
        starStories: List<StarStory>,
        triggerMode: AnswerTriggerMode,
        toneMode: AnswerToneMode = AnswerToneMode.BALANCED_60S,
        previousAnswer: String? = null,
        customDirective: String? = null
    ): Flow<AiAnswerState> = flow {
        val apiKey = apiKeyVault.getGeminiApiKey()
        if (apiKey.isNullOrBlank()) {
            emit(AiAnswerState.Error("Add your Gemini API Key in Settings to stream answers."))
            return@flow
        }

        val startMs = System.currentTimeMillis()
        var firstTokenLatencyMs: Long? = null
        val parser = AdaptiveStreamParser()

        emit(
            AiAnswerState.Streaming(
                questionText = question,
                category = QuestionCategory.GENERAL,
                anchors = emptyList(),
                body = "",
                latencyMs = null
            )
        )

        val sysPrompt = GeminiPromptBuilder.buildSystemInstruction()
        val vaultContext = GeminiPromptBuilder.buildVaultContext(persona, starStories)
        val userPrompt = GeminiPromptBuilder.buildTurnUserPrompt(
            question = question,
            recentTurns = recentTurns,
            triggerMode = triggerMode,
            toneMode = toneMode,
            previousAnswer = previousAnswer,
            customDirective = customDirective
        )

        val cachedName = cacheManager.getOrCreateContextCache(
            apiKey = apiKey,
            systemInstructionText = sysPrompt,
            vaultContextText = vaultContext
        )

        suspend fun streamDirectSdk(): Flow<String> {
            val combinedSysPrompt = "$sysPrompt\n\n$vaultContext"
            val model = GenerativeModel(
                modelName = MODEL_GEMINI_25_FLASH,
                apiKey = apiKey,
                generationConfig = generationConfig {
                    temperature = 0.35f
                    maxOutputTokens = 1400
                },
                systemInstruction = content { text(combinedSysPrompt) }
            )
            return flow {
                model.generateContentStream(userPrompt).collect { resp ->
                    val txt = resp.text
                    if (!txt.isNullOrEmpty()) emit(txt)
                }
            }
        }

        val textChunkFlow: Flow<String> = if (cachedName != null) {
            flow {
                var emittedAny = false
                try {
                    cacheManager.streamWithCachedContent(
                        apiKey = apiKey,
                        cachedContentName = cachedName,
                        userPrompt = userPrompt
                    ).collect { chunk ->
                        emittedAny = true
                        emit(chunk)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    if (!emittedAny) {
                        streamDirectSdk().collect { emit(it) }
                    }
                }
            }
        } else {
            streamDirectSdk()
        }

        try {
            textChunkFlow.collect { chunk ->
                if (firstTokenLatencyMs == null) {
                    firstTokenLatencyMs = System.currentTimeMillis() - startMs
                }
                val parsed = parser.appendChunk(chunk)
                if (parsed.isSuppressed && triggerMode == AnswerTriggerMode.AUTO_TURN) {
                    emit(AiAnswerState.Suppressed("Small talk filtered"))
                    return@collect
                }
                emit(
                    AiAnswerState.Streaming(
                        questionText = question,
                        category = parsed.category,
                        anchors = parsed.anchors,
                        body = parsed.body,
                        latencyMs = firstTokenLatencyMs
                    )
                )
            }

            val finalParsed = parser.snapshot()
            if (finalParsed.isSuppressed && triggerMode == AnswerTriggerMode.AUTO_TURN) {
                emit(AiAnswerState.Suppressed("Small talk filtered"))
            } else {
                val totalLatency = firstTokenLatencyMs ?: (System.currentTimeMillis() - startMs)
                emit(
                    AiAnswerState.Complete(
                        questionText = question,
                        category = finalParsed.category,
                        anchors = finalParsed.anchors,
                        body = finalParsed.body,
                        latencyMs = totalLatency
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            emit(AiAnswerState.Error(t.localizedMessage ?: "Gemini streaming failed"))
        }
    }.flowOn(ioDispatcher)

    fun streamMultimodalSnap(
        bitmap: Bitmap,
        recentTurns: List<TranscriptTurn>,
        persona: PersonaProfile?,
        starStories: List<StarStory>
    ): Flow<AiAnswerState> = flow {
        val apiKey = apiKeyVault.getGeminiApiKey()
        if (apiKey.isNullOrBlank()) {
            emit(AiAnswerState.Error("Add your Gemini API Key in Settings to use Snap & Solve."))
            return@flow
        }

        val startMs = System.currentTimeMillis()
        var firstTokenLatencyMs: Long? = null
        val parser = AdaptiveStreamParser()
        val label = "Visual Snap & Solve"

        emit(
            AiAnswerState.Streaming(
                questionText = label,
                category = QuestionCategory.CODING,
                anchors = emptyList(),
                body = "",
                latencyMs = null
            )
        )

        val compressedBitmap = bitmapCompressor.downscaleForVision(bitmap)
        val combinedSysPrompt = buildString {
            appendLine(GeminiPromptBuilder.buildSystemInstruction())
            appendLine()
            appendLine(GeminiPromptBuilder.buildVaultContext(persona, starStories))
        }
        val promptText = GeminiPromptBuilder.buildTurnUserPrompt(
            question = "Solve the coding problem, system diagram, or question shown in the attached image.",
            recentTurns = recentTurns,
            triggerMode = AnswerTriggerMode.MULTIMODAL_SNAP
        )

        val model = GenerativeModel(
            modelName = MODEL_GEMINI_25_FLASH,
            apiKey = apiKey,
            generationConfig = generationConfig {
                temperature = 0.25f
                maxOutputTokens = 1600
            },
            systemInstruction = content { text(combinedSysPrompt) }
        )

        try {
            val inputContent = content {
                image(compressedBitmap)
                text(promptText)
            }
            model.generateContentStream(inputContent).collect { resp ->
                val txt = resp.text ?: return@collect
                if (firstTokenLatencyMs == null) {
                    firstTokenLatencyMs = System.currentTimeMillis() - startMs
                }
                val parsed = parser.appendChunk(txt)
                emit(
                    AiAnswerState.Streaming(
                        questionText = label,
                        category = parsed.category,
                        anchors = parsed.anchors,
                        body = parsed.body,
                        latencyMs = firstTokenLatencyMs
                    )
                )
            }
            val finalParsed = parser.snapshot()
            emit(
                AiAnswerState.Complete(
                    questionText = label,
                    category = finalParsed.category,
                    anchors = finalParsed.anchors,
                    body = finalParsed.body,
                    latencyMs = firstTokenLatencyMs ?: (System.currentTimeMillis() - startMs)
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            emit(AiAnswerState.Error(t.localizedMessage ?: "Snap & Solve failed"))
        } finally {
            if (compressedBitmap !== bitmap && !compressedBitmap.isRecycled) {
                compressedBitmap.recycle()
            }
        }
    }.flowOn(ioDispatcher)

    companion object {
        const val MODEL_GEMINI_25_FLASH = "gemini-2.5-flash"
    }
}
