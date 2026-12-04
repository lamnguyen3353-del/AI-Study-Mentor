package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudyMentorDarkColorScheme = darkColorScheme(
    primary = ScholarCyan,
    onPrimary = OnScholarCyan,
    primaryContainer = ScholarCyanContainer,
    onPrimaryContainer = OnScholarCyanContainer,
    secondary = AmberGold,
    onSecondary = OnAmberGold,
    secondaryContainer = AmberGoldContainer,
    onSecondaryContainer = OnAmberGoldContainer,
    tertiary = MintEmerald,
    onTertiary = OnMintEmerald,
    tertiaryContainer = MintEmeraldContainer,
    onTertiaryContainer = OnMintEmeraldContainer,
    error = SoftRose,
    onError = OnSoftRose,
    errorContainer = SoftRoseContainer,
    onErrorContainer = OnSoftRoseContainer,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = MidnightSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightSurface,
    surfaceContainerHigh = SlateSurfaceHigh,
    surfaceContainerHighest = IndigoSurfaceHighest,
    outline = OutlineSubtle,
    outlineVariant = OutlineVariantSubtle,
)

private val StudyMentorShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun StudyMentorTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = StudyMentorDarkColorScheme,
        typography = AppTypography,
        shapes = StudyMentorShapes,
        content = content,
    )
}
