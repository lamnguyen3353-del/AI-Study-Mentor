package com.example.ui.navigation

import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.ai.GeminiMentorService
import com.example.data.firebase.StudyRepository
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.security.PinLockManager
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.PinLockOverlay
import com.example.ui.auth.signOut
import com.example.ui.camera.HomeworkCameraScreen
import com.example.ui.camera.decodeScaledBitmapFromUri
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MentorChatScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ProgressScreen
import com.example.ui.screens.QuizScreen
import com.example.ui.viewmodel.StudyMentorViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable data object MentorRoute
@Serializable data object HistoryRoute
@Serializable data object QuizRoute
@Serializable data object ProgressRoute
@Serializable data object ProfileRoute
@Serializable data object CameraRoute

private data class TopLevelDestination(
    val route: Any,
    val label: String,
    val icon: ImageVector,
    val testTag: String,
)

private val topDestinations = listOf(
    TopLevelDestination(MentorRoute, "Ask", Icons.Rounded.AutoAwesome, "nav_mentor"),
    TopLevelDestination(HistoryRoute, "Library", Icons.Rounded.History, "nav_history"),
    TopLevelDestination(QuizRoute, "Practice", Icons.Rounded.Quiz, "nav_quiz"),
    TopLevelDestination(ProgressRoute, "Progress", Icons.Rounded.BarChart, "nav_progress"),
)

@Composable
fun StudyMentorApp() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        androidx.compose.runtime.key(uid) {
            AuthenticatedShell(currentUserId = uid)
        }
    }
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedShell(currentUserId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val pinManager = remember(context) { PinLockManager(context) }

    var isPinEnabled by remember(currentUserId) { mutableStateOf(pinManager.isPinEnabled(currentUserId)) }
    var isUnlocked by rememberSaveable(currentUserId) { mutableStateOf(!pinManager.isPinEnabled(currentUserId)) }
    var lockoutSeconds by remember(currentUserId) {
        mutableIntStateOf(pinManager.remainingLockoutSeconds(currentUserId))
    }

    LaunchedEffect(lockoutSeconds, isUnlocked) {
        if (!isUnlocked && lockoutSeconds > 0) {
            delay(1000L)
            lockoutSeconds = pinManager.remainingLockoutSeconds(currentUserId)
        }
    }

    if (isPinEnabled && !isUnlocked) {
        val isLocked = lockoutSeconds > 0
        val failedAttempts = pinManager.getFailedAttempts(currentUserId)
        PinLockOverlay(
            title = "Unlock AI Study Mentor",
            subtitle = "Enter your 4-digit security PIN to access your study workspace.",
            isLocked = isLocked,
            lockoutMessage = "Too many failed attempts. Try again in ${lockoutSeconds}s or sign out.",
            errorMessage = if (failedAttempts > 0) {
                val left = (PinLockManager.MAX_FAILED_ATTEMPTS - failedAttempts).coerceAtLeast(0)
                "Incorrect PIN. $left attempt${if (left == 1) "" else "s"} remaining before 30s lock."
            } else {
                "Incorrect PIN. Try again."
            },
            onPinSubmitted = { pin ->
                val ok = pinManager.verifyPin(currentUserId, pin)
                if (ok) {
                    isUnlocked = true
                    lockoutSeconds = 0
                } else {
                    lockoutSeconds = pinManager.remainingLockoutSeconds(currentUserId)
                }
                ok
            },
            onSignOutFallback = {
                pinManager.clearPin(currentUserId)
                isPinEnabled = false
                isUnlocked = true
                lockoutSeconds = 0
                signOut(credentialManager, scope)
            },
        )
        return
    }

    val viewModel: StudyMentorViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                StudyMentorViewModel(
                    repository = StudyRepository(db),
                    aiService = GeminiMentorService(),
                    currentUserId = currentUserId,
                    appContext = app,
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val questionsState by viewModel.questionsState.collectAsStateWithLifecycle()
    val pendingQuestions by viewModel.pendingQuestionsState.collectAsStateWithLifecycle()
    val dailyUsageCount by viewModel.dailyUsageCount.collectAsStateWithLifecycle()
    val chatState by viewModel.chatMessagesState.collectAsStateWithLifecycle()
    val quizAttemptsState by viewModel.quizAttemptsState.collectAsStateWithLifecycle()
    val selectedSubject by viewModel.selectedSubject.collectAsStateWithLifecycle()
    val attachedImage by viewModel.attachedImage.collectAsStateWithLifecycle()
    val imageQualityReport by viewModel.imageQualityReport.collectAsStateWithLifecycle()
    val isAiThinking by viewModel.isAiThinking.collectAsStateWithLifecycle()
    val aiStatusLabel by viewModel.aiStatusLabel.collectAsStateWithLifecycle()
    val aiError by viewModel.aiError.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val quizState by viewModel.quizState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    when (val pState = profileState) {
        is UiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = pState.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            return
        }
        is UiState.Success -> {
            val profile = pState.data ?: UserProfile(userId = currentUserId)
            if (!profile.onboardingCompleted) {
                OnboardingScreen(
                    initialProfile = profile,
                    onSaveProfile = { name, level, subjects, style ->
                        viewModel.saveProfilePreferences(
                            displayName = name,
                            educationLevel = level,
                            subjects = subjects,
                            explanationStyle = style,
                            onboardingCompleted = true,
                        )
                    },
                )
                return
            }

            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = navBackStackEntry?.destination
            val showChrome = currentDestination?.hasRoute(CameraRoute::class) != true &&
                currentDestination?.hasRoute(ProfileRoute::class) != true

            val photoPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                if (uri != null) {
                    decodeScaledBitmapFromUri(context, uri)?.let { bmp ->
                        viewModel.attachHomeworkImage(bmp)
                    }
                    if (currentDestination?.hasRoute(CameraRoute::class) == true) {
                        navController.popBackStack()
                    }
                }
            }

            val recentTopics = remember(questionsState) {
                val solved = (questionsState as? UiState.Success)?.data.orEmpty()
                solved.take(5).map { q ->
                    val label = q.problemSummary.ifBlank { q.promptText }.take(48)
                    q.subject to label
                }.distinct()
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavigationRail = maxWidth >= 600.dp

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        if (showChrome) {
                            TopAppBar(
                                title = {
                                    Text(
                                        text = "AI Study Mentor",
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                },
                                actions = {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = MaterialTheme.shapes.small,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.LocalFireDepartment,
                                                contentDescription = "Streak",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "${profile.currentStreak}d • ${profile.xpPoints} XP",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { navController.navigate(ProfileRoute) },
                                        modifier = Modifier.testTag("open_profile_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = "Profile & Security",
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.background,
                                ),
                            )
                        }
                    },
                    bottomBar = {
                        if (showChrome && !useNavigationRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                topDestinations.forEach { dest ->
                                    val selected = currentDestination?.hasRoute(dest.route::class) == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            navController.navigate(dest.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Icon(imageVector = dest.icon, contentDescription = dest.label)
                                        },
                                        label = { Text(dest.label) },
                                        modifier = Modifier.testTag(dest.testTag),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        if (showChrome && useNavigationRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Spacer(modifier = Modifier.weight(0.2f))
                                topDestinations.forEach { dest ->
                                    val selected = currentDestination?.hasRoute(dest.route::class) == true
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = {
                                            navController.navigate(dest.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Icon(imageVector = dest.icon, contentDescription = dest.label)
                                        },
                                        label = { Text(dest.label) },
                                        modifier = Modifier.testTag(dest.testTag),
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = MentorRoute,
                            modifier = Modifier.weight(1f),
                        ) {
                            composable<MentorRoute> {
                                MentorChatScreen(
                                    profile = profile,
                                    chatState = chatState,
                                    selectedSubject = selectedSubject,
                                    attachedImage = attachedImage,
                                    imageQualityReport = imageQualityReport,
                                    dailyUsageCount = dailyUsageCount,
                                    dailyUsageLimit = StudyMentorViewModel.DAILY_AI_LIMIT,
                                    isAiThinking = isAiThinking,
                                    aiStatusLabel = aiStatusLabel,
                                    aiError = aiError,
                                    onSelectSubject = viewModel::selectSubject,
                                    onOpenCamera = { navController.navigate(CameraRoute) },
                                    onPickGallery = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onClearAttachedImage = viewModel::clearAttachedImage,
                                    onDismissQualityWarning = viewModel::dismissQualityWarning,
                                    onSendMessage = viewModel::sendStudyMessage,
                                    onToggleBookmark = viewModel::toggleChatBookmark,
                                    onLearningSupport = viewModel::requestLearningSupport,
                                    onReportNotHelpful = viewModel::reportNotHelpful,
                                    onClearChat = viewModel::clearChatSession,
                                    onDismissError = viewModel::clearAiError,
                                )
                            }
                            composable<HistoryRoute> {
                                HistoryScreen(
                                    questionsState = questionsState,
                                    pendingQuestions = pendingQuestions,
                                    onToggleBookmark = viewModel::toggleQuestionBookmark,
                                    onDeleteQuestion = viewModel::deleteQuestion,
                                )
                            }
                            composable<QuizRoute> {
                                QuizScreen(
                                    profile = profile,
                                    quizState = quizState,
                                    recentTopics = recentTopics,
                                    onGenerateQuiz = viewModel::generateQuiz,
                                    onSelectOption = viewModel::selectQuizOption,
                                    onSubmitTextAnswer = viewModel::submitTextQuizAnswer,
                                    onNextQuestion = viewModel::advanceQuizQuestion,
                                    onResetQuiz = viewModel::resetQuiz,
                                )
                            }
                            composable<ProgressRoute> {
                                ProgressScreen(
                                    profile = profile,
                                    questionsState = questionsState,
                                    quizAttemptsState = quizAttemptsState,
                                )
                            }
                            composable<ProfileRoute> {
                                ProfileScreen(
                                    profile = profile,
                                    isPinEnabled = isPinEnabled,
                                    onSavePreferences = { name, level, subjects, style ->
                                        viewModel.saveProfilePreferences(name, level, subjects, style, true)
                                    },
                                    onUpdateReminder = viewModel::updateReminderSettings,
                                    onEnablePin = { pin ->
                                        val ok = pinManager.setPin(currentUserId, pin)
                                        if (ok) {
                                            isPinEnabled = true
                                            isUnlocked = true
                                        }
                                        ok
                                    },
                                    onDisablePin = {
                                        pinManager.clearPin(currentUserId)
                                        isPinEnabled = false
                                        isUnlocked = true
                                    },
                                    onSignOut = {
                                        signOut(credentialManager, scope)
                                    },
                                    onBack = { navController.popBackStack() },
                                )
                            }
                            composable<CameraRoute> {
                                HomeworkCameraScreen(
                                    onImageCaptured = { bmp ->
                                        viewModel.attachHomeworkImage(bmp)
                                        navController.popBackStack()
                                    },
                                    onPickFromGallery = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onClose = { navController.popBackStack() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
