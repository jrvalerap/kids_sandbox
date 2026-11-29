package com.petpal.server

import java.util.concurrent.ConcurrentHashMap

/**
 * Limitador en memoria tipo token bucket, por clave (IP del cliente).
 * Capacidad = [perMinute]; se recarga de forma continua a [perMinute] tokens por minuto.
 */
class RateLimiter(
    private val perMinute: Int,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private class Bucket(var tokens: Double, var lastRefill: Long)

    private val buckets = ConcurrentHashMap<String, Bucket>()
    private val refillPerMs = perMinute / 60_000.0

    fun tryAcquire(key: String): Boolean {
        val now = nowMillis()
        if (buckets.size > MAX_KEYS) prune(now)
        val bucket = buckets.computeIfAbsent(key) { Bucket(perMinute.toDouble(), now) }
        synchronized(bucket) {
            val elapsed = (now - bucket.lastRefill).coerceAtLeast(0)
            bucket.tokens = minOf(perMinute.toDouble(), bucket.tokens + elapsed * refillPerMs)
            bucket.lastRefill = now
            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0
                return true
            }
            return false
        }
    }

    /** Elimina cubos inactivos (ya llenos) para que el mapa no crezca sin límite. */
    private fun prune(now: Long) {
        buckets.entries.removeIf { (_, b) -> now - b.lastRefill > IDLE_EVICT_MS }
    }

    private companion object {
        const val MAX_KEYS = 10_000
        const val IDLE_EVICT_MS = 120_000L
    }
}
