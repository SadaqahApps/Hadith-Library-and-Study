import json
import re
from pathlib import Path

BASE_DIR = Path("rijal_evaluation/classical_source_pilot")
PAGES_DIR = BASE_DIR / "ia_pages"
SELECTED_PATH = BASE_DIR / "selected_100_narrators.json"
OUT_PATH = BASE_DIR / "pilot_100_results.json"

ONES = {
    "احد": 1, "احدي": 1, "واحد": 1, "واحده": 1,
    "اثنين": 2, "اثنان": 2, "ثنتين": 2, "اثنتين": 2, "اثنتان": 2,
    "ثلاث": 3, "ثلاثه": 3, "ثلث": 3, "ثلثه": 3,
    "اربع": 4, "اربعه": 4,
    "خمس": 5, "خمسه": 5,
    "ست": 6, "سته": 6,
    "سبع": 7, "سبعه": 7,
    "ثمان": 8, "ثماني": 8, "ثمانيه": 8,
    "تسع": 9, "تسعه": 9,
    "عشر": 10, "عشره": 10,
}
TENS = {
    "عشرين": 20, "عشرون": 20,
    "ثلاثين": 30, "ثلاثون": 30, "ثلثين": 30, "ثلثون": 30,
    "اربعين": 40, "اربعون": 40,
    "خمسين": 50, "خمسون": 50,
    "ستين": 60, "ستون": 60,
    "سبعين": 70, "سبعون": 70,
    "ثمانين": 80, "ثمانون": 80,
    "تسعين": 90, "تسعون": 90,
}
HUNDREDS = {
    "مائه": 100, "مئه": 100, "مايه": 100, "ميه": 100,
    "مائتين": 200, "مئتين": 200, "مايتين": 200, "مائتان": 200, "مئتان": 200,
    "ثلاثمائه": 300, "ثلثمائه": 300, "ثلاثمئه": 300, "ثلثمئه": 300,
    "اربعمائه": 400, "اربعمئه": 400,
}
ARABIC_DIGITS = str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789")

SANAD_BEFORE_RE = re.compile(
    r"(?:^|\s)(?:عن|حدثنا|اخبرنا|انبانا|ثنا|نا|سمعت|سمع|روي عن|وعنه|عن ابيه|قال|رواه|تلميذ|شيخ|وابو|وابن)\s*$"
)

# Next entry boundaries
NEXT_ENTRY_MIZAN_RE = re.compile(r"\n\s*\d{1,5}\s*(?:[-–=~\.\[]|\s+(?:[ا-ي]{2,14}\s+بن\s+|\[))")
NEXT_ENTRY_TAHDHIB_RE = re.compile(r"\n\s*(?:#|\*|\[|«|\d+\s*[-–]?)\s*(?:ع|خ|م|د|ت|س|ق|بخ|مد|عس|ل|ي|ف|٤|تمييز)\b")

# Alphabetical first-letter volume routing (prevents cross-volume false positives on embedded names)
AR_ALPHA = "ابتثجحخدذرزسشصضطظعغفقكلمنهوي"
TAHDHIB_VOL_LETTERS = {
    "tahdhib_v01_02": set("ابتثجح"),
    "tahdhib_v03_04": set("حخدذرزسش"),
    "tahdhib_v05_06": set("صضطظع"),
    "tahdhib_v07_08": set("عغفق"),
    "tahdhib_v09_10": set("كلمن"),
    "tahdhib_v11_12": set(AR_ALPHA),  # includes ن-ي + Kunya + Nisa (all kunyas sit in Vol 12!)
}
MIZAN_VOL_LETTERS = {
    "mizan_1301": set("ابتثجحخدذرزسشصضط"),
    "mizan_1325_v23": set("عغفقكل"),
    "mizan_bajawi_v1": set("ابتثجحخد"),
    "mizan_bajawi_v2": set("دذرزسشصضطظع"),
    "mizan_bajawi_v3": set("عغفقكلم"),
    "mizan_bajawi_v4": set("منهوي"),  # + Kunya/Abna/Nisa
}


def norm_ar(s: str) -> str:
    if not s:
        return ""
    s = s.translate(ARABIC_DIGITS)
    s = re.sub(r"[\u064B-\u065F\u0670\u0640\u200c-\u200f\ufeff]", "", s)
    repl = {
        "أ": "ا", "إ": "ا", "آ": "ا", "ٱ": "ا",
        "ى": "ي", "ی": "ي", "ے": "ي", "ئ": "ي",
        "ة": "ه", "ھ": "ه", "ہ": "ه",
        "ؤ": "و",
        "ک": "ك", "گ": "ك",
        "پ": "ب", "چ": "ج", "ژ": "ز", "ڑ": "ر", "ٹ": "ت", "ڈ": "د",
        "ں": "ن",
    }
    for k, v in repl.items():
        s = s.replace(k, v)
    return s


def collapse_ws(s: str) -> str:
    return re.sub(r"\s+", " ", s).strip()


def first_letter_of_name(name_norm: str) -> str:
    tok = name_norm.split()[0] if name_norm.split() else ""
    if tok.startswith("ال") and len(tok) > 3:
        tok = tok[2:]
    return tok[0] if tok else ""


def extract_years_from_norm(text_norm: str) -> list[int]:
    years = []
    for m in re.finditer(r"(?:سنه|مات|توفي|ولد)[^\d\n]{0,18}(\d{2,3})\b", text_norm):
        y = int(m.group(1))
        if 10 <= y <= 650:
            years.append(y)
    for m in re.finditer(r"(?:سنه|مات|توفي)\s+([ا-ي\s]{4,55})", text_norm):
        chunk = m.group(1)
        tokens = [
            t[1:] if (t.startswith("و") and len(t) > 2 and t[1:] in {**ONES, **TENS, **HUNDREDS}) else t
            for t in chunk.split()[:7]
        ]
        total = 0
        has_num = False
        i = 0
        while i < len(tokens):
            tok = tokens[i]
            if i + 1 < len(tokens) and tokens[i + 1] in ("مائه", "مئه", "مايه", "ميه") and tok in ONES:
                total += ONES[tok] * 100
                has_num = True
                i += 2
                continue
            if tok in HUNDREDS:
                total += HUNDREDS[tok]
                has_num = True
            elif tok in TENS:
                total += TENS[tok]
                has_num = True
            elif tok in ONES:
                total += ONES[tok]
                has_num = True
            elif tok in ("عشر", "عشره") and total > 0:
                total += 10
            elif has_num and tok not in ("و", "او", "في", "وقيل", "ال"):
                break
            i += 1
        if has_num and 10 <= total <= 650:
            years.append(total)
    return list(dict.fromkeys(years))


def load_edition_pages():
    editions = {}
    configs = [
        ("tahdhib_v01_02", "Tahdhib al-Tahdhib", "AAlexandrina-144997", "Vols 1-2 (1907 Hyderabad)", "tahdhib_v01_02__*.json", False),
        ("tahdhib_v03_04", "Tahdhib al-Tahdhib", "AAlexandrina-144998", "Vols 3-4 (1907 Hyderabad)", "tahdhib_v03_04__*.json", False),
        ("tahdhib_v05_06", "Tahdhib al-Tahdhib", "AAlexandrina-144999", "Vols 5-6 (1907 Hyderabad)", "tahdhib_v05_06__*.json", False),
        ("tahdhib_v07_08", "Tahdhib al-Tahdhib", "AAlexandrina-145000", "Vols 7-8 (1907 Hyderabad)", "tahdhib_v07_08__*.json", False),
        ("tahdhib_v09_10", "Tahdhib al-Tahdhib", "AAlexandrina-145001", "Vols 9-10 (1908 Hyderabad)", "tahdhib_v09_10__*.json", False),
        ("tahdhib_v11_12", "Tahdhib al-Tahdhib", "AAlexandrina-145002", "Vols 11-12 (1909 Hyderabad)", "tahdhib_v11_12__*.json", False),
        ("taqrib_1937", "Taqrib al-Tahdhib", "AAlexandrina-138043", "1937 Nawalkishur Lucknow", "taqrib_1937__*.json", False),
        ("taqrib_1308", "Taqrib al-Tahdhib", "AAlexandrina-088456", "1308 AH Lithograph", "taqrib_1308__*.json", False),
        ("mizan_1301", "Mizan al-Itidal", "AAlexandrina-128227", "Vol 1 (1301 AH Lucknow)", "mizan_1301__*.json", False),
        ("mizan_1325_v23", "Mizan al-Itidal", "AAlexandrina-104289", "Vols 2-3 (1325 AH Cairo)", "mizan_1325_v23__*.json", False),
        ("mizan_bajawi_v1", "Mizan al-Itidal", "Mizan_Al_Itidal_Thahabi", "Vol 1 (al-Bajawi 1963)", "mizan_bajawi__01_15344.json", True),
        ("mizan_bajawi_v2", "Mizan al-Itidal", "Mizan_Al_Itidal_Thahabi", "Vol 2 (al-Bajawi 1963)", "mizan_bajawi__02_15345.json", True),
        ("mizan_bajawi_v3", "Mizan al-Itidal", "Mizan_Al_Itidal_Thahabi", "Vol 3 (al-Bajawi 1963)", "mizan_bajawi__03_15346.json", True),
        ("mizan_bajawi_v4", "Mizan al-Itidal", "Mizan_Al_Itidal_Thahabi", "Vol 4 (al-Bajawi 1963)", "mizan_bajawi__04_15347.json", True),
    ]
    for ed_key, work, ident, vol_label, pat, multi in configs:
        files = sorted(PAGES_DIR.glob(pat))
        if not files:
            continue
        pages = json.loads(files[0].read_text(encoding="utf-8"))
        for p in pages:
            n_lines = norm_ar(p["text"])
            p["norm_lines"] = n_lines
            p["norm_flat"] = collapse_ws(n_lines)
        editions[ed_key] = {
            "work": work,
            "identifier": ident,
            "vol_label": vol_label,
            "is_multi_pdf": multi,
            "pages": pages,
        }
    return editions


def is_biography_page(norm_flat: str, work: str) -> bool:
    if work == "Tahdhib al-Tahdhib":
        return any(k in norm_flat for k in ("روي عن", "وعنه", "قال ابن", "قال ابو", "ذكره ابن", "ثقه", "صدوق", "ضعيف", "مات سنه", "صحابي"))
    if work == "Taqrib al-Tahdhib":
        return any(k in norm_flat for k in ("من الثالثه", "من الرابعه", "من الخامسه", "من السادسه", "من السابعه", "من الثامنه", "من التاسعه", "من العاشره", "صحابي", "ثقه", "صدوق", "مقبول", "ضعيف", "مات سنه"))
    if work == "Mizan al-Itidal":
        return any(k in norm_flat for k in ("روي عن", "وعنه", "قال ", "ضعيف", "مجهول", "متروك", "صدوق", "منكر", "كذاب", "عن "))
    return True


def token_ocr_re(tok: str) -> str:
    clean = tok[2:] if tok.startswith("ال") and len(tok) > 4 else tok
    # Handle common OCR variants like سليمان/سلمان, إسماعيل/اسمعيل, إبراهيم/ابرهيم
    variants = {re.escape(clean)}
    if clean == "سليمان":
        variants.add("سلمان")
    elif clean == "اسماعيل":
        variants.add("اسمعيل")
    elif clean == "ابراهيم":
        variants.add("ابرهيم")
    inner = "|".join(sorted(variants))
    prefix = "(?:ال)?" if (tok.startswith("ال") or len(clean) >= 3) else ""
    return f"{prefix}(?:{inner})"


def build_patterns(r: dict):
    name = collapse_ws(norm_ar(r.get("name") or ""))
    nick = collapse_ws(norm_ar(r.get("nickname") or ""))
    parts = [p.strip() for p in re.split(r"\bبن\b", name) if p.strip()]
    patterns = []

    def make_pat(p0, p1):
        p0_re = token_ocr_re(p0)
        p1_re = token_ocr_re(p1)
        # Allow optional 1-3 short sigla/footnote tokens between p0 and بن, and optional glued بن
        return re.compile(rf"(?<![ا-ي]){p0_re}(?:\s+[^\s]{{1,7}}){{0,3}}\s+(?:ا?بن|وين|ين|پن|ن)\s*{p1_re}(?![ا-ي])")

    if len(parts) >= 2:
        p0 = parts[0].split()[0]
        p1 = parts[1].split()[0]
        if len(p0) >= 2 and len(p1) >= 2:
            patterns.append(("ism_ab", make_pat(p0, p1), f"{p0} بن {p1}", first_letter_of_name(p0)))

    if nick and nick != name:
        nparts = [p.strip() for p in re.split(r"\bبن\b", nick) if p.strip()]
        if len(nparts) >= 2:
            np0 = nparts[0].split()[0]
            np1 = nparts[1].split()[0]
            if len(np0) >= 2 and len(np1) >= 2:
                if np1 in ("ابي", "ابو") and len(nparts[1].split()) >= 2:
                    np1_second = nparts[1].split()[1]
                    pat = re.compile(rf"(?<![ا-ي]){token_ocr_re(np0)}(?:\s+[^\s]{{1,7}}){{0,3}}\s+(?:ا?بن|ين)\s*(?:ابي|ابو)\s+{re.escape(np1_second)}(?![ا-ي])")
                    patterns.append(("nick_ism_ab", pat, f"{np0} بن ابي {np1_second}", first_letter_of_name(np0)))
                elif not any(l == f"{np0} بن {np1}" for _, _, l, _ in patterns):
                    patterns.append(("nick_ism_ab", make_pat(np0, np1), f"{np0} بن {np1}", first_letter_of_name(np0)))
        elif nick.startswith("ابو "):
            toks = nick.split()
            if len(toks) >= 3:
                patterns.append(("kunya_shuhra", re.compile(rf"{re.escape(toks[0])}\s+{re.escape(toks[1])}\s+{token_ocr_re(toks[2])}"), " ".join(toks[:3]), "ك"))

    return patterns, parts


def check_heading_context(lines_text: str, start_idx: int, work: str) -> tuple[bool, str]:
    line_start = lines_text.rfind("\n", 0, start_idx) + 1
    prefix_on_line = lines_text[line_start:start_idx].strip()
    prev_window = lines_text[max(0, start_idx - 45):start_idx]

    if SANAD_BEFORE_RE.search(prev_window):
        return False, "sanad_citation"

    if work == "Mizan al-Itidal":
        if re.search(r"(?:^|\s)\d{1,5}\s*[-–=\[]\s*$", prefix_on_line) or re.search(r"^\s*[\[«#\*\d\s\-–=]*$", prefix_on_line):
            return True, "mizan_heading"
        return False, "mizan_inline"

    if work == "Tahdhib al-Tahdhib":
        if any(w in prefix_on_line for w in ("عن", "نا", "ثنا", "بن", "قال", "وعن", "سمع", "وروي", "وحدث", "رواه", "والحسن", "واحمد")):
            return False, "tahdhib_sanad"
        if prefix_on_line == "" or re.search(r"(?:^|[#\*\[€¢«»\d]|(?:^|\s)(?:ع|خ|م|د|ت|س|ق|بخ|مد|عس|ل|ي|ف|٤|تمييز)\s*[-–]*\s*$)", prefix_on_line):
            if len(prefix_on_line) <= 20:
                return True, "tahdhib_heading"
        return False, "tahdhib_inline"

    if work == "Taqrib al-Tahdhib":
        if len(prefix_on_line) <= 18 and not any(w in prefix_on_line for w in ("عن", "ثنا", "نا", "قال", "بن")):
            return True, "taqrib_heading"
        return False, "taqrib_inline"

    return False, "unknown"


def slice_entry_window(pages_list: list, page_idx: int, start_idx: int, work: str) -> str:
    """Slice from the matched heading across up to 2 continuation pages, stopping at next entry heading."""
    lines_text = pages_list[page_idx]["norm_lines"]
    tail = lines_text[start_idx:]
    # Strip running page header on continuation pages before appending
    for offset in (1, 2):
        if len(tail) >= 2200 or page_idx + offset >= len(pages_list):
            break
        nxt = pages_list[page_idx + offset]["norm_lines"]
        nl = nxt.find("\n")
        nxt_body = nxt[nl + 1 :] if nl != -1 and nl < 90 else nxt
        tail += "\n" + nxt_body
    tail = tail[:2600]

    if work == "Mizan al-Itidal":
        m = NEXT_ENTRY_MIZAN_RE.search(tail, pos=25)
        if m:
            return tail[: m.start()]
    elif work == "Tahdhib al-Tahdhib":
        m = NEXT_ENTRY_TAHDHIB_RE.search(tail, pos=35)
        if m:
            return tail[: m.start()]
    elif work == "Taqrib al-Tahdhib":
        return tail[:260]
    return tail


def evaluate_entry_match(r: dict, pages_list: list, page_idx: int, match_start: int, match_text: str, q_kind: str, work: str, name_parts: list):
    lines_text = pages_list[page_idx]["norm_lines"]
    is_heading, ctx_kind = check_heading_context(lines_text, match_start, work)
    if not is_heading:
        return None

    win = slice_entry_window(pages_list, page_idx, match_start, work)
    win_flat = collapse_ws(win)

    signals = []
    details = {"ctx_kind": ctx_kind}

    # 1. Grandfather / extended nasab IMMEDIATELY in the heading line (first 95 chars)
    if len(name_parts) >= 3:
        jadd = name_parts[2].split()[0]
        jadd_clean = jadd[2:] if jadd.startswith("ال") and len(jadd) > 4 else jadd
        head_seg = win_flat[:100]
        # Require بن <jadd> or ابن <jadd> in heading!
        if len(jadd_clean) >= 3 and re.search(rf"(?:ا?بن|ين)\s*{re.escape(jadd_clean)}", head_seg):
            signals.append("grandfather_nasab")
            details["grandfather"] = jadd

    # 2. Death year (within +/- 2 years)
    kg_death = r.get("death_year")
    page_years = extract_years_from_norm(win_flat)
    if kg_death and page_years:
        if any(abs(y - kg_death) <= 2 for y in page_years):
            signals.append("death_year")
            details["matched_years"] = page_years
        else:
            details["entry_years_mismatch"] = page_years

    # 3. Nisba / geography (only specific nisba/city tokens, exclude overly broad words like الكوفي/البصري ONLY? No, keep cities but require exact nisba or iqama in the entry!)
    geo_tokens = set()
    for field in ("nasab", "iqama", "death_place"):
        val = r.get(field) or ""
        for tok in re.split(r"[،,\s]+", collapse_ws(norm_ar(val))):
            tok = tok.strip()
            if len(tok) >= 4:
                geo_tokens.add(tok)
                if tok.startswith("ال") and len(tok) > 5:
                    geo_tokens.add(tok[2:])
    matched_geo = [g for g in sorted(geo_tokens) if re.search(rf"(?<![ا-ي]){re.escape(g)}(?![ا-ي])", win_flat[:700])]
    if matched_geo:
        signals.append("nisba_or_geography")
        details["matched_geo"] = matched_geo[:4]

    # 4. Kunya or shuhra independent match
    nick = collapse_ws(norm_ar(r.get("nickname") or ""))
    if nick and q_kind not in ("nick_ism_ab", "kunya_shuhra"):
        m_kunya = re.search(r"ابو\s+\S+", nick)
        if m_kunya and m_kunya.group(0) in win_flat[:350]:
            signals.append("kunya_or_shuhra")
            details["kunya"] = m_kunya.group(0)
        else:
            last_tok = nick.split()[-1] if nick.split() else ""
            last_clean = last_tok[2:] if last_tok.startswith("ال") and len(last_tok) > 4 else last_tok
            if len(last_clean) >= 4 and last_clean not in match_text and re.search(rf"(?<![ا-ي]){re.escape(last_clean)}(?![ا-ي])", win_flat[:350]):
                signals.append("kunya_or_shuhra")
                details["shuhra"] = last_tok

    # 5. Rank / evaluation alignment
    rank = collapse_ws(norm_ar(r.get("rank") or ""))
    eval_hits = [
        kw for kw in ("ثقه", "صدوق", "ضعيف", "متروك", "كذاب", "مجهول", "مقبول", "صحابي", "يدلس", "اختلط", "لا باس به", "ليس بالقوي", "منكر الحديث")
        if kw in rank and kw in win_flat
    ]
    if eval_hits:
        signals.append("evaluation_alignment")
        details["eval_hits"] = eval_hits

    # 6. Year conflict check
    year_conflict = False
    if kg_death and page_years and not any(abs(y - kg_death) <= 10 for y in page_years):
        year_conflict = True
        details["year_conflict"] = {"kg": kg_death, "entry": page_years}

    return {
        "q_kind": q_kind,
        "matched_text": match_text,
        "signals": signals,
        "signal_count": len(signals),
        "year_conflict": year_conflict,
        "details": details,
        "snippet": pages_list[page_idx]["text"][max(0, match_start - 30) : match_start + 380],
    }


def volume_allows_letter(ed_key: str, work: str, first_char: str) -> bool:
    if not first_char:
        return True
    if first_char == "ك":  # Kunya search
        return True
    if work == "Tahdhib al-Tahdhib":
        allowed = TAHDHIB_VOL_LETTERS.get(ed_key)
        return (first_char in allowed) if allowed else True
    if work == "Mizan al-Itidal":
        allowed = MIZAN_VOL_LETTERS.get(ed_key)
        return (first_char in allowed) if allowed else True
    return True


def search_work(r: dict, editions: dict, work_name: str):
    patterns, name_parts = build_patterns(r)
    hits = []
    for ed_key, ed in editions.items():
        if ed["work"] != work_name:
            continue
        pages_list = ed["pages"]
        for q_kind, pat, q_label, fchar in patterns:
            if not volume_allows_letter(ed_key, work_name, fchar):
                continue
            for p_idx, page in enumerate(pages_list):
                if not is_biography_page(page["norm_flat"], work_name):
                    continue
                lines_text = page["norm_lines"]
                for m in pat.finditer(lines_text):
                    scored = evaluate_entry_match(
                        r, pages_list, p_idx, m.start(), m.group(0), q_kind, work_name, name_parts
                    )
                    if scored:
                        leaf = page["leaf"]
                        ident = ed["identifier"]
                        scan_url = (
                            f"https://archive.org/details/{ident}/page/n{leaf}"
                            if not ed["is_multi_pdf"]
                            else f"https://archive.org/details/{ident}"
                        )
                        img_url = (
                            f"https://archive.org/download/{ident}/page/n{leaf}.jpg"
                            if not ed["is_multi_pdf"]
                            else None
                        )
                        hits.append({
                            "edition_key": ed_key,
                            "edition_label": ed["vol_label"],
                            "identifier": ident,
                            "leaf": leaf,
                            "scan_url": scan_url,
                            "image_url": img_url,
                            "query_label": q_label,
                            **scored,
                        })
    dedup = {}
    for h in hits:
        k = (h["edition_key"], h["leaf"])
        if k not in dedup or h["signal_count"] > dedup[k]["signal_count"]:
            dedup[k] = h
    out = list(dedup.values())
    out.sort(key=lambda h: (0 if h["year_conflict"] else 1, h["signal_count"]), reverse=True)
    return out


def classify_narrator(r: dict, tahdhib_hits: list, taqrib_hits: list, mizan_hits: list):
    all_hits = tahdhib_hits + taqrib_hits + mizan_hits
    if not all_hits:
        return "UNMATCHED", None

    non_conflict = [h for h in all_hits if not h["year_conflict"]]
    if not non_conflict:
        return "UNMATCHED", all_hits[0]
    best = max(non_conflict, key=lambda h: (h["signal_count"], 1 if h["edition_key"].startswith("tahdhib") else 0))

    distinct_tahdhib = []
    for h in [x for x in tahdhib_hits if not x["year_conflict"]]:
        if not distinct_tahdhib or h["edition_key"] != distinct_tahdhib[-1]["edition_key"] or abs(h["leaf"] - distinct_tahdhib[-1]["leaf"]) > 3:
            distinct_tahdhib.append(h)

    is_homonym_kg = (r.get("hadith_kg_name_count") or 1) > 1
    if best["signal_count"] >= 2:
        high_distinct = [h for h in distinct_tahdhib if h["signal_count"] >= 2]
        if len(high_distinct) > 1 and "death_year" not in best["signals"] and is_homonym_kg:
            return "AMBIGUOUS", best
        return "VERIFIED", best
    elif best["signal_count"] == 1:
        if len(distinct_tahdhib) >= 2 and is_homonym_kg:
            return "AMBIGUOUS", best
        return "PROBABLE", best
    else:
        return "AMBIGUOUS", best


def main():
    narrators = json.loads(SELECTED_PATH.read_text(encoding="utf-8"))
    editions = load_edition_pages()
    results = []
    status_counts = {}
    work_hit_counts = {"Tahdhib al-Tahdhib": 0, "Taqrib al-Tahdhib": 0, "Mizan al-Itidal": 0}
    stratum_stats = {}

    for idx, r in enumerate(narrators, 1):
        t_hits = search_work(r, editions, "Tahdhib al-Tahdhib")
        q_hits = search_work(r, editions, "Taqrib al-Tahdhib")
        m_hits = search_work(r, editions, "Mizan al-Itidal")

        if t_hits:
            work_hit_counts["Tahdhib al-Tahdhib"] += 1
        if q_hits:
            work_hit_counts["Taqrib al-Tahdhib"] += 1
        if m_hits:
            work_hit_counts["Mizan al-Itidal"] += 1

        status, best = classify_narrator(r, t_hits, q_hits, m_hits)
        status_counts[status] = status_counts.get(status, 0) + 1
        strat = r.get("pilot_stratum", "unknown")
        stratum_stats.setdefault(strat, {})
        stratum_stats[strat][status] = stratum_stats[strat].get(status, 0) + 1

        results.append({
            "pilot_index": idx,
            "rawi_id": r["id"],
            "name": r["name"],
            "nickname": r["nickname"],
            "rank": r["rank"],
            "death_year": r["death_year"],
            "nasab": r["nasab"],
            "iqama": r.get("iqama"),
            "tabaka": r.get("tabaka"),
            "hadith_kg_name_count": r.get("hadith_kg_name_count"),
            "pilot_stratum": strat,
            "classification": status,
            "best_match": best,
            "tahdhib_hit_count": len(t_hits),
            "taqrib_hit_count": len(q_hits),
            "mizan_hit_count": len(m_hits),
            "tahdhib_top": t_hits[:3],
            "taqrib_top": q_hits[:3],
            "mizan_top": m_hits[:3],
        })

    summary = {
        "total_narrators": len(narrators),
        "classification_counts": status_counts,
        "work_presence_counts": work_hit_counts,
        "stratum_breakdown": stratum_stats,
    }
    OUT_PATH.write_text(json.dumps({"summary": summary, "results": results}, ensure_ascii=False, indent=2), encoding="utf-8")
    print("=== 100-Narrator Pilot Summary (Volume-Routed + Entry-Sliced) ===")
    print(json.dumps(summary, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
