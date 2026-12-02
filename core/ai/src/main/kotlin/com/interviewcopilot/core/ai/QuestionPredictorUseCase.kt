package com.interviewcopilot.core.ai

import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.generationConfig
import com.interviewcopilot.core.common.IoDispatcher
import com.interviewcopilot.core.database.repository.VaultRepository
import com.interviewcopilot.core.model.PersonaProfile
import com.interviewcopilot.core.model.PredictedQuestion
import com.interviewcopilot.core.model.QuestionCategory
import com.interviewcopilot.core.model.StarStory
import com.interviewcopilot.core.security.ApiKeyVault
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class PredictedQuestionDto(
    val category: String = "GENERAL",
    val question: String = "",
    val anchors: List<String> = emptyList(),
    val answer: String = ""
)

@Singleton
class QuestionPredictorUseCase @Inject constructor(
    private val apiKeyVault: ApiKeyVault,
    private val vaultRepository: VaultRepository,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun generateTop15Questions(
        persona: PersonaProfile,
        starStories: List<StarStory>
    ): Result<List<PredictedQuestion>> = withContext(ioDispatcher) {
        val apiKey = apiKeyVault.getGeminiApiKey()
            ?: return@withContext Result.failure(IllegalStateException("Gemini API Key not configured"))

        runCatching {
            val model = GenerativeModel(
                modelName = GeminiReasoningEngine.MODEL_GEMINI_25_FLASH,
                apiKey = apiKey,
                generationConfig = generationConfig {
                    temperature = 0.4f
                    responseMimeType = "application/json"
                }
            )

            val prompt = """
                Analyze this candidate's Resume, Job Description, Company Notes, and STAR Stories.
                Generate the TOP 15 most likely interview questions (mix of BEHAVIORAL, TECHNICAL, CODING).
                Return ONLY a JSON array of 15 objects with fields:
                - "category": "BEHAVIORAL" | "TECHNICAL" | "CODING"
                - "question": string
                - "anchors": array of 3 concise <=5-word talking points
                - "answer": high-impact tailored response referencing resume metrics or STAR stories.

                ${GeminiPromptBuilder.buildVaultContext(persona, starStories)}
            """.trimIndent()

            val responseText = model.generateContent(prompt).text.orEmpty()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val dtos = json.decodeFromString<List<PredictedQuestionDto>>(responseText)
            val mapped = dtos.map { dto ->
                PredictedQuestion(
                    personaId = persona.id,
                    category = runCatching { QuestionCategory.valueOf(dto.category.uppercase()) }
                        .getOrDefault(QuestionCategory.GENERAL),
                    question = dto.question,
                    suggestedAnchors = dto.anchors.take(3),
                    suggestedAnswer = dto.answer
                )
            }
            vaultRepository.replacePredictedQuestions(persona.id, mapped)
            mapped
        }
    }
}
