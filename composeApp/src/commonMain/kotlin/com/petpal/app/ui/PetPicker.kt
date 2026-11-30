package com.petpal.app.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petpal.app.resources.Res
import com.petpal.app.resources.back
import com.petpal.app.resources.choose_pet
import com.petpal.app.resources.personality_brave
import com.petpal.app.resources.personality_calm
import com.petpal.app.resources.personality_curious
import com.petpal.app.resources.personality_dreamy
import com.petpal.app.resources.personality_funny
import com.petpal.app.resources.personality_musical
import com.petpal.app.resources.personality_playful
import com.petpal.app.resources.personality_sweet
import com.petpal.app.resources.pick_pet
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.protocol.Emotion
import com.petpal.protocol.PetPersonality
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.skins.PetCatalog
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Pantalla «Elige tu Pipo»: familias en chips y una cuadrícula de aspectos. Tocar una tarjeta la
 * marca (✓ + relleno, no solo color) y muestra su descripción abajo; el botón principal confirma.
 */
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
    /** Aspecto marcado en esta pantalla (aún sin confirmar). Estado efímero de la vista. */
    var preview by remember { mutableStateOf(selectedId ?: catalog.defaultPetId) }
    val family = catalog.families[tab]
    val previewPet = catalog.find(preview) ?: catalog.defaultPet
    val c = PetColors

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val backLabel = stringResource(Res.string.back)
            TextButton(
                onClick = onClose,
                modifier = Modifier.size(56.dp).semantics { contentDescription = backLabel },
            ) { Text("←", fontSize = 26.sp, color = c.ink) }
            Text(stringResource(Res.string.choose_pet), style = MaterialTheme.typography.headlineMedium, color = c.ink)
        }

        // Familias como chips grandes (≥ 48 dp); la elegida, rellena.
        val chips = rememberLazyListState()
        LaunchedEffect(Unit) { chips.scrollToItem((initialFamily - 1).coerceAtLeast(0)) }
        LazyRow(
            state = chips,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(catalog.families, key = { _, f -> f.id }) { i, f ->
                val on = i == tab
                Box(
                    Modifier.heightIn(min = 48.dp)
                        .background(if (on) c.primaryContainer else c.surface, RoundedCornerShape(50))
                        .border(if (on) 2.dp else 1.5.dp, if (on) c.primary else c.outline, RoundedCornerShape(50))
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Tab) { tab = i }
                        .semantics { selected = on }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        f.name.forLocale(locale), style = MaterialTheme.typography.labelMedium,
                        color = if (on) c.onPrimaryContainer else c.ink,
                    )
                }
            }
        }

        // Una cuadrícula por familia: al cambiar de familia la lista vuelve arriba.
        key(family.id) {
            // En la familia de la mascota elegida, la cuadrícula empieza en su fila (si no, arriba).
            val startIndex = family.pets.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
            val grid = rememberLazyGridState(initialFirstVisibleItemIndex = (startIndex / 2) * 2)
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(family.pets, key = { it.id }) { pet ->
                    val isMarked = pet.id == preview
                    val graphics = remember(pet.id) { SkinGraphics(pet) }
                    val name = pet.name.forLocale(locale)
                    Box {
                        Column(
                            Modifier.fillMaxWidth()
                                .background(if (isMarked) c.primaryContainer else c.surface, RoundedCornerShape(24.dp))
                                .border(if (isMarked) 3.dp else 1.5.dp, if (isMarked) c.primary else c.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                                .clip(RoundedCornerShape(24.dp))
                                .clickable(role = Role.RadioButton) { preview = pet.id }
                                .semantics { selected = isMarked }
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // Solo el marcado se anima: ahorra batería en cuadrículas grandes.
                            PetAvatar(graphics, PetPhase.IDLE, Emotion.HAPPY, Modifier.size(120.dp), description = name, animated = isMarked)
                            Text(name, style = MaterialTheme.typography.titleMedium, color = c.ink, maxLines = 1)
                            Text(
                                pet.tag.forLocale(locale),
                                style = MaterialTheme.typography.labelSmall,
                                color = c.inkSoft,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp)
                                    .background(if (isMarked) c.surface else c.surfaceLow, RoundedCornerShape(50))
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                        if (isMarked) {
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).background(c.primary, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Text("✓", color = c.onPrimary, style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
            }
        }

        // Vista previa del marcado + botón principal.
        Column(
            Modifier.fillMaxWidth()
                .shadow(12.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(c.surface, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            previewPet.petPersonality?.let { personality ->
                Text(
                    "💬 " + stringResource(personalityLabel(personality)),
                    style = MaterialTheme.typography.labelLarge, color = c.ink,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                previewPet.desc.forLocale(locale), style = MaterialTheme.typography.bodySmall, color = c.inkSoft,
                textAlign = TextAlign.Center, // completa: las descripciones del catálogo son cortas (≤ 90 caracteres)
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onSelect(previewPet.id) },
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary),
            ) {
                Text("✓  " + stringResource(Res.string.pick_pet, previewPet.name.forLocale(locale)), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Frase corta (neutra en género) que describe la personalidad en el selector. */
private fun personalityLabel(personality: PetPersonality): StringResource = when (personality) {
    PetPersonality.PLAYFUL -> Res.string.personality_playful
    PetPersonality.CURIOUS -> Res.string.personality_curious
    PetPersonality.CALM -> Res.string.personality_calm
    PetPersonality.SWEET -> Res.string.personality_sweet
    PetPersonality.BRAVE -> Res.string.personality_brave
    PetPersonality.FUNNY -> Res.string.personality_funny
    PetPersonality.DREAMY -> Res.string.personality_dreamy
    PetPersonality.MUSICAL -> Res.string.personality_musical
}
