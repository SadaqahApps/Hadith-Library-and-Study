# Arabic Collections Online (ACO) — Classical Rijāl Edition & Reuse Audit

**Audit Scope:** Research-only audit of NYU Libraries' Arabic Collections Online (`https://aco.dlib.nyu.edu`) and supplemental institutional digital libraries for the SadaqahApps Hadith Library.  
**Isolation Verified:** Production databases (`hadith-kg.db`, `hadith-app.db`), Android source code, schemas, and `/rijal_evaluation/classical_source_pilot/` were **not** modified. No 100-narrator matching experiment was performed.

---

## 1. ACO Catalogue Inventory (8 Target Works + Related Works)

Exhaustive paginated queries across 32 Arabic/Latin title, author, hamza-variant, and subject searches (`Hadith -- Authorities`, 238 records) indexed **686 unique ACO volumes** in `aco_exhaustive_hits.json` (stored in `/rijal_evaluation/aco_audit/`).

> **Important ACO Search Limitation:** ACO metadata search (`aco.dlib.nyu.edu`) indexes bibliographic metadata only (*"not the full texts of the books"*) and does **not** normalize Arabic *hamza* forms—searching `ميزان الاعتدال` misses AUB's `aub_aco001222` cataloged with `الإعتدال`.

| # | Target Classical Work | Author | ACO Status | Volumes / Holdings in ACO | Publication Details |
|---|---|---|---|---|---|
| 1 | *Taqrīb al-Tahdhīb* (`تقريب التهذيب`) | Ibn Ḥajar al-ʿAsqalānī (d. 852 AH) | **ABSENT** | 0 vols | N/A |
| 2 | *Tahdhīb al-Tahdhīb* (`تهذيب التهذيب`) | Ibn Ḥajar al-ʿAsqalānī | **ABSENT** | 0 vols (*Rejected lookalike:* `princeton_aco003761`, `4282` *Tartīb al-Tahdhīb*, 1972 Shīʿī work by Hāshim al-Baḥrānī, d. 1107 AH) | N/A |
| 3 | *Mīzān al-Iʿtidāl fī Naqd al-Rijāl* (`ميزان الاعتدال`) | Shams al-Dīn al-Dhahabī (d. 748 AH) | **PRESENT & COMPLETE** | **3 vols (Columbia):** `columbia_aco003552` (v.1, 490 PDF pp., `_lo` 85.7 MB / `_hi` 384.8 MB), `columbia_aco003553` (v.2, 370 pp., `_lo` 65.2 MB / `_hi` 294.3 MB), `columbia_aco003554` (v.3, 407 pp., `_lo` 70.4 MB / `_hi` 312.9 MB). **Duplicate v.3 (AUB):** `aub_aco001222` (406 pp., `_lo` 46.8 MB / `_hi` 291.3 MB) | Cairo: Maṭbaʿat al-Saʿādah, 1st ed., **1325 AH / 1907–1908 CE**, funded by Aḥmad Nājī al-Jamālī & Muḥammad Amīn al-Khānjī; corrected by **Muḥammad Badr al-Dīn al-Naʿsānī** (d. 1942/1943 CE). |
| 4 | *Kitāb al-Jarḥ wa-al-Taʿdīl* (`الجرح والتعديل`) | Ibn Abī Ḥātim al-Rāzī (d. 327 AH) | **PRESENT & COMPLETE** | **9 vols (NYU):** `nyu_aco000478` (v.1 Taqdimah, 424 pp., 26.1/105.1 MB), `479` (v.2 / ج١ ق١, 576 pp., 36.3/143.0 MB), `480` (v.3 / ج١ ق٢, 652 pp., 41.7/165.2 MB), `481` (v.4 / ج٢ ق١, 528 pp., 34.7/147.1 MB), `482` (v.5 / ج٢ ق٢, 432 pp., 27.9/115.8 MB), `483` (v.6 / ج٣ [ق١], 432 pp., 27.8/117.0 MB), `484` (v.7 / ج٣ ق٢, 348 pp., 22.0/93.1 MB), `485` (v.8 / ج٤ ق١, 540 pp., 35.4/148.6 MB), `486` (v.9 / ج٤ ق٢, 488 pp., 31.3/133.7 MB). Total: **4,420 PDF pages**. | Hyderabad Deccan: Dāʾirat al-Maʿārif al-ʿUthmānīyah / co-issued Beirut: Dār Iḥyāʾ al-Turāth al-ʿArabī, **1371–1373 AH / 1952–Nov 1953 CE**. Critically edited (`مقدمة` + collation apparatus) by **ʿAbd al-Raḥmān b. Yaḥyā al-Muʿallimī al-Yamānī** (1895–1966 CE), signed 23 Shawwāl 1371 AH (`nyu_aco000478_lo` PDF p. 31 / `كو`). |
| 5 | *Lisān al-Mīzān* (`لسان الميزان`) | Ibn Ḥajar al-ʿAsqalānī | **ABSENT** | 0 vols | N/A |
| 6 | *Kitāb al-Thiqāt* (`الثقات`) | Ibn Ḥibbān al-Bustī (d. 354 AH) | **ABSENT** | 0 vols (first printed Hyderabad **1973–1983**, outside ACO pre-1955 scope; *Rejected lookalike:* `princeton_aco003559` *Muʿjam al-thiqāt* by al-Tabrīzī, Shīʿī) | N/A |
| 7 | *al-Kāmil fī Ḍuʿafāʾ al-Rijāl* (`الكامل في ضعفاء الرجال`) | Ibn ʿAdī al-Jurjānī (d. 365 AH) | **ABSENT** | 0 vols (first printed Beirut **1984–1988**, outside ACO scope) | N/A |
| 8 | *Tahdhīb al-Kamāl fī Asmāʾ al-Rijāl* (`تهذيب الكمال`) | Jamāl al-Dīn al-Mizzī (d. 742 AH) | **ABSENT** | 0 vols (first printed Beirut **1980–1992** ed. Bashshār ʿAwwād Maʿrūf, outside ACO scope) | N/A |

**Notable Related Sunnī Rijāl / Biographical Works Found in ACO:**
- Ibn Ḥajar, *al-Iṣābah fī Tamyīz al-Ṣaḥābah* (Cairo 1323–1325 AH / 1905–1907): Columbia (`columbia_aco001472`–`1475`, 8 vols in 4) & UAE National Archives (`uaena_aco000081`–`0084`), plus NYU v.3–4 (`nyu_aco001645`–`1646`, 1328 AH).
- Ibn Abī Ḥātim, *ʿIlal al-Ḥadīth* (1343 AH / 1924?, Baghdād reprint): AUB (`aub_aco002235`–`2236`), plus Columbia (`columbia_aco001947`–`1948`, 1971?).
- al-Dhahabī, *Tārīkh al-Islām* (Cairo: Maktabat al-Qudsī 1367–1368 AH / 1947–1948 & Dār al-ʿUrūbah): AUC (`auc_aco000429`–`432`, `443`–`444`), NYU (`nyu_aco001716`), Columbia (`columbia_aco001937`–`1942`).
- al-Ḥusaynī, *Dhayl Tadhkirat al-Ḥuffāẓ* (Damascus 1347 AH / 1928): Columbia (`columbia_aco000077`), NYU (`nyu_aco000684`).
- al-Nawawī, *Tahdhīb al-Asmāʾ wa-al-Lughāt* (Cairo 1927): Columbia (`columbia_aco001451`–`1453`).

*(Shīʿī biographical works and false-positive titles rejected: `princeton_aco003761`/`4282` *Tartīb al-Tahdhīb*, `princeton_aco000693` *Tartīb al-Madārik*, `princeton_aco003559` *Muʿjam al-thiqāt*, `columbia_aco001963` *Thiqāt al-ruwāt*, `princeton_aco001355` / `columbia_aco002111`–`13` *Qāmūs al-rijāl*, `columbia_aco002391`–`94` *Rijāl Baḥr al-ʿUlūm*, `columbia_aco000969`–`70` *Jāmiʿ al-ruwāh*, `columbia_aco000176` *al-Rafʿ wa-al-takmīl* 1963.)*

---

## 2. Visual Verification of Scans

Rendered title pages, opening pages, internal body pages, and colophons via Ghostscript (`gs`) and visually verified via `view_file`:
- **Columbia *Mīzān al-Iʿtidāl* (`columbia_aco003552`–`3554`) & AUB duplicate (`aub_aco001222`):**
  - Complete 3-volume Cairo 1325 AH edition: Vol. 1 (`p. 2–482`, entries `1–3985`, letters أ–ظ), Vol. 2 (`p. 2–362`, entries `1–2916`, ع–ل), Vol. 3 (`p. 2–400`, entries `1–4006`, م–ي + الكنى + الكنى للنسوة + فصل فيمن لم تسم, ending with `"تم الكتاب والحمد لله"`).
  - High-contrast movable Arabic print with ruled borders, crisp entry brackets `[ ... ]` and canonical transmitter sigils (`خ م د ت س ق`), negligible small edge tears only on early Vol. 1 flyleaves/edges, no missing leaves or inserted modern commentary beyond al-Naʿsānī's concise textual corrections.
  - `_hi` sample (`columbia_3552_hi_p200.png`) at ~1401–1484 × 2097–2158 px displays sharp letterforms, diacritics, and dots.
- **NYU *Kitāb al-Jarḥ wa-al-Taʿdīl* (`nyu_aco000478`–`486`):**
  - Complete 9-volume Hyderabad/Beirut 1371–1373 AH (1952–Nov 1953 CE) set: Vol. 1 (*Taqdimah*) + 4 major volumes in 8 half-volumes (`ج١ ق١` through `ج٤ ق٢`), finishing at Vol. 9 colophon (`nyu_aco000486_lo/p0473.png`, printed p. 467, dated **Rabīʿ al-Awwal 1373 AH / Nov 1953 CE**) plus errata/appendix tables.
  - Note: Title page of Vol. 8 (`nyu_aco000485_lo/p0005.png`) shows very faint/washed-out print on cream stock, while internal body pages (`nyu_aco000478_hi_p200.png`, `nyu_aco000479_lo_p100.png`) are crisp movable type containing **ʿAbd al-Raḥmān al-Muʿallimī al-Yamānī's** critical apparatus: numbered sections (`( ٥٨ م )`), bracketed textual variants `[ ... ]`, collation sigils (`ك`, `م`, `د`), and bottom footnotes.
- **Rejected Lookalike (`princeton_aco003761_lo`):**
  - `p0005.png`–`p0006.png` confirm *Kitāb Tartīb al-Tahdhīb*, lithographed in Qum/Tehran **1392 AH (1972 CE)**, a Shīʿī index by Hāshim al-Baḥrānī (d. 1107 AH) to al-Ṭūsī's *Tahdhīb al-aḥkām*—unrelated to Ibn Ḥajar.

---

## 3. Reuse Rights & Licensing Audit (8 Mandatory Questions)

**Primary Evidence Inspected:**
- `https://aco.dlib.nyu.edu/about` (`aco_about.html`): *"NYU has researched copyright requirements and restrictions for each of the countries of publication and **believes** the materials displayed on this site are all in the public domain. However, if you believe that you are the copyright owner of any material displayed here, please see our takedown policy."*
- Takedown Policy (`http://dlib.nyu.edu/aco/takedownpolicy/`): Formal DMCA-style notice workflow via `special.collections@nyu.edu` / `aco-support@nyu.edu`.
- `https://github.com/NYULibraries/aco-karms` (`LICENSE`): `Unlicense` applies **only** to MARC XML bibliographic metadata and scripts, **not** the digitized book scans/PDFs.
- Partner Pages: Columbia University Libraries states public-domain items *"may be used without restriction"* unless sub-collections impose restrictions (`dlc.library.columbia.edu/rights` blocked behind bot-protection Anubis); NYU Libraries Fair Use & Special Collections guidelines (`guides.nyu.edu/fairuse`) place responsibility for independent copyright clearance on the user.
- **Absent on ACO PDFs & Book Pages:** No CC0, Public Domain Mark (`PDM`), RightsStatements.org URI, or commercial-redistribution license appears in book HTML metadata or PDF headers.

**Explicit Answers to the 8 Required Reuse Questions:**

1. **Can we bundle ACO PDFs or page images directly in our app / server?**  
   **NOT CLEARED.** ACO PDFs carry no explicit open license (`CC0`/`PDM`) granting third-party redistribution or bulk server/app hosting; ACO only states a "belief" that works are public domain plus a takedown workflow. Written confirmation from **NYU Libraries (`aco-support@nyu.edu` / DLTS)** and **Columbia University Libraries** (for `columbia_aco003552`–`3554`) or **AUB Libraries** (`aub_aco001222`) is required before redistributing image scans. *(Note: `nyu_aco000478`–`486` also carries post-1952 editorial copyright risk—see Q4/Q7).*

2. **Can we extract text from ACO scans and distribute that text in `hadith-app.db`?**  
   - *For Columbia Mīzān al-Iʿtidāl (Cairo, 1325 AH / 1907–1908 CE):* **Matn underlying text is pre-1929 worldwide public domain**, and editor Muḥammad Badr al-Dīn al-Naʿsānī died in **1942/1943 CE** (>80 years ago; pre-1929 US PD regardless). Extracting/transcribing the classical text and distributing it in `hadith-app.db` is legally low-risk as pure public-domain text, **except** any implied institutional/database/scan-terms constraint from ACO/Columbia remains **`NOT CLEARED`** without reading Columbia DLC terms or getting written confirmation from **Columbia University Libraries & NYU Libraries**.  
   - *For NYU al-Jarḥ wa-al-Taʿdīl (Hyderabad/Beirut, 1952–1953 CE):* **NOT CLEARED.** While Ibn Abī Ḥātim's classical *matn* is millennia-old PD, **al-Muʿallimī al-Yamānī** died in **1966 CE** (<60–70 years post-mortem in India [60y = expires Jan 1, 2027] and EU/UK [70y = 2037], and 1952–1953 foreign publications potentially subject to US URAA restoration for 95 years = 2047/2048 if protected in India on Jan 1, 1996). Extracting his `مقدمة`, collation footnotes, numbering, or bracketed editorial choices into `hadith-app.db` is **NOT CLEARED**.

3. **Are there non-commercial-only restrictions?**  
   **NOT CLEARED.** ACO's About page specifies scholars, students, and general readers without stating commercial-use permission, and partner digital collections sometimes apply non-commercial scan terms. Commercial/APK redistribution status is **`NOT CLEARED`** pending **NYU Libraries & Columbia University Libraries** confirmation.

4. **Do any target books have post-1929 editorial introductions, footnotes, or critical apparatus that remain copyrighted?**  
   **YES — CRITICAL BLOCKER FOR #4 (*al-Jarḥ wa-al-Taʿdīl*):** `nyu_aco000478`–`486` (1952–1953) contains a substantial 26-page `مقدمة` signed 23 Shawwāl 1371 AH by **ʿAbd al-Raḥmān al-Muʿallimī al-Yamānī (d. 1966)** plus pervasive critical footnotes, collation sigils (`ك`, `م`, `د`), entry numbering, and bracketed textual corrections. Editorial apparatus status: **NOT CLEARED** (requires legal clearance from **Dāʾirat al-Maʿārif al-ʿUthmānīyah / Osmania University**, **Dār Iḥyāʾ al-Turāth al-ʿArabī**, and **al-Muʿallimī's estate/heirs**).  
   *(Contrast: Columbia `Mīzān al-Iʿtidāl` 1325 AH / 1907–1908 CE predates 1929 and al-Naʿsānī died 1942/1943 CE.)*

5. **Does ACO differentiate between PD underlying works and digitization/scan rights?**  
   **Implicitly yes / Ambiguous (`NOT CLEARED`).** ACO does not explicitly waive scan/reproduction rights (`CC0`/`PDM`) on its PDFs, whereas Columbia Libraries' online exhibition guidelines distinguish unrestricted PD works from sub-collections carrying reproduction/commercial limits.

6. **Is redistribution in a free, open, or commercial Android APK permitted?**  
   **NOT CLEARED.** Redistribution inside an Android APK (free or commercial) requires clarifying both scan/extracted-text terms with **NYU Libraries & Columbia University Libraries** (and for *al-Jarḥ*, editorial apparatus clearance with **Dāʾirat al-Maʿārif / al-Muʿallimī estate**).

7. **Can we quote short excerpts with citation vs redistribute whole biographies?**  
   - *Short scholarly excerpts with citation:* Generally defensible under US Fair Use (17 U.S.C. § 107) as documented by NYU Libraries (`guides.nyu.edu/fairuse`), though wholesale automated extraction into an app database goes beyond fair use where editorial copyright applies.  
   - *Whole biographies:* **NOT CLEARED** for *al-Jarḥ* 1952–53 (editorial footnotes/variants embedded inside entries); **NOT CLEARED** from ACO scans for *Mīzān* without **Columbia University Libraries / NYU Libraries** scan-reuse confirmation (even though *Mīzān* 1907 text itself is PD).

8. **Are MARC metadata records reusable?**  
   **CLEARED (Metadata Only).** `https://github.com/NYULibraries/aco-karms` (`LICENSE`) is explicitly dedicated under **`The Unlicense`** (public domain dedication).

---

## 4. Edition Comparison vs Prior Bibliotheca Alexandrina (BA) Pilot

| Work | Prior BA Pilot Edition | ACO Edition Found | Comparison & Verdict |
|---|---|---|---|
| *Taqrīb al-Tahdhīb* | BA `AAlexandrina-164742` (1290 AH lithograph) & 1308 / 1937 prints | **ABSENT** in ACO | BA retains the only pre-1929 scanned holdings encountered so far; ACO adds nothing. |
| *Tahdhīb al-Tahdhīb* | Hyderabad 1325–1327 AH (12 vols) | **ABSENT** in ACO | ACO lacks it completely (`princeton_aco003761`/`4282` are an unrelated 1972 Shīʿī index). |
| *Mīzān al-Iʿtidāl* | BA `AAlexandrina-104289` (Cairo 1325 AH, **incomplete—missing Vols 1 & 4**); Lucknow 1301 AH lithograph | Columbia 1325 AH / 1907–08 (`columbia_aco003552`–`3554`, **complete 3 vols** + AUB v.3 `aub_aco001222`) | **Major upgrade over BA** in completeness and scan quality (crisp Cairo movable type, all 3 vols intact, pre-1929 print), though ACO scan redistribution remains `NOT CLEARED`. |
| *al-Jarḥ wa-al-Taʿdīl* | Not in prior 3-book BA pilot | NYU 1371–1373 AH / 1952–53 (`nyu_aco000478`–`486`, **complete 9 vols**) | Complete and readable, but **post-1929 critical edition (al-Muʿallimī d. 1966)** introduces severe editorial copyright risk (`NOT CLEARED`). |
| *Lisān al-Mīzān*, *al-Thiqāt*, *al-Kāmil*, *Tahdhīb al-Kamāl* | Outside prior 3-book pilot | **ALL 4 ABSENT** in ACO | ACO provides zero coverage for these 4 works. |

---

## 5. Arabic OCR Feasibility Assessment

- **Embedded OCR Layer:** Checked all 14 core PDFs via Ghostscript and binary stream inspection: **`/Font=False`, `/ToUnicode=False`, 0 embedded text objects across all 14 PDFs**. Every ACO PDF is pure image-only (`DCTDecode` JPEG) scans.
- **Image Resolution & Typography Inspected Visually (`view_file`):**
  - `_lo` PDFs: `~652–724 × 929–1036 px`; `_hi` PDFs: `~1359–1508 × 1936–2158 px` (400 ppi FADGI master origin per ACO About page).
  - High-resolution samples (`columbia_3552_hi_p200.png`, `nyu_478_hi_p200.png`, `nyu_479_lo_p100.png`) exhibit clean Būlāq/Hyderabad movable metal type (vastly superior to Lucknow/Delhi lithographs), clear consonantal dots (*iʿjām*), visible entry delimiters (`[ ... ]`, `١٥١٣`), and preserved classical *rijāl* phrases directly readable by human eyes, e.g.:
    - `columbia_3552_hi_p200.png` (p. 196): `قال البخاري منكر الحديث` / `قال ابن معين ليس بثقة` / `وثقه النسائي`
    - `nyu_479_lo_p100.png` (p. 80): `روى عن أبي معاوية الأسود` / `روى عنه أحمد بن أبي الحواري` / `سئل أبي عنه فقال : صدوق` / `يقولان أدركناه ولم نكتب عنه` / `صدوق يكتب حديثه ولا يحتج به`
- **Local OCR Benchmark Status (Zero Fabrication):** Automated Arabic OCR accuracy (`%` WER/CER on `روى عن`, `روى عنه`, `لم يسمع منه`, `لم يدركه`, `يروى مرسلاً`, `قيل مرسل`, `ثقة`, `صدوق`, `ضعيف`) **could NOT be measured in this container** because `tesseract`, `tesseract-ocr-ara`, `pdftotext`, `ocrmypdf`, and `easyocr` are not installed and the environment runs unprivileged (`uid=1000`, no `sudo`).
- **Practical OCR & Editorial Risks:** Even externally with `_hi` PDFs + Arabic OCR (e.g., Kraken/eScriptorium or Tesseract-ara), manual scholarly verification will still be essential for: (a) right-margin/running-header noise and marginal rules in `Mīzān`, (b) footnote numbers `(١)`, bracketed variants `[ ... ]`, and editorial symbols `{٤٦ م}` / `ك` / `م` / `د` in `al-Jarḥ` (which must also be separated/excluded from copyrighted editorial apparatus), and (c) ligatures/subscripts in classical genealogies (*nasab*) where a single misread dot changes a narrator's identity.

---

## 6. Additional Institutional Public-Domain Sources (For Missing / Unclear Works)

| Repository | Holdings Verified for Target Works | Reuse & Licensing Reality |
|---|---|---|
| **Internet Archive — Digital Library of India (`digitallibraryindia`) & BA (`AAlexandrina`)** | Holds *Tahdhīb al-Tahdhīb* Hyderabad 1325–27 AH (`dli.ministry.27185`, `27186`), *Lisān al-Mīzān* Hyderabad 1329–31 AH (`Lisan_ul_Meezan_Hind`), *Taqrīb al-Tahdhīb* 1290 AH (`AAlexandrina-164742`). | **NOT CLEARED** automatically (`rights: None`, `licenseurl: None` in IA metadata; DLI/BA scans lack explicit CC0/PDM redistribution grants, and IA auto-OCR `_text.pdf` Arabic quality is notoriously poor). Underlying pre-1929 printed *matn* is worldwide PD, usable if manually transcribed/verified cleanly. |
| **HathiTrust Digital Library (`catalog.hathitrust.org`)** | Catalog holds *Tahdhīb al-Tahdhīb* (Hyderabad 1907), *Lisān al-Mīzān* (Hyderabad 1911), *Taqrīb al-Tahdhīb*, and *Mīzān al-Iʿtidāl*. Direct scraping returned HTTP `403`. | **Scan/OCR redistribution NOT CLEARED** for Google-digitized items (Google prohibits re-hosting/commercial use of Google scans/OCR). However, HathiTrust explicitly states **no restrictions on manually transcribed text** from PD volumes; non-Google member-digitized PD items vary per item rights flag. |
| **Princeton DPUL (`dpul.princeton.edu`)** | Holds pre-modern **manuscripts** (NOT printed editions) of *Taqrīb al-Tahdhīb* (1684 CE, Garrett 825Y, `b61ff32320d53970304fea2c901e9a01`), *Tahdhīb al-Tahdhīb* (1432 CE, `9559b54e796f41076467cf870ce98c7a`), and al-Dhahabī's *Tadhīb Tahdhīb al-Kamāl* (1410 CE, `15a1d23354cbaf8ad45094d10b5cef36`). | Garrett MSS carry `No Known Copyright` (or `Copyright Not Evaluated` for `15a1d...`). Because these are handwritten manuscripts—not typeset prints—they are unsuitable for OCR/bulk app ingestion without paleographic transcription. |
| **Qatar Digital Library (`qdl.qa`) / Qatar National Library** | Focused on Gulf history, British Library India Office Records, and selected MSS; indexed web searches found no digitized printed sets of the 8 core *rijāl* works. | QDL offers PD / CC / UK Open Government Licence on specific items, requiring per-item license check and user clearance. |
| **First-Print Reality Check for #6, #7, #8 (*al-Thiqāt*, *al-Kāmil*, *Tahdhīb al-Kamāl*)** | **No pre-1929 printed editions exist** for these three works: *al-Thiqāt* was first printed 1973–1983 (Hyderabad), *Tahdhīb al-Kamāl* 1980–1992 (Beirut, ed. Bashshār ʿAwwād Maʿrūf, living), *al-Kāmil* 1984–1988 (Beirut). | Any printed edition scan/text of #6–#8 carries active modern editorial copyright (`NOT CLEARED`). Only public-domain **manuscripts** exist, which cannot be OCR'd with standard print OCR. |

---

## 7. Mandatory Final Verdict

**Decision:** **`PROCEED IN PART ONLY (1 OF 8 CORE WORKS FOR PD PRINTED TEXT ONLY — DO NOT PROCEED WITH ACO AS A GENERAL SOURCE OR WITHOUT LEGAL CLEARANCE)`**

### Justification & Recommended Path Forward
1. **ACO covers only 2 of the 8 core books** (*Mīzān al-Iʿtidāl* and *al-Jarḥ wa-al-Taʿdīl*); **6 of the 8 core books** (*Taqrīb al-Tahdhīb*, *Tahdhīb al-Tahdhīb*, *Lisān al-Mīzān*, *al-Thiqāt*, *al-Kāmil*, *Tahdhīb al-Kamāl*) are completely absent.
2. **Only 1 work (*Mīzān al-Iʿtidāl*, Columbia 1325 AH / 1907–1908 CE, 3 vols) is a clean pre-1929 public-domain edition** suitable for building a verified Arabic text corpus—and even there, direct redistribution of ACO's PDF/page scans or commercial/APK bundling remains **`NOT CLEARED`** until **Columbia University Libraries** and **NYU Libraries (`aco-support@nyu.edu`)** confirm scan-reuse terms (or the pre-1929 *matn* is manually transcribed/keyed independently).
3. ***al-Jarḥ wa-al-Taʿdīl* (`nyu_aco000478`–`486`, 1952–Nov 1953 CE)** is **`NOT CLEARED`** due to **al-Muʿallimī al-Yamānī's (d. 1966)** post-1929 critical introduction, variant footnotes, and textual apparatus (potential active copyright in India through end of 2026 and US URAA restoration through 2047/2048).
4. **Local OCR could not be benchmarked** (`tesseract` absent in container) and all ACO PDFs have **zero embedded text**.
5. **Next actionable legal step (if pursuing pre-1929 printed editions):** Seek written permission from **Columbia University Libraries** & **NYU Libraries** for *Mīzān* (1325 AH), and obtain pre-1929 Hyderabad/Cairo editions of *Tahdhīb al-Tahdhīb* (1325–27 AH), *Lisān al-Mīzān* (1329–31 AH), and *Taqrīb al-Tahdhīb* (1290/1308 AH) from **HathiTrust non-Google member scans** or direct manual transcription of PD prints (strictly excluding modern post-1929 critical editions of *al-Jarḥ*, *al-Thiqāt*, *al-Kāmil*, and *Tahdhīb al-Kamāl* unless licensed).
