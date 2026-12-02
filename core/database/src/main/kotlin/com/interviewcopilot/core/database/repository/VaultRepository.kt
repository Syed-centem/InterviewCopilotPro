package com.interviewcopilot.core.database.repository

import com.interviewcopilot.core.database.dao.PersonaDao
import com.interviewcopilot.core.database.entity.PersonaProfileEntity
import com.interviewcopilot.core.database.entity.PredictedQuestionEntity
import com.interviewcopilot.core.database.entity.StarStoryEntity
import com.interviewcopilot.core.model.PersonaProfile
import com.interviewcopilot.core.model.PredictedQuestion
import com.interviewcopilot.core.model.QuestionCategory
import com.interviewcopilot.core.model.StarStory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VaultRepository @Inject constructor(
    private val personaDao: PersonaDao,
    private val prefsRepo: UserPreferencesRepository,
    private val json: Json
) {
    fun observeAllPersonas(): Flow<List<PersonaProfile>> =
        personaDao.observeAllPersonas().map { list -> list.map { it.toDomain() } }

    fun observePersona(id: Long): Flow<PersonaProfile?> =
        personaDao.observePersona(id).map { it?.toDomain() }

    suspend fun getPersona(id: Long): PersonaProfile? =
        personaDao.getPersonaById(id)?.toDomain()

    suspend fun ensureSeededDefaultPersona(): Long {
        if (personaDao.countPersonas() > 0) {
            return personaDao.getPersonaById(1L)?.id ?: 1L
        }
        val id = personaDao.insertPersona(
            PersonaProfileEntity(
                name = "Senior Mobile & AI Systems Engineer",
                roleTitle = "Staff / Senior Android Architect",
                resumeText = """
                    8+ years building low-latency Kotlin/Android apps (10M+ MAU, 99.96% crash-free).
                    Architected Jetpack Compose design systems, real-time WebSocket audio streaming,
                    and on-device ML/Gemini inference pipelines cutting TTFB by 48%.
                    Led migration to Clean Architecture + Hilt + Room, reducing build times by 35%.
                """.trimIndent(),
                jobDescription = """
                    Lead Android architecture with Kotlin, Jetpack Compose, Coroutines, Audio/Media APIs,
                    real-time streaming protocols, and generative AI integrations.
                """.trimIndent(),
                companyNotes = "Focus on reliability, sub-second latency, clean modular architecture, and ownership.",
                updatedAtMs = System.currentTimeMillis()
            )
        )
        personaDao.insertStarStory(
            StarStoryEntity(
                personaId = id,
                title = "Cut Live Audio Pipeline Latency by 52%",
                tags = "performance, latency, architecture, leadership",
                situation = "Our flagship voice assistant had 1.8s p95 response lag and frequent background drops on Android 14.",
                task = "Re-architect the audio capture and streaming pipeline to achieve sub-500ms perceived latency.",
                action = "Moved capture into a dynamically typed Foreground Service, replaced polling REST with OkHttp WebSocket PCM streaming, and introduced adaptive partial-transcript speculative decoding.",
                result = "Reduced p95 latency from 1.8s to 430ms and dropped background kills by 94%.",
                metrics = "1.8s -> 430ms p95 latency; 94% fewer FGS kills"
            )
        )
        prefsRepo.setActivePersonaId(id)
        return id
    }

    suspend fun savePersona(profile: PersonaProfile): Long {
        val entity = PersonaProfileEntity(
            id = profile.id,
            name = profile.name,
            roleTitle = profile.roleTitle,
            resumeText = profile.resumeText,
            jobDescription = profile.jobDescription,
            companyNotes = profile.companyNotes,
            updatedAtMs = System.currentTimeMillis()
        )
        return if (profile.id == 0L) {
            val newId = personaDao.insertPersona(entity)
            prefsRepo.setActivePersonaId(newId)
            newId
        } else {
            personaDao.updatePersona(entity)
            profile.id
        }
    }

    suspend fun deletePersona(id: Long) {
        personaDao.deletePersona(id)
    }

    fun observeStarStories(personaId: Long): Flow<List<StarStory>> =
        personaDao.observeStarStories(personaId).map { list -> list.map { it.toDomain() } }

    suspend fun getStarStories(personaId: Long): List<StarStory> =
        personaDao.getStarStories(personaId).map { it.toDomain() }

    suspend fun saveStarStory(story: StarStory): Long =
        personaDao.insertStarStory(
            StarStoryEntity(
                id = story.id,
                personaId = story.personaId,
                title = story.title,
                tags = story.tags,
                situation = story.situation,
                task = story.task,
                action = story.action,
                result = story.result,
                metrics = story.metrics
            )
        )

    suspend fun deleteStarStory(storyId: Long) = personaDao.deleteStarStory(storyId)

    fun observePredictedQuestions(personaId: Long): Flow<List<PredictedQuestion>> =
        personaDao.observePredictedQuestions(personaId).map { list -> list.map { it.toDomain(json) } }

    suspend fun replacePredictedQuestions(personaId: Long, questions: List<PredictedQuestion>) {
        personaDao.clearPredictedQuestions(personaId)
        personaDao.insertPredictedQuestions(
            questions.map { q ->
                PredictedQuestionEntity(
                    personaId = personaId,
                    category = q.category.name,
                    question = q.question,
                    suggestedAnchorsJson = json.encodeToString(q.suggestedAnchors),
                    suggestedAnswer = q.suggestedAnswer,
                    createdAtMs = q.createdAtMs
                )
            }
        )
    }

    private fun PersonaProfileEntity.toDomain() = PersonaProfile(
        id = id,
        name = name,
        roleTitle = roleTitle,
        resumeText = resumeText,
        jobDescription = jobDescription,
        companyNotes = companyNotes,
        updatedAtMs = updatedAtMs
    )

    private fun StarStoryEntity.toDomain() = StarStory(
        id = id,
        personaId = personaId,
        title = title,
        tags = tags,
        situation = situation,
        task = task,
        action = action,
        result = result,
        metrics = metrics
    )

    private fun PredictedQuestionEntity.toDomain(json: Json): PredictedQuestion {
        val anchors = runCatching { json.decodeFromString<List<String>>(suggestedAnchorsJson) }
            .getOrDefault(emptyList())
        val cat = runCatching { QuestionCategory.valueOf(category) }
            .getOrDefault(QuestionCategory.GENERAL)
        return PredictedQuestion(
            id = id,
            personaId = personaId,
            category = cat,
            question = question,
            suggestedAnchors = anchors,
            suggestedAnswer = suggestedAnswer,
            createdAtMs = createdAtMs
        )
    }
}
