package com.petpal.app.ui.games.arcade

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petpal.app.resources.Res
import com.petpal.app.resources.arcade_cheer_1
import com.petpal.app.resources.arcade_cheer_2
import com.petpal.app.resources.arcade_cheer_3
import com.petpal.app.resources.hunt_avoid_cactus
import com.petpal.app.resources.hunt_cactus
import com.petpal.app.resources.hunt_end_try
import com.petpal.app.resources.hunt_end_won
import org.jetbrains.compose.resources.getPluralString
import com.petpal.app.resources.hunt_hole_busy
import com.petpal.app.resources.hunt_hole_empty
import com.petpal.app.resources.hunt_prey_birds
import com.petpal.app.resources.hunt_prey_cats
import com.petpal.app.resources.hunt_prey_default
import com.petpal.app.resources.hunt_prey_dogs
import com.petpal.app.resources.hunt_prey_eggs
import com.petpal.app.resources.hunt_prey_fish
import com.petpal.app.resources.hunt_prey_heroes
import com.petpal.app.resources.hunt_prey_jungle
import com.petpal.app.resources.hunt_prey_monsters
import com.petpal.app.resources.hunt_prey_veggies
import com.petpal.app.resources.hunt_start
import com.petpal.app.resources.hunt_title
import com.petpal.app.ui.PetColors
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.games.arcade.ArcadeLevel
import com.petpal.shared.games.arcade.CritterHunt
import com.petpal.shared.games.arcade.CritterHuntState
import com.petpal.shared.games.arcade.HuntRules
import com.petpal.shared.games.arcade.PreySet
import com.petpal.shared.skins.PetSkin
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * «Atrapa bichitos»: en una rejilla de agujeros (3×3; 4×3 en difícil), algo se asoma y se vuelve a esconder; tocarlo
 * a tiempo lo atrapa. Qué aparece depende de la familia de la mascota ([PreySet]). Es jugar a
 * pillar: el atrapado sale con un corazón y vuelve a casa. 40 s; la mascota anima desde arriba.
 * Desde el nivel normal se asoma a veces un cactus: tocarlo pincha y resta un punto.
 */
@Composable
fun HuntGame(
    skin: PetSkin?,
    familyId: String?,
    level: ArcadeLevel,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome, Int?) -> Unit,
    onChangeLevel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var matchKey by remember { mutableIntStateOf(0) }
    val rules = remember(level) { HuntRules.forLevel(level) }
    key(matchKey) {
        HuntMatch(skin, PreySet.forFamily(familyId), rules, phase, say, playSound, onFinished, onPlayAgain = { matchKey++ }, onChangeLevel, modifier)
    }
}

@Composable
private fun HuntMatch(
    skin: PetSkin?,
    preySet: PreySet,
    rules: HuntRules,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome, Int?) -> Unit,
    onPlayAgain: () -> Unit,
    onChangeLevel: () -> Unit,
    modifier: Modifier,
) {
    val currentSay by rememberUpdatedState(say)
    val petName = petNameOf(skin)

    var game by remember { mutableStateOf(CritterHunt.newGame(preySet, rules)) }
    val score by remember { derivedStateOf { game.score } }
    val over by remember { derivedStateOf { game.isOver } }
    val lastSeconds by remember { derivedStateOf { !game.isOver && game.timeLeftFraction < 0.2f } }
    val goal = remember { game.rules.goal }
    val catching by remember { derivedStateOf { game.critters.any { it.caughtAtMs != null && !it.decoy } } }
    val pricks by remember { derivedStateOf { game.pricks } }

    val catchText = stringResource(Res.string.hunt_start, stringResource(preyName(preySet)))
    // Con trampas, Pipo avisa desde el principio de que el cactus no se toca.
    val startText = if (rules.decoyChance > 0f) catchText + " " + stringResource(Res.string.hunt_avoid_cactus) else catchText
    val cheers = listOf(
        stringResource(Res.string.arcade_cheer_1),
        stringResource(Res.string.arcade_cheer_2),
        stringResource(Res.string.arcade_cheer_3),
    )
    var message by remember { mutableStateOf(startText) }

    LaunchedEffect(Unit) { currentSay(startText, VoiceStyle.NORMAL) }
    LaunchedEffect(score) {
        if (score > 0 && score % 4 == 0 && !over) {
            val cheer = cheers[(score / 4 - 1) % cheers.size]
            message = cheer
            currentSay(cheer, VoiceStyle.NORMAL)
        }
    }
    LaunchedEffect(lastSeconds) {
        if (lastSeconds) {
            val text = getString(lastSecondsText(game.score, goal))
            message = text
            currentSay(text, VoiceStyle.NORMAL)
        }
    }
    // Tocó el cactus: sonido suave y una frase amable (resta un punto, nunca baja de 0).
    LaunchedEffect(pricks) {
        if (pricks > 0 && !over) {
            playSound(GameSound.OOPS)
            val text = getString(Res.string.hunt_cactus)
            message = text
            currentSay(text, VoiceStyle.NORMAL)
        }
    }
    LaunchedEffect(over) {
        if (!over) return@LaunchedEffect
        val won = game.outcome == GameOutcome.USER_WON
        playSound(if (won) GameSound.WIN else GameSound.CLAP)
        val text = getPluralString(if (won) Res.plurals.hunt_end_won else Res.plurals.hunt_end_try, game.score, game.score)
        message = text
        currentSay(text, VoiceStyle.NORMAL)
    }

    GameLoop(running = !over, key = Unit) { dt -> game = CritterHunt.step(game, dt) }

    val emotion = when {
        over && game.outcome == GameOutcome.USER_WON -> Emotion.EXCITED
        over -> Emotion.HAPPY
        catching -> Emotion.EXCITED
        else -> Emotion.CURIOUS
    }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ArcadeHud(
            title = stringResource(Res.string.hunt_title),
            skin = skin,
            phase = phase,
            emotion = emotion,
            message = message,
            chip = scoreChip(score, goal),
            bubbleColor = PetColors.successContainer,
            onExit = if (over) null else ({ onFinished(GameOutcome.ABANDONED, null) }),
            timeLeft = { game.timeLeftFraction },
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(
                Modifier.fillMaxSize()
                    .background(PetColors.successContainer, RoundedCornerShape(28.dp))
                    .border(1.5.dp, PetColors.success, RoundedCornerShape(28.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val columns = HuntRules.COLUMNS
                for (row in 0 until rules.holes / columns) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (col in 0 until columns) {
                            val hole = row * columns + col
                            Hole(
                                hole = hole,
                                preySet = preySet,
                                state = { game },
                                onPress = {
                                    if (!over) {
                                        val next = CritterHunt.tap(game, hole)
                                        if (next.score > game.score) playSound(GameSound.POP)
                                        game = next
                                    }
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
            if (over) {
                ArcadeResult(
                    message = message,
                    petName = petName,
                    onPlayAgain = onPlayAgain,
                    onChangeLevel = onChangeLevel,
                    onBack = { onFinished(game.outcome ?: GameOutcome.DRAW, game.score) },
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
            }
        }
    }
}

/**
 * Un agujero. Quién está dentro solo cambia al aparecer o ser atrapado (derivedStateOf); la subida
 * y bajada se calcula dentro de graphicsLayer, así no se recompone en cada fotograma.
 */
@Composable
private fun Hole(hole: Int, preySet: PreySet, state: () -> CritterHuntState, onPress: () -> Unit, modifier: Modifier) {
    val c = PetColors
    val critter by remember { derivedStateOf { state().critters.firstOrNull { it.hole == hole } } }
    val press by rememberUpdatedState(onPress)
    val description = if (critter != null) stringResource(Res.string.hunt_hole_busy, hole + 1)
    else stringResource(Res.string.hunt_hole_empty, hole + 1)
    Box(
        modifier
            .pointerInput(Unit) {
                // Al tocar (no al soltar): responde al instante, como piden los niños.
                awaitEachGesture {
                    awaitFirstDown()
                    press()
                }
            }
            .semantics { contentDescription = description; role = Role.Button },
    ) {
        // Baldosa: se ilumina cuando hay alguien asomado (además del dibujo, no solo color).
        Canvas(Modifier.fillMaxSize()) {
            val r = CornerRadius(18.dp.toPx())
            val busy = critter != null
            drawRoundRect(if (busy) c.surface else c.surface.copy(alpha = 0.45f), cornerRadius = r)
            if (busy) drawRoundRect(c.success, cornerRadius = r, style = Stroke(2.dp.toPx()))
        }
        // El bichito asoma desde el agujero: se recorta por la línea media del agujero.
        val current = critter
        if (current != null) {
            val emoji = if (current.decoy) PreySet.DECOY else preySet.emojis[current.variant % preySet.emojis.size]
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.80f).align(Alignment.TopCenter).clipToBounds()) {
                Text(
                    emoji,
                    style = TextStyle(fontSize = 46.sp),
                    modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer {
                        val s = state()
                        val rise = riseOf(s, current.appearedAtMs, current.visibleMs, current.caughtAtMs)
                        translationY = (1f - rise) * size.height * 1.1f
                        val caught = current.caughtAtMs
                        if (caught != null) {
                            val t = ((s.elapsedMs - caught).toFloat() / s.rules.caughtFxMs).coerceIn(0f, 1f)
                            scaleX = 1f + t * 0.25f
                            scaleY = 1f + t * 0.25f
                            alpha = 1f - t * 0.6f
                        }
                    },
                )
            }
            if (current.caughtAtMs != null) {
                Text(
                    if (current.decoy) "💢" else "❤️",
                    style = TextStyle(fontSize = 30.sp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).graphicsLayer {
                        val s = state()
                        val t = ((s.elapsedMs - (current.caughtAtMs ?: 0)).toFloat() / s.rules.caughtFxMs).coerceIn(0f, 1f)
                        translationY = -t * 24.dp.toPx()
                        alpha = 1f - t * 0.5f
                    },
                )
            }
        }
        // Agujero: píldora oscura delante (tapa la parte de abajo del bichito).
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pill = Size(w * 0.76f, h * 0.17f)
            val topLeft = Offset((w - pill.width) / 2, h * 0.70f)
            drawRoundRect(c.ink.copy(alpha = 0.78f), topLeft, pill, CornerRadius(pill.height / 2))
            drawRoundRect(c.ink, topLeft, pill, CornerRadius(pill.height / 2), style = Stroke(1.5.dp.toPx()))
        }
    }
}

/** Cuánto asoma (0 escondido, 1 fuera): sube rápido, espera y baja. Atrapado: se queda fuera. */
private fun riseOf(s: CritterHuntState, appearedAt: Long, visibleMs: Long, caughtAt: Long?): Float {
    if (caughtAt != null) return 1f
    val p = ((s.elapsedMs - appearedAt).toFloat() / visibleMs).coerceIn(0f, 1f)
    return when {
        p < 0.15f -> p / 0.15f
        p > 0.85f -> (1f - p) / 0.15f
        else -> 1f
    }
}

private fun preyName(set: PreySet): StringResource = when (set) {
    PreySet.CATS -> Res.string.hunt_prey_cats
    PreySet.DOGS -> Res.string.hunt_prey_dogs
    PreySet.BIRDS -> Res.string.hunt_prey_birds
    PreySet.FISH -> Res.string.hunt_prey_fish
    PreySet.JUNGLE -> Res.string.hunt_prey_jungle
    PreySet.MONSTERS -> Res.string.hunt_prey_monsters
    PreySet.VEGGIES -> Res.string.hunt_prey_veggies
    PreySet.EGGS -> Res.string.hunt_prey_eggs
    PreySet.HEROES -> Res.string.hunt_prey_heroes
    PreySet.DEFAULT -> Res.string.hunt_prey_default
}
