package com.petpal.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import com.petpal.shared.domain.Reaction
import com.petpal.shared.domain.PersonalityOverlay
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.Animatable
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
import kotlin.math.cos
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Dibuja a Pipo con el aspecto [skin] del catálogo (lienzo de 200×200, ver docs/PETS_CATALOG.md).
 * La animación depende de (fase, emoción) y de la personalidad del aspecto (movimiento en reposo,
 * ver [PersonalityTraits]); el aspecto solo de los datos: cambiar de mascota no toca la lógica.
 * [animated] = false para miniaturas estáticas (selector de aspectos).
 *
 * [personalityDecor] = true (inicio y selector) añade el adorno de la personalidad (estrellas, «?»,
 * corazones…) y su reacción: al tocar la mascota, al empezar a responder y al marcarla en el selector.
 * Con «reducir movimiento» ([LocalReduceMotion]) no hay balanceo ni reacciones y el adorno queda fijo.
 */
@Composable
fun PetAvatar(
    skin: SkinGraphics,
    phase: PetPhase,
    emotion: Emotion,
    modifier: Modifier = Modifier,
    description: String = skin.skin.name.en,
    animated: Boolean = true,
    personalityDecor: Boolean = false,
) {
    // Los valores animados se leen DENTRO del Canvas (fase de dibujo): así cada frame solo
    // redibuja y no recompone (recomponer en cada frame creaba miles de objetos por segundo).
    val traits = remember(skin.skin.id) { PersonalityTraits.of(skin.skin.petPersonality) }
    val reduceMotion = LocalReduceMotion.current
    val moving = animated && !reduceMotion
    val busy = phase == PetPhase.SPEAKING || phase == PetPhase.SINGING
    val transition = rememberInfiniteTransition(label = "pet")
    // Al hablar o cantar: el rebote rápido de siempre (acompaña a la boca).
    val bobAnim = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    // En reposo: un ciclo lineal propio de la personalidad (los movimientos se calculan con seno).
    val idleAnim = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(traits.idle.periodMillis, easing = LinearEasing)),
        label = "idle",
    )
    val cycleAnim = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "cycle",
    )
    // El adorno aparece de vez en cuando (no todo el rato, para no distraer).
    val decorAnim = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(DECOR_PERIOD_MILLIS, easing = LinearEasing)),
        label = "decor",
    )

    // Reacción breve (0 → 1): al tocar, al empezar a responder y al marcarla en el selector.
    val reaction = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val react: () -> Unit = {
        if (moving && personalityDecor) {
            scope.launch {
                reaction.snapTo(0f)
                reaction.animateTo(1f, tween(Reaction.DURATION_MILLIS, easing = LinearEasing))
                reaction.snapTo(0f)
            }
        }
    }
    var lastPhase by remember { mutableStateOf(phase) }
    LaunchedEffect(phase) {
        if (phase == PetPhase.SPEAKING && lastPhase == PetPhase.THINKING) react()
        lastPhase = phase
    }
    LaunchedEffect(animated, skin.skin.id) { if (animated) react() }

    var blink by remember { mutableStateOf(false) }
    if (animated) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(2200, 5200))
                blink = true; delay(130); blink = false
            }
        }
    }

    // Tocar a la mascota es solo un gesto visual (no cambia el estado de la app): sin semántica de botón.
    val tapModifier = if (personalityDecor && moving) {
        Modifier.pointerInput(Unit) { detectTapGestures { react() } }
    } else {
        Modifier
    }

    Canvas(modifier.then(tapModifier).semantics { contentDescription = description }) {
        val bob = if (moving && busy) bobAnim.value else 0f
        val cycle = if (animated) cycleAnim.value else 0f
        // Pose en reposo (sin crear objetos por fotograma): ola de ida y vuelta y vaivén suave.
        val m = traits.idle
        val still = !moving || busy
        val angle = if (still) 0f else idleAnim.value * 2f * PI.toFloat()
        val wave = sin(angle) // -1..1
        val ease = 0.5f - 0.5f * cos(angle) // 0..1..0
        val poseLift = m.lift * (if (m.hops) abs(wave) else ease) // dos saltitos por ciclo o un vaivén
        val poseDx = m.swayX * wave
        val poseTilt = m.tiltDegrees * wave
        val poseScale = 1f + m.breathe * ease
        val r = if (moving) reaction.value else 0f
        val bump = sin(r * PI.toFloat()) // 0 → 1 → 0 durante la reacción
        val rx = traits.reaction
        val s = size.minDimension / SkinGraphics.SIZE
        translate((size.width - SkinGraphics.SIZE * s) / 2f, (size.height - SkinGraphics.SIZE * s) / 2f) {
            scale(s, s, pivot = Offset.Zero) {
                // Sombra del suelo (se encoge cuando la mascota sube).
                val up = bob * 7f + poseLift + rx.hop * bump
                val shadowW = 116f * (1f - (up / 7f).coerceIn(0f, 1.5f) * 0.12f)
                drawOval(INK.copy(alpha = 0.08f), topLeft = Offset(100f - shadowW / 2f, 181f), size = Size(shadowW, 12f))
                if (phase == PetPhase.LISTENING) drawListeningRings(cycle)
                if (personalityDecor && rx.halo && bump > 0f) drawWarmHalo(bump)

                val sway = if (phase == PetPhase.SINGING) {
                    sin(cycle * 2f * PI.toFloat()) * 8f
                } else {
                    poseTilt + rx.tiltDegrees * bump + rx.wiggleDegrees * sin(r * 4f * PI.toFloat()) * (1f - r)
                }
                val squash = (if (emotion == Emotion.SAD) 0.04f else 0.03f) * bob
                val grow = poseScale + rx.puff * bump
                rotate(sway, pivot = Offset(100f, 182f)) {
                    translate(poseDx, -up + if (emotion == Emotion.SAD) 3f else 0f) {
                        scale((1f + squash) * grow, (1f - squash) * grow, pivot = Offset(100f, 182f)) {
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
                // Adorno de la personalidad: en reposo o escuchando (las otras fases ya tienen el suyo).
                val overlay = traits.overlay
                val calmPhase = phase == PetPhase.IDLE || phase == PetPhase.LISTENING
                if (personalityDecor && overlay != null && (calmPhase || bump > 0f)) {
                    val alpha = if (moving) maxOf(decorAlpha(decorAnim.value), bump) else STATIC_DECOR_ALPHA
                    val rise = if (moving) maxOf(decorAnim.value / 0.4f, r).coerceIn(0f, 1f) else 0f
                    if (alpha > 0.01f) drawPersonalityOverlay(overlay, alpha, rise)
                }
            }
        }
    }
}

/** Ciclo del adorno: visible unos 2,4 s de cada 6 s, con entrada y salida suaves. */
private const val DECOR_PERIOD_MILLIS = 6000
private const val STATIC_DECOR_ALPHA = 0.85f
private fun decorAlpha(t: Float): Float = if (t < 0.4f) sin(t / 0.4f * PI.toFloat()) * 0.9f else 0f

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

// --- Adornos de personalidad (docs/design/personality/stitch-motion-spec.png) ---
// Formas en un espacio unidad (radio ≈ 1), creadas una sola vez y dibujadas con translate + scale.

private val SPARKLE = path {
    moveTo(0f, -1f); quadraticTo(0f, 0f, 1f, 0f); quadraticTo(0f, 0f, 0f, 1f)
    quadraticTo(0f, 0f, -1f, 0f); quadraticTo(0f, 0f, 0f, -1f); close()
}
private val HEART = path {
    moveTo(0f, 0.9f); cubicTo(-1.2f, 0f, -0.6f, -1f, 0f, -0.35f); cubicTo(0.6f, -1f, 1.2f, 0f, 0f, 0.9f); close()
}
private val QUESTION = path {
    moveTo(-0.5f, -0.45f); cubicTo(-0.5f, -1.1f, 0.6f, -1.1f, 0.5f, -0.45f); cubicTo(0.45f, -0.1f, 0f, -0.05f, 0f, 0.3f)
}
private val MOON = path {
    moveTo(0.2f, -1f); cubicTo(-0.9f, -0.9f, -0.9f, 0.9f, 0.2f, 1f); cubicTo(-0.35f, 0.6f, -0.35f, -0.6f, 0.2f, -1f); close()
}
private val LETTER_Z = path { moveTo(-0.5f, -0.5f); lineTo(0.5f, -0.5f); lineTo(-0.5f, 0.5f); lineTo(0.5f, 0.5f) }
private val UNIT_STROKE = Stroke(width = 0.26f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val UNIT_OUTLINE = Stroke(width = 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)

// Colores propios del avatar (iguales en todos los temas, como AVATAR_ACCENT).
private val DECOR_AMBER = Color(0xFFE8A317)
private val DECOR_COBALT = Color(0xFF005387)
private val DECOR_CLOUD = Color(0xFFCFE5FF)
private val DECOR_HEART = Color(0xFFE2566B)
private val DECOR_MOON = Color(0xFFF2C94C)
private val DECOR_GREEN = Color(0xFF1E7A5C)
private val DECOR_CONFETTI = arrayOf(Color(0xFFE2566B), DECOR_AMBER, DECOR_COBALT, DECOR_GREEN)
private val HALO_WARM = Color(0xFFFFC58A)

/** Forma unidad [shape] centrada en ([x], [y]) con radio [r]. */
private inline fun DrawScope.unit(x: Float, y: Float, r: Float, draw: DrawScope.() -> Unit) {
    translate(x, y) { scale(r, r, pivot = Offset.Zero) { draw() } }
}

/** Halo cálido que se desvanece (reacción de «tranquilo» y «soñador»). */
private fun DrawScope.drawWarmHalo(strength: Float) {
    drawCircle(HALO_WARM.copy(alpha = 0.35f * strength), radius = 86f + 10f * strength, center = Offset(100f, 115f))
}

/**
 * Adorno de la personalidad junto a la cabeza (arriba a la derecha, y uno pequeño a la izquierda).
 * [alpha] 0..1; [rise] 0..1 lo hace subir un poco (aparece flotando o en la reacción).
 */
private fun DrawScope.drawPersonalityOverlay(overlay: PersonalityOverlay, alpha: Float, rise: Float) {
    val a = alpha.coerceIn(0f, 1f)
    val dy = -14f * rise
    when (overlay) {
        PersonalityOverlay.SPARKLES -> {
            unit(166f, 44f + dy, 11f) { drawPath(SPARKLE, DECOR_AMBER.copy(alpha = a)) }
            unit(182f, 70f + dy, 6f) { drawPath(SPARKLE, DECOR_AMBER.copy(alpha = a * 0.8f)) }
            unit(32f, 62f + dy * 0.7f, 6f) { drawPath(SPARKLE, DECOR_AMBER.copy(alpha = a * 0.8f)) }
        }
        PersonalityOverlay.QUESTION -> {
            val r = 13f * (1f + 0.25f * rise)
            unit(168f, 44f + dy, r) {
                drawPath(QUESTION, DECOR_COBALT.copy(alpha = a), style = UNIT_STROKE)
                drawCircle(DECOR_COBALT.copy(alpha = a), radius = 0.15f, center = Offset(0f, 0.78f))
            }
        }
        PersonalityOverlay.CLOUD -> {
            val c = DECOR_CLOUD.copy(alpha = a)
            unit(162f + 6f * rise, 44f, 12f) {
                drawCircle(c, 0.7f, Offset(-0.7f, 0.2f)); drawCircle(c, 0.95f, Offset(0.1f, -0.15f)); drawCircle(c, 0.65f, Offset(0.9f, 0.25f))
                drawRect(c, topLeft = Offset(-0.7f, 0.2f), size = Size(1.6f, 0.65f))
            }
        }
        PersonalityOverlay.HEARTS -> {
            unit(166f, 46f + dy, 10f) { drawPath(HEART, DECOR_HEART.copy(alpha = a)) }
            unit(34f, 64f + dy * 1.3f, 7f) { drawPath(HEART, DECOR_HEART.copy(alpha = a * 0.85f)) }
        }
        PersonalityOverlay.COMPASS_STAR -> {
            unit(168f, 44f + dy * 0.5f, 13f * (1f + 0.2f * rise)) {
                drawPath(SPARKLE, DECOR_COBALT.copy(alpha = a))
                drawCircle(DECOR_AMBER.copy(alpha = a), radius = 0.22f, center = Offset.Zero)
            }
        }
        PersonalityOverlay.CONFETTI -> {
            for (i in 0..5) {
                val x = 150f + (i % 3) * 14f + if (i < 3) 0f else 7f
                val y = 36f + (i / 3) * 16f + dy * (0.6f + 0.1f * i)
                val color = DECOR_CONFETTI[i % DECOR_CONFETTI.size].copy(alpha = a)
                if (i % 2 == 0) {
                    drawCircle(color, radius = 3f, center = Offset(x, y))
                } else {
                    drawLine(color, Offset(x - 3f, y - 2f), Offset(x + 3f, y + 2f), 3f, StrokeCap.Round)
                }
            }
        }
        PersonalityOverlay.MOON -> {
            unit(166f, 44f + dy * 0.5f, 12f) {
                drawPath(MOON, DECOR_MOON.copy(alpha = a))
                drawPath(MOON, INK.copy(alpha = a * 0.5f), style = UNIT_OUTLINE)
            }
            unit(186f, 30f + dy, 5f) { drawPath(LETTER_Z, INK.copy(alpha = a * 0.6f), style = UNIT_STROKE) }
            unit(34f, 58f + dy * 0.6f, 5f) { drawPath(SPARKLE, DECOR_MOON.copy(alpha = a)) }
        }
        PersonalityOverlay.NOTES -> {
            val c = DECOR_GREEN.copy(alpha = a)
            drawNote(164f, 58f + dy, c)
            drawNote(34f, 72f + dy * 1.2f, c.copy(alpha = a * 0.8f))
        }
    }
}

/** Nota musical pequeña (cabeza, plica y corchete) con la cabeza en ([x], [y]). */
private fun DrawScope.drawNote(x: Float, y: Float, color: Color) {
    drawOval(color, topLeft = Offset(x - 6f, y - 4f), size = Size(12f, 9f))
    drawLine(color, Offset(x + 5f, y), Offset(x + 5f, y - 20f), 2.5f, StrokeCap.Round)
    drawLine(color, Offset(x + 5f, y - 20f), Offset(x + 12f, y - 15f), 3f, StrokeCap.Round)
}

/**
 * Icono de la personalidad para insignias (la misma forma que el adorno junto a la mascota), en un
 * solo color [color] del tema. Decorativo: la palabra de la insignia ya lo describe.
 */
@Composable
fun PersonalityIcon(overlay: PersonalityOverlay, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2.3f
        val c = Offset(size.width / 2f, size.height / 2f)
        unit(c.x, c.y, r) {
            when (overlay) {
                PersonalityOverlay.SPARKLES -> drawPath(SPARKLE, color)
                PersonalityOverlay.QUESTION -> {
                    translate(0f, -0.1f) {
                        drawPath(QUESTION, color, style = UNIT_STROKE)
                        drawCircle(color, radius = 0.15f, center = Offset(0f, 0.78f))
                    }
                }
                PersonalityOverlay.CLOUD -> {
                    drawCircle(color, 0.45f, Offset(-0.5f, 0.2f)); drawCircle(color, 0.6f, Offset(0.05f, -0.1f)); drawCircle(color, 0.42f, Offset(0.6f, 0.25f))
                    drawRect(color, topLeft = Offset(-0.5f, 0.2f), size = Size(1.1f, 0.47f))
                }
                PersonalityOverlay.HEARTS -> drawPath(HEART, color)
                PersonalityOverlay.COMPASS_STAR -> {
                    drawPath(SPARKLE, color)
                    drawCircle(Color.White.copy(alpha = 0.9f), radius = 0.2f, center = Offset.Zero)
                }
                PersonalityOverlay.CONFETTI -> {
                    drawCircle(color, 0.28f, Offset(-0.55f, -0.4f)); drawCircle(color, 0.28f, Offset(0.5f, -0.15f)); drawCircle(color, 0.28f, Offset(-0.1f, 0.55f))
                }
                PersonalityOverlay.MOON -> drawPath(MOON, color)
                PersonalityOverlay.NOTES -> {
                    drawOval(color, topLeft = Offset(-0.75f, 0.25f), size = Size(0.8f, 0.6f))
                    drawLine(color, Offset(-0.02f, 0.55f), Offset(-0.02f, -0.85f), 0.2f, StrokeCap.Round)
                    drawLine(color, Offset(-0.02f, -0.85f), Offset(0.55f, -0.45f), 0.24f, StrokeCap.Round)
                }
            }
        }
    }
}