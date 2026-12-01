package com.petpal.shared.data

/**
 * Funciones solo de desarrollo (PC-03). Una única decisión a partir de `BuildConfig.DEBUG` para que
 * en release no existan: ni la opción «Servidor» del menú (URL y token del backend), ni el ajuste
 * de voz por adb, ni el servidor guardado en el teléfono.
 */
class DevOptions(val isDebug: Boolean) {
    /** Opción «Servidor» del menú: solo en desarrollo. */
    val serverOption: Boolean get() = isDebug

    /** Ajuste de voz y tono por intent de adb: solo en desarrollo. */
    val voiceTuning: Boolean get() = isDebug

    /** Servidor guardado en el teléfono: en release se usa siempre el de la compilación, en memoria. */
    val persistentServer: Boolean get() = isDebug

    /** [settings] si la opción «Servidor» existe en esta compilación; si no, null (el menú la oculta). */
    fun serverSettingsForMenu(settings: BackendSettings): BackendSettings? = settings.takeIf { serverOption }
}
