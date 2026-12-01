package com.petpal.app.ui.games.arcade

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.petpal.app.resources.Res
import com.petpal.app.resources.arcade_cheer_1
import com.petpal.app.resources.arcade_cheer_2
import com.petpal.app.resources.arcade_cheer_3
import com.petpal.app.resources.balloons_end_try
import com.petpal.app.resources.balloons_end_won
import org.jetbrains.compose.resources.getPluralString
import com.petpal.app.resources.balloons_field
import com.petpal.app.resources.balloons_start
import com.petpal.app.resources.balloons_title
import com.petpal.app.ui.PetColors
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.games.arcade.ArcadeLevel
import com.petpal.shared.games.arcade.BalloonPop
import com.petpal.shared.games.arcade.BalloonPopState
import com.petpal.shared.games.arcade.BalloonRules
import com.petpal.shared.skins.PetSkin
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.math.sin

/**
 * «Explotar globos»: los globos suben durante 45 s y el niño los toca para explotarlos.
 * La mascota anima desde arriba (frases cortas cada 5 globos y al final) y se emociona con cada
 * explosión. Al volver, la IA recibe `outcome` (meta alcanzada o buen intento) y `score`.
 */
@Composable
fun BalloonGame(
    skin: PetSkin?,
    level: ArcadeLevel,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome, Int?) -> Unit,
    onChangeLevel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var matchKey by remember { mutableIntStateOf(0) }
    val rules = remember(level) { BalloonRules.forLevel(level) }
    key(matchKey) {
        BalloonMatch(skin, rules, phase, say, playSound, onFinished, onPlayAgain = { matchKey++ }, onChangeLevel, modifier)
    }
}

@Composable
private fun BalloonMatch(
    skin: PetSkin?,
    rules: BalloonRules,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome, Int?) -> Unit,
    onPlayAgain: () -> Unit,
    onChangeLevel: () -> Unit,
    modifier: Modifier,
) {
    val c = PetColors
    val currentSay by rememberUpdatedState(say)
    val petName = petNameOf(skin)

    // El estado cambia en cada fotograma: solo se lee en el Canvas o mediante derivedStateOf.
    var game by remember { mutableStateOf<BalloonPopState?>(null) }
    val score by remember { derivedStateOf { game?.score ?: 0 } }
    val over by remember { derivedStateOf { game?.isOver == true } }
    val popping by remember { derivedStateOf { game?.pops?.isNotEmpty() == true } }
    val lastSeconds by remember { derivedStateOf { game?.let { !it.isOver && it.timeLeftFraction < 0.2f } == true } }
    val started by remember { derivedStateOf { game != null } }

    val startText = stringResource(Res.string.balloons_start)
    val cheers = listOf(
        stringResource(Res.string.arcade_cheer_1),
        stringResource(Res.string.arcade_cheer_2),
        stringResource(Res.string.arcade_cheer_3),
    )
    var message by remember { mutableStateOf(startText) }

    LaunchedEffect(Unit) { currentSay(startText, VoiceStyle.NORMAL) }
    // Cada 5 globos, Pipo anima (frase corta; la siguiente interrumpe a la anterior).
    LaunchedEffect(score) {
        if (score > 0 && score % 5 == 0 && !over) {
            val cheer = cheers[(score / 5 - 1) % cheers.size]
            message = cheer
            currentSay(cheer, VoiceStyle.NORMAL)
        }
    }
    LaunchedEffect(lastSeconds) {
        if (lastSeconds) {
            // «¡Ya casi!» solo si de verdad va cerca de la meta; si no, «¡Rápido!».
            val text = getString(lastSecondsText(score, rules.goal))
            message = text
            currentSay(text, VoiceStyle.NORMAL)
        }
    }
    LaunchedEffect(over) {
        val g = game ?: return@LaunchedEffect
        if (!over) return@LaunchedEffect
        val won = g.outcome == GameOutcome.USER_WON
        playSound(if (won) GameSound.WIN else GameSound.CLAP)
        val text = getPluralString(if (won) Res.plurals.balloons_end_won else Res.plurals.balloons_end_try, g.score, g.score)
        message = text
        currentSay(text, VoiceStyle.NORMAL)
    }

    GameLoop(running = started && !over, key = Unit) { dt ->
        game?.let { game = BalloonPop.step(it, dt) }
    }

    val emotion = when {
        over && game?.outcome == GameOutcome.USER_WON -> Emotion.EXCITED
        over -> Emotion.HAPPY
        popping -> Emotion.EXCITED
        else -> Emotion.HAPPY
    }

    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ArcadeHud(
            title = stringResource(Res.string.balloons_title),
            skin = skin,
            phase = phase,
            emotion = emotion,
            message = message,
            chip = scoreChip(score, rules.goal),
            onExit = if (over) null else ({ onFinished(GameOutcome.ABANDONED, null) }),
            timeLeft = { game?.timeLeftFraction ?: 1f },
        )
        val fieldDescription = stringResource(Res.string.balloons_field)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Canvas(
                Modifier.fillMaxSize()
                    .clip(RoundedCornerShape(28.dp))
                    .border(1.5.dp, c.outline.copy(alpha = 0.4f), RoundedCornerShape(28.dp))
                    .semantics { contentDescription = fieldDescription }
                    .onSizeChanged { size ->
                        if (game == null && size.width > 0) game = BalloonPop.newGame(size.height.toFloat() / size.width, rules)
                    }
                    .pointerInput(Unit) {
                        // Cada dedo que toca cuenta (varios niños o varios dedos a la vez).
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.filter { it.changedToDown() }.forEach { change ->
                                    val g = game ?: return@forEach
                                    val next = BalloonPop.tap(g, change.position.x / size.width, change.position.y / size.height)
                                    if (next.score != g.score) {
                                        game = next
                                        playSound(GameSound.POP)
                                    }
                                    change.consume()
                                }
                            }
                        }
                    },
            ) {
                drawRect(c.sky)
                drawClouds(c.surface)
                val g = game ?: return@Canvas
                val w = size.width
                val h = size.height
                val shine = c.surface.copy(alpha = 0.55f)
                for (b in g.balloons) {
                    val swing = sin(g.elapsedMs / 520f + b.sway * 6.3f)
                    val center = Offset(b.x * w + swing * b.radius * w * 0.12f, b.y * h)
                    drawBalloon(center, b.radius * w, c.toys[b.colorIndex % c.toys.size], c.ink, shine, swing)
                }
                for (p in g.pops) {
                    val progress = (g.elapsedMs - p.atMs) / BalloonPop.POP_FX_MS.toFloat()
                    if (progress >= 1f) continue
                    val color = c.toys[p.colorIndex % c.toys.size]
                    val r = g.rules.radius * w
                    drawBurst(Offset(p.x * w, p.y * h), r, color, c.toys[(p.colorIndex + 2) % c.toys.size], progress)
                    drawStar(Offset(p.x * w, p.y * h - r * progress * 1.5f), r * 0.35f * (1f - progress), color)
                }
            }
            if (over) {
                val g = game
                ArcadeResult(
                    message = message,
                    petName = petName,
                    onPlayAgain = onPlayAgain,
                    onChangeLevel = onChangeLevel,
                    onBack = { onFinished(g?.outcome ?: GameOutcome.DRAW, g?.score) },
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
            }
        }
    }
}

/** Nubes suaves de fondo (fijas, baratas de dibujar). */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawClouds(color: androidx.compose.ui.graphics.Color) {
    val w = size.width
    val h = size.height
    for ((cx, cy, s) in listOf(Triple(0.2f, 0.18f, 1f), Triple(0.75f, 0.42f, 0.8f), Triple(0.35f, 0.72f, 0.9f))) {
        val r = w * 0.07f * s
        val center = Offset(cx * w, cy * h)
        drawCircle(color, r, center)
        drawCircle(color, r * 0.8f, center + Offset(-r * 1.1f, r * 0.25f))
        drawCircle(color, r * 0.85f, center + Offset(r * 1.1f, r * 0.2f))
        drawRect(color, center + Offset(-r * 1.1f, r * 0.2f), Size(r * 2.2f, r * 0.85f))
    }
}
