package com.interviewcopilot.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.interviewcopilot.core.database.entity.PersonaProfileEntity
import com.interviewcopilot.core.database.entity.PredictedQuestionEntity
import com.interviewcopilot.core.database.entity.StarStoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PersonaDao {

    @Query("SELECT * FROM persona_profiles ORDER BY updatedAtMs DESC")
    fun observeAllPersonas(): Flow<List<PersonaProfileEntity>>

    @Query("SELECT * FROM persona_profiles WHERE id = :id LIMIT 1")
    fun observePersona(id: Long): Flow<PersonaProfileEntity?>

    @Query("SELECT * FROM persona_profiles WHERE id = :id LIMIT 1")
    suspend fun getPersonaById(id: Long): PersonaProfileEntity?

    @Query("SELECT COUNT(*) FROM persona_profiles")
    suspend fun countPersonas(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPersona(entity: PersonaProfileEntity): Long

    @Update
    suspend fun updatePersona(entity: PersonaProfileEntity)

    @Query("DELETE FROM persona_profiles WHERE id = :id")
    suspend fun deletePersona(id: Long)

    @Query("SELECT * FROM star_stories WHERE personaId = :personaId ORDER BY id DESC")
    fun observeStarStories(personaId: Long): Flow<List<StarStoryEntity>>

    @Query("SELECT * FROM star_stories WHERE personaId = :personaId ORDER BY id DESC")
    suspend fun getStarStories(personaId: Long): List<StarStoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStarStory(entity: StarStoryEntity): Long

    @Query("DELETE FROM star_stories WHERE id = :storyId")
    suspend fun deleteStarStory(storyId: Long)

    @Query("SELECT * FROM predicted_questions WHERE personaId = :personaId ORDER BY id ASC")
    fun observePredictedQuestions(personaId: Long): Flow<List<PredictedQuestionEntity>>

    @Query("DELETE FROM predicted_questions WHERE personaId = :personaId")
    suspend fun clearPredictedQuestions(personaId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPredictedQuestions(items: List<PredictedQuestionEntity>)
}
