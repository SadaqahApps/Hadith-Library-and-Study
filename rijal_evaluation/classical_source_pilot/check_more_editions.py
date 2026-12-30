import json
import urllib.parse
import urllib.request
from pathlib import Path

SCANS_DIR = Path("rijal_evaluation/classical_source_pilot/scans")


def fetch_json(url: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download(url: str, dest: Path):
    req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        data = resp.read()
    dest.write_bytes(data)
    print(f"Downloaded {dest.name}: {len(data)} bytes")


def main():
    # 1. Search Archive.org for typeset pre-1930 Taqrib and Mizan Vol 1 (Cairo 1325 / Bulaq / Salafiyah / Saadah)
    queries = [
        'title:("تقريب التهذيب") AND (132* OR 131* OR 130* OR 190* OR 191* OR 192* OR "الميمنية" OR "السعادة" OR "بولاق")',
        'title:("ميزان الاعتدال") AND (1325 OR 1324 OR 1326 OR "السعادة" OR "المجلد الاول" OR "الجزء الاول")',
        '("ميزان الاعتدال") AND ("1325" OR "السعادة") AND mediatype:texts',
    ]
    for q in queries:
        url = (
            "https://archive.org/advancedsearch.php?q="
            + urllib.parse.quote(q)
            + "&fl[]=identifier,title,date,publisher,licenseurl&rows=25&output=json"
        )
        res = fetch_json(url)
        print(f"\nQuery: {q} -> {len(res.get('response', {}).get('docs', []))} hits")
        for d in res.get("response", {}).get("docs", []):
            print("  ", d.get("identifier"), "|", d.get("date"), "|", d.get("publisher"), "|", d.get("title"), "| lic:", d.get("licenseurl"))

    # 2. Check file extensions (_djvu.xml, _abbyy.gz, _hocr.html) for our main items
    for ident in ["AAlexandrina-144997", "AAlexandrina-138043", "AAlexandrina-104289", "AAlexandrina-128227", "Mizan_Al_Itidal_Thahabi"]:
        meta = fetch_json(f"https://archive.org/metadata/{ident}")
        files = [f.get("name", "") for f in meta.get("files", [])]
        interesting = [f for f in files if any(f.endswith(ext) for ext in ("_djvu.xml", "_abbyy.gz", "_hocr.html", "_djvu.txt", "_scandata.xml"))]
        print(f"\nFiles in {ident}: {interesting[:12]}")

    # 3. Fetch sample body pages of mizan_1301 and taqrib_1937 and taqrib_1290
    download("https://archive.org/download/AAlexandrina-128227/page/n8.jpg", SCANS_DIR / "mizan_1301_leaf8.jpg")
    download("https://archive.org/download/AAlexandrina-128227/page/n100.jpg", SCANS_DIR / "mizan_1301_leaf100.jpg")
    download("https://archive.org/download/AAlexandrina-164742/page/n8.jpg", SCANS_DIR / "taqrib_1290_leaf8.jpg")
    download("https://archive.org/download/AAlexandrina-138043/page/n3.jpg", SCANS_DIR / "taqrib_1937_leaf3.jpg")
    download("https://archive.org/download/AAlexandrina-144997/page/n10.jpg", SCANS_DIR / "tahdhib_1907_v1_leaf10.jpg")


if __name__ == "__main__":
    main()
