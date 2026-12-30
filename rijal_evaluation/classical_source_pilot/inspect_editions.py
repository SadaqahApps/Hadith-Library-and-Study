import json
import urllib.parse
import urllib.request
from pathlib import Path

BASE_DIR = Path("rijal_evaluation/classical_source_pilot")
SCANS_DIR = BASE_DIR / "scans"
TEXT_DIR = BASE_DIR / "ia_texts"


def fetch_json(url: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download(url: str, dest: Path) -> bool:
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
        with urllib.request.urlopen(req, timeout=30) as resp:
            data = resp.read()
        dest.write_bytes(data)
        print(f"Downloaded {dest.name}: {len(data)} bytes ({resp.headers.get('Content-Type')})")
        return True
    except Exception as e:
        print(f"Failed {url}: {e}")
        return False


def main():
    # 1. Search Archive.org for Cairo 1325 Vol 1 of Mizan
    for q in [
        '"مطبعة السعادة" AND "الذهبي" AND "1325"',
        'identifier:AAlexandrina* AND "ميزان" AND ("1325" OR "الاول" OR "السعادة")',
        'title:("من كتاب ميزان الاعتدال")',
    ]:
        url = (
            "https://archive.org/advancedsearch.php?q="
            + urllib.parse.quote(q)
            + "&fl[]=identifier,title,date,publisher&rows=20&output=json"
        )
        res = fetch_json(url)
        print(f"Query: {q} -> {len(res.get('response', {}).get('docs', []))} hits")
        for d in res.get("response", {}).get("docs", []):
            print("  ", d.get("identifier"), "|", d.get("date"), "|", d.get("publisher"), "|", d.get("title"))

    # 2. Check leaf page offsets in djvu.txt for key editions
    checks = [
        ("taqrib_1937", "138043 - تقريب التهذيب_djvu.txt"),
        ("taqrib_1290", "164742_تقريب_التهذيب_المحشى_بالمغنى_djvu.txt"),
        ("taqrib_1308", "088456_تقريب_التهذيب_؛_وبهامشه_تهذيب_التهذيب_djvu.txt"),
        ("tahdhib_v01_02", "144997 - تهذيب التهذيب مجلد- (1 و2)_djvu.txt"),
        ("mizan_1301", "128227_ميزان_الاعتدال_فى_نقد_الرجال_djvu.txt"),
        ("mizan_1325_v23", "104289_المجلد_الثانى_الثالث_من_كتاب_ميزان_الاعتدال_فى_نقد_ال_الحديث_djvu.txt"),
        ("mizan_146399", "146399_ميزان_الاعتدال_فى_نقد_الرجال_djvu.txt"),
        ("mizan_bajawi", "01_15344_djvu.txt"),
    ]
    for key, fname in checks:
        p = TEXT_DIR / key / fname
        txt = p.read_text(encoding="utf-8", errors="replace")
        # Split on form feed \x0c (standard IA djvu page delimiter!)
        pages = txt.split("\x0c")
        print(f"\n=== {key} ({fname}) | form-feed pages={len(pages)} ===")
        for idx in range(min(12, len(pages))):
            snippet = " ".join(pages[idx].split())[:140]
            if snippet:
                print(f"  leaf {idx}: {snippet}")

    # 3. Download title-page candidates (typically leaf 4..9; let's grab a few)
    title_downloads = [
        ("AAlexandrina-138043", 6, "taqrib_1937_leaf6.jpg"),
        ("AAlexandrina-164742", 4, "taqrib_1290_leaf4.jpg"),
        ("AAlexandrina-088456", 4, "taqrib_1308_leaf4.jpg"),
        ("AAlexandrina-144997", 4, "tahdhib_1907_v1_leaf4.jpg"),
        ("AAlexandrina-128227", 4, "mizan_1301_leaf4.jpg"),
        ("AAlexandrina-104289", 4, "mizan_1325_v23_leaf4.jpg"),
        ("AAlexandrina-146399", 5, "mizan_146399_leaf5.jpg"),
        ("Mizan_Al_Itidal_Thahabi", 2, "mizan_bajawi_leaf2.jpg"),
        ("azm101010_gmail_1531", 2, "taqrib_awwamah_leaf2.jpg"),
    ]
    for ident, leaf, outname in title_downloads:
        url = f"https://archive.org/download/{ident}/page/n{leaf}.jpg"
        download(url, SCANS_DIR / outname)


if __name__ == "__main__":
    main()
