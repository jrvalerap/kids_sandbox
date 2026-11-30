package com.petpal.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.petpal.app.resources.close
import com.petpal.app.resources.language
import com.petpal.app.resources.language_system
import com.petpal.app.resources.menu
import org.jetbrains.compose.resources.stringResource

/** Menú de la pantalla principal: cambiar mascota e idioma. */
@Composable
fun AppMenu(onChangePet: () -> Unit, changePetEnabled: Boolean, language: LanguageSettings) {
    var open by remember { mutableStateOf(false) }
    var choosingLanguage by remember { mutableStateOf(false) }
    val menuLabel = stringResource(Res.string.menu)

    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.size(56.dp).semantics { contentDescription = menuLabel }) {
            Text("⋮", fontSize = 28.sp, color = PetColors.Ink)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.change_pet), fontSize = 18.sp) },
                enabled = changePetEnabled,
                onClick = { open = false; onChangePet() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.language), fontSize = 18.sp) },
                onClick = { open = false; choosingLanguage = true },
            )
        }
    }

    if (choosingLanguage) {
        val current = language.current
        AlertDialog(
            onDismissRequest = { choosingLanguage = false },
            title = { Text(stringResource(Res.string.language)) },
            text = {
                Column {
                    LANGUAGE_OPTIONS.forEach { option ->
                        val selected = option.tag == current
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected = selected, role = Role.RadioButton) {
                                    choosingLanguage = false
                                    if (!selected) language.set(option.tag) // recarga la pantalla en el nuevo idioma
                                }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(option.nativeName ?: stringResource(Res.string.language_system), fontSize = 18.sp, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingLanguage = false }) { Text(stringResource(Res.string.close)) } },
        )
    }
}
