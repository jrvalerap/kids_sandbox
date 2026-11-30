package com.petpal.app.ui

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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.app.ui.skins.SkinGraphics.Companion.INK
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.PersonalityTraits
import com.petpal.shared.domain.PetPhase
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Dibuja a Pipo con el aspecto [skin] del catálogo (lienzo de 200×200, ver docs/PETS_CATALOG.md).
 * La animación depende solo de (fase, emoción); el aspecto solo de los datos: cambiar de mascota
 * no toca la lógica. [animated] = false para miniaturas estáticas (selector de aspectos).
 */
@Composable
fun PetAvatar(
    skin: SkinGraphics,
    phase: PetPhase,
    emotion: Emotion,
    modifier: Modifier = Modifier,
    description: String = skin.skin.name.en,
    animated: Boolean = true,
) {
    // Los valores animados se leen DENTRO del Canvas (fase de dibujo): así cada frame solo
    // redibuja y no recompone (recomponer en cada frame creaba miles de objetos por segundo).
    // La personalidad cambia el movimiento en reposo (más inquieto, más tranquilo, con balanceo...).
    val traits = remember(skin.skin.id) { PersonalityTraits.of(skin.skin.petPersonality) }
    val busy = phase == PetPhase.SPEAKING || phase == PetPhase.SINGING
    val transition = rememberInfiniteTransition(label = "pet")
    val bobAnim = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(if (busy) 700 else traits.idleBobMillis, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "bob",
    )
    val cycleAnim = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "cycle",
    )

    var blink by remember { mutableStateOf(false) }
    if (animated) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(2200, 5200))
                blink = true; delay(130); blink = false
            }
        }
    }

    Canvas(modifier.semantics { contentDescription = description }) {
        val bob = if (animated) bobAnim.value else 0f
        val cycle = if (animated) cycleAnim.value else 0f
        val s = size.minDimension / SkinGraphics.SIZE
        translate((size.width - SkinGraphics.SIZE * s) / 2f, (size.height - SkinGraphics.SIZE * s) / 2f) {
            scale(s, s, pivot = Offset.Zero) {
                // Sombra del suelo (se encoge cuando la mascota sube).
                val shadowW = 116f * (1f - bob * 0.15f)
                drawOval(INK.copy(alpha = 0.08f), topLeft = Offset(100f - shadowW / 2f, 181f), size = Size(shadowW, 12f))
                if (phase == PetPhase.LISTENING) drawListeningRings(cycle)

                val sway = when {
                    phase == PetPhase.SINGING -> sin(cycle * 2f * PI.toFloat()) * 8f
                    // Balanceo suave en reposo (ida y vuelta con el rebote), según la personalidad.
                    !busy && traits.idleSway > 0f -> (bob - 0.5f) * 2f * traits.idleSway
                    else -> 0f
                }
                val bobHeight = if (busy) 7f else traits.idleBobHeight
                val squash = if (emotion == Emotion.SAD) 0.04f else 0.03f
                rotate(sway, pivot = Offset(100f, 182f)) {
                    translate(0f, -bob * bobHeight + if (emotion == Emotion.SAD) 3f else 0f) {
                        scale(1f + bob * squash, 1f - bob * squash, pivot = Offset(100f, 182f)) {
                            skin.behindFace.forEach { drawLayer(it.path, it.fill, it.stroke) }
                            translate(0f, skin.faceDy) {
                                drawFace(skin, phase, emotion, blink, cycle)
                            }
                            skin.front?.let { drawLayer(it.path, it.fill, it.stroke) }
                        }
                    }
                }
                if (phase == PetPhase.THINKING) drawThinkingDots(cycle)
                if (phase == PetPhase.SINGING) drawMusicNotes(cycle)
            }
        }
    }
}

private fun DrawScope.drawLayer(path: Path, fill: Color, stroke: Float?) {
    drawPath(path, fill)
    if (stroke != null) drawPath(path, INK, style = outlineStroke(stroke))
}

// Estilos y formas fijas, creados una sola vez (antes se creaban en cada frame).
private val STROKE_OUTLINE = roundStroke(SkinGraphics.OUTLINE)
private val STROKE_OUTLINE_THIN = roundStroke(SkinGraphics.OUTLINE_THIN)
private val STROKE4 = roundStroke(4f)
private val STROKE_RING = Stroke(3f)

private fun roundStroke(width: Float) = Stroke(width = width, join = StrokeJoin.Round, cap = StrokeCap.Round)

private fun outlineStroke(width: Float): Stroke = when (width) {
    SkinGraphics.OUTLINE -> STROKE_OUTLINE
    SkinGraphics.OUTLINE_THIN -> STROKE_OUTLINE_THIN
    else -> roundStroke(width)
}

private inline fun path(build: Path.() -> Unit): Path = Path().apply(build)

/** Ojo cerrado (parpadeo o canto) y ojo dormido, para cada ojo. */
private val EYE_CLOSED = arrayOf(80f, 120f).map { x -> path { moveTo(x - 11f, 110f); quadraticTo(x, 98f, x + 11f, 110f) } }
private val EYE_SLEEPY = arrayOf(80f, 120f).map { x -> path { moveTo(x - 10f, 108f); quadraticTo(x, 116f, x + 10f, 108f) } }
private val BROWS_SAD = path { moveTo(66f, 94f); quadraticTo(78f, 87f, 90f, 90f); moveTo(134f, 94f); quadraticTo(122f, 87f, 110f, 90f) }
private val BROW_CURIOUS = path { moveTo(110f, 88f); quadraticTo(120f, 82f, 132f, 88f) }
private val MOUTH_SING = path { moveTo(88f, 132f); quadraticTo(100f, 158f, 112f, 132f); close() }
private val MOUTH_SAD = path { moveTo(88f, 144f); quadraticTo(100f, 134f, 112f, 144f) }
private val MOUTH_SMILE = path { moveTo(86f, 134f); quadraticTo(93f, 144f, 100f, 136f); quadraticTo(107f, 144f, 114f, 134f) }
private val SING_RED = Color(0xFFC2453A)

/** Cara en coordenadas del catálogo: ojos en (80,108) y (120,108), boca en (100,136). */
private fun DrawScope.drawFace(skin: SkinGraphics, phase: PetPhase, emotion: Emotion, blink: Boolean, cycle: Float) {
    drawOval(skin.cheek.copy(alpha = 0.6f), topLeft = Offset(55f, 120f), size = Size(18f, 12f))
    drawOval(skin.cheek.copy(alpha = 0.6f), topLeft = Offset(127f, 120f), size = Size(18f, 12f))

    val singing = phase == PetPhase.SINGING
    val closed = blink || singing || emotion == Emotion.SLEEPY
    val sleepyEyes = emotion == Emotion.SLEEPY && !singing
    for (eye in 0..1) {
        val x = if (eye == 0) 80f else 120f
        if (closed) {
            drawPath(if (sleepyEyes) EYE_SLEEPY[eye] else EYE_CLOSED[eye], INK, style = STROKE4)
        } else {
            val rx = when (emotion) { Emotion.SURPRISED -> 15f; Emotion.EXCITED -> 14f; Emotion.SAD -> 11f; else -> 13f }
            val ry = rx + 2f
            drawOval(INK, topLeft = Offset(x - rx, 108f - ry), size = Size(rx * 2, ry * 2))
            drawCircle(Color.White, radius = 5f, center = Offset(x - 4f, 101f))
            drawCircle(Color.White, radius = 2f, center = Offset(x + 5f, 114f))
        }
    }
    if (emotion == Emotion.SAD && !singing) drawPath(BROWS_SAD, INK, style = STROKE4)
    if (emotion == Emotion.CURIOUS && !singing) drawPath(BROW_CURIOUS, INK, style = STROKE4)

    when {
        singing -> drawPath(MOUTH_SING, SING_RED)
        phase == PetPhase.SPEAKING -> {
            // Boca en movimiento pseudo-aleatorio mientras habla (el TTS nativo no da amplitud de audio).
            val open = 0.25f + 0.75f * abs(sin(cycle * 2f * PI.toFloat() * 3f) * sin(cycle * 2f * PI.toFloat() * 1.3f + 1f))
            drawOval(INK, topLeft = Offset(90f, 130f), size = Size(20f, 6f + 16f * open))
        }
        emotion == Emotion.SURPRISED -> drawOval(INK, topLeft = Offset(93f, 131f), size = Size(14f, 18f))
        emotion == Emotion.SAD -> drawPath(MOUTH_SAD, INK, style = STROKE4)
        emotion == Emotion.SLEEPY -> drawLine(INK, Offset(94f, 138f), Offset(106f, 138f), 4f, StrokeCap.Round)
        emotion == Emotion.CURIOUS -> drawOval(INK, topLeft = Offset(95f, 133f), size = Size(10f, 9f))
        else -> drawPath(MOUTH_SMILE, INK, style = STROKE4)
    }
}

private fun DrawScope.drawListeningRings(cycle: Float) {
    repeat(2) { i ->
        val t = (cycle + i * 0.5f) % 1f
        drawCircle(AVATAR_ACCENT.copy(alpha = (1f - t) * 0.45f), radius = 72f + t * 36f, center = Offset(100f, 112f), style = STROKE_RING)
    }
}

private fun DrawScope.drawThinkingDots(cycle: Float) {
    repeat(3) { i ->
        val lift = abs(sin((cycle * 2f * PI.toFloat()) - i * 0.6f)) * 6f
        drawCircle(INK.copy(alpha = 0.55f), radius = 5f, center = Offset(84f + i * 16f, 10f - lift))
    }
}

/** Notas musicales que suben y se desvanecen mientras canta. */
private fun DrawScope.drawMusicNotes(cycle: Float) {
    repeat(3) { i ->
        val t = (cycle + i / 3f) % 1f
        val x = if (i % 2 == 0) 22f + i * 4f else 172f
        val y = 92f - t * 60f
        val color = AVATAR_ACCENT.copy(alpha = (1f - t).coerceIn(0f, 1f))
        drawOval(color, topLeft = Offset(x - 7f, y - 5f), size = Size(14f, 10f))
        drawLine(color, Offset(x + 6f, y), Offset(x + 6f, y - 24f), 3f, StrokeCap.Round)
        drawLine(color, Offset(x + 6f, y - 24f), Offset(x + 14f, y - 18f), 3.5f, StrokeCap.Round)
    }
}

/** Color de los anillos de escucha y las notas (propio del avatar, igual en todos los temas). */
private val AVATAR_ACCENT = Color(0xFFFF7A59)
