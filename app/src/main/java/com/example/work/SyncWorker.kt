package com.example.work

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.ai.CacheManager
import com.example.data.ai.GeminiMentorService
import com.example.data.firebase.GamificationEngine
import com.example.data.firebase.StudyRepository
import com.example.data.local.AppDatabase
import com.example.data.model.ChatMessage
import com.example.data.model.StudyQuestion
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.firstOrNull
import java.io.File

/**
 * WorkManager worker that synchronizes offline queued questions in PENDING_QUESTIONS
 * once network connectivity is restored. Each item uses a unique queueId as the
 * Firestore/Room question ID so duplicate delivery is prevented (TC12, DF03).
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val currentUid = Firebase.auth.currentUser?.uid ?: return Result.success()
        val db = AppDatabase.getInstance(applicationContext)
        val pendingDao = db.pendingQuestionDao()
        val pendingList = pendingDao.getAllPending().filter { it.userId == currentUid }
        if (pendingList.isEmpty()) return Result.success()

        val firestoreDb = FirebaseFirestore.getInstance(
            applicationContext.getString(R.string.firestore_database_id)
        )
        val repository = StudyRepository(firestoreDb)
        val cacheManager = CacheManager(db.answerDao())
        val aiService = GeminiMentorService()
        val profile = repository.observeProfile(currentUid).firstOrNull()
            ?: UserProfile(userId = currentUid)

        for (item in pendingList) {
            try {
                val bitmap = item.imagePath?.let { path ->
                    val file = File(path)
                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                }

                val cachedHit = if (bitmap == null) {
                    cacheManager.lookup(currentUid, item.promptText, item.subject)
                } else {
                    null
                }

                val structured = cachedHit?.answer ?: aiService.ask(
                    profile = profile,
                    subject = item.subject,
                    userPrompt = item.promptText,
                    attachedImage = bitmap,
                    priorMessages = emptyList(),
                )

                val resolvedSubject = structured.detectedSubject.ifBlank { item.subject }
                val todayKey = GamificationEngine.todayKey()
                val xpAwarded = if (bitmap != null) 35L else 25L

                cacheManager.store(
                    questionId = item.queueId,
                    userId = currentUid,
                    subject = resolvedSubject,
                    promptText = item.promptText,
                    hasPhoto = bitmap != null,
                    dayKey = todayKey,
                    answer = structured,
                    isCached = cachedHit != null,
                    xpAwarded = xpAwarded,
                )

                repository.saveChatMessage(
                    currentUid,
                    ChatMessage(
                        userId = currentUid,
                        role = "user",
                        subject = resolvedSubject,
                        text = item.promptText,
                        hasImage = bitmap != null,
                    )
                )
                repository.saveChatMessage(
                    currentUid,
                    ChatMessage(
                        userId = currentUid,
                        role = "model",
                        subject = resolvedSubject,
                        text = structured.fullExplanation.ifBlank { structured.problemSummary },
                        steps = structured.steps,
                        formulas = structured.formulas,
                        finalAnswer = structured.finalAnswer,
                    )
                )
                repository.recordStudySolved(
                    userId = currentUid,
                    currentProfile = profile,
                    question = StudyQuestion(
                        userId = currentUid,
                        subject = resolvedSubject,
                        promptText = item.promptText,
                        hasPhoto = bitmap != null,
                        problemSummary = structured.problemSummary,
                        answerMarkdown = structured.fullExplanation.ifBlank { structured.finalAnswer },
                        steps = structured.steps,
                        formulas = structured.formulas,
                        finalAnswer = structured.finalAnswer,
                        explanationStyle = profile.styleEnum.name,
                        bookmarked = false,
                        xpAwarded = xpAwarded,
                        dayKey = todayKey,
                    ),
                )

                item.imagePath?.let { File(it).delete() }
                pendingDao.deleteByQueueId(item.queueId)
            } catch (e: Exception) {
                Log.w(TAG, "Failed syncing queued question ${item.queueId}", e)
                return Result.retry()
            }
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "SyncWorker"
        private const val UNIQUE_SYNC_WORK = "sync_pending_study_questions"

        fun enqueueWhenOnline(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_SYNC_WORK,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
