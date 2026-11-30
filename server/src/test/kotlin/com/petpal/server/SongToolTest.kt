package com.petpal.server

import com.petpal.protocol.ChatEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SongToolTest {
    private fun parse(json: String) = ToolCalls.parse(ToolCalls.SING_SONG, json)

    @Test
    fun validSongIsCleanedAndMappedToEvent() {
        val action = parse("""{"title":"La **luna**","lines":["Luna [lunera]", "  brilla   en el cielo ", ""]}""")
        assertEquals(ToolAction.Sing("La luna", listOf("Luna lunera", "brilla en el cielo")), action)
        assertEquals(ChatEvent.Sing("La luna", listOf("Luna lunera", "brilla en el cielo")), action.toEvent())
    }

    @Test
    fun rejectsBadShapes() {
        assertIs<ToolAction.Invalid>(parse("""{"title":"x","lines":["solo una"]}""")) // muy corta
        assertIs<ToolAction.Invalid>(parse("""{"title":"x","lines":${(1..9).map { "\"l$it\"" }}}""")) // muy larga
        assertIs<ToolAction.Invalid>(parse("""{"title":"x","lines":["a", 3]}"""))
        assertIs<ToolAction.Invalid>(parse("""{"title":"x","lines":["a","b"],"extra":1}"""))
        assertIs<ToolAction.Invalid>(parse("""{"title":"","lines":["a","b"]}"""))
        assertIs<ToolAction.Invalid>(parse("""{"title":"x","lines":["a","${"b".repeat(121)}"]}"""))
    }

    @Test
    fun personaForbidsCopyrightedLyrics() {
        assertTrue("copyrighted" in Persona.PERSONA)
        assertTrue(ToolCalls.SING_SONG in Persona.PERSONA)
    }
}
