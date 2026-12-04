package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.EducationLevel
import com.example.data.model.ExplanationStyle
import com.example.data.model.QuizAttempt
import com.example.data.model.StudyQuestion
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class StudyRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun usersCollection() = db.collection("users")
    private fun questionsCollection(uid: String) = usersCollection().document(uid).collection("questions")
    private fun chatCollection(uid: String) = usersCollection().document(uid).collection("chatMessages")
    private fun quizCollection(uid: String) = usersCollection().document(uid).collection("quizAttempts")

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = usersCollection().document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.GET, docRef.path, uid)
                    throw error
                }
        )
    }

    suspend fun ensureInitialProfile(user: FirebaseUser): Result<Unit> {
        val docPath = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Signed-in user mismatch" }
            val docRef = usersCollection().document(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val initial = UserProfile(
                    userId = uid,
                    displayName = user.displayName?.takeIf { it.isNotBlank() } ?: "Scholar",
                    email = user.email.orEmpty(),
                    educationLevel = EducationLevel.HIGH_SCHOOL.name,
                    subjects = listOf("Mathematics", "Physics", "Computer Science"),
                    explanationStyle = ExplanationStyle.STEP_BY_STEP.name,
                    onboardingCompleted = false,
                )
                docRef.set(initial.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        userId: String,
        displayName: String,
        educationLevel: EducationLevel,
        subjects: List<String>,
        explanationStyle: ExplanationStyle,
        onboardingCompleted: Boolean = true,
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val safeName = displayName.trim().ifBlank { "Scholar" }.take(80)
            val safeSubjects = subjects.filter { it.isNotBlank() }.distinct().take(12)
                .ifEmpty { listOf("Mathematics") }
            usersCollection().document(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "educationLevel" to educationLevel.name,
                    "subjects" to safeSubjects,
                    "explanationStyle" to explanationStyle.name,
                    "onboardingCompleted" to onboardingCompleted,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateReminderSettings(
        userId: String,
        enabled: Boolean,
        hour: Int,
        minute: Int,
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            usersCollection().document(uid).update(
                mapOf(
                    "reminderEnabled" to enabled,
                    "reminderHour" to hour.coerceIn(0, 23).toLong(),
                    "reminderMinute" to minute.coerceIn(0, 59).toLong(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun observeQuestions(userId: String): Flow<List<StudyQuestion>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/questions"
        emitAll(
            questionsCollection(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StudyQuestion::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun recordStudySolved(
        userId: String,
        currentProfile: UserProfile,
        question: StudyQuestion,
    ): Result<List<String>> {
        val docPath = "users/$userId/questions"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val today = GamificationEngine.todayKey()
            val qRef = if (question.id.isNotBlank()) {
                questionsCollection(uid).document(question.id)
            } else {
                questionsCollection(uid).document()
            }
            val questionWithUid = question.copy(userId = uid, dayKey = today)
            qRef.set(questionWithUid.toCreateMap()).await()

            val (newStreak, newLongest) = GamificationEngine.computeUpdatedStreak(
                lastStudyDate = currentProfile.lastStudyDate,
                currentStreak = currentProfile.currentStreak,
                longestStreak = currentProfile.longestStreak,
                today = today,
            )
            val newTotalSolved = currentProfile.totalSolved + 1L
            val newXp = currentProfile.xpPoints + question.xpAwarded
            val newLevel = GamificationEngine.levelForXp(newXp)
            val newBadges = GamificationEngine.evaluateNewBadges(
                profile = currentProfile,
                newXp = newXp,
                newStreak = newStreak,
                newTotalSolved = newTotalSolved,
                newTotalQuizzes = currentProfile.totalQuizzesCompleted,
                usedPhoto = question.hasPhoto,
                perfectQuiz = false,
            )
            val allBadges = (currentProfile.unlockedBadges + newBadges).distinct().take(30)

            usersCollection().document(uid).update(
                mapOf(
                    "xpPoints" to newXp,
                    "scholarLevel" to newLevel,
                    "currentStreak" to newStreak,
                    "longestStreak" to newLongest,
                    "lastStudyDate" to today,
                    "totalSolved" to newTotalSolved,
                    "totalQuizzesCompleted" to currentProfile.totalQuizzesCompleted,
                    "unlockedBadges" to allBadges,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(newBadges)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleQuestionBookmark(
        userId: String,
        questionId: String,
        bookmarked: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/questions/$questionId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(questionId.isNotBlank()) { "Question ID cannot be blank" }
            questionsCollection(uid).document(questionId).update(
                mapOf(
                    "bookmarked" to bookmarked,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteQuestion(userId: String, questionId: String): Result<Unit> {
        val docPath = "users/$userId/questions/$questionId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(questionId.isNotBlank()) { "Question ID cannot be blank" }
            questionsCollection(uid).document(questionId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeChatMessages(userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/chatMessages"
        emitAll(
            chatCollection(uid)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun saveChatMessage(userId: String, message: ChatMessage): Result<String> {
        val docPath = "users/$userId/chatMessages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val ref = chatCollection(uid).document()
            ref.set(message.copy(userId = uid).toCreateMap()).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleChatBookmark(
        userId: String,
        messageId: String,
        bookmarked: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/chatMessages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(messageId.isNotBlank()) { "Message ID cannot be blank" }
            chatCollection(uid).document(messageId).update(
                mapOf(
                    "bookmarked" to bookmarked,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearChatHistory(userId: String, messageIds: List<String>): Result<Unit> {
        val docPath = "users/$userId/chatMessages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            if (messageIds.isEmpty()) return Result.success(Unit)
            messageIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    if (id.isNotBlank()) batch.delete(chatCollection(uid).document(id))
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeQuizAttempts(userId: String): Flow<List<QuizAttempt>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/quizAttempts"
        emitAll(
            quizCollection(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        QuizAttempt::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun recordQuizAttempt(
        userId: String,
        currentProfile: UserProfile,
        attempt: QuizAttempt,
    ): Result<List<String>> {
        val docPath = "users/$userId/quizAttempts"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val today = GamificationEngine.todayKey()
            val ref = quizCollection(uid).document()
            ref.set(attempt.copy(userId = uid, dayKey = today).toCreateMap()).await()

            val (newStreak, newLongest) = GamificationEngine.computeUpdatedStreak(
                lastStudyDate = currentProfile.lastStudyDate,
                currentStreak = currentProfile.currentStreak,
                longestStreak = currentProfile.longestStreak,
                today = today,
            )
            val newTotalQuizzes = currentProfile.totalQuizzesCompleted + 1L
            val newXp = currentProfile.xpPoints + attempt.xpEarned
            val newLevel = GamificationEngine.levelForXp(newXp)
            val isPerfect = attempt.totalQuestions > 0L && attempt.correctCount == attempt.totalQuestions
            val newBadges = GamificationEngine.evaluateNewBadges(
                profile = currentProfile,
                newXp = newXp,
                newStreak = newStreak,
                newTotalSolved = currentProfile.totalSolved,
                newTotalQuizzes = newTotalQuizzes,
                usedPhoto = false,
                perfectQuiz = isPerfect,
            )
            val allBadges = (currentProfile.unlockedBadges + newBadges).distinct().take(30)

            usersCollection().document(uid).update(
                mapOf(
                    "xpPoints" to newXp,
                    "scholarLevel" to newLevel,
                    "currentStreak" to newStreak,
                    "longestStreak" to newLongest,
                    "lastStudyDate" to today,
                    "totalSolved" to currentProfile.totalSolved,
                    "totalQuizzesCompleted" to newTotalQuizzes,
                    "unlockedBadges" to allBadges,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(newBadges)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun unwrapAndLog(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
