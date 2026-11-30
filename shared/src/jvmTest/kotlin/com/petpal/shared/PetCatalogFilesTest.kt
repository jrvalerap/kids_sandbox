package com.petpal.shared

import com.petpal.shared.skins.PetCatalogParser
import com.petpal.shared.skins.PetCatalogValidator
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Valida los archivos reales del catálogo que usa la app (composeResources/files/pets). */
class PetCatalogFilesTest {
    private val dir = File("../composeApp/src/commonMain/composeResources/files/pets")

    @Test
    fun everyFamilyInIndexIsValid() = runTest {
        assertTrue(dir.isDirectory, "No se encuentra el catálogo en ${dir.absolutePath}")
        val problems = mutableListOf<String>()
        val catalog = PetCatalogParser.load(readFile = { File(dir, it).readText() }, onProblem = { problems += it })
        if (problems.isNotEmpty()) fail("Problemas en el catálogo:\n" + problems.joinToString("\n"))
        val index = PetCatalogParser.parseIndex(File(dir, "index.json").readText())
        assertEquals(index.families, catalog.families.map { it.id }, "Todas las familias del índice deben cargarse")
        assertEquals(index.defaultPet, catalog.defaultPet.id, "El aspecto por defecto debe existir")
        val ids = catalog.allPets.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "Los ids deben ser únicos en todo el catálogo")
        catalog.families.forEach { family ->
            assertTrue(family.pets.all { it.id == "classic_pipo" || it.id.isNotBlank() })
            assertEquals(PetCatalogValidator.PETS_PER_FAMILY, family.pets.size, family.id)
        }
        val withoutPersonality = catalog.allPets.filter { it.petPersonality == null }.map { it.id }
        assertTrue(withoutPersonality.isEmpty(), "Mascotas sin personalidad: $withoutPersonality")
    }
}
