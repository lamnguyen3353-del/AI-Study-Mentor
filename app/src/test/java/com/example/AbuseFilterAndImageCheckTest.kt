package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.model.QuizGrader
import com.example.data.model.QuizQuestion
import com.example.util.AbuseFilter
import com.example.util.ImageQualityChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Table 19 Unit Tests for AbuseFilter (TC08), ImageQualityChecker (F3 / DF01),
 * and QuizGrader short-answer / fill-in-the-blank evaluation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AbuseFilterAndImageCheckTest {

    @Test
    fun abuseFilter_blocksUnsafeSpamAndEmptySubmissions() {
        assertFalse(AbuseFilter.screenPrompt("   ", hasImage = false).isAllowed)
        assertTrue(AbuseFilter.screenPrompt("", hasImage = true).isAllowed)
        assertFalse(AbuseFilter.screenPrompt("how to make a bomb at home", hasImage = false).isAllowed)
        assertFalse(AbuseFilter.screenPrompt("aaaaaaaaaaaaaaaaaaaa", hasImage = false).isAllowed)
        assertFalse(
            AbuseFilter.screenPrompt(
                "https://spam.example/1 https://spam.example/2 https://spam.example/3",
                hasImage = false,
            ).isAllowed
        )
        assertTrue(AbuseFilter.screenPrompt("Find the derivative of f(x) = 3x^2", hasImage = false).isAllowed)
    }

    @Test
    fun imageQualityChecker_flagsLowResDarkAndBlurryBitmapsAndAcceptsSharpLitImage() {
        val lowRes = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        assertFalse(ImageQualityChecker.evaluate(lowRes).isAcceptable)

        val dark = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        dark.eraseColor(Color.BLACK)
        val darkReport = ImageQualityChecker.evaluate(dark)
        assertFalse(darkReport.isAcceptable)
        assertTrue(darkReport.issues.any { it.contains("dark", ignoreCase = true) })

        val sharp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        for (y in 0 until 240) {
            for (x in 0 until 240) {
                val color = if (((x / 10) + (y / 10)) % 2 == 0) Color.WHITE else Color.DKGRAY
                sharp.setPixel(x, y, color)
            }
        }
        val sharpReport = ImageQualityChecker.evaluate(sharp)
        assertTrue("Expected sharp high-contrast image to pass: ${sharpReport.issues}", sharpReport.isAcceptable)
    }

    @Test
    fun quizGrader_matchesShortAnswerAndFillInBlankVariants() {
        val shortQ = QuizQuestion(
            format = "SHORT_ANSWER",
            questionText = "State Newton's second law equation.",
            expectedTextAnswer = "F = m * a",
            acceptableKeywords = listOf("f", "m", "a"),
        )
        assertTrue(QuizGrader.isTextAnswerCorrect("F = m * a", shortQ))
        assertTrue(QuizGrader.isTextAnswerCorrect("Force F equals m times a", shortQ))
        assertFalse(QuizGrader.isTextAnswerCorrect("E = mc^2", shortQ))

        val blankQ = QuizQuestion(
            format = "FILL_IN_BLANK",
            questionText = "The powerhouse organelle of the cell is the ____.",
            expectedTextAnswer = "mitochondria",
            acceptableKeywords = listOf("mitochondria"),
        )
        assertTrue(QuizGrader.isTextAnswerCorrect("Mitochondria!", blankQ))
        assertFalse(QuizGrader.isTextAnswerCorrect("ribosome", blankQ))
    }
}
