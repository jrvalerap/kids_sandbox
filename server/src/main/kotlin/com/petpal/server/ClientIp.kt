package com.petpal.server

/**
 * Identifica al cliente para el límite de peticiones.
 *
 * Sin proxy se usa la IP de la conexión. Detrás de Cloudflare Tunnel todas las peticiones llegan
 * desde `cloudflared` (localhost), así que, solo si `TRUST_PROXY` está activo, se usa:
 * 1. `CF-Connecting-IP`: Cloudflare la reemplaza siempre con la IP real del cliente.
 * 2. `X-Forwarded-For`: la **última** entrada, que es la que añade el proxy más cercano
 *    (las primeras las puede inventar el cliente).
 *
 * Nunca activar `TRUST_PROXY` si el puerto del servidor es accesible sin pasar por el proxy:
 * cualquiera podría falsear estas cabeceras y saltarse el límite.
 */
object ClientIp {
    const val CF_CONNECTING_IP = "CF-Connecting-IP"

    /** Longitud máxima aceptada (una IPv6 completa ocupa 45); evita claves enormes en el limitador. */
    private const val MAX_LENGTH = 45
    private val IP_CHARS = Regex("^[0-9A-Fa-f:.]+$")

    fun resolve(remoteHost: String, cfConnectingIp: String?, forwardedFor: String?, trustProxy: Boolean): String {
        if (!trustProxy) return remoteHost
        sanitize(cfConnectingIp)?.let { return it }
        sanitize(forwardedFor?.split(',')?.lastOrNull())?.let { return it }
        return remoteHost
    }

    private fun sanitize(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_LENGTH && IP_CHARS.matches(it) }
}
