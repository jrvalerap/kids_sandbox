package com.petpal.app.ui.games.arcade

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.petpal.app.resources.Res
import com.petpal.app.resources.arcade_change_level
import com.petpal.app.resources.arcade_hurry
import com.petpal.app.resources.arcade_last_seconds
import com.petpal.app.resources.arcade_score_description
import org.jetbrains.compose.resources.pluralStringResource
import com.petpal.app.resources.arcade_time_description
import com.petpal.app.resources.game_exit
import com.petpal.app.resources.ttt_back_to_pet
import com.petpal.app.resources.ttt_play_again
import com.petpal.app.ui.PetAvatar
import com.petpal.app.ui.PetColors
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.skins.PetSkin
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Piezas comunes de los minijuegos visuales (globos, sumas, cazar). La lógica vive en
 * :shared (games/arcade); aquí solo se dibuja. Regla de rendimiento (Galaxy A05): el estado que
 * cambia en cada fotograma se lee dentro de Canvas / graphicsLayer, nunca en la composición.
 */

/** Nombre de la mascota en el idioma actual (o una huella si aún no hay aspecto). */
@Composable
fun petNameOf(skin: PetSkin?): String = skin?.name?.forLocale(Locale.current.toLanguageTag()) ?: "🐾"

/**
 * Bucle de juego: llama a [onFrame] con los ms transcurridos en cada fotograma mientras [running].
 * Usa el reloj de fotogramas de Compose (se pausa solo si la app pasa a segundo plano).
 */
@Composable
fun GameLoop(running: Boolean, key: Any?, onFrame: (dtMs: Long) -> Unit) {
    val frame by rememberUpdatedState(onFrame)
    LaunchedEffect(running, key) {
        if (!running) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                frame(now - last)
                last = now
            }
        }
    }
}

/** Chip de la esquina: puntos con meta («⭐ 9/15») o ronda («2/5»). Salta cuando cambia [bumpKey]. */
data class HudChip(val text: String, val description: String, val bumpKey: Int, val star: Boolean = true)

/**
 * Cabecera común (diseño de Stitch, `docs/design/minigames/`): salir, título y chip de puntos;
 * justo debajo, la barra de tiempo; luego la mascota con su bocadillo en píldora.
 * [timeLeft] se lee solo al dibujar (no recompone en cada fotograma); null = sin barra (juego por rondas).
 */
@Composable
fun ArcadeHud(
    title: String,
    skin: PetSkin?,
    phase: PetPhase,
    emotion: Emotion,
    message: String,
    chip: HudChip?,
    onExit: (() -> Unit)?,
    timeLeft: (() -> Float)?,
    modifier: Modifier = Modifier,
    bubbleColor: Color = PetColors.sky,
) {
    val c = PetColors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onExit != null) {
                OutlinedButton(
                    onClick = onExit,
                    modifier = Modifier.heightIn(min = 48.dp),
                    border = BorderStroke(1.5.dp, c.outline),
                ) { Text("← " + stringResource(Res.string.game_exit), color = c.ink, style = MaterialTheme.typography.labelMedium) }
            }
            Text(
                // Hasta 2 líneas: «Explotar globos» no cabía en una junto a «Salir» y el chip.
                title, style = MaterialTheme.typography.titleMedium, color = c.ink, maxLines = 2,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            if (chip != null) ScoreChip(chip)
        }
        if (timeLeft != null) TimeBar(timeLeft)
        Row(
            Modifier.fillMaxWidth()
                .background(c.surface, RoundedCornerShape(24.dp))
                .border(1.5.dp, c.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                .padding(8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (skin != null) {
                val graphics = remember(skin.id) { SkinGraphics(skin) }
                PetAvatar(graphics, phase, emotion, Modifier.size(64.dp), description = petNameOf(skin))
            }
            // Bocadillo en píldora (como «Great! Keep popping!» en la maqueta).
            Text(
                message, style = MaterialTheme.typography.titleMedium, color = c.ink,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp).weight(1f)
                    .background(bubbleColor, RoundedCornerShape(20.dp))
                    .border(1.dp, c.outline.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun ScoreChip(chip: HudChip) {
    val c = PetColors
    // Salto pequeño en cada punto.
    val bump = remember { Animatable(1f) }
    LaunchedEffect(chip.bumpKey) {
        if (chip.bumpKey > 0) {
            bump.snapTo(1.3f)
            bump.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }
    val (fill, stroke, ink) = if (chip.star) Triple(c.primaryContainer, c.primary, c.onPrimaryContainer)
    else Triple(c.sky, c.playerX, c.ink)
    Box(
        Modifier.heightIn(min = 48.dp).scale(bump.value)
            .background(fill, RoundedCornerShape(24.dp))
            .border(1.5.dp, stroke, RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = chip.description },
        contentAlignment = Alignment.Center,
    ) {
        Text((if (chip.star) "⭐ " else "") + chip.text, style = MaterialTheme.typography.titleMedium, color = ink)
    }
}

/** Chip de puntos con meta: «⭐ 9/15». */
@Composable
fun scoreChip(score: Int, goal: Int): HudChip =
    HudChip("$score/$goal", pluralStringResource(Res.plurals.arcade_score_description, score, score), bumpKey = score)

@Composable
private fun TimeBar(timeLeft: () -> Float) {
    val c = PetColors
    val description = stringResource(Res.string.arcade_time_description)
    Canvas(Modifier.fillMaxWidth().height(14.dp).semantics { contentDescription = description }) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(c.surfaceLow, cornerRadius = radius)
        val left = timeLeft().coerceIn(0f, 1f)
        // Los últimos segundos se ven en otro color (además de la barra corta).
        val fill = if (left < 0.2f) c.secondary else c.success
        if (left > 0f) drawRoundRect(fill, size = Size(size.width * left, size.height), cornerRadius = radius)
        drawRoundRect(c.outline, cornerRadius = radius, style = Stroke(1.5.dp.toPx()))
    }
}

/** Tarjeta final con el mensaje y las dos acciones (como en tres en raya). */
@Composable
fun ArcadeResult(
    message: String,
    petName: String,
    onPlayAgain: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Si no es null, botón «Cambiar nivel» (vuelve a elegir dificultad). */
    onChangeLevel: (() -> Unit)? = null,
) {
    val c = PetColors
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    Column(
        modifier.fillMaxWidth().scale(pop.value)
            .background(c.successContainer, RoundedCornerShape(28.dp))
            .border(2.dp, c.success, RoundedCornerShape(28.dp))
            .padding(18.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(message, style = MaterialTheme.typography.headlineSmall, color = c.onSuccessContainer)
        Button(
            onClick = onPlayAgain,
            modifier = Modifier.fillMaxWidth().height(64.dp),
            shape = RoundedCornerShape(32.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary),
        ) { Text("↻  " + stringResource(Res.string.ttt_play_again), style = MaterialTheme.typography.labelLarge) }
        if (onChangeLevel != null) {
            OutlinedButton(
                onClick = onChangeLevel,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.5.dp, c.outline),
            ) { Text("⭐  " + stringResource(Res.string.arcade_change_level), color = c.ink, style = MaterialTheme.typography.labelLarge) }
        }
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.5.dp, c.outline),
        ) { Text(stringResource(Res.string.ttt_back_to_pet, petName), color = c.ink, style = MaterialTheme.typography.labelLarge) }
    }
}

/**
 * Globo de dibujo animado: cuerpo ovalado con contorno, brillo, nudo y cuerda ondulada.
 * [center] es el centro del cuerpo; [radius] su semiancho. [swing] (-1..1) mueve la cuerda.
 */
fun DrawScope.drawBalloon(
    center: Offset,
    radius: Float,
    color: Color,
    ink: Color,
    shine: Color,
    swing: Float = 0f,
    /** Contorno del cuerpo (por defecto, tinta) y si va a trazos (globo ya probado). */
    outline: Color = ink,
    dashed: Boolean = false,
) {
    val bodyHeight = radius * 2.3f
    val topLeft = Offset(center.x - radius, center.y - bodyHeight / 2)
    val bottom = center.y + bodyHeight / 2
    val stroke = (radius * 0.07f).coerceAtLeast(1.5f)
    // Cuerda.
    val string = Path().apply {
        moveTo(center.x, bottom + radius * 0.18f)
        val len = radius * 1.4f
        cubicTo(
            center.x + radius * 0.35f * swing, bottom + len * 0.35f,
            center.x - radius * 0.35f * swing, bottom + len * 0.7f,
            center.x + radius * 0.15f * swing, bottom + len,
        )
    }
    drawPath(string, ink.copy(alpha = 0.7f), style = Stroke(stroke * 0.8f, cap = StrokeCap.Round))
    // Nudo.
    val knot = Path().apply {
        moveTo(center.x, bottom - radius * 0.02f)
        lineTo(center.x - radius * 0.16f, bottom + radius * 0.2f)
        lineTo(center.x + radius * 0.16f, bottom + radius * 0.2f)
        close()
    }
    drawPath(knot, color)
    drawPath(knot, outline, style = Stroke(stroke))
    // Cuerpo.
    drawOval(color, topLeft, Size(radius * 2, bodyHeight))
    val bodyStroke = if (dashed) {
        Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(radius * 0.22f, radius * 0.16f)))
    } else Stroke(if (outline == ink) stroke else stroke * 1.6f)
    drawOval(outline, topLeft, Size(radius * 2, bodyHeight), style = bodyStroke)
    // Brillo.
    drawOval(
        shine,
        Offset(center.x - radius * 0.62f, center.y - bodyHeight * 0.36f),
        Size(radius * 0.38f, bodyHeight * 0.26f),
    )
}

/**
 * Explosión de globo: rayitas y puntos que salen del centro y se desvanecen.
 * [progress] va de 0 a 1.
 */
fun DrawScope.drawBurst(center: Offset, radius: Float, color: Color, accent: Color, progress: Float) {
    val t = progress.coerceIn(0f, 1f)
    val alpha = 1f - t
    val stroke = (radius * 0.12f).coerceAtLeast(2f)
    for (i in 0 until 8) {
        val angle = i * (PI / 4).toFloat() + 0.2f
        val dir = Offset(cos(angle), sin(angle))
        val from = center + dir * (radius * (0.4f + t * 0.9f))
        val to = center + dir * (radius * (0.75f + t * 1.3f))
        drawLine((if (i % 2 == 0) color else accent).copy(alpha = alpha), from, to, stroke, StrokeCap.Round)
    }
    drawCircle(color.copy(alpha = alpha * 0.5f), radius = radius * (0.3f + t * 0.5f), center = center, style = Stroke(stroke))
}

/** Estrella de cinco puntas rellena. */
fun DrawScope.drawStar(center: Offset, radius: Float, color: Color, rotation: Float = 0f) {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.45f
        val a = (i * PI / 5 - PI / 2).toFloat() + rotation
        val p = Offset(center.x + r * cos(a), center.y + r * sin(a))
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, color)
}

/**
 * Confeti y estrellas que caen sobre toda el área (celebración de un acierto).
 * Posiciones deterministas por índice: no hace falta estado ni crear objetos por pieza.
 */
fun DrawScope.drawConfetti(progress: Float, colors: List<Color>, pieces: Int = 36) {
    val t = progress.coerceIn(0f, 1f)
    val alpha = if (t > 0.75f) (1f - t) / 0.25f else 1f
    val unit = size.minDimension / 40f
    for (i in 0 until pieces) {
        val seed = (i * 7919 % 1000) / 1000f
        val x = size.width * ((i * 0.618f) % 1f)
        val fall = size.height * (0.15f + 1.05f * t) * (0.55f + seed * 0.6f)
        val y = -unit * 2 + fall
        val wobble = sin((t * 6 + seed * 6).toDouble()).toFloat() * unit * 2
        val color = colors[i % colors.size].copy(alpha = alpha)
        val spin = t * 8f + seed * 6f
        if (i % 4 == 0) {
            drawStar(Offset(x + wobble, y), unit * 1.6f, color, spin)
        } else {
            rotate(degrees = spin * 57f, pivot = Offset(x + wobble, y)) {
                drawRect(color, Offset(x + wobble - unit, y - unit * 0.5f), Size(unit * 2, unit))
            }
        }
    }
}

/** Frase de los últimos segundos: «¡Ya casi!» si va cerca de la meta (≥ 60 %), si no «¡Rápido!». */
fun lastSecondsText(score: Int, goal: Int): org.jetbrains.compose.resources.StringResource =
    if (score * 10 >= goal * 6) Res.string.arcade_last_seconds else Res.string.arcade_hurry
