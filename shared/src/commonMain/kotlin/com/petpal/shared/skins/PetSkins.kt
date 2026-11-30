package com.petpal.shared.skins

import com.petpal.protocol.PetPersonality
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Catálogo de aspectos (skins) de Pipo. Datos puros, sin dependencias de UI: la app los dibuja
 * (Compose) y el tablero de diseño usa los mismos archivos. Formato documentado en docs/PETS_CATALOG.md.
 */

@Serializable
data class LocalizedText(val es: String, val en: String) {
    /** Texto para un locale BCP-47 ("es-ES" → es); inglés para cualquier otro idioma. */
    fun forLocale(locale: String): String = if (locale.lowercase().startsWith("es")) es else en
}

@Serializable
data class SkinColors(
    val body: String,
    val shade: String,
    val belly: String,
    val accent: String,
    val accent2: String,
    val cheek: String,
    val mask: String = "#2A2230",
)

/** Capas de atrás hacia delante; cada una es un path SVG en un lienzo de 200×200. */
@Serializable
data class SkinLayers(
    val back: String? = null,
    val feet: String? = null,
    val body: String,
    val shade: String? = null,
    val belly: String? = null,
    val shine: String? = null,
    val extra: String? = null,
    val mask: String? = null,
    val front: String? = null,
) {
    fun all(): Map<String, String> = listOfNotNull(
        back?.let { "back" to it }, feet?.let { "feet" to it }, "body" to body, shade?.let { "shade" to it },
        belly?.let { "belly" to it }, shine?.let { "shine" to it }, extra?.let { "extra" to it },
        mask?.let { "mask" to it }, front?.let { "front" to it },
    ).toMap()
}

@Serializable
data class PetSkin(
    val id: String,
    val name: LocalizedText,
    val desc: LocalizedText,
    val tag: LocalizedText,
    /** Personalidad ([PetPersonality.wireName]); opcional para no romper catálogos antiguos. */
    val personality: String? = null,
    val outline: Boolean = true,
    val faceDy: Float = 0f,
    val colors: SkinColors,
    val layers: SkinLayers,
) {
    /** Personalidad conocida o null (sin personalidad o un valor de una versión más nueva). */
    val petPersonality: PetPersonality? get() = PetPersonality.fromWire(personality)
}

@Serializable
data class PetFamily(val id: String, val name: LocalizedText, val pets: List<PetSkin>)

@Serializable
data class PetCatalogIndex(val defaultPet: String, val families: List<String>)

class PetCatalog(val families: List<PetFamily>, val defaultPetId: String) {
    val allPets: List<PetSkin> get() = families.flatMap { it.pets }
    fun find(id: String?): PetSkin? = id?.let { wanted -> allPets.firstOrNull { it.id == wanted } }
    val defaultPet: PetSkin get() = find(defaultPetId) ?: allPets.first()
}

/** Puerto para recordar el aspecto elegido en el dispositivo. */
interface SkinStore {
    fun load(): String?
    fun save(id: String)
}

object PetCatalogParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseIndex(text: String): PetCatalogIndex = json.decodeFromString(PetCatalogIndex.serializer(), text)
    fun parseFamily(text: String): PetFamily = json.decodeFromString(PetFamily.serializer(), text)

    /**
     * Carga un catálogo tolerante a errores: una familia inválida se omite (y se informa) en vez
     * de romper la app. [readFile] lee "pets/<nombre>.json" de los recursos de la plataforma.
     */
    suspend fun load(readFile: suspend (String) -> String, onProblem: (String) -> Unit = {}): PetCatalog {
        val index = parseIndex(readFile("index.json"))
        val families = index.families.mapNotNull { id ->
            runCatching { parseFamily(readFile("$id.json")) }
                .onFailure { onProblem("Familia '$id' no se pudo leer: ${it.message}") }
                .getOrNull()
                ?.takeIf { family ->
                    val problems = PetCatalogValidator.validateFamily(family)
                    problems.forEach(onProblem)
                    problems.isEmpty()
                }
        }
        require(families.isNotEmpty()) { "El catálogo de Pipo no tiene ninguna familia válida." }
        return PetCatalog(families, index.defaultPet)
    }
}

object PetCatalogValidator {
    const val PETS_PER_FAMILY = 6
    private val pathChars = Regex("""^[MLHVCQAZmlhvcqaz0-9.\s,\-]+$""")
    private val hex = Regex("""^#[0-9A-Fa-f]{6}$""")
    private val idFormat = Regex("""^[a-z0-9_]+$""")

    fun validateFamily(family: PetFamily): List<String> = buildList {
        if (family.pets.size != PETS_PER_FAMILY) add("${family.id}: tiene ${family.pets.size} aspectos (deben ser $PETS_PER_FAMILY)")
        family.pets.groupBy { it.id }.filterValues { it.size > 1 }.keys.forEach { add("${family.id}: id repetido '$it'") }
        family.pets.forEach { pet -> addAll(validatePet(pet)) }
    }

    fun validatePet(pet: PetSkin): List<String> = buildList {
        val where = pet.id
        if (!idFormat.matches(pet.id)) add("$where: id inválido")
        if (pet.faceDy !in -20f..30f) add("$where: faceDy fuera de rango (-20..30)")
        with(pet.colors) {
            listOf("body" to body, "shade" to shade, "belly" to belly, "accent" to accent, "accent2" to accent2, "cheek" to cheek, "mask" to mask)
                .filterNot { hex.matches(it.second) }
                .forEach { add("$where: color '${it.first}' inválido (${it.second})") }
        }
        pet.layers.all().forEach { (layer, d) ->
            if (!pathChars.matches(d)) add("$where: la capa '$layer' tiene caracteres no permitidos")
            if (d.isBlank() || !d.trimStart().first().let { it == 'M' || it == 'm' }) add("$where: la capa '$layer' debe empezar con M")
        }
        if (pet.personality != null && pet.petPersonality == null) add("$where: personalidad desconocida '${pet.personality}'")
        listOf(pet.name, pet.desc, pet.tag).forEach { if (it.es.isBlank() || it.en.isBlank()) add("$where: falta un texto en es/en") }
    }
}
