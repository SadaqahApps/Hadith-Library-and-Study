package com.sadaqahapps.hadithlibrary.data.search

import java.text.Normalizer
import java.util.Locale

data class CollectionMappingEntry(
    val bookId: String,
    val arabicName: String,
    val englishName: String,
    val frenchName: String,
    val aliases: List<String>
)

data class ParsedCitationQuery(
    val matchedCollection: CollectionMappingEntry? = null,
    val bookNumber: String? = null,
    val volumeNumber: String? = null,
    val hadithNumber: String? = null,
    val explicitInBookRef: String? = null,
    val explicitUscMsaRef: String? = null
) {
    val isCitationLike: Boolean
        get() = matchedCollection != null && hadithNumber != null ||
            explicitUscMsaRef != null ||
            explicitInBookRef != null
}

data class MultilingualQueryPlan(
    val rawQuery: String,
    val normalizedLatin: String,
    val normalizedArabic: String,
    val ftsArabicGroups: List<List<String>>,
    val arabicKeywords: List<String>,
    val arabicNarratorNames: List<String>,
    val latinVariants: List<String>,
    val matchedCollections: List<CollectionMappingEntry>,
    val parsedCitation: ParsedCitationQuery?,
    val numericIds: List<String>
)

/**
 * Multilingual search & citation resolution helper supporting English, French,
 * transliteration, Arabic (diacritic-normalized), numeric IDs, and hadith citations.
 *
 * Displayed Arabic hadiths, narrator names, evaluations, and isnads are NEVER rewritten
 * or translated by this helper; expansions are used solely to locate original records.
 */
object MultilingualHadithQueryEngine {

    val COLLECTION_ENTRIES: List<CollectionMappingEntry> = listOf(
        CollectionMappingEntry(
            bookId = "1",
            arabicName = "صحيح البخاري",
            englishName = "Sahih al-Bukhari",
            frenchName = "Sahih al-Boukhari",
            aliases = listOf(
                "bukhari", "al bukhari", "sahih al bukhari", "sahih bukhari",
                "boukhari", "al boukhari", "sahih boukhari", "sahih al boukhari",
                "البخاري", "صحيح البخاري"
            )
        ),
        CollectionMappingEntry(
            bookId = "2",
            arabicName = "صحيح مسلم",
            englishName = "Sahih Muslim",
            frenchName = "Sahih Mouslim",
            aliases = listOf(
                "muslim", "sahih muslim", "mouslim", "sahih mouslim",
                "مسلم", "صحيح مسلم"
            )
        ),
        CollectionMappingEntry(
            bookId = "3",
            arabicName = "سنن الترمذي",
            englishName = "Jami' at-Tirmidhi",
            frenchName = "Jami' at-Tirmidhi",
            aliases = listOf(
                "tirmidhi", "at tirmidhi", "tirmizi", "termidhi", "jami at tirmidhi", "sunan tirmidhi",
                "الترمذي", "سنن الترمذي", "جامع الترمذي"
            )
        ),
        CollectionMappingEntry(
            bookId = "4",
            arabicName = "سنن أبي داود",
            englishName = "Sunan Abi Dawud",
            frenchName = "Sounan Abi Daoud",
            aliases = listOf(
                "abu dawud", "abi dawud", "abi dawood", "abu dawood", "sunan abi dawud",
                "abou daoud", "abi daoud", "sunan abu dawud",
                "ابو داود", "أبو داود", "سنن أبي داود"
            )
        ),
        CollectionMappingEntry(
            bookId = "5",
            arabicName = "سنن النسائي",
            englishName = "Sunan an-Nasa'i",
            frenchName = "Sounan an-Nasa'i",
            aliases = listOf(
                "nasai", "nasa'i", "an nasai", "sunan nasai", "sunan an nasai",
                "النسائي", "سنن النسائي", "المجتبى"
            )
        ),
        CollectionMappingEntry(
            bookId = "6",
            arabicName = "سنن ابن ماجه",
            englishName = "Sunan Ibn Majah",
            frenchName = "Sounan Ibn Madja",
            aliases = listOf(
                "ibn majah", "ibn maja", "ibn madja", "sunan ibn majah",
                "ابن ماجه", "ابن ماجة", "سنن ابن ماجه"
            )
        ),
        CollectionMappingEntry(
            bookId = "7",
            arabicName = "سنن الدارمي",
            englishName = "Sunan ad-Darimi",
            frenchName = "Sounan ad-Darimi",
            aliases = listOf("darimi", "ad darimi", "sunan darimi", "الدارمي", "سنن الدارمي")
        ),
        CollectionMappingEntry(
            bookId = "8",
            arabicName = "موطأ مالك",
            englishName = "Muwatta Malik",
            frenchName = "Mouwatta Malik",
            aliases = listOf(
                "muwatta", "muwatta malik", "al muwatta", "mouwatta", "malik muwatta",
                "الموطأ", "موطأ مالك"
            )
        ),
        CollectionMappingEntry(
            bookId = "9",
            arabicName = "مسند أحمد",
            englishName = "Musnad Ahmad",
            frenchName = "Mousnad Ahmad",
            aliases = listOf(
                "musnad ahmad", "ahmad", "imam ahmad", "mousnad ahmad", "ahmad ibn hanbal",
                "أحمد", "مسند أحمد"
            )
        ),
        CollectionMappingEntry(
            bookId = "10",
            arabicName = "صحيح ابن خزيمة",
            englishName = "Sahih Ibn Khuzaymah",
            frenchName = "Sahih Ibn Khouzayma",
            aliases = listOf("ibn khuzaymah", "ibn khuzaima", "khouzayma", "ابن خزيمة")
        ),
        CollectionMappingEntry(
            bookId = "11",
            arabicName = "صحيح ابن حبان",
            englishName = "Sahih Ibn Hibban",
            frenchName = "Sahih Ibn Hibban",
            aliases = listOf("ibn hibban", "hibban", "ابن حبان")
        ),
        CollectionMappingEntry(
            bookId = "12",
            arabicName = "المستدرك على الصحيحين",
            englishName = "Al-Mustadrak (al-Hakim)",
            frenchName = "Al-Moustadrak",
            aliases = listOf("mustadrak", "moustadrak", "hakim", "al hakim", "المستدرك", "الحاكم")
        ),
        CollectionMappingEntry(
            bookId = "17",
            arabicName = "السنن الكبرى للنسائي",
            englishName = "As-Sunan al-Kubra (an-Nasa'i)",
            frenchName = "As-Sounan al-Koubra",
            aliases = listOf("sunan al kubra", "kubra nasai", "السنن الكبرى للنسائي")
        ),
        CollectionMappingEntry(
            bookId = "22",
            arabicName = "السنن الكبرى للبيهقي",
            englishName = "As-Sunan al-Kubra (al-Bayhaqi)",
            frenchName = "As-Sounan al-Koubra (al-Bayhaqi)",
            aliases = listOf("bayhaqi", "baihaqi", "البيهقي")
        ),
        CollectionMappingEntry(
            bookId = "274",
            arabicName = "الطبقات الكبرى لابن سعد",
            englishName = "Al-Tabaqat al-Kubra (Ibn Sa'd)",
            frenchName = "Al-Tabaqat al-Koubra",
            aliases = listOf("tabaqat", "ibn sad", "ibn sa'd", "الطبقات الكبرى", "ابن سعد")
        )
    )

    private val COLLECTIONS_BY_BOOK_ID: Map<String, CollectionMappingEntry> =
        COLLECTION_ENTRIES.associateBy { it.bookId }

    private val CONCEPT_TERMS: Map<String, List<String>> = linkedMapOf(
        "ramadan" to listOf("رمضان", "صيام", "صوم"),
        "ramadhan" to listOf("رمضان", "صيام", "صوم"),
        "fasting" to listOf("صيام", "صوم", "رمضان"),
        "fast" to listOf("صوم", "صيام"),
        "jeune" to listOf("صيام", "صوم", "رمضان"),
        "sawm" to listOf("صوم", "صيام"),
        "siyam" to listOf("صيام", "صوم"),
        "prayer" to listOf("صلاة", "الصلاة"),
        "pray" to listOf("صلاة", "صلى"),
        "salat" to listOf("صلاة", "الصلاة"),
        "salah" to listOf("صلاة", "الصلاة"),
        "priere" to listOf("صلاة", "الصلاة"),
        "charity" to listOf("صدقة", "زكاة"),
        "zakat" to listOf("زكاة", "الزكاة"),
        "zakah" to listOf("زكاة", "الزكاة"),
        "aumone" to listOf("صدقة", "زكاة"),
        "pilgrimage" to listOf("حج", "الحج", "عمرة"),
        "pelerinage" to listOf("حج", "الحج", "عمرة"),
        "hajj" to listOf("حج", "الحج"),
        "umrah" to listOf("عمرة"),
        "intention" to listOf("نيات", "نية", "الاعمال", "بالنيات"),
        "intentions" to listOf("نيات", "بالنيات", "الاعمال"),
        "niyyah" to listOf("نية", "نيات"),
        "actions" to listOf("الاعمال", "اعمال"),
        "deeds" to listOf("الاعمال", "اعمال"),
        "actes" to listOf("الاعمال", "اعمال"),
        "ablution" to listOf("وضوء", "طهارة"),
        "wudu" to listOf("وضوء"),
        "woudou" to listOf("وضوء"),
        "faith" to listOf("ايمان", "الايمان"),
        "iman" to listOf("ايمان", "الايمان"),
        "foi" to listOf("ايمان", "الايمان"),
        "islam" to listOf("اسلام", "الاسلام"),
        "quran" to listOf("قران", "القران", "كتاب"),
        "coran" to listOf("قران", "القران"),
        "paradise" to listOf("جنة", "الجنة"),
        "jannah" to listOf("جنة", "الجنة"),
        "paradis" to listOf("جنة", "الجنة"),
        "hell" to listOf("نار", "جهنم"),
        "hellfire" to listOf("نار", "جهنم"),
        "enfer" to listOf("نار", "جهنم"),
        "mercy" to listOf("رحمة", "رحيم"),
        "misericorde" to listOf("رحمة"),
        "patience" to listOf("صبر", "الصبر"),
        "sabr" to listOf("صبر"),
        "knowledge" to listOf("علم", "العلم"),
        "science" to listOf("علم", "العلم"),
        "ilm" to listOf("علم"),
        "mosque" to listOf("مسجد", "المسجد"),
        "mosquee" to listOf("مسجد", "المسجد"),
        "masjid" to listOf("مسجد"),
        "friday" to listOf("جمعة", "الجمعة"),
        "vendredi" to listOf("جمعة", "الجمعة"),
        "jumuah" to listOf("جمعة"),
        "marriage" to listOf("نكاح", "زواج"),
        "mariage" to listOf("نكاح", "زواج"),
        "nikah" to listOf("نكاح"),
        "parents" to listOf("والدين", "الوالدين"),
        "mother" to listOf("ام", "امه"),
        "mere" to listOf("ام"),
        "neighbor" to listOf("جار", "جاره"),
        "voisin" to listOf("جار"),
        "sincerity" to listOf("اخلاص", "نيات"),
        "dua" to listOf("دعاء"),
        "supplication" to listOf("دعاء"),
        "invocation" to listOf("دعاء"),
        "repentance" to listOf("توبة", "استغفار"),
        "repentir" to listOf("توبة"),
        "trustworthy" to listOf("ثقة"),
        "reliable" to listOf("ثقة"),
        "fiable" to listOf("ثقة"),
        "weak" to listOf("ضعيف"),
        "faible" to listOf("ضعيف"),
        "authentic" to listOf("صحيح"),
        "authentique" to listOf("صحيح")
    )

    private val NARRATOR_PHRASES: Map<String, List<String>> = linkedMapOf(
        "abu hurairah" to listOf("أبو هريرة", "أبي هريرة", "ابو هريرة", "ابي هريرة"),
        "abu hurayrah" to listOf("أبو هريرة", "أبي هريرة", "ابو هريرة", "ابي هريرة"),
        "abu huraira" to listOf("أبو هريرة", "أبي هريرة", "ابو هريرة", "ابي هريرة"),
        "abou hourayra" to listOf("أبو هريرة", "أبي هريرة", "ابو هريرة", "ابي هريرة"),
        "abou horaira" to listOf("أبو هريرة", "أبي هريرة", "ابو هريرة", "ابي هريرة"),
        "abu bakr" to listOf("أبو بكر", "أبي بكر", "ابو بكر"),
        "abou bakr" to listOf("أبو بكر", "أبي بكر", "ابو بكر"),
        "ibn abbas" to listOf("ابن عباس", "عبد الله بن عباس"),
        "ibn umar" to listOf("ابن عمر", "عبد الله بن عمر"),
        "ibn omar" to listOf("ابن عمر", "عبد الله بن عمر"),
        "ibn masud" to listOf("ابن مسعود", "عبد الله بن مسعود"),
        "ibn masoud" to listOf("ابن مسعود", "عبد الله بن مسعود"),
        "ibn shihab" to listOf("ابن شهاب", "الزهري"),
        "ibn sirin" to listOf("ابن سيرين", "محمد بن سيرين"),
        "abu said" to listOf("أبو سعيد", "أبو سعيد الخدري", "أبي سعيد"),
        "abu musa" to listOf("أبو موسى", "أبو موسى الأشعري"),
        "umm salamah" to listOf("أم سلمة"),
        "omm salama" to listOf("أم سلمة"),
        "hasan al basri" to listOf("الحسن البصري", "الحسن"),
        "anas ibn malik" to listOf("أنس بن مالك", "أنس"),
        "jabir ibn abdullah" to listOf("جابر بن عبد الله", "جابر"),
        "umar ibn al khattab" to listOf("عمر بن الخطاب", "عمر"),
        "omar ibn al khattab" to listOf("عمر بن الخطاب", "عمر"),
        "abdullah ibn umar" to listOf("عبد الله بن عمر", "ابن عمر"),
        "aisha" to listOf("عائشة", "عائشه"),
        "aicha" to listOf("عائشة", "عائشه"),
        "aysha" to listOf("عائشة", "عائشه"),
        "ayesha" to listOf("عائشة", "عائشه"),
        "umar" to listOf("عمر", "عمر بن الخطاب"),
        "omar" to listOf("عمر", "عمر بن الخطاب"),
        "uthman" to listOf("عثمان", "عثمان بن عفان"),
        "othman" to listOf("عثمان", "عثمان بن عفان"),
        "ousmane" to listOf("عثمان", "عثمان بن عفان"),
        "ali" to listOf("علي", "علي بن أبي طالب"),
        "anas" to listOf("أنس", "أنس بن مالك"),
        "jabir" to listOf("جابر", "جابر بن عبد الله"),
        "djabir" to listOf("جابر", "جابر بن عبد الله"),
        "malik" to listOf("مالك", "مالك بن أنس"),
        "nafi" to listOf("نافع"),
        "nafi'" to listOf("نافع"),
        "zuhri" to listOf("الزهري", "ابن شهاب"),
        "shuba" to listOf("شعبة", "شعبة بن الحجاج"),
        "shu'bah" to listOf("شعبة"),
        "sufyan" to listOf("سفيان", "سفيان الثوري", "سفيان بن عيينة"),
        "hisham" to listOf("هشام", "هشام بن عروة"),
        "urwah" to listOf("عروة", "عروة بن الزبير"),
        "ourwa" to listOf("عروة", "عروة بن الزبير"),
        "ibrahim" to listOf("إبراهيم", "ابراهيم"),
        "abdullah" to listOf("عبد الله", "عبدالله"),
        "abdallah" to listOf("عبد الله", "عبدالله"),
        "muhammad" to listOf("محمد"),
        "mohamed" to listOf("محمد"),
        "mohammed" to listOf("محمد"),
        "khadija" to listOf("خديجة"),
        "khadijah" to listOf("خديجة"),
        "fatima" to listOf("فاطمة"),
        "fatimah" to listOf("فاطمة"),
        "bilal" to listOf("بلال"),
        "salman" to listOf("سلمان"),
        "hudhayfah" to listOf("حذيفة"),
        "muadh" to listOf("معاذ"),
        "yahya" to listOf("يحيى")
    )

    private val STOP_WORDS = setOf(
        "the", "and", "or", "of", "in", "on", "to", "for", "from", "by", "about", "with",
        "le", "la", "les", "de", "du", "des", "et", "ou", "en", "dans", "sur", "pour", "par",
        "hadith", "hadiths", "book", "vol", "volume", "chapter", "sahih", "sunan", "jami"
    )

    private val URL_REGEX = Regex("""https?://[^\s)\]>]+""", RegexOption.IGNORE_CASE)
    private val VOL_BOOK_HADITH_REGEX = Regex(
        """vol(?:ume)?\.?\s*(\d+)\s*[,; ]+\s*book\s*(\d+)\s*[,; ]+\s*(?:hadith|no\.?|number)?\s*(\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val IN_BOOK_REGEX = Regex(
        """book\s*(\d+)\s*[,; ]+\s*(?:hadith|no\.?|number)\s*(\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val NUMBER_TOKEN_REGEX = Regex("""\b\d+\b""")

    fun foldLatinDiacritics(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace('ʿ', '\'')
            .replace('ʾ', '\'')
            .replace('’', '\'')
            .replace('-', ' ')
            .lowercase(Locale.ROOT)
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun englishNameForCollection(arabicName: String?, bookId: String? = null): String? {
        val cleanId = bookId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanId != null) {
            COLLECTIONS_BY_BOOK_ID[cleanId]?.let { return it.englishName }
        }
        val ar = arabicName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normAr = ArabicTextNormalizer.normalizeForSearch(ar)
        COLLECTION_ENTRIES.firstOrNull { entry ->
            val eNorm = ArabicTextNormalizer.normalizeForSearch(entry.arabicName)
            normAr == eNorm || normAr.contains(eNorm) || entry.aliases.any {
                ArabicTextNormalizer.normalizeForSearch(it) == normAr
            }
        }?.let { return it.englishName }
        return null
    }

    fun collectionEntryFor(arabicOrEnglish: String?, bookId: String? = null): CollectionMappingEntry? {
        bookId?.trim()?.takeIf { it.isNotEmpty() }?.let { id ->
            COLLECTIONS_BY_BOOK_ID[id]?.let { return it }
        }
        val raw = arabicOrEnglish?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normAr = ArabicTextNormalizer.normalizeForSearch(raw)
        val normLatin = foldLatinDiacritics(raw)
        return COLLECTION_ENTRIES.firstOrNull { entry ->
            val eAr = ArabicTextNormalizer.normalizeForSearch(entry.arabicName)
            normAr == eAr ||
                normAr.contains(eAr) ||
                normLatin == foldLatinDiacritics(entry.englishName) ||
                normLatin == foldLatinDiacritics(entry.frenchName) ||
                entry.aliases.any { foldLatinDiacritics(it) == normLatin }
        }
    }

    fun buildPrimaryReferenceLabel(
        collectionArabic: String?,
        collectionEnglish: String?,
        hadithNumber: String?,
        bookId: String? = null
    ): String? {
        val en = collectionEnglish?.takeIf { it.isNotBlank() }
            ?: englishNameForCollection(collectionArabic, bookId)
        val ar = collectionArabic?.takeIf { it.isNotBlank() }
        val num = hadithNumber?.trim()?.takeIf { it.isNotEmpty() }
        val namePart = when {
            en != null && ar != null && !en.equals(ar, ignoreCase = true) -> "$en ($ar)"
            en != null -> en
            ar != null -> ar
            else -> null
        } ?: return num?.let { "Hadith $it" }
        return if (num != null) "$namePart $num" else namePart
    }

    /**
     * Extracts an explicit http/https URL (prioritizing sunnah.com) ONLY if present in source data.
     * Never invents or constructs external URLs.
     */
    fun extractVerifiedUrl(vararg candidates: String?): String? {
        val urls = candidates
            .filterNotNull()
            .flatMap { URL_REGEX.findAll(it).map { m -> m.value.trimEnd('.', ',', ';') }.toList() }
        return urls.firstOrNull { it.contains("sunnah.com", ignoreCase = true) } ?: urls.firstOrNull()
    }

    fun parseCitationQuery(query: String): ParsedCitationQuery? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        val folded = foldLatinDiacritics(trimmed)
        val normAr = ArabicTextNormalizer.normalizeForSearch(trimmed)

        val matchedCollection = COLLECTION_ENTRIES
            .sortedByDescending { entry -> entry.aliases.maxOf { it.length } }
            .firstOrNull { entry ->
                entry.aliases.any { alias ->
                    val foldedAlias = foldLatinDiacritics(alias)
                    val arAlias = ArabicTextNormalizer.normalizeForSearch(alias)
                    (foldedAlias.isNotEmpty() && containsWholeAlias(folded, foldedAlias)) ||
                        (arAlias.isNotEmpty() && normAr.contains(arAlias))
                }
            }

        val uscMatch = VOL_BOOK_HADITH_REGEX.find(folded)
        val inBookMatch = if (uscMatch == null) IN_BOOK_REGEX.find(folded) else null

        val vol = uscMatch?.groupValues?.getOrNull(1)
        val book = uscMatch?.groupValues?.getOrNull(2) ?: inBookMatch?.groupValues?.getOrNull(1)
        val hadithFromStructured = uscMatch?.groupValues?.getOrNull(3) ?: inBookMatch?.groupValues?.getOrNull(2)
        val trailingNum = hadithFromStructured
            ?: NUMBER_TOKEN_REGEX.findAll(folded).lastOrNull()?.value

        if (matchedCollection == null && uscMatch == null && inBookMatch == null) {
            return null
        }

        val explicitUsc = if (uscMatch != null) "Vol. $vol, Book $book, Hadith $hadithFromStructured" else null
        val explicitInBook = if (inBookMatch != null) "Book $book, Hadith $hadithFromStructured" else null

        return ParsedCitationQuery(
            matchedCollection = matchedCollection,
            bookNumber = book,
            volumeNumber = vol,
            hadithNumber = trailingNum,
            explicitInBookRef = explicitInBook,
            explicitUscMsaRef = explicitUsc
        )
    }

    private fun containsWholeAlias(haystack: String, needle: String): Boolean {
        if (haystack == needle) return true
        val regex = Regex("""(^|\s)${Regex.escape(needle)}(\s|$)""")
        return regex.containsMatchIn(haystack)
    }

    fun analyzeQuery(rawQuery: String): MultilingualQueryPlan {
        val trimmed = rawQuery.trim()
        val folded = foldLatinDiacritics(trimmed)
        val normAr = ArabicTextNormalizer.normalizeForSearch(trimmed)
        val citation = parseCitationQuery(trimmed)

        val matchedCollections = COLLECTION_ENTRIES.filter { entry ->
            entry.aliases.any { alias ->
                val f = foldLatinDiacritics(alias)
                val a = ArabicTextNormalizer.normalizeForSearch(alias)
                (f.isNotEmpty() && containsWholeAlias(folded, f)) || (a.isNotEmpty() && normAr.contains(a))
            }
        }

        val narratorMatches = linkedSetOf<String>()
        val conceptMatches = linkedSetOf<String>()
        val ftsGroups = mutableListOf<List<String>>()
        val latinVariants = linkedSetOf<String>()

        if (folded.isNotEmpty()) latinVariants.add(folded)
        if (trimmed.isNotEmpty()) latinVariants.add(trimmed)

        // Check multi-word narrator phrases first
        var remainingLatin = folded
        NARRATOR_PHRASES.entries
            .sortedByDescending { it.key.length }
            .forEach { (phrase, arTerms) ->
                if (containsWholeAlias(remainingLatin, phrase)) {
                    narratorMatches.addAll(arTerms)
                    ftsGroups.add(arTerms.map { HadithKgFtsTokenHelper.normalizeSingle(it) }.filter { it.isNotEmpty() })
                    remainingLatin = remainingLatin.replace(phrase, " ").replace(Regex("""\s+"""), " ").trim()
                }
            }

        // Cross-link EN/FR spelling variants (e.g. Aïcha <-> Aisha, Boukhari <-> Bukhari)
        val crossVariants = mapOf(
            "aicha" to listOf("aisha", "aysha", "a'isha"),
            "aisha" to listOf("aicha", "aysha", "a'isha"),
            "hourayra" to listOf("hurairah", "hurayrah", "huraira"),
            "hurairah" to listOf("hourayra", "hurayrah"),
            "boukhari" to listOf("bukhari"),
            "bukhari" to listOf("boukhari"),
            "mouslim" to listOf("muslim"),
            "muslim" to listOf("mouslim"),
            "daoud" to listOf("dawud", "dawood"),
            "dawud" to listOf("daoud", "dawood"),
            "omar" to listOf("umar"),
            "umar" to listOf("omar"),
            "othman" to listOf("uthman", "ousmane"),
            "uthman" to listOf("othman", "ousmane"),
            "jeune" to listOf("fasting", "fast", "ramadan"),
            "ramadan" to listOf("ramadhan", "fasting", "jeune")
        )
        for ((k, extra) in crossVariants) {
            if (containsWholeAlias(folded, k)) {
                latinVariants.addAll(extra)
                extra.forEach { v ->
                    latinVariants.add(folded.replace(k, v))
                }
            }
        }

        // Tokenize remaining Latin tokens for concepts/single-word narrators
        val latinTokens = remainingLatin
            .split(Regex("""[^a-z0-9']+"""))
            .map { it.trim('\'') }
            .filter { it.length >= 2 && it !in STOP_WORDS }

        for (tok in latinTokens) {
            CONCEPT_TERMS[tok]?.let { arList ->
                conceptMatches.addAll(arList)
                arList.forEach { concept ->
                    val toks = HadithKgFtsTokenHelper.normalizeTokens(concept)
                    if (toks.isNotEmpty()) ftsGroups.add(toks)
                }
            }
            NARRATOR_PHRASES[tok]?.let { arList ->
                narratorMatches.addAll(arList)
                arList.forEach { nm ->
                    val toks = HadithKgFtsTokenHelper.normalizeTokens(nm)
                    if (toks.isNotEmpty()) ftsGroups.add(toks)
                }
            }
        }

        // Add direct Arabic phrase if user typed Arabic
        if (normAr.any { it in '\u0600'..'\u06FF' } && normAr.length >= 2) {
            conceptMatches.add(normAr)
            ftsGroups.add(HadithKgFtsTokenHelper.normalizeTokens(trimmed))
        }

        // If user entered purely Latin words with no Arabic map, include literal Latin group for FTS5 English text
        if (ftsGroups.isEmpty() && folded.isNotEmpty() && citation == null) {
            val rawTokens = HadithKgFtsTokenHelper.normalizeTokens(folded).filter { !it.all { c -> c.isDigit() } }
            if (rawTokens.isNotEmpty()) ftsGroups.add(rawTokens)
        }

        val numericIds = NUMBER_TOKEN_REGEX.findAll(trimmed).map { it.value }.toList().distinct()

        return MultilingualQueryPlan(
            rawQuery = trimmed,
            normalizedLatin = folded,
            normalizedArabic = normAr,
            ftsArabicGroups = ftsGroups.distinct().filter { it.isNotEmpty() },
            arabicKeywords = (conceptMatches + narratorMatches).distinct(),
            arabicNarratorNames = narratorMatches.toList(),
            latinVariants = latinVariants.filter { it.isNotBlank() }.distinct(),
            matchedCollections = matchedCollections,
            parsedCitation = citation,
            numericIds = numericIds
        )
    }

    /**
     * Checks whether any searchable text fields match the multilingual query plan,
     * covering raw Arabic, normalized Arabic, folded Latin, English/French synonyms,
     * narrator transliterations, and citations.
     */
    fun matchesFields(
        plan: MultilingualQueryPlan,
        vararg fieldValues: String?
    ): Boolean {
        if (plan.rawQuery.isBlank()) return true
        val nonBlank = fieldValues.filterNotNull().filter { it.isNotBlank() }
        if (nonBlank.isEmpty()) return false

        val joinedRaw = nonBlank.joinToString(" ")
        val joinedLatin = foldLatinDiacritics(joinedRaw)
        val joinedArabicNorm = ArabicTextNormalizer.normalizeForSearch(joinedRaw)

        if (plan.latinVariants.any { v -> v.length >= 2 && joinedLatin.contains(v) }) return true
        if (plan.normalizedArabic.length >= 2 && joinedArabicNorm.contains(plan.normalizedArabic)) return true
        if (plan.arabicKeywords.any { ar ->
                val n = ArabicTextNormalizer.normalizeForSearch(ar)
                n.length >= 2 && joinedArabicNorm.contains(n)
            }
        ) return true

        val parsed = plan.parsedCitation
        if (parsed != null && parsed.matchedCollection != null) {
            val col = parsed.matchedCollection
            val colMatched = joinedArabicNorm.contains(ArabicTextNormalizer.normalizeForSearch(col.arabicName)) ||
                col.aliases.any { a -> joinedLatin.contains(foldLatinDiacritics(a)) }
            if (colMatched) {
                val targetNum = parsed.hadithNumber
                if (targetNum == null || joinedRaw.contains(targetNum)) {
                    return true
                }
            }
        }
        return false
    }
}

private object HadithKgFtsTokenHelper {
    fun normalizeSingle(text: String): String =
        normalizeTokens(text).joinToString(" ")

    fun normalizeTokens(text: String): List<String> {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val code = ch.code
            val mapped: Char? = when {
                code in 0x064B..0x065F || code == 0x0670 || code in 0x06D6..0x06ED -> null
                code == 0x0640 -> null
                ch == 'أ' || ch == 'إ' || ch == 'آ' || ch == 'ٱ' -> 'ا'
                ch == 'ى' -> 'ي'
                ch == 'ة' -> 'ه'
                ch in 'A'..'Z' -> ch + 32
                else -> ch
            }
            if (mapped != null) sb.append(mapped)
        }
        val tokens = mutableListOf<String>()
        val cur = StringBuilder()
        for (ch in sb) {
            if (ch.isLetterOrDigit()) cur.append(ch)
            else if (cur.isNotEmpty()) {
                tokens.add(cur.toString())
                cur.setLength(0)
            }
        }
        if (cur.isNotEmpty()) tokens.add(cur.toString())
        return tokens
    }
}
