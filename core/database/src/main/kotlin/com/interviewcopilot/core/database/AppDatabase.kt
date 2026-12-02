package com.interviewcopilot.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.interviewcopilot.core.database.dao.PersonaDao
import com.interviewcopilot.core.database.dao.SessionDao
import com.interviewcopilot.core.database.entity.AiSuggestionEntity
import com.interviewcopilot.core.database.entity.InterviewSessionEntity
import com.interviewcopilot.core.database.entity.PersonaProfileEntity
import com.interviewcopilot.core.database.entity.PredictedQuestionEntity
import com.interviewcopilot.core.database.entity.SessionScorecardEntity
import com.interviewcopilot.core.database.entity.StarStoryEntity
import com.interviewcopilot.core.database.entity.TranscriptTurnEntity

@Database(
    entities = [
        PersonaProfileEntity::class,
        StarStoryEntity::class,
        PredictedQuestionEntity::class,
        InterviewSessionEntity::class,
        TranscriptTurnEntity::class,
        AiSuggestionEntity::class,
        SessionScorecardEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun personaDao(): PersonaDao
    abstract fun sessionDao(): SessionDao
}
