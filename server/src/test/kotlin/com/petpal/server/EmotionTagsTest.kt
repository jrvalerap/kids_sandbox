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
    fun unknownBracketTextIsKept() {
        assertEquals("[nota] hola", text(run("[nota] hola")))
        assertEquals("a [b, c] d", text(run("a [b, c] d")))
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
