package com.petpal.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.petpal.protocol.Emotion

object PetColors {
    val Background = Color(0xFFFFF6E9)
    val Ink = Color(0xFF3A2E2A)
    val Accent = Color(0xFFFF7A59)
    val AccentDark = Color(0xFFE0583A)
    val Bubble = Color(0xFFFFFFFF)
    val Soft = Color(0xFFFFE3CC)

    fun body(emotion: Emotion): Color = when (emotion) {
        Emotion.HAPPY -> Color(0xFFFFB347)
        Emotion.EXCITED -> Color(0xFFFF8C5A)
        Emotion.CURIOUS -> Color(0xFF7FC8A9)
        Emotion.SAD -> Color(0xFF8FB3E0)
        Emotion.SLEEPY -> Color(0xFFB9A7D9)
        Emotion.SURPRISED -> Color(0xFFFFD166)
        Emotion.NEUTRAL -> Color(0xFFF4A261)
    }
}

@Composable
fun PetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = PetColors.Accent,
            onPrimary = Color.White,
            background = PetColors.Background,
            surface = PetColors.Bubble,
            onSurface = PetColors.Ink,
            onBackground = PetColors.Ink,
        ),
        content = content,
    )
}
