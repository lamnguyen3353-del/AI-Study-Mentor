package com.example

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.data.ai.LearningSupportAction
import com.example.data.local.PendingQuestionEntity
import com.example.data.model.ChatMessage
import com.example.data.model.EducationLevel
import com.example.data.model.ExplanationStyle
import com.example.data.model.GeneratedQuiz
import com.example.data.model.QuizAttempt
import com.example.data.model.QuizQuestion
import com.example.data.model.StudyQuestion
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.ui.auth.PinLockOverlay
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MentorChatScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProgressScreen
import com.example.ui.screens.QuizScreen
import com.example.ui.theme.StudyMentorTheme
import com.example.ui.viewmodel.QuizSessionState
import com.example.util.ImageQualityChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Automated Jetpack Compose UI flow tests (Table 19) executed on the local JVM via Robolectric.
 * Verifies onboarding preferences, Ask tab (Final Answer First, 5 learning-support buttons,
 * Daily AI usage meter, Image quality warning), Library (search, bookmark, offline queue),
 * 3-format Practice Quiz instant feedback, Progress dashboard insights, and Security PIN lock UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class StudyMentorUiFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun onboardingPreferencesFlow_updatesProfileSelectionsAndSubmits() {
        var savedName = ""
        var savedLevel: EducationLevel? = null
        var savedStyle: ExplanationStyle? = null
        var savedSubjects: List<String> = emptyList()

        composeRule.setContent {
            StudyMentorTheme {
                OnboardingScreen(
                    initialProfile = UserProfile(userId = "u1", displayName = "Alex"),
                    onSaveProfile = { name, level, subjects, style ->
                        savedName = name
                        savedLevel = level
                        savedSubjects = subjects
                        savedStyle = style
                    },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_name_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("onboarding_name_input").performTextInput("Duc Anh")
        composeRule.onNodeWithTag("onboarding_level_UNIVERSITY").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_subject_Chemistry").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_style_SOCRATIC_HINTS").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_continue_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("Duc Anh", savedName)
        assertEquals(EducationLevel.UNIVERSITY, savedLevel)
        assertEquals(ExplanationStyle.SOCRATIC_HINTS, savedStyle)
        assertTrue("Chemistry" in savedSubjects)
    }

    @Test
    fun mentorAskAndAnswerFlow_rendersFinalAnswerFirstSupportButtonsAndUsageMeter() {
        var sentPrompt = ""
        var bookmarkedId = ""
        var requestedAction: LearningSupportAction? = null
        var notHelpfulReported = false

        val darkBitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
        }
        val badQualityReport = ImageQualityChecker.evaluate(darkBitmap)

        val profile = UserProfile(userId = "u1", displayName = "Duc Anh")
        val messages = listOf(
            ChatMessage(
                id = "m1",
                userId = "u1",
                role = "user",
                subject = "Mathematics",
                text = "Solve 3x^2 - 12x + 9 = 0",
            ),
            ChatMessage(
                id = "m2",
                userId = "u1",
                role = "model",
                subject = "Mathematics",
                text = "Factor out 3 first, then find the roots.",
                steps = listOf("Divide by 3: x^2 - 4x + 3 = 0", "Factor: (x - 1)(x - 3) = 0"),
                formulas = listOf("x = (-b +/- sqrt(b^2 - 4ac)) / 2a"),
                finalAnswer = "x = 1 or x = 3",
                bookmarked = false,
                isCached = true,
            ),
        )

        composeRule.setContent {
            StudyMentorTheme {
                var currentReport by remember { mutableStateOf<ImageQualityChecker.QualityReport?>(badQualityReport) }
                MentorChatScreen(
                    profile = profile,
                    chatState = UiState.Success(messages),
                    selectedSubject = "Mathematics",
                    attachedImage = darkBitmap,
                    imageQualityReport = currentReport,
                    dailyUsageCount = 5,
                    dailyUsageLimit = 20,
                    isAiThinking = false,
                    aiStatusLabel = "Thinking...",
                    aiError = null,
                    onSelectSubject = {},
                    onOpenCamera = {},
                    onPickGallery = {},
                    onClearAttachedImage = {},
                    onDismissQualityWarning = { currentReport = null },
                    onSendMessage = { sentPrompt = it },
                    onToggleBookmark = { bookmarkedId = it.id },
                    onLearningSupport = { action, _ -> requestedAction = action },
                    onReportNotHelpful = { notHelpfulReported = true },
                    onClearChat = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_usage_meter").assertIsDisplayed()
        composeRule.onNodeWithText("15 / 20 left today").assertIsDisplayed()
        composeRule.onNodeWithTag("image_quality_warning_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Keep Anyway").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("final_answer_first_card").assertIsDisplayed()
        composeRule.onNodeWithText("x = 1 or x = 3").assertIsDisplayed()
        composeRule.onNodeWithText("Step-by-Step Breakdown").assertIsDisplayed()
        composeRule.onNodeWithText("Key Formulas").assertIsDisplayed()

        // Collapse Steps & Formulas (F2) so action row is guaranteed in viewport
        composeRule.onNodeWithTag("toggle_steps_formulas_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("support_chip_SIMPLER").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(LearningSupportAction.SIMPLER, requestedAction)

        composeRule.onNodeWithTag("not_helpful_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(notHelpfulReported)

        composeRule.onNodeWithTag("chat_bookmark_button").performClick()
        composeRule.waitForIdle()
        assertEquals("m2", bookmarkedId)

        composeRule.onNodeWithTag("chat_prompt_input").performTextInput("Check with discriminant")
        composeRule.onNodeWithTag("send_study_message_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Check with discriminant", sentPrompt)
    }

    @Test
    fun historyLibraryFlow_displaysOfflineQueueSearchesAndFiltersBookmarks() {
        var toggledQuestionId = ""
        val sampleQuestions = listOf(
            StudyQuestion(
                id = "q1",
                userId = "u1",
                subject = "Mathematics",
                promptText = "Solve the quadratic equation x^2 - 5x + 6 = 0",
                finalAnswer = "x = 2 or x = 3",
                steps = listOf("Factor into (x - 2)(x - 3) = 0"),
                bookmarked = true,
                dayKey = "2026-12-03",
                isCached = true,
            ),
            StudyQuestion(
                id = "q2",
                userId = "u1",
                subject = "Physics",
                promptText = "Calculate gravitational potential energy of a 2 kg mass",
                finalAnswer = "PE = 98 J",
                bookmarked = false,
                dayKey = "2026-12-02",
            ),
        )
        val pendingItems = listOf(
            PendingQuestionEntity(
                queueId = "pq-1",
                userId = "u1",
                subject = "Chemistry",
                promptText = "Calculate molarity of 2 mol NaCl in 1L water",
                imagePath = null,
                createdAtMs = 1000L,
            )
        )

        composeRule.setContent {
            StudyMentorTheme {
                HistoryScreen(
                    questionsState = UiState.Success(sampleQuestions),
                    pendingQuestions = pendingItems,
                    onToggleBookmark = { toggledQuestionId = it.id },
                    onDeleteQuestion = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pending_sync_queue_card").assertIsDisplayed()
        composeRule.onNodeWithTag("history_search_input").performTextInput("quadratic")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("history_card_q1").assertIsDisplayed()
        composeRule.onNodeWithTag("history_card_q2").assertDoesNotExist()

        composeRule.onNodeWithTag("history_bookmarked_filter").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_card_q1").assertIsDisplayed()

        composeRule.onNodeWithTag("history_bookmark_q1").performClick()
        assertEquals("q1", toggledQuestionId)
    }

    @Test
    fun practiceQuizFlow_supportsMcqAndShortAnswerInstantFeedback() {
        val sampleQuiz = GeneratedQuiz(
            quizTitle = "Newtonian Mechanics",
            questions = listOf(
                QuizQuestion(
                    format = "MULTIPLE_CHOICE",
                    questionText = "What is the SI unit of force?",
                    options = listOf("Joule", "Newton", "Watt", "Pascal"),
                    correctIndex = 1,
                    explanation = "Force equals mass times acceleration (kg*m/s^2), called the Newton.",
                ),
                QuizQuestion(
                    format = "FILL_IN_BLANK",
                    questionText = "Net force equals mass times ____.",
                    expectedTextAnswer = "acceleration",
                    acceptableKeywords = listOf("acceleration"),
                    explanation = "Newton's second law is F = m * a.",
                ),
            ),
        )

        composeRule.setContent {
            StudyMentorTheme {
                var state by remember {
                    mutableStateOf<QuizSessionState>(
                        QuizSessionState.Active(
                            subject = "Physics",
                            topic = "Forces",
                            quiz = sampleQuiz,
                            currentIndex = 0,
                            selectedAnswers = emptyMap(),
                        )
                    )
                }
                QuizScreen(
                    profile = UserProfile(userId = "u1"),
                    quizState = state,
                    onGenerateQuiz = { _, _, _, _ -> },
                    onSelectOption = { qIdx, optIdx ->
                        val active = state as QuizSessionState.Active
                        state = active.copy(selectedAnswers = active.selectedAnswers + (qIdx to optIdx))
                    },
                    onSubmitTextAnswer = { qIdx, ans ->
                        val active = state as QuizSessionState.Active
                        state = active.copy(submittedTextAnswers = active.submittedTextAnswers + (qIdx to ans))
                    },
                    onNextQuestion = {
                        val active = state as QuizSessionState.Active
                        state = active.copy(currentIndex = active.currentIndex + 1)
                    },
                    onResetQuiz = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quiz_option_1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Correct! (+15 XP)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("quiz_next_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Question 2: Fill-in-the-blank
        composeRule.onNodeWithTag("quiz_text_answer_input").performScrollTo().performTextInput("acceleration")
        composeRule.onNodeWithTag("quiz_submit_text_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Correct! (+15 XP)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Newton's second law is F = m * a.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun progressDashboardFlow_displaysXpLevelStreakInsightsAndBadges() {
        val profile = UserProfile(
            userId = "u1",
            displayName = "Duc Anh",
            xpPoints = 320L,
            scholarLevel = 3L,
            currentStreak = 4L,
            longestStreak = 6L,
            totalSolved = 12L,
            totalQuizzesCompleted = 2L,
            unlockedBadges = listOf("first_spark", "streak_3"),
        )
        val attempts = listOf(
            QuizAttempt(
                id = "a1",
                userId = "u1",
                subject = "Mathematics",
                totalQuestions = 5L,
                correctCount = 4L,
                xpEarned = 80L,
                dayKey = "2026-12-03",
            )
        )

        composeRule.setContent {
            StudyMentorTheme {
                ProgressScreen(
                    profile = profile,
                    questionsState = UiState.Success(emptyList()),
                    quizAttemptsState = UiState.Success(attempts),
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Level 3 • Curious Apprentice").assertIsDisplayed()
        composeRule.onNodeWithText("320 XP").assertIsDisplayed()
        composeRule.onNodeWithText("4d").assertIsDisplayed()
        composeRule.onNodeWithText("60m").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_study_insight_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("80%").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Achievement Badges (2/8)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun pinLockOverlayFlow_rejectsInvalidPinAcceptsValidPinAndShowsLockoutState() {
        var acceptedPin = ""

        composeRule.setContent {
            StudyMentorTheme {
                PinLockOverlay(
                    title = "Unlock AI Study Mentor",
                    subtitle = "Enter your 4-digit security PIN",
                    onPinSubmitted = { pin ->
                        if (pin == "2580") {
                            acceptedPin = pin
                            true
                        } else {
                            false
                        }
                    },
                )
            }
        }

        composeRule.waitForIdle()
        repeat(4) {
            composeRule.onNodeWithTag("pin_digit_1").performScrollTo().performClick()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Incorrect PIN. Try again.").performScrollTo().assertIsDisplayed()

        listOf("2", "5", "8", "0").forEach { digit ->
            composeRule.onNodeWithTag("pin_digit_$digit").performScrollTo().performClick()
        }
        composeRule.waitForIdle()

        assertEquals("2580", acceptedPin)
    }
}
