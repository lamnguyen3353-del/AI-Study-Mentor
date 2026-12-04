package com.example

import com.example.util.SimilarityMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 19 Unit Test: SimilarityMatcherTest verifying normalization, SHA-256 hashing (DF02),
 * and Jaccard keyword similarity matching.
 */
class SimilarityMatcherTest {

    @Test
    fun normaliseAndHash_matchDespiteWhitespaceCasingAndPunctuation() {
        val q1 = "   Solve   3x^2 - 12x + 9 = 0??  "
        val q2 = "solve 3x^2 - 12x + 9 = 0"

        assertEquals(SimilarityMatcher.normalise(q1), SimilarityMatcher.normalise(q2))
        assertEquals(SimilarityMatcher.hashQuestion(q1), SimilarityMatcher.hashQuestion(q2))
    }

    @Test
    fun similarityScore_returnsHighScoreForEquivalentQuestionsAndLowForDifferent() {
        val a = "Please solve quadratic equation x^2 - 5x + 6 = 0 step by step"
        val b = "How to solve quadratic equation x^2 - 5x + 6 = 0"
        val unrelated = "Explain photosynthesis light reactions in chloroplasts"

        val similarScore = SimilarityMatcher.similarityScore(a, b)
        val unrelatedScore = SimilarityMatcher.similarityScore(a, unrelated)

        assertTrue("Expected high similarity score, got $similarScore", similarScore >= 0.85)
        assertTrue("Expected low unrelated score, got $unrelatedScore", unrelatedScore < 0.25)
    }
}
