package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.serialization.Serializable

enum class EducationLevel(
    val displayName: String,
    val subtitle: String,
    val promptGuidance: String,
) {
    MIDDLE_SCHOOL(
        displayName = "Middle School",
        subtitle = "Grades 6-8 • Clear intuition & core foundations",
        promptGuidance = "Explain at a Middle School level (grades 6-8) using friendly, accessible vocabulary and concrete everyday examples.",
    ),
    HIGH_SCHOOL(
        displayName = "High School",
        subtitle = "Grades 9-12 • AP, SAT, & rigorous concepts",
        promptGuidance = "Explain at a High School level (grades 9-12 / AP) with clear algebraic derivations, formal terminology, and exam-ready rigor.",
    ),
    UNIVERSITY(
        displayName = "University",
        subtitle = "Undergraduate & Grad • Formal proofs & depth",
        promptGuidance = "Explain at a University level with rigorous mathematical notation, formal definitions, edge cases, and deeper theoretical insight.",
    );

    companion object {
        fun fromRaw(raw: String?): EducationLevel =
            entries.firstOrNull { it.name == raw } ?: HIGH_SCHOOL
    }
}

enum class ExplanationStyle(
    val displayName: String,
    val description: String,
    val promptDirective: String,
) {
    STEP_BY_STEP(
        displayName = "Step-by-Step Guide",
        description = "Numbered logical walkthrough from setup to final solution",
        promptDirective = "Break down the solution into clear, numbered sequential steps explaining why each transformation works.",
    ),
    CONCISE_SUMMARY(
        displayName = "Short Summary",
        description = "Short, high-signal answer, key equations, and quick check",
        promptDirective = "Keep the explanation short and direct. Focus on the essential insight, core formulas, and briefest valid steps.",
    ),
    VISUAL_ANALOGY(
        displayName = "Detailed & Visual",
        description = "In-depth walkthrough with mental models, real-world parallels & edge cases",
        promptDirective = "Provide a detailed explanation anchored in vivid mental models and real-world analogies alongside full formal steps.",
    ),
    SOCRATIC_HINTS(
        displayName = "Socratic Hints",
        description = "Guided questions & nudges that build independent thinking",
        promptDirective = "Use a Socratic tutoring approach: guide the learner with targeted hints, checkpoint questions, and gentle nudges.",
    );

    companion object {
        fun fromRaw(raw: String?): ExplanationStyle =
            entries.firstOrNull { it.name == raw } ?: STEP_BY_STEP
    }
}

object StudySubjects {
    val allSubjects = listOf(
        "Auto-detect",
        "Mathematics",
        "Physics",
        "Chemistry",
        "Biology",
        "Computer Science",
        "History",
        "Literature",
        "Economics",
        "Languages",
    )

    val selectableSubjects = allSubjects.filterNot { it == "Auto-detect" }
}

data class ScholarBadge(
    val id: String,
    val title: String,
    val description: String,
    val xpBonusLabel: String,
)

object BadgeCatalog {
    val allBadges = listOf(
        ScholarBadge("first_spark", "First Spark", "Solve your very first problem with AI Mentor", "+25 XP"),
        ScholarBadge("snap_solver", "Snap Solver", "Analyze a homework photo using Camera or Gallery", "+30 XP"),
        ScholarBadge("curious_mind", "Curious Mind", "Solve 10 problems across your study subjects", "+50 XP"),
        ScholarBadge("quiz_challenger", "Quiz Challenger", "Complete your first AI-generated practice quiz", "+40 XP"),
        ScholarBadge("perfect_score", "Sharp Ace", "Score 100% on any practice quiz", "+75 XP"),
        ScholarBadge("streak_3", "3-Day Momentum", "Maintain a 3-day daily study streak", "+50 XP"),
        ScholarBadge("streak_7", "Weekly Scholar", "Maintain a 7-day daily study streak", "+100 XP"),
        ScholarBadge("scholar_500", "Luminaria 500", "Reach 500 total XP points", "Prestige"),
    )

    fun byId(id: String): ScholarBadge? = allBadges.firstOrNull { it.id == id }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val userId: String = "",
    val displayName: String = "Scholar",
    val email: String = "",
    val educationLevel: String = EducationLevel.HIGH_SCHOOL.name,
    val subjects: List<String> = listOf("Mathematics", "Physics", "Computer Science"),
    val explanationStyle: String = ExplanationStyle.STEP_BY_STEP.name,
    val xpPoints: Long = 0L,
    val scholarLevel: Long = 1L,
    val currentStreak: Long = 0L,
    val longestStreak: Long = 0L,
    val lastStudyDate: String = "",
    val totalSolved: Long = 0L,
    val totalQuizzesCompleted: Long = 0L,
    val unlockedBadges: List<String> = emptyList(),
    val reminderEnabled: Boolean = false,
    val reminderHour: Long = 19L,
    val reminderMinute: Long = 0L,
    val onboardingCompleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val levelEnum: EducationLevel get() = EducationLevel.fromRaw(educationLevel)
    val styleEnum: ExplanationStyle get() = ExplanationStyle.fromRaw(explanationStyle)

    fun toCreateMap(): Map<String, Any> {
        val safeName = displayName.trim().ifBlank { "Scholar" }.take(80)
        val safeSubjects = subjects.filter { it.isNotBlank() && it != "Auto-detect" }.take(12).ifEmpty { listOf("Mathematics") }
        val map = mutableMapOf<String, Any>(
            "userId" to userId,
            "displayName" to safeName,
            "educationLevel" to levelEnum.name,
            "subjects" to safeSubjects,
            "explanationStyle" to styleEnum.name,
            "xpPoints" to xpPoints.coerceAtLeast(0L),
            "scholarLevel" to scholarLevel.coerceAtLeast(1L),
            "currentStreak" to currentStreak.coerceAtLeast(0L),
            "longestStreak" to longestStreak.coerceAtLeast(0L),
            "lastStudyDate" to lastStudyDate.take(16),
            "totalSolved" to totalSolved.coerceAtLeast(0L),
            "totalQuizzesCompleted" to totalQuizzesCompleted.coerceAtLeast(0L),
            "unlockedBadges" to unlockedBadges.take(30),
            "reminderEnabled" to reminderEnabled,
            "reminderHour" to reminderHour.coerceIn(0L, 23L),
            "reminderMinute" to reminderMinute.coerceIn(0L, 59L),
            "onboardingCompleted" to onboardingCompleted,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (email.isNotBlank()) {
            map["email"] = email.take(120)
        }
        return map
    }
}

@Keep
@IgnoreExtraProperties
data class StudyQuestion(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subject: String = "Mathematics",
    val promptText: String = "",
    val hasPhoto: Boolean = false,
    val problemSummary: String = "",
    val answerMarkdown: String = "",
    val steps: List<String> = emptyList(),
    val formulas: List<String> = emptyList(),
    val finalAnswer: String = "",
    val explanationStyle: String = ExplanationStyle.STEP_BY_STEP.name,
    val bookmarked: Boolean = false,
    val xpAwarded: Long = 25L,
    val dayKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    // Client-side / Room cached display enrichments (never sent to Firestore maps)
    val isCached: Boolean = false,
    val difficulty: String = "",
    val keyConcepts: List<String> = emptyList(),
    val commonMistakes: List<String> = emptyList(),
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "subject" to subject.trim().ifBlank { "General" }.take(60),
        "promptText" to promptText.trim().ifBlank { "Homework photo question" }.take(4000),
        "hasPhoto" to hasPhoto,
        "problemSummary" to problemSummary.take(300),
        "answerMarkdown" to answerMarkdown.trim().ifBlank { "Solution generated." }.take(12000),
        "steps" to steps.filter { it.isNotBlank() }.take(20).map { it.take(1500) },
        "formulas" to formulas.filter { it.isNotBlank() }.take(15).map { it.take(500) },
        "finalAnswer" to finalAnswer.take(1000),
        "explanationStyle" to ExplanationStyle.fromRaw(explanationStyle).name,
        "bookmarked" to bookmarked,
        "xpAwarded" to xpAwarded.coerceIn(0L, 500L),
        "dayKey" to dayKey.take(10).padEnd(10, '0'),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "default",
    val role: String = "user",
    val subject: String = "Mathematics",
    val text: String = "",
    val hasImage: Boolean = false,
    val steps: List<String> = emptyList(),
    val formulas: List<String> = emptyList(),
    val finalAnswer: String = "",
    val bookmarked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    // Client-side UI enrichments (excluded from Firestore toCreateMap)
    val isCached: Boolean = false,
    val difficulty: String = "",
    val keyConcepts: List<String> = emptyList(),
    val commonMistakes: List<String> = emptyList(),
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "sessionId" to sessionId.ifBlank { "default" }.take(64),
        "role" to if (role == "model") "model" else "user",
        "subject" to subject.trim().ifBlank { "General" }.take(60),
        "text" to text.trim().ifBlank { "Photo problem" }.take(12000),
        "hasImage" to hasImage,
        "steps" to steps.filter { it.isNotBlank() }.take(20).map { it.take(1500) },
        "formulas" to formulas.filter { it.isNotBlank() }.take(15).map { it.take(500) },
        "finalAnswer" to finalAnswer.take(1000),
        "bookmarked" to bookmarked,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class QuizAttempt(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subject: String = "Mathematics",
    val topic: String = "General Practice",
    val educationLevel: String = EducationLevel.HIGH_SCHOOL.name,
    val totalQuestions: Long = 5L,
    val correctCount: Long = 0L,
    val xpEarned: Long = 0L,
    val dayKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> {
        val safeTotal = totalQuestions.coerceIn(1L, 20L)
        val safeCorrect = correctCount.coerceIn(0L, safeTotal)
        return mapOf(
            "userId" to userId,
            "subject" to subject.trim().ifBlank { "General" }.take(60),
            "topic" to topic.trim().ifBlank { "Practice Quiz" }.take(120),
            "educationLevel" to EducationLevel.fromRaw(educationLevel).name,
            "totalQuestions" to safeTotal,
            "correctCount" to safeCorrect,
            "xpEarned" to xpEarned.coerceIn(0L, 1000L),
            "dayKey" to dayKey.take(10).padEnd(10, '0'),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }
}

@Serializable
data class AiStructuredAnswer(
    val detectedSubject: String = "",
    val detectedDifficulty: String = "",
    val problemSummary: String = "",
    val steps: List<String> = emptyList(),
    val formulas: List<String> = emptyList(),
    val keyConcepts: List<String> = emptyList(),
    val commonMistakes: List<String> = emptyList(),
    val finalAnswer: String = "",
    val fullExplanation: String = "",
)

enum class QuizFormat(val displayName: String) {
    MIXED("Mixed (All 3)"),
    MULTIPLE_CHOICE("Multiple Choice"),
    SHORT_ANSWER("Short Answer"),
    FILL_IN_BLANK("Fill-in-the-Blank"),
}

@Serializable
data class QuizQuestion(
    val format: String = "MULTIPLE_CHOICE",
    val questionText: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Int = 0,
    val expectedTextAnswer: String = "",
    val acceptableKeywords: List<String> = emptyList(),
    val explanation: String = "",
) {
    val isMcq: Boolean get() = format == "MULTIPLE_CHOICE" || (format.isBlank() && options.size >= 2)
}

@Serializable
data class GeneratedQuiz(
    val quizTitle: String = "",
    val questions: List<QuizQuestion> = emptyList(),
)

object QuizGrader {
    fun isTextAnswerCorrect(userAnswer: String, question: QuizQuestion): Boolean {
        val normUser = normaliseAnswer(userAnswer)
        if (normUser.isBlank()) return false
        val normExpected = normaliseAnswer(question.expectedTextAnswer)
        if (normExpected.isNotBlank()) {
            if (normUser == normExpected) return true
            if (normExpected.length >= 3 && normUser.contains(normExpected)) return true
            if (normUser.length >= 3 && normExpected.contains(normUser)) return true
        }
        val keywords = question.acceptableKeywords
            .map { normaliseAnswer(it) }
            .filter { it.isNotBlank() }
        if (keywords.isNotEmpty() && keywords.all { kw -> normUser.contains(kw) }) {
            return true
        }
        return false
    }

    private fun normaliseAnswer(raw: String): String =
        raw.lowercase()
            .replace(Regex("[^a-z0-9.=+\\-*/\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
