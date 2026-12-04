package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AnswerEntity
import com.example.data.local.AppDatabase
import com.example.data.local.PendingQuestionEntity
import com.example.data.local.QuestionEntity
import com.example.util.SimilarityMatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Table 19 Integration Test: AnswerDaoTest validating in-memory Room persistence,
 * relational lookup, bookmarks, cascade delete, and offline queue UUID deduplication (DF03 / TC12).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AnswerDaoTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertQueryBookmarkAndCascadeDelete_workAcrossQuestionAndAnswerTables() = runTest {
        val dao = db.answerDao()
        val hash = SimilarityMatcher.hashQuestion("What is Newton's second law?")
        dao.insertQuestion(
            QuestionEntity(
                questionId = "q_100",
                userId = "student_a",
                subject = "Physics",
                difficulty = "Beginner",
                promptText = "What is Newton's second law?",
                hasPhoto = false,
                questionHash = hash,
                dayKey = "2026-12-03",
                createdAtMs = 1000L,
            )
        )
        dao.insertAnswer(
            AnswerEntity(
                answerId = "a_100",
                questionId = "q_100",
                userId = "student_a",
                subject = "Physics",
                problemSummary = "Newton's second law",
                stepsJson = "[\"F = ma\"]",
                formulasJson = "[\"F = m * a\"]",
                finalAnswer = "F = ma",
                fullExplanation = "Net force equals mass times acceleration.",
                keyConcepts = "Force\nAcceleration",
                commonMistakes = "Forgetting net vector sum",
                isCached = false,
                isBookmarked = false,
                xpAwarded = 25L,
                createdAtMs = 1000L,
            )
        )

        val fetched = dao.findLatestByHash("student_a", hash)
        assertNotNull(fetched)
        assertEquals("F = ma", fetched?.answer?.finalAnswer)
        assertEquals(false, fetched?.answer?.isBookmarked)

        dao.updateBookmarkByQuestionId("q_100", true)
        val afterBookmark = dao.observeQuestionsWithAnswers("student_a").first()
        assertEquals(1, afterBookmark.size)
        assertEquals(true, afterBookmark.first().answer?.isBookmarked)

        dao.deleteQuestionById("q_100")
        assertNull(dao.findLatestByHash("student_a", hash))
    }

    @Test
    fun pendingQuestionDao_deduplicatesByUniqueQueueId() = runTest {
        val pendingDao = db.pendingQuestionDao()
        val item = PendingQuestionEntity(
            queueId = "uuid-sync-1",
            userId = "student_a",
            subject = "Chemistry",
            promptText = "Balance H2 + O2 -> H2O",
            imagePath = null,
            createdAtMs = 2000L,
        )

        val firstRow = pendingDao.enqueue(item)
        val duplicateRow = pendingDao.enqueue(item)

        assertTrue(firstRow > 0L)
        assertEquals(-1L, duplicateRow)
        assertEquals(1, pendingDao.getAllPending().size)
    }
}
