package com.petpal.app.ui.games

import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import com.petpal.app.resources.vaq_hint_block
import com.petpal.app.resources.vaq_hint_none
import com.petpal.app.resources.vaq_hint_reflect
import com.petpal.app.resources.vaq_hint_reload
import com.petpal.app.resources.vaq_hint_shoot
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
    val c = PetColors

    Column(
        modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Barra superior: salir, título y reiniciar (acciones secundarias, discretas).
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                // Al salir tras terminar, Pipo comenta el resultado; antes de terminar cuenta como abandonada.
                onClick = { onFinished(if (stage == Stage.FINISHED) outcome else GameOutcome.ABANDONED) },
                modifier = Modifier.heightIn(min = 48.dp),
                border = BorderStroke(1.5.dp, c.outline),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) { Text("← " + stringResource(Res.string.game_exit), color = c.ink, style = MaterialTheme.typography.labelMedium) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.vaq_title), style = MaterialTheme.typography.titleLarge, color = c.ink, maxLines = 1)
                // La meta («gana quien llegue a N») se lee en las estrellas de cada tarjeta y para lectores de pantalla.
                val goal = stringResource(Res.string.vaq_goal, game.rules.roundsToWin)
                Text(
                    stringResource(Res.string.vaq_round_turn, game.round, game.turnNumber),
                    style = MaterialTheme.typography.labelSmall, color = c.inkSoft, maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = goal },
                )
            }
            val restartLabel = stringResource(Res.string.vaq_restart)
            OutlinedButton(
                onClick = { matchKey++ },
                modifier = Modifier.size(48.dp).semantics { contentDescription = restartLabel },
                border = BorderStroke(1.5.dp, c.outline),
                contentPadding = PaddingValues(0.dp),
            ) { Text("↻", color = c.ink, style = MaterialTheme.typography.titleMedium) }
        }
        DifficultyPicker(difficulty, onSelect = { difficulty = it })

        // Mensaje del turno (se anuncia a lectores de pantalla). Al terminar lo dice la tarjeta final.
        if (stage != Stage.FINISHED) Box(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .background(c.surface, RoundedCornerShape(20.dp))
                .border(1.5.dp, c.outline.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .padding(10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.Center,
        ) {
            if (stage == Stage.CHOOSING && chantBeat >= 0) {
                ChantText(chantSyllables(stringResource(Res.string.vaq_chant)), chantBeat)
            } else {
                Text(
                    text = messageFor(stage, game, petName),
                    style = MaterialTheme.typography.titleMedium, color = c.ink, textAlign = TextAlign.Center,
                )
            }
        }

        // Duelo simétrico: Pipo a la izquierda, el niño a la derecha, con la bala de juguete por encima.
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DuelistCard(
                    name = petName,
                    badge = if (stage == Stage.CHOOSING) "❓" else game.lastTurn?.pet?.let(::emojiFor) ?: "❓",
                    game = game, who = Duelist.PET,
                    winner = stage == Stage.FINISHED && game.matchWinner == Duelist.PET,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    if (skin != null) {
                        val graphics = remember(skin.id) { SkinGraphics(skin) }
                        PetAvatar(graphics, phase, emotion, Modifier.fillMaxSize(), description = petName)
                        PetHands(gesture, remember(skin.id) { hexColor(skin.colors.body) }, Modifier.fillMaxSize())
                    }
                }
                val userAction = game.lastTurn?.user
                DuelistCard(
                    name = stringResource(Res.string.vaq_you),
                    badge = if (stage == Stage.CHOOSING || userAction == null) "🤠" else emojiFor(userAction),
                    game = game, who = Duelist.USER,
                    winner = stage == Stage.FINISHED && game.matchWinner == Duelist.USER,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    Text("🤠", fontSize = 64.sp, modifier = Modifier.align(Alignment.Center))
                }
            }
            shot?.let { ShotOverlay(it, shotProgress.value, Modifier.fillMaxSize()) }
        }

        if (stage == Stage.FINISHED) {
            MatchEndCard(game, petName)
            Button(
                onClick = { matchKey++ },
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary),
            ) { Text("↻  " + stringResource(Res.string.vaq_play_again), style = MaterialTheme.typography.labelLarge) }
        } else {
            History(game, petName)
            // Botones grandes (2×2, ≥ 64 dp): cada acción con su color, icono y una pista corta.
            val reflectorLeft = game.reflectorUsesLeft(Duelist.USER)
            val actions = DuelAction.entries.filter { it != DuelAction.REFLECT || rules.reflectorEnabled }
            for (row in actions.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (action in row) {
                        ActionButton(
                            action = action,
                            hint = when (action) {
                                DuelAction.RELOAD -> stringResource(Res.string.vaq_hint_reload)
                                DuelAction.SHOOT -> stringResource(Res.string.vaq_hint_shoot)
                                DuelAction.BLOCK -> stringResource(Res.string.vaq_hint_block)
                                DuelAction.REFLECT -> when (reflectorLeft) {
                                    null -> stringResource(Res.string.vaq_hint_block)
                                    0 -> stringResource(Res.string.vaq_hint_none)
                                    else -> stringResource(Res.string.vaq_hint_reflect, reflectorLeft)
                                }
                            },
                            enabled = canChoose && game.isLegal(Duelist.USER, action),
                            onClick = { choices.trySend(action) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DifficultyPicker(selected: Difficulty, onSelect: (Difficulty) -> Unit) {
    val label = stringResource(Res.string.vaq_difficulty)
    val c = PetColors
    Row(Modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (d in Difficulty.entries) {
            val on = d == selected
            Box(
                Modifier.heightIn(min = 44.dp)
                    .background(if (on) c.primaryContainer else c.surface, RoundedCornerShape(50))
                    .border(if (on) 2.dp else 1.dp, if (on) c.primary else c.outline, RoundedCornerShape(50))
                    .clip(RoundedCornerShape(50))
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(d) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    (if (on) "✓ " else "") + stringResource(
                        when (d) {
                            Difficulty.EASY -> Res.string.vaq_difficulty_easy
                            Difficulty.NORMAL -> Res.string.vaq_difficulty_normal
                            Difficulty.HARD -> Res.string.vaq_difficulty_hard
                        },
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (on) c.onPrimaryContainer else c.ink,
                )
            }
        }
    }
}

/** Canto con la sílaba actual resaltada: «VA · que · ri · to». */
@Composable
private fun ChantText(syllables: List<String>, beat: Int) {
    val c = PetColors
    val text = buildAnnotatedString {
        syllables.forEachIndexed { i, syllable ->
            if (i > 0) append(" · ")
            val style = when {
                i == beat -> SpanStyle(color = c.secondary, fontWeight = FontWeight.Black)
                i < beat -> SpanStyle(color = c.ink)
                else -> SpanStyle(color = c.ink.copy(alpha = 0.3f))
            }
            withStyle(style) { append(if (i == beat) syllable.uppercase() else syllable.lowercase()) }
        }
    }
    Text(text, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
}

/**
 * Tarjeta de un vaquero: jugada revelada arriba, figura en el centro y, debajo, estrellas, balas
 * y usos del Reflector. Las dos tarjetas son iguales para que el duelo se vea equilibrado.
 */
@Composable
private fun DuelistCard(
    name: String,
    badge: String,
    game: VaqueritoState,
    who: Duelist,
    winner: Boolean,
    modifier: Modifier = Modifier,
    figure: @Composable BoxScope.() -> Unit,
) {
    val c = PetColors
    val cowboy = game.cowboy(who)
    val score = if (who == Duelist.USER) game.userScore else game.petScore
    val target = game.rules.roundsToWin
    Column(
        modifier
            .background(if (winner) c.successContainer else c.surface, RoundedCornerShape(24.dp))
            .border(if (winner) 3.dp else 1.5.dp, if (winner) c.success else c.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.background(c.surfaceLow, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) { Text(badge, fontSize = 30.sp) }
        Box(Modifier.weight(1f).fillMaxWidth(), content = figure)
        Text(name, style = MaterialTheme.typography.titleMedium, color = c.ink, maxLines = 1)
        val scoreDescription = stringResource(Res.string.vaq_score_description, game.userScore, name, game.petScore)
        Text(
            stars(score, target), fontSize = 18.sp,
            modifier = Modifier.clearAndSetSemantics { contentDescription = scoreDescription },
        )
        val bulletsDescription = stringResource(Res.string.vaq_bullets_description, name, cowboy.bullets)
        Row(
            Modifier.heightIn(min = 22.dp).clearAndSetSemantics { contentDescription = bulletsDescription },
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (cowboy.bullets == 0) {
                Text(stringResource(Res.string.vaq_bullets, 0), style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
            } else {
                repeat(cowboy.bullets.coerceAtMost(5)) { BulletIcon() }
                if (cowboy.bullets > 5) Text("+", style = MaterialTheme.typography.labelMedium, color = c.ink)
            }
        }
        if (game.rules.lives > 1) Text(stringResource(Res.string.vaq_lives, cowboy.lives), style = MaterialTheme.typography.labelSmall, color = c.ink)
        game.reflectorUsesLeft(who)?.let {
            Text("🪞 " + stringResource(Res.string.vaq_reflector_left, it), style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
        }
    }
}

/** Bala de juguete pequeña (la misma que vuela en la animación), para contar balas. */
@Composable
private fun BulletIcon() {
    Canvas(Modifier.size(width = 18.dp, height = 10.dp)) {
        drawRoundRect(TOY_GOLD, cornerRadius = CornerRadius(size.height / 2f))
        drawRoundRect(TOY_INK, cornerRadius = CornerRadius(size.height / 2f), style = Stroke(1.5.dp.toPx()))
    }
}

/** Historial de la ronda: «Pipo | Tú» por turno; solo los 3 últimos para no distraer. */
@Composable
private fun History(game: VaqueritoState, petName: String) {
    if (game.roundTurns.isEmpty()) return
    val c = PetColors
    val first = (game.roundTurns.size - 3).coerceAtLeast(0)
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Text(stringResource(Res.string.vaq_history), style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
        game.roundTurns.drop(first).forEachIndexed { i, turn ->
            val description = stringResource(
                Res.string.vaq_history_turn, first + i + 1, petName,
                stringResource(labelFor(turn.pet)), stringResource(labelFor(turn.user)),
            )
            Box(
                Modifier.background(c.surfaceLow, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp)
                    .clearAndSetSemantics { contentDescription = description },
            ) { Text("${emojiFor(turn.pet)} | ${emojiFor(turn.user)}", fontSize = 15.sp) }
        }
    }
}

/** Fin de la partida: trofeo, quién ganó y el marcador final. */
@Composable
private fun MatchEndCard(game: VaqueritoState, petName: String) {
    val c = PetColors
    val userWon = game.matchWinner == Duelist.USER
    val pop = remember { Animatable(0.7f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    Column(
        Modifier.fillMaxWidth().scale(pop.value)
            .background(if (userWon) c.successContainer else c.tertiaryContainer, RoundedCornerShape(24.dp))
            .border(2.dp, if (userWon) c.success else c.tertiary, RoundedCornerShape(24.dp))
            .padding(14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (userWon) "🏆" else "🤝", fontSize = 36.sp)
        Text(
            if (userWon) stringResource(Res.string.vaq_user_wins_match) else stringResource(Res.string.vaq_pet_wins_match, petName),
            style = MaterialTheme.typography.titleLarge, color = c.ink, textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.vaq_score_description, game.userScore, petName, game.petScore),
            style = MaterialTheme.typography.labelMedium, color = c.inkSoft,
        )
    }
}

@Composable
private fun ActionButton(action: DuelAction, hint: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = PetColors
    val (accent, container) = when (action) {
        DuelAction.RELOAD -> c.reload
        DuelAction.SHOOT -> c.shoot
        DuelAction.BLOCK -> c.block
        DuelAction.REFLECT -> c.reflect
    }
    val label = stringResource(labelFor(action))
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.height(72.dp)
            .background(if (enabled) container else c.disabled, shape)
            .border(2.dp, if (enabled) accent else c.disabled, shape)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$label. $hint" }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        Text(emojiFor(action), fontSize = 28.sp, modifier = Modifier.alpha(if (enabled) 1f else 0.4f))
        Column {
            Text(label, style = MaterialTheme.typography.titleSmall, color = if (enabled) c.ink else c.onDisabled, maxLines = 1)
            Text(hint, style = MaterialTheme.typography.labelSmall, color = if (enabled) accent else c.onDisabled, maxLines = 1)
        }
    }
}

/**
 * Bala de juguete que vuela entre los vaqueros. Pipo está a la izquierda (centro de su tarjeta,
 * ~25 % del ancho) y el niño a la derecha (~75 %). Sin violencia gráfica: al impactar solo sale una estrella.
 */
@Composable
private fun ShotOverlay(fx: ShotFx, progress: Float, modifier: Modifier) {
    Canvas(modifier) {
        val y = size.height * 0.45f
        val petX = size.width * 0.25f
        val userX = size.width * 0.75f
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
