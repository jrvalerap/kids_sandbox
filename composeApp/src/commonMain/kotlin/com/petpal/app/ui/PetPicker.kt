package com.petpal.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petpal.app.resources.Res
import com.petpal.app.resources.choose_pet
import com.petpal.app.resources.close
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.skins.PetCatalog
import org.jetbrains.compose.resources.stringResource

/** Pantalla "Elige tu Pipo": familias en pestañas y una cuadrícula de aspectos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PetPicker(
    catalog: PetCatalog,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onClose: () -> Unit,
) {
    val locale = Locale.current.toLanguageTag()
    val initialFamily = catalog.families.indexOfFirst { f -> f.pets.any { it.id == selectedId } }.coerceAtLeast(0)
    var tab by remember { mutableIntStateOf(initialFamily) }
    val family = catalog.families[tab]

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(Res.string.choose_pet), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink)
            TextButton(onClick = onClose) { Text(stringResource(Res.string.close), fontSize = 18.sp) }
        }
        PrimaryScrollableTabRow(selectedTabIndex = tab, containerColor = PetColors.Background, edgePadding = 12.dp) {
            catalog.families.forEachIndexed { i, f ->
                Tab(selected = i == tab, onClick = { tab = i }, text = { Text(f.name.forLocale(locale), fontSize = 16.sp) })
            }
        }
        // Una cuadrícula por familia: al cambiar de pestaña la lista vuelve arriba.
        key(family.id) { LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(family.pets, key = { it.id }) { pet ->
                val isSelected = pet.id == selectedId
                val graphics = remember(pet.id) { SkinGraphics(pet) }
                val name = pet.name.forLocale(locale)
                Column(
                    Modifier
                        .background(Color.White, RoundedCornerShape(20.dp))
                        .border(3.dp, if (isSelected) PetColors.AccentDark else Color.Transparent, RoundedCornerShape(20.dp))
                        .clickable(role = Role.RadioButton) { onSelect(pet.id) }
                        .semantics { selected = isSelected }
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Solo el elegido se anima: ahorra batería en cuadrículas grandes.
                    PetAvatar(graphics, PetPhase.IDLE, Emotion.HAPPY, Modifier.size(130.dp), description = name, animated = isSelected)
                    Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink)
                    Text(pet.tag.forLocale(locale), fontSize = 14.sp, color = PetColors.Ink.copy(alpha = 0.7f))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        pet.desc.forLocale(locale), fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
                        color = PetColors.Ink.copy(alpha = 0.75f), maxLines = 4, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } }
    }
}
