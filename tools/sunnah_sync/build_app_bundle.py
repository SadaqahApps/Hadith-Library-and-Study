"""Builds a validated, versioned Sunnah.com app bundle from an immutable snapshot.

Blocks export (non-zero exit, deletes unvalidated staging output) if any of the
5 validation gates report critical errors. Never embeds SUNNAH_API_KEY.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional

try:
    from .validate_export import sha256_file, validate_snapshot
except ImportError:
    from validate_export import sha256_file, validate_snapshot  # type: ignore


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


def _lang_map(entries: Optional[List[Dict[str, Any]]]) -> Dict[str, Dict[str, Any]]:
    result: Dict[str, Dict[str, Any]] = {}
    for entry in entries or []:
        lang = str(entry.get("lang", "")).strip()
        if lang:
            result[lang] = entry
    return result


def build_bundle_payload(snapshot_dir: Path, source_version: str) -> Dict[str, Any]:
    raw_collections_root = snapshot_dir / "collections"
    col_dirs = sorted(p for p in raw_collections_root.iterdir() if p.is_dir()) if raw_collections_root.exists() else []
    generated_at = dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat()
    generated_ms = int(dt.datetime.now(dt.timezone.utc).timestamp() * 1000)

    collections_out: List[Dict[str, Any]] = []
    totals = {"collections": 0, "books": 0, "chapters": 0, "hadiths": 0, "grades": 0}

    for col_dir in col_dirs:
        col_meta_wrapper = json.loads((col_dir / "collection.json").read_text(encoding="utf-8"))
        col_raw = col_meta_wrapper["data"]
        col_slug = str(col_raw["name"])
        col_langs = _lang_map(col_raw.get("collection"))
        en_col = col_langs.get("en", {})
        ar_col = col_langs.get("ar", {})

        books_raw = json.loads((col_dir / "books.json").read_text(encoding="utf-8"))["data"]
        books_out: List[Dict[str, Any]] = []

        for book_sort, book_raw in enumerate(books_raw):
            book_num = str(book_raw["bookNumber"])
            book_langs = _lang_map(book_raw.get("book"))
            en_book = book_langs.get("en", {})
            ar_book = book_langs.get("ar", {})

            safe_book = "".join(ch if ch.isalnum() or ch in ("-", "_", ".") else "_" for ch in book_num)
            book_dir = col_dir / "books" / safe_book
            chapters_raw = json.loads((book_dir / "chapters.json").read_text(encoding="utf-8"))["data"]
            hadiths_raw = json.loads((book_dir / "hadiths.json").read_text(encoding="utf-8"))["data"]

            chapters_out: List[Dict[str, Any]] = []
            for ch_sort, ch_raw in enumerate(chapters_raw):
                ch_langs = _lang_map(ch_raw.get("chapter"))
                en_ch = ch_langs.get("en", {})
                ar_ch = ch_langs.get("ar", {})
                ch_num_en = en_ch.get("chapterNumber")
                ch_num_ar = ar_ch.get("chapterNumber")
                chapters_out.append(
                    {
                        "sourceChapterId": str(ch_raw["chapterId"]),
                        "chapterNumberEnglish": str(ch_num_en) if ch_num_en is not None else None,
                        "chapterNumberArabic": str(ch_num_ar) if ch_num_ar is not None else None,
                        "titleEnglish": en_ch.get("chapterTitle") or "",
                        "titleArabic": ar_ch.get("chapterTitle"),
                        "introEnglish": en_ch.get("intro"),
                        "introArabic": ar_ch.get("intro"),
                        "endingEnglish": en_ch.get("ending"),
                        "endingArabic": ar_ch.get("ending"),
                        "sortOrder": ch_sort,
                    }
                )
            totals["chapters"] += len(chapters_out)

            hadiths_out: List[Dict[str, Any]] = []
            for h_sort, h_raw in enumerate(hadiths_raw):
                raw_h_num = h_raw.get("hadithNumber")
                h_num = "" if raw_h_num is None else str(raw_h_num).strip()
                h_ch_id = h_raw.get("chapterId")
                h_ch_id_str = (
                    str(h_ch_id).strip()
                    if h_ch_id is not None and str(h_ch_id).strip() != ""
                    else None
                )
                h_langs = _lang_map(h_raw.get("hadith"))
                en_h = h_langs.get("en", {})
                ar_h = h_langs.get("ar", {})

                grades_out: List[Dict[str, Any]] = []
                grade_sort = 0
                for lang_code in ("en", "ar"):
                    lang_entry = h_langs.get(lang_code)
                    if not lang_entry:
                        continue
                    for g in lang_entry.get("grades") or []:
                        grades_out.append(
                            {
                                "lang": lang_code,
                                "gradedBy": g.get("graded_by") or "",
                                "grade": g.get("grade") or "",
                                "sourceProvenance": f"Sunnah.com API v1 ({col_slug})",
                                "sortOrder": grade_sort,
                            }
                        )
                        grade_sort += 1
                totals["grades"] += len(grades_out)

                en_urn = en_h.get("urn")
                ar_urn = ar_h.get("urn")
                if h_num:
                    source_url = f"https://sunnah.com/{col_slug}:{h_num}"
                    col_ref = f"{en_col.get('title') or col_slug} {h_num}"
                else:
                    fallback_urn = _safe_int(en_urn) or _safe_int(ar_urn)
                    source_url = f"https://sunnah.com/urn/{fallback_urn}" if fallback_urn is not None else None
                    col_ref = (en_col.get('title') or col_slug) + (f" (URN {fallback_urn})" if fallback_urn is not None else "")

                hadiths_out.append(
                    {
                        "hadithNumber": h_num,
                        "sourceChapterId": h_ch_id_str,
                        "collectionReference": col_ref,
                        "englishUrn": _safe_int(en_urn),
                        "arabicUrn": _safe_int(ar_urn),
                        "rawArabicBody": ar_h.get("body"),
                        "rawEnglishBody": en_h.get("body"),
                        "sourceUrl": source_url,
                        "sourceProvenance": f"Sunnah.com API v1 ({source_version})",
                        "sortOrder": h_sort,
                        "grades": grades_out,
                    }
                )
            totals["hadiths"] += len(hadiths_out)

            books_out.append(
                {
                    "bookNumber": book_num,
                    "titleEnglish": en_book.get("name") or book_num,
                    "titleArabic": ar_book.get("name"),
                    "hadithStartNumber": _safe_int(book_raw.get("hadithStartNumber")),
                    "hadithEndNumber": _safe_int(book_raw.get("hadithEndNumber")),
                    "numberOfHadith": _safe_int(book_raw.get("numberOfHadith")),
                    "sortOrder": book_sort,
                    "chapters": chapters_out,
                    "hadiths": hadiths_out,
                }
            )
        totals["books"] += len(books_out)

        collections_out.append(
            {
                "slug": col_slug,
                "nameEnglish": en_col.get("title") or col_slug,
                "nameArabic": ar_col.get("title"),
                "shortIntroEnglish": en_col.get("shortIntro"),
                "shortIntroArabic": ar_col.get("shortIntro"),
                "hasBooks": col_raw.get("hasBooks"),
                "hasChapters": col_raw.get("hasChapters"),
                "totalHadithCount": col_raw.get("totalHadith") or sum(len(b["hadiths"]) for b in books_out),
                "totalAvailableHadith": col_raw.get("totalAvailableHadith"),
                "sourceAttribution": "Sunnah.com API v1 (https://sunnah.com)",
                "licenseInfo": "Source rights retained by Sunnah.com and respective translators/publishers; see https://sunnah.com/about",
                "sourceVersion": source_version,
                "lastSyncedAtEpochMs": generated_ms,
                "books": books_out,
            }
        )
        totals["collections"] += 1

    return {
        "format": "sunnah_bundle",
        "schemaVersion": 1,
        "source": "sunnah.com",
        "sourceVersion": source_version,
        "generatedAtUtc": generated_at,
        "generatedAtEpochMs": generated_ms,
        "attribution": "Data acquired from Sunnah.com API v1 (https://sunnah.com). Original Arabic and English text preserved verbatim.",
        "counts": totals,
        "collections": collections_out,
    }


def export_validated_bundle(
    snapshot_dir: Path,
    output_dir: Path,
    source_version: str,
    build_chunks: bool = True,
    max_chunk_bytes: int = 24_000_000,
) -> Dict[str, Any]:
    output_dir.mkdir(parents=True, exist_ok=True)
    bundle_name = f"sunnah_bundle_{source_version}.json"
    bundle_path = output_dir / bundle_name
    manifest_path = output_dir / "manifest.json"
    report_path = output_dir / "validation_report.json"

    # Pre-validate raw snapshot before building bundle.
    pre_report = validate_snapshot(snapshot_dir)
    if pre_report["status"] == "FAIL":
        report_path.write_text(json.dumps(pre_report, ensure_ascii=False, indent=2), encoding="utf-8")
        raise RuntimeError(
            f"Export blocked by raw snapshot validation failure ({pre_report['totalErrors']} errors). "
            f"See {report_path}"
        )

    payload = build_bundle_payload(snapshot_dir, source_version=source_version)
    bundle_path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")

    manifest = {
        "schemaVersion": 1,
        "source": "sunnah.com",
        "sourceVersion": source_version,
        "generatedAtUtc": payload["generatedAtUtc"],
        "bundleFile": bundle_name,
        "bundleSha256": sha256_file(bundle_path),
        "bundleSizeBytes": bundle_path.stat().st_size,
        "counts": payload["counts"],
        "attribution": payload["attribution"],
    }
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")

    full_report = validate_snapshot(snapshot_dir, bundle_path=bundle_path, manifest_path=manifest_path)
    report_path.write_text(json.dumps(full_report, ensure_ascii=False, indent=2), encoding="utf-8")
    if full_report["status"] == "FAIL":
        # Remove unvalidated export files so broken bundles cannot be consumed.
        bundle_path.unlink(missing_ok=True)
        manifest_path.unlink(missing_ok=True)
        raise RuntimeError(
            f"Export blocked by post-build validation failure ({full_report['totalErrors']} errors). "
            f"See {report_path}"
        )

    if build_chunks:
        # Lazy import avoids circular dependency with chunk_bundle importing build_bundle_payload.
        try:
            from .chunk_bundle import create_chunked_export, verify_and_reassemble_chunks
        except ImportError:
            from chunk_bundle import create_chunked_export, verify_and_reassemble_chunks  # type: ignore

        chunks_dir = output_dir / "chunks"
        create_chunked_export(
            output_dir=chunks_dir,
            bundle_path=bundle_path,
            source_version=source_version,
            snapshot_id=source_version.replace(".", "-"),
            max_chunk_bytes=max_chunk_bytes,
        )
        verified_manifest, _ = verify_and_reassemble_chunks(
            chunks_dir / "chunks_manifest.json",
            enforce_max_bytes=max_chunk_bytes,
        )
        if verified_manifest["totalCounts"] != payload["counts"]:
            raise RuntimeError(
                f"Chunked export count mismatch: chunks={verified_manifest['totalCounts']} "
                f"bundle={payload['counts']}."
            )
        full_report["chunkedExport"] = {
            "manifestFile": str(chunks_dir / "chunks_manifest.json"),
            "totalParts": verified_manifest["totalParts"],
            "maxChunkBytes": max_chunk_bytes,
            "maxObservedBytes": max(p["sizeBytes"] for p in verified_manifest["parts"]),
            "totalCounts": verified_manifest["totalCounts"],
        }
        report_path.write_text(json.dumps(full_report, ensure_ascii=False, indent=2), encoding="utf-8")

    return full_report


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Build validated Sunnah.com Android app bundle.")
    parser.add_argument("--snapshot-dir", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument(
        "--source-version",
        type=str,
        default=dt.datetime.now(dt.timezone.utc).strftime("%Y.%m.%d"),
    )
    parser.add_argument(
        "--max-chunk-bytes",
        type=int,
        default=24_000_000,
    )
    parser.add_argument(
        "--skip-chunks",
        action="store_true",
        help="Skip generating < 25 MB chunked JSON parts alongside the full bundle.",
    )
    args = parser.parse_args(argv)
    try:
        report = export_validated_bundle(
            args.snapshot_dir,
            args.output_dir,
            args.source_version,
            build_chunks=not args.skip_chunks,
            max_chunk_bytes=args.max_chunk_bytes,
        )
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        return 1
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
