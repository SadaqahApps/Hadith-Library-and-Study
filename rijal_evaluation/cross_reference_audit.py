#!/usr/bin/env python3
"""
Read-only empirical cross-reference audit of external Islamic rijal datasets
against EmadJumaah/hadith-kg (49,844 rawis).
"""
import ast
import csv
import json
import re
import zipfile
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path("rijal_evaluation")

DIACRITICS_RE = re.compile(r"[\u064B-\u065F\u0670\u06D6-\u06ED]")
ALEF_RE = re.compile(r"[أإآٱ]")
SPACES_RE = re.compile(r"\s+")


def norm_ar(text: str) -> str:
    if not text:
        return ""
    t = DIACRITICS_RE.sub("", text)
    t = ALEF_RE.sub("ا", t)
    t = t.replace("\u0640", "").replace("ى", "ي").replace("ة", "ه").replace("ی", "ي").replace("ک", "ك")
    t = re.sub(r"[^\u0600-\u06FF0-9\s]", " ", t)
    return SPACES_RE.sub(" ", t).strip()


def parse_year(raw) -> int | None:
    if raw is None:
        return None
    s = str(raw).strip()
    if not s or s in ("-", "NA", "0"):
        return None
    m = re.search(r"(\d{1,4})", s)
    return int(m.group(1)) if m else None


def extract_ar_from_kaggle(name_str: str) -> str:
    if not name_str:
        return ""
    m = re.search(r"\(\s*([\u0600-\u06FF][\u0600-\u06FF\s\u0640ـ]+)", name_str)
    if not m:
        m = re.search(r"([\u0600-\u06FF][\u0600-\u06FF\s\u0640ـ]+)", name_str)
    if not m:
        return ""
    ar = m.group(1).strip()
    ar = re.sub(r"\s*(?:رضي الله عن[هما]+|صلى الله عليه[\s\S]*|عليه السلام.*)$", "", ar).strip()
    return ar


def main():
    hkg_rawis = json.load(open(ROOT / "hadith_kg_rawis.json", encoding="utf-8"))
    print(f"Loaded Hadith-KG rawis: {len(hkg_rawis):,}")

    hkg_by_id = {r["id"]: r for r in hkg_rawis}
    hkg_by_norm = defaultdict(list)
    hkg_by_nick_norm = defaultdict(list)
    empty_nick = sum(1 for r in hkg_rawis if not (r.get("nickname") or "").strip())
    same_nick = sum(1 for r in hkg_rawis if (r.get("nickname") or "").strip() == (r.get("name") or "").strip())
    print(f"Hadith-KG empty nickname={empty_nick}, nickname==name={same_nick}")

    for r in hkg_rawis:
        n1 = norm_ar(r.get("name", ""))
        n2 = norm_ar(r.get("nickname", ""))
        if n1:
            hkg_by_norm[n1].append(r)
        if n2 and n2 != n1:
            hkg_by_nick_norm[n2].append(r)

    def match_record(ext_id, ext_name, ext_alts, ext_death, ext_nasab, ext_city, source_name):
        n_ext = norm_ar(ext_name)
        cands = list(hkg_by_norm.get(n_ext, []))
        matched_via = "primary_name"
        if not cands:
            for alt in ext_alts:
                na = norm_ar(alt)
                if na and na in hkg_by_norm:
                    cands.extend(hkg_by_norm[na])
                    matched_via = "alt_name"
                    break
        if not cands and n_ext in hkg_by_nick_norm:
            cands.extend(hkg_by_nick_norm[n_ext])
            matched_via = "nickname"

        # Deduplicate candidates by id
        seen = set()
        uniq = []
        for c in cands:
            if c["id"] not in seen:
                seen.add(c["id"])
                uniq.append(c)
        cands = uniq

        if not cands:
            return {
                "rawi_id": None,
                "external_id": str(ext_id),
                "hadith_kg_name": None,
                "external_name": ext_name,
                "alternative_names": ext_alts[:5],
                "matching_evidence": f"No normalized Arabic match for '{n_ext}'",
                "source": source_name,
                "match_confidence": 0.0,
                "verification_status": "No match",
            }

        if len(cands) > 1:
            # Try disambiguating by death_year
            if ext_death is not None:
                yr_cands = [c for c in cands if c.get("death_year") is not None and abs(c["death_year"] - ext_death) <= 2]
                if len(yr_cands) == 1:
                    c = yr_cands[0]
                    return {
                        "rawi_id": c["id"],
                        "external_id": str(ext_id),
                        "hadith_kg_name": c["name"],
                        "external_name": ext_name,
                        "alternative_names": ext_alts[:5],
                        "matching_evidence": f"{matched_via} ({len(cands)} homonyms) disambiguated uniquely by death_year ({c['death_year']} vs {ext_death})",
                        "source": source_name,
                        "match_confidence": 0.90,
                        "verification_status": "Verified",
                    }
            return {
                "rawi_id": [c["id"] for c in cands[:5]],
                "external_id": str(ext_id),
                "hadith_kg_name": cands[0]["name"],
                "external_name": ext_name,
                "alternative_names": ext_alts[:5],
                "matching_evidence": f"{matched_via} collides with {len(cands)} Hadith-KG rawis (homonyms); death_year ext={ext_death}",
                "source": source_name,
                "match_confidence": 0.35,
                "verification_status": "Ambiguous",
            }

        # Exactly 1 candidate in Hadith-KG
        c = cands[0]
        h_death = c.get("death_year")
        h_nasab = norm_ar(c.get("nasab") or "")
        e_nasab = norm_ar(ext_nasab or "")
        h_city = norm_ar(c.get("iqama") or "")
        e_city = norm_ar(ext_city or "")

        ev = [f"unique {matched_via}"]
        score = 0.65
        conflict = False
        if ext_death is not None and h_death is not None:
            diff = abs(h_death - ext_death)
            if diff <= 2:
                ev.append(f"death_year match ({h_death} vs {ext_death})")
                score += 0.25
            elif diff <= 5:
                ev.append(f"death_year near ({h_death} vs {ext_death})")
                score += 0.10
            else:
                ev.append(f"CONFLICT death_year ({h_death} vs {ext_death})")
                conflict = True
        if e_nasab and h_nasab:
            e_toks = set(e_nasab.split())
            h_toks = set(h_nasab.split())
            overlap = e_toks & h_toks
            if overlap:
                ev.append(f"nasab overlap ({', '.join(list(overlap)[:3])})")
                score += 0.08
        if e_city and h_city and (e_city in h_city or h_city in e_city):
            ev.append(f"city match ({c.get('iqama')})")
            score += 0.05

        if conflict:
            status = "Ambiguous"
            score = min(score, 0.40)
        elif score >= 0.85:
            status = "Verified"
        else:
            status = "Probable"

        return {
            "rawi_id": c["id"],
            "external_id": str(ext_id),
            "hadith_kg_name": c["name"],
            "external_name": ext_name,
            "alternative_names": ext_alts[:5],
            "matching_evidence": "; ".join(ev),
            "source": source_name,
            "match_confidence": round(min(score, 0.99), 2),
            "verification_status": status,
        }

    summary = {}
    sample_table = []

    # --- 1. AR-Sanad 280K ---
    ar_rows = list(csv.DictReader(open(ROOT / "ar_sanad" / "Narrators_data.csv", encoding="utf-8")))
    ar_stats = Counter()
    ar_id_same_name = 0
    ar_id_checked = 0
    ar_examples = {"Verified": [], "Probable": [], "Ambiguous": [], "No match": []}
    for r in ar_rows:
        eid = int(r["id"])
        ename = r["name"].split("،")[0].strip()
        try:
            alts = ast.literal_eval(r.get("namings") or "[]")
        except Exception:
            alts = []
        if eid in hkg_by_id:
            ar_id_checked += 1
            if norm_ar(hkg_by_id[eid]["name"]) == norm_ar(ename):
                ar_id_same_name += 1
        res = match_record(eid, ename, alts, parse_year(r.get("death_year")), r.get("nasab"), r.get("living_city"), "AR-Sanad 280K")
        st = res["verification_status"]
        ar_stats[st] += 1
        if len(ar_examples[st]) < 3 and (st != "No match" or len(ar_examples[st]) < 2):
            ar_examples[st].append(res)
    summary["AR-Sanad 280K (18,298)"] = {
        "total_external": len(ar_rows),
        "statuses": dict(ar_stats),
        "same_numeric_id_name_match": f"{ar_id_same_name}/{ar_id_checked}",
    }
    for k in ("Verified", "Probable", "Ambiguous", "No match"):
        sample_table.extend(ar_examples[k])

    # --- 2. hatemben/hadithdb (1,524 Bukhari narrators) ---
    ext = json.load(open(ROOT / "itqan" / "src_external_narrators_db.json", encoding="utf-8"))
    hb_stats = Counter()
    hb_id_same = 0
    hb_examples = {"Verified": [], "Probable": [], "Ambiguous": [], "No match": []}
    for eid, row in ext.items():
        d = row.get("data") or {}
        ename = re.sub(r"^[\s:]+", "", (d.get("الاسم") or row.get("name") or "")).split("(")[0].strip()
        alts = [row.get("name", ""), d.get("الشهرة", "")]
        alts = [a for a in alts if a]
        if int(eid) in hkg_by_id and norm_ar(hkg_by_id[int(eid)]["name"]) == norm_ar(ename):
            hb_id_same += 1
        res = match_record(eid, ename, alts, parse_year(d.get("تاريخ الوفاة")), d.get("النسب"), d.get("بلد الإقامة"), "hatemben/hadithdb (Itqan ext)")
        st = res["verification_status"]
        hb_stats[st] += 1
        if len(hb_examples[st]) < 2:
            hb_examples[st].append(res)
    summary["hatemben/hadithdb (1,524)"] = {
        "total_external": len(ext),
        "statuses": dict(hb_stats),
        "same_numeric_id_name_match": f"{hb_id_same}/{len(ext)}",
    }
    for k in ("Verified", "Probable", "Ambiguous", "No match"):
        sample_table.extend(hb_examples[k])

    # --- 3. SemanticHadith V2 (6,786 :HN*) ---
    sh_narrs = []
    with zipfile.ZipFile(ROOT / "semantichadith_v2" / "SemanticHadithKGV2.ttl.zip") as zf:
        with zf.open(zf.namelist()[0]) as f:
            cur = None
            for raw in f:
                line = raw.decode("utf-8", errors="replace")
                s = line.strip()
                if s.startswith("###  http://www.semantichadith.com/ontology/HN"):
                    if cur and cur.get("id"):
                        sh_narrs.append(cur)
                    cur = {"frag": s.split("/")[-1], "id": None, "name": "", "pop": "", "lineage": "", "death": "", "res": ""}
                elif cur is not None:
                    if s.startswith(":narratorID "):
                        m = re.search(r"(\d+)", s)
                        if m: cur["id"] = int(m.group(1))
                    elif s.startswith(":name "):
                        m = re.search(r'"([^"]+)"', s)
                        if m: cur["name"] = m.group(1).replace("@ar", "").strip()
                    elif s.startswith(":popularName "):
                        m = re.search(r'"([^"]+)"', s)
                        if m: cur["pop"] = m.group(1).strip()
                    elif s.startswith(":lineage "):
                        m = re.search(r'"([^"]+)"', s)
                        if m: cur["lineage"] = m.group(1).strip()
                    elif s.startswith(":deathYear "):
                        m = re.search(r'"([^"]+)"', s)
                        if m: cur["death"] = m.group(1).strip()
                    elif s.startswith(":residence "):
                        m = re.search(r'"([^"]+)"', s)
                        if m: cur["res"] = m.group(1).strip()
            if cur and cur.get("id"):
                sh_narrs.append(cur)

    sh_stats = Counter()
    sh_id_same = 0
    sh_examples = {"Verified": [], "Probable": [], "Ambiguous": [], "No match": []}
    for n in sh_narrs:
        if n["id"] in hkg_by_id and norm_ar(hkg_by_id[n["id"]]["name"]) == norm_ar(n["name"]):
            sh_id_same += 1
        alts = [n["pop"]] if n["pop"] else []
        res = match_record(n["frag"], n["name"], alts, parse_year(n["death"]), n["lineage"], n["res"], "SemanticHadith V2")
        st = res["verification_status"]
        sh_stats[st] += 1
        if len(sh_examples[st]) < 2:
            sh_examples[st].append(res)
    summary["SemanticHadith V2 (6,786)"] = {
        "total_external": len(sh_narrs),
        "statuses": dict(sh_stats),
        "same_numeric_id_name_match": f"{sh_id_same}/{len(sh_narrs)}",
    }
    for k in ("Verified", "Probable", "Ambiguous", "No match"):
        sample_table.extend(sh_examples[k])

    # --- 4. Kaggle Hadith Narrators (24,326) ---
    kg_rows = list(csv.DictReader(open(ROOT / "itqan" / "src_kaggle_rawis.csv", encoding="utf-8")))
    kg_stats = Counter()
    kg_id_same = 0
    kg_examples = {"Verified": [], "Probable": [], "Ambiguous": [], "No match": []}
    for r in kg_rows:
        eid = int(r["scholar_indx"])
        ar_name = extract_ar_from_kaggle(r.get("name", ""))
        if eid in hkg_by_id and ar_name and norm_ar(hkg_by_id[eid]["name"]) == norm_ar(ar_name):
            kg_id_same += 1
        res = match_record(eid, ar_name or r.get("name", ""), [r.get("name", "")], parse_year(r.get("death_date_hijri")), "", r.get("places_of_stay"), "Kaggle (muslimscholars.info)")
        st = res["verification_status"]
        kg_stats[st] += 1
        if len(kg_examples[st]) < 2:
            kg_examples[st].append(res)
    summary["Kaggle / muslimscholars.info (24,326)"] = {
        "total_external": len(kg_rows),
        "statuses": dict(kg_stats),
        "same_numeric_id_name_match": f"{kg_id_same}/{len(kg_rows)}",
    }
    for k in ("Verified", "Probable", "Ambiguous", "No match"):
        sample_table.extend(kg_examples[k])

    # --- 5. Itqan Live Sample (profiles_abandoned.json: 1,386) + gk_id check ---
    pa = json.load(open(ROOT / "itqan" / "live_profiles_abandoned.json", encoding="utf-8"))
    itq_stats = Counter()
    gk_verified = 0
    gk_mismatch = 0
    gk_examples = []
    for pid, p in pa.items():
        if "gk_id" in p:
            gkid = int(p["gk_id"])
            h = hkg_by_id.get(gkid)
            if h:
                if norm_ar(h["name"]) == norm_ar(p["full_name"]) or any(norm_ar(h["name"]) == norm_ar(a) for a in p.get("namings", [])):
                    gk_verified += 1
                else:
                    gk_mismatch += 1
                    if len(gk_examples) < 5:
                        gk_examples.append({
                            "gk_id": gkid,
                            "itqan_id": pid,
                            "itqan_name": p["full_name"],
                            "hadith_kg_name": h["name"],
                            "method": p.get("gk_match_method"),
                            "itqan_death": p.get("death"),
                            "hkg_death": h.get("death_year"),
                        })
        res = match_record(pid, p["full_name"], p.get("namings", []), parse_year(p.get("death")), p.get("nasab"), p.get("city"), "Itqan (abandoned live sample)")
        itq_stats[res["verification_status"]] += 1

    summary["Itqan Live Abandoned Sample (1,386)"] = {
        "total_external": len(pa),
        "statuses": dict(itq_stats),
        "gk_id_present": gk_verified + gk_mismatch,
        "gk_id_name_matched": gk_verified,
        "gk_id_name_divergent": gk_mismatch,
        "gk_divergent_samples": gk_examples,
    }

    out = {"summary": summary, "cross_reference_sample_table": sample_table}
    with open(ROOT / "cross_reference_evaluation.json", "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=2)

    print("\n=== CROSS-REFERENCE SUMMARY ===")
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    print(f"\nSaved {len(sample_table)} concrete cross-reference examples to rijal_evaluation/cross_reference_evaluation.json")


if __name__ == "__main__":
    main()
