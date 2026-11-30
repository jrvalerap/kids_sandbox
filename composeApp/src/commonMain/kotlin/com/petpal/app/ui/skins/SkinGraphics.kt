package com.petpal.app.ui.skins

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import com.petpal.shared.skins.PetSkin

/** Color "#RRGGBB" → Color de Compose. */
fun hexColor(hex: String): Color = Color(0xFF000000 or hex.removePrefix("#").toLong(16))

/** Una capa ya convertida a Path de Compose, en el lienzo de 200×200 del catálogo. */
class SkinLayer(val path: Path, val fill: Color, val stroke: Float?)

/**
 * Aspecto listo para dibujar: los paths SVG del catálogo se parsean UNA vez (no en cada frame).
 * Orden y colores según docs/PETS_CATALOG.md; `front` va aparte porque se pinta sobre la cara.
 */
class SkinGraphics(val skin: PetSkin) {
    val behindFace: List<SkinLayer>
    val front: SkinLayer?
    val cheek: Color = hexColor(skin.colors.cheek)
    val faceDy: Float = skin.faceDy

    init {
        val c = skin.colors
        val l = skin.layers
        val thick = if (skin.outline) OUTLINE else null
        val thin = if (skin.outline) OUTLINE_THIN else null
        fun layer(d: String?, fill: String, stroke: Float?) = d?.let { SkinLayer(parse(it), hexColor(fill), stroke) }
        fun layer(d: String?, fill: Color, stroke: Float?) = d?.let { SkinLayer(parse(it), fill, stroke) }
        behindFace = listOfNotNull(
            layer(l.back, c.accent, thick),
            layer(l.feet, c.shade, thick),
            layer(l.body, c.body, thick),
            layer(l.shade, c.shade, null),
            layer(l.belly, c.belly, null),
            layer(l.shine, Color.White.copy(alpha = 0.6f), null),
            layer(l.extra, c.accent2, thin),
            layer(l.mask, c.mask, thin),
        )
        front = layer(l.front, c.accent2, thin)
    }

    companion object {
        const val SIZE = 200f
        const val OUTLINE = 5f
        const val OUTLINE_THIN = 3.5f
        val INK = Color(0xFF2A2230)

        private fun parse(d: String): Path = PathParser().parsePathString(d).toPath()
    }
}
