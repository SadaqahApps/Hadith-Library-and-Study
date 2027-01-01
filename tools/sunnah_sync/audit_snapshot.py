"""Read-only diagnostic auditor for an existing raw Sunnah.com snapshot.

Never modifies, deletes, or overwrites snapshot files and never calls the API.
Categorizes every chapterId mismatch, bookNumber mismatch, shared hadithNumber,
and missing hadithNumber record with representative original raw JSON records.

Usage:
    python3 tools/sunnah_sync/audit_snapshot.py \\
        --snapshot-dir tools/sunnah_sync/raw_snapshots/2027-01-01 \\
        --output tools/sunnah_sync/dist/2027.01.01/audit_report.json
"""

from __future__ import annotations

import argparse
import collections
import datetime as dt
import json
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional, Set, Tuple

try:
    from .validate_export import _canonical_decimal, _safe_int
except ImportError:
    from validate_export import _canonical_decimal, _safe_int  # type: ignore


class _Bucket:
    """Tracks count, per-collection breakdown, and bounded representative examples."""

    def __init__(self, max_examples: int) -> None:
        self.count = 0
        self.max_examples = max_examples
        self.collections: collections.Counter[str] = collections.Counter()
        self.examples: List[Dict[str, Any]] = []

    def record(self, col_slug: str, example: Dict[str, Any]) -> None:
        self.count += 1
        if col_slug:
            self.collections[col_slug] += 1
        if len(self.examples) < self.max_examples:
            self.examples.append(example)

    def to_dict(self) -> Dict[str, Any]:
        return {
            "count": self.count,
            "affectedCollections": dict(self.collections.most_common()),
            "examples": self.examples,
        }


def _extract_lang_summary(h_raw: Dict[str, Any]) -> Dict[str, Any]:
    en_urn: Optional[int] = None
    ar_urn: Optional[int] = None
    en_body: Optional[str] = None
    ar_body: Optional[str] = None
    for entry in h_raw.get("hadith", []) or []:
        lang = str(entry.get("lang", ""))
        if lang == "en":
            en_urn = _safe_int(entry.get("urn"))
            en_body = entry.get("body")
        elif lang == "ar":
            ar_urn = _safe_int(entry.get("urn"))
            ar_body = entry.get("body")
    return {
        "englishUrn": en_urn,
        "arabicUrn": ar_urn,
        "englishBody": en_body,
        "arabicBody": ar_body,
    }


def _preview(text: Optional[str], limit: int = 160) -> Optional[str]:
    if text is None:
        return None
    s = str(text)
    return s if len(s) <= limit else s[:limit] + "..."


def audit_snapshot(snapshot_dir: Path, max_examples: int = 5) -> Dict[str, Any]:
    if not snapshot_dir.exists():
        raise FileNotFoundError(f"Snapshot directory does not exist: {snapshot_dir}")

    raw_collections_root = snapshot_dir / "collections"
    col_dirs = (
        sorted(p for p in raw_collections_root.iterdir() if p.is_dir())
        if raw_collections_root.exists()
        else []
    )

    totals = {
        "collections": 0,
        "books": 0,
        "chapters": 0,
        "hadiths": 0,
        "grades": 0,
        "chapterlessBooks": 0,
        "combinedHadithNumbers": 0,
        "divergentChapterMetadata": 0,
    }

    chapter_buckets = {
        "sentinelZero": _Bucket(max_examples),
        "formatDifference": _Bucket(max_examples),
        "chapterlessBookNonZero": _Bucket(max_examples),
        "chapteredBookMissing": _Bucket(max_examples),
    }
    book_buckets = {
        "chapterBookFormatDiff": _Bucket(max_examples),
        "chapterBookMismatch": _Bucket(max_examples),
        "hadithBookFormatDiff": _Bucket(max_examples),
        "hadithBookMismatch": _Bucket(max_examples),
    }
    shared_number_buckets = {
        "distinctUrns": _Bucket(max_examples),
        "distinctTextNoUrn": _Bucket(max_examples),
        "duplicateUrns": _Bucket(max_examples),
        "exactDuplicateNoUrn": _Bucket(max_examples),
    }
    missing_number_buckets = {
        "withUrn": _Bucket(max_examples),
        "withoutUrn": _Bucket(max_examples),
    }
    missing_files_bucket = _Bucket(max_examples)

    for col_dir in col_dirs:
        meta_file = col_dir / "collection.json"
        books_file = col_dir / "books.json"
        if not meta_file.exists() or not books_file.exists():
            missing_files_bucket.record(
                col_dir.name,
                {"collectionDir": col_dir.name, "missing": "collection.json or books.json"},
            )
            continue

        col_obj = json.loads(meta_file.read_text(encoding="utf-8")).get("data", {})
        col_slug = str(col_obj.get("name", "")).strip() or col_dir.name
        totals["collections"] += 1

        books = json.loads(books_file.read_text(encoding="utf-8")).get("data", [])
        for book in books:
            book_num = str(book.get("bookNumber", ""))
            totals["books"] += 1

            safe_book = "".join(ch if ch.isalnum() or ch in ("-", "_", ".") else "_" for ch in book_num)
            book_dir = col_dir / "books" / safe_book
            chapters_file = book_dir / "chapters.json"
            hadiths_file = book_dir / "hadiths.json"
            if not chapters_file.exists() or not hadiths_file.exists():
                missing_files_bucket.record(
                    col_slug,
                    {"collection": col_slug, "bookNumber": book_num, "missing": "chapters.json or hadiths.json"},
                )
                continue

            chapters = json.loads(chapters_file.read_text(encoding="utf-8")).get("data", [])
            if not chapters:
                totals["chapterlessBooks"] += 1

            valid_chapter_ids: Set[str] = set()
            canonical_to_raw_chapters: Dict[str, List[str]] = collections.defaultdict(list)
            book_canon = _canonical_decimal(book_num)

            for ch in chapters:
                ch_book = str(ch.get("bookNumber", ""))
                if ch_book and ch_book != book_num:
                    ch_book_canon = _canonical_decimal(ch_book)
                    example = {
                        "collection": col_slug,
                        "bookNumber": book_num,
                        "chapterBookNumber": ch_book,
                        "chapterId": ch.get("chapterId"),
                    }
                    if ch_book_canon is not None and ch_book_canon == book_canon:
                        book_buckets["chapterBookFormatDiff"].record(col_slug, example)
                    else:
                        book_buckets["chapterBookMismatch"].record(col_slug, example)

                ch_id = str(ch.get("chapterId", "")).strip()
                if ch_id:
                    valid_chapter_ids.add(ch_id)
                    canon = _canonical_decimal(ch_id)
                    if canon is not None:
                        canonical_to_raw_chapters[canon].append(ch_id)
                totals["chapters"] += 1

                localized = {str(entry.get("lang", "")): entry for entry in ch.get("chapter", []) or []}
                en_num = localized.get("en", {}).get("chapterNumber")
                ar_num = localized.get("ar", {}).get("chapterNumber")
                if en_num is not None and ar_num is not None and str(en_num) != str(ar_num):
                    totals["divergentChapterMetadata"] += 1

            sample_chapter_ids = sorted(valid_chapter_ids)[:10]
            hadiths = json.loads(hadiths_file.read_text(encoding="utf-8")).get("data", [])

            seen_by_num: Dict[str, List[Dict[str, Any]]] = collections.defaultdict(list)
            seen_urn_pairs: Dict[Tuple[Optional[int], Optional[int]], Dict[str, Any]] = {}
            seen_body_sigs: Dict[Tuple[str, Optional[str], Optional[str]], Dict[str, Any]] = {}

            for h in hadiths:
                totals["hadiths"] += 1
                h_book = str(h.get("bookNumber", ""))
                raw_h_num = h.get("hadithNumber")
                h_num = "" if raw_h_num is None else str(raw_h_num).strip()
                h_ch_id = h.get("chapterId")
                h_ch_id_str = (
                    str(h_ch_id).strip()
                    if h_ch_id is not None and str(h_ch_id).strip() != ""
                    else None
                )
                lang_info = _extract_lang_summary(h)
                en_urn = lang_info["englishUrn"]
                ar_urn = lang_info["arabicUrn"]
                has_urn = en_urn is not None or ar_urn is not None

                for entry in h.get("hadith", []) or []:
                    totals["grades"] += len(entry.get("grades", []) or [])

                if h_book != book_num:
                    h_book_canon = _canonical_decimal(h_book)
                    example = {
                        "collection": col_slug,
                        "bookNumber": book_num,
                        "hadithBookNumber": h_book,
                        "hadithNumber": h_num,
                        "englishUrn": en_urn,
                        "arabicUrn": ar_urn,
                    }
                    if h_book_canon is not None and h_book_canon == book_canon:
                        book_buckets["hadithBookFormatDiff"].record(col_slug, example)
                    else:
                        book_buckets["hadithBookMismatch"].record(col_slug, example)

                # Chapter audit
                if h_ch_id_str is not None and h_ch_id_str not in valid_chapter_ids:
                    h_ch_canon = _canonical_decimal(h_ch_id_str)
                    matching_raw = (
                        canonical_to_raw_chapters.get(h_ch_canon, [])
                        if h_ch_canon is not None
                        else []
                    )
                    base_example = {
                        "collection": col_slug,
                        "bookNumber": book_num,
                        "hadithNumber": h_num,
                        "hadithChapterId": h_ch_id_str,
                        "rawChapterIdField": h_ch_id,
                        "englishUrn": en_urn,
                        "arabicUrn": ar_urn,
                        "bookChapterCount": len(chapters),
                    }
                    if matching_raw:
                        base_example["matchingChapterIds"] = matching_raw
                        chapter_buckets["formatDifference"].record(col_slug, base_example)
                    elif h_ch_canon == "0":
                        chapter_buckets["sentinelZero"].record(col_slug, base_example)
                    elif not chapters:
                        chapter_buckets["chapterlessBookNonZero"].record(col_slug, base_example)
                    else:
                        base_example["sampleAvailableChapterIds"] = sample_chapter_ids
                        chapter_buckets["chapteredBookMissing"].record(col_slug, base_example)

                # Identity audit
                if not h_num:
                    full_example = {
                        "collection": col_slug,
                        "bookNumber": book_num,
                        "englishUrn": en_urn,
                        "arabicUrn": ar_urn,
                        "rawRecord": h,
                    }
                    if has_urn:
                        missing_number_buckets["withUrn"].record(col_slug, full_example)
                    else:
                        missing_number_buckets["withoutUrn"].record(col_slug, full_example)
                else:
                    if "," in h_num or "-" in h_num:
                        totals["combinedHadithNumbers"] += 1

                    current_summary = {
                        "collection": col_slug,
                        "bookNumber": book_num,
                        "hadithNumber": h_num,
                        "chapterId": h_ch_id_str,
                        "englishUrn": en_urn,
                        "arabicUrn": ar_urn,
                        "englishPreview": _preview(lang_info["englishBody"]),
                        "arabicPreview": _preview(lang_info["arabicBody"]),
                    }
                    body_sig = (h_num, lang_info["arabicBody"], lang_info["englishBody"])

                    if has_urn and (en_urn, ar_urn) in seen_urn_pairs:
                        shared_number_buckets["duplicateUrns"].record(
                            col_slug,
                            {"first": seen_urn_pairs[(en_urn, ar_urn)], "duplicate": current_summary},
                        )
                    elif not has_urn and body_sig in seen_body_sigs:
                        shared_number_buckets["exactDuplicateNoUrn"].record(
                            col_slug,
                            {"first": seen_body_sigs[body_sig], "duplicate": current_summary},
                        )
                    elif h_num in seen_by_num:
                        prev = seen_by_num[h_num][0]
                        bucket_key = "distinctUrns" if has_urn else "distinctTextNoUrn"
                        shared_number_buckets[bucket_key].record(
                            col_slug,
                            {"first": prev, "additional": current_summary},
                        )

                    seen_by_num[h_num].append(current_summary)
                    if has_urn:
                        seen_urn_pairs[(en_urn, ar_urn)] = current_summary
                    seen_body_sigs[body_sig] = current_summary

    return {
        "auditedAtUtc": dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat(),
        "snapshotDir": str(snapshot_dir),
        "totals": totals,
        "missingFiles": missing_files_bucket.to_dict(),
        "chapterIdMismatches": {k: v.to_dict() for k, v in chapter_buckets.items()},
        "bookNumberMismatches": {k: v.to_dict() for k, v in book_buckets.items()},
        "sharedHadithNumbers": {k: v.to_dict() for k, v in shared_number_buckets.items()},
        "missingHadithNumbers": {k: v.to_dict() for k, v in missing_number_buckets.items()},
    }


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(
        description="Read-only diagnostic auditor for an existing raw Sunnah.com snapshot."
    )
    parser.add_argument("--snapshot-dir", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=None)
    parser.add_argument("--max-examples", type=int, default=5)
    args = parser.parse_args(argv)

    try:
        report = audit_snapshot(args.snapshot_dir, max_examples=max(1, args.max_examples))
    except FileNotFoundError as exc:
        print(str(exc), file=sys.stderr)
        return 1

    rendered = json.dumps(report, ensure_ascii=False, indent=2)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(rendered, encoding="utf-8")
    print(rendered)
    return 0


if __name__ == "__main__":
    sys.exit(main())
