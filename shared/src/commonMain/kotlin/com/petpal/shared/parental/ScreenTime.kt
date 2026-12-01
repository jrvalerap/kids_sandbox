package com.petpal.shared.parental

import kotlin.time.TimeSource

/**
 * Reloj inyectable para el límite diario (los tests avanzan el tiempo sin esperar).
 * - [elapsedMillis]: reloj monótono (no cambia si el usuario cambia la hora del teléfono).
 * - [today]: fecha local como texto ordenable, p. ej. "2026-12-01"; marca el cambio de día.
 */
interface Clock {
    fun elapsedMillis(): Long
    fun today(): String

    /** Reloj sin calendario (plataformas sin implementación): el día nunca cambia. */
    object WithoutCalendar : Clock {
        private val start = TimeSource.Monotonic.markNow()
        override fun elapsedMillis(): Long = start.elapsedNow().inWholeMilliseconds
        override fun today(): String = "today"
    }
}

/**
 * Uso de la app en un día: solo números agregados, nunca contenido.
 * [extraMillis] es el tiempo extra que dio un adulto hoy y [unlimited], si quitó el límite hasta mañana.
 */
data class DailyUsage(
    val day: String,
    val usedMillis: Long = 0,
    val extraMillis: Long = 0,
    val unlimited: Boolean = false,
)

/** Puerto: guarda el uso del día para que el límite sobreviva a cerrar la app. */
interface UsageStore {
    fun load(): DailyUsage?
    fun save(usage: DailyUsage)

    class InMemory(private var usage: DailyUsage? = null) : UsageStore {
        override fun load(): DailyUsage? = usage
        override fun save(usage: DailyUsage) { this.usage = usage }
    }
}

/** Reglas puras del límite diario (PC-04). */
object DailyLimit {
    const val MINUTE_MILLIS = 60_000L

    /** true si hoy ya se gastó el tiempo permitido (límite + extra) y nadie lo quitó para hoy. */
    fun isReached(limitMinutes: Int, usage: DailyUsage, today: String): Boolean {
        if (limitMinutes <= 0 || usage.day != today || usage.unlimited) return false
        return usage.usedMillis >= limitMinutes * MINUTE_MILLIS + usage.extraMillis
    }

    /** Minutos de uso hoy (redondeo hacia abajo) para la zona de padres. */
    fun usedMinutes(usage: DailyUsage, today: String): Int =
        if (usage.day != today) 0 else (usage.usedMillis / MINUTE_MILLIS).toInt()
}

/**
 * Cuenta el tiempo activo de la app por día: solo mientras está en primer plano (conversación,
 * juegos o simplemente abierta). La plataforma avisa con [onForeground]/[onBackground] y llama a
 * [tick] periódicamente; al cambiar de día el contador vuelve a cero.
 */
class ScreenTime(private val clock: Clock, private val store: UsageStore) {
    private var usage: DailyUsage = store.load()?.takeIf { it.day == clock.today() } ?: DailyUsage(clock.today())

    /** Inicio del tramo en primer plano aún no contado; null en segundo plano. */
    private var since: Long? = null

    val current: DailyUsage get() = usage
    val today: String get() = clock.today()

    fun onForeground() {
        tick()
        since = clock.elapsedMillis()
    }

    fun onBackground() {
        tick()
        since = null
    }

    /** Suma el tiempo en primer plano desde la última vez, cambia de día si toca y lo guarda. */
    fun tick(): DailyUsage {
        val now = clock.elapsedMillis()
        val today = clock.today()
        if (usage.day != today) usage = DailyUsage(today) // nuevo día: el contador (y el extra) empiezan de cero
        since?.let { start ->
            usage = usage.copy(usedMillis = usage.usedMillis + (now - start).coerceAtLeast(0))
            since = now
        }
        store.save(usage)
        return usage
    }

    fun isTimeUp(policy: ParentalPolicy): Boolean = DailyLimit.isReached(policy.dailyLimitMinutes, tick(), clock.today())

    /** Un adulto da [minutes] más para hoy (desde lo ya usado, para que sirvan aunque se pasara del límite). */
    fun grantExtra(policy: ParentalPolicy, minutes: Int) {
        tick()
        val limit = policy.dailyLimitMinutes * DailyLimit.MINUTE_MILLIS
        // Si ya se pasó del límite, el extra cuenta desde ahora: `limit + extra = usado + minutos`.
        val base = maxOf(usage.extraMillis, usage.usedMillis - limit)
        usage = usage.copy(extraMillis = base + minutes * DailyLimit.MINUTE_MILLIS)
        store.save(usage)
    }

    /** Un adulto quita el límite hasta mañana. */
    fun unlockToday() {
        tick()
        usage = usage.copy(unlimited = true)
        store.save(usage)
    }
}
