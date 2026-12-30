import json
import re
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

BASE_DIR = Path("rijal_evaluation/classical_source_pilot")
TEXT_DIR = BASE_DIR / "ia_texts"
PAGES_DIR = BASE_DIR / "ia_pages"
PAGES_DIR.mkdir(parents=True, exist_ok=True)


def parse_djvu_xml(xml_path: Path):
    pages = []
    # Stream-parse OBJECT elements to keep memory low
    leaf_idx = 0
    for event, elem in ET.iterparse(str(xml_path), events=("end",)):
        if elem.tag == "OBJECT":
            usemap = elem.attrib.get("usemap", "")
            m = re.search(r"_(\d+)\.djvu$", usemap)
            leaf = int(m.group(1)) if m else leaf_idx
            lines = []
            for line_el in elem.findall(".//LINE"):
                words = [w.text for w in line_el.findall("WORD") if w.text]
                if words:
                    lines.append(" ".join(words))
            pages.append({"leaf": leaf, "text": "\n".join(lines)})
            leaf_idx += 1
            elem.clear()
    return pages


def main():
    xml_files = sorted(TEXT_DIR.glob("*/*_djvu.xml"))
    for xml_path in xml_files:
        key = xml_path.parent.name
        stem = xml_path.name.replace("_djvu.xml", "")
        out_path = PAGES_DIR / f"{key}__{stem}.json"
        if out_path.exists() and out_path.stat().st_size > 0:
            pages = json.loads(out_path.read_text(encoding="utf-8"))
        else:
            pages = parse_djvu_xml(xml_path)
            out_path.write_text(json.dumps(pages, ensure_ascii=False), encoding="utf-8")
        print(f"Indexed {out_path.name}: {len(pages)} pages")

    # Verify alignment on AAlexandrina-144997 leaf 4
    p144 = json.loads((PAGES_DIR / "tahdhib_v01_02__144997 - تهذيب التهذيب مجلد- (1 و2).json").read_text(encoding="utf-8"))
    for p in p144:
        if p["leaf"] in (4, 10):
            print(f"\n[144997 leaf {p['leaf']}] OCR snippet:\n{p['text'][:350]}")

    # Check how Archive.org serves page images for multi-PDF Mizan_Al_Itidal_Thahabi (02_15345)
    for test_url in [
        "https://archive.org/download/Mizan_Al_Itidal_Thahabi/page/n2.jpg",
        "https://archive.org/download/Mizan_Al_Itidal_Thahabi/02_15345_jp2.zip",
    ]:
        try:
            req = urllib.request.Request(test_url, method="HEAD", headers={"User-Agent": "Mozilla/5.0"})
            with urllib.request.urlopen(req, timeout=15) as r:
                print(f"HEAD {test_url} -> {r.status} {r.headers.get('Content-Type')} len={r.headers.get('Content-Length')}")
        except Exception as e:
            print(f"HEAD {test_url} -> {e}")


if __name__ == "__main__":
    main()
