package com.petpal.app.ui

import com.petpal.app.resources.Res
import com.petpal.app.resources.didnt_hear
import com.petpal.app.resources.generic_error
import com.petpal.app.resources.greeting
import com.petpal.app.resources.need_mic
import com.petpal.app.resources.no_stt
import com.petpal.app.resources.not_authorized
import com.petpal.app.resources.offline
import com.petpal.app.resources.too_many_requests
import com.petpal.app.resources.time_up
import com.petpal.app.resources.ask_grown_up
import com.petpal.shared.domain.PetMessage
import com.petpal.shared.domain.PetTexts
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** Implementación multiplataforma de [PetTexts] con los recursos de Compose (composeResources/values-XX/strings.xml). */
object ResourcePetTexts : PetTexts {
    override suspend fun get(message: PetMessage): String = getString(message.resource)
}

val PetMessage.resource: StringResource
    get() = when (this) {
        PetMessage.GREETING -> Res.string.greeting
        PetMessage.OFFLINE -> Res.string.offline
        PetMessage.NEED_MIC -> Res.string.need_mic
        PetMessage.NO_STT -> Res.string.no_stt
        PetMessage.DIDNT_HEAR -> Res.string.didnt_hear
        PetMessage.TOO_MANY_REQUESTS -> Res.string.too_many_requests
        PetMessage.NOT_AUTHORIZED -> Res.string.not_authorized
        PetMessage.GENERIC_ERROR -> Res.string.generic_error
        PetMessage.TIME_UP -> Res.string.time_up
        PetMessage.ASK_GROWN_UP -> Res.string.ask_grown_up
    }
