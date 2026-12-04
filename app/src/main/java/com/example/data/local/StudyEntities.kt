package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * Room entities matching the software design ERD (Figure 6 & Table 24):
 * QUESTIONS, ANSWERS, PENDING_QUESTIONS, QUIZZES, FEEDBACK_REPORTS, and DAILY_USAGE.
 */
@Entity(
    tableName = "questions",
    indices = [
        Index(value = ["userId", "questionHash"]),
        Index(value = ["userId", "createdAtMs"]),
    ],
)
data class QuestionEntity(
    @PrimaryKey val questionId: String,
    val userId: String,
    val subject: String,
    val difficulty: String,
    val promptText: String,
    val hasPhoto: Boolean,
    val questionHash: String,
    val dayKey: String,
    val createdAtMs: Long,
)

@Entity(
    tableName = "answers",
    foreignKeys = [
        ForeignKey(
            entity = QuestionEntity::class,
            parentColumns = ["questionId"],
            childColumns = ["questionId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["questionId"], unique = true), Index(value = ["userId"])],
)
data class AnswerEntity(
    @PrimaryKey val answerId: String,
    val questionId: String,
    val userId: String,
    val subject: String,
    val problemSummary: String,
    val stepsJson: String,
    val formulasJson: String,
    val finalAnswer: String,
    val fullExplanation: String,
    val keyConcepts: String,
    val commonMistakes: String,
    val isCached: Boolean,
    val isBookmarked: Boolean,
    val xpAwarded: Long,
    val createdAtMs: Long,
)

data class QuestionWithAnswer(
    @Embedded val question: QuestionEntity,
    @Relation(
        parentColumn = "questionId",
        entityColumn = "questionId",
    )
    val answer: AnswerEntity?,
)

@Entity(
    tableName = "pending_questions",
    indices = [Index(value = ["userId", "createdAtMs"])],
)
data class PendingQuestionEntity(
    @PrimaryKey val queueId: String,
    val userId: String,
    val subject: String,
    val promptText: String,
    val imagePath: String?,
    val createdAtMs: Long,
)

@Entity(
    tableName = "feedback_reports",
    indices = [Index(value = ["userId", "questionId"])],
)
data class FeedbackReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: String,
    val questionId: String,
    val comment: String,
    val createdAtMs: Long,
)

@Entity(tableName = "daily_usage")
data class DailyUsageEntity(
    @PrimaryKey val usageKey: String,
    val userId: String,
    val dayKey: String,
    val aiCallCount: Int,
)
