package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BadgeCatalog
import com.example.data.model.QuizFormat
import com.example.data.model.QuizGrader
import com.example.data.model.StudySubjects
import com.example.data.model.UserProfile
import com.example.ui.viewmodel.QuizSessionState

@Composable
fun QuizScreen(
    profile: UserProfile,
    quizState: QuizSessionState,
    recentTopics: List<Pair<String, String>> = emptyList(),
    onGenerateQuiz: (subject: String, topic: String, questionCount: Int, quizFormat: QuizFormat) -> Unit,
    onSelectOption: (questionIndex: Int, optionIndex: Int) -> Unit,
    onSubmitTextAnswer: (questionIndex: Int, answerText: String) -> Unit = { _, _ -> },
    onNextQuestion: () -> Unit,
    onResetQuiz: () -> Unit,
) {
    when (quizState) {
        is QuizSessionState.Idle -> {
            QuizSetupView(
                profile = profile,
                recentTopics = recentTopics,
                onStartQuiz = onGenerateQuiz,
            )
        }
        is QuizSessionState.Generating -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Crafting Your Practice Quiz...",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tailored to ${profile.levelEnum.displayName} with instant explanations.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        is QuizSessionState.Error -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Quiz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = quizState.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onResetQuiz) {
                    Text("Back to Quiz Setup")
                }
            }
        }
        is QuizSessionState.Active -> {
            QuizActiveView(
                state = quizState,
                onSelectOption = onSelectOption,
                onSubmitTextAnswer = onSubmitTextAnswer,
                onNextQuestion = onNextQuestion,
                onExit = onResetQuiz,
            )
        }
        is QuizSessionState.Completed -> {
            QuizCompletedView(
                state = quizState,
                onDone = onResetQuiz,
            )
        }
    }
}

@Composable
private fun QuizSetupView(
    profile: UserProfile,
    recentTopics: List<Pair<String, String>>,
    onStartQuiz: (subject: String, topic: String, questionCount: Int, quizFormat: QuizFormat) -> Unit,
) {
    val subjects = remember(profile.subjects) {
        (profile.subjects + StudySubjects.selectableSubjects).distinct()
    }
    var selectedSubject by remember(subjects) { mutableStateOf(subjects.firstOrNull() ?: "Mathematics") }
    var topicInput by remember { mutableStateOf("") }
    var questionCount by remember { mutableIntStateOf(5) }
    var selectedFormat by remember { mutableStateOf(QuizFormat.MIXED) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(MaterialTheme.shapes.large)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant,
                    MaterialTheme.shapes.large,
                ),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_quiz_banner),
                contentDescription = "Practice Quiz geometric illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
                    .fillMaxWidth()
                    .padding(14.dp),
            ) {
                Text(
                    text = "AI Practice Quizzes",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Multiple-choice, short-answer & fill-in-the-blank with instant grading",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (recentTopics.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Pick from Library",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recentTopics.forEach { (subject, summary) ->
                        AssistChip(
                            onClick = {
                                selectedSubject = subject
                                topicInput = summary
                            },
                            label = { Text("$subject: $summary") },
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Subject",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                subjects.forEach { subject ->
                    FilterChip(
                        selected = subject == selectedSubject,
                        onClick = { selectedSubject = subject },
                        label = { Text(subject) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier.testTag("quiz_subject_$subject"),
                    )
                }
            }
        }

        OutlinedTextField(
            value = topicInput,
            onValueChange = { topicInput = it.take(120) },
            label = { Text("Specific Topic (optional)") },
            placeholder = { Text("e.g., Derivatives, Newton's Laws, Stoichiometry") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quiz_topic_input"),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Question Format",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuizFormat.entries.forEach { format ->
                    FilterChip(
                        selected = selectedFormat == format,
                        onClick = { selectedFormat = format },
                        label = { Text(format.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ),
                        modifier = Modifier.testTag("quiz_format_${format.name}"),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Number of Questions",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(3, 5, 8).forEach { count ->
                    FilterChip(
                        selected = questionCount == count,
                        onClick = { questionCount = count },
                        label = { Text("$count Questions") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        modifier = Modifier.testTag("quiz_count_$count"),
                    )
                }
            }
        }

        Button(
            onClick = { onStartQuiz(selectedSubject, topicInput.trim(), questionCount, selectedFormat) },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("start_quiz_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Generate Practice Quiz", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun QuizActiveView(
    state: QuizSessionState.Active,
    onSelectOption: (Int, Int) -> Unit,
    onSubmitTextAnswer: (Int, String) -> Unit,
    onNextQuestion: () -> Unit,
    onExit: () -> Unit,
) {
    val question = state.quiz.questions[state.currentIndex]
    val selectedOption = state.selectedAnswers[state.currentIndex]
    val submittedText = state.submittedTextAnswers[state.currentIndex]
    var textDraft by remember(state.currentIndex) { mutableStateOf(submittedText.orEmpty()) }

    val isMcq = question.isMcq
    val isAnswered = if (isMcq) selectedOption != null else submittedText != null
    val total = state.quiz.questions.size
    val progress = (state.currentIndex + 1).toFloat() / total.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Question ${state.currentIndex + 1} of $total",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            OutlinedButton(onClick = onExit) {
                Text("Quit")
            }
        }

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(MaterialTheme.shapes.small),
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                val formatLabel = when (question.format) {
                    "SHORT_ANSWER" -> "Short Answer"
                    "FILL_IN_BLANK" -> "Fill in the Blank"
                    else -> "Multiple Choice"
                }
                Text(
                    text = "${state.subject} • $formatLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = question.questionText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        if (isMcq) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                question.options.forEachIndexed { idx, optionText ->
                    val isCorrectOption = idx == question.correctIndex
                    val isUserChoice = selectedOption == idx
                    val containerColor = when {
                        !isAnswered -> MaterialTheme.colorScheme.surfaceContainer
                        isCorrectOption -> MaterialTheme.colorScheme.tertiaryContainer
                        isUserChoice -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    }
                    val borderColor = when {
                        !isAnswered -> MaterialTheme.colorScheme.outlineVariant
                        isCorrectOption -> MaterialTheme.colorScheme.tertiary
                        isUserChoice -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = containerColor),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, borderColor, MaterialTheme.shapes.medium)
                            .clickable(enabled = !isAnswered) {
                                onSelectOption(state.currentIndex, idx)
                            }
                            .testTag("quiz_option_$idx"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${'A' + idx}.",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = optionText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (isAnswered && isCorrectOption) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Correct",
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                            } else if (isAnswered && isUserChoice) {
                                Icon(
                                    imageVector = Icons.Rounded.Cancel,
                                    contentDescription = "Incorrect",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = textDraft,
                    onValueChange = { if (!isAnswered) textDraft = it },
                    enabled = !isAnswered,
                    label = {
                        Text(
                            if (question.format == "FILL_IN_BLANK") "Fill in the blank..."
                            else "Write your short answer..."
                        )
                    },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quiz_text_answer_input"),
                )
                if (!isAnswered) {
                    Button(
                        onClick = { onSubmitTextAnswer(state.currentIndex, textDraft) },
                        enabled = textDraft.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("quiz_submit_text_button"),
                    ) {
                        Text("Check Answer")
                    }
                }
            }
        }

        if (isAnswered) {
            val isCorrect = if (isMcq) {
                selectedOption == question.correctIndex
            } else {
                QuizGrader.isTextAnswerCorrect(submittedText.orEmpty(), question)
            }
            Surface(
                color = if (isCorrect) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = if (isCorrect) "Correct! (+15 XP)" else "Explanation",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isCorrect) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.secondary,
                    )
                    if (!isMcq && !isCorrect && question.expectedTextAnswer.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Expected answer: ${question.expectedTextAnswer}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = question.explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Button(
                onClick = onNextQuestion,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("quiz_next_button"),
            ) {
                Text(
                    text = if (state.currentIndex == total - 1) "Finish & Claim XP" else "Next Question",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun QuizCompletedView(
    state: QuizSessionState.Completed,
    onDone: () -> Unit,
) {
    val total = state.quiz.questions.size.coerceAtLeast(1)
    val accuracyPct = (state.correctCount * 100) / total

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.size(84.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = "Quiz complete",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(44.dp),
                )
            }
        }

        Text(
            text = "Quiz Complete!",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "${state.subject} • ${state.topic}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatPill("Score", "${state.correctCount}/$total", MaterialTheme.colorScheme.primary)
                StatPill("Accuracy", "$accuracyPct%", MaterialTheme.colorScheme.tertiary)
                StatPill("Earned", "+${state.xpEarned} XP", MaterialTheme.colorScheme.secondary)
            }
        }

        if (state.newlyUnlockedBadges.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "New Achievement Unlocked!",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    state.newlyUnlockedBadges.forEach { id ->
                        val badge = BadgeCatalog.byId(id)
                        Text(
                            text = "• ${badge?.title ?: id}: ${badge?.description.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("quiz_done_button"),
        ) {
            Text("Take Another Quiz", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = accent,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
