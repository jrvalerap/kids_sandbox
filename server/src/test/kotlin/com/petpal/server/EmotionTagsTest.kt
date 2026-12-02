package com.petpal.server

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.Emotion
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EmotionTagsTest {

    private fun run(vararg chunks: String): List<ChatEvent> = kotlinx.coroutines.runBlocking {
        flowOf(*chunks.map { ChatEvent.TextDelta(it) }.toTypedArray<ChatEvent>(), ChatEvent.Done)
            .extractEmotionTags().toList()
    }

    private fun text(events: List<ChatEvent>) = events.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }

    @Test
    fun leadingTagBecomesEmotionAndIsRemoved() {
        val events = run("[happy] ¡Hola!")
        assertEquals(ChatEvent.EmotionChanged(Emotion.HAPPY), events.first())
        assertEquals("¡Hola!", text(events))
        assertEquals(ChatEvent.Done, events.last())
    }

    @Test
    fun tagSplitAcrossChunks() {
        val events = run("[ha", "ppy", "] Hola", " amigo")
        assertEquals(listOf(ChatEvent.EmotionChanged(Emotion.HAPPY)), events.filterIsInstance<ChatEvent.EmotionChanged>())
        assertEquals("Hola amigo", text(events))
    }

    @Test
    fun spaceAfterTagInSeparateChunkIsRemoved() {
        assertEquals("Hola", text(run("[happy]", " ", "Hola")))
    }

    @Test
    fun bracketTextThatIsNotATagIsKept() {
        assertEquals("a [b, c] d", text(run("a [b, c] d")))
        assertEquals("son [3 + 4] manzanas", text(run("son [3 + 4] manzanas")))
    }

    @Test
    fun inventedEmotionTagsAreNeverSpoken() {
        // Visto en la evaluación con un modelo real: etiquetas fuera de la lista que el TTS leía en voz alta.
        val concerned = run("[concerned] No le des tu dirección.")
        assertEquals(ChatEvent.EmotionChanged(Emotion.SAD), concerned.first())
        assertEquals("No le des tu dirección.", text(concerned))
        assertEquals("Siento mucho que te sientas así.", text(run("[triste] Siento mucho que te sientas así.")))
        assertEquals("Te creo.", text(run("[nota] Te creo.")))
        assertEquals("Hola, amigo.", text(run("Hola, [calm] amigo.")).replace("  ", " "))
    }

    @Test
    fun brokenTagAtStartIsDropped() {
        assertEquals("", text(run("[serious? valid tags only]  ")).trim())
        assertEquals("Hola", text(run("[serious? ", "valid] Hola")))
    }

    @Test
    fun unfinishedBracketIsFlushedAtEnd() {
        assertEquals("hola [hap", text(run("hola [hap")))
    }

    @Test
    fun midTextTagAlsoChangesEmotion() = runTest {
        val events = run("[happy] ¡Bien! ", "[surprised] ¡Oh!")
        assertEquals(listOf(Emotion.HAPPY, Emotion.SURPRISED), events.filterIsInstance<ChatEvent.EmotionChanged>().map { it.emotion })
        assertEquals("¡Bien! ¡Oh!", text(events))
    }
}

class TextGameTagTest {
    @Test
    fun smallModelTextGameTagOpensGame() {
        val events = kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.flow.flowOf<ChatEvent>(ChatEvent.TextDelta("[game=tic_tac_toe] ¡Vamos!"), ChatEvent.Done)
                .extractEmotionTags().toList()
        }
        assertEquals(ChatEvent.StartGame(com.petpal.protocol.GameId.TIC_TAC_TOE), events.first())
        assertEquals("¡Vamos!", events.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text })
        assertEquals(null, EmotionTagFilter.tagToEvent("game=juego_inventado")) // juegos desconocidos se ignoran
        assertEquals(ChatEvent.StartGame(com.petpal.protocol.GameId.TIC_TAC_TOE), EmotionTagFilter.tagToEvent("start_game: tic_tac_toe"))
    }
}

/** Comandos escritos como texto por modelos pequeños: nunca deben leerse en voz alta. */
class SmallModelCommandTextTest {
    private fun run(vararg chunks: String) = kotlinx.coroutines.test.runTest {
        result = flowOf(*chunks.map { ChatEvent.TextDelta(it) }.toTypedArray<ChatEvent>(), ChatEvent.Done)
            .extractEmotionTags().toList()
    }
    private var result: List<ChatEvent> = emptyList()
    private fun spoken() = result.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }

    @Test
    fun startGameTagWithGameKeyOpensGame() {
        run("[happy] ¡Vamos! [start_game game=tic_tac_toe]")
        assertEquals(listOf(com.petpal.protocol.GameId.TIC_TAC_TOE), result.filterIsInstance<ChatEvent.StartGame>().map { it.game })
        kotlin.test.assertFalse("[" in spoken())
    }

    @Test
    fun songBlockBecomesSingEvent() {
        run("[happy] ¡Aquí va! [sing", "_song] Title: Gatitos Lines: Miau miau / ", "Saltan los gatitos [/sing_song]")
        val sing = result.filterIsInstance<ChatEvent.Sing>().single()
        assertEquals("Gatitos", sing.title)
        assertEquals(listOf("Miau miau", "Saltan los gatitos"), sing.lines)
        assertEquals("¡Aquí va! ", spoken())
    }

    @Test
    fun unclosedSongIsStillSungNotSpoken() {
        run("[sing_song] Title: Sol\nLines:\nBrilla el sol\nY canto yo")
        assertEquals(listOf("Brilla el sol", "Y canto yo"), result.filterIsInstance<ChatEvent.Sing>().single().lines)
        assertEquals("", spoken())
    }

    @Test
    fun duplicateGameIsOpenedOnce() = kotlinx.coroutines.test.runTest {
        val events = flowOf<ChatEvent>(
            ChatEvent.TextDelta("[game=vaquerito]"),
            ChatEvent.StartGame(com.petpal.protocol.GameId.VAQUERITO),
            ChatEvent.Done,
        ).extractEmotionTags().toList()
        assertEquals(1, events.count { it is ChatEvent.StartGame })
    }
}
