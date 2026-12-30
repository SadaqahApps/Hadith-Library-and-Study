import re
import urllib.request
from pathlib import Path

OUT_DIR = Path("rijal_evaluation/aco_audit")


def fetch(url: str) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (compatible; SadaqahAppsAudit/1.0)"})
    with urllib.request.urlopen(req, timeout=25) as r:
        return r.read().decode("utf-8", errors="replace")


def strip_html(html: str) -> str:
    html = re.sub(r"<(script|style)[^>]*>.*?</\1>", " ", html, flags=re.S | re.I)
    text = re.sub(r"<[^>]+>", " ", html)
    return re.sub(r"\s+", " ", text).strip()


def main():
    home = fetch("https://dlib.nyu.edu/aco/")
    about = fetch("https://dlib.nyu.edu/aco/about/")
    (OUT_DIR / "aco_home.html").write_text(home, encoding="utf-8")
    (OUT_DIR / "aco_about.html").write_text(about, encoding="utf-8")

    links = sorted(set(re.findall(r'href=["\']([^"\']+)["\']', home + "\n" + about)))
    print("=== Relevant ACO internal links ===")
    for l in links:
        if any(k in l.lower() for k in ("aco", "copyright", "right", "term", "about", "search", "policy", "partner", "faq")):
            print(" ", l)

    forms = re.findall(r"<form[^>]*>.*?</form>", home, flags=re.S | re.I)
    print("\n=== Search form HTML ===")
    for f in forms[:2]:
        print(f[:1000])

    print("\n=== About page text ===")
    print(strip_html(about)[:4000])


if __name__ == "__main__":
    main()
