package com.petpal.app.ui.games.arcade

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.petpal.app.resources.Res
import com.petpal.app.resources.math_correct_1
import com.petpal.app.resources.math_correct_2
import com.petpal.app.resources.math_correct_3
import com.petpal.app.resources.math_end
import com.petpal.app.resources.math_option_description
import com.petpal.app.resources.math_question_description
import com.petpal.app.resources.math_question_description_minus
import com.petpal.app.resources.math_question_spoken
import com.petpal.app.resources.math_question_spoken_minus
import com.petpal.app.resources.math_round
import com.petpal.app.resources.math_start
import com.petpal.app.resources.math_title
import com.petpal.app.resources.math_wrong_1
import com.petpal.app.resources.math_wrong_2
import com.petpal.app.ui.PetColors
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.games.arcade.AnswerResult
import com.petpal.shared.games.arcade.MathBalloons
import com.petpal.shared.games.arcade.MathBalloonsState
import com.petpal.shared.games.arcade.MathRules
import com.petpal.shared.games.arcade.ArcadeLevel
import com.petpal.shared.skins.PetSkin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * «Mates en globos»: abajo, una cuenta con puntitos para contar; arriba, globos con respuestas.
 * Acertar: el globo explota, cae confeti y la mascota celebra. Fallar: el globo se balancea, se
 * apaga y la mascota anima a probar otra vez (sin restar nada). Rondas, tamaño de los números,
 * restas y puntitos dependen del nivel ([MathRules.forLevel]).
 */
@Composable
fun MathGame(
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
    val rules = remember(level) { MathRules.forLevel(level) }
    key(matchKey) {
        MathMatch(skin, rules, phase, say, playSound, onFinished, onPlayAgain = { matchKey++ }, onChangeLevel, modifier)
    }
}

@Composable
private fun MathMatch(
    skin: PetSkin?,
    rules: MathRules,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome, Int?) -> Unit,
    onPlayAgain: () -> Unit,
    onChangeLevel: () -> Unit,
    modifier: Modifier,
) {
    val c = PetColors
    val scope = rememberCoroutineScope()
    val currentSay by rememberUpdatedState(say)
    val petName = petNameOf(skin)

    var game by remember { mutableStateOf(MathBalloons.newGame(rules = rules)) }
    var message by remember { mutableStateOf("") }
    var emotion by remember { mutableStateOf(Emotion.CURIOUS) }
    var finished by remember { mutableStateOf(false) }
    val confetti = remember { Animatable(1f) }

    val correctTexts = listOf(
        stringResource(Res.string.math_correct_1),
        stringResource(Res.string.math_correct_2),
        stringResource(Res.string.math_correct_3),
    )
    val wrongTexts = listOf(stringResource(Res.string.math_wrong_1), stringResource(Res.string.math_wrong_2))

    // Cada ronda: la mascota lee la suma (en la primera, antes explica el juego).
    LaunchedEffect(game.roundIndex) {
        val q = game.round.question
        val question = getString(if (q.minus) Res.string.math_question_spoken_minus else Res.string.math_question_spoken, q.a, q.b)
        emotion = Emotion.CURIOUS
        if (game.roundIndex == 0) {
            val start = getString(Res.string.math_start)
            message = start
            currentSay(start, VoiceStyle.NORMAL)
        }
        message = question
        currentSay(question, VoiceStyle.NORMAL)
    }

    fun onAnswer(value: Int) {
        val (next, result) = MathBalloons.answer(game, value)
        game = next
        when (result) {
            AnswerResult.CORRECT -> {
                playSound(GameSound.CORRECT)
                emotion = Emotion.EXCITED
                val text = correctTexts[next.roundIndex % correctTexts.size]
                message = text
                scope.launch {
                    launch { confetti.snapTo(0f); confetti.animateTo(1f, tween(1_400, easing = LinearEasing)) }
                    currentSay(text, VoiceStyle.NORMAL)
                    delay(500)
                    if (next.isOver) {
                        playSound(GameSound.WIN)
                        val end = getString(Res.string.math_end, next.firstTryCorrect, next.rules.rounds)
                        message = end
                        finished = true
                        launch { confetti.snapTo(0f); confetti.animateTo(1f, tween(1_800, easing = LinearEasing)) }
                        currentSay(end, VoiceStyle.NORMAL)
                    } else {
                        game = MathBalloons.nextRound(game)
                    }
                }
            }
            AnswerResult.WRONG -> {
                playSound(GameSound.OOPS)
                emotion = Emotion.SURPRISED
                val text = wrongTexts[next.round.wrongTaps.size % wrongTexts.size]
                message = text
                scope.launch {
                    currentSay(text, VoiceStyle.NORMAL)
                    emotion = Emotion.HAPPY
                }
            }
            AnswerResult.IGNORED -> Unit
        }
    }

    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArcadeHud(
            title = stringResource(Res.string.math_title),
            skin = skin,
            phase = phase,
            emotion = emotion,
            message = message,
            chip = HudChip(
                text = "${game.roundIndex + 1}/${game.rules.rounds}",
                description = stringResource(Res.string.math_round, game.roundIndex + 1, game.rules.rounds),
                bumpKey = game.roundIndex,
                star = false,
            ),
            onExit = if (finished) null else ({ onFinished(GameOutcome.ABANDONED, null) }),
            timeLeft = null,
        )
        Box(
            Modifier.fillMaxWidth().weight(1f)
                .background(c.sky, RoundedCornerShape(28.dp))
                .border(1.5.dp, c.outline.copy(alpha = 0.4f), RoundedCornerShape(28.dp))
                .padding(8.dp),
        ) {
            if (finished) {
                ArcadeResult(
                    message = message,
                    petName = petName,
                    onPlayAgain = onPlayAgain,
                    onChangeLevel = onChangeLevel,
                    onBack = { onFinished(GameOutcome.USER_WON, game.firstTryCorrect) },
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    game.round.options.forEachIndexed { index, value ->
                        // key: cada ronda crea globos nuevos (sin arrastrar el balanceo o la explosión).
                        key(game.roundIndex, value) {
                            AnswerBalloon(
                                value = value,
                                color = c.toys[(game.roundIndex + index) % c.toys.size],
                                tried = value in game.round.wrongTaps,
                                popped = game.round.solved && value == game.round.question.answer,
                                phaseOffset = index * 0.33f,
                                onTap = { onAnswer(value) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
            // Confeti por encima de todo (solo se dibuja mientras dura).
            Canvas(Modifier.fillMaxSize()) {
                val p = confetti.value
                if (p < 1f) drawConfetti(p, c.toys)
            }
        }
        QuestionCard(game)
    }
}

@Composable
private fun AnswerBalloon(
    value: Int,
    color: Color,
    tried: Boolean,
    popped: Boolean,
    phaseOffset: Float,
    onTap: () -> Unit,
    modifier: Modifier,
) {
    val c = PetColors
    val transition = rememberInfiniteTransition(label = "bob")
    val bob by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart),
        label = "bob",
    )
    // Balanceo suave al fallar (nada de sacudidas bruscas).
    val wobble = remember { Animatable(0f) }
    LaunchedEffect(tried) {
        if (tried) wobble.animateTo(0f, keyframes { durationMillis = 700; -10f at 120; 8f at 280; -5f at 440; 2f at 580 })
    }
    val burst = remember { Animatable(0f) }
    LaunchedEffect(popped) { if (popped) burst.animateTo(1f, tween(600)) }
    val description = stringResource(Res.string.math_option_description, value)
    Box(
        modifier
            .graphicsLayer {
                val t = (bob + phaseOffset) % 1f
                translationY = kotlin.math.sin(t * 2 * kotlin.math.PI).toFloat() * 10.dp.toPx()
                rotationZ = wobble.value
                alpha = if (tried) 0.75f else 1f
            }
            .clickable(enabled = !tried && !popped, role = Role.Button, onClick = onTap)
            .semantics { contentDescription = description },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = minOf(size.width * 0.42f, size.height * 0.24f)
            val center = Offset(size.width / 2, size.height * 0.4f)
            val p = burst.value
            if (p == 0f) {
                if (tried) {
                    drawBalloon(center, r, c.disabled, c.ink, c.surface.copy(alpha = 0.4f), outline = c.onDisabled, dashed = true)
                } else {
                    drawBalloon(center, r, lerp(color, c.surface, 0.65f), c.ink, c.surface.copy(alpha = 0.7f), outline = color)
                }
            } else if (p < 1f) {
                drawBurst(center, r, color, c.toys[2], p)
                drawStar(center, r * 0.6f * (1f - p), color)
            }
        }
        if (!popped) {
            Text(
                value.toString(),
                style = MaterialTheme.typography.displayMedium,
                color = if (tried) c.onDisabled else c.ink,
                modifier = Modifier.align(BiasAlignment(0f, -0.2f)),
            )
        }
    }
}

/** La suma abajo: números grandes con puntitos para contar, y el resultado al acertar. */
@Composable
private fun QuestionCard(game: MathBalloonsState) {
    val c = PetColors
    val q = game.round.question
    val description = stringResource(
        if (q.minus) Res.string.math_question_description_minus else Res.string.math_question_description, q.a, q.b,
    )
    val dotsUpTo = game.rules.dotsUpTo
    Row(
        Modifier.fillMaxWidth().widthIn(max = 480.dp)
            .background(c.surface, RoundedCornerShape(28.dp))
            .border(2.dp, c.outline.copy(alpha = 0.6f), RoundedCornerShape(28.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Addend(q.a, c.toys[1], showDots = q.a <= dotsUpTo)
        Text(if (q.minus) "−" else "+", style = MaterialTheme.typography.displaySmall, color = c.ink)
        // En las restas, los puntitos del segundo número van huecos: son los que «se quitan».
        Addend(q.b, c.toys[0], showDots = q.b <= dotsUpTo && q.a <= dotsUpTo, hollow = q.minus)
        Text("=", style = MaterialTheme.typography.displaySmall, color = c.ink)
        Box(
            Modifier.size(64.dp)
                .background(if (game.round.solved) c.successContainer else c.surfaceLow, RoundedCornerShape(18.dp))
                .border(2.dp, if (game.round.solved) c.success else c.outline, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (game.round.solved) q.answer.toString() else "?",
                style = MaterialTheme.typography.displaySmall,
                color = if (game.round.solved) c.onSuccessContainer else c.inkSoft,
            )
        }
    }
}

@Composable
private fun Addend(value: Int, color: Color, showDots: Boolean, hollow: Boolean = false) {
    val c = PetColors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Número del color de sus puntitos (y además los puntitos: nunca solo color).
        Text(value.toString(), style = MaterialTheme.typography.displayMedium, color = color)
        // Puntitos en filas de 5 (como en los dedos de una mano).
        if (showDots) {
            (0 until value).chunked(5).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 3.dp)) {
                    row.forEach {
                        val dot = Modifier.size(13.dp)
                        Box(if (hollow) dot.border(2.dp, color, CircleShape) else dot.background(color, CircleShape))
                    }
                }
            }
        }
        if (value == 0 || !showDots) Spacer(Modifier.height(14.dp))
    }
}
