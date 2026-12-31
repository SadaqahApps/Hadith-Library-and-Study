#!/usr/bin/env python3
"""
Builds the reproducible Stage 6 audit bundle under rijal_evaluation/stage6_wellcome_pilot/
and an identical, compact Android asset JSON (app/src/main/assets/rijal/wellcome_pdm_pilot_v1.json)
for idempotent seeding of staged (NON-VERIFIED) Wellcome Collection PDM 1.0 records into
RijalDatabase v3 without modifying schema, triggers, or hadith-kg.db.

Every Arabic text excerpt below was transcribed via visual inspection of the high-resolution
Wellcome Collection IIIF page JPGs stored in rijal_evaluation/wellcome_pdm_audit/.
AI visual inspection is NOT human scholarly verification: all records are strictly staged as
UNVERIFIED / PENDING / UNDER_REVIEW / PROBABLE / AMBIGUOUS (never VERIFIED or APPROVED).
"""

import hashlib
import json
import os
from pathlib import Path

OUT_DIR = Path("rijal_evaluation/stage6_wellcome_pilot")
ASSET_DIR = Path("app/src/main/assets/rijal")
OUT_DIR.mkdir(parents=True, exist_ok=True)
ASSET_DIR.mkdir(parents=True, exist_ok=True)

def sha256_utf8(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()

# ---------------------------------------------------------------------------
# 1. Source Rights Clearance Registry
# ---------------------------------------------------------------------------

CLEARED_SOURCES = [
    {
        "sourceKey": "wellcome_ibnsad_v5_1905",
        "workTitleArabic": "الطبقات الكبير (الجزء الخامس)",
        "workTitleTransliteration": "Kitāb al-Ṭabaqāt al-Kabīr, Vol. 5 (Biographien der Nachfolger in Medina)",
        "authorArabic": "محمد بن سعد بن منيع",
        "authorDeathYear": 230,
        "publisher": "E. J. Brill",
        "publicationLocation": "Leiden",
        "edition": "Sachau ed., Vol. 5, ed. K. V. Zetterstéen",
        "publicationYear": "1905",
        "volumeCount": 9,
        "sourceInstitution": "Wellcome Collection (London)",
        "catalogueUrl": "https://wellcomecollection.org/works/h4u5wmee",
        "digitalEditionUrl": "https://iiif.wellcomecollection.org/presentation/v2/b31366272_0005",
        "copyrightStatus": "PUBLIC_DOMAIN_MARK_1_0",
        "redistributionPermissionStatus": "CLEARED",
        "attributionRequirements": "Wellcome Collection — Public Domain Mark 1.0 (https://creativecommons.org/publicdomain/mark/1.0/). Cite printed ed.: Ibn Saʿd, Kitāb al-Ṭabaqāt al-Kabīr, Vol. 5, ed. K. V. Zetterstéen (Leiden: E. J. Brill, 1905).",
        "notes": (
            "Title page visually verified from Wellcome scan ibnsad_v5_p006.jpg: "
            "Leiden, E. J. Brill, 1905; ed. K. V. Zetterstéen (d. 1953, EU/UK/SE life+70 expired 2024-01-01), "
            "gen. ed. E. Sachau (d. 1930). Pre-1929 US public domain. "
            "Wellcome IIIF manifest declares license http://creativecommons.org/publicdomain/mark/1.0/ "
            "(588 canvases). Discrepancy note: older Internet Archive mirror b31366272_0005 carries a "
            "stale automated InC/1.0 tag; Wellcome's authoritative API/IIIF manifest governs and declares PDM 1.0."
        ),
        "rights": {
            "originalWorkCopyright": "PUBLIC_DOMAIN",
            "editionCopyright": "PUBLIC_DOMAIN (1905; ed. Zetterstéen d. 1953, gen. ed. Sachau d. 1930)",
            "digitalScanReuse": "CLEARED",
            "transcriptionReuse": "CLEARED",
            "databaseStoragePermission": "CLEARED",
            "apkRedistributionPermission": "CLEARED",
            "commercialDistributionPermission": "CLEARED",
            "attributionRequirements": "Wellcome Collection (PDM 1.0); printed ed. K. V. Zetterstéen, Leiden: Brill, 1905.",
            "permissionDocumentReference": "https://iiif.wellcomecollection.org/presentation/v2/b31366272_0005 (license: http://creativecommons.org/publicdomain/mark/1.0/)",
            "rightsHolderOrInstitution": "Wellcome Collection (London)",
            "verificationDate": "2026-12-31",
            "restrictionsAndExpiry": (
                "No copyright restrictions declared under CC Public Domain Mark 1.0. "
                "Note: IA mirror b31366272_0005 displays a stale automated InC/1.0 label; "
                "clearance is grounded in Wellcome Collection's authoritative IIIF manifest and pre-1929/life+70 status."
            ),
        },
        "titlePageEvidence": {
            "localFile": "rijal_evaluation/wellcome_pdm_audit/ibnsad_v5_p006.jpg",
            "manifestFile": "rijal_evaluation/wellcome_pdm_audit/manifest_b31366272_0005.json",
            "canvasCount": 588,
            "printedPageFormula": "scan_idx = 570 - printed_page (verified across pp. 117–133)",
        },
    },
    {
        "sourceKey": "wellcome_nawawi_tahdhib_asma_1847",
        "workTitleArabic": "تهذيب الأسماء واللغات (القسم الأول: تهذيب الأسماء)",
        "workTitleTransliteration": "Tahdhīb al-Asmāʾ wa-al-Lughāt, Part 1 (Tahdhīb al-Asmāʾ)",
        "authorArabic": "محيي الدين يحيى بن شرف النووي",
        "authorDeathYear": 676,
        "publisher": "Society for the Publication of Oriental Texts / Dieterich",
        "publicationLocation": "Göttingen / London",
        "edition": "Ferdinand Wüstenfeld ed. (collated from Göttingen and Leiden MSS)",
        "publicationYear": "1842-1847",
        "volumeCount": 1,
        "sourceInstitution": "Wellcome Collection (London)",
        "catalogueUrl": "https://wellcomecollection.org/works/appx8nsc",
        "digitalEditionUrl": "https://iiif.wellcomecollection.org/presentation/v2/b30092966",
        "copyrightStatus": "PUBLIC_DOMAIN_MARK_1_0",
        "redistributionPermissionStatus": "CLEARED",
        "attributionRequirements": "Wellcome Collection — Public Domain Mark 1.0 (https://creativecommons.org/publicdomain/mark/1.0/). Cite printed ed.: al-Nawawī, Tahdhīb al-Asmāʾ, ed. F. Wüstenfeld (Göttingen, 1842–1847).",
        "notes": (
            "English title page visually verified from nawawi_front_004.jpg and Arabic colophon from "
            "nawawi_p006.jpg: Göttingen, printed for the London Society for the Publication of Oriental "
            "Texts, 1842–1847, ed. Ferdinand Wüstenfeld (d. 1899). Uncontested worldwide public domain "
            "(179+ years since publication). Wellcome IIIF manifest declares CC Public Domain Mark 1.0 "
            "(888 canvases; 838 printed pages). Sample Arabic page p. 784 inspected (nawawi_p100.jpg); "
            "no pilot passages extracted from al-Nawawī in this first Ibn Saʿd-focused batch."
        ),
        "rights": {
            "originalWorkCopyright": "PUBLIC_DOMAIN",
            "editionCopyright": "PUBLIC_DOMAIN (1842-1847; ed. Wüstenfeld d. 1899)",
            "digitalScanReuse": "CLEARED",
            "transcriptionReuse": "CLEARED",
            "databaseStoragePermission": "CLEARED",
            "apkRedistributionPermission": "CLEARED",
            "commercialDistributionPermission": "CLEARED",
            "attributionRequirements": "Wellcome Collection (PDM 1.0); printed ed. F. Wüstenfeld, Göttingen, 1842–1847.",
            "permissionDocumentReference": "https://iiif.wellcomecollection.org/presentation/v2/b30092966 (license: http://creativecommons.org/publicdomain/mark/1.0/)",
            "rightsHolderOrInstitution": "Wellcome Collection (London)",
            "verificationDate": "2026-12-31",
            "restrictionsAndExpiry": "No copyright restrictions declared under CC Public Domain Mark 1.0 (1842–1847 edition, worldwide PD).",
        },
        "titlePageEvidence": {
            "localFile": "rijal_evaluation/wellcome_pdm_audit/nawawi_front_004.jpg",
            "colophonFile": "rijal_evaluation/wellcome_pdm_audit/nawawi_p006.jpg",
            "sampleTextPage": "rijal_evaluation/wellcome_pdm_audit/nawawi_p100.jpg",
            "manifestFile": "rijal_evaluation/wellcome_pdm_audit/manifest_b30092966.json",
            "canvasCount": 888,
        },
    },
]

BLOCKED_CANONICAL_SOURCES = [
    {"workTitleArabic": "تهذيب التهذيب", "transliteration": "Tahdhīb al-Tahdhīb", "author": "ابن حجر العسقلاني (d. 852)", "status": "NOT_CLEARED", "reason": "No verified rights-cleared pre-1929/PDM digital edition cleared for APK redistribution in this stage."},
    {"workTitleArabic": "تقريب التهذيب", "transliteration": "Taqrīb al-Tahdhīb", "author": "ابن حجر العسقلاني (d. 852)", "status": "NOT_CLEARED", "reason": "Available digital corpora (OpenITI/Shamela) are modern editions or CC BY-NC-SA 4.0."},
    {"workTitleArabic": "ميزان الاعتدال في نقد الرجال", "transliteration": "Mīzān al-Iʿtidāl fī Naqd al-Rijāl", "author": "الذهبي (d. 748)", "status": "NOT_CLEARED", "reason": "ACO Columbia 1325 AH/1907–08 scan redistribution status remains NOT CLEARED; OpenITI text is CC BY-NC-SA 4.0."},
    {"workTitleArabic": "الجرح والتعديل", "transliteration": "al-Jarḥ wa-al-Taʿdīl", "author": "ابن أبي حاتم الرازي (d. 327)", "status": "NOT_CLEARED", "reason": "ACO NYU 1952–53 Hyderabad edition by al-Muʿallimī (d. 1966) is post-1929 and NOT CLEARED."},
    {"workTitleArabic": "لسان الميزان", "transliteration": "Lisān al-Mīzān", "author": "ابن حجر العسقلاني (d. 852)", "status": "NOT_CLEARED", "reason": "User-uploaded IA items mislabel death year as publication year; no institutional PDM edition verified."},
    {"workTitleArabic": "الثقات", "transliteration": "al-Thiqāt", "author": "ابن حبان البستي (d. 354)", "status": "NOT_CLEARED", "reason": "No institutional PDM edition verified; OpenITI version is CC BY-NC-SA 4.0."},
    {"workTitleArabic": "الكامل في ضعفاء الرجال", "transliteration": "al-Kāmil fī Ḍuʿafāʾ al-Rijāl", "author": "ابن عدي الجرجاني (d. 365)", "status": "NOT_CLEARED", "reason": "No institutional PDM edition verified; OpenITI version is CC BY-NC-SA 4.0."},
    {"workTitleArabic": "تهذيب الكمال في أسماء الرجال", "transliteration": "Tahdhīb al-Kamāl fī Asmāʾ al-Rijāl", "author": "المزي (d. 742)", "status": "NOT_CLEARED", "reason": "No institutional PDM edition verified; Wikisource page contains corrupted unrelated text; IA user uploads untrustworthy."},
]

AUDITED_SECONDARY_DATASETS = [
    {"name": "OpenITI Corpus (KITAB)", "status": "BLOCKED BY RIGHTS", "detail": "CC BY-NC-SA 4.0 non-commercial license; mostly derived from modern copyrighted Shamela editions."},
    {"name": "Itqan / AR-Sanad 280K", "status": "BLOCKED BY RIGHTS", "detail": "Code is MIT, but narrator data mixes hatemben/hadithdb (no license = all rights reserved) and 22 OpenITI CC BY-NC-SA 4.0 texts."},
    {"name": "hatemben/hadithdb", "status": "BLOCKED BY RIGHTS", "detail": "GitHub API returned 404 for LICENSE file (all rights reserved by default)."},
    {"name": "SemanticHadith KG V2", "status": "BLOCKED BY RIGHTS / NO NEW CONTENT", "detail": "Repo LICENSE says CC0, ontology header declares CC BY-SA 4.0 (license conflict); mirrors islamicurdubooks/Hadith-KG with zero narrative biographies or Jarḥ wa-Taʿdīl evaluations."},
    {"name": "abdullahansara/riwayat-corpus", "status": "BLOCKED BY RIGHTS", "detail": "Aggregator wrapper is CC0 but instructs users to respect upstream licenses (OpenITI, Shamela, hadith-kg, SemanticHadith V2)."},
    {"name": "Arabic Collections Online (ACO)", "status": "BLOCKED BY RIGHTS", "detail": "Covers only 2/8 canonical works; Mīzān redistribution unclear and al-Jarḥ (1952–53) is post-1929."},
    {"name": "Arabic Wikisource", "status": "UNVERIFIED / RATE-LIMITED", "detail": "Contains unverified transcriptions without edition rights clearance; Tahdhīb al-Kamāl contains corrupted unrelated text."},
    {"name": "Wikimedia Commons (dli.granth.*)", "status": "UNVERIFIED", "detail": "Commons metadata contains erroneous dates (e.g. '1714' for Tadhkirat al-Ḥuffāẓ; IA item is_dark=true)."},
]

# ---------------------------------------------------------------------------
# 2. Critics (both staged as PENDING — NOT human-VERIFIED)
# ---------------------------------------------------------------------------

CRITICS = [
    {
        "criticKey": "ibn_sad",
        "nameArabic": "محمد بن سعد بن منيع",
        "kunyaAndNisba": "أبو عبد الله البصري البغدادي كاتب الواقدي",
        "deathYear": 230,
        "biographicalReference": "Author/compiler of Kitāb al-Ṭabaqāt al-Kabīr (Leiden 1905 ed., Vol. 5).",
        "sourceReferences": "https://wellcomecollection.org/works/h4u5wmee",
        "identityVerificationStatus": "PENDING",
    },
    {
        "criticKey": "waqidi",
        "nameArabic": "محمد بن عمر بن واقد",
        "kunyaAndNisba": "أبو عبد الله الأسلمي المدني الواقدي",
        "deathYear": 207,
        "biographicalReference": "Cited frequently by Ibn Saʿd as 'قال محمد بن عمر'. NOTE: Hadith-KG rawi_id=30276 records his rank as 'متهم بالوضع' — his evaluations must remain strictly attributed to him and never merged with Ibn Saʿd's own statements.",
        "sourceReferences": "Hadith-KG rawi_id=30276; Ibn Saʿd Vol. 5 pp. 121, 125, 126, 129, 130, 131, 133.",
        "identityVerificationStatus": "PENDING",
    },
]

# ---------------------------------------------------------------------------
# 3. Verbatim Transcriptions from Ibn Saʿd Vol. 5, pp. 117–133
#    (Wellcome IIIF manifest b31366272_0005, scan_idx = 570 - printed_page)
# ---------------------------------------------------------------------------

def iiif_url(scan_idx: int) -> str:
    # Wellcome image ID is scan_idx + 1, 4-digit zero-padded (confirmed against manifest JSON)
    return f"https://iiif.wellcomecollection.org/image/b31366272_0005_{scan_idx + 1:04d}.jp2/full/743,1024/0/default.jpg"

def scan_ref(printed_page: str, scan_idx_start: int, scan_idx_end: int | None = None) -> str:
    if scan_idx_end is None or scan_idx_end == scan_idx_start:
        return f"Wellcome b31366272_0005 scan_idx={scan_idx_start} (manifest label={570 - int(printed_page.split('–')[0]) + (362 - 117) if False else 'see URL'}), printed p. {printed_page}"
    return f"Wellcome b31366272_0005 scan_idx={scan_idx_start}-{scan_idx_end}, printed pp. {printed_page}"

RAW_ENTRIES = [
    # --- 20 PROBABLE MATCHED ENTRIES (real Hadith-KG rawi_ids) ---
    {
        "entryKey": "musab_ibn_abd_al_rahman",
        "matchCategory": "PROBABLE",
        "rawiId": 31692,
        "entryHeadingArabic": "مصعب بن عبد الرحمن",
        "printedPage": "117–119",
        "scanIdxStart": 453,
        "scanIdxEnd": 451,
        "digitalPageOrLeaf": "scan_idx 453–451 (labels 362–360)",
        "transcribedTextArabic": (
            "مصعب بن عبد الرحمن ابن عوف بن عبد عوف بن عبد بن الحارث بن زهرة ويكنى أبا زرارة "
            "وأمه أم حريث من سبي بهراء من قضاعة. "
            "قالوا ولما ولي مروان بن الحكم المدينة في خلافة معاوية في المرة الثانية استعمل مصعب بن عبد الرحمن بن عوف "
            "على شرطه وولاه قضاءه بالمدينة. "
            "وكان وفاة مصعب بن عبد الرحمن بمكة في سنة أربع وستين وكان ثقة قليل الحديث."
        ),
        "kunya": "أبو زرارة",
        "nasab": "بن عبد الرحمن بن عوف بن عبد عوف بن عبد بن الحارث بن زهرة",
        "deathInfo": "مكة، سنة 64 هـ",
        "nameComparison": "Ibn Saʿd: مصعب بن عبد الرحمن [بن عوف] vs Hadith-KG id=31692: مصعب بن عبد الرحمن بن عوف (القرشي، الزهري، المدني).",
        "kunyaComparison": "Ibn Saʿd: أبو زرارة; Hadith-KG kunya: null.",
        "nasabComparison": "Both Zuhrī / Qurashī line of ʿAbd al-Raḥmān ibn ʿAwf.",
        "chronologicalComparison": "Ibn Saʿd death: 64 AH in Makkah. Hadith-KG id=31692: death_year=64, death_place=مكة, tabaka=2, profession=قاضي مكة.",
        "independentIdentifyingEvidence": "Exact agreement on death year (64 AH), death place (Makkah), lineage (Zuhrī), and judicial role. Enriches Hadith-KG rank 'مجهول الحال'.",
        "conflictingEvidence": None,
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان ثقة قليل الحديث", "classification": "TA'DIL (Ibn Saʿd direct statement)"}
        ],
        "relationships": [],
        "notes": "Excerpt from pp. 117–119 omits the multi-paragraph Battle of Makkah / al-Ḥuṣayn ibn Numayr narratives (preserved in scan). AI visual transcription; requires human scholar verification.",
    },
    {
        "entryKey": "talha_ibn_abd_allah_ibn_awf",
        "matchCategory": "PROBABLE",
        "rawiId": 4016,
        "entryHeadingArabic": "طلحة بن عبد الله",
        "printedPage": "119–120",
        "scanIdxStart": 451,
        "scanIdxEnd": 450,
        "digitalPageOrLeaf": "scan_idx 451–450 (labels 360–359)",
        "transcribedTextArabic": (
            "طلحة بن عبد الله ابن عوف بن عبد عوف بن عبد بن الحارث بن زهرة وأمه فاطمة بنت مطيع بن الأسود "
            "بن حارثة بن نضلة بن عوف بن عبيد بن عويج بن عدي بن كعب فولد طلحة بن عبد الله محمدا به كان يكنى. "
            "وقد ولي طلحة بن عبد الله المدينة وكان سعيد بن المسيب إذا ذكره قال ما ولينا مثله. "
            "وكان طلحة قد سمع من عمه عبد الرحمن بن عوف ومن أبي هريرة وابن عباس "
            "وكان ثقة كثير الحديث وتوفي بالمدينة سنة سبع وتسعين وهو ابن اثنتين وسبعين سنة."
        ),
        "kunya": "أبو محمد",
        "nasab": "بن عبد الله بن عوف بن عبد عوف بن عبد بن الحارث بن زهرة",
        "deathInfo": "المدينة، سنة 97 هـ (وهو ابن 72 سنة)",
        "nameComparison": "Ibn Saʿd: طلحة بن عبد الله بن عوف vs Hadith-KG id=4016: طلحة بن عبد الله بن عوف (القرشي، الزهري، المدني).",
        "kunyaComparison": "Ibn Saʿd: به كان يكنى [محمدا] = أبو محمد; Hadith-KG kunya: null.",
        "nasabComparison": "Exact Zuhrī lineage match.",
        "chronologicalComparison": "Ibn Saʿd: d. 97 AH, age 72, Madīnah. Hadith-KG id=4016: birth=25, death=97, age=72, death_place=المدينة, tabaka=3.",
        "independentIdentifyingEvidence": "Exact match on name, lineage, death year (97 AH), age (72), death place (Madīnah), and judicial/governor role.",
        "conflictingEvidence": None,
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان ثقة كثير الحديث", "classification": "TA'DIL (Ibn Saʿd direct statement)"}
        ],
        "relationships": [
            {"teacherRawiId": 4461, "exactWording": "قد سمع من عمه عبد الرحمن بن عوف", "teacherLabel": "عبد الرحمن بن عوف"},
            {"teacherRawiId": 4396, "exactWording": "ومن أبي هريرة", "teacherLabel": "أبو هريرة"},
            {"teacherRawiId": 4883, "exactWording": "وابن عباس", "teacherLabel": "عبد الله بن عباس"},
        ],
        "notes": "Excerpt from pp. 119–120 omits the al-Farazdaq generosity anecdote. AI visual transcription pending human review.",
    },
    {
        "entryKey": "musa_ibn_talha",
        "matchCategory": "PROBABLE",
        "rawiId": 7744,
        "entryHeadingArabic": "موسى بن طلحة",
        "printedPage": "120–121",
        "scanIdxStart": 450,
        "scanIdxEnd": 449,
        "digitalPageOrLeaf": "scan_idx 450–449 (labels 359–358)",
        "transcribedTextArabic": (
            "موسى بن طلحة ابن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم بن مرة وأمه خولة بنت القعقاع "
            "بن معبد بن زرارة بن عدس بن زيد من بني تميم. "
            "قالوا وتحول موسى بن طلحة إلى الكوفة ونزلها وهلك بها سنة ثلاث ومائة وصلى عليه الصقر بن عبد الله المزني "
            "وكان عاملا لعمر بن هبيرة على الكوفة قال محمد بن سعد قال وقال الفضل بن دكين مات سنة أربع ومائة. "
            "قال محمد بن سعد قال محمد بن عمر رأيت من قبلنا وأهل بيته يكنونه أبا عيسى وكان ثقة كثير الحديث."
        ),
        "kunya": "أبو عيسى",
        "nasab": "بن طلحة بن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم بن مرة",
        "deathInfo": "الكوفة، سنة 103 هـ (وقيل: 104 هـ عن الفضل بن دكين)",
        "nameComparison": "Ibn Saʿd: موسى بن طلحة بن عبيد الله vs Hadith-KG id=7744: موسى بن طلحة بن عبيد الله (القرشي، التيمي، المدني).",
        "kunyaComparison": "Ibn Saʿd (via Muḥammad ibn ʿUmar [al-Wāqidī]): أبو عيسى.",
        "nasabComparison": "Exact Taymī lineage match.",
        "chronologicalComparison": "Ibn Saʿd: d. 103 AH in Kūfah (al-Faḍl ibn Dukayn: 104 AH). Hadith-KG id=7744: death=103, death_place=الكوفة, tabaka=2.",
        "independentIdentifyingEvidence": "Exact match on lineage, death year (103 AH), and place (Kūfah).",
        "conflictingEvidence": "Death year variant noted on p. 121: al-Faḍl ibn Dukayn says 104 AH. Evaluation 'وكان ثقة كثير الحديث' is narrated inside Muḥammad ibn ʿUmar [al-Wāqidī]'s quote (id=30276).",
        "evaluations": [
            {"criticKey": "waqidi", "text": "وكان ثقة كثير الحديث", "classification": "TA'DIL (attributed to Muḥammad ibn ʿUmar [al-Wāqidī] via Ibn Saʿd)"}
        ],
        "relationships": [],
        "notes": "Excerpt from pp. 120–121 omits poetic verses and appearance reports. Note critic attribution to al-Wāqidī (d. 207 AH).",
    },
    {
        "entryKey": "isa_ibn_talha",
        "matchCategory": "PROBABLE",
        "rawiId": 6313,
        "entryHeadingArabic": "عيسى بن طلحة",
        "printedPage": "122",
        "scanIdxStart": 448,
        "scanIdxEnd": 448,
        "digitalPageOrLeaf": "scan_idx 448 (label 357)",
        "transcribedTextArabic": (
            "عيسى بن طلحة ابن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم بن مرة وأمه سعدى بنت عوف "
            "بن خارجة بن سنان بن أبي حارثة المري فولد عيسى بن طلحة يحيى وأمه عائشة بنت جرير بن عبد الله البجلي "
            "ومحمد بن عيسى وأمه أم حبيب بنت أسماء بن خارجة بن حصن بن حذيفة بن بدر من بني فزارة وعيسى بن عيسى "
            "وأمه أم عيسى بنت عياض بن نوفل بن عدي بن نوفل بن أسد بن عبد العزى بن قصي "
            "توفي عيسى في خلافة عمر بن عبد العزيز وكان ثقة كثير الحديث."
        ),
        "kunya": None,
        "nasab": "بن طلحة بن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم بن مرة",
        "deathInfo": "في خلافة عمر بن عبد العزيز (99–101 هـ)",
        "nameComparison": "Ibn Saʿd: عيسى بن طلحة بن عبيد الله vs Hadith-KG id=6313: عيسى بن طلحة بن عبيد الله.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Taymī lineage match.",
        "chronologicalComparison": "Ibn Saʿd: died during caliphate of ʿUmar ibn ʿAbd al-ʿAzīz (99–101 AH). Hadith-KG id=6313: death_year=100, tabaka=3, iqama=المدينة.",
        "independentIdentifyingEvidence": "Full entry verified verbatim on p. 122; exact match on lineage and death window (c. 100 AH).",
        "conflictingEvidence": None,
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان ثقة كثير الحديث", "classification": "TA'DIL (Ibn Saʿd direct statement)"}
        ],
        "relationships": [],
        "notes": "Complete entry from printed p. 122. AI visual transcription pending human review.",
    },
    {
        "entryKey": "yahya_ibn_talha",
        "matchCategory": "PROBABLE",
        "rawiId": 8281,
        "entryHeadingArabic": "يحيى بن طلحة",
        "printedPage": "122",
        "scanIdxStart": 448,
        "scanIdxEnd": 448,
        "digitalPageOrLeaf": "scan_idx 448 (label 357)",
        "transcribedTextArabic": (
            "يحيى بن طلحة ابن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم وأمه سعدى بنت عوف بن خارجة "
            "بن سنان بن أبي حارثة المري فولد يحيى بن طلحة طلحة وأمه أم أبان وأم أناس بنت أبي موسى الأشعري "
            "وأخوه لأمه عبد الله بن إسحاق بن طلحة وإسحاق بن يحيى وأمه الحسناء بنت زبار بن الأبرد من مصاد بن عدي "
            "بن أوس بن جابر بن كعب بن عليم من كلب وسلمة بن يحيى وعيسى وسالما وبلالا الذي مدحه الحزين الكناني فقال "
            "بلال بن يحيى غرة لا خفا بها لكل أناس غرة وهلال "
            "ومهجع بن يحيى ومسلمة وأم محمد وهم لأمهات أولاد وأم حكيم وسعدى تزوجها سليمان بن عبد الملك بن مروان "
            "فهلكت ولم تلد شيئا وفاطمة وأمهن سودة بنت عبد الرحمن بن الحارث بن هشام بن المغيرة المخزومي."
        ),
        "kunya": None,
        "nasab": "بن طلحة بن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم",
        "deathInfo": None,
        "nameComparison": "Ibn Saʿd: يحيى بن طلحة بن عبيد الله vs Hadith-KG id=8281: يحيى بن طلحة بن عبيد الله.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Taymī lineage match (full brother of ʿĪsā ibn Ṭalḥah).",
        "chronologicalComparison": "Hadith-KG id=8281: tabaka=3, iqama=المدينة, rank=ثقة. Ibn Saʿd gives no death year on p. 122.",
        "independentIdentifyingEvidence": "Exact name and lineage match as son of Ṭalḥah ibn ʿUbayd Allāh.",
        "conflictingEvidence": None,
        "evaluations": [],
        "relationships": [],
        "notes": "Complete entry from printed p. 122; no Jarḥ wa-Taʿdīl evaluation stated in Ibn Saʿd on this page.",
    },
    {
        "entryKey": "ishaq_ibn_talha",
        "matchCategory": "PROBABLE",
        "rawiId": 950,
        "entryHeadingArabic": "إسحاق بن طلحة",
        "printedPage": "123–124",
        "scanIdxStart": 447,
        "scanIdxEnd": 446,
        "digitalPageOrLeaf": "scan_idx 447–446 (labels 356–355)",
        "transcribedTextArabic": (
            "إسحاق بن طلحة ابن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم وأمه أم أبان بنت عتبة بن ربيعة "
            "بن عبد شمس بن عبد مناف بن قصي فولد إسحاق بن طلحة عبد الله وأبا بكر درج وعبيد الله وأمهم أم أناس "
            "بنت أبي موسى الأشعري ومصعبا لأم ولد ومعاوية لأم ولد ويعقوب لأم ولد وحفصة وأم إسحاق وأمهما أم ولد."
        ),
        "kunya": None,
        "nasab": "بن طلحة بن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم",
        "deathInfo": None,
        "nameComparison": "Ibn Saʿd: إسحاق بن طلحة بن عبيد الله vs Hadith-KG id=950: إسحاق بن طلحة بن عبيد الله.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Taymī lineage match.",
        "chronologicalComparison": "Hadith-KG id=950: death_year=56, tabaka=3, iqama=المدينة, rank=مقبول. Ibn Saʿd states no death year here.",
        "independentIdentifyingEvidence": "Exact match as son of Ṭalḥah ibn ʿUbayd Allāh.",
        "conflictingEvidence": None,
        "evaluations": [],
        "relationships": [],
        "notes": "Complete entry across bottom of p. 123 and top of p. 124.",
    },
    {
        "entryKey": "imran_ibn_talha",
        "matchCategory": "PROBABLE",
        "rawiId": 6042,
        "entryHeadingArabic": "عمران بن طلحة",
        "printedPage": "124",
        "scanIdxStart": 446,
        "scanIdxEnd": 446,
        "digitalPageOrLeaf": "scan_idx 446 (label 355)",
        "transcribedTextArabic": (
            "عمران بن طلحة ابن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم وأمه حمنة بنت جحش بن رئاب "
            "من بني أسد بن خزيمة فولد عمران بن طلحة عبد الله وإسحاق ومحمدا وحميدا وأمهم ابنة أوفى بن الحارث "
            "بن عوف بن أبي حارثة وكان لولده ولد فانقرضوا فلم يبق من ولد عمران أحد."
        ),
        "kunya": None,
        "nasab": "بن طلحة بن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم",
        "deathInfo": None,
        "nameComparison": "Ibn Saʿd: عمران بن طلحة بن عبيد الله vs Hadith-KG id=6042: عمران بن طلحة بن عبيد الله.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Taymī lineage match.",
        "chronologicalComparison": "Hadith-KG id=6042: tabaka=2, rank=له رؤية, iqama=المدينة ، الحجاز.",
        "independentIdentifyingEvidence": "Exact name and lineage match as son of Ṭalḥah ibn ʿUbayd Allāh.",
        "conflictingEvidence": None,
        "evaluations": [],
        "relationships": [],
        "notes": "Complete entry from printed p. 124.",
    },
    {
        "entryKey": "muhammad_ibn_sad_ibn_abi_waqqas",
        "matchCategory": "PROBABLE",
        "rawiId": 6984,
        "entryHeadingArabic": "محمد بن سعد",
        "printedPage": "124",
        "scanIdxStart": 446,
        "scanIdxEnd": 446,
        "digitalPageOrLeaf": "scan_idx 446 (label 355)",
        "transcribedTextArabic": (
            "محمد بن سعد ابن أبي وقاص بن أهيب بن عبد مناف بن زهرة بن كلاب وأمه مارية بنت قيس بن معدي كرب "
            "بن أبي الكيسم بن السمط بن امرئ القيس بن عمرو بن معاوية من كندة فولد محمد بن سعد إسماعيل وإبراهيم درج "
            "وعبد الله درج وأم عبد الله وعائشة وهم لأمهات أولاد شتى "
            "وقد سمع محمد بن سعد من عثمان وكان ثقة له أحاديث ليست بالكثيرة "
            "وكان قد خرج مع عبد الرحمن بن محمد بن الأشعث وشهد دير الجماجم ثم أتي به للحجاج بن يوسف فقتله. "
            "حدثنا محمد بن سعد قال أنا يزيد بن هارون قال أنا إبراهيم بن عثمان قال ثنا أبو بكر بن حفص بن عمر بن سعد "
            "أن محمد بن سعد كان يكنى أبا القاسم."
        ),
        "kunya": "أبو القاسم",
        "nasab": "بن سعد بن أبي وقاص بن أهيب بن عبد مناف بن زهرة بن كلاب",
        "deathInfo": "قتله الحجاج بن يوسف بعد دير الجماجم",
        "nameComparison": "Ibn Saʿd: محمد بن سعد بن أبي وقاص vs Hadith-KG id=6984: محمد بن سعد بن مالك بن وهيب بن عبد مناف بن زهرة بن كلاب.",
        "kunyaComparison": "Ibn Saʿd: أبو القاسم.",
        "nasabComparison": "Same Zuhrī lineage (Abū Waqqāṣ = Mālik ibn Uhayb/Wuhayb).",
        "chronologicalComparison": "Dayr al-Jamājim was 82–83 AH; Hadith-KG id=6984 records death_year=81, tabaka=3, iqama=المدينة, rank=ثقة.",
        "independentIdentifyingEvidence": "Exact son of Saʿd ibn Abī Waqqāṣ; minor death-year discrepancy vs. Dayr al-Jamājim noted for human reviewer.",
        "conflictingEvidence": "Minor spelling/year note: Hadith-KG gives 'وهيب' and d. 81 AH; Ibn Saʿd prints 'أهيب' and mentions Dayr al-Jamājim (c. 82–83 AH). Teacher 'عثمان' is Caliph ʿUthmān ibn ʿAffān (id=5543), NOT weak namesake id=54817.",
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان ثقة له أحاديث ليست بالكثيرة", "classification": "TA'DIL (Ibn Saʿd direct statement)"}
        ],
        "relationships": [
            {"teacherRawiId": 5543, "exactWording": "وقد سمع محمد بن سعد من عثمان", "teacherLabel": "عثمان بن عفان"}
        ],
        "notes": "Complete entry from printed p. 124.",
    },
    {
        "entryKey": "amir_ibn_sad",
        "matchCategory": "PROBABLE",
        "rawiId": 4098,
        "entryHeadingArabic": "عامر بن سعد",
        "printedPage": "124–125",
        "scanIdxStart": 446,
        "scanIdxEnd": 445,
        "digitalPageOrLeaf": "scan_idx 446–445 (labels 355–354)",
        "transcribedTextArabic": (
            "عامر بن سعد ابن أبي وقاص بن أهيب بن عبد مناف بن زهرة وأمه أم عامر واسمها مكيتة بنت عمرو بن عمرو "
            "بن كعب بن عمرو بن زرعة بن بهراء من قضاعة. "
            "قال محمد بن عمر توفي عامر بن سعد سنة أربع ومائة وقال غيره توفي بالمدينة في خلافة الوليد بن عبد الملك "
            "وكان ثقة كثير الحديث."
        ),
        "kunya": None,
        "nasab": "بن سعد بن أبي وقاص بن أهيب بن عبد مناف بن زهرة",
        "deathInfo": "سنة 104 هـ (الواقدي) أو بالمدينة في خلافة الوليد بن عبد الملك (86–96 هـ)",
        "nameComparison": "Ibn Saʿd: عامر بن سعد بن أبي وقاص vs Hadith-KG id=4098: عامر بن سعد بن مالك بن وهيب بن عبد مناف بن زهرة بن كلاب.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Zuhrī lineage match.",
        "chronologicalComparison": "Hadith-KG id=4098: death_year=null, tabaka=3, iqama=المدينة, rank=ثقة. Ibn Saʿd records competing death dates (104 AH vs. caliphate of al-Walīd).",
        "independentIdentifyingEvidence": "Exact son of Saʿd ibn Abī Waqqāṣ.",
        "conflictingEvidence": "Death-date divergence within Ibn Saʿd p. 125 (al-Wāqidī: 104 AH vs. 'others': caliphate of al-Walīd ibn ʿAbd al-Malik).",
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان ثقة كثير الحديث", "classification": "TA'DIL (Ibn Saʿd; immediately follows 'وقال غيره' death report — human reviewer to confirm whether statement is Ibn Saʿd's own)"}
        ],
        "relationships": [],
        "notes": "Excerpt from pp. 124–125 omits children list.",
    },
    {
        "entryKey": "umar_ibn_sad",
        "matchCategory": "PROBABLE",
        "rawiId": 5951,
        "entryHeadingArabic": "عمر بن سعد",
        "printedPage": "125",
        "scanIdxStart": 445,
        "scanIdxEnd": 445,
        "digitalPageOrLeaf": "scan_idx 445 (label 354)",
        "transcribedTextArabic": (
            "عمر بن سعد ابن أبي وقاص بن أهيب بن عبد مناف بن زهرة وأمه مارية بنت قيس بن معدي كرب بن أبي الكيسم "
            "بن السمط بن امرئ القيس من كندة. "
            "فكان عمر بن سعد بالكوفة قد استعمله عبيد الله بن زياد على الري وهمذان وقطع معه بعثا فلما قدم الحسين بن علي العراق "
            "أمر عبيد الله بن زياد عمر بن سعد أن يسير إليه وبعث معه أربعة آلاف من جنده "
            "فقاتله حتى قتل الحسين فلما غلب المختار بن أبي عبيد على الكوفة قتل عمر بن سعد وابنه حفصا."
        ),
        "kunya": None,
        "nasab": "بن سعد بن أبي وقاص بن أهيب بن عبد مناف بن زهرة",
        "deathInfo": "قتله المختار بن أبي عبيد بالكوفة",
        "nameComparison": "Ibn Saʿd: عمر بن سعد بن أبي وقاص vs Hadith-KG id=5951: عمر بن سعد بن مالك بن وهيب بن عبد مناف بن زهرة بن كلاب.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Zuhrī lineage match.",
        "chronologicalComparison": "Hadith-KG id=5951: birth=23, death=65, tabaka=2, iqama=الكوفة ، المدينة.",
        "independentIdentifyingEvidence": "Exact son of Saʿd ibn Abī Waqqāṣ who resided in Kūfah and was killed by al-Mukhtār.",
        "conflictingEvidence": None,
        "evaluations": [],
        "relationships": [],
        "notes": "Excerpt from p. 125 omits full children list. No explicit Jarḥ wa-Taʿdīl grading statement appears in this entry.",
    },
    {
        "entryKey": "musab_ibn_sad",
        "matchCategory": "PROBABLE",
        "rawiId": 7514,
        "entryHeadingArabic": "مصعب بن سعد",
        "printedPage": "126",
        "scanIdxStart": 444,
        "scanIdxEnd": 444,
        "digitalPageOrLeaf": "scan_idx 444 (label 353)",
        "transcribedTextArabic": (
            "مصعب بن سعد ابن أبي وقاص بن أهيب بن عبد مناف بن زهرة وأمه خولة بنت عمرو بن أوس بن سلامة بن غزية "
            "بن معبد بن سعد بن زهير بن تيم الله بن أسامة بن مالك بن بكر بن حبيب بن عمرو بن تغلب بن وائل "
            "فولد مصعب بن سعد زرارة ويعقوب وعقبة وأمهم أم حسن بنت فرقد بن عوف بن عبد يغوث بن الحليس "
            "بن عبد مناف بن بكر بن سعد بن ضبة بن أد وسلامة وأم حسن وأمهما سكينة بنت الحليس بن هاشم بن عتبة "
            "بن نوفل بن أهيب بن عبد مناف بن زهرة وكان مصعب ثقة كثير الحديث قال محمد بن عمر توفي مصعب سنة ثلاث ومائة."
        ),
        "kunya": None,
        "nasab": "بن سعد بن أبي وقاص بن أهيب بن عبد مناف بن زهرة",
        "deathInfo": "سنة 103 هـ (عن محمد بن عمر الواقدي)",
        "nameComparison": "Ibn Saʿd: مصعب بن سعد بن أبي وقاص vs Hadith-KG id=7514: مصعب بن سعد بن مالك بن وهيب بن عبد مناف بن زهرة بن كلاب.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Zuhrī lineage match.",
        "chronologicalComparison": "Both record death year 103 AH; Hadith-KG id=7514: tabaka=3, iqama=المدينة, rank=ثقة.",
        "independentIdentifyingEvidence": "Exact match on name, lineage, and death year (103 AH).",
        "conflictingEvidence": None,
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان مصعب ثقة كثير الحديث", "classification": "TA'DIL (Ibn Saʿd direct statement before al-Wāqidī death date quote)"}
        ],
        "relationships": [],
        "notes": "Complete entry from printed p. 126.",
    },
    {
        "entryKey": "ibrahim_ibn_sad",
        "matchCategory": "PROBABLE",
        "rawiId": 822,
        "entryHeadingArabic": "إبراهيم بن سعد",
        "printedPage": "126",
        "scanIdxStart": 444,
        "scanIdxEnd": 444,
        "digitalPageOrLeaf": "scan_idx 444 (label 353)",
        "transcribedTextArabic": (
            "إبراهيم بن سعد ابن أبي وقاص بن أهيب بن عبد مناف بن زهرة وأمه زبراء يزعم بنوها أنها ابنة الحارث "
            "بن يعمر بن شراحيل بن عبد عوف بن مالك بن جناب بن قيس بن ثعلبة بن عكابة بن صعب بن علي بن بكر بن وائل "
            "وأنها أصيبت سباء وقد روى إبراهيم عن علي وكان إبراهيم ثقة كثير الحديث."
        ),
        "kunya": None,
        "nasab": "بن سعد بن أبي وقاص بن أهيب بن عبد مناف بن زهرة",
        "deathInfo": None,
        "nameComparison": "Ibn Saʿd: إبراهيم بن سعد بن أبي وقاص vs Hadith-KG id=822: إبراهيم بن سعد بن مالك بن وهيب بن عبد مناف بن زهرة بن كلاب.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Zuhrī lineage match.",
        "chronologicalComparison": "Hadith-KG id=822: death_year=101, tabaka=3, iqama=المدينة, rank=ثقة.",
        "independentIdentifyingEvidence": "Exact match as son of Saʿd ibn Abī Waqqāṣ.",
        "conflictingEvidence": None,
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان إبراهيم ثقة كثير الحديث", "classification": "TA'DIL (Ibn Saʿd direct statement)"}
        ],
        "relationships": [
            {"teacherRawiId": 5722, "exactWording": "وقد روى إبراهيم عن علي", "teacherLabel": "علي بن أبي طالب"}
        ],
        "notes": "Complete entry from printed p. 126.",
    },
    {
        "entryKey": "yahya_ibn_sad",
        "matchCategory": "PROBABLE",
        "rawiId": 8267,
        "entryHeadingArabic": "يحيى بن سعد",
        "printedPage": "126",
        "scanIdxStart": 444,
        "scanIdxEnd": 444,
        "digitalPageOrLeaf": "scan_idx 444 (label 353)",
        "transcribedTextArabic": "يحيى بن سعد ابن أبي وقاص بن أهيب بن عبد مناف بن زهرة.",
        "kunya": None,
        "nasab": "بن سعد بن أبي وقاص بن أهيب بن عبد مناف بن زهرة",
        "deathInfo": None,
        "nameComparison": "Ibn Saʿd: يحيى بن سعد بن أبي وقاص vs Hadith-KG id=8267: يحيى بن سعد بن مالك بن وهيب بن عبد مناف بن زهرة بن كلاب.",
        "kunyaComparison": None,
        "nasabComparison": "Exact Zuhrī lineage match.",
        "chronologicalComparison": "Hadith-KG id=8267: tabaka=3, rank=مجهول الحال.",
        "independentIdentifyingEvidence": "Exact name and lineage match as son of Saʿd ibn Abī Waqqāṣ.",
        "conflictingEvidence": None,
        "evaluations": [],
        "relationships": [],
        "notes": "Complete one-line entry on printed p. 126.",
    },
    {
        "entryKey": "ata_ibn_yasar",
        "matchCategory": "PROBABLE",
        "rawiId": 5640,
        "entryHeadingArabic": "عطاء بن يسار",
        "printedPage": "129–130",
        "scanIdxStart": 441,
        "scanIdxEnd": 440,
        "digitalPageOrLeaf": "scan_idx 441–440 (labels 350–349)",
        "transcribedTextArabic": (
            "عطاء بن يسار مولى ميمونة بنت الحارث الهلالية زوج رسول الله صلعم. "
            "وسمع عطاء بن يسار من أبي بن كعب وعبد الله بن مسعود وخوات بن جبير وأبي أيوب الأنصاري وأبي واقد الليثي "
            "وأبي رافع وعبد الله بن سلام وزيد بن خالد الجهني وأبي هريرة وأبي سعيد الخدري وابن عمر وعائشة وميمونة "
            "وأبي مالك الأشجعي وعبد الله بن عباس وكعب الأحبار وأبي عبد الله الصنابحي وأما مالك بن أنس فقال عطاء بن يسار "
            "عن عبد الله الصنابحي وكان ثقة كثير الحديث. "
            "حدثنا محمد بن سعد قال أنا محمد بن عمر قال أخبرني أسامة بن زيد بن أسلم عن أبيه قال توفي عطاء سنة ثلاث ومائة "
            "وهو ابن أربع وثمانين سنة قال غير محمد بن عمر توفي عطاء سنة أربع وتسعين وهو أشبه بالأمر وكان يكنى أبا محمد."
        ),
        "kunya": "أبو محمد",
        "nasab": "مولى ميمونة بنت الحارث الهلالية",
        "deathInfo": "سنة 94 هـ (أشبه بالأمر؛ وقال الواقدي عن أسامة بن زيد بن أسلم: سنة 103 هـ وهو ابن 84 سنة)",
        "nameComparison": "Ibn Saʿd: عطاء بن يسار مولى ميمونة بنت الحارث الهلالية vs Hadith-KG id=5640: عطاء بن يسار الهلالي (المدني).",
        "kunyaComparison": "Ibn Saʿd: أبو محمد; Hadith-KG kunya: null.",
        "nasabComparison": "Exact mawlā of Maymūnah bint al-Ḥārith al-Hilāliyyah.",
        "chronologicalComparison": "Ibn Saʿd prefers 94 AH ('وهو أشبه بالأمر'), exact match with Hadith-KG id=5640: death=94, birth=19, age=75, tabaka=2.",
        "independentIdentifyingEvidence": "Exact match on name, Hilālī walāʾ, Madīnah, and preferred death year 94 AH.",
        "conflictingEvidence": "Death-date variant inside entry: al-Wāqidī chain gives 103 AH (age 84), while 'غير محمد بن عمر' gives 94 AH (preferred by Ibn Saʿd).",
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان ثقة كثير الحديث", "classification": "TA'DIL (Ibn Saʿd direct statement)"}
        ],
        "relationships": [
            {"teacherRawiId": 396, "exactWording": "وسمع عطاء بن يسار من أبي بن كعب", "teacherLabel": "أبي بن كعب"},
            {"teacherRawiId": 5079, "exactWording": "وعبد الله بن مسعود", "teacherLabel": "عبد الله بن مسعود"},
            {"teacherRawiId": 2650, "exactWording": "وأبي أيوب الأنصاري", "teacherLabel": "أبو أيوب الأنصاري"},
            {"teacherRawiId": 6257, "exactWording": "وأبي واقد الليثي", "teacherLabel": "أبو واقد الليثي"},
            {"teacherRawiId": 3137, "exactWording": "وزيد بن خالد الجهني", "teacherLabel": "زيد بن خالد الجهني"},
            {"teacherRawiId": 4396, "exactWording": "وأبي هريرة", "teacherLabel": "أبو هريرة"},
            {"teacherRawiId": 3260, "exactWording": "وأبي سعيد الخدري", "teacherLabel": "أبو سعيد الخدري"},
            {"teacherRawiId": 4967, "exactWording": "وابن عمر", "teacherLabel": "عبد الله بن عمر"},
            {"teacherRawiId": 4049, "exactWording": "وعائشة", "teacherLabel": "عائشة بنت أبي بكر"},
            {"teacherRawiId": 7825, "exactWording": "وميمونة", "teacherLabel": "ميمونة بنت الحارث"},
            {"teacherRawiId": 4883, "exactWording": "وعبد الله بن عباس", "teacherLabel": "عبد الله بن عباس"},
        ],
        "notes": "Excerpt from pp. 129–130 omits the ʿUthaym ibn Nasṭās anecdote. AI visual transcription pending human review.",
    },
    {
        "entryKey": "sulayman_ibn_yasar",
        "matchCategory": "PROBABLE",
        "rawiId": 3634,
        "entryHeadingArabic": "سليمان بن يسار",
        "printedPage": "130",
        "scanIdxStart": 440,
        "scanIdxEnd": 440,
        "digitalPageOrLeaf": "scan_idx 440 (label 349)",
        "transcribedTextArabic": (
            "سليمان بن يسار مولى ميمونة بنت الحارث الهلالية زوج النبي صلعم ويقال إن سليمان نفسه كان مكاتبا لها. "
            "حدثنا محمد بن سعد قال أنا عبد الله بن إدريس ووكيع بن الجراح عن مالك بن أنس عن الزهري "
            "أن أبا عبد الرحمن سأل زيد بن ثابت قال وهو سليمان بن يسار وقال محمد بن عمر لم أر بين أصحابنا اختلافا "
            "أن سليمان كان يكنى أبا تراب وكان ينزل في بني حديلة وقد ولي سوق المدينة لعمر بن عبد العزيز وهو يومئذ "
            "والي المدينة للوليد بن عبد الملك وقد روى سليمان عن زيد بن ثابت وأبي واقد الليثي وأبي هريرة وابن عمر "
            "وعبيد الله وعبد الله ابني العباس وعائشة وأم سلمة وميمونة وعروة بن الزبير "
            "وكان ثقة عالما رفيعا فقيها كثير الحديث ومات سليمان بن يسار سنة سبع ومائة وهو ابن ثلاث وسبعين سنة "
            "وقال غير محمد بن عمر توفي سليمان سنة ثلاث ومائة في خلافة يزيد بن عبد الملك."
        ),
        "kunya": "أبو تراب (عن الواقدي) / أبو عبد الرحمن (عن الزهري)",
        "nasab": "مولى ميمونة بنت الحارث الهلالية",
        "deathInfo": "سنة 107 هـ وهو ابن 73 سنة (وقيل: 103 هـ في خلافة يزيد بن عبد الملك)",
        "nameComparison": "Ibn Saʿd: سليمان بن يسار مولى ميمونة بنت الحارث الهلالية vs Hadith-KG id=3634: سليمان بن يسار الهلالي (المدني).",
        "kunyaComparison": "Note variant kunyas on p. 130: al-Zuhrī reports 'أبو عبد الرحمن'; al-Wāqidī reports 'أبو تراب'.",
        "nasabComparison": "Exact Hilālī walāʾ match.",
        "chronologicalComparison": "Exact match: Ibn Saʿd d. 107 AH, age 73; Hadith-KG id=3634: birth=34, death=107, age=73, tabaka=3, iqama=المدينة.",
        "independentIdentifyingEvidence": "Exact match on name, Hilālī walāʾ, death year (107 AH), age (73), and Madīnan faqīh role.",
        "conflictingEvidence": "Death-date variant noted: 'غير محمد بن عمر' gives 103 AH. Evaluation sits in Muḥammad ibn ʿUmar's section — human reviewer should verify attribution (al-Wāqidī vs. Ibn Saʿd).",
        "evaluations": [
            {"criticKey": "waqidi", "text": "وكان ثقة عالما رفيعا فقيها كثير الحديث", "classification": "TA'DIL (follows 'وقال محمد بن عمر' — attributed conservatively pending human attribution review)"}
        ],
        "relationships": [
            {"teacherRawiId": 3131, "exactWording": "وقد روى سليمان عن زيد بن ثابت", "teacherLabel": "زيد بن ثابت"},
            {"teacherRawiId": 6257, "exactWording": "وأبي واقد الليثي", "teacherLabel": "أبو واقد الليثي"},
            {"teacherRawiId": 4396, "exactWording": "وأبي هريرة", "teacherLabel": "أبو هريرة"},
            {"teacherRawiId": 4967, "exactWording": "وابن عمر", "teacherLabel": "عبد الله بن عمر"},
            {"teacherRawiId": 5373, "exactWording": "وعبيد الله [بن العباس]", "teacherLabel": "عبيد الله بن عباس"},
            {"teacherRawiId": 4883, "exactWording": "وعبد الله ابني العباس", "teacherLabel": "عبد الله بن عباس"},
            {"teacherRawiId": 4049, "exactWording": "وعائشة", "teacherLabel": "عائشة بنت أبي بكر"},
            {"teacherRawiId": 8101, "exactWording": "وأم سلمة", "teacherLabel": "أم سلمة"},
            {"teacherRawiId": 7825, "exactWording": "وميمونة", "teacherLabel": "ميمونة بنت الحارث"},
            {"teacherRawiId": 5594, "exactWording": "وعروة بن الزبير", "teacherLabel": "عروة بن الزبير"},
        ],
        "notes": "Excerpt omits three short anecdotes on p. 130 (ʿĀʾishah dialogue, al-Ḥasan ibn Muḥammad quote, mustache report). Note spelling 'بني حديلة' directly from scan.",
    },
    {
        "entryKey": "abd_al_malik_ibn_yasar",
        "matchCategory": "PROBABLE",
        "rawiId": 5251,
        "entryHeadingArabic": "عبد الملك بن يسار",
        "printedPage": "131",
        "scanIdxStart": 439,
        "scanIdxEnd": 439,
        "digitalPageOrLeaf": "scan_idx 439 (label 348)",
        "transcribedTextArabic": (
            "عبد الملك بن يسار مات سنة عشر ومائة وقد روي عنه كانوا أربعة أخوة قد روي عنهم كلهم وكان قليل الحديث."
        ),
        "kunya": None,
        "nasab": "أخو عطاء وسليمان وعبد الله بني يسار الهلاليين",
        "deathInfo": "سنة 110 هـ",
        "nameComparison": "Ibn Saʿd: عبد الملك بن يسار (brother of ʿAṭāʾ, Sulaymān, ʿAbd Allāh) vs Hadith-KG id=5251: عبد الملك بن يسار الهلالي (المدني).",
        "kunyaComparison": None,
        "nasabComparison": "Exact Hilālī Madīnan brother of the three preceding entries.",
        "chronologicalComparison": "Exact death-year match: 110 AH in both Ibn Saʿd p. 131 and Hadith-KG id=5251 (tabaka=3, iqama=المدينة).",
        "independentIdentifyingEvidence": "Exact match on name, family grouping, Madīnah, and death year (110 AH).",
        "conflictingEvidence": None,
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان قليل الحديث", "classification": "TRANSMISSION_VOLUME_NOTE (Ibn Saʿd direct statement)"}
        ],
        "relationships": [],
        "notes": "Complete entry from printed p. 131.",
    },
    {
        "entryKey": "al_furafisa_ibn_umayr",
        "matchCategory": "PROBABLE",
        "rawiId": 1538,
        "entryHeadingArabic": "الفرافصة بن عمير",
        "printedPage": "131",
        "scanIdxStart": 439,
        "scanIdxEnd": 439,
        "digitalPageOrLeaf": "scan_idx 439 (label 348)",
        "transcribedTextArabic": (
            "الفرافصة بن عمير ابن شيبان بن سميع بن مسلمة بن عبيد بن ثعلبة بن الدول بن حنيفة بن لجيم "
            "بن صعب بن علي بن بكر بن وائل من ربيعة وكان حليفا لقريش وروى عن عثمان بن عفان."
        ),
        "kunya": None,
        "nasab": "بن عمير بن شيبان بن سميع بن مسلمة بن عبيد بن ثعلبة بن الدول بن حنيفة",
        "deathInfo": None,
        "nameComparison": "Ibn Saʿd: الفرافصة بن عمير بن شيبان ... الحنفي vs Hadith-KG id=1538: فرافصة بن عمير بن شيبان (الحنفي، المدني).",
        "kunyaComparison": None,
        "nasabComparison": "Exact lineage match (ʿUmayr ibn Shaybān, Ḥanafī).",
        "chronologicalComparison": "Hadith-KG id=1538: tabaka=2, iqama=اليمامة ، المدينة, rank=ثقة. Matches narrator from ʿUthmān ibn ʿAffān.",
        "independentIdentifyingEvidence": "Exact match on rare name + grandfather (Shaybān) + tribal nisba (Ḥanafī).",
        "conflictingEvidence": None,
        "evaluations": [],
        "relationships": [
            {"teacherRawiId": 5543, "exactWording": "وروى عن عثمان بن عفان", "teacherLabel": "عثمان بن عفان"}
        ],
        "notes": "Complete entry from printed p. 131.",
    },
    {
        "entryKey": "qabisa_ibn_dhuayb",
        "matchCategory": "PROBABLE",
        "rawiId": 6453,
        "entryHeadingArabic": "قبيصة بن ذؤيب",
        "printedPage": "131",
        "scanIdxStart": 439,
        "scanIdxEnd": 439,
        "digitalPageOrLeaf": "scan_idx 439 (label 348)",
        "transcribedTextArabic": (
            "قبيصة بن ذؤيب ابن حلحلة بن عمرو بن كليب بن أصرم بن عبد الله بن قمير بن حبشية بن سلول بن كعب "
            "بن عمرو من خزاعة ويكنى أبا إسحاق وسمع من عثمان بن عفان وله دار بالمدينة في التمارين في زقاق النقاشين "
            "وكان تحول إلى الشأم فكان آثر الناس عند عبد الملك بن مروان وكان على خاتم عبد الملك وكان البريد إليه "
            "فكان يقرأ الكتب إذا وردت ثم يدخلها على عبد الملك فيخبره بما فيها "
            "ومات قبيصة سنة ست وثمانين في خلافة عبد الملك بن مروان وكان لأبيه صحبة وكان ثقة مأمونا كثير الحديث."
        ),
        "kunya": "أبو إسحاق",
        "nasab": "بن ذؤيب بن حلحلة بن عمرو بن كليب ... من خزاعة",
        "deathInfo": "سنة 86 هـ في خلافة عبد الملك بن مروان",
        "nameComparison": "Ibn Saʿd: قبيصة بن ذؤيب بن حلحلة (الخزاعي) vs Hadith-KG id=6453: قبيصة بن ذؤيب بن حلحلة (الخزاعي، المديني).",
        "kunyaComparison": "Ibn Saʿd: أبو إسحاق.",
        "nasabComparison": "Exact match including grandfather Ḥalḥalah and Khuzāʿī nisba.",
        "chronologicalComparison": "MINOR CONFLICT: Ibn Saʿd records d. 86 AH (caliphate of ʿAbd al-Malik); Hadith-KG id=6453 records death_year=83, death_place=الشام, tabaka=2.",
        "independentIdentifyingEvidence": "Unique name, grandfather, nisba, and Madīnah→Shām movement match unambiguously.",
        "conflictingEvidence": "Death-year difference: Ibn Saʿd p. 131 = 86 AH vs Hadith-KG id=6453 = 83 AH.",
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان ثقة مأمونا كثير الحديث", "classification": "TA'DIL (Ibn Saʿd direct statement)"}
        ],
        "relationships": [
            {"teacherRawiId": 5543, "exactWording": "وسمع من عثمان بن عفان", "teacherLabel": "عثمان بن عفان"}
        ],
        "notes": "Complete entry from printed p. 131.",
    },
    {
        "entryKey": "abu_murra",
        "matchCategory": "PROBABLE",
        "rawiId": 8496,
        "entryHeadingArabic": "أبو مرة",
        "printedPage": "131–132",
        "scanIdxStart": 439,
        "scanIdxEnd": 438,
        "digitalPageOrLeaf": "scan_idx 439–438 (labels 348–347)",
        "transcribedTextArabic": (
            "أبو مرة مولى عقيل بن أبي طالب قال محمد بن عمر إنما هو مولى أم هانئ بنت أبي طالب "
            "ولكنه كان يلزم عقيلا فنسب إلى ولايته وكان شيخا قديما قد روى عن عثمان بن عفان "
            "وأبي هريرة وأبي واقد الليثي وكان ثقة قليل الحديث."
        ),
        "kunya": "أبو مرة",
        "nasab": "مولى عقيل بن أبي طالب (وقيل عن الواقدي: مولى أم هانئ بنت أبي طالب)",
        "deathInfo": None,
        "nameComparison": "Ibn Saʿd: أبو مرة مولى عقيل بن أبي طالب vs Hadith-KG id=8496: يزيد (nickname: يزيد مولى عقيل، الحجازي، المدني).",
        "kunyaComparison": "Ibn Saʿd gives only kunya أبو مرة (no ism); Hadith-KG gives only ism يزيد (no kunya) — requires human verification that both refer to the same narrator.",
        "nasabComparison": "Both identify him as mawlā of ʿAqīl ibn Abī Ṭālib.",
        "chronologicalComparison": "Hadith-KG id=8496: tabaka=3, iqama=الحجاز ، المدينة, rank=ثقة.",
        "independentIdentifyingEvidence": "Shared rare walāʾ 'مولى عقيل', Madīnan region, and matching reliability ('ثقة').",
        "conflictingEvidence": "Kunya-to-ism equivalence (أبو مرة = يزيد) is NOT stated on Ibn Saʿd pp. 131–132 and must be confirmed by a human scholar against another classical source (e.g. Tahdhīb al-Kamāl / al-Taqrīb).",
        "evaluations": [
            {"criticKey": "ibn_sad", "text": "وكان ثقة قليل الحديث", "classification": "TA'DIL (Ibn Saʿd; note precedes no new isnād after al-Wāqidī's walāʾ clarification — human check required)"}
        ],
        "relationships": [
            {"teacherRawiId": 5543, "exactWording": "قد روى عن عثمان بن عفان", "teacherLabel": "عثمان بن عفان"},
            {"teacherRawiId": 4396, "exactWording": "وأبي هريرة", "teacherLabel": "أبو هريرة"},
            {"teacherRawiId": 6257, "exactWording": "وأبي واقد الليثي", "teacherLabel": "أبو واقد الليثي"},
        ],
        "notes": "Complete entry across bottom of p. 131 and top of p. 132.",
    },
    {
        "entryKey": "urwa_ibn_al_zubayr",
        "matchCategory": "PROBABLE",
        "rawiId": 5594,
        "entryHeadingArabic": "عروة بن الزبير",
        "printedPage": "132–133",
        "scanIdxStart": 438,
        "scanIdxEnd": 437,
        "digitalPageOrLeaf": "scan_idx 438–437 (labels 347–346)",
        "transcribedTextArabic": (
            "عروة بن الزبير ابن العوام بن خويلد بن أسد بن عبد العزى بن قصي بن كلاب "
            "وأمه أسماء ابنة أبي بكر الصديق. "
            "قال محمد بن عمر وقد روى عروة عن أبيه وعن زيد بن ثابت وأسامة بن زيد وعبد الله بن الأرقم "
            "وأبي أيوب والنعمان بن بشير وأبي هريرة ومعاوية وعبد الله بن عمرو وعبد الله بن عمر وعبد الله بن عباس "
            "وعبد الله بن الزبير والمسور بن مخرمة وعائشة ومروان بن الحكم وزينب بنت أبي سلمة "
            "وعبد الرحمن بن عبد القاري وبشير بن أبي مسعود الأنصاري وزبيد بن الصلت ويحيى بن عبد الرحمن بن حاطب "
            "وجمهان مولى الأسلميين وكان ثقة كثير الحديث فقيها عالما مأمونا ثبتا."
        ),
        "kunya": None,
        "nasab": "بن الزبير بن العوام بن خويلد بن أسد بن عبد العزى بن قصي بن كلاب",
        "deathInfo": None,  # Not stated on pp. 132–133; entry continues on p. 134 (not yet inspected!)
        "nameComparison": "Ibn Saʿd: عروة بن الزبير بن العوام ... بن كلاب vs Hadith-KG id=5594: عروة بن الزبير بن العوام بن خويلد بن أسد بن عبد العزى بن قصي بن كلاب.",
        "kunyaComparison": None,
        "nasabComparison": "Exact 8-generation Asadī Qurashī lineage match.",
        "chronologicalComparison": "Hadith-KG id=5594: death_year=94, tabaka=3, profession=الفقيه, rank=ثقة فقيه مشهور. Note: Ibn Saʿd entry continues past p. 133 onto p. 134 (not yet scanned in this batch), so no death year is recorded from this excerpt.",
        "independentIdentifyingEvidence": "Exact 8-generation lineage match to one of the Seven Fuqahāʾ of Madīnah.",
        "conflictingEvidence": "Evaluation sits inside 'قال محمد بن عمر' [al-Wāqidī] section — attributed conservatively to al-Wāqidī pending human scholar review.",
        "evaluations": [
            {"criticKey": "waqidi", "text": "وكان ثقة كثير الحديث فقيها عالما مأمونا ثبتا", "classification": "TA'DIL (follows 'قال محمد بن عمر' teacher list — human review required to confirm critic attribution)"}
        ],
        "relationships": [
            {"teacherRawiId": 1427, "exactWording": "وقد روى عروة عن أبيه", "teacherLabel": "الزبير بن العوام"},
            {"teacherRawiId": 3131, "exactWording": "وعن زيد بن ثابت", "teacherLabel": "زيد بن ثابت"},
            {"teacherRawiId": 532, "exactWording": "وأسامة بن زيد", "teacherLabel": "أسامة بن زيد"},
            {"teacherRawiId": 4674, "exactWording": "وعبد الله بن الأرقم", "teacherLabel": "عبد الله بن الأرقم"},
            {"teacherRawiId": 2650, "exactWording": "وأبي أيوب", "teacherLabel": "أبو أيوب الأنصاري"},
            {"teacherRawiId": 1733, "exactWording": "والنعمان بن بشير", "teacherLabel": "النعمان بن بشير"},
            {"teacherRawiId": 4396, "exactWording": "وأبي هريرة", "teacherLabel": "أبو هريرة"},
            {"teacherRawiId": 7570, "exactWording": "ومعاوية", "teacherLabel": "معاوية بن أبي سفيان"},
            {"teacherRawiId": 4980, "exactWording": "وعبد الله بن عمرو", "teacherLabel": "عبد الله بن عمرو بن العاص"},
            {"teacherRawiId": 4967, "exactWording": "وعبد الله بن عمر", "teacherLabel": "عبد الله بن عمر"},
            {"teacherRawiId": 4883, "exactWording": "وعبد الله بن عباس", "teacherLabel": "عبد الله بن عباس"},
            {"teacherRawiId": 4697, "exactWording": "وعبد الله بن الزبير", "teacherLabel": "عبد الله بن الزبير"},
            {"teacherRawiId": 1634, "exactWording": "والمسور بن مخرمة", "teacherLabel": "المسور بن مخرمة"},
            {"teacherRawiId": 4049, "exactWording": "وعائشة", "teacherLabel": "عائشة بنت أبي بكر"},
            {"teacherRawiId": 7399, "exactWording": "ومروان بن الحكم", "teacherLabel": "مروان بن الحكم"},
            {"teacherRawiId": 4407, "exactWording": "وعبد الرحمن بن عبد القاري", "teacherLabel": "عبد الرحمن بن عبد القاري"},
            {"teacherRawiId": 1896, "exactWording": "وبشير بن أبي مسعود الأنصاري", "teacherLabel": "بشير بن أبي مسعود الأنصاري"},
            {"teacherRawiId": 40024, "exactWording": "وزبيد بن الصلت", "teacherLabel": "زبيد بن الصلت"},
            {"teacherRawiId": 8290, "exactWording": "ويحيى بن عبد الرحمن بن حاطب", "teacherLabel": "يحيى بن عبد الرحمن بن حاطب"},
            {"teacherRawiId": 2171, "exactWording": "وجمهان مولى الأسلميين", "teacherLabel": "جمهان الأسلمي"},
        ],
        "notes": "Partial entry spanning bottom of p. 132 and p. 133 (continues onto p. 134, not yet fetched). Excerpt omits children list and later anecdotes on p. 133. Zaynab bint Abī Salamah had 0 direct Hadith-KG hits so no relationship row created for her.",
    },

    # --- 2 AMBIGUOUS / CONFLICTING ENTRIES (real Hadith-KG candidates, flagged NOT matched) ---
    {
        "entryKey": "ibrahim_ibn_nuaym",
        "matchCategory": "AMBIGUOUS",
        "rawiId": 59415,
        "entryHeadingArabic": "إبراهيم بن نعيم",
        "printedPage": "127",
        "scanIdxStart": 443,
        "scanIdxEnd": 443,
        "digitalPageOrLeaf": "scan_idx 443 (label 352)",
        "transcribedTextArabic": (
            "إبراهيم بن نعيم النحام بن عبد الله بن أسيد بن عبد بن عوف بن عبيد بن عويج بن عدي بن كعب "
            "وأمه زينب بنت حنظلة بن قسامة من قيس بن عبيد بن طريف بن مالك بن جدعاء بن ذهل بن رومان من طيء. "
            "وكان إبراهيم بن نعيم أحد الرؤس يوم الحرة وقتل يومئذ في ذي الحجة سنة ثلاث وستين."
        ),
        "kunya": None,
        "nasab": "النحام بن عبد الله بن أسيد ... بن عدي بن كعب",
        "deathInfo": "قتل يوم الحرة في ذي الحجة سنة 63 هـ",
        "nameComparison": "Ibn Saʿd: إبراهيم بن نعيم [بن] النحام (العدوي) vs Hadith-KG id=59415: إبراهيم بن نعيم بن النحام (العدوي، الحجازي).",
        "kunyaComparison": None,
        "nasabComparison": "Both ʿAdawī (Banū ʿAdī) and tied to al-Naḥḥām.",
        "chronologicalComparison": "SEVERE CONFLICT: Ibn Saʿd states he was killed at al-Ḥarrah in Dhū al-Ḥijjah 63 AH (2nd/3rd tabaqa); Hadith-KG id=59415 assigns tabaka=10 with no death year!",
        "independentIdentifyingEvidence": "Shared rare name + ʿAdawī nisba suggest possible same person with a Hadith-KG tabaka error, OR a later homonym.",
        "conflictingEvidence": "tabaka=10 in Hadith-KG id=59415 conflicts directly with death at al-Ḥarrah (63 AH) in Ibn Saʿd Vol. 5 p. 127. Blocked from verification until human scholar resolves.",
        "evaluations": [],
        "relationships": [],
        "notes": "Excerpt from p. 127 omits the Usāmah ibn Zayd marriage anecdote and Marwān ibn al-Ḥakam quote.",
    },
    {
        "entryKey": "abd_allah_ibn_yasar",
        "matchCategory": "AMBIGUOUS",
        "rawiId": 4615,  # Primary candidate recorded purely as AMBIGUOUS review target (10 hits exist!)
        "entryHeadingArabic": "عبد الله بن يسار",
        "printedPage": "130",
        "scanIdxStart": 440,
        "scanIdxEnd": 440,
        "digitalPageOrLeaf": "scan_idx 440 (label 349)",
        "transcribedTextArabic": (
            "عبد الله بن يسار مولى ميمونة بنت الحارث الهلالية زوج النبي صلعم وقد روي عنه أيضا وكان قليل الحديث."
        ),
        "kunya": None,
        "nasab": "مولى ميمونة بنت الحارث الهلالية",
        "deathInfo": None,
        "nameComparison": "Ibn Saʿd: عبد الله بن يسار مولى ميمونة بنت الحارث الهلالية vs 10 Hadith-KG rows named 'عبد الله بن يسار' (ids 4615 البهي, 4653 الثقفي, 5169 الجهني, 5170 الكوفي, 5171 المكي, 23427 الأنصاري, etc.).",
        "kunyaComparison": None,
        "nasabComparison": "NONE of the 10 Hadith-KG 'عبد الله بن يسار' rows carries the nisba الهلالي or walāʾ to ميمونة بنت الحارث.",
        "chronologicalComparison": "Multiple tabaka=3 candidates exist with conflicting death dates and locations (Kūfah, Makkah, Madīnah).",
        "independentIdentifyingEvidence": None,
        "conflictingEvidence": "10 ambiguous homonyms in Hadith-KG; none unambiguously verified as مَولى ميمونة. Strictly rejected from linking without external scholarly verification.",
        "evaluations": [],
        "relationships": [],
        "notes": "Complete entry from printed p. 130. Recorded under id=4615 strictly as an AMBIGUOUS negative-review example; zero biography/evaluation rows attached to any rawi_id.",
    },

    # --- 7 UNMATCHED / REJECTED ENTRIES (no reliable Hadith-KG rawi_id; rawiId=null passages only) ---
    {
        "entryKey": "yaqub_ibn_talha",
        "matchCategory": "UNMATCHED",
        "rawiId": None,
        "entryHeadingArabic": "يعقوب بن طلحة",
        "printedPage": "122–123",
        "scanIdxStart": 448,
        "scanIdxEnd": 447,
        "digitalPageOrLeaf": "scan_idx 448–447 (labels 357–356)",
        "transcribedTextArabic": (
            "يعقوب بن طلحة ابن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم بن مرة "
            "وأمه أم أبان بنت عتبة بن ربيعة بن عبد شمس بن عبد مناف بن قصي. "
            "وكان يعقوب سخيا جوادا وقتل يوم الحرة في ذي الحجة سنة ثلاث وستين."
        ),
        "reason": "0 direct Hadith-KG hits for يعقوب بن طلحة بن عبيد الله.",
    },
    {
        "entryKey": "zakariya_ibn_talha",
        "matchCategory": "UNMATCHED",
        "rawiId": None,
        "entryHeadingArabic": "زكرياء بن طلحة",
        "printedPage": "123",
        "scanIdxStart": 447,
        "scanIdxEnd": 447,
        "digitalPageOrLeaf": "scan_idx 447 (label 356)",
        "transcribedTextArabic": (
            "زكرياء بن طلحة ابن عبيد الله بن عثمان بن عمرو بن كعب بن سعد بن تيم "
            "وأمه أم كلثوم بنت أبي بكر الصديق وأمها حبيبة بنت خارجة بن زيد بن أبي زهير من الأنصار من بني الحارث بن الخزرج."
        ),
        "reason": "0 direct Hadith-KG hits for زكرياء بن طلحة بن عبيد الله.",
    },
    {
        "entryKey": "amr_ibn_sad",
        "matchCategory": "UNMATCHED",
        "rawiId": None,
        "entryHeadingArabic": "عمرو بن سعد",
        "printedPage": "125",
        "scanIdxStart": 445,
        "scanIdxEnd": 445,
        "digitalPageOrLeaf": "scan_idx 445 (label 354)",
        "transcribedTextArabic": (
            "عمرو بن سعد ابن أبي وقاص بن أهيب بن عبد مناف بن زهرة وأمه سلمى بنت خصفة بن ثقف "
            "بن ربيعة بن تيم اللات بن ثعلبة بن عكابة من ربيعة قتل يوم الحرة في ذي الحجة سنة ثلاث وستين."
        ),
        "reason": "0 direct Hadith-KG hits for عمرو بن سعد بن أبي وقاص.",
    },
    {
        "entryKey": "abu_ghatafan_ibn_tarif",
        "matchCategory": "UNMATCHED",
        "rawiId": None,
        "entryHeadingArabic": "أبو غطفان بن طريف",
        "printedPage": "131",
        "scanIdxStart": 439,
        "scanIdxEnd": 439,
        "digitalPageOrLeaf": "scan_idx 439 (label 348)",
        "transcribedTextArabic": (
            "أبو غطفان بن طريف المري من بني عصيم دهمان بن عوف بن سعد بن ذبيان "
            "وكان أبو غطفان قد لزم عثمان وكتب له وكتب أيضا لمروان وكان قليل الحديث "
            "وكانت له دار بالمدينة بالثنية عند دار عمر بن عبد العزيز."
        ),
        "reason": "0 direct Hadith-KG hits for أبو غطفان بن طريف.",
    },
    {
        "entryKey": "jafar_ibn_abd_allah_ibn_buhayna",
        "matchCategory": "UNMATCHED",
        "rawiId": None,
        "entryHeadingArabic": "جعفر بن عبد الله",
        "printedPage": "132",
        "scanIdxStart": 438,
        "scanIdxEnd": 438,
        "digitalPageOrLeaf": "scan_idx 438 (label 347)",
        "transcribedTextArabic": (
            "جعفر بن عبد الله ابن بحينة وبحينة هي أم عبد الله وهي بنت الأرت وهو الحارث بن المطلب "
            "بن عبد مناف بن قصي أبو مالك الأزدي وكان حليفا لبني المطلب "
            "وقتل جعفر بن عبد الله يوم الحرة في ذي الحجة سنة ثلاث وستين."
        ),
        "reason": "20 Hadith-KG entries named جعفر بن عبد الله, none matching ابن بحينة / killed at al-Ḥarrah 63 AH.",
    },
    {
        "entryKey": "abd_allah_ibn_utba_ibn_ghazwan",
        "matchCategory": "UNMATCHED",
        "rawiId": None,
        "entryHeadingArabic": "عبد الله بن عتبة",
        "printedPage": "132",
        "scanIdxStart": 438,
        "scanIdxEnd": 438,
        "digitalPageOrLeaf": "scan_idx 438 (label 347)",
        "transcribedTextArabic": (
            "عبد الله بن عتبة ابن غزوان بن جابر بن نسيب بن وهيب بن زيد بن مالك بن عبد عوف بن الحارث "
            "بن مازن بن منصور بن عكرمة بن خصفة بن قيس بن عيلان بن مضر "
            "وقتل عبد الله بن عتبة يوم الحرة في ذي الحجة سنة ثلاث وستين."
        ),
        "reason": "No Hadith-KG hit for ابن غزوان. Strictly NOT confused with عبد الله بن عتبة بن مسعود (id=4938, d. 74 AH).",
    },
    {
        "entryKey": "al_walid_ibn_abi_al_walid",
        "matchCategory": "UNMATCHED",
        "rawiId": None,
        "entryHeadingArabic": "الوليد بن أبي الوليد",
        "printedPage": "132",
        "scanIdxStart": 438,
        "scanIdxEnd": 438,
        "digitalPageOrLeaf": "scan_idx 438 (label 347)",
        "transcribedTextArabic": "الوليد بن أبي الوليد مولى عثمان بن عفان سمع من عثمان بن عفان رحمه الله.",
        "reason": "0 direct Hadith-KG hits (only later narrators id=6874 محمد بن الوليد بن أبي الوليد d. 252 and id=9682 أحمد بن الوليد بن أبي الوليد d. 273 appear).",
    },
]

# Verify every cited rawi_id actually exists in hadith_kg_rawis.json!
with open("rijal_evaluation/hadith_kg_rawis.json", "r", encoding="utf-8") as f:
    raw_kg = json.load(f)
kg_items = raw_kg if isinstance(raw_kg, list) else raw_kg.get("rawis", raw_kg.get("data", []))
kg_ids = {it.get("id") for it in kg_items}

referenced_ids = set()
for e in RAW_ENTRIES:
    if e.get("rawiId") is not None:
        referenced_ids.add(e["rawiId"])
    for rel in e.get("relationships", []):
        referenced_ids.add(rel["teacherRawiId"])
missing_ids = referenced_ids - kg_ids
assert not missing_ids, f"FATAL: rawi_ids missing from hadith_kg_rawis.json: {missing_ids}"

# Compute SHA-256 digests and build final structured entries
entries_out = []
counts = {
    "totalEntries": 0,
    "probable": 0,
    "ambiguous": 0,
    "unmatched": 0,
    "biographies": 0,
    "evaluations": 0,
    "relationships": 0,
    "distinctPrimaryRawiIds": set(),
    "distinctRelationshipRawiIds": set(),
}

for e in RAW_ENTRIES:
    digest = sha256_utf8(e["transcribedTextArabic"])
    rec = dict(e)
    rec["sourceKey"] = "wellcome_ibnsad_v5_1905"
    rec["volume"] = "5"
    rec["pageUrl"] = iiif_url(e["scanIdxStart"])
    rec["sha256Utf8"] = digest
    rec["transcriptionStatus"] = "AI_VISUAL_INSPECTION_PENDING_HUMAN_REVIEW"
    rec["humanVerificationStatus"] = "UNVERIFIED"
    rec["reviewer"] = "AI Visual Inspection of Wellcome IIIF Scan (Pending Human Scholarly Review)"
    rec["verificationMethod"] = "AI_IMAGE_INSPECTION_OF_IIIF_SCAN"
    rec["approvalStatus"] = "PENDING"
    entries_out.append(rec)

    counts["totalEntries"] += 1
    cat = e["matchCategory"]
    if cat == "PROBABLE":
        counts["probable"] += 1
        counts["biographies"] += 1
        counts["distinctPrimaryRawiIds"].add(e["rawiId"])
        counts["evaluations"] += len(e.get("evaluations", []))
        counts["relationships"] += len(e.get("relationships", []))
        for rel in e.get("relationships", []):
            counts["distinctRelationshipRawiIds"].add(rel["teacherRawiId"])
    elif cat == "AMBIGUOUS":
        counts["ambiguous"] += 1
    else:
        counts["unmatched"] += 1

summary_stats = {
    "totalEntriesAcquired": counts["totalEntries"],
    "probableMatchedPendingHumanReview": counts["probable"],
    "ambiguousConflictingPendingHumanReview": counts["ambiguous"],
    "unmatchedNoReliableHadithKgId": counts["unmatched"],
    "stagedBiographiesUnderReview": counts["biographies"],
    "stagedEvaluationsPending": counts["evaluations"],
    "stagedRelationshipsPending": counts["relationships"],
    "distinctMatchedPrimaryRawiIds": len(counts["distinctPrimaryRawiIds"]),
    "distinctReferencedRawiIdsIncludingTeachers": len(counts["distinctPrimaryRawiIds"] | counts["distinctRelationshipRawiIds"]),
    "humanVerifiedAuthoritativeRecords": 0,
    "verifiedAndPopulatedCount": 0,
    "note": "Zero records are marked VERIFIED or APPROVED because AI visual inspection is NOT human scholarly verification. All acquired rows are staged safely outside authoritative getVerified* queries.",
}

rights_doc = {
    "generatedDate": "2026-12-31",
    "stage": "Stage 6 — Classical Rijāl Source Acquisition, Rights Clearance & First Scholarly Database Population",
    "newlyClearedSources": CLEARED_SOURCES,
    "originalCanonicalSourcesBlocked": BLOCKED_CANONICAL_SOURCES,
    "auditedSecondaryDatasets": AUDITED_SECONDARY_DATASETS,
}

pilot_doc = {
    "schemaVersion": "1.0",
    "generatedDate": "2026-12-31",
    "sourceKey": "wellcome_ibnsad_v5_1905",
    "sourceRightsStatus": "CLEARED (Wellcome Collection PDM 1.0)",
    "verificationPolicy": (
        "All passages were visually transcribed directly from high-resolution Wellcome Collection "
        "IIIF scan JPGs (NOT raw OCR). Because AI inspection is NOT human scholarly verification, "
        "every record is staged with humanVerificationStatus=UNVERIFIED, approvalStatus=PENDING, "
        "verificationStatus=UNDER_REVIEW/PENDING, and reviewOutcome=PROBABLE/AMBIGUOUS. "
        "Zero records are promoted to VERIFIED or APPROVED."
    ),
    "summary": summary_stats,
    "critics": CRITICS,
    "entries": entries_out,
}

asset_doc = {
    "schemaVersion": "1.0",
    "generatedDate": "2026-12-31",
    "sources": CLEARED_SOURCES,
    "critics": CRITICS,
    "entries": entries_out,
}

with open(OUT_DIR / "source_rights_clearance.json", "w", encoding="utf-8") as f:
    json.dump(rights_doc, f, ensure_ascii=False, indent=2)

with open(OUT_DIR / "wellcome_ibnsad_v5_pilot_entries.json", "w", encoding="utf-8") as f:
    json.dump(pilot_doc, f, ensure_ascii=False, indent=2)

with open(ASSET_DIR / "wellcome_pdm_pilot_v1.json", "w", encoding="utf-8") as f:
    json.dump(asset_doc, f, ensure_ascii=False, indent=2)

print("SUCCESS! Summary:", json.dumps(summary_stats, ensure_ascii=False, indent=2))
print("All", len(referenced_ids), "referenced Hadith-KG rawi_ids verified in hadith_kg_rawis.json.")
