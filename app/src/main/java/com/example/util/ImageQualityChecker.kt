package com.example.util

import android.graphics.Bitmap
import kotlin.math.abs

/**
 * Checks homework photo resolution, brightness, and sharpness before upload/AI call
 * to prevent wasted AI calls on dark or blurry photos (DF01 / F3).
 */
object ImageQualityChecker {

    data class QualityReport(
        val isAcceptable: Boolean,
        val averageBrightness: Float,
        val edgeContrast: Float,
        val issues: List<String>,
    )

    fun evaluate(bitmap: Bitmap): QualityReport {
        val issues = mutableListOf<String>()

        if (bitmap.width < 120 || bitmap.height < 120) {
            issues.add("Photo resolution is too low (${bitmap.width}x${bitmap.height}). Please move closer or retake.")
        }

        val stepX = (bitmap.width / 24).coerceAtLeast(1)
        val stepY = (bitmap.height / 24).coerceAtLeast(1)

        var sumLuminance = 0.0
        var sumEdgeDiff = 0.0
        var sampleCount = 0

        var prevLum = -1.0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val lum = 0.299 * r + 0.587 * g + 0.114 * b
                sumLuminance += lum
                if (prevLum >= 0.0) {
                    sumEdgeDiff += abs(lum - prevLum)
                }
                prevLum = lum
                sampleCount++
                x += stepX
            }
            prevLum = -1.0
            y += stepY
        }

        val avgBrightness = if (sampleCount > 0) (sumLuminance / sampleCount).toFloat() else 0f
        val edgeContrast = if (sampleCount > 1) (sumEdgeDiff / (sampleCount - 1)).toFloat() else 0f

        if (avgBrightness < 38f) {
            issues.add("Photo is too dark. Turn on better lighting and retake the photo.")
        } else if (avgBrightness > 246f) {
            issues.add("Photo is overexposed/washed out. Reduce glare and keep the page flat.")
        }

        if (edgeContrast < 3.5f) {
            issues.add("Photo appears blurry or lacks text contrast. Keep your camera steady and focus on the question.")
        }

        return QualityReport(
            isAcceptable = issues.isEmpty(),
            averageBrightness = avgBrightness,
            edgeContrast = edgeContrast,
            issues = issues,
        )
    }
}
