package com.petpal.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.petpal.app.resources.Res
import com.petpal.app.resources.cancel
import com.petpal.app.resources.close
import com.petpal.app.resources.gate_answer
import com.petpal.app.resources.gate_ask_adult
import com.petpal.app.resources.gate_continue
import com.petpal.app.resources.gate_new_question
import com.petpal.app.resources.gate_question
import com.petpal.app.resources.gate_title
import com.petpal.app.resources.gate_wrong
import com.petpal.app.resources.number_1
import com.petpal.app.resources.number_2
import com.petpal.app.resources.number_3
import com.petpal.app.resources.number_4
import com.petpal.app.resources.number_5
import com.petpal.app.resources.number_6
import com.petpal.app.resources.number_7
import com.petpal.app.resources.number_8
import com.petpal.app.resources.number_9
import com.petpal.app.resources.parents_age_10_12
import com.petpal.app.resources.parents_age_4_6
import com.petpal.app.resources.parents_age_7_9
import com.petpal.app.resources.parents_age_band
import com.petpal.app.resources.parents_age_band_hint
import com.petpal.app.resources.parents_daily_limit
import com.petpal.app.resources.parents_extra_15
import com.petpal.app.resources.parents_games
import com.petpal.app.resources.parents_limit_minutes
import com.petpal.app.resources.parents_limit_off
import com.petpal.app.resources.parents_privacy
import com.petpal.app.resources.parents_singing
import com.petpal.app.resources.parents_singing_hint
import com.petpal.app.resources.parents_time_up_now
import com.petpal.app.resources.parents_title
import com.petpal.app.resources.parents_unlimited_today
import com.petpal.app.resources.parents_used_today
import com.petpal.protocol.AgeBand
import com.petpal.protocol.GameId
import com.petpal.shared.parental.ParentalPolicy
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Puerta parental (PC-01): pregunta de adulto con los números en palabras. El aviso «pide ayuda a
 * un adulto» se ve arriba y la mascota lo dice en voz alta al abrirla (para niños que no leen).
 * Accesible: la pregunta es texto normal (TalkBack la lee) y la respuesta se escribe con el teclado
 * numérico. Solo el borrador de la respuesta es estado local; la pregunta y el resultado vienen del ViewModel.
 */
@Composable
fun ParentalGateDialog(
    gate: GateUiState,
    onSubmit: (String) -> Unit,
    onNewQuestion: () -> Unit,
    onCancel: () -> Unit,
) {
    var answer by remember(gate.gate) { mutableStateOf("") }
    val q = gate.gate.question
    val question = stringResource(Res.string.gate_question, numberWord(q.a), numberWord(q.b), numberWord(q.c))
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(Res.string.gate_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(Res.string.gate_ask_adult),
                    style = MaterialTheme.typography.titleMedium,
                    color = PetColors.onTertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                        .background(PetColors.tertiaryContainer, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
                Text(question, style = MaterialTheme.typography.bodyLarge, color = PetColors.ink)
                OutlinedTextField(
                    value = answer,
                    onValueChange = { value -> answer = value.filter { it in '0'..'9' }.take(3) },
                    label = { Text(stringResource(Res.string.gate_answer)) },
                    singleLine = true,
                    isError = gate.gate.lastWrong,
                    supportingText = if (gate.gate.lastWrong) {
                        { Text(stringResource(Res.string.gate_wrong), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onDone = { onSubmit(answer) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = onNewQuestion, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.gate_new_question))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(answer) }, enabled = answer.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.gate_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.cancel)) }
        },
        containerColor = PetColors.surface,
    )
}

@Composable
private fun numberWord(n: Int): String = stringResource(
    when (n) {
        1 -> Res.string.number_1
        2 -> Res.string.number_2
        3 -> Res.string.number_3
        4 -> Res.string.number_4
        5 -> Res.string.number_5
        6 -> Res.string.number_6
        7 -> Res.string.number_7
        8 -> Res.string.number_8
        else -> Res.string.number_9
    },
)

/**
 * Zona para padres (tras la puerta): límite diario, tiempo extra hoy, contenido por edad, juegos y canto.
 * Sin estado propio: todo sale de [ParentalUiState] y cada cambio va al ViewModel (UDF).
 */
@Composable
fun ParentsDialog(
    state: ParentalUiState,
    onDailyLimit: (Int) -> Unit,
    onExtraTime: (Int) -> Unit,
    onUnlockToday: () -> Unit,
    onGameEnabled: (GameId, Boolean) -> Unit,
    onSingingEnabled: (Boolean) -> Unit,
    onAgeBand: (AgeBand) -> Unit,
    onClose: () -> Unit,
) {
    val policy = state.policy
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.parents_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.parents_privacy), style = MaterialTheme.typography.bodySmall, color = PetColors.inkSoft)

                SectionTitle(Res.string.parents_daily_limit)
                ParentalPolicy.DAILY_LIMIT_OPTIONS.forEach { minutes ->
                    val selected = policy.dailyLimitMinutes == minutes
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { onDailyLimit(minutes) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(
                            if (minutes == 0) stringResource(Res.string.parents_limit_off) else stringResource(Res.string.parents_limit_minutes, minutes),
                            style = MaterialTheme.typography.titleSmall, color = PetColors.ink,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
                Text(stringResource(Res.string.parents_used_today, state.usedMinutesToday), style = MaterialTheme.typography.bodyMedium, color = PetColors.ink)
                if (policy.dailyLimitMinutes > 0) {
                    if (state.timeUp) {
                        Text(
                            stringResource(Res.string.parents_time_up_now),
                            style = MaterialTheme.typography.bodyMedium, color = PetColors.onErrorContainer,
                            modifier = Modifier.fillMaxWidth().background(PetColors.errorContainer, RoundedCornerShape(12.dp)).padding(8.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onExtraTime(15) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(Res.string.parents_extra_15), color = PetColors.ink)
                        }
                        OutlinedButton(onClick = onUnlockToday, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(Res.string.parents_unlimited_today), color = PetColors.ink)
                        }
                    }
                }

                SectionTitle(Res.string.parents_age_band)
                Text(stringResource(Res.string.parents_age_band_hint), style = MaterialTheme.typography.bodySmall, color = PetColors.inkSoft)
                AgeBand.entries.forEach { band ->
                    RadioRow(stringResource(ageBandName(band)), policy.ageBand == band) { onAgeBand(band) }
                }

                SectionTitle(Res.string.parents_games)
                GameId.entries.forEach { game ->
                    ToggleRow(stringResource(gameName(game)), null, policy.isGameEnabled(game)) { onGameEnabled(game, it) }
                }
                SectionTitle(Res.string.parents_singing)
                ToggleRow(stringResource(Res.string.parents_singing), stringResource(Res.string.parents_singing_hint), policy.singingEnabled, onSingingEnabled)
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.close)) } },
        containerColor = PetColors.surface,
    )
}

private fun ageBandName(band: AgeBand): StringResource = when (band) {
    AgeBand.AGES_4_6 -> Res.string.parents_age_4_6
    AgeBand.AGES_7_9 -> Res.string.parents_age_7_9
    AgeBand.AGES_10_12 -> Res.string.parents_age_10_12
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.titleSmall, color = PetColors.ink, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun SectionTitle(text: StringResource) {
    Text(
        stringResource(text), style = MaterialTheme.typography.titleMedium, color = PetColors.ink,
        modifier = Modifier.padding(top = 10.dp).semantics { heading() },
    )
}

@Composable
private fun ToggleRow(label: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = PetColors.ink)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = PetColors.inkSoft) }
        }
        Switch(
            checked = checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PetColors.onPrimary, checkedTrackColor = PetColors.primary,
                uncheckedThumbColor = PetColors.inkSoft, uncheckedTrackColor = PetColors.surfaceLow,
                uncheckedBorderColor = PetColors.outline,
            ),
        )
    }
}
