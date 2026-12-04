package com.example.util

import java.security.MessageDigest

/**
 * Normalizes study questions and computes SHA-256 hashes and Jaccard keyword similarity
 * for CacheManager reuse (fixes DF02 spacing/casing cache misses).
 */
object SimilarityMatcher {

    private val STOP_WORDS = setOf(
        "a", "an", "and", "are", "as", "at", "be", "by", "can", "do", "does",
        "explain", "find", "for", "from", "how", "i", "in", "is", "it", "me",
        "of", "on", "or", "please", "solve", "step", "steps", "that", "the",
        "this", "to", "what", "when", "where", "which", "why", "with", "you",
    )

    fun normalise(text: String): String {
        return text
            .lowercase()
            .replace(Regex("[^a-z0-9\\s+\\-*/^=().]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun sha256(normalizedText: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(normalizedText.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashQuestion(rawQuestion: String): String = sha256(normalise(rawQuestion))

    fun extractKeywords(rawQuestion: String): Set<String> {
        return normalise(rawQuestion)
            .split(" ")
            .map { it.trim('.', ',', '?', '!', ':', ';', '(', ')') }
            .filter { it.isNotBlank() && it !in STOP_WORDS }
            .toSet()
    }

    fun similarityScore(first: String, second: String): Double {
        val normA = normalise(first)
        val normB = normalise(second)
        if (normA.isEmpty() || normB.isEmpty()) return 0.0
        if (normA == normB) return 1.0

        val kwA = extractKeywords(first)
        val kwB = extractKeywords(second)
        if (kwA.isEmpty() || kwB.isEmpty()) return 0.0

        val intersection = kwA.intersect(kwB).size.toDouble()
        val union = kwA.union(kwB).size.toDouble()
        return if (union == 0.0) 0.0 else intersection / union
    }
}
