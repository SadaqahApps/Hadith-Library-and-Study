import json
import os
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

BASE_DIR = Path("rijal_evaluation/classical_source_pilot")
TEXT_DIR = BASE_DIR / "ia_texts"
TEXT_DIR.mkdir(parents=True, exist_ok=True)
MANIFEST_PATH = BASE_DIR / "ia_editions_manifest.json"


def fetch_json(url: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download_file(url: str, dest: Path) -> int:
    if dest.exists() and dest.stat().st_size > 0:
        return dest.stat().st_size
    req = urllib.request.Request(url, headers={"User-Agent": "SadaqahApps-ScholarlyAudit/1.0"})
    with urllib.request.urlopen(req, timeout=60) as resp:
        data = resp.read()
    dest.write_bytes(data)
    return len(data)


def search_mizan_v1():
    queries = [
        'title:("ميزان الاعتدال") AND (collection:alexandrina OR identifier:AAlexandrina*)',
        'title:("المجلد الاول" AND "ميزان الاعتدال")',
        '"ميزان الاعتدال" AND "مطبعة السعادة"',
    ]
    found = {}
    for q in queries:
        url = (
            "https://archive.org/advancedsearch.php?q="
            + urllib.parse.quote(q)
            + "&fl[]=identifier,title,date,publisher,licenseurl&rows=20&output=json"
        )
        try:
            res = fetch_json(url)
            for doc in res.get("response", {}).get("docs", []):
                found[doc["identifier"]] = doc
        except Exception as e:
            print(f"Search error for {q}: {e}")
    print("=== Additional Mizan search results ===")
    for ident, doc in sorted(found.items()):
        print(ident, "|", doc.get("date"), "|", doc.get("publisher"), "|", doc.get("title"))
    return found


def inspect_scandata(xml_path: Path):
    try:
        tree = ET.parse(xml_path)
        root = tree.getroot()
        pages = root.findall(".//page")
        title_leaves = []
        normal_sample = []
        for p in pages:
            leaf = p.attrib.get("leafNum")
            ptype = (p.findtext("pageType") or "").strip()
            pnum = (p.findtext("pageNumber") or "").strip()
            if ptype.lower() in ("title", "title page", "cover") and len(title_leaves) < 8:
                title_leaves.append((leaf, ptype, pnum))
            if pnum and len(normal_sample) < 5:
                normal_sample.append((leaf, ptype, pnum))
        return len(pages), title_leaves, normal_sample
    except Exception as e:
        return 0, [], [(str(e), "", "")]


def main():
    extra = search_mizan_v1()
    manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))

    # Add any promising Mizan Vol 1 Cairo 1325 if found and not in manifest
    existing_ids = {v["identifier"] for v in manifest.values()}
    for ident, doc in extra.items():
        if ident not in existing_ids and (
            "السعادة" in str(doc.get("publisher", ""))
            or "1325" in str(doc.get("date", ""))
            or "الاول" in str(doc.get("title", ""))
            or "الأول" in str(doc.get("title", ""))
        ):
            try:
                meta = fetch_json(f"https://archive.org/metadata/{ident}")
                files = [f.get("name", "") for f in meta.get("files", [])]
                djvus = [f for f in files if f.endswith("_djvu.txt")]
                scandatas = [f for f in files if f.endswith("_scandata.xml")]
                pdfs = [f for f in files if f.endswith(".pdf")]
                if djvus or scandatas:
                    key = f"mizan_extra_{ident.replace('-', '_')}"
                    manifest[key] = {
                        "identifier": ident,
                        "title": doc.get("title"),
                        "date": doc.get("date"),
                        "publisher": doc.get("publisher"),
                        "creator": meta.get("metadata", {}).get("creator"),
                        "licenseurl": doc.get("licenseurl"),
                        "djvu_files": djvus,
                        "scandata_files": scandatas,
                        "pdf_files": pdfs,
                    }
                    print(f"Added {key}: {ident}")
            except Exception as e:
                print(f"Metadata error for {ident}: {e}")

    MANIFEST_PATH.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")

    # Download djvu.txt and scandata.xml for all editions (for bajawi, pick 01_15344, 02_15345, 03_15346, 04_15347; for taqrib_awwamah, pick 1531_*)
    summary = {}
    for key, info in manifest.items():
        ident = info["identifier"]
        ed_dir = TEXT_DIR / key
        ed_dir.mkdir(parents=True, exist_ok=True)
        djvus = info.get("djvu_files", [])
        scandatas = info.get("scandata_files", [])
        if key == "mizan_bajawi":
            djvus = [f for f in djvus if f.startswith(("01_15344_", "02_15345_", "03_15346_", "04_15347_"))]
            scandatas = [f for f in scandatas if f.startswith(("01_15344_", "02_15345_", "03_15346_", "04_15347_"))]
        elif key == "taqrib_awwamah":
            djvus = [f for f in djvus if f == "1531_djvu.txt"]
            scandatas = [f for f in scandatas if f == "1531_scandata.xml"]

        ed_summary = {"identifier": ident, "files": []}
        for fname in djvus + scandatas:
            url = f"https://archive.org/download/{ident}/{urllib.parse.quote(fname)}"
            dest = ed_dir / fname
            try:
                sz = download_file(url, dest)
                item = {"file": fname, "size": sz}
                if fname.endswith("_scandata.xml"):
                    n_pages, titles, normals = inspect_scandata(dest)
                    item["pages"] = n_pages
                    item["title_leaves"] = titles
                    item["normal_sample"] = normals
                elif fname.endswith("_djvu.txt"):
                    txt = dest.read_text(encoding="utf-8", errors="replace")
                    # Sample mid-book snippet around 30%
                    mid = int(len(txt) * 0.3)
                    item["chars"] = len(txt)
                    item["mid_snippet"] = txt[mid : mid + 250].replace("\n", " ")
                ed_summary["files"].append(item)
            except Exception as e:
                ed_summary["files"].append({"file": fname, "error": str(e)})
        summary[key] = ed_summary
        print(f"[{key}] ({ident}): {len(ed_summary['files'])} files processed")

    (BASE_DIR / "ia_download_summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print("Done. Saved ia_download_summary.json")


if __name__ == "__main__":
    main()
