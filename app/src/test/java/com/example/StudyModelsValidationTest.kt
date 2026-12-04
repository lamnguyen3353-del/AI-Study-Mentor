package com.example

import com.example.data.model.AiStructuredAnswer
import com.example.data.model.ChatMessage
import com.example.data.model.EducationLevel
import com.example.data.model.ExplanationStyle
import com.example.data.model.GeneratedQuiz
import com.example.data.model.QuizAttempt
import com.example.data.model.StudyQuestion
import com.example.data.model.UserProfile
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for domain model sanitization, Firestore serialization constraints,
 * and structured Gemini JSON response parsing.
 */
class StudyModelsValidationTest {

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Test
    fun enums_fallBackSafelyOnUnknownValues() {
        assertEquals(EducationLevel.UNIVERSITY, EducationLevel.fromRaw("UNIVERSITY"))
        assertEquals(EducationLevel.HIGH_SCHOOL, EducationLevel.fromRaw("INVALID_LEVEL"))
        assertEquals(ExplanationStyle.VISUAL_ANALOGY, ExplanationStyle.fromRaw("VISUAL_ANALOGY"))
        assertEquals(ExplanationStyle.STEP_BY_STEP, ExplanationStyle.fromRaw(null))
    }

    @Test
    fun userProfile_toCreateMap_sanitizesBlankAndOutOfRangeValues() {
        val map = UserProfile(
            userId = "uid_42",
            displayName = "   ",
            email = "student@example.edu",
            subjects = emptyList(),
            xpPoints = -50L,
            scholarLevel = 0L,
            reminderHour = 99L,
            reminderMinute = -5L,
        ).toCreateMap()

        assertEquals("Scholar", map["displayName"])
        assertEquals(listOf("Mathematics"), map["subjects"])
        assertEquals(0L, map["xpPoints"])
        assertEquals(1L, map["scholarLevel"])
        assertEquals(23L, map["reminderHour"])
        assertEquals(0L, map["reminderMinute"])
        assertEquals("student@example.edu", map["email"])
    }

    @Test
    fun studyQuestion_and_quizAttempt_enforceSafeBounds() {
        val questionMap = StudyQuestion(
            userId = "uid_42",
            subject = "   ",
            promptText = "   ",
            answerMarkdown = "",
            xpAwarded = 9999L,
            dayKey = "2026-12-03",
        ).toCreateMap()

        assertEquals("General", questionMap["subject"])
        assertEquals("Homework photo question", questionMap["promptText"])
        assertEquals("Solution generated.", questionMap["answerMarkdown"])
        assertEquals(500L, questionMap["xpAwarded"])
        assertEquals("2026-12-03", questionMap["dayKey"])

        val attemptMap = QuizAttempt(
            userId = "uid_42",
            totalQuestions = 5L,
            correctCount = 9L,
            xpEarned = 2000L,
            dayKey = "2026-12-03",
        ).toCreateMap()

        assertEquals(5L, attemptMap["totalQuestions"])
        assertEquals(5L, attemptMap["correctCount"])
        assertEquals(1000L, attemptMap["xpEarned"])

        val chatMap = ChatMessage(userId = "uid_42", role = "unknown", text = "Hello").toCreateMap()
        assertEquals("user", chatMap["role"])
    }

    @Test
    fun structuredGeminiJson_parsesAnswerAndQuizCleanly() {
        val answerJson = """
            {
              "problemSummary": "Solve linear equation 2x + 4 = 10.",
              "steps": ["Subtract 4 from both sides to get 2x = 6.", "Divide by 2 to get x = 3."],
              "formulas": ["ax + b = c => x = (c - b) / a"],
              "finalAnswer": "x = 3",
              "fullExplanation": "Isolate the variable x step by step.",
              "extraFieldIgnored": true
            }
        """.trimIndent()

        val parsedAnswer = jsonParser.decodeFromString<AiStructuredAnswer>(answerJson)
        assertEquals("x = 3", parsedAnswer.finalAnswer)
        assertEquals(2, parsedAnswer.steps.size)
        assertFalse(parsedAnswer.formulas.isEmpty())

        val quizJson = """
            {
              "quizTitle": "Algebra Foundations",
              "questions": [
                {
                  "questionText": "What is x if 2x + 4 = 10?",
                  "options": ["1", "2", "3", "4"],
                  "correctIndex": 2,
                  "explanation": "2(3) + 4 = 10."
                }
              ]
            }
        """.trimIndent()

        val parsedQuiz = jsonParser.decodeFromString<GeneratedQuiz>(quizJson)
        assertEquals("Algebra Foundations", parsedQuiz.quizTitle)
        assertEquals(1, parsedQuiz.questions.size)
        assertTrue(parsedQuiz.questions.first().correctIndex in 0..3)
    }
}
