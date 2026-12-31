package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.kg.SanadNodeKind
import com.sadaqahapps.hadithlibrary.data.kg.SanadStructuralGuards
import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage7IsnadIntegrityTest {

    private fun link(
        pos: Int,
        rawiId: String?,
        nameArabic: String,
        seq: Int = pos + 1
    ) = SanadNarratorLink(
        position = pos,
        sequenceNumber = seq,
        rawiExternalId = rawiId,
        nameArabic = nameArabic,
        nameEnglish = null,
        transmissionPhraseArabic = null,
        isStub = false,
        isUnmatched = false,
        aqwalCount = 0
    )

    @Test
    fun allFiveKnownPlaceholderIds_classifiedAsStructuralAndNotNumbered() {
        val raw = listOf(
            link(0, "6817", "محمد بن إسماعيل بن إبراهيم بن المغيرة بن بذدزبة"),
            link(1, "30001", "موضع تعليق"),
            link(2, "30000", "موضع انقطاع"),
            link(3, "30002", "موضع إرسال"),
            link(4, "1131", "اسم مبهم"),
            link(5, "9481", "غير معرف"),
            link(6, "8186", "وهيب بن خالد بن عجلان")
        )

        val annotated = SanadStructuralGuards.annotateChainNodes(raw)

        assertEquals(SanadNodeKind.COMPILER_AUTHOR, annotated[0].nodeKind)
        assertTrue(annotated[0].isCompilerAuthor)
        assertNull(annotated[0].transmitterNumber)

        assertEquals(SanadNodeKind.STRUCTURAL_SUSPENSION, annotated[1].nodeKind)
        assertEquals(SanadNodeKind.STRUCTURAL_DISCONNECTION, annotated[2].nodeKind)
        assertEquals(SanadNodeKind.STRUCTURAL_IRSAL, annotated[3].nodeKind)
        assertEquals(SanadNodeKind.UNNAMED_PLACEHOLDER, annotated[4].nodeKind)
        assertEquals(SanadNodeKind.UNDEFINED_PLACEHOLDER, annotated[5].nodeKind)

        for (i in 1..5) {
            assertTrue("Expected structural placeholder at index $i", annotated[i].nodeKind.isStructuralPlaceholder)
            assertFalse(annotated[i].isCompilerAuthor)
            assertNull("Structural marker at index $i must not receive a transmitter number", annotated[i].transmitterNumber)
            // Original rawi_id and Arabic text preserved verbatim
            assertEquals(raw[i].rawiExternalId, annotated[i].rawiExternalId)
            assertEquals(raw[i].nameArabic, annotated[i].nameArabic)
            assertEquals(raw[i].position, annotated[i].position)
        }

        assertEquals(SanadNodeKind.NARRATOR, annotated[6].nodeKind)
        assertEquals(1, annotated[6].transmitterNumber)
    }

    @Test
    fun realNarratorsWithSimilarSubstrings_neverMisclassifiedAsStructural() {
        val raw = listOf(
            link(0, "6817", "محمد بن إسماعيل البخاري"),
            link(1, "11769", "إبراهيم بن محمد المعلقي"),
            link(2, "27840", "محمد بن الفضل السقطي"),
            link(3, "34278", "يعيش بن الجهم الحديثي")
        )

        val annotated = SanadStructuralGuards.annotateChainNodes(raw)

        for (i in 1..3) {
            assertEquals(SanadNodeKind.NARRATOR, annotated[i].nodeKind)
            assertFalse(annotated[i].nodeKind.isStructuralPlaceholder)
            assertEquals(i, annotated[i].transmitterNumber)
        }
    }

    @Test
    fun exactDiacriticizedPlaceholderPhrase_classifiedEvenWithoutId() {
        assertEquals(
            SanadNodeKind.STRUCTURAL_SUSPENSION,
            SanadStructuralGuards.classifyNode(position = 1, rawiExternalId = null, nameArabic = "مَوْضِعُ تَعْلِيقٍ")
        )
        assertEquals(
            SanadNodeKind.STRUCTURAL_IRSAL,
            SanadStructuralGuards.classifyNode(position = 2, rawiExternalId = null, nameArabic = "موضع ارسال")
        )
    }

    @Test
    fun hadith1343TwoRoutes_remainStrictlySeparateAndPreserveOriginalOrder() {
        // Mirrors live hadith-kg.db rows: hadith_id=1343, takhrij=20914822
        val suspendedRaw = listOf(
            link(0, "6817", "محمد بن إسماعيل بن إبراهيم بن المغيرة بن بذدزبة"),
            link(1, "30001", "موضع تعليق"),
            link(2, "8186", "وهيب بن خالد بن عجلان"),
            link(3, "8055", "هشام بن عروة بن الزبير بن العوام بن خويلد بن أسد بن عبد العزى بن قصي بن كلاب"),
            link(4, "5594", "عروة بن الزبير بن العوام بن خويلد بن أسد بن عبد العزى بن قصي بن كلاب"),
            link(5, "4396", "عبد الرحمن بن صخر")
        )
        val connectedRaw = listOf(
            link(0, "6817", "محمد بن إسماعيل بن إبراهيم بن المغيرة بن بذدزبة"),
            link(1, "7721", "موسى بن إسماعيل"),
            link(2, "8186", "وهيب بن خالد بن عجلان"),
            link(3, "8055", "هشام بن عروة بن الزبير بن العوام بن خويلد بن أسد بن عبد العزى بن قصي بن كلاب"),
            link(4, "5594", "عروة بن الزبير بن العوام بن خويلد بن أسد بن عبد العزى بن قصي بن كلاب"),
            link(5, "2468", "حكيم بن حزام بن خويلد بن أسد بن عبد العزى بن قصي بن كلاب")
        )

        val suspendedAnnotated = SanadStructuralGuards.annotateChainNodes(suspendedRaw)
        val connectedAnnotated = SanadStructuralGuards.annotateChainNodes(connectedRaw)

        val route1660 = SanadChainDetail(
            databaseId = -1L,
            sanadExternalId = "1660",
            label = "ضعيف",
            recordedDirectionNote = null,
            maxRank = 12,
            narrators = suspendedAnnotated,
            chainGradeLabel = "ضعيف",
            chainAssessmentArabic = "إسناد ضعيف لأن به موضع تعليق ، وباقي رجاله ثقات",
            structuralNote = SanadStructuralGuards.buildStructuralNote(
                suspendedAnnotated,
                "إسناد ضعيف لأن به موضع تعليق ، وباقي رجاله ثقات"
            )
        )
        val route1661 = SanadChainDetail(
            databaseId = -1L,
            sanadExternalId = "1661",
            label = "صحيح",
            recordedDirectionNote = null,
            maxRank = 2,
            narrators = connectedAnnotated,
            chainGradeLabel = "صحيح",
            chainAssessmentArabic = "إسناده متصل ، رجاله ثقات ، رجاله رجال البخاري",
            structuralNote = SanadStructuralGuards.buildStructuralNote(
                connectedAnnotated,
                "إسناده متصل ، رجاله ثقات ، رجاله رجال البخاري"
            )
        )

        // Route 1660: compiler(pos 0) -> suspension marker(30001) -> 4 human transmitters numbered 1..4
        assertEquals(listOf(null, null, 1, 2, 3, 4), route1660.narrators.map { it.transmitterNumber })
        assertEquals(listOf("6817", "30001", "8186", "8055", "5594", "4396"), route1660.narrators.map { it.rawiExternalId })

        // Route 1661: compiler(pos 0) -> 5 human transmitters numbered 1..5
        assertEquals(listOf(null, 1, 2, 3, 4, 5), route1661.narrators.map { it.transmitterNumber })
        assertEquals(listOf("6817", "7721", "8186", "8055", "5594", "2468"), route1661.narrators.map { it.rawiExternalId })

        // Structural badges & concise chip labels remain cleanly distinct
        val (badge1, warn1) = SanadStructuralGuards.structuralClassificationBadge(route1660)
        val (badge2, warn2) = SanadStructuralGuards.structuralClassificationBadge(route1661)
        assertTrue(warn1)
        assertTrue(badge1.contains("معلّق"))
        assertFalse(warn2)
        assertTrue(badge2.contains("متصل"))

        assertEquals("Route 1 · ضعيف ⚠", SanadStructuralGuards.formatChainChipLabel(0, route1660))
        assertEquals("Route 2 · صحيح", SanadStructuralGuards.formatChainChipLabel(1, route1661))
        assertTrue(route1660.chainAssessmentArabic != route1661.chainAssessmentArabic)
    }

    @Test
    fun distinctHomonyms_neverMergedByIdentityKey() {
        val hishamGrandfather = NarratorIdentityGuards.buildSanadIdentityKey("8055", "1661", 3, 3)
        val hishamGrandson = NarratorIdentityGuards.buildSanadIdentityKey("52734", "1661", 3, 3)
        assertTrue(hishamGrandfather != hishamGrandson)

        val abuHurayra = NarratorIdentityGuards.buildSanadIdentityKey("4396", "1660", 5, 5)
        val otherAbdAlRahman = NarratorIdentityGuards.buildSanadIdentityKey("4397", "1660", 5, 5)
        assertTrue(abuHurayra != otherAbdAlRahman)
    }
}
