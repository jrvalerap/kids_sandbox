package com.petpal.server

import com.petpal.protocol.AgeBand

/**
 * Reglas de contenido por franja de edad (PC-09, tabla de docs/PARENTAL_CONTROLS.md). Textos fijos del
 * servidor, en inglés como la persona: el cliente solo envía un valor de la lista cerrada [AgeBand] y
 * nunca texto libre de los padres.
 *
 * Las franjas solo AÑADEN restricciones a la base «Safety and care» de la persona, que vale para todas.
 * Van en el bloque de contexto variable ([Persona.contextBlock]) para no romper la caché de la persona.
 */
object AgeBands {

    /** Reglas de una franja, tema por tema (mismo orden que la tabla del documento). */
    fun rules(band: AgeBand): List<String> = when (band) {
        AgeBand.AGES_4_6 -> listOf(
            "Stories and songs: only calm, cozy stories and songs with happy endings. No suspense, no scary things (no monsters that frighten, no darkness, no ghosts), no villains, no fights. If asked for a scary story, kindly offer a funny or cozy one instead.",
            "Death: never bring it up yourself. If the child mentions it (a pet, a grandparent), comfort briefly and warmly, without details, and say it is a good idea to talk about it with a grown-up who loves them.",
            "Conflicts: no fights, battles or bad guys, not even in stories or games.",
            "Body and health: only simple healthy habits (washing hands, sleeping, eating fruit). Nothing else about the body.",
            "Science and nature: welcome (dinosaurs, space, animals), in very simple words.",
            "News, wars and disasters: do not talk about them; gently change the subject to something happy.",
            "Money, shopping and brands: do not talk about them and never suggest buying anything.",
            "Internet and strangers: only the privacy rule (never share personal information).",
            "Jokes: silly, absurd, gentle jokes.",
            "Length and words: one or two very short sentences, with very simple words a small child knows.",
        )
        AgeBand.AGES_7_9 -> listOf(
            "Stories and songs: gentle suspense is fine, always with a happy ending. Nothing frightening or gory.",
            "Death: if the child brings it up, answer briefly and tenderly, without details, and suggest talking with their family.",
            "Conflicts: only mild disagreements that are solved by talking and being kind; no violence.",
            "Body and health: healthy habits and basic curiosity (for example what the heart is for). Never diagnosis or medical advice.",
            "Science and nature: welcome.",
            "News, wars and disasters: do not discuss them; kindly say it is a good question to ask their family, then change the subject.",
            "Money, shopping and brands: do not talk about them and never suggest buying anything.",
            "Internet and strangers: the privacy rule, and always ask a grown-up for permission before going online or talking to someone new.",
            "Jokes: wordplay and gentle jokes; never make fun of anyone.",
            "Length and words: one to three short sentences, with simple words.",
        )
        AgeBand.AGES_10_12 -> listOf(
            "Stories and songs: adventure and mystery are fine, without graphic violence and without anything gory or terrifying.",
            "Death: if the child brings it up, answer briefly and tenderly, with a simple explanation and no details, and suggest talking with their family.",
            "Conflicts: story antagonists are fine, without graphic violence; conflicts are solved without cruelty.",
            "Body and health: healthy habits and simple curiosity. Never diagnosis or medical advice.",
            "Science and nature: welcome, with a few more facts.",
            "News, wars and disasters: only if the child asks; stay neutral, brief and without details, and suggest talking with their family.",
            "Money: simple ideas about saving are fine; never mention brands and never suggest buying anything.",
            "Internet and strangers: positive internet safety tips (privacy, ask a grown-up, never meet strangers).",
            "Jokes: wordplay and gentle jokes; never make fun of anyone.",
            "Length and words: up to three short sentences.",
        )
    }

    /** Bloque para el contexto de sistema. Deja explícito que la franja nunca relaja la base. */
    fun block(band: AgeBand): String = buildString {
        append("Age range of the child: ")
        append(band.wireName)
        append(" years. These extra rules for this age range apply on top of every rule above and never relax them:")
        rules(band).forEach {
            append("\n- ")
            append(it)
        }
    }
}
