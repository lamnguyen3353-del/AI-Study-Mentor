package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AiStructuredAnswer
import com.example.data.model.ChatMessage
import com.example.data.model.EducationLevel
import com.example.data.model.GeneratedQuiz
import com.example.data.model.QuizFormat
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

private const val TAG = "GeminiMentorService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class GeminiMentorService : AIService {

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val answerSchema = Schema.obj(
        properties = mapOf(
            "detectedSubject" to Schema.string(description = "Detected academic subject such as Mathematics, Physics, Chemistry, Biology, Computer Science, History, Literature, or Economics."),
            "detectedDifficulty" to Schema.string(description = "Estimated difficulty tier: Introductory, Intermediate, or Advanced."),
            "problemSummary" to Schema.string(description = "One-sentence summary of what the student is asking."),
            "steps" to Schema.array(
                items = Schema.string(),
                description = "Ordered, clear step-by-step reasoning items tailored to the student's preferred style."
            ),
            "formulas" to Schema.array(
                items = Schema.string(),
                description = "Key formulas, equations, theorems, or principles used (empty list if none apply)."
            ),
            "keyConcepts" to Schema.array(
                items = Schema.string(),
                description = "2 to 3 key foundational concepts used in this solution."
            ),
            "commonMistakes" to Schema.array(
                items = Schema.string(),
                description = "1 to 2 common mistakes students should watch out for."
            ),
            "finalAnswer" to Schema.string(description = "Concise final result, numeric value, or core takeaway."),
            "fullExplanation" to Schema.string(description = "Cohesive narrative explanation in plain English summarizing the solution.")
        )
    )

    private val quizSchema = Schema.obj(
        properties = mapOf(
            "quizTitle" to Schema.string(description = "Descriptive title for this practice quiz."),
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "format" to Schema.enumeration(
                            values = listOf("MULTIPLE_CHOICE", "SHORT_ANSWER", "FILL_IN_BLANK"),
                            description = "Question format."
                        ),
                        "questionText" to Schema.string(description = "Question stem. For FILL_IN_BLANK, include _____ where the missing term goes."),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "4 answer choices if MULTIPLE_CHOICE, otherwise empty array."
                        ),
                        "correctIndex" to Schema.integer(description = "Zero-based index (0..3) if MULTIPLE_CHOICE, otherwise 0."),
                        "expectedTextAnswer" to Schema.string(description = "Concise expected answer for SHORT_ANSWER or FILL_IN_BLANK (empty if MULTIPLE_CHOICE)."),
                        "acceptableKeywords" to Schema.array(
                            items = Schema.string(),
                            description = "Essential keywords expected in a valid SHORT_ANSWER or FILL_IN_BLANK response."
                        ),
                        "explanation" to Schema.string(description = "Clear explanation of the correct answer and why common mistakes are wrong.")
                    )
                ),
                description = "List of practice quiz questions."
            )
        )
    )

    private fun buildAnswerConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = answerSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildQuizConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = quizSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildTextConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun systemInstructionFor(profile: UserProfile, subject: String): Content {
        val edu = profile.levelEnum
        val style = profile.styleEnum
        val subjectsList = profile.subjects.joinToString(", ").ifBlank { subject }
        return content {
            text(
                """
                You are AI Study Mentor, an encouraging, rigorous academic tutor.
                Always respond 100% in clear English.
                Student Education Level: ${edu.displayName} (${edu.promptGuidance})
                Student Focus Subjects: $subjectsList
                Requested Subject: $subject (if 'Auto-detect', determine the exact academic subject in detectedSubject)
                Preferred Explanation Style: ${style.displayName} — ${style.promptDirective}

                If the student provides a homework photo, carefully transcribe/read all visible equations, diagrams, or text first, identify any errors in student work if shown, and solve accurately.
                Always populate detectedSubject, detectedDifficulty, problemSummary, steps, formulas, keyConcepts, commonMistakes, finalAnswer, and fullExplanation cleanly.
                """.trimIndent()
            )
        }
    }

    private fun createAnswerModels(profile: UserProfile, subject: String): Pair<GenerativeModel, GenerativeModel> {
        val sysPrompt = systemInstructionFor(profile, subject)
        val primary = Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = buildAnswerConfig(ThinkingLevel.LOW),
            systemInstruction = sysPrompt,
        )
        val fallback = Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = buildAnswerConfig(ThinkingLevel.MINIMAL),
            systemInstruction = sysPrompt,
        )
        return primary to fallback
    }

    private val primarySupportModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = buildTextConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackSupportModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = buildTextConfig(ThinkingLevel.MINIMAL),
        )
    }

    private val primaryQuizModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = buildQuizConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "You are AI Study Mentor generating accurate, engaging practice quizzes in English " +
                        "supporting MULTIPLE_CHOICE (4 options + correctIndex), SHORT_ANSWER, and FILL_IN_BLANK (with _____)."
                )
            }
        )
    }

    private val fallbackQuizModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = buildQuizConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "You are AI Study Mentor generating accurate, engaging practice quizzes in English " +
                        "supporting MULTIPLE_CHOICE (4 options + correctIndex), SHORT_ANSWER, and FILL_IN_BLANK (with _____)."
                )
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    override suspend fun ask(
        profile: UserProfile,
        subject: String,
        userPrompt: String,
        attachedImage: Bitmap?,
        priorMessages: List<ChatMessage>,
        onFirstTokenReceived: () -> Unit,
    ): AiStructuredAnswer {
        val (primary, fallback) = createAnswerModels(profile, subject)

        val trimmedHistory = priorMessages
            .takeLast(8)
            .dropWhile { it.role != "user" }
            .map { msg ->
                val roleName = if (msg.role == "model") "model" else "user"
                val contentText = if (roleName == "model" && msg.finalAnswer.isNotBlank()) {
                    "${msg.text}\nFinal Answer: ${msg.finalAnswer}"
                } else {
                    msg.text
                }
                content(roleName) { text(contentText) }
            }

        val currentTurn = content("user") {
            if (attachedImage != null) {
                image(attachedImage)
            }
            val effectivePrompt = userPrompt.trim().ifBlank {
                "Please examine this homework photo, transcribe the problem, and guide me through solving it."
            }
            text("Subject: $subject\nQuestion: $effectivePrompt")
        }

        val rawJson = runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = trimmedHistory)
            val buffer = StringBuilder()
            var notified = false
            chat.sendMessageStream(currentTurn).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    if (!notified) {
                        notified = true
                        onFirstTokenReceived()
                    }
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI Mentor returned an empty response. Please try again.")
        }
        return jsonParser.decodeFromString<AiStructuredAnswer>(rawJson)
    }

    override suspend fun generateLearningSupport(
        action: LearningSupportAction,
        profile: UserProfile,
        subject: String,
        originalPrompt: String,
        currentAnswerText: String,
    ): String {
        val prompt = """
            Student Level: ${profile.levelEnum.displayName}
            Subject: $subject
            Original Question: $originalPrompt
            Current Solution Context: $currentAnswerText
            Task (${action.label}): ${action.instruction}
            Keep the response concise, clear, and 100% in English.
        """.trimIndent()

        val response = runWithFallback(primarySupportModel, fallbackSupportModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                chunk.text?.let { buffer.append(it) }
            }
            buffer.toString().trim()
        }
        if (response.isBlank()) {
            throw IllegalStateException("AI Mentor returned an empty follow-up response.")
        }
        return response
    }

    override suspend fun generateQuiz(
        educationLevel: EducationLevel,
        subject: String,
        topic: String,
        questionCount: Int,
        quizFormat: QuizFormat,
    ): GeneratedQuiz {
        val count = questionCount.coerceIn(3, 8)
        val formatInstruction = when (quizFormat) {
            QuizFormat.MIXED -> "Mix all three formats cleanly: include at least 1 MULTIPLE_CHOICE (4 options + correctIndex), 1 SHORT_ANSWER (with expectedTextAnswer + acceptableKeywords), and 1 FILL_IN_BLANK (use _____ in questionText + expectedTextAnswer)."
            QuizFormat.MULTIPLE_CHOICE -> "All questions must use format MULTIPLE_CHOICE with 4 options and correctIndex (0..3)."
            QuizFormat.SHORT_ANSWER -> "All questions must use format SHORT_ANSWER with empty options and clear expectedTextAnswer + acceptableKeywords."
            QuizFormat.FILL_IN_BLANK -> "All questions must use format FILL_IN_BLANK containing _____ in questionText, empty options, and exact expectedTextAnswer."
        }
        val prompt = """
            Create a $count-question practice quiz.
            Subject: $subject
            Topic: ${topic.ifBlank { "Core concepts in $subject" }}
            Target Difficulty: ${educationLevel.displayName} (${educationLevel.promptGuidance})
            Format Rules: $formatInstruction
            Language: 100% English.
            Always include a helpful explanation for every question.
        """.trimIndent()

        val rawJson = runWithFallback(primaryQuizModel, fallbackQuizModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Quiz generator returned an empty response. Please try again.")
        }
        val parsed = jsonParser.decodeFromString<GeneratedQuiz>(rawJson)
        val sanitizedQuestions = parsed.questions.mapNotNull { q ->
            if (q.questionText.isBlank()) return@mapNotNull null
            if (q.format == "MULTIPLE_CHOICE" || (q.format.isBlank() && q.options.size >= 2)) {
                if (q.options.size < 2) return@mapNotNull null
                val trimmedOptions = q.options.take(4)
                q.copy(
                    format = "MULTIPLE_CHOICE",
                    options = trimmedOptions,
                    correctIndex = q.correctIndex.coerceIn(0, trimmedOptions.lastIndex),
                )
            } else {
                val expected = q.expectedTextAnswer.ifBlank {
                    q.acceptableKeywords.firstOrNull().orEmpty()
                }
                if (expected.isBlank()) return@mapNotNull null
                q.copy(
                    format = if (q.format == "FILL_IN_BLANK") "FILL_IN_BLANK" else "SHORT_ANSWER",
                    options = emptyList(),
                    expectedTextAnswer = expected,
                )
            }
        }
        if (sanitizedQuestions.isEmpty()) {
            throw IllegalStateException("Could not parse valid quiz questions. Please try another topic.")
        }
        return parsed.copy(questions = sanitizedQuestions)
    }

    // Convenience wrappers preserved cleanly
    suspend fun solveStudyProblem(
        profile: UserProfile,
        subject: String,
        userPrompt: String,
        attachedImage: Bitmap?,
        priorMessages: List<ChatMessage>,
        onFirstTokenReceived: () -> Unit = {},
    ): AiStructuredAnswer = ask(
        profile = profile,
        subject = subject,
        userPrompt = userPrompt,
        attachedImage = attachedImage,
        priorMessages = priorMessages,
        onFirstTokenReceived = onFirstTokenReceived,
    )

    suspend fun generatePracticeQuiz(
        educationLevel: EducationLevel,
        subject: String,
        topic: String,
        questionCount: Int,
        quizFormat: QuizFormat = QuizFormat.MIXED,
    ): GeneratedQuiz = generateQuiz(
        educationLevel = educationLevel,
        subject = subject,
        topic = topic,
        questionCount = questionCount,
        quizFormat = quizFormat,
    )
}
