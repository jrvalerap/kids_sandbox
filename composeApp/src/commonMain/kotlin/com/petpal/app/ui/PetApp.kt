package com.petpal.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petpal.app.ui.games.TicTacToeGame
import com.petpal.app.ui.games.VaqueritoGame
import com.petpal.app.resources.change_pet
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.shared.skins.PetSkin
import androidx.compose.ui.text.intl.Locale
import com.petpal.app.resources.Res
import com.petpal.app.resources.app_title
import com.petpal.app.resources.done_talking
import com.petpal.app.resources.greeting
import com.petpal.app.resources.hide_keyboard
import com.petpal.app.resources.listening_hint
import com.petpal.app.resources.show_keyboard
import com.petpal.app.resources.talk
import com.petpal.app.resources.thinking
import com.petpal.app.resources.type_placeholder
import org.jetbrains.compose.resources.stringResource
import com.petpal.protocol.GameId
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.PetUiState

/** Pantalla raíz. Sin estado propio relevante: todo sale de [PetViewModel.state] (UDF). */
@Composable
fun PetApp(
    viewModel: PetViewModel,
    requestMicPermission: (onGranted: () -> Unit) -> Unit,
    language: LanguageSettings,
) {
    val state by viewModel.state.collectAsState()
    val skins by viewModel.skins.collectAsState()
    var picking by remember { mutableStateOf(false) }
    PetTheme {
        Surface(Modifier.fillMaxSize(), color = PetColors.Background) {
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
                    GameId.TIC_TAC_TOE -> Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                        TicTacToeGame(
                            onFinished = { viewModel.onGameFinished(GameId.TIC_TAC_TOE, it) },
                            onClose = viewModel::onGameClosed,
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
                    null -> PetHome(
                        state = state,
                        skin = skins.selected,
                        onChangePet = { picking = true },
                        language = language,
                        onTalk = {
                            // Solo pedimos permiso si vamos a empezar a escuchar.
                            if (state.phase == PetPhase.IDLE) requestMicPermission(viewModel::onTalkPressed)
                            else viewModel.onTalkPressed()
                        },
                        onSend = viewModel::onTextSubmitted,
                        onDismissNotice = viewModel::dismissNotice,
                    )
                }
            }
        }
    }
}

@Composable
private fun PetHome(
    state: PetUiState,
    skin: PetSkin?,
    onChangePet: () -> Unit,
    language: LanguageSettings,
    onTalk: () -> Unit,
    onSend: (String) -> Unit,
    onDismissNotice: () -> Unit,
) {
    var typing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(Res.string.app_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink.copy(alpha = 0.6f))
            AppMenu(onChangePet = onChangePet, changePetEnabled = skin != null, language = language)
        }

        state.notice?.let { notice ->
            Surface(
                color = PetColors.Soft, shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(top = 8.dp).clickable(onClick = onDismissNotice),
            ) { Text(stringResource(notice.resource), Modifier.padding(12.dp), color = PetColors.Ink) }
        }

        SpeechBubble(
            text = when {
                state.phase == PetPhase.LISTENING -> state.partialTranscript.ifEmpty { stringResource(Res.string.listening_hint) }
                state.phase == PetPhase.THINKING && state.bubbleText.isEmpty() -> stringResource(Res.string.thinking)
                state.bubbleText.isEmpty() && state.history.isEmpty() -> stringResource(Res.string.greeting)
                else -> state.bubbleText
            },
            isUser = state.phase == PetPhase.LISTENING,
            modifier = Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 72.dp, max = 220.dp),
        )

        if (skin != null) {
            val graphics = remember(skin.id) { SkinGraphics(skin) }
            PetAvatar(
                graphics, state.phase, state.emotion, Modifier.fillMaxWidth().weight(1f),
                description = skin.name.forLocale(Locale.current.toLanguageTag()),
            )
        } else {
            Spacer(Modifier.fillMaxWidth().weight(1f)) // el catálogo carga en milisegundos
        }

        if (typing) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(500) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(Res.string.type_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend(draft); draft = "" }),
            )
            Spacer(Modifier.size(12.dp))
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton(onClick = { typing = !typing }) { Text(stringResource(if (typing) Res.string.hide_keyboard else Res.string.show_keyboard)) }
            TalkButton(phase = state.phase, onClick = onTalk)
        }
    }
}

@Composable
private fun SpeechBubble(text: String, isUser: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .shadow(4.dp, RoundedCornerShape(24.dp))
            .background(if (isUser) PetColors.Soft else PetColors.Bubble, RoundedCornerShape(24.dp))
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 20.sp,
            lineHeight = 28.sp,
            textAlign = TextAlign.Center,
            color = PetColors.Ink,
            fontStyle = if (isUser) androidx.compose.ui.text.font.FontStyle.Italic else null,
        )
    }
}

@Composable
private fun TalkButton(phase: PetPhase, onClick: () -> Unit) {
    val (label, color) = when (phase) {
        PetPhase.IDLE -> stringResource(Res.string.talk) to PetColors.Accent
        PetPhase.LISTENING -> stringResource(Res.string.done_talking) to PetColors.AccentDark
        // Tocar mientras la mascota habla la interrumpe y vuelve a escuchar ("barge-in").
        PetPhase.THINKING, PetPhase.SPEAKING, PetPhase.SINGING -> stringResource(Res.string.talk) to Color(0xFF8E7D76)
    }
    Box(
        Modifier
            .size(120.dp)
            .shadow(8.dp, CircleShape)
            .background(color, CircleShape)
            .clickable(onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}
