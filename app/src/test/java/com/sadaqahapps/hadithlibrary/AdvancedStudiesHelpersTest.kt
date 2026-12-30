package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.kg.ArabicOrdinals
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.SanadPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AdvancedStudiesHelpersTest {

    @Test
    fun englishOrdinals_handleStandardAndTeenCases() {
        assertEquals("1st Narrator", ArabicOrdinals.englishLabel(1))
        assertEquals("2nd Narrator", ArabicOrdinals.englishLabel(2))
        assertEquals("3rd Narrator", ArabicOrdinals.englishLabel(3))
        assertEquals("4th Narrator", ArabicOrdinals.englishLabel(4))
        assertEquals("11th Narrator", ArabicOrdinals.englishLabel(11))
        assertEquals("12th Narrator", ArabicOrdinals.englishLabel(12))
        assertEquals("13th Narrator", ArabicOrdinals.englishLabel(13))
        assertEquals("21st Narrator", ArabicOrdinals.englishLabel(21))
        assertEquals("22nd Narrator", ArabicOrdinals.englishLabel(22))
        assertEquals("23rd Narrator", ArabicOrdinals.englishLabel(23))
    }

    @Test
    fun arabicOrdinals_handleChainPositions() {
        assertEquals("الراوي الأول", ArabicOrdinals.arabicLabel(1))
        assertEquals("الراوي الثاني", ArabicOrdinals.arabicLabel(2))
        assertEquals("الراوي الثالث", ArabicOrdinals.arabicLabel(3))
        assertEquals("الراوي الرابع", ArabicOrdinals.arabicLabel(4))
        assertEquals("الراوي العاشر", ArabicOrdinals.arabicLabel(10))
        assertEquals("الراوي رقم 25", ArabicOrdinals.arabicLabel(25))
    }

    @Test
    fun sanadPalette_keepsConsistentIdentityWithinChain() {
        val map = mutableMapOf<String, Int>()
        val first = SanadPalette.paletteForIdentity("rawi_101", 0, map)
        val second = SanadPalette.paletteForIdentity("rawi_202", 1, map)
        val repeatedFirst = SanadPalette.paletteForIdentity("rawi_101", 5, map)

        assertEquals(first, repeatedFirst)
        assertNotEquals(first, second)
    }
}
