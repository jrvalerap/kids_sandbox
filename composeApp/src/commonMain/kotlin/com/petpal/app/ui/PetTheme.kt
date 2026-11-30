package com.petpal.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.petpal.app.resources.Res
import com.petpal.app.resources.jakarta_bold
import com.petpal.app.resources.jakarta_extrabold
import com.petpal.app.resources.jakarta_medium
import com.petpal.app.resources.jakarta_semibold
import com.petpal.app.resources.sniglet_extrabold
import com.petpal.app.resources.sniglet_regular
import org.jetbrains.compose.resources.Font

/**
 * Temas visuales de la app. Todos comparten estructura, tipografía y formas; solo cambian los
 * colores. Propuesta de diseño en docs/design/stitch-feedback.md.
 */
enum class AppTheme(val id: String) {
    /** Crema cálido de PetPal con coral oscuro y colores por juego (por defecto). */
    WARM("warm"),
    /** «Sunny Sky» de Google Stitch: cielo claro y cobalto. */
    SKY("sky"),
    /** Colores originales de PetPal (coral claro). */
    CLASSIC("classic");

    companion object {
        val DEFAULT = WARM
        fun fromId(id: String?): AppTheme = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** Puerto para recordar el tema elegido en el dispositivo (preferencia de interfaz). */
interface ThemeStore {
    fun load(): String?
    fun save(id: String)

    /** Sin persistencia (tests, vistas previas). */
    object InMemory : ThemeStore {
        private var value: String? = null
        override fun load() = value
        override fun save(id: String) { value = id }
    }
}

/**
 * Tokens de color de un tema. Pares «color / on-color»: el texto sobre cada color cumple WCAG AA
 * (≥ 4,5:1) en WARM y SKY. Los colores por juego no dependen solo del tono: siempre van con forma
 * o icono distintos.
 */
@Immutable
data class PetPalette(
    val background: Color,
    val surface: Color,
    val surfaceLow: Color,
    val ink: Color,
    val inkSoft: Color,
    val outline: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    /** Botones apagados (acciones no disponibles). */
    val disabled: Color,
    val onDisabled: Color,
) {
    // Fichas del tres en raya: el niño (X, cobalto) y Pipo (O, terracota).
    val playerX: Color get() = COBALT
    val playerXContainer: Color get() = COBALT_CONTAINER
    val playerO: Color get() = secondary
    val playerOContainer: Color get() = secondaryContainer

    // Acciones de Vaquerito: cada una con su color (y su icono). Par (acento, contenedor).
    val reload: Pair<Color, Color> get() = success to successContainer
    val shoot: Pair<Color, Color> get() = secondary to secondaryContainer
    val block: Pair<Color, Color> get() = COBALT to COBALT_CONTAINER
    val reflect: Pair<Color, Color> get() = tertiary to tertiaryContainer

    // Juguetes de los minijuegos visuales (globos, confeti): vivos e iguales en todos los temas.
    // Nunca solo color: los globos de respuesta llevan su número y los bichitos su dibujo.
    val toys: List<Color> get() = TOYS
    // Pastel de letras: colores del pastel (iguales en todos los temas, como el cobalto) y plato del tema.
    val cakeFrosting: Color get() = CAKE_FROSTING
    val cakeSponge: Color get() = CAKE_SPONGE
    val cakeBerry: Color get() = CAKE_BERRY
    val cakeCream: Color get() = CAKE_CREAM
    val cakePlate: Color get() = surface

    /** Cielo claro del campo de globos y de los bocadillos de los minijuegos (maqueta de Stitch). */
    val sky: Color get() = SKY

    companion object {
        private val SKY = Color(0xFFE6F1FD)
        private val TOYS = listOf(
            Color(0xFFE5484D), // rojo
            Color(0xFF3B82F6), // azul
            Color(0xFFFFB020), // amarillo
            Color(0xFF2FB67C), // verde
            Color(0xFF9B6BFF), // morado
            Color(0xFFFF7A3D), // naranja
        )
        private val INK = Color(0xFF2A2230) // igual que el contorno de Pipo
        private val COBALT = Color(0xFF005387)
        private val COBALT_CONTAINER = Color(0xFFCFE5FF)
        private val CAKE_FROSTING = Color(0xFFF7B6CB) // glaseado rosa
        private val CAKE_SPONGE = Color(0xFFF2C46D)   // masa dorada (borde)
        private val CAKE_BERRY = Color(0xFFD7263D)    // fresa
        private val CAKE_CREAM = Color(0xFFFFF7EC)    // nata

        private val shared = PetPalette(
            background = Color(0xFFFFF6E9),
            surface = Color(0xFFFFFFFF),
            surfaceLow = Color(0xFFFFEEDB),
            ink = INK,
            inkSoft = Color(0xFF5E5262),
            outline = Color(0xFFB9A79A),
            primary = Color(0xFFB4441F),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFDBCC),
            onPrimaryContainer = Color(0xFF3A0B00),
            secondary = Color(0xFFA73920),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFFFDAD2),
            onSecondaryContainer = Color(0xFF3D0600),
            tertiary = Color(0xFF764400),
            tertiaryContainer = Color(0xFFFFDCBE),
            onTertiaryContainer = Color(0xFF2C1600),
            success = Color(0xFF146A59),
            onSuccess = Color.White,
            successContainer = Color(0xFFA4F2DB),
            onSuccessContainer = Color(0xFF00382D),
            error = Color(0xFFBA1A1A),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF93000A),
            disabled = Color(0xFFE9E1DA),
            onDisabled = Color(0xFF8A7F86),
        )

        val Warm = shared

        val Sky = shared.copy(
            background = Color(0xFFF7FAFC),
            surface = Color(0xFFFFFFFF),
            surfaceLow = Color(0xFFE5EEF5),
            inkSoft = Color(0xFF4D4353),
            outline = Color(0xFFC0C7D1),
            primary = COBALT,
            primaryContainer = COBALT_CONTAINER,
            onPrimaryContainer = Color(0xFF001D34),
            disabled = Color(0xFFE2E8EE),
            onDisabled = Color(0xFF7D848C),
        )

        /** Colores originales (el coral claro con texto blanco no llega a 4,5:1; se mantiene por gusto). */
        val Classic = shared.copy(
            surfaceLow = Color(0xFFFFE3CC),
            ink = Color(0xFF3A2E2A),
            primary = Color(0xFFFF7A59),
            primaryContainer = Color(0xFFFFE3CC),
            onPrimaryContainer = Color(0xFF3A2E2A),
        )

        fun of(theme: AppTheme) = when (theme) {
            AppTheme.WARM -> Warm
            AppTheme.SKY -> Sky
            AppTheme.CLASSIC -> Classic
        }
    }
}

private val LocalPetPalette = staticCompositionLocalOf { PetPalette.Warm }

/** Colores del tema activo. */
val PetColors: PetPalette
    @Composable @ReadOnlyComposable get() = LocalPetPalette.current

/** Familias tipográficas: Sniglet (títulos, redondeada) y Plus Jakarta Sans (texto). Ambas OFL. */
object PetFonts {
    val display: FontFamily
        @Composable get() = FontFamily(
            Font(Res.font.sniglet_regular, FontWeight.Normal),
            Font(Res.font.sniglet_extrabold, FontWeight.ExtraBold),
        )
    val body: FontFamily
        @Composable get() = FontFamily(
            Font(Res.font.jakarta_medium, FontWeight.Medium),
            Font(Res.font.jakarta_semibold, FontWeight.SemiBold),
            Font(Res.font.jakarta_bold, FontWeight.Bold),
            Font(Res.font.jakarta_extrabold, FontWeight.ExtraBold),
        )
}

@Composable
private fun petTypography(): Typography {
    val display = PetFonts.display
    val body = PetFonts.body
    return Typography(
        displaySmall = TextStyle(fontFamily = display, fontSize = 32.sp, lineHeight = 40.sp),
        headlineMedium = TextStyle(fontFamily = display, fontSize = 28.sp, lineHeight = 34.sp),
        headlineSmall = TextStyle(fontFamily = display, fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = TextStyle(fontFamily = display, fontSize = 22.sp, lineHeight = 28.sp),
        titleMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
        titleSmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp),
        bodyLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
        bodyMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
        bodySmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp),
        labelMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp),
        labelSmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    )
}

@Composable
fun PetTheme(theme: AppTheme = AppTheme.DEFAULT, content: @Composable () -> Unit) {
    val p = PetPalette.of(theme)
    CompositionLocalProvider(LocalPetPalette provides p) {
        MaterialTheme(
            colorScheme = lightColorScheme(
                primary = p.primary,
                onPrimary = p.onPrimary,
                primaryContainer = p.primaryContainer,
                onPrimaryContainer = p.onPrimaryContainer,
                secondary = p.secondary,
                onSecondary = p.onSecondary,
                secondaryContainer = p.secondaryContainer,
                onSecondaryContainer = p.onSecondaryContainer,
                tertiary = p.tertiary,
                tertiaryContainer = p.tertiaryContainer,
                onTertiaryContainer = p.onTertiaryContainer,
                error = p.error,
                errorContainer = p.errorContainer,
                onErrorContainer = p.onErrorContainer,
                background = p.background,
                onBackground = p.ink,
                surface = p.surface,
                onSurface = p.ink,
                surfaceVariant = p.surfaceLow,
                onSurfaceVariant = p.inkSoft,
                surfaceContainer = p.surface,
                surfaceContainerHigh = p.surface,
                outline = p.outline,
            ),
            typography = petTypography(),
            content = content,
        )
    }
}
