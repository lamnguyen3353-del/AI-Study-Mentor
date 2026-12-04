package com.example

import com.example.data.firebase.GamificationEngine
import com.example.data.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for XP calculation, scholar level thresholds, daily study streaks,
 * and achievement badge unlocking (corresponds to XpCalculatorTest).
 */
class XpCalculatorTest {

    @Test
    fun levelForXp_increasesEvery150XpAndCapsAt100() {
        assertEquals(1L, GamificationEngine.levelForXp(0L))
        assertEquals(1L, GamificationEngine.levelForXp(149L))
        assertEquals(2L, GamificationEngine.levelForXp(150L))
        assertEquals(4L, GamificationEngine.levelForXp(450L))
        assertEquals(100L, GamificationEngine.levelForXp(50_000L))
        assertEquals(1L, GamificationEngine.levelForXp(-25L))
    }

    @Test
    fun xpIntoCurrentLevel_returnsRemainderWithinLevel() {
        assertEquals(0L, GamificationEngine.xpIntoCurrentLevel(0L))
        assertEquals(95L, GamificationEngine.xpIntoCurrentLevel(245L))
        assertEquals(0L, GamificationEngine.xpIntoCurrentLevel(-10L))
    }

    @Test
    fun scholarRankTitle_returnsExpectedProgression() {
        assertEquals("Novice Explorer", GamificationEngine.scholarRankTitle(1L))
        assertEquals("Curious Apprentice", GamificationEngine.scholarRankTitle(2L))
        assertEquals("Rising Luminary", GamificationEngine.scholarRankTitle(4L))
        assertEquals("Honors Fellow", GamificationEngine.scholarRankTitle(7L))
        assertEquals("Master Researcher", GamificationEngine.scholarRankTitle(12L))
        assertEquals("Grand Polymath", GamificationEngine.scholarRankTitle(20L))
    }

    @Test
    fun computeUpdatedStreak_handlesSameDayConsecutiveDayAndGap() {
        val today = "2026-12-03"
        val yesterday = "2026-12-02"

        val sameDay = GamificationEngine.computeUpdatedStreak(
            lastStudyDate = today,
            currentStreak = 4L,
            longestStreak = 6L,
            today = today,
            yesterday = yesterday,
        )
        assertEquals(4L to 6L, sameDay)

        val consecutive = GamificationEngine.computeUpdatedStreak(
            lastStudyDate = yesterday,
            currentStreak = 6L,
            longestStreak = 6L,
            today = today,
            yesterday = yesterday,
        )
        assertEquals(7L to 7L, consecutive)

        val afterGap = GamificationEngine.computeUpdatedStreak(
            lastStudyDate = "2026-11-28",
            currentStreak = 5L,
            longestStreak = 8L,
            today = today,
            yesterday = yesterday,
        )
        assertEquals(1L to 8L, afterGap)
    }

    @Test
    fun evaluateNewBadges_unlocksEligibleBadgesWithoutDuplicates() {
        val profile = UserProfile(
            userId = "student_1",
            unlockedBadges = listOf("first_spark"),
        )

        val newlyEarned = GamificationEngine.evaluateNewBadges(
            profile = profile,
            newXp = 520L,
            newStreak = 7L,
            newTotalSolved = 10L,
            newTotalQuizzes = 1L,
            usedPhoto = true,
            perfectQuiz = true,
        )

        assertFalse(newlyEarned.contains("first_spark"))
        assertTrue(
            newlyEarned.containsAll(
                listOf(
                    "snap_solver",
                    "curious_mind",
                    "quiz_challenger",
                    "perfect_score",
                    "streak_3",
                    "streak_7",
                    "scholar_500",
                )
            )
        )
    }
}
