package com.petpal.shared

import com.petpal.shared.skins.LocalizedText
import com.petpal.shared.skins.PetSkin
import com.petpal.shared.skins.PetCatalogValidator
import com.petpal.shared.skins.SkinColors
import com.petpal.shared.skins.SkinLayers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PetCatalogValidatorTest {
    private val t = LocalizedText("hola", "hello")
    private val colors = SkinColors("#FFFFFF", "#EEEEEE", "#DDDDDD", "#CCCCCC", "#BBBBBB", "#AAAAAA")
    private fun pet(id: String = "x_1", body: String = "M0 0 L10 10 Z", colors: SkinColors = this.colors) =
        PetSkin(id, t, t, t, colors = colors, layers = SkinLayers(body = body))

    @Test fun validPetHasNoProblems() = assertEquals(emptyList(), PetCatalogValidator.validatePet(pet()))

    @Test fun rejectsScriptLikeOrBrokenPaths() {
        assertTrue(PetCatalogValidator.validatePet(pet(body = "M0 0 <script>")).isNotEmpty())
        assertTrue(PetCatalogValidator.validatePet(pet(body = "L10 10 Z")).isNotEmpty())
    }

    @Test fun rejectsBadColorsAndIds() {
        assertTrue(PetCatalogValidator.validatePet(pet(colors = colors.copy(body = "red"))).isNotEmpty())
        assertTrue(PetCatalogValidator.validatePet(pet(id = "Bad Id")).isNotEmpty())
    }

    @Test fun localizedTextFallsBackToEnglish() {
        assertEquals("hola", t.forLocale("es-ES"))
        assertEquals("hello", t.forLocale("fr-FR"))
    }
}
