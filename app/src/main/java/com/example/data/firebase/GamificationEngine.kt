package com.example.data.firebase

import com.example.data.model.UserProfile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object GamificationEngine {

    private const val XP_PER_LEVEL = 150L

    fun todayKey(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date(nowMs))
    }

    fun yesterdayKey(nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(cal.time)
    }

    fun lastSevenDayKeys(nowMs: Long = System.currentTimeMillis()): List<Pair<String, String>> {
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val labelFmt = SimpleDateFormat("EEE", Locale.US)
        return (6 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            keyFmt.format(cal.time) to labelFmt.format(cal.time)
        }
    }

    fun levelForXp(xp: Long): Long = ((xp.coerceAtLeast(0L) / XP_PER_LEVEL) + 1L).coerceAtMost(100L)

    fun xpIntoCurrentLevel(xp: Long): Long = xp.coerceAtLeast(0L) % XP_PER_LEVEL

    fun xpPerLevel(): Long = XP_PER_LEVEL

    fun scholarRankTitle(level: Long): String = when {
        level >= 20 -> "Grand Polymath"
        level >= 12 -> "Master Researcher"
        level >= 7 -> "Honors Fellow"
        level >= 4 -> "Rising Luminary"
        level >= 2 -> "Curious Apprentice"
        else -> "Novice Explorer"
    }

    fun computeUpdatedStreak(
        lastStudyDate: String,
        currentStreak: Long,
        longestStreak: Long,
        today: String = todayKey(),
        yesterday: String = yesterdayKey(),
    ): Pair<Long, Long> {
        val newStreak = when (lastStudyDate) {
            today -> currentStreak.coerceAtLeast(1L)
            yesterday -> currentStreak + 1L
            else -> 1L
        }
        val newLongest = maxOf(longestStreak, newStreak)
        return newStreak to newLongest
    }

    fun evaluateNewBadges(
        profile: UserProfile,
        newXp: Long,
        newStreak: Long,
        newTotalSolved: Long,
        newTotalQuizzes: Long,
        usedPhoto: Boolean,
        perfectQuiz: Boolean,
    ): List<String> {
        val existing = profile.unlockedBadges.toSet()
        val earned = mutableListOf<String>()

        fun unlock(id: String, condition: Boolean) {
            if (condition && id !in existing) earned.add(id)
        }

        unlock("first_spark", newTotalSolved >= 1L)
        unlock("snap_solver", usedPhoto)
        unlock("curious_mind", newTotalSolved >= 10L)
        unlock("quiz_challenger", newTotalQuizzes >= 1L)
        unlock("perfect_score", perfectQuiz)
        unlock("streak_3", newStreak >= 3L)
        unlock("streak_7", newStreak >= 7L)
        unlock("scholar_500", newXp >= 500L)

        return earned
    }
}
