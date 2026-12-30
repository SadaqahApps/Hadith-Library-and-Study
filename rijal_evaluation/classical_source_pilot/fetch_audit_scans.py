import json
import urllib.request
from pathlib import Path

BASE_DIR = Path("rijal_evaluation/classical_source_pilot")
SCANS_DIR = BASE_DIR / "scans"
PAGES_DIR = BASE_DIR / "ia_pages"


def download(url: str, dest: Path):
    req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
    with urllib.request.urlopen(req, timeout=45) as resp:
        data = resp.read()
    dest.write_bytes(data)
    print(f"Downloaded {dest.name}: {len(data)} bytes")


def main():
    targets = [
        ("https://archive.org/download/AAlexandrina-144997/page/n783.jpg", "tahdhib_v12_leaf783_jabir.jpg"),
        ("https://archive.org/download/AAlexandrina-144998/page/n482.jpg", "tahdhib_v34_leaf482_sad.jpg"),
        ("https://archive.org/download/AAlexandrina-144998/page/n484.jpg", "tahdhib_v34_leaf484_sad_end.jpg"),
        ("https://archive.org/download/AAlexandrina-145002/page/n73.jpg", "tahdhib_v1112_leaf73_hannad.jpg"),
        ("https://archive.org/download/AAlexandrina-144999/page/n129.jpg", "tahdhib_v56_leaf129_abbas.jpg"),
        ("https://archive.org/download/AAlexandrina-138043/page/n545.jpg", "taqrib_1937_leaf545_wahb.jpg"),
        ("https://archive.org/download/AAlexandrina-088456/page/n250.jpg", "taqrib_1308_leaf250_sample.jpg"),
    ]

    # Also locate عبد الله بن سلمة (#52) and عمرو بن خالد (#14) in Cairo 1325 Mizan (AAlexandrina-104289)
    p104 = json.loads((PAGES_DIR / "mizan_1325_v23__104289_المجلد_الثانى_الثالث_من_كتاب_ميزان_الاعتدال_فى_نقد_ال_الحديث.json").read_text(encoding="utf-8"))
    for p in p104:
        if "عبد الله بن سلمة" in p["text"] or "عبد الله بن سلمه" in p["text"]:
            print("1325 Mizan عبد الله بن سلمة leaf:", p["leaf"])
            targets.append((f"https://archive.org/download/AAlexandrina-104289/page/n{p['leaf']}.jpg", f"mizan_1325_leaf{p['leaf']}_abdallah.jpg"))
            break
    for p in p104:
        if "عمرو بن خالد" in p["text"] and "الحراني" in p["text"]:
            print("1325 Mizan عمرو بن خالد leaf:", p["leaf"])
            targets.append((f"https://archive.org/download/AAlexandrina-104289/page/n{p['leaf']}.jpg", f"mizan_1325_leaf{p['leaf']}_amr.jpg"))
            break

    # Also try BookReaderImages.php for Mizan_Al_Itidal_Thahabi 02_15345 leaf 195 (سليمان بن أرقم)
    br_url = "https://archive.org/BookReader/BookReaderImages.php?zip=/2/items/Mizan_Al_Itidal_Thahabi/02_15345_jp2.zip&file=02_15345_jp2/02_15345_0195.jp2&id=Mizan_Al_Itidal_Thahabi&scale=2&rotate=0"
    targets.append((br_url, "mizan_bajawi_v2_leaf195_sulayman.jpg"))

    for url, fname in targets:
        try:
            download(url, SCANS_DIR / fname)
        except Exception as e:
            print(f"Error downloading {fname}: {e}")


if __name__ == "__main__":
    main()
