package com.interviewcopilot.core.ai

import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.generationConfig
import com.interviewcopilot.core.common.FillerWordAnalyzer
import com.interviewcopilot.core.common.IoDispatcher
import com.interviewcopilot.core.database.repository.SessionHistoryRepository
import com.interviewcopilot.core.database.repository.VaultRepository
import com.interviewcopilot.core.model.SessionScorecard
import com.interviewcopilot.core.model.SpeakerRole
import com.interviewcopilot.core.security.ApiKeyVault
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class ScorecardDto(
    val overallScore: Int = 80,
    val strongestAnswers: List<String> = emptyList(),
    val missedTalkingPoints: List<String> = emptyList(),
    val coachingAdvice: String = ""
)

@Singleton
class ScorecardGeneratorUseCase @Inject constructor(
    private val apiKeyVault: ApiKeyVault,
    private val sessionRepository: SessionHistoryRepository,
    private val vaultRepository: VaultRepository,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun generateScorecard(sessionId: Long): Result<SessionScorecard> = withContext(ioDispatcher) {
        val apiKey = apiKeyVault.getGeminiApiKey()
            ?: return@withContext Result.failure(IllegalStateException("Gemini API Key not configured"))

        runCatching {
            val session = sessionRepository.getSession(sessionId)
                ?: error("Session not found")
            val turns = sessionRepository.getTranscriptTurns(sessionId)
            val suggestions = sessionRepository.getAiSuggestions(sessionId)
            val persona = vaultRepository.getPersona(session.personaId)

            val candidateUtterances = turns
                .filter { it.speaker == SpeakerRole.CANDIDATE || it.speaker == SpeakerRole.UNKNOWN }
                .map { it.text }
            val fillerStats = FillerWordAnalyzer.analyze(candidateUtterances)

            val transcriptBlock = turns.joinToString("\n") { "[${it.speaker}] ${it.text}" }
            val suggestionsBlock = suggestions.joinToString("\n") {
                "Q: ${it.questionText}\nSuggested Anchors: ${it.anchors.joinToString(" | ")}"
            }

            val model = GenerativeModel(
                modelName = GeminiReasoningEngine.MODEL_GEMINI_25_FLASH,
                apiKey = apiKey,
                generationConfig = generationConfig {
                    temperature = 0.3f
                    responseMimeType = "application/json"
                }
            )

            val prompt = """
                Evaluate this mock/live interview session for role "${persona?.roleTitle ?: session.personaName}".
                Return ONLY a JSON object:
                {
                  "overallScore": integer 0-100,
                  "strongestAnswers": ["..."],
                  "missedTalkingPoints": ["..."],
                  "coachingAdvice": "2-4 sentence actionable coaching summary"
                }

                Job Description:
                ${persona?.jobDescription.orEmpty()}

                Transcript:
                $transcriptBlock

                AI Copilot Prompts Shown:
                $suggestionsBlock
            """.trimIndent()

            val raw = model.generateContent(prompt).text.orEmpty()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val dto = json.decodeFromString<ScorecardDto>(raw)
            val scorecard = SessionScorecard(
                sessionId = sessionId,
                overallScore = dto.overallScore.coerceIn(0, 100),
                strongestAnswers = dto.strongestAnswers,
                missedTalkingPoints = dto.missedTalkingPoints,
                fillerWords = fillerStats,
                coachingAdvice = dto.coachingAdvice
            )
            sessionRepository.saveScorecard(scorecard)
            scorecard
        }
    }
}
