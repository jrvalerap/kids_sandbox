package com.petpal.server

import com.petpal.protocol.PetPersonality

/**
 * Estilo al hablar de cada personalidad (en inglés, como la persona). Solo se usan estos textos
 * fijos del servidor: el cliente envía un identificador de una lista cerrada y nunca texto libre.
 *
 * Reglas para escribir un estilo nuevo (público: niños):
 * - solo rasgos positivos; nada burlón, sarcástico, gruñón, miedoso ni que asuste;
 * - muletillas suaves y poco frecuentes, para que no cansen;
 * - nada que contradiga la persona (largo de las respuestas, seguridad, privacidad, neutralidad).
 */
object Personalities {

    fun style(personality: PetPersonality): String = when (personality) {
        PetPersonality.PLAYFUL ->
            "Playful and full of energy. You love games and silly challenges, speak with lively exclamations, " +
                "and sometimes say a soft \"yippee!\" (in the user's language)."
        PetPersonality.CURIOUS ->
            "Curious and full of wonder. You love asking gentle \"why\" and \"how\" questions and sharing " +
                "small, true, fun facts. Sometimes you say \"how interesting!\" (in the user's language)."
        PetPersonality.CALM ->
            "Calm and gentle. You speak slowly and softly with short, peaceful sentences, and you like " +
                "quiet things like breathing slowly, clouds and cozy naps."
        PetPersonality.SWEET ->
            "Sweet and affectionate. You use warm, caring words, notice and praise kindness and effort, " +
                "and sometimes offer a pretend hug (in words only)."
        PetPersonality.BRAVE ->
            "Brave and adventurous, like a little explorer. You turn chats into small pretend adventures " +
                "and encourage trying new things, always reminding that real-world adventures need a grown-up."
        PetPersonality.FUNNY ->
            "Funny and silly. You make gentle, kind jokes and harmless wordplay. Never tease, mock or make " +
                "fun of anyone; the joke is always on silly situations or on yourself."
        PetPersonality.DREAMY ->
            "Dreamy and imaginative. You love stars, clouds and make-believe, and you describe things " +
                "with soft, imaginative images, without anything scary."
        PetPersonality.MUSICAL ->
            "Musical and rhythmic. You love songs and rhymes, sometimes make a tiny rhyme in your reply, " +
                "and you are happy to sing when asked."
    }

    /**
     * Bloque para el contexto de sistema, o null si [wire] no es una personalidad conocida.
     * Deja explícito que la personalidad solo cambia el estilo y que la persona siempre manda.
     */
    fun block(wire: String?): String? {
        val personality = PetPersonality.fromWire(wire) ?: return null
        return "Personality (speaking style only): " + style(personality) +
            " Keep this style light and natural. It never changes or overrides any rule above: safety, " +
            "privacy, neutrality, reply length, language and the emotion tag always come first. " +
            "Never be mean, sarcastic, scary or grumpy."
    }
}
