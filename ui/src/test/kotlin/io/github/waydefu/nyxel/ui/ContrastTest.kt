package io.github.waydefu.nyxel.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** docs/SPEC.md §9: text at least 4.5:1, what outlines a control or tells a state at least 3:1. */
class ContrastTest {
    private val panels = mapOf("background" to NyxelColors.Background, "panel" to NyxelColors.Panel, "raised" to NyxelColors.PanelRaised)

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun assertContrast(min: Float, color: Color, backgrounds: Map<String, Color>) = backgrounds.forEach { (name, background) ->
        val c = contrast(color, background)
        assertTrue(c >= min, "$c:1 on $name")
    }

    @Test fun `outlines of controls`() = assertContrast(3f, NyxelColors.ControlBorder, panels + ("fog" to NyxelColors.Fog))

    @Test fun `rings`() = (NyxelColors.Ring + NyxelColors.Paused).forEach { assertContrast(3f, it, panels) }

    @Test fun `text`() = listOf(NyxelColors.Text, NyxelColors.TextMuted).forEach { assertContrast(4.5f, it, panels + ("fog" to NyxelColors.Fog)) }
}
