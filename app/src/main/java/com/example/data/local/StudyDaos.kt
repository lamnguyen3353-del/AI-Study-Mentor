package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AnswerDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestion(question: QuestionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnswer(answer: AnswerEntity)

    @Transaction
    @Query("SELECT * FROM questions WHERE userId = :userId ORDER BY createdAtMs DESC")
    fun observeQuestionsWithAnswers(userId: String): Flow<List<QuestionWithAnswer>>

    @Transaction
    @Query(
        "SELECT * FROM questions WHERE userId = :userId AND questionHash = :hash " +
            "ORDER BY createdAtMs DESC LIMIT 1"
    )
    suspend fun findLatestByHash(userId: String, hash: String): QuestionWithAnswer?

    @Transaction
    @Query("SELECT * FROM questions WHERE userId = :userId ORDER BY createdAtMs DESC LIMIT :limit")
    suspend fun getRecentQuestionsWithAnswers(userId: String, limit: Int = 40): List<QuestionWithAnswer>

    @Query("UPDATE answers SET isBookmarked = :bookmarked WHERE questionId = :questionId")
    suspend fun updateBookmarkByQuestionId(questionId: String, bookmarked: Boolean)

    @Query("DELETE FROM questions WHERE questionId = :questionId")
    suspend fun deleteQuestionById(questionId: String)
}

@Dao
interface PendingQuestionDao {

    @Query("SELECT * FROM pending_questions WHERE userId = :userId ORDER BY createdAtMs ASC")
    fun observePending(userId: String): Flow<List<PendingQuestionEntity>>

    @Query("SELECT * FROM pending_questions ORDER BY createdAtMs ASC")
    suspend fun getAllPending(): List<PendingQuestionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(item: PendingQuestionEntity): Long

    @Query("DELETE FROM pending_questions WHERE queueId = :queueId")
    suspend fun deleteByQueueId(queueId: String)
}

@Dao
interface UsageAndFeedbackDao {

    @Query("SELECT aiCallCount FROM daily_usage WHERE usageKey = :usageKey LIMIT 1")
    fun observeDailyCount(usageKey: String): Flow<Int?>

    @Query("SELECT aiCallCount FROM daily_usage WHERE usageKey = :usageKey LIMIT 1")
    suspend fun getDailyCount(usageKey: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyUsage(entity: DailyUsageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFeedback(report: FeedbackReportEntity)
}
