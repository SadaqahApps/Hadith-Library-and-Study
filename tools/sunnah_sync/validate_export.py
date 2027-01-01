"""Five-gate validator for Sunnah.com snapshots and Android app bundles.

Never silently drops, alters, or fuzzily matches records. Emits a structured
validation_report.json detailing every error, warning, category count, and
affected collection.
"""

from __future__ import annotations

import argparse
import collections
import datetime as dt
import decimal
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


def _safe_int(value: Any) -> Optional[int]:
    if value is None or isinstance(value, bool):
        return None
    if isinstance(value, int):
        return value
    s = str(value).strip()
    if not s:
        return None
    try:
        return int(s)
    except ValueError:
        return None


def _canonical_decimal(raw: str) -> Optional[str]:
    """Returns canonical decimal representation (e.g. '56.00' -> '56', '0.00' -> '0')."""
    s = raw.strip()
    if not s:
        return None
    try:
        d = decimal.Decimal(s)
        if not d.is_finite():
            return None
        normalized = d.normalize()
        # Avoid scientific notation for integers like 1E+2 -> '100'.
        return format(normalized, "f") if normalized != 0 else "0"
    except (decimal.InvalidOperation, ValueError):
        return None


def _hadith_fingerprint_key(
    col_slug: str,
    book_num: str,
    hadith_num: str,
    en_urn: Optional[int],
    ar_urn: Optional[int],
) -> Tuple[str, str, str, Optional[int], Optional[int]]:
    return (col_slug, book_num, hadith_num, en_urn, ar_urn)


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
    error_categories: collections.Counter[str] = collections.Counter()
    warning_categories: collections.Counter[str] = collections.Counter()
    affected_collections_errors: collections.Counter[str] = collections.Counter()
    affected_collections_warnings: collections.Counter[str] = collections.Counter()

    def add_error(gate: str, category: str, msg: str, collection: Optional[str] = None) -> None:
        gates[gate]["errors"].append(msg)
        gates[gate]["passed"] = False
        error_categories[category] += 1
        if collection:
            affected_collections_errors[collection] += 1

    def add_warning(gate: str, category: str, msg: str, collection: Optional[str] = None) -> None:
        gates[gate]["warnings"].append(msg)
        warning_categories[category] += 1
        if collection:
            affected_collections_warnings[collection] += 1

    collections_file = snapshot_dir / "collections.json"
    if not collections_file.exists():
        add_error("gate1_source_integrity", "missing_collections_file", f"Missing snapshot collections file: {collections_file}")
        return _finalize_report(
            gates, snapshot_dir, bundle_path, {}, error_categories, warning_categories,
            affected_collections_errors, affected_collections_warnings,
        )

    collections_payload = json.loads(collections_file.read_text(encoding="utf-8"))
    if not collections_payload.get("fetchedAtUtc"):
        add_warning("gate1_source_integrity", "missing_timestamp", "collections.json missing fetchedAtUtc timestamp.")

    raw_collections_root = snapshot_dir / "collections"
    col_dirs = sorted(p for p in raw_collections_root.iterdir() if p.is_dir()) if raw_collections_root.exists() else []
    if not col_dirs:
        add_error("gate1_source_integrity", "no_collection_dirs", "No collection directories found in raw snapshot.")

    seen_collections: Set[str] = set()
    snapshot_counts = {
        "collections": 0,
        "books": 0,
        "chapters": 0,
        "hadiths": 0,
        "grades": 0,
        "chapterlessBooks": 0,
        "chapterlessHadiths": 0,
        "sentinelZeroChapterIds": 0,
        "unlinkedChapterIdInChapterlessBooks": 0,
        "chapterIdFormatDifferences": 0,
        "missingChapterReferences": 0,
        "divergentChapterMetadata": 0,
        "nonNumericBooks": 0,
        "combinedHadithNumbers": 0,
        "sharedHadithNumbers": 0,
        "missingHadithNumberWithUrn": 0,
        "unidentifiableHadiths": 0,
        "exactDuplicateRecords": 0,
    }
    raw_body_fingerprints: Dict[
        Tuple[str, str, str, Optional[int], Optional[int]],
        List[Tuple[Optional[str], Optional[str]]],
    ] = collections.defaultdict(list)

    for col_dir in col_dirs:
        meta_file = col_dir / "collection.json"
        books_file = col_dir / "books.json"
        if not meta_file.exists() or not books_file.exists():
            add_error(
                "gate1_source_integrity",
                "missing_collection_files",
                f"Collection directory {col_dir.name} missing collection.json or books.json.",
                collection=col_dir.name,
            )
            continue

        col_raw_text = meta_file.read_text(encoding="utf-8")
        if _has_secret_leak(col_raw_text, active_key):
            add_error("gate1_source_integrity", "secret_leak", f"Potential secret leak detected in {meta_file.name}.", collection=col_dir.name)

        col_obj = json.loads(col_raw_text).get("data", {})
        col_slug = str(col_obj.get("name", "")).strip()
        if not col_slug:
            add_error("gate3_exact_id_integrity", "empty_collection_slug", f"Collection in {col_dir.name} has empty slug/name.", collection=col_dir.name)
            continue
        if col_slug in seen_collections:
            add_error("gate3_exact_id_integrity", "duplicate_collection_slug", f"Duplicate collection slug: {col_slug}", collection=col_slug)
        seen_collections.add(col_slug)
        snapshot_counts["collections"] += 1

        books = json.loads(books_file.read_text(encoding="utf-8")).get("data", [])
        seen_books: Set[str] = set()
        for book in books:
            book_num = str(book.get("bookNumber", ""))
            if not book_num:
                add_error("gate3_exact_id_integrity", "missing_book_number", f"{col_slug}: book record missing bookNumber.", collection=col_slug)
                continue
            if book_num in seen_books:
                add_error("gate3_exact_id_integrity", "duplicate_book_number", f"{col_slug}: duplicate bookNumber '{book_num}'.", collection=col_slug)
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
                    "missing_book_files",
                    f"{col_slug} book '{book_num}' missing chapters.json or hadiths.json.",
                    collection=col_slug,
                )
                continue

            chapters = json.loads(chapters_file.read_text(encoding="utf-8")).get("data", [])
            if not chapters:
                snapshot_counts["chapterlessBooks"] += 1

            valid_chapter_ids: Set[str] = set()
            canonical_chapter_ids: Set[str] = set()
            for ch in chapters:
                ch_book = str(ch.get("bookNumber", ""))
                if ch_book and ch_book != book_num:
                    ch_book_canon = _canonical_decimal(ch_book)
                    book_num_canon = _canonical_decimal(book_num)
                    if ch_book_canon is not None and ch_book_canon == book_num_canon:
                        add_warning(
                            "gate2_hierarchy_integrity",
                            "chapter_book_number_format_diff",
                            f"{col_slug} book '{book_num}': chapter bookNumber '{ch_book}' matches numerically.",
                            collection=col_slug,
                        )
                    else:
                        add_error(
                            "gate2_hierarchy_integrity",
                            "chapter_book_mismatch",
                            f"{col_slug} book '{book_num}': chapter belongs to mismatched bookNumber '{ch_book}'.",
                            collection=col_slug,
                        )
                ch_id = str(ch.get("chapterId", "")).strip()
                if not ch_id:
                    add_error(
                        "gate3_exact_id_integrity",
                        "missing_chapter_id",
                        f"{col_slug} book '{book_num}': chapter missing chapterId.",
                        collection=col_slug,
                    )
                    continue
                if ch_id in valid_chapter_ids:
                    add_error(
                        "gate3_exact_id_integrity",
                        "duplicate_chapter_id",
                        f"{col_slug} book '{book_num}': duplicate chapterId '{ch_id}'.",
                        collection=col_slug,
                    )
                valid_chapter_ids.add(ch_id)
                canon_ch = _canonical_decimal(ch_id)
                if canon_ch is not None:
                    canonical_chapter_ids.add(canon_ch)
                snapshot_counts["chapters"] += 1

                # Detect divergent EN vs AR chapter numbers/titles (informational, kept separate).
                localized = {str(entry.get("lang", "")): entry for entry in ch.get("chapter", [])}
                en_num = localized.get("en", {}).get("chapterNumber")
                ar_num = localized.get("ar", {}).get("chapterNumber")
                if en_num is not None and ar_num is not None and str(en_num) != str(ar_num):
                    snapshot_counts["divergentChapterMetadata"] += 1

            hadiths = json.loads(hadiths_file.read_text(encoding="utf-8")).get("data", [])
            seen_hadith_nums: Set[str] = set()
            seen_exact_urn_pairs: Set[Tuple[Optional[int], Optional[int]]] = set()
            seen_body_signatures: Set[Tuple[str, Optional[str], Optional[str]]] = set()

            for h in hadiths:
                h_col = str(h.get("collection", col_slug))
                h_book = str(h.get("bookNumber", ""))
                raw_h_num = h.get("hadithNumber")
                h_num = "" if raw_h_num is None else str(raw_h_num).strip()
                h_ch_id = h.get("chapterId")
                h_ch_id_str = str(h_ch_id).strip() if h_ch_id is not None and str(h_ch_id).strip() != "" else None

                langs = h.get("hadith", [])
                en_body: Optional[str] = None
                ar_body: Optional[str] = None
                en_urn: Optional[int] = None
                ar_urn: Optional[int] = None
                for entry in langs:
                    lang_code = str(entry.get("lang", ""))
                    body_val = entry.get("body")
                    if lang_code == "en":
                        en_body = body_val
                        en_urn = _safe_int(entry.get("urn"))
                    elif lang_code == "ar":
                        ar_body = body_val
                        ar_urn = _safe_int(entry.get("urn"))
                    for grade in entry.get("grades", []) or []:
                        if not isinstance(grade, dict):
                            add_error(
                                "gate1_source_integrity",
                                "malformed_grade_entry",
                                f"{col_slug} {book_num}/{h_num}: malformed grade entry.",
                                collection=col_slug,
                            )
                            continue
                        snapshot_counts["grades"] += 1

                # Always count every acquired record so snapshot_counts["hadiths"] reconciles 1:1.
                snapshot_counts["hadiths"] += 1
                fp_key = _hadith_fingerprint_key(col_slug, book_num, h_num, en_urn, ar_urn)
                raw_body_fingerprints[fp_key].append((ar_body, en_body))

                if h_col != col_slug:
                    add_error(
                        "gate2_hierarchy_integrity",
                        "hadith_collection_mismatch",
                        f"{col_slug} book '{book_num}' hadith '{h_num}': mismatched collection '{h_col}'.",
                        collection=col_slug,
                    )
                if h_book != book_num:
                    h_book_canon = _canonical_decimal(h_book)
                    book_num_canon = _canonical_decimal(book_num)
                    if h_book_canon is not None and h_book_canon == book_num_canon:
                        add_warning(
                            "gate2_hierarchy_integrity",
                            "hadith_book_number_format_diff",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': bookNumber '{h_book}' matches numerically.",
                            collection=col_slug,
                        )
                    else:
                        add_error(
                            "gate2_hierarchy_integrity",
                            "hadith_book_mismatch",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': mismatched bookNumber '{h_book}'.",
                            collection=col_slug,
                        )

                # Identity checks — distinguish legitimate shared hadithNumber (distinct URNs) from true duplicates.
                has_urn = en_urn is not None or ar_urn is not None
                if not h_num:
                    if has_urn:
                        snapshot_counts["missingHadithNumberWithUrn"] += 1
                        add_warning(
                            "gate3_exact_id_integrity",
                            "missing_hadith_number_with_urn",
                            f"{col_slug} book '{book_num}': missing hadithNumber preserved via URN (en={en_urn}, ar={ar_urn}).",
                            collection=col_slug,
                        )
                    else:
                        snapshot_counts["unidentifiableHadiths"] += 1
                        add_error(
                            "gate3_exact_id_integrity",
                            "unidentifiable_hadith",
                            f"{col_slug} book '{book_num}': hadith missing both hadithNumber and URN.",
                            collection=col_slug,
                        )
                else:
                    if "," in h_num or "-" in h_num:
                        snapshot_counts["combinedHadithNumbers"] += 1
                    body_sig = (h_num, ar_body, en_body)
                    if has_urn and (en_urn, ar_urn) in seen_exact_urn_pairs:
                        snapshot_counts["exactDuplicateRecords"] += 1
                        add_error(
                            "gate3_exact_id_integrity",
                            "duplicate_urn_record",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': duplicate URN pair (en={en_urn}, ar={ar_urn}).",
                            collection=col_slug,
                        )
                    elif not has_urn and body_sig in seen_body_signatures:
                        snapshot_counts["exactDuplicateRecords"] += 1
                        add_error(
                            "gate3_exact_id_integrity",
                            "exact_duplicate_record",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': exact duplicate record with identical text.",
                            collection=col_slug,
                        )
                    elif h_num in seen_hadith_nums:
                        snapshot_counts["sharedHadithNumbers"] += 1
                        add_warning(
                            "gate3_exact_id_integrity",
                            "shared_hadith_number_distinct_record",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': distinct record shares displayed hadithNumber (en_urn={en_urn}, ar_urn={ar_urn}).",
                            collection=col_slug,
                        )
                    seen_hadith_nums.add(h_num)
                    if has_urn:
                        seen_exact_urn_pairs.add((en_urn, ar_urn))
                    seen_body_signatures.add(body_sig)

                # Chapter hierarchy check — preserve original chapterId; handle sentinel '0'/'0.00' & decimal formatting cleanly.
                if h_ch_id_str is None:
                    snapshot_counts["chapterlessHadiths"] += 1
                elif h_ch_id_str in valid_chapter_ids:
                    pass
                else:
                    h_ch_canon = _canonical_decimal(h_ch_id_str)
                    if h_ch_canon is not None and h_ch_canon in canonical_chapter_ids:
                        snapshot_counts["chapterIdFormatDifferences"] += 1
                        add_warning(
                            "gate2_hierarchy_integrity",
                            "chapter_id_format_diff",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': chapterId '{h_ch_id_str}' matches chapter numerically.",
                            collection=col_slug,
                        )
                    elif h_ch_canon == "0":
                        snapshot_counts["chapterlessHadiths"] += 1
                        snapshot_counts["sentinelZeroChapterIds"] += 1
                        add_warning(
                            "gate2_hierarchy_integrity",
                            "sentinel_zero_chapter_id",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': sentinel chapterId '{h_ch_id_str}' preserved as unlinked.",
                            collection=col_slug,
                        )
                    elif not chapters:
                        snapshot_counts["chapterlessHadiths"] += 1
                        snapshot_counts["unlinkedChapterIdInChapterlessBooks"] += 1
                        add_warning(
                            "gate2_hierarchy_integrity",
                            "unlinked_chapter_id_in_chapterless_book",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': chapterless book has zero chapter records; raw chapterId '{h_ch_id_str}' preserved unlinked.",
                            collection=col_slug,
                        )
                    else:
                        snapshot_counts["missingChapterReferences"] += 1
                        add_error(
                            "gate2_hierarchy_integrity",
                            "missing_chapter_in_chaptered_book",
                            f"{col_slug} book '{book_num}' hadith '{h_num}': chapterId '{h_ch_id_str}' not found in book chapters (book_chapters={len(chapters)}).",
                            collection=col_slug,
                        )

                if not ar_body and not en_body:
                    add_warning(
                        "gate1_source_integrity",
                        "empty_body",
                        f"{col_slug} book '{book_num}' hadith '{h_num}' has neither Arabic nor English body.",
                        collection=col_slug,
                    )

    # Gate 4 & Gate 5: Validate generated bundle and manifest if supplied.
    if bundle_path is not None:
        if not bundle_path.exists():
            add_error("gate5_export_integrity", "missing_bundle_file", f"Bundle file missing: {bundle_path}")
        else:
            bundle_raw = bundle_path.read_text(encoding="utf-8")
            if _has_secret_leak(bundle_raw, active_key):
                add_error("gate5_export_integrity", "secret_leak", "Secret key material detected in exported bundle.")

            bundle = json.loads(bundle_raw)
            if bundle.get("format") != "sunnah_bundle" or bundle.get("schemaVersion") != 1:
                add_error("gate5_export_integrity", "invalid_bundle_header", "Invalid bundle format or schemaVersion (expected sunnah_bundle v1).")

            remaining_fp = {k: list(v) for k, v in raw_body_fingerprints.items()}
            b_counts = {"collections": 0, "books": 0, "chapters": 0, "hadiths": 0, "grades": 0}
            for b_col in bundle.get("collections", []):
                b_counts["collections"] += 1
                slug = b_col.get("slug")
                for b_book in b_col.get("books", []):
                    b_counts["books"] += 1
                    bnum = str(b_book.get("bookNumber", ""))
                    b_counts["chapters"] += len(b_book.get("chapters", []))
                    for b_hadith in b_book.get("hadiths", []):
                        b_counts["hadiths"] += 1
                        hnum = "" if b_hadith.get("hadithNumber") is None else str(b_hadith.get("hadithNumber"))
                        en_urn = _safe_int(b_hadith.get("englishUrn"))
                        ar_urn = _safe_int(b_hadith.get("arabicUrn"))
                        b_counts["grades"] += len(b_hadith.get("grades", []))
                        key = _hadith_fingerprint_key(slug, bnum, hnum, en_urn, ar_urn)
                        candidates = remaining_fp.get(key)
                        if not candidates:
                            add_error(
                                "gate4_bundle_consistency",
                                "unexpected_bundle_hadith",
                                f"Bundle contains hadith not matched in raw snapshot: {key}",
                                collection=slug,
                            )
                        else:
                            expected_ar, expected_en = candidates.pop(0)
                            if b_hadith.get("rawArabicBody") != expected_ar:
                                add_error(
                                    "gate4_bundle_consistency",
                                    "altered_arabic_body",
                                    f"Raw Arabic body altered for {slug} {bnum}/{hnum} (en_urn={en_urn}, ar_urn={ar_urn}).",
                                    collection=slug,
                                )
                            if b_hadith.get("rawEnglishBody") != expected_en:
                                add_error(
                                    "gate4_bundle_consistency",
                                    "altered_english_body",
                                    f"Raw English body altered for {slug} {bnum}/{hnum} (en_urn={en_urn}, ar_urn={ar_urn}).",
                                    collection=slug,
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
                        "bundle_count_mismatch",
                        f"Bundle count mismatch for {metric}: bundle={b_counts[metric]} snapshot={expected}.",
                    )

    if manifest_path is not None:
        if not manifest_path.exists():
            add_error("gate5_export_integrity", "missing_manifest_file", f"Manifest file missing: {manifest_path}")
        else:
            manifest_raw = manifest_path.read_text(encoding="utf-8")
            if _has_secret_leak(manifest_raw, active_key):
                add_error("gate5_export_integrity", "secret_leak", "Secret key material detected in manifest.")
            manifest = json.loads(manifest_raw)
            for required in ("schemaVersion", "source", "generatedAtUtc", "bundleFile", "bundleSha256", "counts", "attribution"):
                if not manifest.get(required):
                    add_error("gate5_export_integrity", "missing_manifest_field", f"Manifest missing required field '{required}'.")
            if bundle_path is not None and bundle_path.exists():
                actual_sha = sha256_file(bundle_path)
                if manifest.get("bundleSha256") != actual_sha:
                    add_error(
                        "gate5_export_integrity",
                        "manifest_sha256_mismatch",
                        f"Manifest SHA-256 mismatch: manifest={manifest.get('bundleSha256')} actual={actual_sha}.",
                    )

    return _finalize_report(
        gates, snapshot_dir, bundle_path, snapshot_counts,
        error_categories, warning_categories,
        affected_collections_errors, affected_collections_warnings,
    )


def _finalize_report(
    gates: Dict[str, Dict[str, Any]],
    snapshot_dir: Path,
    bundle_path: Optional[Path],
    counts: Dict[str, int],
    error_categories: collections.Counter[str],
    warning_categories: collections.Counter[str],
    affected_collections_errors: collections.Counter[str],
    affected_collections_warnings: collections.Counter[str],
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
        "errorCategories": dict(error_categories.most_common()),
        "warningCategories": dict(warning_categories.most_common()),
        "affectedCollectionsErrors": dict(affected_collections_errors.most_common()),
        "affectedCollectionsWarnings": dict(affected_collections_warnings.most_common()),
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
