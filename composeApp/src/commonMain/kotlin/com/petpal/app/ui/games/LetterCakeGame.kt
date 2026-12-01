package com.petpal.app.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.min
import com.petpal.app.resources.Res
import com.petpal.app.resources.game_exit
import com.petpal.app.resources.lc_hint
import com.petpal.app.resources.lc_hint_description
import com.petpal.app.resources.lc_hit
import com.petpal.app.resources.lc_key_description
import com.petpal.app.resources.lc_loading
import com.petpal.app.resources.lc_miss
import com.petpal.app.resources.lc_misses
import com.petpal.app.resources.lc_pet_won
import com.petpal.app.resources.lc_saved
import com.petpal.app.resources.lc_so_good
import com.petpal.app.resources.lc_yay
import com.petpal.app.resources.lc_slices_left
import com.petpal.app.resources.lc_slot_description
import com.petpal.app.resources.lc_slot_hidden
import com.petpal.app.resources.lc_start
import com.petpal.app.resources.lc_title
import com.petpal.app.resources.lc_user_won
import com.petpal.app.resources.lc_yum
import com.petpal.app.resources.ttt_back_to_pet
import com.petpal.app.resources.ttt_play_again
import com.petpal.app.ui.PetAvatar
import com.petpal.app.ui.PetColors
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.games.lettercake.CakeWord
import com.petpal.shared.games.lettercake.GuessResult
import com.petpal.shared.games.lettercake.LetterCake
import com.petpal.shared.games.lettercake.LetterCakeState
import com.petpal.shared.games.lettercake.LetterCakeWordBank
import com.petpal.shared.skins.PetSkin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * «Pastel de letras»: el niño adivina una palabra letra a letra. Con cada letra fallada, la
 * mascota se come un pedazo del pastel (el pedazo vuela hasta su boca, mastica, migas y «¡Ñam!»).
 * Gana el niño si descubre la palabra antes de que se acabe el pastel. Lógica en :shared
 * ([LetterCake]); las palabras salen de composeResources/files/words/<idioma>.txt.
 */
/** Lee la lista local de palabras de un idioma (respaldo cuando el servidor no da palabras nuevas). */
suspend fun readLocalWords(language: String): String = Res.readBytes("files/words/$language.txt").decodeToString()

@Composable
fun LetterCakeGame(
    /** Banco de palabras (nuevas del servidor primero, lista local de respaldo). */
    words: LetterCakeWordBank,
    skin: PetSkin?,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Idioma de la interfaz: el mismo que decide los textos (es → lista española y teclado con ñ).
    val language = if (Locale.current.language == "es") "es" else "en"
    // Pedir palabras nuevas no debe cortarse al cambiar de partida: ámbito de toda la pantalla.
    val screenScope = rememberCoroutineScope()
    val firstWord by produceState<CakeWord?>(null, language) {
        value = words.next(language)
        screenScope.launch { words.refill(language) }
    }
    val first = firstWord
    if (first == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(Res.string.lc_loading), style = MaterialTheme.typography.titleLarge, color = PetColors.ink)
        }
        return
    }
    LetterCakeBoard(
        firstWord = first,
        nextWord = {
            val next = words.next(language)
            screenScope.launch { words.refill(language) }
            next
        },
        alphabet = LetterCake.alphabet(language),
        skin = skin, phase = phase, say = say, playSound = playSound, onFinished = onFinished, modifier = modifier,
    )
}

/** Último mensaje de la partida (el resultado final se deriva del estado). */
private sealed interface CakeMessage {
    data object Start : CakeMessage
    data class Hit(val letter: Char) : CakeMessage
    data class Miss(val letter: Char) : CakeMessage
}

@Composable
private fun LetterCakeBoard(
    firstWord: CakeWord,
    nextWord: suspend () -> CakeWord,
    alphabet: List<Char>,
    skin: PetSkin?,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome) -> Unit,
    modifier: Modifier,
) {
    val c = PetColors
    val petName = skin?.name?.forLocale(Locale.current.toLanguageTag()) ?: "🐾"
    val currentSay by rememberUpdatedState(say)
    val currentPlaySound by rememberUpdatedState(playSound)
    val scope = rememberCoroutineScope()

    var matchKey by remember { mutableIntStateOf(0) }
    var word by remember { mutableStateOf(firstWord) }
    var game by remember(matchKey) { mutableStateOf(LetterCakeState(word)) }
    var message by remember(matchKey) { mutableStateOf<CakeMessage>(CakeMessage.Start) }
    var hintShown by remember(matchKey) { mutableStateOf(false) }
    var emotion by remember(matchKey) { mutableStateOf(Emotion.HAPPY) }
    /** Animación en curso (el pedazo vuela o la mascota mastica): el teclado espera. */
    var busy by remember(matchKey) { mutableStateOf(false) }
    /** Pedazo que va volando hacia la boca (null = ninguno). */
    var flyingSlice by remember(matchKey) { mutableStateOf<Int?>(null) }
    var chewing by remember(matchKey) { mutableStateOf(false) }
    val fly = remember { Animatable(0f) }
    val chew = remember { Animatable(0f) }

    // Saludo al empezar cada partida.
    LaunchedEffect(matchKey) { currentSay(speakable(getString(Res.string.lc_start)), VoiceStyle.NORMAL) }

    val showEnd = game.isOver && !busy
    val outcome = when {
        !showEnd -> null
        game.isWon -> GameOutcome.USER_WON
        else -> GameOutcome.PET_WON
    }
    // Final: sonido, cara y frase (una vez por partida, cuando acaba la última animación).
    LaunchedEffect(outcome) {
        when (outcome) {
            GameOutcome.USER_WON -> {
                emotion = Emotion.HAPPY // buen perdedor: celebra con el niño
                currentPlaySound(GameSound.WIN)
                currentSay(speakable(getString(Res.string.lc_user_won)), VoiceStyle.NORMAL)
            }
            GameOutcome.PET_WON -> {
                emotion = Emotion.EXCITED
                currentPlaySound(GameSound.LOSE)
                currentSay(speakable(getString(Res.string.lc_pet_won, game.word.text.uppercase())), VoiceStyle.NORMAL)
            }
            else -> Unit
        }
    }

    fun onLetter(letter: Char) {
        if (busy) return
        val (next, result) = LetterCake.guess(game, letter) ?: return
        when (result) {
            GuessResult.HIT -> {
                game = next
                message = CakeMessage.Hit(letter)
                currentPlaySound(GameSound.CORRECT)
                emotion = Emotion.SURPRISED
                scope.launch { delay(700); if (!game.isOver) emotion = Emotion.HAPPY }
            }
            GuessResult.MISS -> scope.launch {
                busy = true
                message = CakeMessage.Miss(letter)
                emotion = Emotion.EXCITED
                // El pastel ya muestra un pedazo menos; ese pedazo se dibuja volando hasta la boca.
                flyingSlice = next.slicesLeft
                game = next
                fly.snapTo(0f)
                fly.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
                flyingSlice = null
                currentPlaySound(GameSound.MUNCH)
                chewing = true
                chew.snapTo(0f)
                chew.animateTo(1f, tween(950, easing = LinearEasing))
                chewing = false
                if (!next.isOver) emotion = Emotion.CURIOUS
                busy = false
            }
        }
    }

    val statusText = when {
        outcome == GameOutcome.USER_WON -> stringResource(Res.string.lc_user_won)
        outcome == GameOutcome.PET_WON -> stringResource(Res.string.lc_pet_won, game.word.text.uppercase())
        else -> when (val m = message) {
            CakeMessage.Start -> stringResource(Res.string.lc_start)
            is CakeMessage.Hit -> stringResource(Res.string.lc_hit, m.letter.uppercase())
            is CakeMessage.Miss -> stringResource(Res.string.lc_miss, m.letter.uppercase())
        }
    }
    val statusIcon = when {
        outcome == GameOutcome.USER_WON -> "🎉"
        outcome == GameOutcome.PET_WON -> "🍰"
        message is CakeMessage.Hit -> "✨"
        message is CakeMessage.Miss -> "😋"
        else -> "🎂"
    }
    val statusColor = when {
        outcome == GameOutcome.USER_WON -> c.successContainer
        outcome == GameOutcome.PET_WON -> c.tertiaryContainer
        message is CakeMessage.Hit -> c.successContainer
        message is CakeMessage.Miss -> c.secondaryContainer
        else -> c.surface
    }

    Column(
        modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Cabecera: salir + título. Fija arriba: al terminar el contenido es más corto y, si se
        // centrara con el resto, la cabecera bajaría dejando una franja vacía encima.
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (outcome == null) {
                OutlinedButton(
                    onClick = { onFinished(GameOutcome.ABANDONED) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    border = BorderStroke(1.5.dp, c.outline),
                ) { Text("← " + stringResource(Res.string.game_exit), color = c.ink, style = MaterialTheme.typography.labelMedium) }
            }
            Text(
                stringResource(Res.string.lc_title), style = MaterialTheme.typography.titleLarge, color = c.ink,
                textAlign = if (outcome == null) TextAlign.End else TextAlign.Center, modifier = Modifier.weight(1f),
            )
        }

        // El resto, centrado en vertical en el espacio que queda: en pantallas altas no quedan
        // huecos enormes (feedback de Stitch).
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
        // Mensaje de la mascota (acierto, «¡Ñam!» o resultado).
        Row(
            Modifier.fillMaxWidth()
                .background(statusColor, RoundedCornerShape(20.dp))
                .border(1.5.dp, c.outline.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(statusIcon, style = MaterialTheme.typography.titleLarge)
            Text(statusText, style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.padding(start = 10.dp))
        }

        // Escenario: la mascota a la izquierda, el pastel a la derecha y el pedazo volando entre ambos.
        CakeStage(
            skin = skin,
            petName = petName,
            phase = if (chewing) PetPhase.SPEAKING else phase, // la boca se mueve al masticar
            emotion = emotion,
            slicesLeft = game.slicesLeft,
            totalSlices = game.totalSlices,
            flyingSlice = flyingSlice,
            fly = { fly.value },
            chewing = chewing,
            chew = { chew.value },
            outcome = outcome,
            // Escenario en tarjeta de alto acotado (Stitch): cabe en pantallas pequeñas y no deja huecos en las altas.
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 150.dp, max = 230.dp),
        )

        // Pista: la categoría siempre; el dibujo (emoji), si el niño la pide.
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (!hintShown && !game.isOver) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            Text(
                (if (hintShown || game.isOver) game.word.emoji + "  " else "🏷️  ") + game.word.category,
                style = MaterialTheme.typography.titleMedium, color = c.onTertiaryContainer,
                modifier = Modifier.background(c.tertiaryContainer, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 8.dp),
            )
            if (!hintShown && !game.isOver) {
                val hintDescription = stringResource(Res.string.lc_hint_description)
                OutlinedButton(
                    onClick = { hintShown = true },
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = hintDescription },
                    border = BorderStroke(1.5.dp, c.outline),
                ) { Text(stringResource(Res.string.lc_hint), color = c.ink, style = MaterialTheme.typography.labelMedium) }
            }
        }

        WordSlots(game.word.text, game.revealed, revealAll = outcome == GameOutcome.PET_WON)

        if (game.misses.isNotEmpty()) {
            Text(
                stringResource(Res.string.lc_misses, game.misses.joinToString(" ") { it.uppercase() }),
                style = MaterialTheme.typography.labelMedium, color = c.inkSoft,
            )
        }

        if (outcome != null) {
            Button(
                onClick = { scope.launch { word = nextWord(); matchKey++ } },
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary),
            ) { Text("↻  " + stringResource(Res.string.ttt_play_again), style = MaterialTheme.typography.labelLarge) }
            OutlinedButton(
                onClick = { onFinished(outcome) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.5.dp, c.outline),
            ) { Text(stringResource(Res.string.ttt_back_to_pet, petName), color = c.ink, style = MaterialTheme.typography.labelLarge) }
        } else {
            LetterKeyboard(
                alphabet = alphabet,
                hits = game.hits,
                misses = game.misses,
                enabled = !busy,
                onLetter = ::onLetter,
            )
        }
        }
    }
}

/** Quita emojis y símbolos antes de decirlo en voz alta (el TTS los leería por su nombre). */
private fun speakable(text: String): String =
    text.filter { it.isLetterOrDigit() || it.isWhitespace() || it in ".,;:!?¡¿'«»-" }.trim()

@Composable
private fun CakeStage(
    skin: PetSkin?,
    petName: String,
    phase: PetPhase,
    emotion: Emotion,
    slicesLeft: Int,
    totalSlices: Int,
    flyingSlice: Int?,
    fly: () -> Float,
    chewing: Boolean,
    chew: () -> Float,
    outcome: GameOutcome?,
    modifier: Modifier,
) {
    val c = PetColors
    val look = CakeLook(c.cakeFrosting, c.cakeSponge, c.cakeBerry, c.cakeCream, c.cakePlate, c.ink)
    val sliceDescription = stringResource(Res.string.lc_slices_left, slicesLeft, totalSlices)
    val ring = if (outcome == GameOutcome.USER_WON) c.success else null
    val cardShape = RoundedCornerShape(28.dp)
    BoxWithConstraints(
        modifier
            .background(c.surface, cardShape)
            .border(1.5.dp, (ring ?: c.outline).copy(alpha = if (ring != null) 0.8f else 0.4f), cardShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        val petSize: Dp = min(maxHeight, maxWidth * 0.48f)
        val cakeSize: Dp = min(maxHeight * 0.95f, maxWidth * 0.48f)
        val petTop = (maxHeight - petSize) / 2
        val cakeLeft = maxWidth - cakeSize
        val cakeTop = (maxHeight - cakeSize) / 2

        if (skin != null) {
            val graphics = remember(skin.id) { SkinGraphics(skin) }
            PetAvatar(graphics, phase, emotion, Modifier.offset(y = petTop).size(petSize), description = petName)
        }
        Canvas(Modifier.offset(x = cakeLeft, y = cakeTop).size(cakeSize).semantics { contentDescription = sliceDescription }) {
            val r = size.minDimension * CAKE_RADIUS
            val center = Offset(size.width / 2, size.height / 2 - r * 0.06f)
            drawPlate(center, r, look)
            ring?.let { drawCircle(it, radius = r * 1.3f, center = center, style = Stroke(r * 0.06f)) }
            // Migas en el plato donde había pedazos (excepto el que va volando).
            for (i in slicesLeft until totalSlices) if (i != flyingSlice) drawCrumbs(center, r, i, totalSlices, look)
            drawCake(center, r, 0 until slicesLeft, totalSlices, look, strokeWidth = r * 0.035f)
        }
        // Contador de pedazos (texto, además del dibujo); al ganar, «4/6 a salvo».
        val (counterFill, counterInk) = when (outcome) {
            GameOutcome.USER_WON -> c.successContainer to c.onSuccessContainer
            GameOutcome.PET_WON -> c.secondaryContainer to c.onSecondaryContainer
            else -> c.surfaceLow to c.ink
        }
        Text(
            if (outcome == GameOutcome.USER_WON) stringResource(Res.string.lc_saved, slicesLeft, totalSlices) else "$slicesLeft/$totalSlices",
            style = MaterialTheme.typography.labelMedium, color = counterInk,
            modifier = Modifier.align(Alignment.BottomEnd)
                .background(counterFill, RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 2.dp),
        )

        // Capa de animación: pedazo volando hasta la boca y migas al masticar.
        val density = LocalDensity.current
        val petSizePx = with(density) { petSize.toPx() }
        val petTopPx = with(density) { petTop.toPx() }
        val cakeLeftPx = with(density) { cakeLeft.toPx() }
        val cakeTopPx = with(density) { cakeTop.toPx() }
        val cakeSizePx = with(density) { cakeSize.toPx() }
        Canvas(Modifier.fillMaxSize()) {
            val r = cakeSizePx * CAKE_RADIUS
            val cakeCenter = Offset(cakeLeftPx + cakeSizePx / 2, cakeTopPx + cakeSizePx / 2 - r * 0.06f)
            // Boca de la mascota: en el lienzo de 200×200 del avatar está en (100, ~138).
            val mouth = Offset(petSizePx / 2, petTopPx + petSizePx * 0.69f)
            flyingSlice?.let { index ->
                val t = fly()
                val start = polar(cakeCenter, r * 0.55f, midAngle(index, totalSlices))
                val lift = sin(t * PI.toFloat()) * size.height * 0.22f // arco hacia arriba
                val pos = Offset(start.x + (mouth.x - start.x) * t, start.y + (mouth.y - start.y) * t - lift)
                val k = 1f - 0.65f * t
                translate(pos.x - start.x, pos.y - start.y) {
                    rotate(-40f * t, pivot = start) {
                        scale(k, k, pivot = start) {
                            drawCake(cakeCenter, r, index..index, totalSlices, look, strokeWidth = r * 0.035f)
                        }
                    }
                }
            }
            if (chewing) {
                val t = chew()
                repeat(CRUMBS) { i ->
                    val angle = (i / CRUMBS.toFloat()) * PI.toFloat() + 0.3f
                    val speed = petSizePx * (0.18f + 0.05f * (i % 3))
                    val p = Offset(
                        mouth.x + cos(angle) * speed * t * (if (i % 2 == 0) 1f else -1f),
                        mouth.y + petSizePx * 0.05f + sin(angle) * speed * 0.3f * t + petSizePx * 0.35f * t * t,
                    )
                    drawCircle(look.sponge.copy(alpha = 1f - t), radius = r * 0.05f, center = p)
                }
            }
        }
        // Globo encima de la mascota: «¡Ñam!» al masticar, «¡Bien!» si gana el niño, «¡Qué rico!» si gana ella.
        val bubble = when {
            chewing -> Res.string.lc_yum
            outcome == GameOutcome.USER_WON -> Res.string.lc_yay
            outcome == GameOutcome.PET_WON -> Res.string.lc_so_good
            else -> null
        }
        if (bubble != null) {
            val pop = remember(bubble) { Animatable(0.4f) }
            LaunchedEffect(bubble) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
            Text(
                stringResource(bubble),
                style = MaterialTheme.typography.headlineSmall, color = c.onSecondaryContainer,
                modifier = Modifier.offset(x = petSize * 0.55f, y = (petTop - 6.dp).coerceAtLeast(0.dp))
                    .scale(pop.value)
                    .background(c.secondaryContainer, RoundedCornerShape(16.dp))
                    .border(1.5.dp, c.secondary, RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            )
        }
    }
}

/** Huecos de la palabra: letra descubierta o raya. Al perder se muestran las que faltaban, en otro color. */
@Composable
private fun WordSlots(word: String, revealed: List<Char?>, revealAll: Boolean) {
    val c = PetColors
    val hidden = stringResource(Res.string.lc_slot_hidden)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val gap = 6.dp
        val slot = min(46.dp, (maxWidth - gap * (word.length - 1)) / word.length)
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            word.forEachIndexed { i, original ->
                val shown = revealed[i]
                val missing = shown == null && revealAll
                val letter = shown ?: original.takeIf { revealAll }
                val description = stringResource(Res.string.lc_slot_description, i + 1, letter?.uppercase() ?: hidden)
                val pop = remember { Animatable(1f) }
                LaunchedEffect(shown) {
                    if (shown != null) { pop.snapTo(0.5f); pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
                }
                val (fill, stroke) = when {
                    missing -> c.secondaryContainer to c.secondary
                    shown != null -> c.successContainer to c.success
                    else -> c.surface to c.outline
                }
                Box(
                    Modifier.size(slot, slot * 1.15f)
                        .background(fill, RoundedCornerShape(12.dp))
                        .border(2.dp, stroke, RoundedCornerShape(12.dp))
                        .semantics { contentDescription = description },
                    contentAlignment = Alignment.Center,
                ) {
                    if (letter != null) {
                        Text(
                            letter.uppercase(), style = MaterialTheme.typography.headlineSmall,
                            color = if (missing) c.onSecondaryContainer else c.onSuccessContainer,
                            modifier = Modifier.scale(pop.value),
                        )
                    }
                }
            }
        }
    }
}

/** Teclado grande en orden alfabético (6 por fila, teclas de 48 dp como mínimo). */
@Composable
private fun LetterKeyboard(
    alphabet: List<Char>,
    hits: Set<Char>,
    misses: Set<Char>,
    enabled: Boolean,
    onLetter: (Char) -> Unit,
) {
    val c = PetColors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        alphabet.chunked(KEYS_PER_ROW).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Última fila incompleta: centrada, con teclas del mismo ancho.
                val pad = (KEYS_PER_ROW - row.size) / 2f
                if (pad > 0f) Spacer(Modifier.weight(pad))
                row.forEach { letter ->
                    val used = letter in hits || letter in misses
                    val (fill, ink) = when (letter) {
                        in hits -> c.successContainer to c.onSuccessContainer
                        in misses -> c.disabled to c.onDisabled
                        else -> c.surface to c.ink
                    }
                    val description = stringResource(Res.string.lc_key_description, letter.uppercase())
                    val shape = RoundedCornerShape(14.dp)
                    Box(
                        Modifier.weight(1f).height(50.dp)
                            .background(fill, shape)
                            .border(if (used) 1.dp else 2.dp, if (used) c.outline.copy(alpha = 0.4f) else c.outline, shape)
                            .clip(shape)
                            .clickable(enabled = enabled && !used, role = Role.Button) { onLetter(letter) }
                            .semantics { contentDescription = description },
                        contentAlignment = Alignment.Center,
                    ) {
                        // Fallada: la letra se queda, apagada, con un punto coral debajo (Stitch).
                        Text(
                            letter.uppercase(), style = MaterialTheme.typography.titleLarge,
                            color = if (letter in misses) ink.copy(alpha = 0.55f) else ink,
                        )
                        if (letter in misses) {
                            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(6.dp).background(c.secondary, RoundedCornerShape(50)))
                        }
                    }
                }
                if (pad > 0f) Spacer(Modifier.weight(pad))
            }
        }
    }
}

// ---------- Dibujo del pastel (vista de arriba con un poco de grosor) ----------

private const val KEYS_PER_ROW = 6
private const val CRUMBS = 7
/** Radio del pastel respecto al lado de su lienzo (el plato es un poco mayor). */
private const val CAKE_RADIUS = 0.38f

private class CakeLook(
    val frosting: Color,
    val sponge: Color,
    val berry: Color,
    val cream: Color,
    val plate: Color,
    val ink: Color,
)

private fun startAngle(index: Int, total: Int): Float = -90f + index * 360f / total
private fun midAngle(index: Int, total: Int): Float = startAngle(index, total) + 180f / total

private fun polar(center: Offset, distance: Float, degrees: Float): Offset {
    val rad = degrees * PI.toFloat() / 180f
    return Offset(center.x + cos(rad) * distance, center.y + sin(rad) * distance)
}

private fun DrawScope.drawPlate(center: Offset, r: Float, look: CakeLook) {
    val plateR = r * 1.22f
    drawCircle(look.ink.copy(alpha = 0.08f), radius = plateR, center = center + Offset(0f, r * 0.10f))
    drawCircle(look.plate, radius = plateR, center = center)
    drawCircle(look.ink.copy(alpha = 0.35f), radius = plateR, center = center, style = Stroke(r * 0.03f))
    drawCircle(look.ink.copy(alpha = 0.10f), radius = r * 1.06f, center = center, style = Stroke(r * 0.02f))
}

private fun DrawScope.drawCrumbs(center: Offset, r: Float, index: Int, total: Int, look: CakeLook) {
    val mid = midAngle(index, total)
    listOf(0.35f to -8f, 0.6f to 6f, 0.8f to -3f).forEach { (d, da) ->
        drawCircle(look.sponge, radius = r * 0.045f, center = polar(center, r * d, mid + da))
    }
}

/**
 * Dibuja los pedazos [slices] de un pastel de [total]: primero la masa desplazada hacia abajo
 * (da grosor), luego el glaseado, las líneas de corte y la nata con su fresa.
 */
private fun DrawScope.drawCake(center: Offset, r: Float, slices: IntRange, total: Int, look: CakeLook, strokeWidth: Float) {
    if (slices.isEmpty()) return
    val sweep = 360f / total
    val topLeft = Offset(center.x - r, center.y - r)
    val size = Size(r * 2, r * 2)
    val depth = Offset(0f, r * 0.14f)
    val outline = Stroke(width = strokeWidth)
    for (i in slices) {
        drawArc(look.sponge, startAngle(i, total), sweep, useCenter = true, topLeft = topLeft + depth, size = size)
        drawArc(look.ink.copy(alpha = 0.6f), startAngle(i, total), sweep, useCenter = true, topLeft = topLeft + depth, size = size, style = outline)
    }
    for (i in slices) {
        drawArc(look.frosting, startAngle(i, total), sweep, useCenter = true, topLeft = topLeft, size = size)
        drawArc(look.ink.copy(alpha = 0.7f), startAngle(i, total), sweep, useCenter = true, topLeft = topLeft, size = size, style = outline)
    }
    for (i in slices) {
        val spot = polar(center, r * 0.72f, midAngle(i, total))
        drawCircle(look.cream, radius = r * 0.13f, center = spot)
        drawCircle(look.ink.copy(alpha = 0.35f), radius = r * 0.13f, center = spot, style = Stroke(strokeWidth * 0.7f))
        val berry = spot + Offset(0f, -r * 0.05f)
        drawCircle(look.berry, radius = r * 0.075f, center = berry)
        drawCircle(look.cream.copy(alpha = 0.8f), radius = r * 0.022f, center = berry + Offset(-r * 0.025f, -r * 0.025f))
    }
}
