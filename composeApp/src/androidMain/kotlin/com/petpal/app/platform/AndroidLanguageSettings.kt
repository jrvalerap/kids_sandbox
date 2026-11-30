package com.petpal.app.platform

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.petpal.app.ui.LanguageSettings
import java.util.Locale

/**
 * Idioma de la app en Android.
 * - Android 13+ (API 33): idioma por app del sistema (LocaleManager); también aparece en
 *   Ajustes › Apps › PetPal › Idioma y el sistema recarga la pantalla solo.
 * - Versiones anteriores: se guarda la elección y [AppLocale.wrap] la aplica al crear la Activity.
 */
class AndroidLanguageSettings(private val activity: Activity) : LanguageSettings {

    override val current: String?
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales
                .takeIf { !it.isEmpty }?.get(0)?.language
        } else {
            AppLocale.stored(activity)
        }

    override fun set(tag: String?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            AppLocale.store(activity, tag)
            activity.recreate()
        }
    }
}

/** Aplica el idioma guardado en versiones de Android sin idioma por app (< 13). */
object AppLocale {
    private const val PREFS = "petpal_language"
    private const val KEY = "tag"

    fun stored(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    fun store(context: Context, tag: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (tag == null) remove(KEY) else putString(KEY, tag)
        }.apply()
    }

    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base // lo hace el sistema
        val tag = stored(base) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply { setLocale(locale) }
        return base.createConfigurationContext(config)
    }
}
