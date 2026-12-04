package com.example.data.ai

import com.example.data.local.AnswerDao
import com.example.data.local.AnswerEntity
import com.example.data.local.QuestionEntity
import com.example.data.local.QuestionWithAnswer
import com.example.data.model.AiStructuredAnswer
import com.example.util.SimilarityMatcher
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Checks local Room cache for exact normalized hash matches or high keyword similarity
 * before invoking Gemini AI, eliminating repeated paid calls (SR4, R1, DF02, TC07).
 */
class CacheManager(
    private val answerDao: AnswerDao,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val similarityThreshold: Double = 0.85,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    data class CacheHit(
        val answer: AiStructuredAnswer,
        val matchedPrompt: String,
        val similarity: Double,
    )

    suspend fun lookup(
        userId: String,
        promptText: String,
        subject: String,
        nowMs: Long = System.currentTimeMillis(),
    ): CacheHit? {
        if (userId.isBlank() || promptText.isBlank()) return null
        val normalized = SimilarityMatcher.normalise(promptText)
        if (normalized.isBlank()) return null
        val hash = SimilarityMatcher.sha256(normalized)

        // 1. Exact normalized hash lookup
        val exactHit = answerDao.findLatestByHash(userId, hash)
        if (exactHit != null && exactHit.answer != null && !isExpired(exactHit, nowMs)) {
            return CacheHit(
                answer = exactHit.answer.toAiStructuredAnswer(exactHit.question.subject),
                matchedPrompt = exactHit.question.promptText,
                similarity = 1.0,
            )
        }

        // 2. Keyword similarity lookup within same subject
        val recent = answerDao.getRecentQuestionsWithAnswers(userId, limit = 40)
        for (candidate in recent) {
            if (candidate.answer == null) continue
            if (isExpired(candidate, nowMs)) continue
            if (!candidate.question.subject.equals(subject, ignoreCase = true)) continue
            val score = SimilarityMatcher.similarityScore(promptText, candidate.question.promptText)
            if (score >= similarityThreshold) {
                return CacheHit(
                    answer = candidate.answer.toAiStructuredAnswer(candidate.question.subject),
                    matchedPrompt = candidate.question.promptText,
                    similarity = score,
                )
            }
        }
        return null
    }

    suspend fun store(
        questionId: String,
        userId: String,
        subject: String,
        promptText: String,
        hasPhoto: Boolean,
        dayKey: String,
        answer: AiStructuredAnswer,
        isCached: Boolean = false,
        bookmarked: Boolean = false,
        xpAwarded: Long = 25L,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val hash = SimilarityMatcher.hashQuestion(promptText)
        val qEntity = QuestionEntity(
            questionId = questionId,
            userId = userId,
            subject = answer.detectedSubject.ifBlank { subject },
            difficulty = answer.detectedDifficulty.ifBlank { "Intermediate" },
            promptText = promptText,
            hasPhoto = hasPhoto,
            questionHash = hash,
            dayKey = dayKey,
            createdAtMs = nowMs,
        )
        val aEntity = AnswerEntity(
            answerId = UUID.randomUUID().toString(),
            questionId = questionId,
            userId = userId,
            subject = qEntity.subject,
            problemSummary = answer.problemSummary,
            stepsJson = json.encodeToString(answer.steps),
            formulasJson = json.encodeToString(answer.formulas),
            finalAnswer = answer.finalAnswer,
            fullExplanation = answer.fullExplanation,
            keyConcepts = answer.keyConcepts.joinToString("\n"),
            commonMistakes = answer.commonMistakes.joinToString("\n"),
            isCached = isCached,
            isBookmarked = bookmarked,
            xpAwarded = xpAwarded,
            createdAtMs = nowMs,
        )
        answerDao.insertQuestion(qEntity)
        answerDao.insertAnswer(aEntity)
    }

    private fun isExpired(entry: QuestionWithAnswer, nowMs: Long): Boolean =
        (nowMs - entry.question.createdAtMs) > ttlMillis

    private fun AnswerEntity.toAiStructuredAnswer(subjectLabel: String): AiStructuredAnswer {
        val parsedSteps = runCatching { json.decodeFromString<List<String>>(stepsJson) }.getOrDefault(emptyList())
        val parsedFormulas = runCatching { json.decodeFromString<List<String>>(formulasJson) }.getOrDefault(emptyList())
        return AiStructuredAnswer(
            detectedSubject = subjectLabel,
            detectedDifficulty = "Cached",
            problemSummary = problemSummary,
            steps = parsedSteps,
            formulas = parsedFormulas,
            finalAnswer = finalAnswer,
            fullExplanation = fullExplanation,
            keyConcepts = keyConcepts.lines().filter { it.isNotBlank() },
            commonMistakes = commonMistakes.lines().filter { it.isNotBlank() },
        )
    }

    companion object {
        const val DEFAULT_TTL_MILLIS = 7L * 24L * 60L * 60L * 1000L // 7 days
    }
}
