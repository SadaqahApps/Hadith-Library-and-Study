import json
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

BASE_DIR = Path("rijal_evaluation/classical_source_pilot")
TEXT_DIR = BASE_DIR / "ia_texts"
MANIFEST = json.loads((BASE_DIR / "ia_editions_manifest.json").read_text(encoding="utf-8"))


def download(url: str, dest: Path):
    if dest.exists() and dest.stat().st_size > 0:
        return
    req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
    with urllib.request.urlopen(req, timeout=90) as resp:
        dest.write_bytes(resp.read())


def main():
    # 1. Check end of mizan_1301 djvu.txt to see letter coverage
    m1301 = (TEXT_DIR / "mizan_1301" / "128227_ميزان_الاعتدال_فى_نقد_الرجال_djvu.txt").read_text(
        encoding="utf-8", errors="replace"
    )
    print("mizan_1301 tail snippet:", " ".join(m1301[-1200:].split()))

    # 2. Check end of mizan_1325_v23 djvu.txt to see letter coverage
    m1325 = (
        TEXT_DIR / "mizan_1325_v23" / "104289_المجلد_الثانى_الثالث_من_كتاب_ميزان_الاعتدال_فى_نقد_ال_الحديث_djvu.txt"
    ).read_text(encoding="utf-8", errors="replace")
    print("mizan_1325_v23 head snippet:", " ".join(m1325[:800].split()))
    print("mizan_1325_v23 tail snippet:", " ".join(m1325[-800:].split()))

    # 3. Search Archive.org for any other old Taqrib or Mizan Vol 1 Cairo 1325
    for q in [
        'title:("تقريب التهذيب") AND collection:alexandrina',
        'title:("ميزان الاعتدال") AND collection:alexandrina',
        '"تقريب التهذيب" AND ("المطبعة" OR "مطبعة") AND ("13" OR "190" OR "191" OR "192")',
    ]:
        url = (
            "https://archive.org/advancedsearch.php?q="
            + urllib.parse.quote(q)
            + "&fl[]=identifier,title,date,publisher,licenseurl&rows=30&output=json"
        )
        req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
        with urllib.request.urlopen(req, timeout=30) as resp:
            res = json.loads(resp.read().decode("utf-8"))
        print(f"\nQuery: {q} -> {len(res.get('response', {}).get('docs', []))}")
        for d in res.get("response", {}).get("docs", []):
            print("  ", d.get("identifier"), "|", d.get("date"), "|", d.get("publisher"), "|", d.get("title"))

    # 4. Download _djvu.xml for core editions so we get EXACT leafNum -> page text mapping
    targets = [
        ("taqrib_1937", "AAlexandrina-138043", "138043 - تقريب التهذيب_djvu.xml"),
        ("taqrib_1308", "AAlexandrina-088456", "088456_تقريب_التهذيب_؛_وبهامشه_تهذيب_التهذيب_djvu.xml"),
        ("tahdhib_v01_02", "AAlexandrina-144997", "144997 - تهذيب التهذيب مجلد- (1 و2)_djvu.xml"),
        ("tahdhib_v03_04", "AAlexandrina-144998", "144998 - تهذيب التهذيب مجلد- (3 و4)_djvu.xml"),
        ("tahdhib_v05_06", "AAlexandrina-144999", "144999 - تهذيب التهذيب مجلد- (5 و6)_djvu.xml"),
        ("tahdhib_v07_08", "AAlexandrina-145000", "145000 - تهذيب التهذيب مجلد- (7 و8)_djvu.xml"),
        ("tahdhib_v09_10", "AAlexandrina-145001", "145001 - تهذيب التهذيب مجلد- (9 و10)_djvu.xml"),
        ("tahdhib_v11_12", "AAlexandrina-145002", "145002 - تهذيب التهذيب مجلد- (11 و12)_djvu.xml"),
        ("mizan_1301", "AAlexandrina-128227", "128227_ميزان_الاعتدال_فى_نقد_الرجال_djvu.xml"),
        ("mizan_1325_v23", "AAlexandrina-104289", "104289_المجلد_الثانى_الثالث_من_كتاب_ميزان_الاعتدال_فى_نقد_ال_الحديث_djvu.xml"),
        ("mizan_bajawi", "Mizan_Al_Itidal_Thahabi", "01_15344_djvu.xml"),
        ("mizan_bajawi", "Mizan_Al_Itidal_Thahabi", "02_15345_djvu.xml"),
        ("mizan_bajawi", "Mizan_Al_Itidal_Thahabi", "03_15346_djvu.xml"),
        ("mizan_bajawi", "Mizan_Al_Itidal_Thahabi", "04_15347_djvu.xml"),
    ]
    for key, ident, fname in targets:
        dest = TEXT_DIR / key / fname
        url = f"https://archive.org/download/{ident}/{urllib.parse.quote(fname)}"
        download(url, dest)
        print(f"XML ready: {key}/{fname} ({dest.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
