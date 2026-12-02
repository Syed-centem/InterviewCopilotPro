package com.interviewcopilot.feature.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.interviewcopilot.core.ai.QuestionPredictorUseCase
import com.interviewcopilot.core.database.repository.UserPreferencesRepository
import com.interviewcopilot.core.database.repository.VaultRepository
import com.interviewcopilot.core.model.PersonaProfile
import com.interviewcopilot.core.model.PredictedQuestion
import com.interviewcopilot.core.model.StarStory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VaultUiState(
    val personas: List<PersonaProfile> = emptyList(),
    val activePersona: PersonaProfile? = null,
    val starStories: List<StarStory> = emptyList(),
    val predictedQuestions: List<PredictedQuestion> = emptyList(),
    val isPredicting: Boolean = false,
    val statusMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VaultViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val prefsRepository: UserPreferencesRepository,
    private val predictorUseCase: QuestionPredictorUseCase
) : ViewModel() {

    private val isPredicting = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val activePersonaIdFlow = prefsRepository.preferences.map { it.activePersonaId }

    private val storiesFlow = activePersonaIdFlow.flatMapLatest { id ->
        vaultRepository.observeStarStories(id)
    }

    private val predictedFlow = activePersonaIdFlow.flatMapLatest { id ->
        vaultRepository.observePredictedQuestions(id)
    }

    val uiState: StateFlow<VaultUiState> = combine(
        vaultRepository.observeAllPersonas(),
        activePersonaIdFlow,
        storiesFlow,
        predictedFlow,
        isPredicting,
        statusMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val personas = values[0] as List<PersonaProfile>
        val activeId = values[1] as Long
        @Suppress("UNCHECKED_CAST")
        val stories = values[2] as List<StarStory>
        @Suppress("UNCHECKED_CAST")
        val predicted = values[3] as List<PredictedQuestion>
        val predicting = values[4] as Boolean
        val status = values[5] as String?

        VaultUiState(
            personas = personas,
            activePersona = personas.firstOrNull { it.id == activeId } ?: personas.firstOrNull(),
            starStories = stories,
            predictedQuestions = predicted,
            isPredicting = predicting,
            statusMessage = status
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VaultUiState()
    )

    init {
        viewModelScope.launch {
            vaultRepository.ensureSeededDefaultPersona()
        }
    }

    fun selectPersona(personaId: Long) {
        viewModelScope.launch {
            prefsRepository.setActivePersonaId(personaId)
        }
    }

    fun createPersona(name: String, roleTitle: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            vaultRepository.savePersona(
                PersonaProfile(
                    name = name.trim(),
                    roleTitle = roleTitle.ifBlank { "Engineering Role" }.trim(),
                    resumeText = "",
                    jobDescription = "",
                    companyNotes = ""
                )
            )
            statusMessage.value = "Created profile \"$name\""
        }
    }

    fun saveActivePersonaDetails(
        name: String,
        roleTitle: String,
        resume: String,
        jd: String,
        notes: String
    ) {
        val current = uiState.value.activePersona ?: return
        viewModelScope.launch {
            vaultRepository.savePersona(
                current.copy(
                    name = name,
                    roleTitle = roleTitle,
                    resumeText = resume,
                    jobDescription = jd,
                    companyNotes = notes
                )
            )
            statusMessage.value = "Vault saved"
        }
    }

    fun saveStarStory(
        id: Long = 0L,
        title: String,
        tags: String,
        situation: String,
        task: String,
        action: String,
        result: String,
        metrics: String
    ) {
        val personaId = uiState.value.activePersona?.id ?: return
        if (title.isBlank()) return
        viewModelScope.launch {
            vaultRepository.saveStarStory(
                StarStory(
                    id = id,
                    personaId = personaId,
                    title = title.trim(),
                    tags = tags.trim(),
                    situation = situation.trim(),
                    task = task.trim(),
                    action = action.trim(),
                    result = result.trim(),
                    metrics = metrics.trim()
                )
            )
            statusMessage.value = if (id == 0L) "Added STAR story" else "Updated STAR story"
        }
    }

    fun deleteStarStory(storyId: Long) {
        viewModelScope.launch {
            vaultRepository.deleteStarStory(storyId)
        }
    }

    fun predictTop15Questions() {
        val persona = uiState.value.activePersona ?: return
        val stories = uiState.value.starStories
        viewModelScope.launch {
            isPredicting.value = true
            statusMessage.value = "Generating top 15 questions with Gemini 2.5 Flash…"
            val res = predictorUseCase.generateTop15Questions(persona, stories)
            isPredicting.value = false
            statusMessage.value = res.fold(
                onSuccess = { "Cached ${it.size} likely questions & answers!" },
                onFailure = { "Prediction failed: ${it.localizedMessage}" }
            )
        }
    }

    fun dismissStatus() {
        statusMessage.value = null
    }
}
