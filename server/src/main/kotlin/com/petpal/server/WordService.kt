package com.petpal.server

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.models.messages.MessageCreateParams
import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.openai.models.ReasoningEffort
import com.openai.models.chat.completions.ChatCompletionCreateParams
import com.petpal.protocol.GameWord
import com.petpal.protocol.PetJson
import com.petpal.protocol.WordsRequest
import com.petpal.protocol.WordsResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.text.Normalizer
import kotlin.jvm.optionals.getOrNull

/**
 * Palabras nuevas para «Pastel de letras», generadas por la IA. Es opcional: si falla cualquier
 * cosa, se responde una lista vacía y la app usa su lista local. Todo lo que propone el modelo pasa
 * por [WordFilter] (longitud, alfabeto, lista de palabras prohibidas) antes de llegar a un niño.
 */
class WordService(
    /** Proveedores en orden de preferencia (el mismo que los cerebros). */
    private val sources: Map<String, WordSource>,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private class Cached(val words: List<GameWord>, val at: Long)

    /** Una tanda por idioma, reutilizada unos minutos: ahorra llamadas (y créditos) con varios niños a la vez. */
    private val cache = HashMap<String, Cached>()
    private val mutex = Mutex()

    suspend fun words(request: WordsRequest): List<GameWord> {
        val language = WordFilter.language(request.locale) ?: return emptyList()
        val count = request.count.coerceIn(1, MAX_COUNT)
        val avoid = request.avoid.take(MAX_AVOID).map { WordFilter.key(it.take(20)) }.toSet()
        return mutex.withLock {
            val cached = cache[language]?.takeIf { nowMillis() - it.at < CACHE_MILLIS }
            val fromCache = cached?.words.orEmpty().filter { WordFilter.key(it.text) !in avoid }
            if (fromCache.size >= count) return@withLock fromCache.shuffled().take(count)
            val fresh = generate(language, avoid)
            if (fresh.isNotEmpty()) cache[language] = Cached(fresh, nowMillis())
            fresh.filter { WordFilter.key(it.text) !in avoid }.shuffled().take(count)
        }
    }

    private suspend fun generate(language: String, avoid: Set<String>): List<GameWord> {
        for ((name, source) in sources) {
            val started = System.nanoTime()
            val raw = try {
                withContext(Dispatchers.IO) { source.generate(language, BATCH, avoid.toList()) }
            } catch (e: Exception) {
                // Solo el tipo de error: nunca contenido.
                log.info("words brain={} outcome=error type={}", name, e.javaClass.simpleName)
                continue
            }
            val proposed = WordPrompt.parse(raw.orEmpty())
            val accepted = WordFilter.accept(proposed, language, avoid)
            log.info(
                "words brain={} proposed={} accepted={} latencyMs={}",
                name, proposed.size, accepted.size, (System.nanoTime() - started) / 1_000_000,
            )
            if (accepted.isNotEmpty()) return accepted
        }
        return emptyList()
    }

    companion object {
        private val log = LoggerFactory.getLogger(WordService::class.java)
        const val MAX_COUNT = 20
        const val MAX_AVOID = 120
        /** Palabras que se piden al modelo por tanda (se filtran y se reparten entre peticiones). */
        const val BATCH = 24
        const val CACHE_MILLIS = 15 * 60 * 1000L

        /** Un proveedor de palabras por cada cerebro habilitado, en el mismo orden. */
        fun build(config: ServerConfig, enabledBrains: List<String>): WordService {
            val sources = LinkedHashMap<String, WordSource>()
            for (name in enabledBrains) {
                when (name) {
                    ServerConfig.BRAIN_CLAUDE -> sources[name] = ClaudeWordSource(config.model)
                    ServerConfig.BRAIN_OPENAI -> config.openaiModel?.let {
                        sources[name] = OpenAiWordSource(it, config.openaiReasoningEffort)
                    }
                    // Sin el modelo local: en la CPU de desarrollo tardó ~10 min y no dio JSON válido, y
                    // mientras genera bloquea Ollama (retrasa la conversación). Con él, la app usa su lista local.
                }
            }
            return WordService(sources)
        }
    }
}

/** Puerto: un proveedor de IA que devuelve el texto (JSON) con las palabras propuestas. */
fun interface WordSource {
    fun generate(language: String, count: Int, avoid: List<String>): String?
}

/** Instrucciones al modelo y lectura tolerante de su respuesta. */
object WordPrompt {
    fun system(language: String): String {
        val lang = if (language == "es") "Spanish" else "English"
        val example = if (language == "es") "{\"text\":\"tortuga\",\"emoji\":\"🐢\",\"category\":\"Animales\"}"
        else "{\"text\":\"turtle\",\"emoji\":\"🐢\",\"category\":\"Animals\"}"
        return """
            You create secret words for a gentle word-guessing game for children aged 4 to 9.
            Reply ONLY with JSON, no other text: {"words":[$example, ...]}
            Rules for every word:
            - In $lang. A common, concrete, cheerful noun that a young child knows: animals, fruits, food, toys, nature, weather, vehicles, things at home or school, music, friendly fantasy.
            - One single word, singular, lowercase, 3 to 8 letters, letters only${if (language == "es") " (accents and ñ are allowed)" else ""}.
            - "emoji": one emoji that clearly shows the word. "category": one short word in $lang (for example ${if (language == "es") "Animales, Frutas, Juguetes" else "Animals, Fruits, Toys"}).
            - Never: violence, weapons, death, scary or sad things, illness, body parts, bathroom words, romance, alcohol, brands, names of people or places, religion or politics.
            - Never a word with a rude, vulgar or double meaning in ANY country where $lang is spoken. If in doubt, leave it out.
        """.trimIndent()
    }

    fun user(count: Int, avoid: List<String>): String =
        "Give me $count different words." + if (avoid.isEmpty()) "" else " Do not use these: ${avoid.joinToString(", ")}."

    /** Extrae la lista del texto del modelo (puede venir con texto o ``` alrededor); si no se entiende, vacía. */
    fun parse(text: String): List<GameWord> {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()
        return try {
            PetJson.decodeFromString(WordsResponse.serializer(), text.substring(start, end + 1)).words
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * Filtro de seguridad: el modelo propone, el servidor decide. Además de las reglas de forma, una
 * lista de palabras prohibidas (dobles sentidos regionales, groserías, violencia, miedo).
 */
object WordFilter {
    private const val MIN_LENGTH = 3
    private const val MAX_LENGTH = 8
    private val SPANISH = Regex("^[a-zñáéíóúü]+$")
    private val ENGLISH = Regex("^[a-z]+$")
    private val CATEGORY = Regex("^[\\p{L} ]{2,16}$")

    /** Sin tildes, en minúsculas (la ñ se mantiene), para comparar. */
    fun key(word: String): String = Normalizer.normalize(word.trim().lowercase().replace('ñ', '\u0001'), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('\u0001', 'ñ')

    /** "es" o "en" según el locale; null si el juego no tiene ese idioma. */
    fun language(locale: String): String? = when (locale.lowercase().take(2)) {
        "es" -> "es"
        "en" -> "en"
        else -> null
    }

    fun accept(words: List<GameWord>, language: String, avoid: Set<String> = emptySet()): List<GameWord> {
        val seen = HashSet<String>()
        val blocked = if (language == "es") BLOCKED_ES else BLOCKED_EN
        val letters = if (language == "es") SPANISH else ENGLISH
        return words.mapNotNull { w ->
            val text = w.text.trim().lowercase()
            val k = key(text)
            val emoji = w.emoji.trim()
            val category = w.category.trim().replaceFirstChar { it.uppercase() }
            val ok = text.length in MIN_LENGTH..MAX_LENGTH &&
                letters.matches(text) &&
                k !in avoid &&
                k !in blocked && singular(k, language) !in blocked &&
                emoji.isNotEmpty() && emoji.length <= 16 && emoji.none { it.isLetterOrDigit() } &&
                CATEGORY.matches(category) &&
                seen.add(k)
            if (ok) GameWord(text, emoji, category) else null
        }
    }

    private fun singular(k: String, language: String): String = when {
        language == "es" && k.endsWith("es") && k.length > 4 -> k.dropLast(2)
        k.endsWith("s") && k.length > 3 -> k.dropLast(1)
        else -> k
    }

    /**
     * Español: groserías y palabras con doble sentido en algún país (ya sin tildes), y temas no aptos.
     * Ampliar con cuidado: es preferible quitar palabras inocentes que dejar pasar una mala.
     */
    val BLOCKED_ES: Set<String> = setOf(
        // dobles sentidos regionales
        "pajaro", "conejo", "pato", "huevo", "papaya", "bollo", "concha", "cola", "pico", "polla", "platano",
        "melon", "pepino", "chocho", "cuca", "chimba", "pija", "verga", "panocha", "cajeta", "coger", "torta",
        "bizcocho", "paloma", "chucha", "pinga", "mamey", "leche", "bicho", "pito", "bola", "mango", "chorizo",
        "nabo", "almeja", "chichi", "cachucha", "zorra", "perra", "vaca", "cerdo", "burro", "foca", "chiva",
        "cuero", "pepa", "toto", "bombon", "chocha", "chingar", "mamar", "pajilla", "tortilla", "cachondo",
        "pistola", "nalga",
        // groserías y cuerpo
        "culo", "teta", "pene", "caca", "pis", "pipi", "mierda", "puta", "puto", "coño", "joder", "pedo", "moco",
        // violencia, miedo, tristeza
        "arma", "bala", "muerte", "muerto", "sangre", "cuchillo", "bomba", "diablo", "demonio", "guerra",
        "fantasma", "monstruo", "tumba", "veneno", "calavera", "esqueleto", "bruja", "zombi", "cerveza", "vino",
    )

    /** Inglés: groserías, dobles sentidos y temas no aptos. */
    val BLOCKED_EN: Set<String> = setOf(
        "ass", "cock", "pussy", "dick", "boob", "butt", "poop", "pee", "beaver", "booty", "tit", "wiener",
        "weed", "bitch", "hoe", "sexy", "kiss", "bang", "screw", "balls", "nuts", "jugs", "melons", "pecker",
        "willy", "fanny", "johnson", "knob", "shaft",
        "gun", "knife", "bomb", "blood", "dead", "death", "kill", "devil", "hell", "ghost", "skull", "grave",
        "poison", "witch", "zombie", "monster", "beer", "wine", "drug", "fart", "snot", "vomit",
    )
}

/** Palabras con OpenAI o un servidor compatible (Ollama): una llamada normal a Chat Completions. */
class OpenAiWordSource(
    private val model: String,
    private val reasoningEffort: String?,
    private val brainName: String = ServerConfig.BRAIN_OPENAI,
    private val usageMeter: UsageMeter = UsageMeter.shared,
    clientProvider: () -> OpenAIClient = { OpenAIOkHttpClient.fromEnv() },
) : WordSource {
    private val client: OpenAIClient by lazy(clientProvider)

    override fun generate(language: String, count: Int, avoid: List<String>): String? {
        val params = ChatCompletionCreateParams.builder()
            .model(model)
            .maxCompletionTokens(MAX_TOKENS)
            .apply { reasoningEffort?.let { reasoningEffort(ReasoningEffort.of(it)) } }
            .addSystemMessage(WordPrompt.system(language))
            .addUserMessage(WordPrompt.user(count, avoid))
            .build()
        return metered(usageMeter, brainName, model) {
            val completion = client.chat().completions().create(params)
            TokenUsage.fromOpenAi(completion.usage().getOrNull()) to
                completion.choices().firstOrNull()?.message()?.content()?.getOrNull()
        }
    }

    private companion object { const val MAX_TOKENS = 1500L }
}

/** Palabras con Claude (Messages API, sin streaming). */
class ClaudeWordSource(
    private val model: String,
    private val usageMeter: UsageMeter = UsageMeter.shared,
    clientProvider: () -> AnthropicClient = { AnthropicOkHttpClient.fromEnv() },
) : WordSource {
    private val client: AnthropicClient by lazy(clientProvider)

    override fun generate(language: String, count: Int, avoid: List<String>): String? {
        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(MAX_TOKENS)
            .system(WordPrompt.system(language))
            .addUserMessage(WordPrompt.user(count, avoid))
            .build()
        return metered(usageMeter, ServerConfig.BRAIN_CLAUDE, model) {
            val message = client.messages().create(params)
            TokenUsage.fromClaude(message.usage()) to message.content().mapNotNull { it.text().getOrNull()?.text() }.joinToString("")
        }
    }

    private companion object { const val MAX_TOKENS = 1500L }
}

/**
 * Ejecuta una llamada de palabras y registra su consumo (kind=words). El resultado de negocio
 * (palabras propuestas y aceptadas) lo registra [WordService] en su propia línea, sin las palabras.
 */
internal inline fun metered(
    meter: UsageMeter,
    brain: String,
    model: String,
    call: () -> Pair<TokenUsage, String?>,
): String? {
    val started = System.nanoTime()
    var usage = TokenUsage.NONE
    var outcome = "error"
    try {
        val (u, text) = call()
        usage = u
        outcome = "ok"
        return text
    } finally {
        meter.record(brain, model, UsageMeter.KIND_WORDS, outcome, (System.nanoTime() - started) / 1_000_000, usage)
    }
}
