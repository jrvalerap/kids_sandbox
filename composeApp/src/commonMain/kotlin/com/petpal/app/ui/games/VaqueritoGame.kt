package com.petpal.app.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petpal.app.resources.Res
import com.petpal.app.resources.game_exit
import com.petpal.app.resources.vaq_action_block
import com.petpal.app.resources.vaq_action_reflect
import com.petpal.app.resources.vaq_action_reload
import com.petpal.app.resources.vaq_action_shoot
import com.petpal.app.resources.vaq_ask
import com.petpal.app.resources.vaq_both_reloaded
import com.petpal.app.resources.vaq_bullets
import com.petpal.app.resources.vaq_bullets_description
import com.petpal.app.resources.vaq_chant
import com.petpal.app.resources.vaq_chant_spoken
import com.petpal.app.resources.vaq_difficulty
import com.petpal.app.resources.vaq_difficulty_easy
import com.petpal.app.resources.vaq_difficulty_hard
import com.petpal.app.resources.vaq_difficulty_normal
import com.petpal.app.resources.vaq_goal
import com.petpal.app.resources.vaq_history
import com.petpal.app.resources.vaq_history_turn
import com.petpal.app.resources.vaq_lives
import com.petpal.app.resources.vaq_next_duel
import com.petpal.app.resources.vaq_nothing
import com.petpal.app.resources.vaq_pet_blocked
import com.petpal.app.resources.vaq_pet_hit_user
import com.petpal.app.resources.vaq_pet_ready
import com.petpal.app.resources.vaq_pet_reflected
import com.petpal.app.resources.vaq_pet_reloaded
import com.petpal.app.resources.vaq_pet_wins_match
import com.petpal.app.resources.vaq_pet_wins_round
import com.petpal.app.resources.vaq_play_again
import com.petpal.app.resources.vaq_reflector_left
import com.petpal.app.resources.vaq_restart
import com.petpal.app.resources.vaq_round_draw
import com.petpal.app.resources.vaq_round_turn
import com.petpal.app.resources.vaq_say_block
import com.petpal.app.resources.vaq_say_reflect
import com.petpal.app.resources.vaq_say_reload
import com.petpal.app.resources.vaq_say_shoot
import com.petpal.app.resources.vaq_score_description
import com.petpal.app.resources.vaq_shots_collided
import com.petpal.app.resources.vaq_shots_hit_both
import com.petpal.app.resources.vaq_title
import com.petpal.app.resources.vaq_user_blocked
import com.petpal.app.resources.vaq_user_hit_pet
import com.petpal.app.resources.vaq_user_reflected
import com.petpal.app.resources.vaq_user_reloaded
import com.petpal.app.resources.vaq_user_wins_match
import com.petpal.app.resources.vaq_user_wins_round
import com.petpal.app.resources.vaq_you
import com.petpal.app.ui.PetAvatar
import com.petpal.app.ui.PetColors
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.app.ui.skins.hexColor
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.games.vaquerito.Difficulty
import com.petpal.shared.games.vaquerito.DuelAction
import com.petpal.shared.games.vaquerito.DuelTurn
import com.petpal.shared.games.vaquerito.Duelist
import com.petpal.shared.games.vaquerito.TurnEffect
import com.petpal.shared.games.vaquerito.Vaquerito
import com.petpal.shared.games.vaquerito.VaqueritoRules
import com.petpal.shared.games.vaquerito.VaqueritoState
import com.petpal.shared.skins.PetSkin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Momento del turno, para saber qué mostrar y si el niño puede elegir. */
private enum class Stage { CHOOSING, REVEAL, RESULT, NEXT_ROUND, FINISHED }

/** Trayectoria de la bala de juguete en la revelación. */
private enum class ShotKind { HIT, BLOCKED, REFLECTED, COLLIDE }

private data class ShotFx(val kind: ShotKind, val shooter: Duelist)

/** Voz del canto: más lenta y un poco más aguda, como cantando. */
private val CHANT_STYLE = VoiceStyle(pitch = 1.1f, rate = 0.7f)
private const val BEAT_MS = 340L
private const val SHOT_MS = 750

/**
 * «Vaquerito»: duelo de vaqueros contra la mascota con cuatro acciones (Recargar, Disparar,
 * Defender, Reflector). La lógica y las reglas viven en :shared ([Vaquerito], [VaqueritoRules]).
 *
 * Cada turno: la mascota elige en secreto, canta «Va-que-ri-to» (palmada y sílaba resaltada
 * por golpe) y pregunta. El niño puede elegir en cualquier momento; la jugada de Pipo (oculta
 * como «❓») se revela justo cuando el niño elige, con animación de la bala y efectos de sonido.
 *
 * [say] hace hablar a la mascota (TTS) y suspende hasta terminar; [phase] es la fase del
 * controlador, para que la boca se mueva mientras habla.
 */
@Composable
fun VaqueritoGame(
    skin: PetSkin?,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome) -> Unit,
    modifier: Modifier = Modifier,
    rules: VaqueritoRules = VaqueritoRules(),
) {
    var game by remember { mutableStateOf(VaqueritoState.start(rules)) }
    var stage by remember { mutableStateOf(Stage.CHOOSING) }
    var emotion by remember { mutableStateOf(Emotion.CURIOUS) }
    var gesture by remember { mutableStateOf(HandGesture.CALL) }
    var difficulty by remember { mutableStateOf(Difficulty.NORMAL) }
    /** Sílaba del canto que suena ahora (-1 = no está cantando). */
    var chantBeat by remember { mutableStateOf(-1) }
    var shot by remember { mutableStateOf<ShotFx?>(null) }
    val shotProgress = remember { Animatable(0f) }
    /** Cambia para reiniciar la partida (relanza el bucle). */
    var matchKey by remember { mutableStateOf(0) }
    val choices = remember { Channel<DuelAction>(Channel.CONFLATED) }
    val currentSay by rememberUpdatedState(say)
    val currentPlaySound by rememberUpdatedState(playSound)
    val currentDifficulty by rememberUpdatedState(difficulty)

    // Bucle de la partida: una corrutina secuencial, fácil de seguir turno a turno.
    LaunchedEffect(matchKey) {
        game = VaqueritoState.start(rules)
        shot = null
        while (!game.isMatchOver) {
            while (choices.tryReceive().isSuccess) Unit // descarta toques viejos
            // 1) La mascota se compromete con su acción antes de cantar y preguntar.
            game = Vaquerito.commitPet(game, currentDifficulty)
            stage = Stage.CHOOSING
            emotion = Emotion.CURIOUS
            shot = null
            // 2) Canto con palmadas y luego la pregunta; en paralelo, el niño ya puede elegir.
            val syllables = chantSyllables(getString(Res.string.vaq_chant))
            val spoken = getString(Res.string.vaq_chant_spoken)
            val question = getString(Res.string.vaq_ask)
            var chosen = false
            val chant = launch {
                // La palabra se dice entera (con «ri» suelta la voz pronuncia «rri»); las palmadas llevan el ritmo.
                val voice = launch { currentSay(spoken, CHANT_STYLE) }
                syllables.forEachIndexed { i, _ ->
                    chantBeat = i
                    gesture = if (i % 2 == 0) HandGesture.CLAP else HandGesture.CALL
                    currentPlaySound(GameSound.CLAP)
                    delay(BEAT_MS)
                }
                chantBeat = -1
                gesture = HandGesture.IDLE
                voice.join()
                if (!chosen) currentSay(question, VoiceStyle.NORMAL)
            }
            // 3) Espera la elección del niño. Al elegir se corta el canto y se revela.
            val action = choices.receive()
            chosen = true
            chant.cancel()
            chantBeat = -1
            val played = Vaquerito.play(game, action) ?: continue
            game = played
            val turn = played.lastTurn ?: continue
            // 4) Revelación: Pipo dice su jugada, mueve las manos y vuela la bala.
            stage = Stage.REVEAL
            emotion = Emotion.SURPRISED
            gesture = gestureFor(turn.pet)
            val reveal = getString(sayFor(turn.pet))
            launch { currentSay(reveal, VoiceStyle.NORMAL) }
            if (turn.user == DuelAction.RELOAD || turn.pet == DuelAction.RELOAD) currentPlaySound(GameSound.RELOAD)
            val fx = shotFor(turn)
            if (fx != null) {
                shot = fx
                shotProgress.snapTo(0f)
                currentPlaySound(GameSound.SHOOT)
                launch {
                    delay(SHOT_MS / 2L)
                    when (fx.kind) {
                        ShotKind.BLOCKED -> currentPlaySound(GameSound.BLOCK)
                        ShotKind.REFLECTED -> currentPlaySound(GameSound.REFLECT)
                        ShotKind.COLLIDE -> currentPlaySound(GameSound.COLLIDE)
                        ShotKind.HIT -> Unit
                    }
                }
                shotProgress.animateTo(1f, tween(SHOT_MS, easing = LinearEasing))
                delay(350)
            } else {
                delay(900)
            }
            // 5) Resultado del turno.
            stage = Stage.RESULT
            emotion = emotionFor(turn.effect)
            when (played.roundWinner) {
                Duelist.PET -> { gesture = HandGesture.WIN; currentPlaySound(GameSound.LOSE) }
                Duelist.USER -> { gesture = HandGesture.LOSE; currentPlaySound(GameSound.WIN) }
                null -> Unit
            }
            delay(if (played.isRoundOver) 2000 else 1300)
            if (played.isRoundOver && !played.isMatchOver) {
                stage = Stage.NEXT_ROUND
                gesture = HandGesture.IDLE
                emotion = Emotion.HAPPY
                shot = null
                delay(1100)
                game = Vaquerito.nextRound(played)
            }
        }
        // Fin de la partida: la mascota es buena perdedora y celebra con el niño.
        stage = Stage.FINISHED
        shot = null
        val userWon = game.matchWinner == Duelist.USER
        emotion = if (userWon) Emotion.HAPPY else Emotion.EXCITED
        gesture = if (userWon) HandGesture.CALL else HandGesture.WIN
        currentPlaySound(if (userWon) GameSound.WIN else GameSound.LOSE)
    }

    val petName = skin?.name?.forLocale(Locale.current.toLanguageTag()) ?: "🐾" // el catálogo carga en milisegundos
    val canChoose = stage == Stage.CHOOSING && game.awaitingUser
    val outcome = if (game.matchWinner == Duelist.USER) GameOutcome.USER_WON else GameOutcome.PET_WON

    Column(
        modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(Res.string.vaq_title), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink)
            TextButton(onClick = { matchKey++ }) { Text(stringResource(Res.string.vaq_restart)) }
        }
        DifficultyPicker(difficulty, onSelect = { difficulty = it })
        Scoreboard(game, petName)

        // Mensaje del turno (se anuncia a lectores de pantalla).
        Box(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .background(PetColors.Bubble, RoundedCornerShape(20.dp))
                .padding(10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.Center,
        ) {
            if (stage == Stage.CHOOSING && chantBeat >= 0) {
                ChantText(chantSyllables(stringResource(Res.string.vaq_chant)), chantBeat)
            } else {
                Text(
                    text = messageFor(stage, game, petName),
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink, textAlign = TextAlign.Center,
                )
            }
        }

        // Los dos vaqueros enfrentados, con la bala de juguete volando por encima.
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1.3f).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ActionBadge(
                        // Hasta que el niño elige se ve «❓»: Pipo ya eligió pero no lo enseña.
                        text = if (stage == Stage.CHOOSING) "❓" else game.lastTurn?.pet?.let(::emojiFor) ?: "❓",
                    )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (skin != null) {
                            val graphics = remember(skin.id) { SkinGraphics(skin) }
                            PetAvatar(graphics, phase, emotion, Modifier.fillMaxSize(), description = petName)
                            PetHands(gesture, remember(skin.id) { hexColor(skin.colors.body) }, Modifier.fillMaxSize())
                        }
                    }
                    Resources(petName, game, Duelist.PET)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val userAction = game.lastTurn?.user
                    ActionBadge(text = if (stage == Stage.CHOOSING || userAction == null) "🤠" else emojiFor(userAction), big = true)
                    Text(stringResource(Res.string.vaq_you), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink)
                    Resources(stringResource(Res.string.vaq_you), game, Duelist.USER)
                }
            }
            shot?.let { ShotOverlay(it, shotProgress.value, Modifier.fillMaxSize()) }
        }

        History(game, petName)

        // Botones grandes (2×2, ≥ 64 dp, pensados para niños). Las acciones no disponibles se ven apagadas.
        val reflectorLeft = game.reflectorUsesLeft(Duelist.USER)
        val actions = DuelAction.entries.filter { it != DuelAction.REFLECT || rules.reflectorEnabled }
        for (row in actions.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (action in row) {
                    val label = stringResource(labelFor(action)) +
                        if (action == DuelAction.REFLECT && reflectorLeft != null) " ($reflectorLeft)" else ""
                    ActionButton(
                        emoji = emojiFor(action),
                        label = label,
                        enabled = canChoose && game.isLegal(Duelist.USER, action),
                        onClick = { choices.trySend(action) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (stage == Stage.FINISHED) {
                Button(onClick = { matchKey++ }, colors = ButtonDefaults.buttonColors(containerColor = PetColors.Accent)) {
                    Text(stringResource(Res.string.vaq_play_again))
                }
            }
            // Al salir tras terminar, Pipo comenta el resultado; antes de terminar cuenta como abandonada.
            OutlinedButton(onClick = {
                onFinished(if (stage == Stage.FINISHED) outcome else GameOutcome.ABANDONED)
            }) { Text(stringResource(Res.string.game_exit)) }
        }
    }
}

@Composable
private fun DifficultyPicker(selected: Difficulty, onSelect: (Difficulty) -> Unit) {
    val label = stringResource(Res.string.vaq_difficulty)
    Row(Modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (d in Difficulty.entries) {
            FilterChip(
                selected = d == selected,
                onClick = { onSelect(d) },
                label = {
                    Text(
                        stringResource(
                            when (d) {
                                Difficulty.EASY -> Res.string.vaq_difficulty_easy
                                Difficulty.NORMAL -> Res.string.vaq_difficulty_normal
                                Difficulty.HARD -> Res.string.vaq_difficulty_hard
                            },
                        ),
                    )
                },
            )
        }
    }
}

/** Canto con la sílaba actual resaltada: «VA · que · ri · to». */
@Composable
private fun ChantText(syllables: List<String>, beat: Int) {
    val text = buildAnnotatedString {
        syllables.forEachIndexed { i, syllable ->
            if (i > 0) append(" · ")
            val style = when {
                i == beat -> SpanStyle(color = PetColors.AccentDark, fontWeight = FontWeight.Black)
                i < beat -> SpanStyle(color = PetColors.Ink)
                else -> SpanStyle(color = PetColors.Ink.copy(alpha = 0.3f))
            }
            withStyle(style) { append(if (i == beat) syllable.uppercase() else syllable.lowercase()) }
        }
    }
    Text(text, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
}

@Composable
private fun Scoreboard(game: VaqueritoState, petName: String) {
    val description = stringResource(Res.string.vaq_score_description, game.userScore, petName, game.petScore)
    val target = game.rules.roundsToWin
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.clearAndSetSemantics { contentDescription = description },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(Res.string.vaq_you), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink)
            Text(stars(game.userScore, target), fontSize = 18.sp)
            Text("·", fontSize = 18.sp, color = PetColors.Ink)
            Text(stars(game.petScore, target), fontSize = 18.sp)
            Text(petName, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink)
        }
        // Indicador del turno actual.
        Text(
            stringResource(Res.string.vaq_round_turn, game.round, game.turnNumber) + "  ·  " + stringResource(Res.string.vaq_goal, target),
            fontSize = 13.sp, color = PetColors.Ink.copy(alpha = 0.6f),
        )
    }
}

/** Balas, vidas (si hay más de una) y usos del Reflector que quedan. */
@Composable
private fun Resources(owner: String, game: VaqueritoState, who: Duelist) {
    val cowboy = game.cowboy(who)
    val description = stringResource(Res.string.vaq_bullets_description, owner, cowboy.bullets)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.clearAndSetSemantics { contentDescription = description }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (cowboy.bullets == 0) "—" else "🟡".repeat(cowboy.bullets.coerceAtMost(5)) + if (cowboy.bullets > 5) "+" else "", fontSize = 16.sp)
            Text(stringResource(Res.string.vaq_bullets, cowboy.bullets), fontSize = 15.sp, color = PetColors.Ink)
        }
        if (game.rules.lives > 1) Text(stringResource(Res.string.vaq_lives, cowboy.lives), fontSize = 14.sp, color = PetColors.Ink)
        game.reflectorUsesLeft(who)?.let {
            Text(stringResource(Res.string.vaq_reflector_left, it), fontSize = 14.sp, color = PetColors.Ink.copy(alpha = 0.75f))
        }
    }
}

/** Historial de la ronda: «Pipo | Tú» por turno (Pipo a la izquierda, como en la pantalla). */
@Composable
private fun History(game: VaqueritoState, petName: String) {
    if (game.roundTurns.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(Res.string.vaq_history), fontSize = 13.sp, color = PetColors.Ink.copy(alpha = 0.6f))
        game.roundTurns.forEachIndexed { i, turn ->
            val description = stringResource(
                Res.string.vaq_history_turn, i + 1, petName,
                stringResource(labelFor(turn.pet)), stringResource(labelFor(turn.user)),
            )
            Box(
                Modifier.background(PetColors.Soft, RoundedCornerShape(10.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                    .clearAndSetSemantics { contentDescription = description },
            ) { Text("${emojiFor(turn.pet)}|${emojiFor(turn.user)}", fontSize = 15.sp) }
        }
    }
}

@Composable
private fun ActionBadge(text: String, big: Boolean = false) {
    Box(
        Modifier.background(PetColors.Soft, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = if (big) 56.sp else 30.sp) }
}

@Composable
private fun ActionButton(emoji: String, label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(68.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = PetColors.Accent),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(emoji, fontSize = 26.sp)
            Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/**
 * Bala de juguete que vuela entre los vaqueros. Pipo está a la izquierda (~28 % del ancho) y el
 * niño a la derecha (~78 %). Sin violencia gráfica: al impactar solo sale una estrella.
 */
@Composable
private fun ShotOverlay(fx: ShotFx, progress: Float, modifier: Modifier) {
    Canvas(modifier) {
        val y = size.height * 0.45f
        val petX = size.width * 0.28f
        val userX = size.width * 0.78f
        val from = if (fx.shooter == Duelist.PET) petX else userX
        val to = if (fx.shooter == Duelist.PET) userX else petX
        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)
        val unit = size.minDimension / 200f
        when (fx.kind) {
            ShotKind.HIT -> {
                val t = progress / 0.8f
                if (t < 1f) drawToyBullet(Offset(lerp(from, to, t), y), toRight = to > from, unit)
                else drawStar(Offset(to, y), 22f * unit * (1f + (progress - 0.8f)))
            }
            ShotKind.BLOCKED -> {
                val stop = lerp(from, to, 0.82f)
                val t = progress / 0.6f
                if (t < 1f) drawToyBullet(Offset(lerp(from, stop, t), y), toRight = to > from, unit)
                else drawSpark(Offset(stop, y), unit, (progress - 0.6f) / 0.4f)
            }
            ShotKind.REFLECTED -> {
                val bounce = lerp(from, to, 0.85f)
                if (progress < 0.45f) {
                    drawToyBullet(Offset(lerp(from, bounce, progress / 0.45f), y), toRight = to > from, unit)
                } else if (progress < 0.9f) {
                    // La bala regresa hacia quien disparó, con un pequeño arco.
                    val t = (progress - 0.45f) / 0.45f
                    val arc = sin(t * PI.toFloat()) * 30f * unit
                    drawToyBullet(Offset(lerp(bounce, from, t), y - arc), toRight = from > to, unit)
                    if (t < 0.25f) drawSpark(Offset(bounce, y), unit, t * 4f)
                } else {
                    drawStar(Offset(from, y), 22f * unit)
                }
            }
            ShotKind.COLLIDE -> {
                val mid = (petX + userX) / 2f
                if (progress < 0.5f) {
                    val t = progress / 0.5f
                    drawToyBullet(Offset(lerp(petX, mid, t), y), toRight = true, unit)
                    drawToyBullet(Offset(lerp(userX, mid, t), y), toRight = false, unit)
                } else {
                    drawStar(Offset(mid, y), 26f * unit * (0.6f + progress))
                }
            }
        }
    }
}

private val TOY_GOLD = Color(0xFFFFC93C)
private val TOY_INK = SkinGraphics.INK

private fun DrawScope.drawToyBullet(center: Offset, toRight: Boolean, unit: Float) {
    val w = 22f * unit
    val h = 11f * unit
    rotate(if (toRight) 0f else 180f, pivot = center) {
        // Líneas de velocidad detrás de la bala.
        for (i in 0..2) {
            val ly = center.y - h / 2f + i * h / 2f
            drawLine(TOY_INK.copy(alpha = 0.25f), Offset(center.x - w * 1.6f, ly), Offset(center.x - w * 0.7f, ly), strokeWidth = 2f * unit)
        }
        val topLeft = Offset(center.x - w / 2f, center.y - h / 2f)
        drawRoundRect(TOY_GOLD, topLeft, Size(w, h), CornerRadius(h / 2f))
        drawRoundRect(TOY_INK, topLeft, Size(w, h), CornerRadius(h / 2f), style = Stroke(2f * unit))
    }
}

/** Estrella de «¡pum!» de dibujo animado. */
private fun DrawScope.drawStar(center: Offset, radius: Float) {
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
    drawPath(path, Color(0xFFFF8C2A), style = Stroke(3f))
}

/** Chispitas de choque contra el escudo o el espejo. */
private fun DrawScope.drawSpark(center: Offset, unit: Float, t: Float) {
    val k = t.coerceIn(0f, 1f)
    for (i in 0 until 6) {
        val a = (i * PI / 3).toFloat()
        val inner = 6f * unit + k * 8f * unit
        val outer = inner + 10f * unit
        drawLine(
            Color(0xFFFFB000).copy(alpha = 1f - k),
            Offset(center.x + cos(a) * inner, center.y + sin(a) * inner),
            Offset(center.x + cos(a) * outer, center.y + sin(a) * outer),
            strokeWidth = 3f * unit,
        )
    }
}

@Composable
private fun messageFor(stage: Stage, game: VaqueritoState, petName: String): String {
    val turn = game.lastTurn
    return when {
        stage == Stage.FINISHED && game.matchWinner == Duelist.USER -> stringResource(Res.string.vaq_user_wins_match)
        stage == Stage.FINISHED -> stringResource(Res.string.vaq_pet_wins_match, petName)
        stage == Stage.NEXT_ROUND -> stringResource(Res.string.vaq_next_duel)
        stage == Stage.REVEAL && turn != null -> stringResource(sayFor(turn.pet))
        stage == Stage.RESULT && turn != null && game.isRoundOver -> effectText(turn, petName) + "\n" + when (game.roundWinner) {
            Duelist.USER -> stringResource(Res.string.vaq_user_wins_round)
            Duelist.PET -> stringResource(Res.string.vaq_pet_wins_round, petName)
            null -> stringResource(Res.string.vaq_round_draw)
        }
        stage == Stage.RESULT && turn != null -> effectText(turn, petName)
        else -> stringResource(Res.string.vaq_pet_ready, petName)
    }
}

@Composable
private fun effectText(turn: DuelTurn, petName: String): String = when (turn.effect) {
    TurnEffect.BOTH_RELOADED -> stringResource(Res.string.vaq_both_reloaded)
    TurnEffect.USER_RELOADED -> stringResource(Res.string.vaq_user_reloaded)
    TurnEffect.PET_RELOADED -> stringResource(Res.string.vaq_pet_reloaded, petName)
    TurnEffect.NOTHING -> stringResource(Res.string.vaq_nothing)
    TurnEffect.USER_BLOCKED_SHOT -> stringResource(Res.string.vaq_user_blocked)
    TurnEffect.PET_BLOCKED_SHOT -> stringResource(Res.string.vaq_pet_blocked, petName)
    TurnEffect.USER_REFLECTED_SHOT -> stringResource(Res.string.vaq_user_reflected, petName)
    TurnEffect.PET_REFLECTED_SHOT -> stringResource(Res.string.vaq_pet_reflected, petName)
    TurnEffect.SHOTS_COLLIDED -> stringResource(Res.string.vaq_shots_collided)
    TurnEffect.SHOTS_HIT_BOTH -> stringResource(Res.string.vaq_shots_hit_both)
    TurnEffect.USER_HIT_PET -> stringResource(Res.string.vaq_user_hit_pet, petName)
    TurnEffect.PET_HIT_USER -> stringResource(Res.string.vaq_pet_hit_user, petName)
}

/** Sílabas del canto (recurso separado por «|»). */
private fun chantSyllables(chant: String): List<String> = chant.split('|').map { it.trim() }.filter { it.isNotEmpty() }

private fun stars(score: Int, target: Int): String = "⭐".repeat(score.coerceAtMost(target)) + "☆".repeat((target - score).coerceAtLeast(0))

private fun shotFor(turn: DuelTurn): ShotFx? = when (turn.effect) {
    TurnEffect.USER_HIT_PET -> ShotFx(ShotKind.HIT, Duelist.USER)
    TurnEffect.PET_HIT_USER -> ShotFx(ShotKind.HIT, Duelist.PET)
    TurnEffect.USER_BLOCKED_SHOT -> ShotFx(ShotKind.BLOCKED, Duelist.PET)
    TurnEffect.PET_BLOCKED_SHOT -> ShotFx(ShotKind.BLOCKED, Duelist.USER)
    TurnEffect.USER_REFLECTED_SHOT -> ShotFx(ShotKind.REFLECTED, Duelist.PET)
    TurnEffect.PET_REFLECTED_SHOT -> ShotFx(ShotKind.REFLECTED, Duelist.USER)
    TurnEffect.SHOTS_COLLIDED, TurnEffect.SHOTS_HIT_BOTH -> ShotFx(ShotKind.COLLIDE, Duelist.USER)
    TurnEffect.BOTH_RELOADED, TurnEffect.USER_RELOADED, TurnEffect.PET_RELOADED, TurnEffect.NOTHING -> null
}

private fun emojiFor(action: DuelAction): String = when (action) {
    DuelAction.RELOAD -> "🔄"
    DuelAction.SHOOT -> "💥"
    DuelAction.BLOCK -> "🛡️"
    DuelAction.REFLECT -> "🪞"
}

private fun labelFor(action: DuelAction): StringResource = when (action) {
    DuelAction.RELOAD -> Res.string.vaq_action_reload
    DuelAction.SHOOT -> Res.string.vaq_action_shoot
    DuelAction.BLOCK -> Res.string.vaq_action_block
    DuelAction.REFLECT -> Res.string.vaq_action_reflect
}

private fun sayFor(action: DuelAction): StringResource = when (action) {
    DuelAction.RELOAD -> Res.string.vaq_say_reload
    DuelAction.SHOOT -> Res.string.vaq_say_shoot
    DuelAction.BLOCK -> Res.string.vaq_say_block
    DuelAction.REFLECT -> Res.string.vaq_say_reflect
}

private fun gestureFor(action: DuelAction): HandGesture = when (action) {
    DuelAction.RELOAD -> HandGesture.RELOAD
    DuelAction.SHOOT -> HandGesture.SHOOT
    DuelAction.BLOCK -> HandGesture.BLOCK
    DuelAction.REFLECT -> HandGesture.REFLECT
}

/** Reacción de la mascota (desde su punto de vista) a cada resultado. */
private fun emotionFor(effect: TurnEffect): Emotion = when (effect) {
    TurnEffect.PET_HIT_USER, TurnEffect.PET_REFLECTED_SHOT -> Emotion.EXCITED
    TurnEffect.USER_HIT_PET, TurnEffect.USER_REFLECTED_SHOT -> Emotion.SAD
    TurnEffect.PET_BLOCKED_SHOT, TurnEffect.BOTH_RELOADED, TurnEffect.PET_RELOADED -> Emotion.HAPPY
    TurnEffect.SHOTS_COLLIDED, TurnEffect.SHOTS_HIT_BOTH -> Emotion.SURPRISED
    TurnEffect.USER_BLOCKED_SHOT, TurnEffect.USER_RELOADED -> Emotion.CURIOUS
    TurnEffect.NOTHING -> Emotion.NEUTRAL
}
