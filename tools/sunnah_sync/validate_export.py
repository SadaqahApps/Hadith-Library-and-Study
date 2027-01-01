"""Five-gate validator for Sunnah.com snapshots and Android app bundles.

Never silently drops, alters, or fuzzily matches records. Emits a structured
validation_report.json detailing every error and warning.
"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
import re
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional, Set, Tuple

SECRET_KEY_PATTERNS = [
    re.compile(r"X-API-Key\s*[:=]\s*['\"]?[A-Za-z0-9_\-]{16,}", re.IGNORECASE),
    re.compile(r"SUNNAH_API_KEY\s*[:=]\s*['\"]?[A-Za-z0-9_\-]{16,}", re.IGNORECASE),
]


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _has_secret_leak(text: str, active_api_key: Optional[str] = None) -> bool:
    if active_api_key and len(active_api_key.strip()) >= 8 and active_api_key.strip() in text:
        return True
    return any(pattern.search(text) for pattern in SECRET_KEY_PATTERNS)


def validate_snapshot(
    snapshot_dir: Path,
    bundle_path: Optional[Path] = None,
    manifest_path: Optional[Path] = None,
) -> Dict[str, Any]:
    """Runs all 5 validation gates and returns a report dictionary."""
    active_key = os.environ.get("SUNNAH_API_KEY", "")
    gates: Dict[str, Dict[str, Any]] = {
        "gate1_source_integrity": {"passed": True, "errors": [], "warnings": []},
        "gate2_hierarchy_integrity": {"passed": True, "errors": [], "warnings": []},
        "gate3_exact_id_integrity": {"passed": True, "errors": [], "warnings": []},
        "gate4_bundle_consistency": {"passed": True, "errors": [], "warnings": []},
        "gate5_export_integrity": {"passed": True, "errors": [], "warnings": []},
    }

    def add_error(gate: str, msg: str) -> None:
        gates[gate]["errors"].append(msg)
        gates[gate]["passed"] = False

    def add_warning(gate: str, msg: str) -> None:
        gates[gate]["warnings"].append(msg)

    collections_file = snapshot_dir / "collections.json"
    if not collections_file.exists():
        add_error("gate1_source_integrity", f"Missing snapshot collections file: {collections_file}")
        return _finalize_report(gates, snapshot_dir, bundle_path, {})

    collections_payload = json.loads(collections_file.read_text(encoding="utf-8"))
    if not collections_payload.get("fetchedAtUtc"):
        add_warning("gate1_source_integrity", "collections.json missing fetchedAtUtc timestamp.")

    raw_collections_root = snapshot_dir / "collections"
    col_dirs = sorted(p for p in raw_collections_root.iterdir() if p.is_dir()) if raw_collections_root.exists() else []
    if not col_dirs:
        add_error("gate1_source_integrity", "No collection directories found in raw snapshot.")

    seen_collections: Set[str] = set()
    snapshot_counts = {
        "collections": 0,
        "books": 0,
        "chapters": 0,
        "hadiths": 0,
        "grades": 0,
        "chapterlessBooks": 0,
        "chapterlessHadiths": 0,
        "divergentChapterMetadata": 0,
        "nonNumericBooks": 0,
        "combinedHadithNumbers": 0,
    }
    raw_body_fingerprints: Dict[Tuple[str, str, str], Tuple[Optional[str], Optional[str]]] = {}

    for col_dir in col_dirs:
        meta_file = col_dir / "collection.json"
        books_file = col_dir / "books.json"
        if not meta_file.exists() or not books_file.exists():
            add_error("gate1_source_integrity", f"Collection directory {col_dir.name} missing collection.json or books.json.")
            continue

        col_raw_text = meta_file.read_text(encoding="utf-8")
        if _has_secret_leak(col_raw_text, active_key):
            add_error("gate1_source_integrity", f"Potential secret leak detected in {meta_file.name}.")

        col_obj = json.loads(col_raw_text).get("data", {})
        col_slug = str(col_obj.get("name", "")).strip()
        if not col_slug:
            add_error("gate3_exact_id_integrity", f"Collection in {col_dir.name} has empty slug/name.")
            continue
        if col_slug in seen_collections:
            add_error("gate3_exact_id_integrity", f"Duplicate collection slug: {col_slug}")
        seen_collections.add(col_slug)
        snapshot_counts["collections"] += 1

        books = json.loads(books_file.read_text(encoding="utf-8")).get("data", [])
        seen_books: Set[str] = set()
        for book in books:
            book_num = str(book.get("bookNumber", ""))
            if not book_num:
                add_error("gate3_exact_id_integrity", f"{col_slug}: book record missing bookNumber.")
                continue
            if book_num in seen_books:
                add_error("gate3_exact_id_integrity", f"{col_slug}: duplicate bookNumber '{book_num}'.")
            seen_books.add(book_num)
            if not book_num.isdigit():
                snapshot_counts["nonNumericBooks"] += 1
            snapshot_counts["books"] += 1

            safe_book = "".join(ch if ch.isalnum() or ch in ("-", "_", ".") else "_" for ch in book_num)
            book_dir = col_dir / "books" / safe_book
            chapters_file = book_dir / "chapters.json"
            hadiths_file = book_dir / "hadiths.json"

            if not chapters_file.exists() or not hadiths_file.exists():
                add_error(
                    "gate2_hierarchy_integrity",
                    f"{col_slug} book '{book_num}' missing chapters.json or hadiths.json.",
                )
                continue

            chapters = json.loads(chapters_file.read_text(encoding="utf-8")).get("data", [])
            if not chapters:
                snapshot_counts["chapterlessBooks"] += 1

            valid_chapter_ids: Set[str] = set()
            for ch in chapters:
                ch_book = str(ch.get("bookNumber", ""))
                if ch_book and ch_book != book_num:
                    add_error(
                        "gate2_hierarchy_integrity",
                        f"{col_slug} book '{book_num}': chapter belongs to mismatched bookNumber '{ch_book}'.",
                    )
                ch_id = str(ch.get("chapterId", ""))
                if not ch_id:
                    add_error(
                        "gate3_exact_id_integrity",
                        f"{col_slug} book '{book_num}': chapter missing chapterId.",
                    )
                    continue
                if ch_id in valid_chapter_ids:
                    add_error(
                        "gate3_exact_id_integrity",
                        f"{col_slug} book '{book_num}': duplicate chapterId '{ch_id}'.",
                    )
                valid_chapter_ids.add(ch_id)
                snapshot_counts["chapters"] += 1

                # Detect divergent EN vs AR chapter numbers/titles (informational, must stay separate).
                localized = {str(entry.get("lang", "")): entry for entry in ch.get("chapter", [])}
                en_num = localized.get("en", {}).get("chapterNumber")
                ar_num = localized.get("ar", {}).get("chapterNumber")
                if en_num is not None and ar_num is not None and str(en_num) != str(ar_num):
                    snapshot_counts["divergentChapterMetadata"] += 1

            hadiths = json.loads(hadiths_file.read_text(encoding="utf-8")).get("data", [])
            seen_hadith_nums: Set[str] = set()
            for h in hadiths:
                h_col = str(h.get("collection", col_slug))
                h_book = str(h.get("bookNumber", ""))
                h_num = str(h.get("hadithNumber", "")).strip()
                h_ch_id = h.get("chapterId")
                h_ch_id_str = str(h_ch_id).strip() if h_ch_id is not None and str(h_ch_id).strip() != "" else None

                if h_col != col_slug:
                    add_error(
                        "gate2_hierarchy_integrity",
                        f"{col_slug} book '{book_num}' hadith '{h_num}': mismatched collection '{h_col}'.",
                    )
                if h_book != book_num:
                    add_error(
                        "gate2_hierarchy_integrity",
                        f"{col_slug} book '{book_num}' hadith '{h_num}': mismatched bookNumber '{h_book}'.",
                    )
                if not h_num:
                    add_error(
                        "gate3_exact_id_integrity",
                        f"{col_slug} book '{book_num}': hadith missing hadithNumber.",
                    )
                    continue
                if h_num in seen_hadith_nums:
                    add_error(
                        "gate3_exact_id_integrity",
                        f"{col_slug} book '{book_num}': duplicate hadithNumber '{h_num}'.",
                    )
                seen_hadith_nums.add(h_num)
                if "," in h_num or "-" in h_num:
                    snapshot_counts["combinedHadithNumbers"] += 1

                if h_ch_id_str is None:
                    snapshot_counts["chapterlessHadiths"] += 1
                elif h_ch_id_str not in valid_chapter_ids:
                    add_error(
                        "gate2_hierarchy_integrity",
                        f"{col_slug} book '{book_num}' hadith '{h_num}': chapterId '{h_ch_id_str}' not found in book chapters.",
                    )

                langs = h.get("hadith", [])
                en_body: Optional[str] = None
                ar_body: Optional[str] = None
                for entry in langs:
                    lang_code = str(entry.get("lang", ""))
                    body_val = entry.get("body")
                    if lang_code == "en":
                        en_body = body_val
                    elif lang_code == "ar":
                        ar_body = body_val
                    for grade in entry.get("grades", []) or []:
                        if not isinstance(grade, dict):
                            add_error(
                                "gate1_source_integrity",
                                f"{col_slug} {book_num}/{h_num}: malformed grade entry.",
                            )
                            continue
                        snapshot_counts["grades"] += 1

                if not ar_body and not en_body:
                    add_warning(
                        "gate1_source_integrity",
                        f"{col_slug} book '{book_num}' hadith '{h_num}' has neither Arabic nor English body.",
                    )
                raw_body_fingerprints[(col_slug, book_num, h_num)] = (ar_body, en_body)
                snapshot_counts["hadiths"] += 1

    # Gate 4 & Gate 5: Validate generated bundle and manifest if supplied.
    if bundle_path is not None:
        if not bundle_path.exists():
            add_error("gate5_export_integrity", f"Bundle file missing: {bundle_path}")
        else:
            bundle_raw = bundle_path.read_text(encoding="utf-8")
            if _has_secret_leak(bundle_raw, active_key):
                add_error("gate5_export_integrity", "Secret key material detected in exported bundle.")

            bundle = json.loads(bundle_raw)
            if bundle.get("format") != "sunnah_bundle" or bundle.get("schemaVersion") != 1:
                add_error("gate5_export_integrity", "Invalid bundle format or schemaVersion (expected sunnah_bundle v1).")

            b_cols = bundle.get("collections", [])
            b_counts = {"collections": 0, "books": 0, "chapters": 0, "hadiths": 0, "grades": 0}
            for b_col in b_cols:
                b_counts["collections"] += 1
                slug = b_col.get("slug")
                for b_book in b_col.get("books", []):
                    b_counts["books"] += 1
                    bnum = str(b_book.get("bookNumber", ""))
                    b_counts["chapters"] += len(b_book.get("chapters", []))
                    for b_hadith in b_book.get("hadiths", []):
                        b_counts["hadiths"] += 1
                        hnum = str(b_hadith.get("hadithNumber", ""))
                        b_counts["grades"] += len(b_hadith.get("grades", []))
                        key = (slug, bnum, hnum)
                        if key not in raw_body_fingerprints:
                            add_error(
                                "gate4_bundle_consistency",
                                f"Bundle contains hadith not present in raw snapshot: {key}",
                            )
                        else:
                            expected_ar, expected_en = raw_body_fingerprints[key]
                            if b_hadith.get("rawArabicBody") != expected_ar:
                                add_error(
                                    "gate4_bundle_consistency",
                                    f"Raw Arabic body altered for {slug} {bnum}/{hnum}.",
                                )
                            if b_hadith.get("rawEnglishBody") != expected_en:
                                add_error(
                                    "gate4_bundle_consistency",
                                    f"Raw English body altered for {slug} {bnum}/{hnum}.",
                                )

            for metric, expected in (
                ("collections", snapshot_counts["collections"]),
                ("books", snapshot_counts["books"]),
                ("chapters", snapshot_counts["chapters"]),
                ("hadiths", snapshot_counts["hadiths"]),
                ("grades", snapshot_counts["grades"]),
            ):
                if b_counts[metric] != expected:
                    add_error(
                        "gate4_bundle_consistency",
                        f"Bundle count mismatch for {metric}: bundle={b_counts[metric]} snapshot={expected}.",
                    )

    if manifest_path is not None:
        if not manifest_path.exists():
            add_error("gate5_export_integrity", f"Manifest file missing: {manifest_path}")
        else:
            manifest_raw = manifest_path.read_text(encoding="utf-8")
            if _has_secret_leak(manifest_raw, active_key):
                add_error("gate5_export_integrity", "Secret key material detected in manifest.")
            manifest = json.loads(manifest_raw)
            for required in ("schemaVersion", "source", "generatedAtUtc", "bundleFile", "bundleSha256", "counts", "attribution"):
                if not manifest.get(required):
                    add_error("gate5_export_integrity", f"Manifest missing required field '{required}'.")
            if bundle_path is not None and bundle_path.exists():
                actual_sha = sha256_file(bundle_path)
                if manifest.get("bundleSha256") != actual_sha:
                    add_error(
                        "gate5_export_integrity",
                        f"Manifest SHA-256 mismatch: manifest={manifest.get('bundleSha256')} actual={actual_sha}.",
                    )

    return _finalize_report(gates, snapshot_dir, bundle_path, snapshot_counts)


def _finalize_report(
    gates: Dict[str, Dict[str, Any]],
    snapshot_dir: Path,
    bundle_path: Optional[Path],
    counts: Dict[str, int],
) -> Dict[str, Any]:
    total_errors = sum(len(g["errors"]) for g in gates.values())
    total_warnings = sum(len(g["warnings"]) for g in gates.values())
    status = "FAIL" if total_errors > 0 else ("PASS_WITH_WARNINGS" if total_warnings > 0 else "PASS")
    return {
        "validatedAtUtc": dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat(),
        "snapshotDir": str(snapshot_dir),
        "bundleFile": str(bundle_path) if bundle_path else None,
        "status": status,
        "totalErrors": total_errors,
        "totalWarnings": total_warnings,
        "counts": counts,
        "gates": gates,
    }


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Validate Sunnah.com snapshots and app bundles.")
    parser.add_argument("--snapshot-dir", type=Path, required=True)
    parser.add_argument("--bundle", type=Path, default=None)
    parser.add_argument("--manifest", type=Path, default=None)
    parser.add_argument("--report", type=Path, default=None)
    args = parser.parse_args(argv)

    report = validate_snapshot(args.snapshot_dir, args.bundle, args.manifest)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if report["status"] != "FAIL" else 1


if __name__ == "__main__":
    sys.exit(main())
