package io.github.waydefu.nyxel.ui

import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontStyle
import androidx.annotation.FontRes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import android.graphics.fonts.FontFamily as PlatformFontFamily

/**
 * SPEC §9 type: Latin and digits in Cormorant Garamond (bundled, OFL; labels in italics), Chinese in Noto Serif.
 *
 * Noto Serif TC is not bundled (tens of MB). Android already ships Noto Serif CJK, the same design, as the CJK font of
 * the system `serif` family, so the bundled family is given `serif` as its fallback: CJK glyphs Cormorant lacks come from
 * there instead of the default sans-serif chain. A plain Compose `FontFamily(Font(...))` cannot pick the fallback chain.
 */
object NyxelFonts {
    /** Weights built from the variable font (its axis is 300–700); Compose picks the nearest. */
    private val uprightWeights = listOf(400, 500, 600, 700)
    private val italicWeights = listOf(400, 600)

    fun family(res: Resources): FontFamily = runCatching { FontFamily(typeface(res)) }
        .getOrElse { FontFamily.Serif } // never fail the UI over a font: the system serif is the same Noto Serif for CJK

    private fun typeface(res: Resources): Typeface {
        val builder = PlatformFontFamily.Builder(font(res, R.font.cormorant_garamond, uprightWeights.first(), italic = false))
        uprightWeights.drop(1).forEach { builder.addFont(font(res, R.font.cormorant_garamond, it, italic = false)) }
        italicWeights.forEach { builder.addFont(font(res, R.font.cormorant_garamond_italic, it, italic = true)) }
        return Typeface.CustomFallbackBuilder(builder.build()).setSystemFallback("serif").build()
    }

    private fun font(res: Resources, @FontRes id: Int, weight: Int, italic: Boolean): Font =
        Font.Builder(res, id)
            .setWeight(weight)
            .setSlant(if (italic) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT)
            .setFontVariationSettings("'wght' $weight")
            .build()
}

/** Every Material text style in [family]; sizes and weights stay Material's. */
internal fun Typography.withFamily(family: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = family)
    return copy(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(), titleMedium = titleMedium.f(), titleSmall = titleSmall.f(),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(), labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
    )
}
