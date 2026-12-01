package com.petpal.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petpal.app.resources.Res
import com.petpal.app.resources.change_pet
import com.petpal.app.resources.game_tic_tac_toe
import com.petpal.app.resources.games
import com.petpal.app.resources.games_choose
import com.petpal.app.resources.lc_title
import com.petpal.app.resources.balloons_title
import com.petpal.app.resources.math_title
import com.petpal.app.resources.hunt_title
import com.petpal.app.resources.vaq_title
import com.petpal.protocol.GameId
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.OutlinedButton
import com.petpal.app.resources.close
import com.petpal.app.resources.language
import com.petpal.app.resources.language_system
import com.petpal.app.resources.menu
import com.petpal.app.resources.parents_area
import com.petpal.app.resources.theme
import com.petpal.app.resources.theme_classic
import com.petpal.app.resources.theme_sky
import com.petpal.app.resources.theme_warm
import com.petpal.app.resources.cancel
import com.petpal.app.resources.server
import com.petpal.app.resources.server_hint
import com.petpal.app.resources.server_invalid_token
import com.petpal.app.resources.server_invalid_url
import com.petpal.app.resources.server_reset
import com.petpal.app.resources.server_save
import com.petpal.app.resources.server_token
import com.petpal.app.resources.server_url
import com.petpal.app.resources.server_using_custom
import com.petpal.app.resources.server_using_default
import com.petpal.shared.data.BackendEndpoint
import com.petpal.shared.data.BackendSettings
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Menú de la pantalla principal: juegos y cambiar mascota (de los niños) e idioma, tema, servidor y
 * «Para padres» (de adultos: pasan antes por la puerta parental, PC-01). Qué área de adultos está
 * abierta lo decide el ViewModel ([openArea]); aquí solo se piden y se muestran.
 */
@Composable
fun AppMenu(
    onChangePet: () -> Unit,
    changePetEnabled: Boolean,
    language: LanguageSettings,
    theme: AppTheme,
    onThemeSelected: (AppTheme) -> Unit,
    /** Servidor elegido en el dispositivo; null oculta la opción (compilaciones que no son de desarrollo). */
    server: BackendSettings? = null,
    /** Abre un juego elegido en el menú de juegos (sin pasar por la IA); null oculta la opción. */
    onOpenGame: ((GameId) -> Unit)? = null,
    /** Juegos que los padres dejaron activos (el menú de juegos solo muestra estos). */
    games: List<GameId> = GameId.entries,
    /** Área de adultos abierta tras pasar la puerta parental; null = ninguna. */
    openArea: ParentalArea? = null,
    /** Pide abrir un área de adultos (el ViewModel muestra antes la puerta parental). */
    onRequestArea: (ParentalArea) -> Unit = {},
    onCloseArea: () -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    val choosingLanguage = openArea == ParentalArea.LANGUAGE
    val choosingTheme = openArea == ParentalArea.THEME
    val editingServer = openArea == ParentalArea.SERVER
    var choosingGame by remember { mutableStateOf(false) }
    val menuLabel = stringResource(Res.string.menu)

    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.size(56.dp).semantics { contentDescription = menuLabel }) {
            Text("⋮", fontSize = 28.sp, color = PetColors.ink)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onOpenGame != null && games.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text("🎲  " + stringResource(Res.string.games), style = MaterialTheme.typography.titleSmall) },
                    onClick = { open = false; choosingGame = true },
                    modifier = Modifier.heightIn(min = 52.dp),
                )
            }
            DropdownMenuItem(
                text = { Text("🎨  " + stringResource(Res.string.change_pet), style = MaterialTheme.typography.titleSmall) },
                enabled = changePetEnabled,
                onClick = { open = false; onChangePet() },
                modifier = Modifier.heightIn(min = 52.dp),
            )
            DropdownMenuItem(
                text = { Text("🌐  " + stringResource(Res.string.language), style = MaterialTheme.typography.titleSmall) },
                onClick = { open = false; onRequestArea(ParentalArea.LANGUAGE) },
                modifier = Modifier.heightIn(min = 52.dp),
            )
            DropdownMenuItem(
                text = { Text("🖌️  " + stringResource(Res.string.theme), style = MaterialTheme.typography.titleSmall) },
                onClick = { open = false; onRequestArea(ParentalArea.THEME) },
                modifier = Modifier.heightIn(min = 52.dp),
            )
            if (server != null) {
                DropdownMenuItem(
                    text = { Text("🛰️  " + stringResource(Res.string.server), style = MaterialTheme.typography.titleSmall) },
                    onClick = { open = false; onRequestArea(ParentalArea.SERVER) },
                    modifier = Modifier.heightIn(min = 52.dp),
                )
            }
            DropdownMenuItem(
                text = { Text("🔒  " + stringResource(Res.string.parents_area), style = MaterialTheme.typography.titleSmall) },
                onClick = { open = false; onRequestArea(ParentalArea.PARENTS) },
                modifier = Modifier.heightIn(min = 52.dp),
            )
        }
    }

    if (choosingGame && onOpenGame != null) {
        ChoiceDialog(
            title = stringResource(Res.string.games_choose),
            onDismiss = { choosingGame = false },
        ) {
            games.forEach { game ->
                OutlinedButton(
                    onClick = { choosingGame = false; onOpenGame(game) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 56.dp),
                    border = BorderStroke(1.5.dp, PetColors.outline),
                ) { Text(stringResource(gameName(game)), style = MaterialTheme.typography.titleMedium, color = PetColors.ink) }
            }
        }
    }

    if (editingServer && server != null) {
        ServerDialog(server, onDismiss = onCloseArea)
    }

    if (choosingLanguage) {
        val current = language.current
        ChoiceDialog(
            title = stringResource(Res.string.language),
            onDismiss = onCloseArea,
        ) {
            LANGUAGE_OPTIONS.forEach { option ->
                val selected = option.tag == current
                ChoiceRow(
                    selected = selected,
                    label = option.nativeName ?: stringResource(Res.string.language_system),
                    onClick = {
                        onCloseArea()
                        if (!selected) language.set(option.tag) // recarga la pantalla en el nuevo idioma
                    },
                )
            }
        }
    }

    if (choosingTheme) {
        ChoiceDialog(
            title = stringResource(Res.string.theme),
            onDismiss = onCloseArea,
        ) {
            AppTheme.entries.forEach { option ->
                ChoiceRow(
                    selected = option == theme,
                    label = stringResource(themeName(option)),
                    onClick = { onCloseArea(); onThemeSelected(option) },
                    trailing = { ThemeSwatch(option) },
                )
            }
        }
    }
}

/** Nombre de cada juego en el menú de juegos (el `when` exhaustivo avisa si falta uno). */
internal fun gameName(game: GameId): StringResource = when (game) {
    GameId.TIC_TAC_TOE -> Res.string.game_tic_tac_toe
    GameId.VAQUERITO -> Res.string.vaq_title
    GameId.BALLOONS -> Res.string.balloons_title
    GameId.MATH_BALLOONS -> Res.string.math_title
    GameId.CRITTER_HUNT -> Res.string.hunt_title
    GameId.LETTER_CAKE -> Res.string.lc_title
}

private fun themeName(theme: AppTheme): StringResource = when (theme) {
    AppTheme.WARM -> Res.string.theme_warm
    AppTheme.SKY -> Res.string.theme_sky
    AppTheme.CLASSIC -> Res.string.theme_classic
}

/** Muestra de los colores de un tema: fondo, principal y dos acentos. */
@Composable
private fun ThemeSwatch(theme: AppTheme) {
    val p = PetPalette.of(theme)
    Row(
        Modifier.background(p.background, RoundedCornerShape(50)).border(1.dp, p.outline, RoundedCornerShape(50)).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(p.primary, p.success, p.tertiary).forEach { color ->
            Box(Modifier.size(18.dp).background(color, CircleShape))
        }
    }
}

/**
 * Servidor del backend (solo desarrollo): URL y token de app guardados en el teléfono. El estado de
 * los campos es solo de edición; al guardar se escribe en [BackendSettings] y la siguiente petición ya lo usa.
 */
@Composable
private fun ServerDialog(server: BackendSettings, onDismiss: () -> Unit) {
    val current = server.current
    var url by remember { mutableStateOf(current.baseUrl) }
    var token by remember { mutableStateOf(current.appToken) }
    var tried by remember { mutableStateOf(false) }
    val cleaned = BackendEndpoint.cleaned(url, token)
    val urlOk = BackendEndpoint.isValidUrl(cleaned.baseUrl)
    val tokenOk = BackendEndpoint.isValidToken(cleaned.appToken)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.server), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.server_hint), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(if (server.isCustom) Res.string.server_using_custom else Res.string.server_using_default),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(Res.string.server_url)) },
                    singleLine = true,
                    isError = tried && !urlOk,
                    supportingText = if (tried && !urlOk) {{ Text(stringResource(Res.string.server_invalid_url)) }} else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(Res.string.server_token)) },
                    singleLine = true,
                    isError = tried && !tokenOk,
                    supportingText = if (tried && !tokenOk) {{ Text(stringResource(Res.string.server_invalid_token)) }} else null,
                    // El token no se muestra en pantalla.
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (server.isCustom) {
                    TextButton(onClick = { server.reset(); onDismiss() }) { Text(stringResource(Res.string.server_reset)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                tried = true
                if (urlOk && tokenOk) { server.save(cleaned); onDismiss() }
            }) { Text(stringResource(Res.string.server_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        containerColor = PetColors.surface,
    )
}

@Composable
private fun ChoiceDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Column { content() } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
        containerColor = PetColors.surface,
    )
}

@Composable
private fun ChoiceRow(selected: Boolean, label: String, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 12.dp).weight(1f))
        trailing?.invoke()
    }
}
