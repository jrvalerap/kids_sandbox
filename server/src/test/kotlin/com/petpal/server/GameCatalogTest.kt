package com.petpal.server

import com.petpal.protocol.GameId
import kotlin.test.Test
import kotlin.test.assertTrue

class GameCatalogTest {
    @Test
    fun everyGameIsOfferedInPersonaAndTool() {
        GameId.entries.forEach { game ->
            assertTrue(game.wireName in Persona.PERSONA, "La persona debe mencionar ${game.wireName}")
            assertTrue(game.wireName in PetTools.startGame.description, "La herramienta debe listar ${game.wireName}")
            assertTrue(GameCatalog.info(game).aliases.isNotEmpty())
        }
        assertTrue("ask which one" in Persona.PERSONA, "Si no dicen qué juego, Pipo pregunta cuál")
    }
}
