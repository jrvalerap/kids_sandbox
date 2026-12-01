package com.petpal.app.ui

import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.petpal.app.resources.Res
import com.petpal.app.resources.app_title
import com.petpal.app.resources.done_talking
import com.petpal.app.resources.greeting
import com.petpal.app.resources.hide_keyboard
import com.petpal.app.resources.listening_hint
import com.petpal.app.resources.look_button
import com.petpal.app.resources.my_turn
import com.petpal.app.resources.my_turn_description
import com.petpal.app.resources.notice_ok
import com.petpal.app.resources.phase_idle
import com.petpal.app.resources.phase_listening
import com.petpal.app.resources.phase_singing
import com.petpal.app.resources.phase_speaking
import com.petpal.app.resources.phase_thinking
import com.petpal.app.resources.show_keyboard
import com.petpal.app.resources.talk
import com.petpal.app.resources.thinking
import com.petpal.app.resources.resting
import com.petpal.app.resources.time_up_banner
import com.petpal.app.resources.type_placeholder
import com.petpal.app.ui.games.LetterCakeGame
import com.petpal.app.ui.games.TicTacToeGame
import com.petpal.app.ui.games.VaqueritoGame
import com.petpal.app.ui.games.arcade.ArcadeGame
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.protocol.GameId
import com.petpal.protocol.PetPersonality
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.PetUiState
import com.petpal.shared.skins.PetSkin
import org.jetbrains.compose.resources.stringResource

/** Pantalla raíz. Sin estado propio relevante: todo sale de [PetViewModel.state] (UDF). */
@Composable
fun PetApp(
    viewModel: PetViewModel,
    requestMicPermission: (onGranted: () -> Unit) -> Unit,
    language: LanguageSettings,
    /** Servidor elegible desde el menú (solo desarrollo); null = sin la opción. */
    server: com.petpal.shared.data.BackendSettings? = null,
) {
    val state by viewModel.state.collectAsState()
    val skins by viewModel.skins.collectAsState()
    val theme by viewModel.theme.collectAsState()
    val parental by viewModel.parental.collectAsState()
    var picking by remember { mutableStateOf(false) }
    PetTheme(theme) {
        Surface(Modifier.fillMaxSize(), color = PetColors.background) {
            val catalog = skins.catalog
            if (picking && catalog != null) {
                PetPicker(
                    catalog = catalog,
                    selectedId = skins.selected?.id,
                    onSelect = { viewModel.selectSkin(it); picking = false },
                    onClose = { picking = false },
                )
                return@Surface
            }
            AnimatedContent(targetState = state.activeGame, label = "screen") { game ->
                when (game) {
                    GameId.TIC_TAC_TOE -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        TicTacToeGame(
                            skin = skins.selected,
                            phase = state.phase,
                            onFinished = { viewModel.onGameFinished(GameId.TIC_TAC_TOE, it) },
                        )
                    }
                    GameId.VAQUERITO -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        VaqueritoGame(
                            skin = skins.selected,
                            phase = state.phase,
                            say = { text, style -> viewModel.sayInGame(text, style) },
                            playSound = viewModel::playSound,
                            onFinished = { viewModel.onGameFinished(GameId.VAQUERITO, it) },
                        )
                    }
                    // Minijuegos visuales (docs/MINIGAMES.md).
                    GameId.BALLOONS, GameId.MATH_BALLOONS, GameId.CRITTER_HUNT -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        ArcadeGame(
                            game = game,
                            skin = skins.selected,
                            familyId = skins.catalog?.families?.firstOrNull { f -> f.pets.any { it.id == skins.selected?.id } }?.id,
                            phase = state.phase,
                            say = { text, style -> viewModel.sayInGame(text, style) },
                            playSound = viewModel::playSound,
                            onFinished = { outcome, score, level -> viewModel.onGameFinished(game, outcome, score, level?.wireName) },
                        )
                    }
                    GameId.LETTER_CAKE -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        LetterCakeGame(
                            words = viewModel.letterCakeWords,
                            skin = skins.selected,
                            phase = state.phase,
                            say = { text, style -> viewModel.sayInGame(text, style) },
                            playSound = viewModel::playSound,
                            onFinished = { viewModel.onGameFinished(GameId.LETTER_CAKE, it) },
                        )
                    }
                    null -> PetHome(
                        state = state,
                        skin = skins.selected,
                        onChangePet = { picking = true },
                        menu = {
                            AppMenu(
                                onChangePet = { picking = true },
                                changePetEnabled = skins.selected != null,
                                language = language,
                                theme = theme,
                                onThemeSelected = viewModel::selectTheme,
                                server = server,
                                // Sin tiempo (límite diario) no hay juegos; solo los que los padres dejaron activos.
                                onOpenGame = viewModel::openGame.takeUnless { state.timeUp },
                                games = parental.policy.enabledGames,
                                openArea = parental.openArea,
                                onRequestArea = viewModel::requestArea,
                                onCloseArea = viewModel::closeArea,
                            )
                        },
                        onTalk = {
                            // Sin tiempo no se escucha (ni se pide el permiso del micrófono).
                            if (state.timeUp) return@PetHome
                            // Solo pedimos permiso si vamos a empezar a escuchar.
                            if (state.phase == PetPhase.IDLE) requestMicPermission(viewModel::onTalkPressed)
                            else viewModel.onTalkPressed()
                        },
                        onSend = viewModel::onTextSubmitted,
                        onDismissNotice = viewModel::dismissNotice,
                    )
                }
            }
            // Puerta parental y zona para padres (encima de cualquier pantalla).
            parental.gate?.let { gate ->
                ParentalGateDialog(
                    gate = gate,
                    onSubmit = viewModel::submitGateAnswer,
                    onNewQuestion = viewModel::newGateQuestion,
                    onCancel = viewModel::cancelGate,
                )
            }
            if (parental.openArea == ParentalArea.PARENTS) {
                ParentsDialog(
                    state = parental,
                    onDailyLimit = viewModel::setDailyLimit,
                    onExtraTime = viewModel::grantExtraTime,
                    onUnlockToday = viewModel::unlockToday,
                    onGameEnabled = viewModel::setGameEnabled,
                    onSingingEnabled = viewModel::setSingingEnabled,
                    onAgeBand = viewModel::setAgeBand,
                    onClose = viewModel::closeArea,
                )
            }
        }
    }
}

/** Colores de cada fase: etiqueta, globo y halo alrededor de Pipo. Nunca solo color: siempre con texto. */
private data class PhaseLook(val label: String, val accent: Color, val container: Color, val onContainer: Color)

@Composable
private fun phaseLook(phase: PetPhase): PhaseLook {
    val c = PetColors
    return when (phase) {
        PetPhase.IDLE -> PhaseLook(stringResource(Res.string.phase_idle), c.primary, c.primaryContainer, c.onPrimaryContainer)
        PetPhase.LISTENING -> PhaseLook(stringResource(Res.string.phase_listening), c.success, c.successContainer, c.onSuccessContainer)
        PetPhase.THINKING -> PhaseLook(stringResource(Res.string.phase_thinking), c.tertiary, c.tertiaryContainer, c.onTertiaryContainer)
        PetPhase.SPEAKING -> PhaseLook(stringResource(Res.string.phase_speaking), c.secondary, c.secondaryContainer, c.onSecondaryContainer)
        PetPhase.SINGING -> PhaseLook(stringResource(Res.string.phase_singing), c.secondary, c.secondaryContainer, c.onSecondaryContainer)
    }
}

@Composable
private fun PetHome(
    state: PetUiState,
    skin: PetSkin?,
    onChangePet: () -> Unit,
    menu: @Composable () -> Unit,
    onTalk: () -> Unit,
    onSend: (String) -> Unit,
    onDismissNotice: () -> Unit,
) {
    var typing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val look = phaseLook(state.phase)

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Barra superior: nombre de la app, «Aspecto» (acción de los niños, visible) y menú (idioma, tema).
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.app_title),
                style = MaterialTheme.typography.titleLarge, color = PetColors.ink,
                modifier = Modifier.weight(1f),
            )
            if (skin != null) {
                OutlinedButton(
                    onClick = onChangePet,
                    modifier = Modifier.heightIn(min = 48.dp),
                    border = BorderStroke(1.5.dp, PetColors.outline),
                ) { Text("🎨 " + stringResource(Res.string.look_button), style = MaterialTheme.typography.labelMedium, color = PetColors.ink) }
            }
            menu()
        }

        if (state.timeUp) {
            Text(
                stringResource(Res.string.time_up_banner),
                style = MaterialTheme.typography.bodyMedium, color = PetColors.onTertiaryContainer,
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth()
                    .background(PetColors.tertiaryContainer, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        state.notice?.let { notice ->
            // El aviso se cierra solo a los 8 s (también con «Entendido»), para que no quede fijo.
            LaunchedEffect(notice) { delay(8_000); onDismissNotice() }
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth()
                    .background(PetColors.errorContainer, RoundedCornerShape(20.dp))
                    .border(1.5.dp, PetColors.error.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(notice.resource), style = MaterialTheme.typography.bodyMedium,
                    color = PetColors.onErrorContainer, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismissNotice, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.notice_ok), color = PetColors.onErrorContainer)
                }
            }
        }

        SpeechBubble(
            text = when {
                state.phase == PetPhase.LISTENING -> state.partialTranscript.ifEmpty { stringResource(Res.string.listening_hint) }
                state.phase == PetPhase.THINKING && state.bubbleText.isEmpty() -> stringResource(Res.string.thinking)
                state.bubbleText.isEmpty() && state.history.isEmpty() -> stringResource(Res.string.greeting)
                else -> state.bubbleText
            },
            look = look,
            isUser = state.phase == PetPhase.LISTENING,
            personality = skin?.petPersonality,
            modifier = Modifier.padding(top = 12.dp).fillMaxWidth()
                // Con el teclado abierto el globo se limita (se desplaza) para dejar sitio a Pipo (≥ 96 dp).
                .heightIn(min = if (typing) 72.dp else 88.dp, max = if (typing) 96.dp else 220.dp),
        )

        // Escenario: halo del color de la fase + Pipo. Con el teclado abierto Pipo se encoge, pero sigue visible.
        Box(
            Modifier.fillMaxWidth().weight(1f).heightIn(min = 96.dp).padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            PhaseHalo(state.phase, look, Modifier.fillMaxSize())
            if (skin != null) {
                val graphics = remember(skin.id) { SkinGraphics(skin) }
                val name = skin.name.forLocale(Locale.current.toLanguageTag())
                PetAvatar(
                    graphics, state.phase, state.emotion, Modifier.fillMaxSize(0.82f),
                    description = "$name · ${look.label}",
                    // Movimiento, adorno y reacción de su personalidad (tocarla la hace reaccionar).
                    personalityDecor = true,
                )
            }
        }

        if (typing) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(500) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(Res.string.type_placeholder)) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                textStyle = MaterialTheme.typography.bodyMedium,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend(draft); draft = "" }),
            )
            Spacer(Modifier.size(10.dp))
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { typing = !typing },
                modifier = Modifier.height(64.dp),
                shape = RoundedCornerShape(32.dp),
                border = BorderStroke(1.5.dp, PetColors.outline),
            ) {
                Text(
                    stringResource(if (typing) Res.string.hide_keyboard else Res.string.show_keyboard),
                    style = MaterialTheme.typography.labelMedium, color = PetColors.ink, textAlign = TextAlign.Center,
                )
            }
            TalkButton(phase = state.phase, resting = state.timeUp, onClick = onTalk, modifier = Modifier.weight(1f))
        }
    }
}

/** Globo de diálogo con la etiqueta de la fase arriba («Te escucho…», «Hablando»…). */
@Composable
private fun SpeechBubble(
    text: String,
    look: PhaseLook,
    isUser: Boolean,
    modifier: Modifier = Modifier,
    /** Insignia de la personalidad de la mascota (Stitch: discreta, arriba a la derecha del globo). */
    personality: PetPersonality? = null,
) {
    val border by animateColorAsState(look.accent.copy(alpha = 0.45f), label = "bubbleBorder")
    Column(
        modifier
            .shadow(6.dp, RoundedCornerShape(24.dp), ambientColor = PetColors.ink.copy(alpha = 0.10f), spotColor = PetColors.ink.copy(alpha = 0.10f))
            .background(if (isUser) look.container else PetColors.surface, RoundedCornerShape(24.dp))
            .border(2.dp, border, RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                look.label,
                style = MaterialTheme.typography.labelSmall,
                color = look.onContainer,
                modifier = Modifier
                    .background(if (isUser) PetColors.surface else look.container, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.weight(1f))
            if (personality != null) PersonalityBadge(personality)
        }
        // Mientras llega el texto, la burbuja baja sola; si queda texto fuera, se indica con «▾».
        val scroll = rememberScrollState()
        LaunchedEffect(text) { scroll.animateScrollTo(scroll.maxValue) }
        Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = PetColors.ink,
                fontStyle = if (isUser) FontStyle.Italic else null,
                modifier = Modifier.fillMaxWidth().verticalScroll(scroll),
            )
            if (scroll.canScrollForward || scroll.canScrollBackward) {
                Text(
                    if (scroll.canScrollForward) "▾" else "▴",
                    style = MaterialTheme.typography.labelLarge, color = look.onContainer,
                    modifier = Modifier.align(if (scroll.canScrollForward) Alignment.BottomEnd else Alignment.TopEnd)
                        .background(look.container, CircleShape).padding(horizontal = 8.dp),
                )
            }
        }
    }
}

/** Halo detrás de Pipo: late suave al escuchar, hablar o cantar; quieto en reposo. */
@Composable
private fun PhaseHalo(phase: PetPhase, look: PhaseLook, modifier: Modifier) {
    val active = phase == PetPhase.LISTENING || phase == PetPhase.SPEAKING || phase == PetPhase.SINGING
    val transition = rememberInfiniteTransition(label = "halo")
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "haloPulse",
    )
    val fill by animateColorAsState(look.container, label = "haloFill")
    val ring by animateColorAsState(look.accent, label = "haloRing")
    val ringPx = with(LocalDensity.current) { 4.dp.toPx() }
    val ringStroke = remember(ringPx) { Stroke(width = ringPx) }
    // Todo lo animado se lee dentro del Canvas: solo se redibuja, no se recompone.
    Canvas(modifier) {
        val k = if (active) 1f + 0.04f * pulse else 1f
        val r = size.minDimension * 0.44f * k
        val center = Offset(size.width / 2, size.height / 2)
        drawCircle(fill.copy(alpha = 0.55f), radius = r, center = center)
        drawCircle(HaloCenter, radius = r * 0.80f, center = center)
        drawCircle(ring.copy(alpha = if (active) 0.55f else 0.25f), radius = r, center = center, style = ringStroke)
    }
}

/** Blanco translúcido del centro del halo (igual en todos los temas). */
private val HaloCenter = Color.White.copy(alpha = 0.6f)

/**
 * Botón principal. Nunca se ve «apagado»: mientras Pipo habla sigue activo y dice «Me toca»
 * (interrumpe y vuelve a escuchar, "barge-in").
 */
@Composable
private fun TalkButton(phase: PetPhase, onClick: () -> Unit, modifier: Modifier = Modifier, resting: Boolean = false) {
    val c = PetColors
    val busy = !resting && (phase == PetPhase.THINKING || phase == PetPhase.SPEAKING || phase == PetPhase.SINGING)
    val label = when {
        // Límite diario alcanzado: la mascota descansa (el botón no hace nada).
        resting -> stringResource(Res.string.resting)
        else -> phaseLabel(phase)
    }
    val description = if (busy) stringResource(Res.string.my_turn_description) else label
    val container by animateColorAsState(
        when {
            resting -> c.disabled
            phase == PetPhase.IDLE -> c.primary
            phase == PetPhase.LISTENING -> c.success
            else -> c.secondaryContainer
        },
        label = "talkColor",
    )
    val content = when {
        resting -> c.onDisabled
        phase == PetPhase.IDLE -> c.onPrimary
        phase == PetPhase.LISTENING -> c.onSuccess
        else -> c.onSecondaryContainer
    }
    TalkButtonBox(label, description, container, content, busy, onClick, modifier)
}

@Composable
private fun phaseLabel(phase: PetPhase): String = when (phase) {
    PetPhase.IDLE -> stringResource(Res.string.talk)
    PetPhase.LISTENING -> stringResource(Res.string.done_talking)
    else -> stringResource(Res.string.my_turn)
}

@Composable
private fun TalkButtonBox(
    label: String,
    description: String,
    container: Color,
    content: Color,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val c = PetColors
    Box(
        modifier
            .height(72.dp)
            .shadow(8.dp, CircleShape, ambientColor = c.ink.copy(alpha = 0.15f), spotColor = c.ink.copy(alpha = 0.15f))
            .background(container, CircleShape)
            .then(if (busy) Modifier.border(2.dp, c.secondary, CircleShape) else Modifier)
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.Button)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = content, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}
