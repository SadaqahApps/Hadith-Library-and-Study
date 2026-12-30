import json
import urllib.parse
from pathlib import Path
from search_aco_rijal import search_all_pages

OUT_DIR = Path("rijal_evaluation/aco_audit")

queries = [
    # Broad single-word & Latin/Arabic author/title searches
    ("q_taqrib_ar", "title", "تقريب", "containsAll", 10),
    ("q_taqrib_lat", "title", "Taqrib", "containsAll", 10),
    ("q_tahdhib_ar", "title", "تهذيب", "containsAll", 10),
    ("q_tahdhib_lat", "title", "Tahdhib", "containsAll", 10),
    ("q_mizan_ar", "title", "ميزان", "containsAll", 10),
    ("q_mizan_lat", "title", "Mizan", "containsAll", 10),
    ("q_jarh_ar", "title", "الجرح", "containsAll", 10),
    ("q_jarh_lat", "title", "Jarh", "containsAll", 10),
    ("q_lisan_ar", "title", "لسان", "containsAll", 10),
    ("q_lisan_lat", "title", "Lisan", "containsAll", 10),
    ("q_thiqat_ar", "title", "الثقات", "containsAll", 10),
    ("q_thiqat_lat", "title", "Thiqat", "containsAll", 10),
    ("q_duafa_ar", "title", "ضعفاء", "containsAll", 10),
    ("q_duafa_lat", "title", "Duafa", "containsAll", 10),
    ("q_kamal_ar", "title", "الكمال", "containsAll", 10),
    ("q_kamal_lat", "title", "Kamal", "containsAll", 10),
    # Author broad queries
    ("auth_hajar_lat", "author", "Ibn Hajar", "containsAll", 10),
    ("auth_dhahabi_lat", "author", "Dhahabi", "containsAll", 10),
    ("auth_abi_hatim_lat", "author", "Abi Hatim", "containsAll", 10),
    ("auth_mizzi_lat", "author", "Mizzi", "containsAll", 10),
    ("auth_hibban_lat", "author", "Ibn Hibban", "containsAll", 10),
    ("auth_adi_lat", "author", "Ibn Adi", "containsAll", 10),
    # Full q search for key phrases
    ("q_ibn_adi", "q", "ابن عدي", "containsAll", 5),
    ("q_mizzi_ar", "q", "المزي", "containsAll", 5),
    ("q_asqalani", "q", "العسقلاني", "containsAll", 10),
    ("q_rijal_subject", "subject", "Hadith -- Authorities", "containsAll", 25),
]

catalog = {}
summary = {}
for key, field, q, scope, max_p in queries:
    tot, items = search_all_pages(field, q, scope, max_p)
    summary[key] = {"field": field, "query": q, "scope": scope, "total_reported": tot, "fetched": len(items)}
    print(f"[{key:20s}] total={tot:4d} fetched={len(items):3d}")
    for it in items:
        bid = it["book_id"]
        if bid not in catalog:
            catalog[bid] = {**it, "matched_queries": [key]}
        elif key not in catalog[bid]["matched_queries"]:
            catalog[bid]["matched_queries"].append(key)

(OUT_DIR / "aco_exhaustive_hits.json").write_text(
    json.dumps({"searches": summary, "books": catalog}, ensure_ascii=False, indent=2), encoding="utf-8"
)
print(f"TOTAL UNIQUE BOOKS: {len(catalog)}")
