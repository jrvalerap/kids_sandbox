package com.petpal.app.platform

import android.content.Context
import com.petpal.protocol.AgeBand
import com.petpal.protocol.GameId
import com.petpal.shared.parental.Clock
import com.petpal.shared.parental.DailyUsage
import com.petpal.shared.parental.ParentalPolicy
import com.petpal.shared.parental.ParentalStore
import com.petpal.shared.parental.UsageStore
import java.time.LocalDate

/**
 * Ajustes de padres y uso del día en preferencias privadas del teléfono (`allowBackup=false`: no
 * salen por copia de seguridad). Solo números y listas cerradas; ningún dato del niño.
 */
class AndroidParentalStore(context: Context) : ParentalStore {
    private val prefs = context.applicationContext.getSharedPreferences("petpal_parental", Context.MODE_PRIVATE)

    override fun load(): ParentalPolicy = ParentalPolicy(
        dailyLimitMinutes = ParentalPolicy.normalizeLimit(prefs.getInt(KEY_LIMIT, 0)),
        // Un id desconocido (juego quitado en otra versión) se ignora.
        disabledGames = prefs.getStringSet(KEY_DISABLED_GAMES, emptySet()).orEmpty().mapNotNullTo(mutableSetOf()) { GameId.fromWire(it) },
        singingEnabled = prefs.getBoolean(KEY_SINGING, true),
        // Sin valor guardado (instalaciones anteriores) o desconocido → la franja más estricta.
        ageBand = AgeBand.fromWireOrStrictest(prefs.getString(KEY_AGE_BAND, null)),
    )

    override fun save(policy: ParentalPolicy) {
        prefs.edit()
            .putInt(KEY_LIMIT, policy.dailyLimitMinutes)
            .putStringSet(KEY_DISABLED_GAMES, policy.disabledGames.mapTo(mutableSetOf()) { it.wireName })
            .putBoolean(KEY_SINGING, policy.singingEnabled)
            .putString(KEY_AGE_BAND, policy.ageBand.wireName)
            .apply()
    }

    /** Uso del día (mismo archivo de preferencias; puerto aparte porque `load` devuelve otro tipo). */
    val usage: UsageStore = object : UsageStore {
        override fun load(): DailyUsage? {
            val day = prefs.getString(KEY_USAGE_DAY, null) ?: return null
            return DailyUsage(
                day = day,
                usedMillis = prefs.getLong(KEY_USAGE_MS, 0),
                extraMillis = prefs.getLong(KEY_EXTRA_MS, 0),
                unlimited = prefs.getBoolean(KEY_UNLIMITED, false),
            )
        }

        override fun save(usage: DailyUsage) {
            prefs.edit()
                .putString(KEY_USAGE_DAY, usage.day)
                .putLong(KEY_USAGE_MS, usage.usedMillis)
                .putLong(KEY_EXTRA_MS, usage.extraMillis)
                .putBoolean(KEY_UNLIMITED, usage.unlimited)
                .apply()
        }
    }

    private companion object {
        const val KEY_LIMIT = "daily_limit_minutes"
        const val KEY_DISABLED_GAMES = "disabled_games"
        const val KEY_SINGING = "singing_enabled"
        const val KEY_AGE_BAND = "age_band"
        const val KEY_USAGE_DAY = "usage_day"
        const val KEY_USAGE_MS = "usage_ms"
        const val KEY_EXTRA_MS = "usage_extra_ms"
        const val KEY_UNLIMITED = "usage_unlimited"
    }
}

/** Reloj del teléfono: monótono para medir el uso y fecha local para el cambio de día. */
object AndroidClock : Clock {
    override fun elapsedMillis(): Long = android.os.SystemClock.elapsedRealtime()
    override fun today(): String = LocalDate.now().toString()
}
