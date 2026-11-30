package com.petpal.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.petpal.app.resources.Res
import com.petpal.app.resources.personality_brave
import com.petpal.app.resources.personality_calm
import com.petpal.app.resources.personality_curious
import com.petpal.app.resources.personality_dreamy
import com.petpal.app.resources.personality_funny
import com.petpal.app.resources.personality_musical
import com.petpal.app.resources.personality_name_brave
import com.petpal.app.resources.personality_name_calm
import com.petpal.app.resources.personality_name_curious
import com.petpal.app.resources.personality_name_dreamy
import com.petpal.app.resources.personality_name_funny
import com.petpal.app.resources.personality_name_musical
import com.petpal.app.resources.personality_name_playful
import com.petpal.app.resources.personality_name_sweet
import com.petpal.app.resources.personality_playful
import com.petpal.app.resources.personality_sweet
import com.petpal.protocol.PetPersonality
import com.petpal.shared.domain.PersonalityTraits
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Insignia de personalidad (diseño de Stitch, docs/design/personality/stitch-badges.png): icono +
 * palabra corta sobre un color de la paleta. Nunca solo color: el icono es la misma forma que el
 * adorno que aparece junto a la mascota, y la palabra la lee el lector de pantalla.
 */
@Composable
fun PersonalityBadge(personality: PetPersonality, modifier: Modifier = Modifier) {
    val (container, content) = personalityColors(personality)
    Row(
        modifier.background(container, RoundedCornerShape(50)).padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PersonalityTraits.of(personality).overlay?.let { PersonalityIcon(it, content, Modifier.size(14.dp)) }
        Text(
            stringResource(personalityName(personality)),
            style = MaterialTheme.typography.labelSmall, color = content,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Colores (contenedor, contenido) de cada personalidad, siempre del tema activo. */
@Composable
private fun personalityColors(personality: PetPersonality): Pair<Color, Color> {
    val c = PetColors
    return when (personality) {
        PetPersonality.PLAYFUL -> c.tertiaryContainer to c.onTertiaryContainer
        PetPersonality.CURIOUS -> c.playerXContainer to c.playerX
        PetPersonality.CALM -> c.successContainer to c.onSuccessContainer
        PetPersonality.SWEET -> c.secondaryContainer to c.onSecondaryContainer
        PetPersonality.BRAVE -> c.playerX to c.surface
        PetPersonality.FUNNY -> c.secondary to c.onSecondary
        PetPersonality.DREAMY -> c.surfaceLow to c.ink
        PetPersonality.MUSICAL -> c.success to c.onSuccess
    }
}

/** Palabra corta de la insignia (en español, sustantivos neutros en género: «Juego», «Calma»…). */
fun personalityName(personality: PetPersonality): StringResource = when (personality) {
    PetPersonality.PLAYFUL -> Res.string.personality_name_playful
    PetPersonality.CURIOUS -> Res.string.personality_name_curious
    PetPersonality.CALM -> Res.string.personality_name_calm
    PetPersonality.SWEET -> Res.string.personality_name_sweet
    PetPersonality.BRAVE -> Res.string.personality_name_brave
    PetPersonality.FUNNY -> Res.string.personality_name_funny
    PetPersonality.DREAMY -> Res.string.personality_name_dreamy
    PetPersonality.MUSICAL -> Res.string.personality_name_musical
}

/** Frase corta (neutra en género) que describe la personalidad: «Siempre con ganas de jugar». */
fun personalityPhrase(personality: PetPersonality): StringResource = when (personality) {
    PetPersonality.PLAYFUL -> Res.string.personality_playful
    PetPersonality.CURIOUS -> Res.string.personality_curious
    PetPersonality.CALM -> Res.string.personality_calm
    PetPersonality.SWEET -> Res.string.personality_sweet
    PetPersonality.BRAVE -> Res.string.personality_brave
    PetPersonality.FUNNY -> Res.string.personality_funny
    PetPersonality.DREAMY -> Res.string.personality_dreamy
    PetPersonality.MUSICAL -> Res.string.personality_musical
}
