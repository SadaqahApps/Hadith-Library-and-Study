# Project Handover Document — SadaqahApps Hadith Library

**Target Platform:** Google AI Studio Build (Cloud Android Container)  
**LLM Target:** Gemini Flash  
**Application Title:** Hadith Library (مكتبة الحديث الشريف)  
**Handover Date:** December 30, 2026  
**Document File:** `/Project_handover.md`

---

## 1. Project Verification Matrix

The components of this repository have been inspected directly from code, database schemas, test logs, and evaluation manifests. Every subsystem is classified into one of five rigorous operational states:

| Category | Subsystem / Component | Implementation & Verification Evidence |
|---|---|---|
| **1. Implemented and Verified** | Core Hadith Reader & Collections UI | `CollectionListScreen.kt`, `HadithReaderScreen.kt`, `HadithEntity.kt`, `HadithDao.kt`. Hierarchical browsing across collections, books, and chapters is fully functional. |
| **1. Implemented and Verified** | Search & Arabic Text Normalization | `ArabicTextNormalizer.kt`, `ArabicTextNormalizerTest.kt`. Diacritic removal, alef/hamza unification, and ta-marbuta normalization verified by automated tests. |
| **1. Implemented and Verified** | Study Tools (Bookmarks, Notes, Quizzes) | `StudyEntities.kt`, `StudyDao.kt`, `StudyCentreScreen.kt`, `VerifiedQuizGeneratorTest.kt`. Verified quizzes use deterministic questions grounded in source data. |
| **1. Implemented and Verified** | Primary Room Database (`HadithDatabase`) | `HadithDatabase.kt` (version 2, `sadaqahapps_hadith_library.db`). Schema verified via `schemas/.../HadithDatabase/2.json`. |
| **1. Implemented and Verified** | Advanced Studies Section 1: Search Hadiths | `SearchHadithsScreen.kt`, `AdvancedStudiesRepository.searchHadiths()`. Indexed collection filtering, text search, inline isnad expansion, and navigation. |
| **1. Implemented and Verified** | Advanced Studies Section 2: Search Narrators | `SearchNarratorsScreen.kt`, `NarratorProfileScreen.kt`, `NarratorIdentityGuards.kt`. Ambiguous homonym warning banners, rawi_id lookups, and honest missing data disclosures. |
| **1. Implemented and Verified** | Advanced Studies Section 3: Explore Sanads | `SanadExplorerScreen.kt`, `SanadPalette.kt`, `ArabicOrdinals.kt`. Preserves compiler-to-prophet ordering (`pos ASC`), consistent narrator node coloring, and hadith jump-out. |
| **1. Implemented and Verified** | Hadith-KG Remote HTTP Range Engine | `HadithKgOnlineClient.kt`, `HadithKgFts5AndOnlineSearchTest.kt`. B-tree search and FTS5 traversal over partial HTTP range requests without downloading the 1.6 GB database. |
| **1. Implemented and Verified** | Supplementary Database Architecture (Stage 3) | `RijalDatabase.kt`, `RijalEntities.kt`, `RijalDao.kt`, `RijalSupplementRepository.kt`. Complete Room schema (`rijal_supplement.db`, version 1) with 9 entities, DAO, and initial 8 source registry entries. |
| **1. Implemented and Verified** | Verification & Safeguard Test Suites | `NarratorIdentityAndIntegrityTest.kt`, `AdvancedStudiesHelpersTest.kt`, `RijalSupplementDatabaseTest.kt`. All 14 mandatory scholarly integrity tests pass. |
| **2. Implemented but Not Fully Verified** | Direct Local 1.6 GB SQLite Offline Ingestion | `HadithKgExternalSqliteReader.kt`, `HadithKgImporter.kt`. Implemented and verified for partial extracts and schema reading; complete 1.6 GB ingestion on a constrained device depends on device storage and RAM. |
| **3. Planned but Not Implemented** | Full Classical Arabic Biographies Ingestion | `RijalBiography` table exists in `rijal_supplement.db`, but actual text ingestion is deliberately deferred until individual classical edition licenses and transcriptions are cleared. |
| **3. Planned but Not Implemented** | Supplementary UI Overlay in Narrator Profile | `NarratorProfileScreen.kt` currently reads Hadith-KG exclusively. Connecting `RijalSupplementRepository` queries to display classical biographies and teacher/student lists is prepared in repository methods but not wired to Compose UI. |
| **4. Investigated and Rejected** | Automated External Narrator Cross-Linking | Investigated across Itqan, AR-Sanad, and SemanticHadith. Rejected due to divergent numeric IDs, conflated homonyms, and lack of editorial provenance. |
| **4. Investigated and Rejected** | Raw OCR Ingestion from Archive.org / Bibliotheca Alexandrina | Investigated on 100 narrators. Rejected due to severe OCR corruption (31.3% character error in lithographs, dropped negative particles altering theological rulings). |
| **4. Investigated and Rejected** | Direct Bundling of ACO PDFs in APK | Investigated against NYU ACO terms. Rejected because ACO states only a "belief" of public domain without third-party redistribution grants (`CC0`/`PDM`). |
| **5. Unknown / Requiring Confirmation** | Git Commit Hash & Origin Remote | Container runtime lacks a `.git` directory (`git status` reports fatal error). Git history must be confirmed from the host AI Studio environment. |

---

## 2. Project Identity and Technical Architecture

### 2.1 Identity & Metadata
- **Project Name:** Hadith Library (Android)
- **AI Studio Applet ID:** `948c16ab-fe2b-478c-b670-3291852a79aa`
- **Application ID:** `com.aistudio.hadithlibrary.sqhmka`
- **Package Name / Namespace:** `com.sadaqahapps.hadithlibrary`
- **App Version:** `1.0.0` (Version Code: `1`)
- **Metadata Identity:** Synchronized between `/metadata.json` and `res/values/strings.xml` (`app_name = "Hadith Library"`).

### 2.2 Toolchain & Dependencies
- **Kotlin Version:** `2.4.21` (configured in `gradle/libs.versions.toml`)
- **Android Gradle Plugin (AGP):** `9.1.1`
- **Kotlin Symbol Processing (KSP):** `2.3.14`
- **Compile SDK:** `36` (Android 15 / Vanilla Ice Cream)
- **Target SDK:** `36`
- **Minimum SDK:** `26` (Android 8.0 Oreo)
- **Java Toolchain:** Java 17
- **UI Framework:** Jetpack Compose with Material Design 3 (`composeBom = "2024.09.00"`)
- **Navigation:** Navigation Compose (`2.8.9`)
- **Persistence:** Room Database (`2.7.0`) with KSP code generation and Room KTX
- **Serialization:** `kotlinx.serialization.json` (`1.8.1`)
- **Coroutines:** `kotlinx.coroutines.android` (`1.10.2`)
- **Testing:** JUnit 4 (`4.13.2`), `androidx.room.testing` (`2.7.0`), `androidx.test.ext.junit` (`1.2.1`)

### 2.3 Build and Verification Commands
- **Compile Applet:** `compile_applet` (AI Studio Tool) or `./gradlew assembleDebug`
- **Execute Unit & Integrity Tests:** `./gradlew :app:testDebugUnitTest --rerun-tasks`
- **Lint Check:** `lint_applet` (used sparingly per guidelines)

### 2.4 Directory Structure
```
/
├── app/
│   ├── build.gradle.kts
│   ├── schemas/
│   │   ├── com.sadaqahapps.hadithlibrary.data.local.HadithDatabase/
│   │   │   ├── 1.json
│   │   │   └── 2.json
│   │   └── com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase/
│   │       └── 1.json
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/sadaqahapps/hadithlibrary/
│       │   │   ├── HadithLibraryApp.kt
│       │   │   ├── MainActivity.kt
│       │   │   ├── data/
│       │   │   │   ├── importexport/
│       │   │   │   ├── kg/
│       │   │   │   │   ├── ArabicOrdinals.kt
│       │   │   │   │   ├── HadithKgExternalSqliteReader.kt
│       │   │   │   │   ├── HadithKgImporter.kt
│       │   │   │   │   ├── NarratorIdentityGuards.kt
│       │   │   │   │   └── remote/
│       │   │   │   │       ├── ByteRangeSource.kt
│       │   │   │   │       ├── HadithKgOnlineClient.kt
│       │   │   │   │       └── SqliteBTreeReader.kt
│       │   │   │   ├── local/
│       │   │   │   │   ├── HadithDatabase.kt
│       │   │   │   │   ├── dao/
│       │   │   │   │   │   ├── HadithDao.kt
│       │   │   │   │   │   ├── HadithKgDao.kt
│       │   │   │   │   │   └── StudyDao.kt
│       │   │   │   │   ├── entity/
│       │   │   │   │   │   ├── BookAndChapterEntity.kt
│       │   │   │   │   │   ├── CollectionEntity.kt
│       │   │   │   │   │   ├── HadithEntity.kt
│       │   │   │   │   │   ├── HadithKgEntities.kt
│       │   │   │   │   │   ├── ProgressAndPreferencesEntities.kt
│       │   │   │   │   │   └── StudyEntities.kt
│       │   │   │   │   ├── model/
│       │   │   │   │   │   ├── HadithDisplayModels.kt
│       │   │   │   │   │   └── HadithKgModels.kt
│       │   │   │   │   └── rijal/
│       │   │   │   │       ├── RijalDatabase.kt
│       │   │   │   │       ├── dao/RijalDao.kt
│       │   │   │   │       ├── entity/RijalEntities.kt
│       │   │   │   │       ├── model/RijalEnums.kt
│       │   │   │   │       └── repository/RijalSupplementRepository.kt
│       │   │   │   ├── repository/
│       │   │   │   │   ├── AdvancedStudiesRepository.kt
│       │   │   │   │   └── HadithRepository.kt
│       │   │   │   └── search/
│       │   │   │       └── ArabicTextNormalizer.kt
│       │   │   └── ui/
│       │   │       ├── navigation/NavRoutes.kt
│       │   │       ├── screens/
│       │   │       │   ├── advanced/
│       │   │       │   │   ├── AdvancedStudiesComponents.kt
│       │   │       │   │   ├── AdvancedStudiesHomeScreen.kt
│       │   │       │   │   ├── NarratorProfileScreen.kt
│       │   │       │   │   ├── SanadExplorerScreen.kt
│       │   │       │   │   ├── SanadPalette.kt
│       │   │       │   │   ├── SearchHadithsScreen.kt
│       │   │       │   │   └── SearchNarratorsScreen.kt
│       │   │       │   ├── collection/
│       │   │       │   ├── reader/
│       │   │       │   ├── search/
│       │   │       │   ├── settings/
│       │   │       │   └── study/
│       │   │       └── theme/
│       │   └── res/
│       └── test/java/com/sadaqahapps/hadithlibrary/
│           ├── AdvancedStudiesHelpersTest.kt
│           ├── ArabicTextNormalizerTest.kt
│           ├── HadithKgFts5AndOnlineSearchTest.kt
│           ├── NarratorIdentityAndIntegrityTest.kt
│           ├── RijalSupplementDatabaseTest.kt
│           ├── SqliteFormatAndBTreeTest.kt
│           └── VerifiedQuizGeneratorTest.kt
├── gradle/
│   └── libs.versions.toml
├── rijal_evaluation/
│   ├── aco_audit/
│   ├── classical_source_pilot/
│   ├── hadith_kg_schema.json
│   ├── itqan/
│   ├── openiti/
│   └── cross_reference_evaluation.json
├── metadata.json
├── README.md
└── settings.gradle.kts
```

---

## 3. Hadith-KG Database — Authoritative Foundation

### 3.1 Overview and Source Provenance
The application's advanced hadith research foundation is built directly upon the **Al-Jāmiʿ Hadith Knowledge Graph** (`hadith-kg.db`), created by Emad Jumaah and distributed under CC-BY-4.0. The full database is ~1.6 GB in SQLite format.

### 3.2 Authoritative Schema Structure
Verified directly from `/rijal_evaluation/hadith_kg_schema.json`:

1. **`books` (425 rows):**
   - Columns: `id` (PK), `name` (TEXT), `author_no` (INT), `author_name` (TEXT), `author_death_year` (INT), `city` (TEXT), `dar` (TEXT), `tabaa` (TEXT), `tasnif_no` (INT), `tasnif` (TEXT), `hadith_qty` (INT).
2. **`rawis` (49,844 rows):**
   - Columns: `id` (PK), `name` (TEXT), `nickname` (TEXT), `rank_no` (INT), `rank` (TEXT), `tabaka` (INT), `is_bukhari` (INT), `is_muslim` (INT), `has_ikhtilat` (INT), `has_tadlis` (INT), `riwaya_qty` (INT), `birth_year` (INT), `birth_year_raw` (TEXT), `death_year` (INT), `death_year_raw` (TEXT), `age_raw` (TEXT), `profession` (TEXT), `nasab` (TEXT), `iqama` (TEXT), `death_place` (TEXT), `is_stub` (INT DEFAULT 0).
3. **`alems` (1,015 rows):**
   - Columns: `id` (PK), `name` (TEXT), `nickname` (TEXT), `shuhra` (TEXT), `laqab` (TEXT), `tabaka` (INT), `death_year` (INT), `rank_no` (INT), `rank` (TEXT), `aqwal_qty` (INT), `notes` (TEXT).
4. **`aqwal` (127,863 rows):**
   - Columns: `id` (PK), `alem_id` (INT REFERENCES `alems(id)`), `rawi_id` (INT REFERENCES `rawis(id)`), `qawl` (TEXT).
5. **`hadiths` (715,790 rows):**
   - Columns: `id` (PK), `book_id` (INT REFERENCES `books(id)`), `no_inbook` (INT), `page_no` (INT), `type_no` (INT), `type` (TEXT), `matn_no` (INT), `matn` (TEXT), `group_id` (INT), `takhrij` (INT), `taraf_nass` (TEXT), `nass` (TEXT), `matn_start` (INT), `matn_end` (INT).
6. **`sanads` (577,024 rows):**
   - Columns: `id` (PK), `hadith_id` (INT REFERENCES `hadiths(id)`), `matn_no` (INT), `matn` (TEXT), `hukum` (TEXT), `group_id` (INT), `takhrij` (INT), `max_rank` (INT), `length` (INT).
7. **`sanad_rawis` (4,414,211 rows):**
   - Composite PK: `(sanad_id, pos)` WITHOUT ROWID.
   - Columns: `sanad_id` (INT REFERENCES `sanads(id)`), `pos` (INT, 0 = compiler ascending toward the Prophet ﷺ), `rawi_id` (INT REFERENCES `rawis(id)`).
8. **`hadith_rawis` (3,339,040 rows):**
   - Composite PK: `(hadith_id, seq)` WITHOUT ROWID.
   - Columns: `hadith_id` (INT REFERENCES `hadiths(id)`), `seq` (INT), `rawi_id` (INT), `start` (INT), `end` (INT).
9. **`tarafs` & `meaning_groups`:**
   - Canonical opening phrases and semantic clusters linking hadiths of identical meaning.
10. **`topics` & `group_embedding`:**
    - Thematic tree hierarchy and float32 embedding vectors for meaning groups.

### 3.3 Authoritative B-Tree Indexes
- `idx_hadiths_book ON hadiths(book_id, no_inbook)`
- `idx_hadiths_group ON hadiths(group_id)`
- `idx_hadiths_takhrij ON hadiths(takhrij)`
- `idx_sanads_hadith ON sanads(hadith_id)`
- `idx_sanads_group ON sanads(group_id)`
- `idx_sanad_rawis_rawi ON sanad_rawis(rawi_id)`
- `idx_hadith_rawis_rawi ON hadith_rawis(rawi_id)`
- `idx_aqwal_rawi ON aqwal(rawi_id)`
- `idx_aqwal_alem ON aqwal(alem_id)`
- `idx_tarafs_group ON tarafs(group_id)`
- `idx_topics_parent ON topics(parent_id)`
- `idx_topics_group ON topics(group_id)`
- `idx_topics_lft ON topics(tree_id, lft)`
- `idx_mg_taraf ON meaning_groups(taraf_id)`

### 3.4 Critical Database Invariants & Limitations
1. **Identifier Isolation:** `rawis.id` and `alems.id` reside in completely separate numeric namespaces. A critic ID in `alems` must never be conflated with a narrator ID in `rawis`.
2. **Missing Citations in `aqwal`:** The `aqwal` table has **NO `book`**, **NO `volume`**, and **NO `page`** columns. Scholar attribution is resolved exclusively via `alems.id -> alems.shuhra`. The application UI explicitly discloses this limitation.
3. **Absence of Teacher/Student Tables:** Hadith-KG contains no explicit relations table for discipleship. **The application strictly forbids inferring teacher/student links from sanad co-occurrence.**
4. **Zero-Year Sanitization:** Incomplete dates are recorded as `0` in several raw records. `NarratorIdentityGuards.sanitizeRecordedYear()` sanitizes these so that "0 AH" is never displayed as a valid historical date.
5. **Stub Records:** Records with `is_stub = 1` are names parsed from text mentions that lack independent biographical entries in Hadith-KG.

---

## 4. Advanced Studies — Completed Implementation

The three Advanced Studies sections are fully implemented, compiling cleanly, and verified by unit and regression test suites.

### 4.1 Section 1: Search Hadiths | البحث عن الأحاديث
- **File:** `ui/screens/advanced/SearchHadithsScreen.kt`
- **Features:**
  - Real-time diacritic-tolerant text search across complete hadith text (`nass`) and opening phrases (`taraf_nass`).
  - Canonical collection filter and grading category chips (`صحيح`, `حسن`, `ضعيف`).
  - Search results distinguish between: matching hadiths found, completed search with no matches, incomplete search, and offline/online modes.
  - Expandable inline transmission chains (isnad) displaying each narrator with rank badge and direct link to their biographical profile.

### 4.2 Section 2: Search Narrators | البحث عن الرواة
- **File:** `ui/screens/advanced/SearchNarratorsScreen.kt` & `ui/screens/advanced/NarratorProfileScreen.kt`
- **Features:**
  - Search by Arabic name or exact numeric `rawi_id`.
  - Generation (*ṭabaqah*) and reliability rank filters.
  - **Ambiguous Name Banner:** Identifies distinct narrators sharing identical names (e.g. multiple narrators named *عبد الله بن عمر* or *حماد بن سلمة*), displaying unique `rawi_id`, kunyah, lineage, and generation to prevent mistaken identity.
  - **Narrator Profile:** Progressive disclosure displaying full name, kunyah, nasab, residence, death place, dates, Bukhari/Muslim presence, and tadlis/ikhtilat flags.
  - **Jarḥ wa Taʿdīl Display:** Verbatim critic statements from `aqwal`, with scholar name resolved from `alems` and prominent notice: *"Critic names are resolved from the original source scholars table (`alems`). Per-statement book, volume, and page citations are absent from Hadith KG."*
  - **Associated Hadiths:** Queries `sanad_rawis -> sanads -> hadiths` to list verified hadiths transmitted by this narrator.
  - **Honest Missing Data Labels:** Explicitly declares that prose biographies (*tarājim*) and structured teacher/student tables are absent from Hadith-KG.

### 4.3 Section 3: Explore Sanads | استكشاف الأسانيد
- **File:** `ui/screens/advanced/SanadExplorerScreen.kt`
- **Features:**
  - Ordered transmission chain visualization strictly preserving original order (`pos ASC`).
  - `pos = 0` is clearly labeled as the Book Compiler (e.g., al-Bukhari, Muslim), ascending toward the Successors, Companions, and the Prophet ﷺ.
  - `SanadPalette.kt`: Generates stable, deterministic color coding keyed to `rawi_id` so the same narrator shares color across multiple chains, while unmatched nodes (`rawi_id = 0`) are isolated per position.
  - Direct navigation from any chain link to the narrator profile or the full hadith record.

---

## 5. Rijal Supplementary Database (`rijal_supplement.db`)

### 5.1 Architecture & Decoupling
To supplement Hadith-KG with verified classical Arabic biographies, scholarly evaluations, and precise citations without altering `hadith-kg.db`, a separate Room database has been established:
- **Database Class:** `com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase`
- **Database File:** `rijal_supplement.db`
- **Schema Hash & Version:** Version 1 (`app/schemas/.../RijalDatabase/1.json`)

### 5.2 The 9 Relational Entities
1. **`RijalSource` (`rijal_sources`):** Bibliographic records keeping separate classical works, individual printed editions, and digital scans strictly decoupled. Fields: `id`, `workTitleArabic`, `workTitleTransliteration`, `authorArabic`, `authorDeathYear`, `publisher`, `publicationLocation`, `edition`, `publicationYear`, `volumeCount`, `sourceInstitution`, `catalogueUrl`, `digitalEditionUrl`, `copyrightStatus`, `redistributionPermissionStatus`, `attributionRequirements`, `notes`.
2. **`RijalSourcePassage` (`rijal_source_passages`):** Exact passage citations preserving printed page numbers distinct from digital scan leaves. Fields: `id`, `sourceId` (FK), `rawiId` (nullable, verified only), `volume`, `printedPage`, `digitalPageOrLeaf`, `entryNumber`, `entryHeadingArabic`, `pageUrl`, `transcribedTextArabic`, `transcriptionStatus`, `humanVerificationStatus`.
3. **`RijalBiography` (`rijal_biographies`):** Verified Arabic biographies referencing existing Hadith-KG `rawi_id`s. Supports multiple source accounts per narrator without merging. Fields: `id`, `rawiId`, `sourcePassageId` (FK), `biographyArabic`, `translationEnglish`, `kunya`, `nasab`, `nisba`, `laqab`, `birthInfo`, `deathInfo`, `generationTabaqa`, `verificationStatus`, `reviewer`, `reviewDateEpochMs`, `createdAtEpochMs`.
4. **`RijalCritic` (`rijal_critics`):** Grounded scholar identities. Fields: `id`, `nameArabic`, `kunyaAndNisba`, `deathYear`, `biographicalReference`, `sourceReferences`, `identityVerificationStatus`.
5. **`RijalEvaluation` (`rijal_evaluations`):** Granular *Jarḥ wa Taʿdīl* statements attributed to specific critics with exact source passages. Fields: `id`, `rawiId`, `evaluationArabic`, `criticId` (FK), `sourcePassageId` (FK), `evaluationClassification`, `verificationStatus`.
6. **`RijalRelationship` (`rijal_relationships`):** Documented transmission relationships requiring explicit Arabic wording and source passage citations. Fields: `id`, `firstRawiId`, `secondRawiId`, `relationshipType`, `exactArabicWording`, `sourcePassageId` (FK), `verificationStatus`, `qualificationNotes`.
7. **`RijalIdentityReview` (`rijal_identity_reviews`):** Identity matching decisions. Only `VERIFIED` reviews may attach authoritative biographies. Fields: `id`, `rawiId`, `candidateSourceEntry`, `nameComparison`, `kunyaComparison`, `nasabComparison`, `nisbaComparison`, `chronologicalComparison`, `independentIdentifyingEvidence`, `conflictingEvidence`, `reviewOutcome`, `reviewer`, `supportingSourceReferences`, `reviewDateEpochMs`.
8. **`RijalTranscriptionReview` (`rijal_transcription_reviews`):** Quality-control reviews preventing unverified OCR from entering authoritative text. Fields: `id`, `sourcePassageId` (FK), `transcribedText`, `correctedText`, `characterLevelCorrections`, `verificationMethod`, `scanReference`, `reviewer`, `reviewDateEpochMs`, `approvalStatus`.
9. **`RijalRights` (`rijal_rights`):** Legal rights tracking requiring explicit `CLEARED` status before any source text can be treated as distributable in the APK. Fields: `id`, `sourceId` (FK), `originalWorkCopyright`, `editionCopyright`, `digitalScanReuse`, `transcriptionReuse`, `databaseStoragePermission`, `apkRedistributionPermission`, `commercialDistributionPermission`, `attributionRequirements`, `permissionDocumentReference`, `rightsHolderOrInstitution`, `verificationDate`, `restrictionsAndExpiry`.

### 5.3 Initial Source Registry Seed
On creation, `RijalDatabase` seeds 8 canonical classical works into `rijal_sources` with associated `rijal_rights`:
1. *Tahdhīb al-Tahdhīb* (تهذيب التهذيب) — Ibn Ḥajar al-ʿAsqalānī (d. 852 AH)
2. *Taqrīb al-Tahdhīb* (تقريب التهذيب) — Ibn Ḥajar al-ʿAsqalānī (d. 852 AH)
3. *Mīzān al-Iʿtidāl fī Naqd al-Rijāl* (ميزان الاعتدال في نقد الرجال) — al-Dhahabī (d. 748 AH)
4. *al-Jarḥ wa-al-Taʿdīl* (الجرح والتعديل) — Ibn Abī Ḥātim al-Rāzī (d. 327 AH)
5. *Lisān al-Mīzān* (لسان الميزان) — Ibn Ḥajar al-ʿAsqalānī (d. 852 AH)
6. *al-Thiqāt* (الثقات) — Ibn Ḥibbān al-Bustī (d. 354 AH)
7. *al-Kāmil fī Ḍuʿafāʾ al-Rijāl* (الكامل في ضعفاء الرجال) — Ibn ʿAdī al-Jurjānī (d. 365 AH)
8. *Tahdhīb al-Kamāl fī Asmāʾ al-Rijāl* (تهذيب الكمال في أسماء الرجال) — al-Mizzī (d. 742 AH)

*Integrity Rule:* For all 8 initial works, `publisher`, `edition`, `publicationYear`, and `catalogueUrl` are left `null` (not fabricated). `apkRedistributionPermission` is set to `NOT_CLEARED`, and `databaseStoragePermission` is set to `PENDING`.

---

## 6. External Dataset and Classical Source Research

Extensive research was conducted across external digital datasets and classical repositories. The key findings and verdicts are documented below:

### 6.1 External Structured Datasets
1. **Itqan (Ali Bin Shahid, 115,735 narrators):**
   - *Finding:* Merged 22 classical texts via automated scripts (`src_merge_classical_rijal.py`). In cross-referencing against Hadith-KG (`gk_divergent_samples`), 92 out of 335 sampled names diverged significantly. Itqan's internal IDs do not align with Hadith-KG `rawi_id`.
   - *Verdict:* **Do not import directly.** Useful only as a bibliographical cross-index for manual collation.
2. **AR-Sanad 280K (somaia02, 18,298 narrators):**
   - *Finding:* Cross-reference audit showed only 1 out of 14,053 records shared the same numeric ID with the same name. Numeric IDs are non-standard.
   - *Verdict:* **Rejected for automated import.**
3. **SemanticHadith V2 (6,786 narrators):**
   - *Finding:* 6,611 out of 6,786 records shared numeric IDs with Hadith-KG due to shared upstream lineage, but contains no prose biographies or complete teacher/student networks.
   - *Verdict:* High ID alignment, but does not solve the biographical data deficit.
4. **hatemben/hadithdb (1,524 narrators):**
   - *Finding:* 0 out of 1,524 IDs matched Hadith-KG.
   - *Verdict:* **Rejected.**
5. **OpenITI Classical Rijāl Corpus (KITAB Project):**
   - *Finding:* Contains mARkdown raw texts of *Tahdhib al-Kamal*, *Tahdhib al-Tahdhib*, etc. However, texts are unsegmented OCR or transcription dumps from Shamela without stable per-narrator entity IDs or verified alignments.
   - *Verdict:* Useful as text reference for manual collation; automated import prohibited.

### 6.2 Digital Scan Repositories & The 100-Narrator Validation Pilot
A rigorous validation pilot was executed against 100 stratified Hadith-KG narrators using digitized scans from Archive.org / Bibliotheca Alexandrina:
- **Sample Distribution (100 Narrators):**
  - **VERIFIED:** 3 narrators (3%)
  - **PROBABLE:** 21 narrators (21%)
  - **AMBIGUOUS:** 24 narrators (24%)
  - **UNMATCHED:** 52 narrators (52%)
- **Transcription & OCR Error Rates:**
  - Movable metal type editions: 61.6% raw character accuracy, 31.3% normalized word accuracy.
  - Lithograph editions: 26.9% to 48.8% character accuracy, 0% to 38.5% word accuracy.
  - *Fatal Scholarly Errors:* OCR routinely dropped critical negative particles (e.g. converting *لم يدركه* or *لم يسمع منه* into *يدركه* or *سمع منه*), completely reversing the transmission verdict.
  - *Verdict:* **Unverified OCR output is strictly prohibited from being treated as authoritative scholarly data.**

### 6.3 Arabic Collections Online (ACO - NYU Libraries) Audit
- Exhaustively indexed 686 volumes across ACO.
- *Holdings Found:* Complete 3-volume Cairo 1325 AH edition of *Mīzān al-Iʿtidāl* (Columbia) and 9-volume 1952–1953 edition of *al-Jarḥ wa-al-Taʿdīl* (NYU).
- *Target Works Absent from ACO:* *Taqrīb*, *Tahdhīb al-Tahdhīb*, *Lisān al-Mīzān*, *al-Thiqāt*, *al-Kāmil*, and *Tahdhīb al-Kamāl*.
- *Copyright & Legal Risk:*
  - ACO states only a "belief" that works are public domain with a DMCA takedown notice workflow, providing no explicit open redistribution grant (`CC0`/`PDM`).
  - *al-Jarḥ wa-al-Taʿdīl* (1952–1953) contains extensive critical apparatus and a 26-page introduction by **ʿAbd al-Raḥmān al-Muʿallimī al-Yamānī (d. 1966)**, which remains copyrighted under foreign work terms (60–70 years post-mortem).
  - *Verdict:* **NOT CLEARED for APK bundling or automated redistribution.**

---

## 7. Permanent Accuracy and Data Integrity Rules

The following non-negotiable mandates must guide all future development on this project:

### 7.1 The "NEVER" Mandates
1. **NEVER fabricate narrator biographies, scholarly statements, or dates.**
2. **NEVER invent source citations, volume numbers, or page references.**
3. **NEVER alter, renumber, replace, or merge existing Hadith-KG `rawi_id` values.**
4. **NEVER merge narrators simply because they share identical Arabic names.**
5. **NEVER alter original Arabic hadith texts or transmission chain sequences.**
6. **NEVER infer a teacher/student relationship from sanad co-occurrence.** Two narrators appearing together in an isnad does not prove direct hearing.
7. **NEVER promote a `PROBABLE` or `AMBIGUOUS` identity match to `VERIFIED`.**
8. **NEVER present raw OCR output as authoritative scholarly text without manual collation against original scans.**
9. **NEVER strip or normalize critical transmission qualifications** (such as *روى عن*, *روى عنه*, *لم يسمع منه*, *لم يدركه*, *يروى مرسلاً*, *قيل مرسل*).
10. **NEVER distribute external texts or scans without documented redistribution clearance.**

### 7.2 The "ALWAYS" Mandates
1. **ALWAYS preserve original Arabic text verbatim.**
2. **ALWAYS maintain the strict independence of `hadith-kg.db`** (read-only queries).
3. **ALWAYS keep `rijal_supplement.db` separate from the primary database.**
4. **ALWAYS require direct, explicit textual citations for narrator relationships.**
5. **ALWAYS record uncertainty explicitly** in identity reviews and biographical fields.
6. **ALWAYS distinguish verified data from missing data in the UI.**
7. **ALWAYS respect copyright and licensing boundaries.**

---

## 8. Current Project Status

### A. Completed Functionality
- Canonical Hadith Reader with hierarchical browsing (Collections, Books, Chapters).
- Full Arabic diacritic-tolerant search with grading and collection filters.
- Advanced Studies hub with Search Hadiths, Search Narrators, and Explore Sanads.
- Offline and HTTP Range B-tree online reader engines.
- Personal study tools: Bookmarks, Notes, Nested Folders, Memorisation, and Source-Verified Quizzes.

### B. Completed Database Work
- `sadaqahapps_hadith_library.db` (HadithDatabase v2) fully operational with migrations.
- `rijal_supplement.db` (RijalDatabase v1) fully configured with 9 entities, DAO, and initial seed.
- Room schemas generated and committed in `/app/schemas/`.

### C. Successful Builds and Tests
- Build succeeds cleanly (`compile_applet` / `./gradlew assembleDebug`).
- All 7 test classes pass without regression (`./gradlew testDebugUnitTest`).

### D. Existing Safeguards
- `NarratorIdentityGuards`: Enforces identity isolation, validates source IDs, sanitizes 0-dates, and classifies scholar attributions.
- Ambiguous name detection flags homonyms without merging.
- Repository-level guards reject synthetic narrator insertion and require source passages for relationships.

### E. Research Already Completed
- Comprehensive schema audit of `hadith-kg.db`.
- 100-narrator classical validation pilot with error rate analysis.
- Full catalog audit of Arabic Collections Online (ACO) across 686 volumes.
- Cross-reference evaluation of Itqan, AR-Sanad, SemanticHadith, and hatemben/hadithdb.

### F. Rejected External Datasets
- Automated import of Itqan, AR-Sanad, hatemben/hadithdb, and unsegmented OpenITI text dumps is rejected due to ID collisions, OCR errors, and lack of verified alignment.

### G. Remaining Development Work
- Controlled, manual collation of verified classical entries into `rijal_supplement.db`.
- UI integration in `NarratorProfileScreen` to display verified supplementary biographies, critic statements, and teachers/students when available.

### H. Known Technical Limitations
- Hadith-KG has no prose biography column and no citation volume/page columns in `aqwal`.
- Offline local SQLite search over 715k hadiths requires collection filtering to avoid memory pressure on low-end devices.

### I. Unresolved Licensing Issues
- Scans and OCR from Archive.org / Bibliotheca Alexandrina are not cleared for bundling.
- ACO scans carry no explicit third-party open redistribution license.
- Al-Muʿallimī's 1952–1953 critical apparatus for *al-Jarḥ wa-al-Taʿdīl* remains under copyright.

### J. Immediate Next Task
- Prepare the UI presentation layer in `NarratorProfileScreen.kt` to observe `RijalSupplementRepository` reactively, so verified supplementary biographies and relationships appear gracefully alongside Hadith-KG data without modifying the existing foundation.

---

## 9. Instructions for the Incoming AI Assistant

**Welcome to the SadaqahApps Hadith Library project.**

Before writing code or answering queries, adhere strictly to the following protocol:

1. **Read this handover document completely.** It contains hard-won research and architectural safeguards.
2. **Inspect the actual source files** using `view_file`. Never assume functionality based on conversational summaries.
3. **Do NOT recreate or redesign the application.** The core reader and the three Advanced Studies sections are fully built, tested, and operational.
4. **Never modify or overwrite `hadith-kg.db`.** It is the immutable foundation.
5. **Never change existing `rawi_id` numbers.** They are the sole external key linking narrators across chains, evaluations, and supplementary records.
6. **Keep `rijal_supplement.db` separate.** Do not merge its tables into `HadithDatabase` or `hadith-kg.db`.
7. **Do NOT download or import external datasets** (Itqan, OpenITI, Archive.org OCR) without explicit user instructions and documented license clearance.
8. **Never fabricate missing information.** If a date, page number, biography, or teacher is unknown, state that it is unknown. Accuracy is infinitely more valuable than completeness.
9. **Run the test suite** (`./gradlew testDebugUnitTest`) after any changes to verify that zero regressions were introduced.

---

## 10. Handover Document Quality & Verification Disclosures

Every assertion in this document has been cross-referenced with the codebase:
- **Kotlin & Gradle configs:** Verified against `/app/build.gradle.kts` and `/gradle/libs.versions.toml`.
- **Database Schemas:** Verified against `/rijal_evaluation/hadith_kg_schema.json` and Room schema JSON files in `/app/schemas/`.
- **Test Results:** Verified against Gradle task execution outputs.
- **Pilot Findings:** Verified against `/rijal_evaluation/classical_source_pilot/pilot_100_results.json` and `/rijal_evaluation/classical_source_pilot/transcription_audit.json`.
- **ACO Findings:** Verified against `/rijal_evaluation/aco_audit/ACO_AUDIT_REPORT.md`.

*Explicit Verification Exception:*
- **Git Commit / Branch:** **NOT VERIFIED — requires inspection.** The container environment does not contain a `.git` directory. The host AI Studio Git repository status must be checked via the AI Studio UI or settings panel.

---
*End of Project Handover Document.*
