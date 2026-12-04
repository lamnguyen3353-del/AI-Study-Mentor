package com.example.data.ai

import android.graphics.Bitmap
import com.example.data.model.AiStructuredAnswer
import com.example.data.model.ChatMessage
import com.example.data.model.EducationLevel
import com.example.data.model.GeneratedQuiz
import com.example.data.model.QuizFormat
import com.example.data.model.UserProfile

enum class LearningSupportAction(val label: String, val instruction: String) {
    SIMPLER(
        label = "Simpler",
        instruction = "Explain this solution in much simpler terms using easy-to-follow intuitive language and smaller steps."
    ),
    ANOTHER_METHOD(
        label = "Another method",
        instruction = "Solve this exact same problem using an alternative mathematical or conceptual approach."
    ),
    KEY_CONCEPTS(
        label = "Key concepts",
        instruction = "Summarize the fundamental theorems, definitions, and core concepts required to solve this problem."
    ),
    COMMON_MISTAKES(
        label = "Common mistakes",
        instruction = "List the most frequent mistakes students make on problems like this and explain how to avoid each one."
    ),
    FOLLOW_UP(
        label = "Follow-up",
        instruction = "Suggest 2 helpful follow-up practice questions or extensions to test deeper mastery of this topic."
    ),
}

/**
 * Provider-agnostic AI service contract matching the software design document (Figure 5).
 */
interface AIService {
    suspend fun ask(
        profile: UserProfile,
        subject: String,
        userPrompt: String,
        attachedImage: Bitmap?,
        priorMessages: List<ChatMessage>,
        onFirstTokenReceived: () -> Unit = {},
    ): AiStructuredAnswer

    suspend fun generateLearningSupport(
        action: LearningSupportAction,
        profile: UserProfile,
        subject: String,
        originalPrompt: String,
        currentAnswerText: String,
    ): String

    suspend fun generateQuiz(
        educationLevel: EducationLevel,
        subject: String,
        topic: String,
        questionCount: Int,
        quizFormat: QuizFormat = QuizFormat.MIXED,
    ): GeneratedQuiz
}
