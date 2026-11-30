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

class ExplicitGameRequestTest {
    @Test
    fun detectsExplicitRequests() {
        kotlin.test.assertEquals(GameId.VAQUERITO, GameCatalog.explicitRequest("¡Sí! Abre el vaquerito, quiero jugar ya"))
        kotlin.test.assertEquals(GameId.TIC_TAC_TOE, GameCatalog.explicitRequest("¡Sí, juguemos al tres en raya ahora!"))
        kotlin.test.assertEquals(GameId.TIC_TAC_TOE, GameCatalog.explicitRequest("Let's play tic-tac-toe"))
        kotlin.test.assertEquals(GameId.BALLOONS, GameCatalog.explicitRequest("¡Vamos a jugar a explotar globos!"))
        kotlin.test.assertEquals(GameId.MATH_BALLOONS, GameCatalog.explicitRequest("Quiero jugar a las matemáticas"))
        kotlin.test.assertEquals(GameId.CRITTER_HUNT, GameCatalog.explicitRequest("Juguemos a cazar bichitos"))
    }

    @Test
    fun ignoresAmbiguousOrNegativeText() {
        kotlin.test.assertNull(GameCatalog.explicitRequest("Quiero jugar"))
        kotlin.test.assertNull(GameCatalog.explicitRequest("Quiero jugar con mi gato"))
        kotlin.test.assertNull(GameCatalog.explicitRequest("No quiero jugar al vaquerito"))
        kotlin.test.assertNull(GameCatalog.explicitRequest("¿Cómo se juega el vaquerito?"))
        kotlin.test.assertNull(GameCatalog.explicitRequest("Juguemos vaquerito o tres en raya"))
    }
}

class PersonaContextTest {
    @Test
    fun contextNamesTheLanguageExplicitly() {
        assertTrue("Always reply in Spanish" in Persona.contextBlock("es-ES", null))
        assertTrue("Always reply in English" in Persona.contextBlock("en-US", null))
    }
}
