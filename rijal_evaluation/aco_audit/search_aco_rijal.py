import json
import re
import urllib.parse
import urllib.request
from pathlib import Path

OUT_DIR = Path("rijal_evaluation/aco_audit")


def fetch(url: str) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (compatible; SadaqahAppsAudit/1.0)"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return r.read().decode("utf-8", errors="replace")


def strip_tags(s: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", s)).strip()


def parse_search_results(html: str) -> tuple[int, list[dict]]:
    m_tot = re.search(r'<span\s+class="numfound">\s*(\d+)\s*</span>', html, re.I | re.S)
    total = int(m_tot.group(1)) if m_tot else 0
    blocks = html.split('<div class="item flexrow">')[1:]
    items = []
    for blk in blocks:
        m_id = re.search(r"https://aco\.dlib\.nyu\.edu/book/([a-zA-Z0-9_\-]+)/", blk)
        if not m_id:
            continue
        bid = m_id.group(1)
        hi = re.findall(r'https?://[^\s"\'<>]+_hi\.pdf', blk, re.I)
        lo = re.findall(r'https?://[^\s"\'<>]+_lo\.pdf', blk, re.I)

        def grab_all(cls):
            return [strip_tags(m.group(1)) for m in re.finditer(rf'<div class="{cls}"[^>]*>(.*?)</div>', blk, re.S)]

        def grab_first(cls):
            vals = grab_all(cls)
            return vals[0] if vals else ""

        # Notice ACO cards often have both LTR English transliteration div and RTL Arabic div!
        titles = grab_all("md_title")
        authors = grab_all("md_authors")
        publishers = grab_all("md_publisher")
        pubplaces = grab_all("md_pubplace")
        pubdates = grab_all("md_pubdate")
        providers = grab_all("md_partner")
        subjects = grab_all("md_subjects")

        # Clean label prefixes
        def clean_val(s, labels):
            for lb in labels:
                s = re.sub(rf"^{re.escape(lb)}\s*", "", s)
            return s.strip()

        items.append({
            "book_id": bid,
            "book_url": f"https://aco.dlib.nyu.edu/book/{bid}/1",
            "title_latin": titles[0] if len(titles) > 0 else "",
            "title_arabic": titles[1] if len(titles) > 1 else "",
            "author_latin": clean_val(authors[0], ["Author:"]) if len(authors) > 0 else "",
            "author_arabic": clean_val(authors[1], ["المؤلف:", "الكاتب:"]) if len(authors) > 1 else "",
            "publisher_latin": clean_val(publishers[0], ["Publisher:"]) if len(publishers) > 0 else "",
            "publisher_arabic": clean_val(publishers[1], ["الناشر:"]) if len(publishers) > 1 else "",
            "pubplace_latin": clean_val(pubplaces[0], ["Place of Publication:"]) if len(pubplaces) > 0 else "",
            "pubplace_arabic": clean_val(pubplaces[1], ["مكان النشر:"]) if len(pubplaces) > 1 else "",
            "pubdate": clean_val(pubdates[0], ["Date of Publication:"]) if pubdates else "",
            "provider": clean_val(providers[0], ["Provider:"]) if providers else "",
            "subjects": clean_val(subjects[0], ["Subjects:"]) if subjects else "",
            "hi_pdf": hi[0] if hi else None,
            "lo_pdf": lo[0] if lo else None,
        })
    return total, items


def search_all_pages(field: str, query: str, scope: str = "containsAll", max_pages: int = 12):
    all_items = []
    page = 1
    total = 0
    while page <= max_pages:
        url = f"https://aco.dlib.nyu.edu/search?{field}={urllib.parse.quote(query)}&scope={scope}&page={page}"
        html = fetch(url)
        tot, items = parse_search_results(html)
        if tot:
            total = tot
        if not items:
            break
        all_items.extend(items)
        if len(all_items) >= total or len(items) < 10:
            break
        page += 1
    return total, all_items


def main():
    queries = [
        ("ibn_hajar_author", "author", "ابن حجر", "containsAll", 10),
        ("dhahabi_author", "author", "الذهبي", "containsAll", 6),
        ("abi_hatim_author", "author", "ابن أبي حاتم", "containsAll", 5),
        ("mizzi_q", "q", "المزي", "containsAll", 5),
        ("ibn_hibban_q", "q", "ابن حبان", "containsAll", 5),
        ("ibn_adi_q", "q", "ابن عدي", "containsAll", 3),
        ("taqrib_title_all", "title", "تقريب التهذيب", "containsAll", 3),
        ("taqrib_title_lat", "title", "Taqrib al-Tahdhib", "containsAll", 3),
        ("tahdhib_title_all", "title", "تهذيب التهذيب", "containsAll", 3),
        ("tahdhib_kamal_all", "title", "تهذيب الكمال", "containsAll", 3),
        ("mizan_title_all", "title", "ميزان الاعتدال", "containsAll", 3),
        ("jarh_title_all", "title", "الجرح والتعديل", "containsAll", 3),
        ("lisan_title_all", "title", "لسان الميزان", "containsAll", 3),
        ("thiqat_title_all", "title", "الثقات", "containsAll", 3),
        ("kamil_duafa_all", "title", "ضعفاء الرجال", "containsAll", 3),
        ("tartib_tahdhib", "title", "ترتيب التهذيب", "containsAll", 3),
    ]

    catalog = {}
    summary = {}
    for key, field, q, scope, max_p in queries:
        tot, items = search_all_pages(field, q, scope, max_p)
        summary[key] = {"field": field, "query": q, "scope": scope, "total_reported": tot, "fetched": len(items)}
        print(f"[{key:20s}] {field}={q} -> total={tot}, fetched={len(items)}")
        for it in items:
            bid = it["book_id"]
            if bid not in catalog:
                catalog[bid] = {**it, "matched_queries": [key]}
            else:
                if key not in catalog[bid]["matched_queries"]:
                    catalog[bid]["matched_queries"].append(key)

    (OUT_DIR / "aco_full_catalog_hits.json").write_text(
        json.dumps({"searches": summary, "books": catalog}, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(f"\nTotal unique ACO items collected: {len(catalog)}")
    print("\n=== Filtering for Rijāl / Hadīth Authorities Candidates ===")
    rijal_kws = ("تهذيب", "تقريب", "ميزان", "لسان", "الجرح", "الثقات", "ضعفاء", "الكمال", "الإصابة", "الاصابة", "تاريخ", "تذكرة", "طبقات", "ترتيب", "العلل", "صحيح")
    for bid, info in sorted(catalog.items(), key=lambda kv: (kv[1]["title_latin"], kv[0])):
        t_all = (info["title_latin"] + " " + info["title_arabic"]).lower()
        if any(kw in t_all or kw in info["title_arabic"] for kw in rijal_kws):
            print(f"  {bid:20s} | {info['title_latin'][:42]:42s} | {info['title_arabic'][:35]:35s} | {info['pubdate']} | {info['pubplace_latin']} | {info['provider']}")


if __name__ == "__main__":
    main()
