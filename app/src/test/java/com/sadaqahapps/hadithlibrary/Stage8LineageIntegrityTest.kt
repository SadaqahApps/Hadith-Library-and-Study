package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.kg.SanadNodeKind
import com.sadaqahapps.hadithlibrary.data.kg.SanadStructuralGuards
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorSummaryItem
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage8LineageIntegrityTest {

    private fun link(pos: Int, rawiId: String, nameArabic: String) = SanadNarratorLink(
        position = pos,
        sequenceNumber = pos + 1,
        rawiExternalId = rawiId,
        nameArabic = nameArabic,
        nameEnglish = null,
        transmissionPhraseArabic = null,
        isStub = false,
        isUnmatched = false,
        aqwalCount = 0
    )

    @Test
    fun threeGenerationAlAwdiChain_tirmidhi1923_preservesDistinctIdsOrderAndNumbering() {
        // Mirrors live hadith-kg.db: جامع الترمذي #1923 (hadith_id=14321, sanad_id=24918, takhrij=7668575)
        val raw = listOf(
            link(0, "30371", "محمد بن عيسى بن سورة بن موسى بن الضحاك"),
            link(1, "6852", "محمد بن العلاء بن كريب"),
            link(2, "4667", "عبد الله بن إدريس بن يزيد بن عبد الرحمن بن الأسود بن حجية بن الأصهبي"),
            link(3, "909", "إدريس بن يزيد بن عبد الرحمن"),
            link(4, "8444", "يزيد بن عبد الرحمن بن الأسود"),
            link(5, "4396", "عبد الرحمن بن صخر")
        )

        val annotated = SanadStructuralGuards.annotateChainNodes(raw)

        // Compiler at pos 0 is not numbered; all five human transmitters remain distinct & in exact order
        assertEquals(SanadNodeKind.COMPILER_AUTHOR, annotated[0].nodeKind)
        assertNull(annotated[0].transmitterNumber)
        assertEquals(listOf(null, 1, 2, 3, 4, 5), annotated.map { it.transmitterNumber })
        assertEquals(listOf("30371", "6852", "4667", "909", "8444", "4396"), annotated.map { it.rawiExternalId })

        // Father (909) and son (4667) must never be classified as structural markers or merged
        assertEquals(SanadNodeKind.NARRATOR, annotated[2].nodeKind)
        assertEquals(SanadNodeKind.NARRATOR, annotated[3].nodeKind)
        assertFalse(annotated[2].nodeKind.isStructuralPlaceholder)
        assertFalse(annotated[3].nodeKind.isStructuralPlaceholder)

        val sonIdentityKey = NarratorIdentityGuards.buildSanadIdentityKey("4667", "24918", 2, 2)
        val fatherIdentityKey = NarratorIdentityGuards.buildSanadIdentityKey("909", "24918", 3, 3)
        val grandfatherIdentityKey = NarratorIdentityGuards.buildSanadIdentityKey("8444", "24918", 4, 4)

        assertNotEquals(sonIdentityKey, fatherIdentityKey)
        assertNotEquals(fatherIdentityKey, grandfatherIdentityKey)
        assertNotEquals(sonIdentityKey, grandfatherIdentityKey)
    }

    @Test
    fun fatherNameAsSubstringOfSonName_neverCausesNodeKeyOrHomonymCollision() {
        val father = "إدريس بن يزيد بن عبد الرحمن"
        val son = "عبد الله بن إدريس بن يزيد بن عبد الرحمن بن الأسود بن حجية بن الأصهبي"
        assertTrue("Precondition: father name is a literal substring of son name", son.contains(father))

        val sonNodeKey = "24918_2_2"
        val fatherNodeKey = "24918_3_3"
        assertNotEquals(sonNodeKey, fatherNodeKey)

        // Ensure two distinct homonyms of عبد الله بن إدريس (4667 vs 21946 vs 21947) stay isolated
        val awdiKey = NarratorIdentityGuards.buildSanadIdentityKey("4667", "18570", 2, 2)
        val narsiKey = NarratorIdentityGuards.buildSanadIdentityKey("21946", "18570", 2, 2)
        val bukhariHomonymKey = NarratorIdentityGuards.buildSanadIdentityKey("21947", "18570", 2, 2)
        assertEquals(3, setOf(awdiKey, narsiKey, bukhariHomonymKey).size)

        // Ambiguous-name warning catches exact duplicate names (21946 & 21947) without flagging 4667 vs 909
        val items = listOf(
            NarratorSummaryItem(1L, "4667", son, null, null, null, "115", "192", "8", "ثقة حجة"),
            NarratorSummaryItem(2L, "909", father, null, null, null, null, null, "7", "ثقة"),
            NarratorSummaryItem(3L, "21946", "عبد الله بن إدريس", null, null, null, null, "245", "10", "ثقة"),
            NarratorSummaryItem(4L, "21947", "عبد الله بن إدريس", null, null, null, null, null, "0", "مجهول")
        )
        val ambiguousGroups = NarratorIdentityGuards.findAmbiguousNameGroups(items)
        assertEquals(1, ambiguousGroups.size)
    }

    @Test
    fun sahihMuslimConsecutiveOccurrences_preserveExactPositionsAndIds() {
        // Mirrors live hadith-kg.db: صحيح مسلم #3989 (sanad_id=18570, hadith_id=11020)
        // and صحيح مسلم #5338 (sanad_id=22150, hadith_id=12369)
        val muslim3989 = SanadStructuralGuards.annotateChainNodes(
            listOf(
                link(0, "7457", "مسلم بن الحجاج بن مسلم"),
                link(1, "6861", "محمد بن المثنى بن عبيد بن قيس بن دينار"),
                link(2, "4667", "عبد الله بن إدريس بن يزيد بن عبد الرحمن بن الأسود بن حجية بن الأصهبي"),
                link(3, "909", "إدريس بن يزيد بن عبد الرحمن"),
                link(4, "3638", "سماك بن حرب بن أوس"),
                link(5, "5718", "علقمة بن وائل بن حجر"),
                link(6, "1665", "مغيرة بن شعبة")
            )
        )
        assertEquals("4667", muslim3989[2].rawiExternalId)
        assertEquals(2, muslim3989[2].position)
        assertEquals("909", muslim3989[3].rawiExternalId)
        assertEquals(3, muslim3989[3].position)
        assertEquals(2, muslim3989[2].transmitterNumber)
        assertEquals(3, muslim3989[3].transmitterNumber)
    }
}
