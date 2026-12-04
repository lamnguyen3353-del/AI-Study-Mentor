package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AIService
import com.example.data.ai.CacheManager
import com.example.data.ai.LearningSupportAction
import com.example.data.firebase.GamificationEngine
import com.example.data.firebase.StudyRepository
import com.example.data.local.AppDatabase
import com.example.data.local.DailyUsageEntity
import com.example.data.local.FeedbackReportEntity
import com.example.data.local.PendingQuestionEntity
import com.example.data.model.ChatMessage
import com.example.data.model.EducationLevel
import com.example.data.model.ExplanationStyle
import com.example.data.model.GeneratedQuiz
import com.example.data.model.QuizAttempt
import com.example.data.model.QuizFormat
import com.example.data.model.QuizGrader
import com.example.data.model.StudyQuestion
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.util.AbuseFilter
import com.example.util.ImageQualityChecker
import com.example.util.NetworkUtils
import com.example.work.SyncWorker
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

sealed interface QuizSessionState {
    data object Idle : QuizSessionState
    data object Generating : QuizSessionState
    data class Active(
        val subject: String,
        val topic: String,
        val quiz: GeneratedQuiz,
        val currentIndex: Int = 0,
        val selectedAnswers: Map<Int, Int> = emptyMap(),
        val submittedTextAnswers: Map<Int, String> = emptyMap(),
    ) : QuizSessionState

    data class Completed(
        val subject: String,
        val topic: String,
        val quiz: GeneratedQuiz,
        val selectedAnswers: Map<Int, Int>,
        val submittedTextAnswers: Map<Int, String>,
        val correctCount: Int,
        val xpEarned: Long,
        val newlyUnlockedBadges: List<String>,
    ) : QuizSessionState

    data class Error(val message: String) : QuizSessionState
}

class StudyMentorViewModel(
    private val repository: StudyRepository,
    private val aiService: AIService,
    private val currentUserId: String,
    private val appContext: Context? = null,
    private val localDb: AppDatabase? = appContext?.let { AppDatabase.getInstance(it) },
    private val cacheManager: CacheManager? = localDb?.let { CacheManager(it.answerDao()) },
) : ViewModel() {

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    val profileState: StateFlow<UiState<UserProfile?>> =
        repository.observeProfile(currentUserId)
            .toUiStateFlow("Failed to load learner profile")

    private val remoteQuestionsFlow: Flow<List<StudyQuestion>> = repository.observeQuestions(currentUserId)

    private val localQuestionsFlow: Flow<List<StudyQuestion>> =
        localDb?.answerDao()?.observeQuestionsWithAnswers(currentUserId)?.map { rows ->
            rows.map { row ->
                val a = row.answer
                StudyQuestion(
                    id = row.question.questionId,
                    userId = row.question.userId,
                    subject = row.question.subject,
                    promptText = row.question.promptText,
                    hasPhoto = row.question.hasPhoto,
                    problemSummary = a?.problemSummary.orEmpty(),
                    answerMarkdown = a?.fullExplanation.orEmpty(),
                    steps = a?.stepsJson?.let { runCatching { jsonParser.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty(),
                    formulas = a?.formulasJson?.let { runCatching { jsonParser.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty(),
                    finalAnswer = a?.finalAnswer.orEmpty(),
                    bookmarked = a?.isBookmarked ?: false,
                    xpAwarded = a?.xpAwarded ?: 25L,
                    dayKey = row.question.dayKey,
                    isCached = a?.isCached ?: false,
                    difficulty = row.question.difficulty,
                    keyConcepts = a?.keyConcepts?.lines()?.filter { it.isNotBlank() }.orEmpty(),
                    commonMistakes = a?.commonMistakes?.lines()?.filter { it.isNotBlank() }.orEmpty(),
                )
            }
        } ?: flowOf(emptyList())

    // Offline-first merged history: Room + Cloud Firestore
    val questionsState: StateFlow<UiState<List<StudyQuestion>>> =
        combine(
            remoteQuestionsFlow.catch { emit(emptyList()) },
            localQuestionsFlow.catch { emit(emptyList()) },
        ) { remote, local ->
            val byId = linkedMapOf<String, StudyQuestion>()
            remote.forEach { q ->
                val key = q.id.ifBlank { q.promptText.hashCode().toString() }
                val localMatch = local.firstOrNull { it.id == q.id || it.promptText == q.promptText }
                byId[key] = q.copy(
                    isCached = localMatch?.isCached ?: false,
                    difficulty = localMatch?.difficulty.orEmpty(),
                    keyConcepts = localMatch?.keyConcepts.orEmpty(),
                    commonMistakes = localMatch?.commonMistakes.orEmpty(),
                )
            }
            local.forEach { q ->
                if (byId.values.none { it.id == q.id || it.promptText == q.promptText }) {
                    byId[q.id] = q
                }
            }
            byId.values.toList()
        }
            .toUiStateFlow("Failed to load question history")

    val pendingQuestionsState: StateFlow<List<PendingQuestionEntity>> =
        (localDb?.pendingQuestionDao()?.observePending(currentUserId) ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val todayUsageKey: String get() = "${currentUserId}_${GamificationEngine.todayKey()}"

    val dailyUsageCount: StateFlow<Int> =
        (localDb?.usageAndFeedbackDao()?.observeDailyCount(todayUsageKey)?.map { it ?: 0 } ?: flowOf(0))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val chatMessagesState: StateFlow<UiState<List<ChatMessage>>> =
        repository.observeChatMessages(currentUserId)
            .toUiStateFlow("Failed to load conversation history")

    val quizAttemptsState: StateFlow<UiState<List<QuizAttempt>>> =
        repository.observeQuizAttempts(currentUserId)
            .toUiStateFlow("Failed to load quiz progress")

    private val _selectedSubject = MutableStateFlow("Mathematics")
    val selectedSubject: StateFlow<String> = _selectedSubject.asStateFlow()

    private val _attachedImage = MutableStateFlow<Bitmap?>(null)
    val attachedImage: StateFlow<Bitmap?> = _attachedImage.asStateFlow()

    private val _imageQualityReport = MutableStateFlow<ImageQualityChecker.QualityReport?>(null)
    val imageQualityReport: StateFlow<ImageQualityChecker.QualityReport?> = _imageQualityReport.asStateFlow()

    private val _isAiThinking = MutableStateFlow(false)
    val isAiThinking: StateFlow<Boolean> = _isAiThinking.asStateFlow()

    private val _aiStatusLabel = MutableStateFlow("Thinking...")
    val aiStatusLabel: StateFlow<String> = _aiStatusLabel.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _quizState = MutableStateFlow<QuizSessionState>(QuizSessionState.Idle)
    val quizState: StateFlow<QuizSessionState> = _quizState.asStateFlow()

    init {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId) {
                repository.ensureInitialProfile(user)
            }
            if (appContext != null && NetworkUtils.isOnline(appContext)) {
                SyncWorker.enqueueWhenOnline(appContext)
            }
        }
    }

    private fun <T> Flow<T>.toUiStateFlow(fallbackError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackError, rootError)
                emit(UiState.Error(rootError.localizedMessage ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    fun selectSubject(subject: String) {
        _selectedSubject.value = subject
    }

    fun attachHomeworkImage(bitmap: Bitmap) {
        _attachedImage.value = bitmap
        _imageQualityReport.value = ImageQualityChecker.evaluate(bitmap)
    }

    fun dismissQualityWarning() {
        _imageQualityReport.value = null
    }

    fun clearAttachedImage() {
        _attachedImage.value = null
        _imageQualityReport.value = null
    }

    fun clearAiError() {
        _aiError.value = null
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun saveProfilePreferences(
        displayName: String,
        educationLevel: EducationLevel,
        subjects: List<String>,
        explanationStyle: ExplanationStyle,
        onboardingCompleted: Boolean = true,
    ) {
        viewModelScope.launch {
            val result = repository.updateProfilePreferences(
                userId = currentUserId,
                displayName = displayName,
                educationLevel = educationLevel,
                subjects = subjects,
                explanationStyle = explanationStyle,
                onboardingCompleted = onboardingCompleted,
            )
            result.onSuccess {
                if (subjects.isNotEmpty() && _selectedSubject.value !in subjects && _selectedSubject.value != "Auto-detect") {
                    _selectedSubject.value = subjects.first()
                }
                _statusBanner.value = "Study preferences saved."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to save profile."
            }
        }
    }

    fun sendStudyMessage(promptText: String) {
        val imageToUse = _attachedImage.value
        val trimmed = promptText.trim()
        if (_isAiThinking.value) return

        // 1. Abuse / spam screening before cache or AI call (TC08)
        val screening = AbuseFilter.screenPrompt(trimmed, hasImage = imageToUse != null)
        if (!screening.isAllowed) {
            _aiError.value = screening.warningReason ?: "Submission blocked by safety filter."
            return
        }

        val profile = (profileState.value as? UiState.Success)?.data ?: UserProfile(userId = currentUserId)
        val priorMessages = (chatMessagesState.value as? UiState.Success)?.data.orEmpty()
        val requestedSubject = _selectedSubject.value
        val effectiveUserText = trimmed.ifBlank { "Please solve the homework problem shown in this photo." }

        // 2. Offline Queue handling (TC12 / DF03)
        if (appContext != null && !NetworkUtils.isOnline(appContext)) {
            viewModelScope.launch {
                val queueId = UUID.randomUUID().toString()
                val savedPath = if (imageToUse != null) saveBitmapToCacheFile(imageToUse, queueId) else null
                localDb?.pendingQuestionDao()?.enqueue(
                    PendingQuestionEntity(
                        queueId = queueId,
                        userId = currentUserId,
                        subject = if (requestedSubject == "Auto-detect") "Mathematics" else requestedSubject,
                        promptText = effectiveUserText,
                        imagePath = savedPath,
                        createdAtMs = System.currentTimeMillis(),
                    )
                )
                _attachedImage.value = null
                _imageQualityReport.value = null
                SyncWorker.enqueueWhenOnline(appContext)
                _statusBanner.value = "Offline mode: question queued (#${queueId.take(6)}) and will auto-sync when online."
            }
            return
        }

        viewModelScope.launch {
            _isAiThinking.value = true
            _aiStatusLabel.value = if (imageToUse != null) "Analyzing homework photo..." else "Checking answer cache..."
            _aiError.value = null
            _attachedImage.value = null
            _imageQualityReport.value = null

            try {
                // 3. Cache & similar-question check (TC07 / DF02)
                val cacheHit = if (imageToUse == null) {
                    cacheManager?.lookup(
                        userId = currentUserId,
                        promptText = effectiveUserText,
                        subject = if (requestedSubject == "Auto-detect") "Mathematics" else requestedSubject,
                    )
                } else {
                    null
                }

                // 4. Daily AI Usage Allowance check when cache misses (F1 / Table 29)
                val usedToday = dailyUsageCount.value
                if (cacheHit == null && usedToday >= DAILY_AI_LIMIT) {
                    _aiError.value = "Daily limit reached ($DAILY_AI_LIMIT/$DAILY_AI_LIMIT AI calls). Review saved answers in Library or try again tomorrow."
                    return@launch
                }

                val userMsg = ChatMessage(
                    userId = currentUserId,
                    sessionId = "default",
                    role = "user",
                    subject = requestedSubject,
                    text = effectiveUserText,
                    hasImage = imageToUse != null,
                )
                repository.saveChatMessage(currentUserId, userMsg)

                val structured = if (cacheHit != null) {
                    _aiStatusLabel.value = "Found cached answer..."
                    cacheHit.answer
                } else {
                    _aiStatusLabel.value = if (imageToUse != null) "Solving homework photo..." else "Thinking through problem..."
                    val aiResult = aiService.ask(
                        profile = profile,
                        subject = requestedSubject,
                        userPrompt = effectiveUserText,
                        attachedImage = imageToUse,
                        priorMessages = priorMessages,
                        onFirstTokenReceived = {
                            _aiStatusLabel.value = "Formatting steps & formulas..."
                        },
                    )
                    // Increment daily usage counter only on fresh AI call
                    incrementDailyUsage()
                    aiResult
                }

                val resolvedSubject = structured.detectedSubject
                    .takeIf { it.isNotBlank() && requestedSubject == "Auto-detect" }
                    ?: if (requestedSubject == "Auto-detect") "General" else requestedSubject

                val questionId = UUID.randomUUID().toString()
                val xpAwarded = when {
                    cacheHit != null -> 5L
                    imageToUse != null -> 35L
                    else -> 25L
                }
                val todayKey = GamificationEngine.todayKey()

                // Persist to local Room cache + offline library
                cacheManager?.store(
                    questionId = questionId,
                    userId = currentUserId,
                    subject = resolvedSubject,
                    promptText = effectiveUserText,
                    hasPhoto = imageToUse != null,
                    dayKey = todayKey,
                    answer = structured,
                    isCached = cacheHit != null,
                    xpAwarded = xpAwarded,
                )

                val modelMsg = ChatMessage(
                    userId = currentUserId,
                    sessionId = "default",
                    role = "model",
                    subject = resolvedSubject,
                    text = structured.fullExplanation.ifBlank { structured.problemSummary },
                    hasImage = false,
                    steps = structured.steps,
                    formulas = structured.formulas,
                    finalAnswer = structured.finalAnswer,
                    bookmarked = false,
                    isCached = cacheHit != null,
                    difficulty = structured.detectedDifficulty,
                    keyConcepts = structured.keyConcepts,
                    commonMistakes = structured.commonMistakes,
                )
                repository.saveChatMessage(currentUserId, modelMsg)

                val studyQuestion = StudyQuestion(
                    id = questionId,
                    userId = currentUserId,
                    subject = resolvedSubject,
                    promptText = effectiveUserText,
                    hasPhoto = imageToUse != null,
                    problemSummary = structured.problemSummary,
                    answerMarkdown = structured.fullExplanation.ifBlank { structured.finalAnswer },
                    steps = structured.steps,
                    formulas = structured.formulas,
                    finalAnswer = structured.finalAnswer,
                    explanationStyle = profile.styleEnum.name,
                    bookmarked = false,
                    xpAwarded = xpAwarded,
                    dayKey = todayKey,
                )
                val badgeResult = repository.recordStudySolved(
                    userId = currentUserId,
                    currentProfile = profile,
                    question = studyQuestion,
                )
                badgeResult.onSuccess { unlocked ->
                    _statusBanner.value = when {
                        unlocked.isNotEmpty() -> "+$xpAwarded XP earned! Unlocked badge: ${unlocked.joinToString()}"
                        cacheHit != null -> "Returned cached answer (0 AI quota used) • +$xpAwarded XP"
                        else -> "+$xpAwarded XP earned! Solution saved to Library."
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI study call timed out", e)
                _aiError.value = "AI Mentor timed out while solving. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI study call failed", e)
                _aiError.value = e.localizedMessage ?: "Failed to reach AI Mentor. Please try again."
            } finally {
                _isAiThinking.value = false
            }
        }
    }

    fun requestLearningSupport(action: LearningSupportAction, answerMessage: ChatMessage) {
        if (_isAiThinking.value) return
        val profile = (profileState.value as? UiState.Success)?.data ?: UserProfile(userId = currentUserId)
        val messages = (chatMessagesState.value as? UiState.Success)?.data.orEmpty()
        val msgIndex = messages.indexOfFirst { it.id == answerMessage.id && it.id.isNotBlank() }
        val originalPrompt = if (msgIndex > 0) messages[msgIndex - 1].text else answerMessage.text

        viewModelScope.launch {
            if (dailyUsageCount.value >= DAILY_AI_LIMIT) {
                _aiError.value = "Daily limit reached ($DAILY_AI_LIMIT/$DAILY_AI_LIMIT AI calls)."
                return@launch
            }
            _isAiThinking.value = true
            _aiStatusLabel.value = "Generating ${action.label}..."
            _aiError.value = null
            try {
                repository.saveChatMessage(
                    currentUserId,
                    ChatMessage(
                        userId = currentUserId,
                        role = "user",
                        subject = answerMessage.subject,
                        text = "[${action.label}] Please provide: ${action.label.lowercase()}",
                    )
                )
                val supportText = aiService.generateLearningSupport(
                    action = action,
                    profile = profile,
                    subject = answerMessage.subject,
                    originalPrompt = originalPrompt,
                    currentAnswerText = "${answerMessage.finalAnswer}\n${answerMessage.steps.joinToString("\n")}\n${answerMessage.text}",
                )
                incrementDailyUsage()
                repository.saveChatMessage(
                    currentUserId,
                    ChatMessage(
                        userId = currentUserId,
                        role = "model",
                        subject = answerMessage.subject,
                        text = supportText,
                        finalAnswer = "${action.label} Note",
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiError.value = e.localizedMessage ?: "Could not load ${action.label}."
            } finally {
                _isAiThinking.value = false
            }
        }
    }

    fun reportNotHelpful(message: ChatMessage) {
        viewModelScope.launch {
            localDb?.usageAndFeedbackDao()?.insertFeedback(
                FeedbackReportEntity(
                    userId = currentUserId,
                    questionId = message.id.ifBlank { message.text.hashCode().toString() },
                    comment = "Marked Not helpful by student",
                    createdAtMs = System.currentTimeMillis(),
                )
            )
            _statusBanner.value = "Feedback recorded. Tap Simpler or Another method for a clearer explanation."
        }
    }

    private suspend fun incrementDailyUsage() {
        val dao = localDb?.usageAndFeedbackDao() ?: return
        val current = dao.getDailyCount(todayUsageKey) ?: 0
        dao.upsertDailyUsage(
            DailyUsageEntity(
                usageKey = todayUsageKey,
                userId = currentUserId,
                dayKey = GamificationEngine.todayKey(),
                aiCallCount = current + 1,
            )
        )
    }

    private suspend fun saveBitmapToCacheFile(bitmap: Bitmap, queueId: String): String? =
        withContext(Dispatchers.IO) {
            val ctx = appContext ?: return@withContext null
            runCatching {
                val file = File(ctx.cacheDir, "pending_$queueId.jpg")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                file.absolutePath
            }.getOrNull()
        }

    fun toggleQuestionBookmark(question: StudyQuestion) {
        if (question.id.isBlank()) return
        viewModelScope.launch {
            localDb?.answerDao()?.updateBookmarkByQuestionId(question.id, !question.bookmarked)
            repository.toggleQuestionBookmark(
                userId = currentUserId,
                questionId = question.id,
                bookmarked = !question.bookmarked,
            )
        }
    }

    fun toggleChatBookmark(message: ChatMessage) {
        if (message.id.isBlank()) return
        viewModelScope.launch {
            repository.toggleChatBookmark(
                userId = currentUserId,
                messageId = message.id,
                bookmarked = !message.bookmarked,
            )
        }
    }

    fun deleteQuestion(questionId: String) {
        if (questionId.isBlank()) return
        viewModelScope.launch {
            localDb?.answerDao()?.deleteQuestionById(questionId)
            repository.deleteQuestion(currentUserId, questionId)
        }
    }

    fun clearChatSession() {
        val ids = (chatMessagesState.value as? UiState.Success)?.data
            ?.map { it.id }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.clearChatHistory(currentUserId, ids)
                .onSuccess { _statusBanner.value = "Started a fresh study chat." }
        }
    }

    fun generateQuiz(
        subject: String,
        topic: String,
        questionCount: Int,
        quizFormat: QuizFormat = QuizFormat.MIXED,
    ) {
        val profile = (profileState.value as? UiState.Success)?.data ?: UserProfile(userId = currentUserId)
        viewModelScope.launch {
            _quizState.value = QuizSessionState.Generating
            try {
                val quiz = aiService.generateQuiz(
                    educationLevel = profile.levelEnum,
                    subject = subject,
                    topic = topic,
                    questionCount = questionCount,
                    quizFormat = quizFormat,
                )
                _quizState.value = QuizSessionState.Active(
                    subject = subject,
                    topic = topic.ifBlank { "$subject Practice" },
                    quiz = quiz,
                    currentIndex = 0,
                    selectedAnswers = emptyMap(),
                    submittedTextAnswers = emptyMap(),
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Quiz generation timed out", e)
                _quizState.value = QuizSessionState.Error("Quiz generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quiz generation failed", e)
                _quizState.value = QuizSessionState.Error(
                    e.localizedMessage ?: "Failed to generate quiz."
                )
            }
        }
    }

    fun selectQuizOption(questionIndex: Int, optionIndex: Int) {
        val current = _quizState.value as? QuizSessionState.Active ?: return
        if (current.selectedAnswers.containsKey(questionIndex)) return
        _quizState.value = current.copy(
            selectedAnswers = current.selectedAnswers + (questionIndex to optionIndex)
        )
    }

    fun submitTextQuizAnswer(questionIndex: Int, answerText: String) {
        val current = _quizState.value as? QuizSessionState.Active ?: return
        if (current.submittedTextAnswers.containsKey(questionIndex)) return
        val trimmed = answerText.trim()
        if (trimmed.isBlank()) return
        _quizState.value = current.copy(
            submittedTextAnswers = current.submittedTextAnswers + (questionIndex to trimmed)
        )
    }

    fun advanceQuizQuestion() {
        val current = _quizState.value as? QuizSessionState.Active ?: return
        val nextIndex = current.currentIndex + 1
        if (nextIndex < current.quiz.questions.size) {
            _quizState.value = current.copy(currentIndex = nextIndex)
        } else {
            finishQuiz(current)
        }
    }

    private fun finishQuiz(active: QuizSessionState.Active) {
        val profile = (profileState.value as? UiState.Success)?.data ?: UserProfile(userId = currentUserId)
        val total = active.quiz.questions.size
        val correct = active.quiz.questions.indices.count { idx ->
            val q = active.quiz.questions[idx]
            if (q.isMcq) {
                active.selectedAnswers[idx] == q.correctIndex
            } else {
                QuizGrader.isTextAnswerCorrect(active.submittedTextAnswers[idx].orEmpty(), q)
            }
        }
        val xpEarned = (correct * 15L) + 20L + if (correct == total && total > 0) 25L else 0L

        viewModelScope.launch {
            val attempt = QuizAttempt(
                userId = currentUserId,
                subject = active.subject,
                topic = active.topic,
                educationLevel = profile.levelEnum.name,
                totalQuestions = total.toLong(),
                correctCount = correct.toLong(),
                xpEarned = xpEarned,
                dayKey = GamificationEngine.todayKey(),
            )
            val badgesResult = repository.recordQuizAttempt(
                userId = currentUserId,
                currentProfile = profile,
                attempt = attempt,
            )
            val unlocked = badgesResult.getOrDefault(emptyList())
            _quizState.value = QuizSessionState.Completed(
                subject = active.subject,
                topic = active.topic,
                quiz = active.quiz,
                selectedAnswers = active.selectedAnswers,
                submittedTextAnswers = active.submittedTextAnswers,
                correctCount = correct,
                xpEarned = xpEarned,
                newlyUnlockedBadges = unlocked,
            )
        }
    }

    fun resetQuiz() {
        _quizState.value = QuizSessionState.Idle
    }

    fun updateReminderSettings(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            repository.updateReminderSettings(currentUserId, enabled, hour, minute)
                .onSuccess {
                    _statusBanner.value = if (enabled) {
                        val formatted = String.format(Locale.US, "%02d:%02d", hour, minute)
                        "Daily study reminder scheduled for $formatted."
                    } else {
                        "Daily study reminders paused."
                    }
                }
        }
    }

    companion object {
        const val DAILY_AI_LIMIT = 20
        private const val TAG = "StudyMentorVM"
    }
}
