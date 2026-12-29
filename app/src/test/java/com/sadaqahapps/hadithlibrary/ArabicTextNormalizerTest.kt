package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicTextNormalizerTest {
    @Test
    fun stripDiacritics_removesTashkeelWhilePreservingLetters() {
        val vocalized = "مَنْ دَلَّ عَلَى خَيْرٍ فَلَهُ مِثْلُ أَجْرِ فَاعِلِهِ"
        val stripped = ArabicTextNormalizer.stripDiacritics(vocalized)
        assertEquals("من دل على خير فله مثل أجر فاعله", stripped)
    }

    @Test
    fun normalizeForSearch_normalizesAlefFormsAndTaMarbuta() {
        val input = "إِنَّمَا الأَعْمَالُ بِالنِّيَّةِ"
        val normalized = ArabicTextNormalizer.normalizeForSearch(input)
        assertEquals("انما الاعمال بالنيه", normalized)
    }

    @Test
    fun buildSafeFtsMatchQuery_stripsSpecialCharactersAndCreatesPrefixTokens() {
        val fts = ArabicTextNormalizer.buildSafeFtsMatchQuery("Bukhari 1:2 (Abu 'Ubaydah)")
        assertTrue(fts.contains("Bukhari*"))
        assertTrue(fts.contains("Abu*"))
        assertTrue(fts.contains("Ubaydah*"))
        assertFalse(fts.contains(":"))
        assertFalse(fts.contains("'"))
        assertFalse(fts.contains("("))
    }
}
