import json
import re
from pathlib import Path

BASE_DIR = Path("rijal_evaluation/classical_source_pilot")
PAGES_DIR = BASE_DIR / "ia_pages"
OUT_PATH = BASE_DIR / "transcription_audit.json"


def norm_ar(s: str) -> str:
    s = s.translate(str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789"))
    s = re.sub(r"[\u064B-\u065F\u0670\u0640\u200c-\u200f\ufeff]", "", s)
    repl = {
        "أ": "ا", "إ": "ا", "آ": "ا", "ٱ": "ا",
        "ى": "ي", "ی": "ي", "ے": "ي", "ئ": "ي",
        "ة": "ه", "ھ": "ه", "ہ": "ه", "ؤ": "و",
        "ک": "ك", "گ": "ك", "پ": "ب", "چ": "ج",
    }
    for k, v in repl.items():
        s = s.replace(k, v)
    return re.sub(r"\s+", " ", s).strip()


def levenshtein(a: str, b: str) -> int:
    if len(a) < len(b):
        return levenshtein(b, a)
    if not b:
        return len(a)
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a):
        curr = [i + 1]
        for j, cb in enumerate(b):
            curr.append(min(prev[j + 1] + 1, curr[j] + 1, prev[j] + (ca != cb)))
        prev = curr
    return prev[-1]


def word_accuracy(gt: str, ocr: str) -> float:
    gt_w = norm_ar(gt).split()
    ocr_w = norm_ar(ocr).split()
    if not gt_w:
        return 0.0
    m, n = len(gt_w), len(ocr_w)
    dp = [[0] * (n + 1) for _ in range(m + 1)]
    for i in range(1, m + 1):
        for j in range(1, n + 1):
            if gt_w[i - 1] == ocr_w[j - 1]:
                dp[i][j] = dp[i - 1][j - 1] + 1
            else:
                dp[i][j] = max(dp[i - 1][j], dp[i][j - 1])
    return round(100.0 * dp[m][n] / m, 2)


def char_accuracy(gt: str, ocr: str, normalized: bool = False) -> float:
    a = norm_ar(gt) if normalized else re.sub(r"\s+", " ", gt).strip()
    b = norm_ar(ocr) if normalized else re.sub(r"\s+", " ", ocr).strip()
    if not a:
        return 0.0
    dist = levenshtein(a, b)
    return round(max(0.0, 100.0 * (1.0 - dist / max(len(a), len(b)))), 2)


def load_page_text(json_glob: str, leaf: int) -> str:
    p = sorted(PAGES_DIR.glob(json_glob))[0]
    for rec in json.loads(p.read_text(encoding="utf-8")):
        if rec["leaf"] == leaf:
            return rec["text"]
    return ""


def slice_span(txt: str, start_anchor: str, end_anchor: str = None, fallback_len: int = 180) -> str:
    flat = re.sub(r"\s+", " ", txt).strip()
    i = flat.find(start_anchor)
    if i == -1:
        raise ValueError(f"Anchor not found: {start_anchor!r} in {flat[-180:]!r}")
    if end_anchor:
        j = flat.find(end_anchor, i + 1)
        if j != -1:
            return flat[i : j + len(end_anchor)]
    return flat[i : i + fallback_len]


def main():
    raw_tahdhib_v12_783 = load_page_text("tahdhib_v01_02__*.json", 783)
    raw_tahdhib_v34_482 = load_page_text("tahdhib_v03_04__*.json", 482)
    raw_tahdhib_v34_484 = load_page_text("tahdhib_v03_04__*.json", 484)
    raw_tahdhib_v1112_73 = load_page_text("tahdhib_v11_12__*.json", 73)
    raw_tahdhib_v56_129 = load_page_text("tahdhib_v05_06__*.json", 129)
    raw_taqrib_1937_545 = load_page_text("taqrib_1937__*.json", 545)
    raw_taqrib_1308_250 = load_page_text("taqrib_1308__*.json", 250)
    raw_mizan_1301_8 = load_page_text("mizan_1301__*.json", 8)
    raw_mizan_1325_4 = load_page_text("mizan_1325_v23__*.json", 4)
    raw_mizan_1325_288 = load_page_text("mizan_1325_v23__*.json", 288)
    raw_mizan_146399_txt = (BASE_DIR / "ia_texts/mizan_146399/146399_ميزان_الاعتدال_فى_نقد_الرجال_djvu.txt").read_text(encoding="utf-8")

    samples = [
        {
            "sample_id": "T1_tahdhib_1907_v2_p264",
            "work": "Tahdhib al-Tahdhib",
            "edition": "1907 Hyderabad (AAlexandrina-144997)",
            "print_type": "movable_metal_type",
            "leaf": 783,
            "printed_page": "Vol 2, p. 264",
            "scan_file": "scans/tahdhib_v12_leaf783_jabir.jpg",
            "ground_truth": "وعمر بن الخطاب ولم يدركهم وعن ثوبان وعمار بن ياسر وأبي هريرة وعثمان ابن أبي العاص ومعقل بن سنان ولم يسمع منهم وعن عثمان وعلي وأبي موسى",
            "ocr_text": slice_span(raw_tahdhib_v12_783, "ومر بنا خطاب", "واو سی"),
            "error_notes": ["letter drop (الخطاب -> ا طاب)", "missing dots/broken chars", "preserves 'ولم يدركهم' and 'ولم يسمع منهم' qualifiers partially"],
        },
        {
            "sample_id": "T2_tahdhib_1907_v3_p479",
            "work": "Tahdhib al-Tahdhib",
            "edition": "1907 Hyderabad (AAlexandrina-144998)",
            "print_type": "movable_metal_type",
            "leaf": 482,
            "printed_page": "Vol 3, p. 479 (entry 894)",
            "scan_file": "scans/tahdhib_v34_leaf482_sad.jpg",
            "ground_truth": "ع - سعد بن مالك بن سنان (٢) بن عبيد بن ثعلبة بن عبيد بن الأبجر وهو خدرة",
            "ocr_text": slice_span(raw_tahdhib_v34_482, "سعد وين مالك", None, 90),
            "error_notes": ["siglum artifact merged into بن (بن -> وين)", "dot errors (سنان -> ستان, ثعلبة -> ثملبة)", "broken letters (عبيد -> يبد/يد, الأبجر -> الاجر)"],
        },
        {
            "sample_id": "T3_tahdhib_1907_v3_p481",
            "work": "Tahdhib al-Tahdhib",
            "edition": "1907 Hyderabad (AAlexandrina-144998)",
            "print_type": "movable_metal_type",
            "leaf": 484,
            "printed_page": "Vol 3, p. 481 (end of 894)",
            "scan_file": "scans/tahdhib_v34_leaf484_sad_end.jpg",
            "ground_truth": "قال الواقدي وابن نمير وابن بكير مات سنة (٧٤) وقيل مات سنة ٦٤ وهو ابن (٧٤) سنة وفي ذلك نظر . قلت . وقال أبو الحسن المدائني مات سنة (٦٣) وقال العسكري مات سنة (٦٥)",
            "ocr_text": slice_span(raw_tahdhib_v34_484, "فال الراقدی", "سنةء ةة )"),
            "error_notes": ["digit/glyph corruption (٧٤ -> NE, ٦٥ -> ء ةة)", "dot substitutions (قال الواقدي -> فال الراقدی)", "merged words (ابنمير)"],
        },
        {
            "sample_id": "T4_tahdhib_1907_v11_p70",
            "work": "Tahdhib al-Tahdhib",
            "edition": "1909 Hyderabad (AAlexandrina-145002)",
            "print_type": "movable_metal_type",
            "leaf": 73,
            "printed_page": "Vol 11, p. 70 (entry 109)",
            "scan_file": "scans/tahdhib_v1112_leaf73_hannad.jpg",
            "ground_truth": "من اسمه هناد خ م د - هناد بن السري (١) بن مصعب بن أبي بكر بن شبر بن صعفوق بن عمرو بن زرارة بن عدس بن زائدة بن عبد الله بن دارم التميمي الدارمي أبو السري الكوفي",
            "ocr_text": slice_span(raw_tahdhib_v1112_73, "من اسمه هناد", "ابو السري", 200),
            "error_notes": ["ornamental bracket artifact (چچ)", "merged بن السري (بنالسری)", "Persian glyph substitution (مصعب -> صہ ب)", "broken word (عدس -> مد س, التميمي -> القيي)"],
        },
        {
            "sample_id": "T5_tahdhib_1907_v5_p126",
            "work": "Tahdhib al-Tahdhib",
            "edition": "1907 Hyderabad (AAlexandrina-144999)",
            "print_type": "movable_metal_type",
            "leaf": 129,
            "printed_page": "Vol 5, p. 126 (entry 220)",
            "scan_file": "scans/tahdhib_v56_leaf129_abbas.jpg",
            "ground_truth": "ق - عباس بن الفضل الأنصاري الواقفي (١) أبو الفضل البصري نزيل الموصل . روى عن قرة بن خالد السدوسي ويونس بن عبيد وداود بن أبي هند وخالد الحذاء وعوف الأعرابي وأبي المقدام وغيرهم",
            "ocr_text": slice_span(raw_tahdhib_v56_129, "ق - عباس", "وغررهم"),
            "error_notes": ["merged words (الأنصاري الواقفي -> الاتصاریالواقنی, نزيل الموصل -> نزیلا موصل)", "dot swap (يونس -> لونس, قرة بن -> قرةین, الحذاء -> جذاء)"],
        },
        {
            "sample_id": "Q1_taqrib_1937_p523",
            "work": "Taqrib al-Tahdhib",
            "edition": "1937 Lucknow Nawalkishur (AAlexandrina-138043)",
            "print_type": "lithograph_multi_column_with_marginalia",
            "leaf": 545,
            "printed_page": "p. 523",
            "scan_file": "scans/taqrib_1937_leaf545_wahb.jpg",
            "ground_truth": "وهب (م د س) بن بقية بن عثمان الواسطي أبو محمد يقال له وهبان ثقة من العاشرة مات سنة تسع وثلاثين وله خمس وست وتسعون سنة",
            "ocr_text": slice_span(raw_taqrib_1937_545, "وهب مد بن", None, 130),
            "error_notes": ["3rd-column marginalia interleaved immediately prior", "Urdu/Persian glyph (عثمان -> حٹان)", "critical evaluation mangled (ثقة -> تة, العاشرة -> لىاشرة, تسع -> لسع)"],
        },
        {
            "sample_id": "Q2_taqrib_1308_p232",
            "work": "Taqrib al-Tahdhib",
            "edition": "1308 AH Lithograph (AAlexandrina-088456)",
            "print_type": "lithograph_with_interlinear_glosses",
            "leaf": 250,
            "printed_page": "p. 232",
            "scan_file": "scans/taqrib_1308_leaf250_sample.jpg",
            "ground_truth": "عبد العزيز بن عبد الله بن عبد الله بن عمر العدوي المدني ثقة من السادسة وهو والد عبد الله الزاهد العمري",
            "ocr_text": slice_span(raw_taqrib_1308_250, "ع داه", None, 115),
            "error_notes": ["catastrophic interlinear-gloss intrusion", "dropped letters across ligatures (عبد الله -> ع داه, العدوي -> نکر لمکا, السادسة -> السا دة)"],
        },
        {
            "sample_id": "M1_mizan_1301_p5",
            "work": "Mizan al-Itidal",
            "edition": "1301 AH Lucknow (AAlexandrina-128227)",
            "print_type": "lithograph_single_column",
            "leaf": 8,
            "printed_page": "Vol 1, p. 5",
            "scan_file": "scans/mizan_1301_leaf8.jpg",
            "ground_truth": "أبان بن جبلة الكوفي أبو عبد الرحمن روى عن أبي إسحاق السبيعي ضعفه الدارقطني وغيره وقال خ منكر الحديث",
            "ocr_text": slice_span(raw_mizan_1301_8, "ابان", None, 115) if "ابان" in raw_mizan_1301_8 else slice_span(raw_mizan_1301_8, "بان برجم", None, 115),
            "error_notes": ["handwritten calligraphic lithograph corruption (أبان بن جبلة -> بان برجم ل, الدارقطني -> الارقطۓ, البخاري/خ -> م)"],
        },
        {
            "sample_id": "M2_mizan_1325_p2",
            "work": "Mizan al-Itidal",
            "edition": "1325 AH Cairo Saadah (AAlexandrina-104289)",
            "print_type": "movable_metal_type",
            "leaf": 4,
            "printed_page": "Vol 2, p. 2 (entries 2-3)",
            "scan_file": "scans/mizan_1325_v23_leaf4.jpg",
            "ground_truth": "٢ [عاصم بن رجاء د ت ق] بن حيوة الكندي عن أبيه ووهب وعنه وكيع والجزري وجماعة قال أبو زرعة لا بأس به وقال ابن معين صويلح ويقال تكلم فيه قتيبة ٣ [عاصم بن سليمان صح ع] الأحول البصري الحافظ الثقة",
            "ocr_text": slice_span(raw_mizan_1325_4, "عاصم بن وجاء", "النقة"),
            "error_notes": ["minor dot/letter errors (رجاء -> وجاء, قتيبة -> قثببة, الثقة -> النقة, سليمان -> سلبان)", "bracket/digit noise (3 -> 1۳)"],
        },
        {
            "sample_id": "M3_mizan_1325_p286",
            "work": "Mizan al-Itidal",
            "edition": "1325 AH Cairo Saadah (AAlexandrina-104289)",
            "print_type": "movable_metal_type",
            "leaf": 288,
            "printed_page": "Vol 2, p. 286 (entry 2273)",
            "scan_file": "scans/mizan_1325_leaf288_amr.jpg",
            "ground_truth": "٢٢٧٣ [عمرو بن خالد] أبو يوسف ويقال أبو حفص الأعشى عن هشام بن عروة والأعمش كوفي ضعيف قال ابن عدي حدثنا محمد بن جعفر بن يزيد حدثنا أحمد بن حازم حدثنا عمرو بن خالد",
            "ocr_text": slice_span(raw_mizan_1325_288, "[ عمرو بن خالد", None, 175),
            "error_notes": ["dropped leading digits (٢٢٧٣ -> ٣)", "name distortion (محمد -> خد, أحمد -> جد, هشام -> «شام, الأعشى -> الاعثى)"],
        },
        {
            "sample_id": "M4_mizan_bajawi_v4_p4",
            "work": "Mizan al-Itidal",
            "edition": "1963 Cairo/Beirut al-Bajawi (AAlexandrina-146399)",
            "print_type": "movable_metal_type_critical_ed",
            "leaf": 5,
            "printed_page": "Vol 4, p. 4 (entry 8051)",
            "scan_file": "scans/mizan_146399_leaf5.jpg",
            "ground_truth": "٨٠٥١ – محمد بن الفرج الأزرق . معروف ، وله جزء سمعناه . يروي عن حجاج بن محمد ، وجماعة . وهو صدوق ، تكلم فيه الحاكم لمجرد صحبته الحسين الكرابيسي ؛ وهذا تعنت زائد ، مع أنه يروي عن الدارقطني أنه قال لا بأس به ، فطعن عليه في اعتقاده .",
            "ocr_text": slice_span(raw_mizan_146399_txt, "تمد ن افرح", "اعتقاده ."),
            "error_notes": ["entry number dropped", "name distortions (محمد -> تمد, الفرج -> افرح, الحاكم -> الماك, الكرابيسي -> الكرايسى)", "footnote digits/sigla kept"],
        },
    ]

    report = []
    by_print_type = {}
    for s in samples:
        assert len(s["ocr_text"]) > 20, f"Empty OCR slice for {s['sample_id']}"
        ca_raw = char_accuracy(s["ground_truth"], s["ocr_text"], normalized=False)
        ca_norm = char_accuracy(s["ground_truth"], s["ocr_text"], normalized=True)
        wa = word_accuracy(s["ground_truth"], s["ocr_text"])
        rec = {
            **s,
            "gt_chars": len(s["ground_truth"]),
            "ocr_chars": len(s["ocr_text"]),
            "char_accuracy_raw_pct": ca_raw,
            "char_accuracy_normalized_pct": ca_norm,
            "word_accuracy_normalized_pct": wa,
        }
        report.append(rec)
        pt = s["print_type"]
        by_print_type.setdefault(pt, []).append(rec)
        print(f"{s['sample_id']:26s} | len={len(s['ocr_text']):3d} | char_raw={ca_raw:5.1f}% | char_norm={ca_norm:5.1f}% | word_norm={wa:5.1f}%")

    print("\n=== Averages by Printing Type ===")
    agg = {}
    for pt, rows in by_print_type.items():
        agg[pt] = {
            "sample_count": len(rows),
            "avg_char_raw_pct": round(sum(r["char_accuracy_raw_pct"] for r in rows) / len(rows), 2),
            "avg_char_normalized_pct": round(sum(r["char_accuracy_normalized_pct"] for r in rows) / len(rows), 2),
            "avg_word_normalized_pct": round(sum(r["word_accuracy_normalized_pct"] for r in rows) / len(rows), 2),
        }
        print(f"  {pt:40s} -> {agg[pt]}")

    OUT_PATH.write_text(json.dumps({"aggregates": agg, "samples": report}, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
