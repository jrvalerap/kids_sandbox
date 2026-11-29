package com.petpal.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.petpal.app.resources.Res
import com.petpal.app.resources.pet_description
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.PetPhase
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Mascota dibujada con Canvas (sin assets) para el MVP. La interfaz es solo (fase, emoción):
 * más adelante se puede sustituir por una animación Rive/Lottie sin tocar el resto de la app.
 */
@Composable
fun PetAvatar(phase: PetPhase, emotion: Emotion, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "pet")
    val bob by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (phase == PetPhase.SPEAKING) 700 else 1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    val cycle by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "cycle",
    )
    val bodyColor by animateColorAsState(PetColors.body(emotion), label = "body")

    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5200))
            blink = true; delay(130); blink = false
        }
    }

    val description = stringResource(Res.string.pet_description)
    Canvas(modifier.semantics { contentDescription = description }) {
        val unit = size.minDimension / 10f
        val center = Offset(size.width / 2f, size.height / 2f + unit * 0.6f - bob * unit * 0.35f)
        val radius = unit * 3.2f

        if (phase == PetPhase.LISTENING) drawListeningRings(center, radius, cycle)

        // Sombra en el suelo
        drawOval(
            color = Color.Black.copy(alpha = 0.08f),
            topLeft = Offset(size.width / 2f - radius * (0.85f - bob * 0.1f), size.height / 2f + radius + unit * 1.1f),
            size = Size(radius * 2f * (0.85f - bob * 0.1f), unit * 0.6f),
        )
        // Orejas
        drawCircle(bodyColor, radius * 0.38f, center + Offset(-radius * 0.72f, -radius * 0.78f))
        drawCircle(bodyColor, radius * 0.38f, center + Offset(radius * 0.72f, -radius * 0.78f))
        drawCircle(Color.White.copy(alpha = 0.35f), radius * 0.2f, center + Offset(-radius * 0.72f, -radius * 0.78f))
        drawCircle(Color.White.copy(alpha = 0.35f), radius * 0.2f, center + Offset(radius * 0.72f, -radius * 0.78f))
        // Cuerpo (ligeramente aplastado al rebotar)
        drawOval(
            color = bodyColor,
            topLeft = center - Offset(radius * (1f + bob * 0.03f), radius * (1f - bob * 0.03f)),
            size = Size(radius * 2f * (1f + bob * 0.03f), radius * 2f * (1f - bob * 0.03f)),
        )
        drawOval(
            color = Color.White.copy(alpha = 0.25f),
            topLeft = center + Offset(-radius * 0.55f, -radius * 0.85f),
            size = Size(radius * 0.7f, radius * 0.4f),
        )
        // Mejillas
        drawCircle(Color(0xFFFF6F91).copy(alpha = 0.35f), radius * 0.16f, center + Offset(-radius * 0.6f, radius * 0.18f))
        drawCircle(Color(0xFFFF6F91).copy(alpha = 0.35f), radius * 0.16f, center + Offset(radius * 0.6f, radius * 0.18f))

        drawEyes(center, radius, emotion, blink || emotion == Emotion.SLEEPY, phase)
        drawMouth(center, radius, emotion, phase, cycle)

        if (phase == PetPhase.THINKING) drawThinkingDots(center, radius, cycle)
    }
}

private val Ink = Color(0xFF3A2E2A)

private fun DrawScope.drawEyes(center: Offset, r: Float, emotion: Emotion, closed: Boolean, phase: PetPhase) {
    val lookUp = if (phase == PetPhase.THINKING) -r * 0.08f else 0f
    listOf(-1f, 1f).forEach { side ->
        val eye = center + Offset(side * r * 0.36f, -r * 0.18f + lookUp)
        if (closed) {
            drawArc(Ink, 0f, 180f, false, topLeft = eye - Offset(r * 0.13f, r * 0.08f), size = Size(r * 0.26f, r * 0.16f), style = Stroke(r * 0.06f, cap = StrokeCap.Round))
        } else {
            val eyeR = if (emotion == Emotion.SURPRISED || emotion == Emotion.EXCITED) r * 0.17f else r * 0.14f
            drawCircle(Ink, eyeR, eye)
            drawCircle(Color.White, eyeR * 0.38f, eye + Offset(-eyeR * 0.3f, -eyeR * 0.35f))
            if (emotion == Emotion.SAD) {
                drawLine(Ink, eye + Offset(-side * r * 0.16f, -r * 0.26f), eye + Offset(side * r * 0.08f, -r * 0.32f), r * 0.05f, StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawMouth(center: Offset, r: Float, emotion: Emotion, phase: PetPhase, cycle: Float) {
    val mouth = center + Offset(0f, r * 0.3f)
    val stroke = Stroke(r * 0.07f, cap = StrokeCap.Round)
    if (phase == PetPhase.SPEAKING) {
        // Movimiento de boca pseudo-aleatorio mientras habla (sin datos de audio del TTS nativo).
        val open = 0.25f + 0.75f * abs(sin(cycle * 2f * PI.toFloat() * 3f) * sin(cycle * 2f * PI.toFloat() * 1.3f + 1f))
        drawOval(Ink, topLeft = mouth - Offset(r * 0.2f, r * 0.06f), size = Size(r * 0.4f, r * (0.1f + 0.28f * open)))
        return
    }
    when (emotion) {
        Emotion.SURPRISED -> drawOval(Ink, topLeft = mouth - Offset(r * 0.11f, r * 0.02f), size = Size(r * 0.22f, r * 0.26f))
        Emotion.SAD -> drawArc(Ink, 200f, 140f, false, topLeft = mouth + Offset(-r * 0.22f, r * 0.04f), size = Size(r * 0.44f, r * 0.3f), style = stroke)
        Emotion.SLEEPY -> drawLine(Ink, mouth + Offset(-r * 0.1f, r * 0.08f), mouth + Offset(r * 0.1f, r * 0.08f), r * 0.06f, StrokeCap.Round)
        Emotion.EXCITED, Emotion.HAPPY ->
            drawArc(Ink, 0f, 180f, true, topLeft = mouth - Offset(r * 0.24f, r * 0.12f), size = Size(r * 0.48f, r * 0.4f))
        else -> drawArc(Ink, 20f, 140f, false, topLeft = mouth - Offset(r * 0.2f, r * 0.15f), size = Size(r * 0.4f, r * 0.3f), style = stroke)
    }
}

private fun DrawScope.drawListeningRings(center: Offset, r: Float, cycle: Float) {
    repeat(2) { i ->
        val t = (cycle + i * 0.5f) % 1f
        drawCircle(PetColors.Accent.copy(alpha = (1f - t) * 0.45f), r * (1.1f + t * 0.6f), center, style = Stroke(r * 0.05f))
    }
}

private fun DrawScope.drawThinkingDots(center: Offset, r: Float, cycle: Float) {
    repeat(3) { i ->
        val lift = abs(sin((cycle * 2f * PI.toFloat()) - i * 0.6f)) * r * 0.12f
        drawCircle(Ink.copy(alpha = 0.55f), r * 0.07f, center + Offset((i - 1) * r * 0.26f, -r * 1.35f - lift))
    }
}
