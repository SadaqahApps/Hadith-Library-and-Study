"""Staged, one-part-at-a-time validator and collector for chunked Sunnah.com bundles.

Supports uploading `chunks_manifest.json` and each `sunnah_bundle_<version>.partXXXofYYY.json`
individually across separate turns without declaring the library import complete until every
expected part is present, checksum-verified, and accounted for.

All staged files and status state live under `tools/sunnah_sync/state/staged_import/`
(already excluded by `.gitignore`). This script never modifies existing Android source files,
Room databases, Hadith-KG data, Al-Jami data, user study data, or release signing files.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import re
import shutil
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional, Set, Tuple

try:
    from .chunk_bundle import (
        DEFAULT_MAX_CHUNK_BYTES,
        _compute_bundle_counts,
        verify_and_reassemble_chunks,
    )
    from .validate_export import sha256_file
except ImportError:
    from chunk_bundle import (  # type: ignore
        DEFAULT_MAX_CHUNK_BYTES,
        _compute_bundle_counts,
        verify_and_reassemble_chunks,
    )
    from validate_export import sha256_file  # type: ignore

SCRIPT_DIR = Path(__file__).resolve().parent
DEFAULT_STAGING_DIR = SCRIPT_DIR / "state" / "staged_import"
DEFAULT_DIST_DIR = SCRIPT_DIR / "dist"
MANIFEST_FILE_NAME = "chunks_manifest.json"
STATUS_FILE_NAME = "staging_status.json"
HEX_SHA256_RE = re.compile(r"^[0-9a-fA-F]{64}$")
DEFAULT_EXPECTED_PARTS = 6


def _now_utc_iso() -> str:
    return dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat()


def _is_safe_file_name(name: str) -> bool:
    return bool(name) and ".." not in name and "/" not in name and "\\" not in name


def _load_json(path: Path) -> Dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def _save_json(path: Path, data: Dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def _validate_manifest_structure(
    manifest: Dict[str, Any],
    expected_parts: Optional[int] = DEFAULT_EXPECTED_PARTS,
) -> Dict[str, Any]:
    if manifest.get("format") != "sunnah_bundle_chunked_manifest":
        raise ValueError(
            f"Unsupported manifest format {manifest.get('format')!r}. "
            "Expected 'sunnah_bundle_chunked_manifest'."
        )
    if manifest.get("schemaVersion") != 1:
        raise ValueError(
            f"Unsupported manifest schemaVersion {manifest.get('schemaVersion')!r}. Expected 1."
        )
    if manifest.get("source") != "sunnah.com":
        raise ValueError(
            f"Unexpected manifest source {manifest.get('source')!r}. Expected 'sunnah.com'."
        )
    source_version = str(manifest.get("sourceVersion", "")).strip()
    snapshot_id = str(manifest.get("snapshotId", "")).strip()
    manifest_id = str(manifest.get("chunkManifestId", "")).strip()
    if not source_version:
        raise ValueError("Manifest is missing sourceVersion.")
    if not snapshot_id:
        raise ValueError("Manifest is missing snapshotId.")
    if not HEX_SHA256_RE.match(manifest_id):
        raise ValueError("Manifest is missing a valid 64-hex chunkManifestId.")

    total_parts = int(manifest.get("totalParts", 0))
    parts = manifest.get("parts")
    if not isinstance(parts, list) or total_parts < 1 or len(parts) != total_parts:
        raise ValueError(
            f"Manifest part count mismatch: totalParts={total_parts}, entries={len(parts) if isinstance(parts, list) else 'invalid'}."
        )
    if expected_parts is not None and total_parts != expected_parts:
        raise ValueError(
            f"Expected a {expected_parts}-part manifest, but manifest declares totalParts={total_parts}."
        )

    seen_nums: Set[int] = set()
    seen_names: Set[str] = set()
    sum_chapters = 0
    sum_hadiths = 0
    sum_grades = 0
    union_slugs: Set[str] = set()

    for entry in sorted(parts, key=lambda p: int(p.get("partNumber", -1))):
        p_num = int(entry.get("partNumber", -1))
        file_name = str(entry.get("fileName", ""))
        size_bytes = int(entry.get("sizeBytes", -1))
        sha = str(entry.get("sha256", ""))
        counts = entry.get("counts") or {}

        if p_num < 1 or p_num > total_parts or p_num in seen_nums:
            raise ValueError(f"Invalid or duplicate partNumber {p_num} in manifest.")
        if not _is_safe_file_name(file_name) or file_name in seen_names:
            raise ValueError(f"Invalid or duplicate fileName {file_name!r} in manifest.")
        if size_bytes <= 0:
            raise ValueError(f"Invalid sizeBytes {size_bytes} for part {p_num} ({file_name}).")
        if not HEX_SHA256_RE.match(sha):
            raise ValueError(f"Invalid SHA-256 digest for part {p_num} ({file_name}).")

        seen_nums.add(p_num)
        seen_names.add(file_name)
        sum_chapters += int(counts.get("chapters", 0))
        sum_hadiths += int(counts.get("hadiths", 0))
        sum_grades += int(counts.get("grades", 0))
        union_slugs.update(str(s) for s in entry.get("collectionSlugs", []))

    if seen_nums != set(range(1, total_parts + 1)):
        raise ValueError(f"Manifest does not define sequential parts 1..{total_parts}.")

    total_counts = manifest.get("totalCounts") or {}
    if (
        sum_chapters != int(total_counts.get("chapters", -1))
        or sum_hadiths != int(total_counts.get("hadiths", -1))
        or sum_grades != int(total_counts.get("grades", -1))
    ):
        raise ValueError(
            "Manifest part record sums do not match totalCounts: "
            f"sums=(ch={sum_chapters}, h={sum_hadiths}, g={sum_grades}), "
            f"totalCounts={total_counts}."
        )

    declared_slugs = set(str(s) for s in manifest.get("collectionSlugs", []))
    if declared_slugs and union_slugs != declared_slugs:
        raise ValueError(
            f"Manifest part collectionSlugs union mismatch: "
            f"missing={sorted(declared_slugs - union_slugs)}, extra={sorted(union_slugs - declared_slugs)}."
        )

    return {
        "sourceVersion": source_version,
        "snapshotId": snapshot_id,
        "chunkManifestId": manifest_id,
        "totalParts": total_parts,
        "totalCounts": total_counts,
        "collectionSlugs": sorted(declared_slugs or union_slugs),
    }


def _inspect_part_exceptions(payload: Dict[str, Any]) -> Dict[str, Any]:
    chapterless_books: List[Dict[str, Any]] = []
    empty_number_with_urn = 0
    unidentifiable_hadiths = 0
    missing_arabic = 0
    missing_english = 0
    unlinked_chapter_refs = 0
    sentinel_chapter_zero_refs = 0

    for col in payload.get("collections", []):
        slug = str(col.get("slug", ""))
        for book in col.get("books", []):
            book_num = str(book.get("bookNumber", ""))
            chapters = book.get("chapters", [])
            hadiths = book.get("hadiths", [])
            ch_ids = {str(ch.get("sourceChapterId", "")).strip() for ch in chapters if str(ch.get("sourceChapterId", "")).strip()}

            if not chapters and hadiths:
                chapterless_books.append(
                    {
                        "collection": slug,
                        "bookNumber": book_num,
                        "hadithCountInPart": len(hadiths),
                    }
                )

            for h in hadiths:
                h_num = str(h.get("hadithNumber", "")).strip()
                en_urn = h.get("englishUrn")
                ar_urn = h.get("arabicUrn")
                has_urn = en_urn is not None or ar_urn is not None
                if not h_num and has_urn:
                    empty_number_with_urn += 1
                elif not h_num and not has_urn:
                    unidentifiable_hadiths += 1
                if not str(h.get("rawArabicBody") or "").strip():
                    missing_arabic += 1
                if not str(h.get("rawEnglishBody") or "").strip():
                    missing_english += 1
                src_ch = str(h.get("sourceChapterId") or "").strip()
                if src_ch:
                    if src_ch in ("0", "0.0", "0.00"):
                        sentinel_chapter_zero_refs += 1
                    elif chapters and src_ch not in ch_ids:
                        unlinked_chapter_refs += 1

    return {
        "chapterlessBooksInPart": chapterless_books,
        "emptyHadithNumberWithUrn": empty_number_with_urn,
        "unidentifiableHadiths": unidentifiable_hadiths,
        "hadithsWithoutArabic": missing_arabic,
        "hadithsWithoutEnglish": missing_english,
        "sentinelChapterZeroRefs": sentinel_chapter_zero_refs,
        "chapterRefsOutsidePartChapters": unlinked_chapter_refs,
    }


def _load_status(staging_dir: Path) -> Dict[str, Any]:
    status_path = staging_dir / STATUS_FILE_NAME
    if not status_path.exists():
        raise FileNotFoundError(
            "No staged import manifest registered yet. Register chunks_manifest.json first."
        )
    return _load_json(status_path)


def register_manifest(
    manifest_path: Path,
    staging_dir: Path = DEFAULT_STAGING_DIR,
    expected_parts: Optional[int] = DEFAULT_EXPECTED_PARTS,
) -> Dict[str, Any]:
    if not manifest_path.exists():
        raise FileNotFoundError(f"Manifest file not found: {manifest_path}")
    manifest = _load_json(manifest_path)
    meta = _validate_manifest_structure(manifest, expected_parts=expected_parts)

    staged_manifest_path = staging_dir / MANIFEST_FILE_NAME
    status_path = staging_dir / STATUS_FILE_NAME
    if status_path.exists():
        existing = _load_json(status_path)
        if existing.get("chunkManifestId") != meta["chunkManifestId"]:
            raise ValueError(
                "A different snapshot manifest is already active in staging "
                f"(active={existing.get('chunkManifestId')}, incoming={meta['chunkManifestId']}). "
                "Do not mix parts from different snapshots."
            )
        return existing

    staging_dir.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(manifest_path, staged_manifest_path)

    status = {
        "state": "AWAITING_PART_1",
        "importFinalized": False,
        "source": manifest.get("source"),
        "sourceVersion": meta["sourceVersion"],
        "snapshotId": meta["snapshotId"],
        "chunkManifestId": meta["chunkManifestId"],
        "totalParts": meta["totalParts"],
        "totalCounts": meta["totalCounts"],
        "collectionSlugs": meta["collectionSlugs"],
        "registeredAtUtc": _now_utc_iso(),
        "validatedParts": {},
        "missingParts": list(range(1, meta["totalParts"] + 1)),
    }
    _save_json(status_path, status)
    return status


def stage_part(
    part_path: Path,
    staging_dir: Path = DEFAULT_STAGING_DIR,
    expected_part_number: Optional[int] = None,
    allow_out_of_order: bool = False,
) -> Dict[str, Any]:
    if not part_path.exists():
        raise FileNotFoundError(f"Part file not found: {part_path}")

    status = _load_status(staging_dir)
    manifest = _load_json(staging_dir / MANIFEST_FILE_NAME)
    total_parts = int(manifest["totalParts"])
    manifest_id = str(manifest["chunkManifestId"])
    source_version = str(manifest["sourceVersion"])
    snapshot_id = str(manifest["snapshotId"])
    max_chunk_bytes = int(manifest.get("maxChunkBytes", DEFAULT_MAX_CHUNK_BYTES))

    validated_parts: Dict[str, Any] = dict(status.get("validatedParts", {}))
    parts_by_num = {int(p["partNumber"]): p for p in manifest["parts"]}
    parts_by_name = {str(p["fileName"]): p for p in manifest["parts"]}

    # Peek JSON header to identify part cleanly even if upload wrapper renamed the file.
    actual_size = part_path.stat().st_size
    actual_sha = sha256_file(part_path).lower()
    payload = _load_json(part_path)

    if payload.get("format") != "sunnah_bundle" or payload.get("schemaVersion") != 1:
        raise ValueError(
            f"Invalid part format/schemaVersion in {part_path.name}: expected sunnah_bundle v1."
        )
    if payload.get("source") not in (None, "", "sunnah.com"):
        raise ValueError(
            f"Unexpected source {payload.get('source')!r} in {part_path.name}. Expected 'sunnah.com'."
        )
    if payload.get("chunkManifestId") != manifest_id:
        raise ValueError(
            f"chunkManifestId mismatch in {part_path.name}: "
            f"expected {manifest_id}, got {payload.get('chunkManifestId')}."
        )
    if payload.get("sourceVersion") != source_version:
        raise ValueError(
            f"sourceVersion mismatch in {part_path.name}: "
            f"expected {source_version!r}, got {payload.get('sourceVersion')!r}."
        )
    if payload.get("snapshotId") != snapshot_id:
        raise ValueError(
            f"snapshotId mismatch in {part_path.name}: "
            f"expected {snapshot_id!r}, got {payload.get('snapshotId')!r}."
        )

    part_num = int(payload.get("chunkPart", -1))
    part_total = int(payload.get("chunkTotalParts", -1))
    if part_total != total_parts or part_num not in parts_by_num:
        raise ValueError(
            f"Invalid chunk numbering in {part_path.name}: chunkPart={part_num}, chunkTotalParts={part_total}, "
            f"manifest totalParts={total_parts}."
        )
    if expected_part_number is not None and part_num != expected_part_number:
        raise ValueError(
            f"Expected Part {expected_part_number}, but file header declares Part {part_num}."
        )

    entry = parts_by_num[part_num]
    expected_name = str(entry["fileName"])
    if part_path.name in parts_by_name and part_path.name != expected_name:
        raise ValueError(
            f"File name '{part_path.name}' conflicts with header chunkPart={part_num} (expected '{expected_name}')."
        )

    if str(part_num) in validated_parts:
        raise ValueError(
            f"Duplicate upload rejected: Part {part_num} ({expected_name}) has already been received and validated."
        )

    next_expected = min(int(n) for n in range(1, total_parts + 1) if str(n) not in validated_parts)
    if not allow_out_of_order and part_num != next_expected:
        raise ValueError(
            f"Out-of-order upload rejected: expected Part {next_expected} next, received Part {part_num}."
        )

    expected_size = int(entry["sizeBytes"])
    if actual_size != expected_size:
        raise ValueError(
            f"File size mismatch for Part {part_num} ({expected_name}): "
            f"expected {expected_size} bytes, got {actual_size} bytes."
        )
    if actual_size > max_chunk_bytes:
        raise ValueError(
            f"Part {part_num} ({expected_name}) exceeds maxChunkBytes ({actual_size} > {max_chunk_bytes})."
        )

    expected_sha = str(entry["sha256"]).lower()
    if actual_sha != expected_sha:
        raise ValueError(
            f"SHA-256 checksum mismatch for Part {part_num} ({expected_name}): "
            f"expected {expected_sha}, got {actual_sha}."
        )

    actual_counts = _compute_bundle_counts(payload.get("collections", []))
    expected_counts = entry.get("counts") or {}
    if actual_counts != expected_counts:
        raise ValueError(
            f"Record count mismatch inside Part {part_num} ({expected_name}): "
            f"actual={actual_counts}, manifest={expected_counts}."
        )

    actual_slugs = [str(c.get("slug", "")) for c in payload.get("collections", [])]
    expected_slugs = [str(s) for s in entry.get("collectionSlugs", [])]
    if actual_slugs != expected_slugs:
        raise ValueError(
            f"collectionSlugs mismatch inside Part {part_num} ({expected_name}): "
            f"actual={actual_slugs}, manifest={expected_slugs}."
        )

    exceptions = _inspect_part_exceptions(payload)
    if exceptions["unidentifiableHadiths"] > 0:
        raise ValueError(
            f"Part {part_num} contains {exceptions['unidentifiableHadiths']} unidentifiable hadith(s) "
            "missing both hadithNumber and URN."
        )

    # Preserve uploaded part byte-for-byte in staging under its canonical manifest filename.
    staged_file = staging_dir / expected_name
    shutil.copyfile(part_path, staged_file)
    staged_sha = sha256_file(staged_file).lower()
    if staged_sha != expected_sha:
        staged_file.unlink(missing_ok=True)
        raise RuntimeError(
            f"Staged copy checksum verification failed for Part {part_num} ({expected_name})."
        )

    validated_parts[str(part_num)] = {
        "partNumber": part_num,
        "fileName": expected_name,
        "uploadedFileName": part_path.name,
        "sizeBytes": actual_size,
        "sha256": actual_sha,
        "checksumVerified": True,
        "counts": actual_counts,
        "collectionSlugs": actual_slugs,
        "exceptions": exceptions,
        "validatedAtUtc": _now_utc_iso(),
    }

    missing = [n for n in range(1, total_parts + 1) if str(n) not in validated_parts]
    status["validatedParts"] = dict(sorted(validated_parts.items(), key=lambda kv: int(kv[0])))
    status["missingParts"] = missing
    status["state"] = "ALL_PARTS_VALIDATED_READY_TO_FINALIZE" if not missing else f"AWAITING_PART_{missing[0]}"
    status["importFinalized"] = False
    _save_json(staging_dir / STATUS_FILE_NAME, status)
    return status


def _audit_reassembled_bundle(reassembled: Dict[str, Any]) -> Dict[str, Any]:
    seen_chapters: Set[Tuple[str, str, str]] = set()
    duplicate_chapters: List[str] = []
    seen_en_urn: Dict[Tuple[str, int], str] = {}
    seen_ar_urn: Dict[Tuple[str, int], str] = {}
    duplicate_urns: List[str] = []
    shared_hadith_numbers_distinct_urn = 0
    chapterless_books: List[Dict[str, Any]] = []
    empty_number_with_urn = 0
    sentinel_zero_refs = 0

    for col in reassembled.get("collections", []):
        slug = str(col.get("slug", ""))
        for book in col.get("books", []):
            book_num = str(book.get("bookNumber", ""))
            chapters = book.get("chapters", [])
            hadiths = book.get("hadiths", [])
            if not chapters and hadiths:
                chapterless_books.append(
                    {"collection": slug, "bookNumber": book_num, "hadithCount": len(hadiths)}
                )
            for ch in chapters:
                src_ch_id = str(ch.get("sourceChapterId", "")).strip()
                key = (slug, book_num, src_ch_id)
                if key in seen_chapters:
                    duplicate_chapters.append(f"{slug}:{book_num}:{src_ch_id}")
                seen_chapters.add(key)

            num_counts: Dict[str, int] = {}
            for h in hadiths:
                h_num = str(h.get("hadithNumber", "")).strip()
                en_urn = h.get("englishUrn")
                ar_urn = h.get("arabicUrn")
                if not h_num and (en_urn is not None or ar_urn is not None):
                    empty_number_with_urn += 1
                if h_num:
                    num_counts[h_num] = num_counts.get(h_num, 0) + 1
                src_ch = str(h.get("sourceChapterId") or "").strip()
                if src_ch in ("0", "0.0", "0.00"):
                    sentinel_zero_refs += 1
                if en_urn is not None:
                    ek = (slug, int(en_urn))
                    if ek in seen_en_urn:
                        duplicate_urns.append(f"{slug}:en_urn={en_urn}")
                    else:
                        seen_en_urn[ek] = f"{book_num}:{h_num}"
                if ar_urn is not None:
                    ak = (slug, int(ar_urn))
                    if ak in seen_ar_urn:
                        duplicate_urns.append(f"{slug}:ar_urn={ar_urn}")
                    else:
                        seen_ar_urn[ak] = f"{book_num}:{h_num}"
            shared_hadith_numbers_distinct_urn += sum(1 for c in num_counts.values() if c > 1)

    if duplicate_chapters:
        raise ValueError(
            f"Cross-part duplicate chapter IDs detected ({len(duplicate_chapters)}): "
            f"{duplicate_chapters[:10]}"
        )
    if duplicate_urns:
        raise ValueError(
            f"Cross-part duplicate URNs detected ({len(duplicate_urns)}): "
            f"{duplicate_urns[:10]}"
        )

    return {
        "chapterlessBooksPreserved": len(chapterless_books),
        "chapterlessBookDetails": chapterless_books,
        "emptyHadithNumberWithUrnPreserved": empty_number_with_urn,
        "sentinelChapterZeroRefsPreserved": sentinel_zero_refs,
        "sharedDisplayHadithNumbersWithDistinctUrn": shared_hadith_numbers_distinct_urn,
        "duplicateChapters": 0,
        "duplicateUrns": 0,
    }


def verify_and_finalize(
    staging_dir: Path = DEFAULT_STAGING_DIR,
    write_bundle: bool = False,
    dist_dir: Path = DEFAULT_DIST_DIR,
) -> Dict[str, Any]:
    status = _load_status(staging_dir)
    manifest_path = staging_dir / MANIFEST_FILE_NAME
    manifest = _load_json(manifest_path)
    total_parts = int(manifest["totalParts"])
    validated_parts = status.get("validatedParts", {})
    missing = [n for n in range(1, total_parts + 1) if str(n) not in validated_parts]
    if missing:
        raise ValueError(
            f"Cannot finalize incomplete import. Missing validated parts: {missing}."
        )

    verified_manifest, reassembled = verify_and_reassemble_chunks(manifest_path)
    integrity_audit = _audit_reassembled_bundle(reassembled)

    output_bundle_path: Optional[str] = None
    output_bundle_sha256: Optional[str] = None
    if write_bundle:
        dist_dir.mkdir(parents=True, exist_ok=True)
        out_path = dist_dir / f"sunnah_bundle_{verified_manifest['sourceVersion']}.json"
        out_path.write_text(json.dumps(reassembled, ensure_ascii=False), encoding="utf-8")
        output_bundle_path = str(out_path)
        output_bundle_sha256 = sha256_file(out_path)
        status["state"] = "FINALIZED_BUNDLE_VERIFIED"
        status["importFinalized"] = True
        status["finalizedAtUtc"] = _now_utc_iso()
        status["finalBundlePath"] = output_bundle_path
        status["finalBundleSha256"] = output_bundle_sha256
    else:
        status["state"] = "ALL_PARTS_VERIFIED_READY"

    status["integrityAudit"] = integrity_audit
    _save_json(staging_dir / STATUS_FILE_NAME, status)
    return {
        "status": status["state"],
        "sourceVersion": verified_manifest["sourceVersion"],
        "snapshotId": verified_manifest["snapshotId"],
        "chunkManifestId": verified_manifest["chunkManifestId"],
        "totalParts": total_parts,
        "totalCounts": reassembled["counts"],
        "integrityAudit": integrity_audit,
        "outputBundlePath": output_bundle_path,
        "outputBundleSha256": output_bundle_sha256,
    }


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(
        description="Staged one-part-at-a-time validator for chunked Sunnah.com JSON bundles."
    )
    parser.add_argument("--staging-dir", type=Path, default=DEFAULT_STAGING_DIR)
    sub = parser.add_subparsers(dest="command", required=True)

    p_reg = sub.add_parser("register-manifest", help="Validate and register chunks_manifest.json.")
    p_reg.add_argument("manifest_path", type=Path)
    p_reg.add_argument("--expected-parts", type=int, default=DEFAULT_EXPECTED_PARTS)

    p_stage = sub.add_parser("stage-part", help="Validate and stage a single part JSON file.")
    p_stage.add_argument("part_path", type=Path)
    p_stage.add_argument("--expect-part", type=int, default=None)
    p_stage.add_argument("--allow-out-of-order", action="store_true")

    sub.add_parser("status", help="Show staged import progress.")

    p_fin = sub.add_parser(
        "verify-and-finalize",
        help="Verify all parts together and optionally write the reassembled bundle.",
    )
    p_fin.add_argument("--write-bundle", action="store_true")
    p_fin.add_argument("--dist-dir", type=Path, default=DEFAULT_DIST_DIR)

    args = parser.parse_args(argv)
    try:
        if args.command == "register-manifest":
            result = register_manifest(
                args.manifest_path,
                staging_dir=args.staging_dir,
                expected_parts=args.expected_parts,
            )
        elif args.command == "stage-part":
            result = stage_part(
                args.part_path,
                staging_dir=args.staging_dir,
                expected_part_number=args.expect_part,
                allow_out_of_order=args.allow_out_of_order,
            )
        elif args.command == "status":
            result = _load_status(args.staging_dir)
        elif args.command == "verify-and-finalize":
            result = verify_and_finalize(
                staging_dir=args.staging_dir,
                write_bundle=args.write_bundle,
                dist_dir=args.dist_dir,
            )
        else:
            raise ValueError(f"Unknown command: {args.command}")
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return 0
    except (ValueError, FileNotFoundError, RuntimeError, json.JSONDecodeError) as exc:
        print(str(exc), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
