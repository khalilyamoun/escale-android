package com.kyamoun.badboud.domain

import kotlin.math.pow

object Contrast {
    private val hex = Regex("#[a-fA-F0-9]{6}")
    fun isHex(color: String) = color.matches(hex)

    /** WCAG relative luminance in linear sRGB. */
    private fun luminance(color: String): Double {
        require(isHex(color))
        fun channel(start: Int): Double {
            val srgb = color.substring(start, start + 2).toInt(16) / 255.0
            return if (srgb <= 0.04045) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5)
    }

    fun ratio(a: String, b: String): Double {
        val first = luminance(a)
        val second = luminance(b)
        return (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
    }

    /** An imported palette can use the same color for text and surface. Paper and Ink cover every surface. */
    internal fun readableOnSurface(colors: ThemeColors, preferred: String): String {
        if (ratio(preferred, colors.surface) >= 4.5) return preferred
        return listOf(colors.text, colors.textMuted, colors.onAccent,
            BuiltInThemes.byId.getValue("paper").colors.surface, BuiltInThemes.byId.getValue("ink").colors.background)
            .first { ratio(it, colors.surface) >= 4.5 }
    }

    fun minimumTextContrast(colors: ThemeColors): Double {
        val surfaces = listOf(colors.background, colors.surface, colors.surfaceRaised)
        val labels = listOf(colors.text, colors.textMuted, colors.warning, colors.unreachable)
        val onSurface = surfaces.minOf { surface -> labels.minOf { label -> ratio(label, surface) } }
        return minOf(ratio(colors.onAccent, colors.accent), onSurface)
    }
}
