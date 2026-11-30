package com.petpal.app.ui.games

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.petpal.app.ui.skins.SkinGraphics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Gestos de las manos de la mascota durante un juego. */
enum class HandGesture { IDLE, CALL, CLAP, RELOAD, SHOOT, BLOCK, REFLECT, WIN, LOSE }

/**
 * Manos flotantes estilo dibujo animado que se superponen a [com.petpal.app.ui.PetAvatar]
 * (mismo lienzo de 200×200 centrado). Los aspectos del catálogo no tienen brazos, así que
 * las manos «flotan» a los lados del cuerpo. Sin armas: disparar es señalar con el dedo y un «¡pum!».
 */
@Composable
fun PetHands(gesture: HandGesture, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "hands")
    val cycle by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "handsCycle",
    )
    val (leftTarget, rightTarget) = basePositions(gesture)
    val springSpec = spring<Offset>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
    val left by animateOffsetAsState(leftTarget, springSpec, label = "leftHand")
    val right by animateOffsetAsState(rightTarget, springSpec, label = "rightHand")

    Canvas(modifier) {
        val s = size.minDimension / SkinGraphics.SIZE
        translate((size.width - SkinGraphics.SIZE * s) / 2f, (size.height - SkinGraphics.SIZE * s) / 2f) {
            scale(s, s, pivot = Offset.Zero) {
                val wave = sin(cycle * 2f * PI.toFloat())
                when (gesture) {
                    HandGesture.IDLE -> {
                        drawMitten(left + Offset(0f, wave * 3f), color, -10f)
                        drawMitten(right + Offset(0f, -wave * 3f), color, 10f)
                    }
                    HandGesture.CALL -> {
                        drawMitten(left + Offset(wave * 6f, 0f), color, -25f + wave * 20f)
                        drawMitten(right + Offset(-wave * 6f, 0f), color, 25f - wave * 20f)
                    }
                    HandGesture.CLAP -> {
                        // Palmada: las manos se juntan delante de la barriga (el resorte da el rebote).
                        drawMitten(left, color, 30f)
                        drawMitten(right, color, -30f)
                    }
                    HandGesture.RELOAD -> {
                        drawMitten(left, color, -10f)
                        // La mano derecha gira y una bala dorada sube hasta ella.
                        val angle = cycle * 2f * PI.toFloat()
                        drawMitten(right + Offset(cos(angle) * 10f, sin(angle) * 10f), color, cycle * 360f)
                        val rise = (cycle * 30f)
                        drawBullet(right + Offset(0f, 34f - rise), alpha = 1f - cycle)
                    }
                    HandGesture.SHOOT -> {
                        drawMitten(left, color, -10f)
                        drawPointingHand(right, color)
                        val pulse = 0.8f + 0.25f * sin(cycle * 4f * PI.toFloat())
                        drawBurst(right + Offset(22f, -8f), 11f * pulse)
                    }
                    HandGesture.BLOCK -> {
                        drawShield(Offset(100f, 160f), wobble = wave * 2f)
                        drawMitten(left, color, -30f)
                        drawMitten(right, color, 30f)
                    }
                    HandGesture.REFLECT -> {
                        drawMirror(Offset(100f, 158f), shine = cycle)
                        drawMitten(left, color, -40f)
                        drawMitten(right, color, 40f)
                    }
                    HandGesture.WIN -> {
                        val hop = kotlin.math.abs(wave) * 8f
                        drawMitten(left + Offset(0f, -hop), color, -20f)
                        drawMitten(right + Offset(0f, -hop), color, 20f)
                    }
                    HandGesture.LOSE -> {
                        drawMitten(left + Offset(0f, wave * 1.5f), color, -60f)
                        drawMitten(right + Offset(0f, wave * 1.5f), color, 60f)
                    }
                }
            }
        }
    }
}

/** Posición base de cada mano (coordenadas del lienzo de 200×200). */
private fun basePositions(gesture: HandGesture): Pair<Offset, Offset> = when (gesture) {
    HandGesture.IDLE -> Offset(30f, 140f) to Offset(170f, 140f)
    HandGesture.CALL -> Offset(22f, 92f) to Offset(178f, 92f)
    HandGesture.CLAP -> Offset(89f, 152f) to Offset(111f, 152f)
    HandGesture.RELOAD -> Offset(30f, 142f) to Offset(168f, 138f)
    HandGesture.SHOOT -> Offset(30f, 142f) to Offset(176f, 112f)
    HandGesture.BLOCK -> Offset(72f, 160f) to Offset(128f, 160f)
    HandGesture.REFLECT -> Offset(76f, 170f) to Offset(124f, 170f)
    HandGesture.WIN -> Offset(26f, 66f) to Offset(174f, 66f)
    HandGesture.LOSE -> Offset(40f, 172f) to Offset(160f, 172f)
}

private val INK = SkinGraphics.INK

/** Manopla redonda con pulgar. */
private fun DrawScope.drawMitten(center: Offset, color: Color, degrees: Float) {
    rotate(degrees, pivot = center) {
        val thumb = center + Offset(-11f, -4f)
        drawCircle(color, 6f, thumb)
        drawCircle(INK, 6f, thumb, style = STROKE_3)
        drawCircle(color, 13f, center)
        drawCircle(INK, 13f, center, style = STROKE_4)
    }
}

/** Mano que señala con el dedo índice hacia la derecha. */
private fun DrawScope.drawPointingHand(center: Offset, color: Color) {
    val finger = Offset(center.x + 6f, center.y - 5f)
    drawRoundRect(color, finger, Size(18f, 8f), CornerRadius(4f))
    drawRoundRect(INK, finger, Size(18f, 8f), CornerRadius(4f), style = STROKE_3)
    drawCircle(color, 12f, center)
    drawCircle(INK, 12f, center, style = STROKE_4)
}

/** Estrella de «¡pum!» (amarilla, de dibujo animado). */
private fun DrawScope.drawBurst(center: Offset, radius: Float) {
    val points = 8
    val path = Path()
    for (i in 0 until points * 2) {
        val r = if (i % 2 == 0) radius else radius * 0.5f
        val a = (i * PI / points).toFloat()
        val p = Offset(center.x + cos(a) * r, center.y + sin(a) * r)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, Color(0xFFFFD84D))
    drawPath(path, Color(0xFFFF8C2A), style = STROKE_2_5)
}

/** Bala de juguete dorada. */
private fun DrawScope.drawBullet(center: Offset, alpha: Float) {
    val a = alpha.coerceIn(0f, 1f)
    drawRoundRect(Color(0xFFFFC93C).copy(alpha = a), center - Offset(4f, 7f), Size(8f, 14f), CornerRadius(4f))
    drawRoundRect(INK.copy(alpha = a), center - Offset(4f, 7f), Size(8f, 14f), CornerRadius(4f), style = STROKE_2)
}

/** Espejo reflector (óvalo plateado con un destello que lo recorre). */
private fun DrawScope.drawMirror(center: Offset, shine: Float) {
    val size = Size(52f, 40f)
    val topLeft = center - Offset(size.width / 2f, size.height / 2f)
    drawOval(Color(0xFFB98A4E), topLeft - Offset(4f, 4f), Size(size.width + 8f, size.height + 8f))
    drawOval(Color(0xFFE4F1F7), topLeft, size)
    drawOval(INK, topLeft - Offset(4f, 4f), Size(size.width + 8f, size.height + 8f), style = STROKE_3_5)
    val x = topLeft.x + 8f + shine * (size.width - 16f)
    drawLine(Color.White, Offset(x - 5f, center.y + 10f), Offset(x + 5f, center.y - 10f), strokeWidth = 4f)
    drawLine(Color.White.copy(alpha = 0.7f), Offset(x + 3f, center.y + 8f), Offset(x + 9f, center.y - 4f), strokeWidth = 2.5f)
}

/** Escudo redondo de madera con una estrella de sheriff. */
private fun DrawScope.drawShield(center: Offset, wobble: Float) {
    rotate(wobble, pivot = center) {
        drawCircle(Color(0xFF8FC9F0), 24f, center)
        drawCircle(INK, 24f, center, style = STROKE_4)
        drawCircle(Color(0xFFDFF1FC), 15f, center)
        drawBurst(center, 8f)
    }
}

// Trazos creados una sola vez (antes, uno nuevo en cada frame).
private val STROKE_2 = Stroke(2f)
private val STROKE_2_5 = Stroke(2.5f)
private val STROKE_3 = Stroke(3f)
private val STROKE_3_5 = Stroke(3.5f)
private val STROKE_4 = Stroke(4f)
