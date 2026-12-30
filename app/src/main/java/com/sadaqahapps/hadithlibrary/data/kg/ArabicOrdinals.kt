package com.sadaqahapps.hadithlibrary.data.kg

/**
 * Generates bilingual sequence labels for a narrator's position inside a specific Sanad chain.
 * NOTE: Position numbering strictly denotes transmission order in that chain,
 * NOT historical generation (tabaqah) or reliability.
 */
object ArabicOrdinals {

    private val arabicMasculineOrdinals = listOf(
        "",
        "الأول",
        "الثاني",
        "الثالث",
        "الرابع",
        "الخامس",
        "السادس",
        "السابع",
        "الثامن",
        "التاسع",
        "العاشر",
        "الحادي عشر",
        "الثاني عشر",
        "الثالث عشر",
        "الرابع عشر",
        "الخامس عشر",
        "السادس عشر",
        "السابع عشر",
        "الثامن عشر",
        "التاسع عشر",
        "العشرون"
    )

    fun englishLabel(positionOneBased: Int): String {
        val n = positionOneBased.coerceAtLeast(1)
        val mod100 = n % 100
        val suffix = if (mod100 in 11..13) {
            "th"
        } else {
            when (n % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
        }
        return "$n$suffix Narrator"
    }

    fun arabicLabel(positionOneBased: Int): String {
        val n = positionOneBased.coerceAtLeast(1)
        return if (n < arabicMasculineOrdinals.size) {
            "الراوي ${arabicMasculineOrdinals[n]}"
        } else {
            "الراوي رقم $n"
        }
    }
}
