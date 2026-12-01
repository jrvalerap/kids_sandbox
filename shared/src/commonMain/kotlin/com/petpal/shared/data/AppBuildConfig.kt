package com.petpal.shared.data

/**
 * Configuración de la compilación, común a todas las plataformas. La rellena el punto de entrada de
 * cada plataforma (Android: `BuildConfig` en `AppContainer`; iOS: `Info.plist`/`xcconfig` o un archivo
 * generado por Gradle). [isDebug] activa las funciones solo de desarrollo (opción «Servidor», ajuste de voz).
 */
class AppBuildConfig(
    val backendUrl: String,
    val appToken: String,
    val isDebug: Boolean,
) {
    /** Servidor de la compilación. */
    val defaultEndpoint: BackendEndpoint get() = BackendEndpoint(backendUrl, appToken)

    /** Sin el token, para que nunca acabe en un log. */
    override fun toString(): String = "AppBuildConfig(backendUrl=$backendUrl, appToken=***, isDebug=$isDebug)"
}

/**
 * Servidor que usa la app: en desarrollo, el guardado en el dispositivo (o el de la compilación);
 * en release, siempre el de la compilación, aunque haya uno guardado. [persistent] solo se crea en desarrollo.
 */
fun createBackendSettings(
    config: AppBuildConfig,
    persistent: (default: BackendEndpoint) -> BackendSettings,
): BackendSettings =
    if (config.isDebug) persistent(config.defaultEndpoint) else InMemoryBackendSettings(config.defaultEndpoint)
