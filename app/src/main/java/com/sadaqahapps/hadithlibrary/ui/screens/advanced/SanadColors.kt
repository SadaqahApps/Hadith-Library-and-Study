package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.compose.ui.graphics.Color

data class NarratorNodePalette(
    val containerLight: Color,
    val containerDark: Color,
    val accent: Color,
    val badgeBg: Color,
    val badgeText: Color
) {
    fun containerFor(isDark: Boolean): Color = if (isDark) containerDark else containerLight
}

/**
 * Harmonious, scholarly colour-coded palettes for Sanad Explorer narrator containers.
 * Every narrator identity within the same chain keeps a consistent visual palette.
 */
object SanadPalette {
    val entries: List<NarratorNodePalette> = listOf(
        // 1. Forest Emerald
        NarratorNodePalette(
            containerLight = Color(0xFFEBF3ED),
            containerDark = Color(0xFF1A3124),
            accent = Color(0xFF14422C),
            badgeBg = Color(0xFF14422C),
            badgeText = Color(0xFFFBF5E6)
        ),
        // 2. Deep Teal Slate
        NarratorNodePalette(
            containerLight = Color(0xFFE8F1F2),
            containerDark = Color(0xFF182E32),
            accent = Color(0xFF1D5B63),
            badgeBg = Color(0xFF1D5B63),
            badgeText = Color(0xFFFBF5E6)
        ),
        // 3. Antique Bronze / Amber
        NarratorNodePalette(
            containerLight = Color(0xFFFBF2E1),
            containerDark = Color(0xFF332818),
            accent = Color(0xFF9C6D24),
            badgeBg = Color(0xFF8C601D),
            badgeText = Color(0xFFFBF5E6)
        ),
        // 4. Scholarly Indigo
        NarratorNodePalette(
            containerLight = Color(0xFFEDEFF6),
            containerDark = Color(0xFF1F2438),
            accent = Color(0xFF35457A),
            badgeBg = Color(0xFF35457A),
            badgeText = Color(0xFFFBF5E6)
        ),
        // 5. Burgundy Plum
        NarratorNodePalette(
            containerLight = Color(0xFFF6ECEE),
            containerDark = Color(0xFF341E24),
            accent = Color(0xFF743343),
            badgeBg = Color(0xFF743343),
            badgeText = Color(0xFFFBF5E6)
        ),
        // 6. Olive Sage
        NarratorNodePalette(
            containerLight = Color(0xFFF1F3E6),
            containerDark = Color(0xFF282E1C),
            accent = Color(0xFF4D622E),
            badgeBg = Color(0xFF4D622E),
            badgeText = Color(0xFFFBF5E6)
        ),
        // 7. Terracotta Ochre
        NarratorNodePalette(
            containerLight = Color(0xFFF9EEE7),
            containerDark = Color(0xFF35231B),
            accent = Color(0xFF8B4729),
            badgeBg = Color(0xFF8B4729),
            badgeText = Color(0xFFFBF5E6)
        ),
        // 8. Steel Cyan
        NarratorNodePalette(
            containerLight = Color(0xFFEAF0F5),
            containerDark = Color(0xFF1B2732),
            accent = Color(0xFF2E5470),
            badgeBg = Color(0xFF2E5470),
            badgeText = Color(0xFFFBF5E6)
        )
    )

    fun paletteForIdentity(identityKey: String, positionIndex: Int, assignedMap: MutableMap<String, Int>): NarratorNodePalette {
        val index = assignedMap.getOrPut(identityKey) { positionIndex % entries.size }
        return entries[index % entries.size]
    }

    val unmatchedPalette = NarratorNodePalette(
        containerLight = Color(0xFFF5F1EB),
        containerDark = Color(0xFF2B2722),
        accent = Color(0xFF7C6B59),
        badgeBg = Color(0xFF6B5B4A),
        badgeText = Color(0xFFFBF5E6)
    )
}
