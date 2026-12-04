package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.CacheManager
import com.example.data.local.AppDatabase
import com.example.data.model.AiStructuredAnswer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Table 19 Unit/Integration Test: CacheManagerTest verifying exact normalized hash hit,
 * high-similarity keyword reuse, and TTL expiration (TC07, DF02).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CacheManagerTest {

    private lateinit var db: AppDatabase
    private lateinit var cacheManager: CacheManager

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        cacheManager = CacheManager(db.answerDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun lookup_hitsExactNormalizedVariantAndExpiresAfterTtl() = runTest {
        val baseNow = 1_700_000_000_000L
        val storedAnswer = AiStructuredAnswer(
            detectedSubject = "Mathematics",
            detectedDifficulty = "Intermediate",
            problemSummary = "Solve 2x + 4 = 10",
            steps = listOf("Subtract 4: 2x = 6", "Divide by 2: x = 3"),
            formulas = listOf("ax + b = c => x = (c - b)/a"),
            finalAnswer = "x = 3",
            fullExplanation = "Isolate x by inverting addition then multiplication.",
        )

        cacheManager.store(
            questionId = "q_cache_1",
            userId = "u1",
            subject = "Mathematics",
            promptText = "Solve 2x + 4 = 10",
            hasPhoto = false,
            dayKey = "2026-12-03",
            answer = storedAnswer,
            nowMs = baseNow,
        )

        // Exact normalized hit with extra spaces and uppercase (DF02 fix)
        val exactHit = cacheManager.lookup(
            userId = "u1",
            promptText = "   SOLVE   2x + 4 = 10!! ",
            subject = "Mathematics",
            nowMs = baseNow + 60_000L,
        )
        assertNotNull(exactHit)
        assertEquals(1.0, exactHit!!.similarity, 0.001)
        assertEquals("x = 3", exactHit.answer.finalAnswer)

        // Similar phrasing hit via keyword similarity within TTL
        val similarHit = cacheManager.lookup(
            userId = "u1",
            promptText = "Can you please solve 2x + 4 = 10 step by step?",
            subject = "Mathematics",
            nowMs = baseNow + 120_000L,
        )
        assertNotNull(similarHit)
        assertEquals("x = 3", similarHit!!.answer.finalAnswer)

        // Expired after 7-day TTL
        val expiredHit = cacheManager.lookup(
            userId = "u1",
            promptText = "Solve 2x + 4 = 10",
            subject = "Mathematics",
            nowMs = baseNow + CacheManager.DEFAULT_TTL_MILLIS + 1000L,
        )
        assertNull(expiredHit)
    }
}
