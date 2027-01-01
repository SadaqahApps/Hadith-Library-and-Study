"""Safe, lossless chunker and verifier for validated Sunnah.com app bundles.

Splits a validated `sunnah_bundle` v1 payload at intact JSON record boundaries
(`collections -> books -> chapters / hadiths`) so every emitted JSON file stays
strictly below the configured byte limit (default 24,000,000 bytes, < 25 MB).

Never modifies the original bundle or raw snapshot, never splits JSON strings
or records, never fabricates missing data, and binds every part to the same
snapshot via `chunkManifestId` and SHA-256 checksums in `chunks_manifest.json`.
"""

from __future__ import annotations

import argparse
import copy
import datetime as dt
import hashlib
import json
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional, Set, Tuple

try:
    from .build_app_bundle import build_bundle_payload
    from .validate_export import sha256_file
except ImportError:
    from build_app_bundle import build_bundle_payload  # type: ignore
    from validate_export import sha256_file  # type: ignore

DEFAULT_MAX_CHUNK_BYTES = 24_000_000  # Strictly < 25 MB (decimal) and < 25 MiB (binary).
HARD_HEADER_RESERVE_BYTES = 16_384


def _compact_json_bytes(obj: Any) -> bytes:
    return json.dumps(obj, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


def _sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _compute_bundle_counts(collections_list: List[Dict[str, Any]]) -> Dict[str, int]:
    col_slugs: Set[str] = set()
    book_keys: Set[Tuple[str, str]] = set()
    chapters = 0
    hadiths = 0
    grades = 0
    for col in collections_list:
        slug = str(col.get("slug", ""))
        col_slugs.add(slug)
        for book in col.get("books", []):
            book_keys.add((slug, str(book.get("bookNumber", ""))))
            chapters += len(book.get("chapters", []))
            b_hadiths = book.get("hadiths", [])
            hadiths += len(b_hadiths)
            for h in b_hadiths:
                grades += len(h.get("grades", []))
    return {
        "collections": len(col_slugs),
        "books": len(book_keys),
        "chapters": chapters,
        "hadiths": hadiths,
        "grades": grades,
    }


def _collection_shell(col: Dict[str, Any]) -> Dict[str, Any]:
    return {k: copy.deepcopy(v) for k, v in col.items() if k != "books"}


def _book_shell(book: Dict[str, Any]) -> Dict[str, Any]:
    return {k: copy.deepcopy(v) for k, v in book.items() if k not in ("chapters", "hadiths")}


def _split_records_into_chunks(
    bundle: Dict[str, Any],
    max_chunk_bytes: int,
) -> List[List[Dict[str, Any]]]:
    """Packs intact collection/book/chapter/hadith records into size-bounded chunks."""
    if max_chunk_bytes <= HARD_HEADER_RESERVE_BYTES + 1024:
        raise ValueError(f"max_chunk_bytes ({max_chunk_bytes}) is too small for valid JSON chunk headers.")

    payload_budget = max_chunk_bytes - HARD_HEADER_RESERVE_BYTES
    chunks: List[List[Dict[str, Any]]] = []

    current_cols: List[Dict[str, Any]] = []
    current_col_idx: Optional[int] = None
    current_book_idx: Optional[int] = None
    # Track compact JSON byte size incrementally (with small separator overhead).
    current_bytes = 2  # "[]"

    def flush_chunk() -> None:
        nonlocal current_cols, current_col_idx, current_book_idx, current_bytes
        if current_cols:
            chunks.append(current_cols)
        current_cols = []
        current_col_idx = None
        current_book_idx = None
        current_bytes = 2

    def ensure_col(col_meta: Dict[str, Any], slug: str) -> Dict[str, Any]:
        nonlocal current_col_idx, current_book_idx, current_bytes
        if current_col_idx is not None and current_cols[current_col_idx]["slug"] == slug:
            return current_cols[current_col_idx]
        col_entry = _collection_shell(col_meta)
        col_entry["books"] = []
        current_bytes += len(_compact_json_bytes(col_entry)) + 2
        current_cols.append(col_entry)
        current_col_idx = len(current_cols) - 1
        current_book_idx = None
        return col_entry

    def ensure_book(col_meta: Dict[str, Any], slug: str, book_meta: Dict[str, Any], book_num: str) -> Dict[str, Any]:
        nonlocal current_book_idx, current_bytes
        col_entry = ensure_col(col_meta, slug)
        if (
            current_book_idx is not None
            and current_book_idx < len(col_entry["books"])
            and col_entry["books"][current_book_idx]["bookNumber"] == book_num
        ):
            return col_entry["books"][current_book_idx]
        book_entry = _book_shell(book_meta)
        book_entry["chapters"] = []
        book_entry["hadiths"] = []
        current_bytes += len(_compact_json_bytes(book_entry)) + 2
        col_entry["books"].append(book_entry)
        current_book_idx = len(col_entry["books"]) - 1
        return book_entry

    for col in bundle.get("collections", []):
        slug = str(col.get("slug", ""))
        col_meta = _collection_shell(col)
        col_bytes = len(_compact_json_bytes(col)) + 2

        # Fast path: entire collection fits in current chunk.
        if current_bytes + col_bytes <= payload_budget:
            current_cols.append(copy.deepcopy(col))
            current_col_idx = len(current_cols) - 1
            current_book_idx = None
            current_bytes += col_bytes
            continue

        # Fast path: entire collection fits in a fresh chunk.
        if col_bytes <= payload_budget:
            if current_cols:
                flush_chunk()
            current_cols.append(copy.deepcopy(col))
            current_col_idx = len(current_cols) - 1
            current_book_idx = None
            current_bytes += col_bytes
            continue

        # Split collection cleanly at book boundaries.
        books = col.get("books", [])
        if not books:
            if current_cols:
                flush_chunk()
            current_cols.append(copy.deepcopy(col))
            current_bytes += col_bytes
            continue

        for book in books:
            book_num = str(book.get("bookNumber", ""))
            book_meta = _book_shell(book)
            book_bytes = len(_compact_json_bytes(book)) + 2
            col_overhead = (
                0
                if (current_col_idx is not None and current_cols[current_col_idx]["slug"] == slug)
                else len(_compact_json_bytes(col_meta)) + 16
            )

            if current_bytes + col_overhead + book_bytes <= payload_budget:
                col_entry = ensure_col(col_meta, slug)
                col_entry["books"].append(copy.deepcopy(book))
                current_book_idx = len(col_entry["books"]) - 1
                current_bytes += book_bytes
                continue

            fresh_col_overhead = len(_compact_json_bytes(col_meta)) + 16
            if fresh_col_overhead + book_bytes <= payload_budget:
                if current_cols:
                    flush_chunk()
                col_entry = ensure_col(col_meta, slug)
                col_entry["books"].append(copy.deepcopy(book))
                current_book_idx = len(col_entry["books"]) - 1
                current_bytes += book_bytes
                continue

            # Split book cleanly at chapter/hadith record boundaries (chapters first).
            chapters = book.get("chapters", [])
            hadiths = book.get("hadiths", [])
            if not chapters and not hadiths:
                if current_cols:
                    flush_chunk()
                col_entry = ensure_col(col_meta, slug)
                col_entry["books"].append(copy.deepcopy(book))
                current_bytes += book_bytes
                continue

            book_overhead = fresh_col_overhead + len(_compact_json_bytes(book_meta)) + 32

            for ch in chapters:
                ch_bytes = len(_compact_json_bytes(ch)) + 2
                if book_overhead + ch_bytes > payload_budget:
                    raise ValueError(
                        f"Single chapter record exceeds max_chunk_bytes ({max_chunk_bytes}) in {slug} book '{book_num}'."
                    )
                extra_shell = (
                    0
                    if (
                        current_col_idx is not None
                        and current_cols[current_col_idx]["slug"] == slug
                        and current_book_idx is not None
                        and current_cols[current_col_idx]["books"][current_book_idx]["bookNumber"] == book_num
                    )
                    else book_overhead
                )
                if current_cols and current_bytes + extra_shell + ch_bytes > payload_budget:
                    flush_chunk()
                book_entry = ensure_book(col_meta, slug, book_meta, book_num)
                book_entry["chapters"].append(copy.deepcopy(ch))
                current_bytes += ch_bytes

            for h in hadiths:
                h_bytes = len(_compact_json_bytes(h)) + 2
                if book_overhead + h_bytes > payload_budget:
                    raise ValueError(
                        f"Single hadith record exceeds max_chunk_bytes ({max_chunk_bytes}) in "
                        f"{slug} book '{book_num}' hadith '{h.get('hadithNumber', '')}'."
                    )
                extra_shell = (
                    0
                    if (
                        current_col_idx is not None
                        and current_cols[current_col_idx]["slug"] == slug
                        and current_book_idx is not None
                        and current_cols[current_col_idx]["books"][current_book_idx]["bookNumber"] == book_num
                    )
                    else book_overhead
                )
                if current_cols and current_bytes + extra_shell + h_bytes > payload_budget:
                    flush_chunk()
                book_entry = ensure_book(col_meta, slug, book_meta, book_num)
                book_entry["hadiths"].append(copy.deepcopy(h))
                current_bytes += h_bytes

    if current_cols:
        flush_chunk()
    return chunks


def create_chunked_export(
    output_dir: Path,
    bundle_path: Optional[Path] = None,
    snapshot_dir: Optional[Path] = None,
    source_version: Optional[str] = None,
    snapshot_id: Optional[str] = None,
    max_chunk_bytes: int = DEFAULT_MAX_CHUNK_BYTES,
) -> Dict[str, Any]:
    """Creates size-bounded chunk JSON files and `chunks_manifest.json` from a bundle or raw snapshot."""
    if bundle_path is None and snapshot_dir is None:
        raise ValueError("Either bundle_path or snapshot_dir must be provided.")

    source_bundle_file: Optional[str] = None
    source_bundle_sha256: Optional[str] = None

    if bundle_path is not None:
        if not bundle_path.exists():
            raise FileNotFoundError(f"Bundle file not found: {bundle_path}")
        source_bundle_file = bundle_path.name
        source_bundle_sha256 = sha256_file(bundle_path)
        bundle = json.loads(bundle_path.read_text(encoding="utf-8"))
        if bundle.get("format") != "sunnah_bundle" or bundle.get("schemaVersion") != 1:
            raise ValueError("Input bundle is not a valid sunnah_bundle v1 payload.")
        resolved_version = source_version or str(bundle.get("sourceVersion", "")).strip()
    else:
        assert snapshot_dir is not None
        if not snapshot_dir.exists():
            raise FileNotFoundError(f"Snapshot directory not found: {snapshot_dir}")
        resolved_version = source_version or snapshot_dir.name.replace("-", ".")
        bundle = build_bundle_payload(snapshot_dir, source_version=resolved_version)

    if not resolved_version:
        raise ValueError("source_version could not be determined.")
    resolved_snapshot_id = snapshot_id or resolved_version.replace(".", "-")

    total_counts = _compute_bundle_counts(bundle.get("collections", []))
    all_slugs = [str(c.get("slug", "")) for c in bundle.get("collections", [])]
    identity_material = json.dumps(
        {
            "source": bundle.get("source", "sunnah.com"),
            "sourceVersion": resolved_version,
            "snapshotId": resolved_snapshot_id,
            "totalCounts": total_counts,
            "collectionSlugs": all_slugs,
            "sourceBundleSha256": source_bundle_sha256,
        },
        sort_keys=True,
        separators=(",", ":"),
    ).encode("utf-8")
    chunk_manifest_id = _sha256_bytes(identity_material)

    chunk_slices = _split_records_into_chunks(bundle, max_chunk_bytes=max_chunk_bytes)
    total_parts = len(chunk_slices)
    if total_parts == 0:
        raise ValueError("Input bundle contained no collections to chunk.")

    output_dir.mkdir(parents=True, exist_ok=True)
    # Remove only previous part files matching this exact prefix if re-generating into same dir.
    part_prefix = f"sunnah_bundle_{resolved_version}.part"
    for existing in output_dir.glob(f"{part_prefix}*.json"):
        existing.unlink()

    parts_meta: List[Dict[str, Any]] = []
    generated_at_utc = bundle.get("generatedAtUtc") or dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat()
    generated_at_ms = bundle.get("generatedAtEpochMs") or int(dt.datetime.now(dt.timezone.utc).timestamp() * 1000)
    attribution = bundle.get("attribution") or "Sunnah.com API v1 (https://sunnah.com)"

    for idx, col_slice in enumerate(chunk_slices, start=1):
        part_counts = _compute_bundle_counts(col_slice)
        part_slugs = [str(c.get("slug", "")) for c in col_slice]
        file_name = f"sunnah_bundle_{resolved_version}.part{idx:03d}of{total_parts:03d}.json"
        part_payload = {
            "format": "sunnah_bundle",
            "schemaVersion": 1,
            "source": bundle.get("source", "sunnah.com"),
            "sourceVersion": resolved_version,
            "snapshotId": resolved_snapshot_id,
            "chunkManifestId": chunk_manifest_id,
            "chunkPart": idx,
            "chunkTotalParts": total_parts,
            "generatedAtUtc": generated_at_utc,
            "generatedAtEpochMs": generated_at_ms,
            "attribution": attribution,
            "counts": part_counts,
            "collections": col_slice,
        }
        raw_bytes = _compact_json_bytes(part_payload)
        if len(raw_bytes) > max_chunk_bytes:
            raise ValueError(
                f"Generated chunk {file_name} is {len(raw_bytes)} bytes, exceeding limit {max_chunk_bytes}."
            )
        part_path = output_dir / file_name
        part_path.write_bytes(raw_bytes)
        parts_meta.append(
            {
                "partNumber": idx,
                "fileName": file_name,
                "sizeBytes": len(raw_bytes),
                "sha256": _sha256_bytes(raw_bytes),
                "counts": part_counts,
                "collectionSlugs": part_slugs,
            }
        )

    manifest: Dict[str, Any] = {
        "format": "sunnah_bundle_chunked_manifest",
        "schemaVersion": 1,
        "source": bundle.get("source", "sunnah.com"),
        "sourceVersion": resolved_version,
        "snapshotId": resolved_snapshot_id,
        "chunkManifestId": chunk_manifest_id,
        "generatedAtUtc": generated_at_utc,
        "attribution": attribution,
        "maxChunkBytes": max_chunk_bytes,
        "sourceBundleFile": source_bundle_file,
        "sourceBundleSha256": source_bundle_sha256,
        "totalParts": total_parts,
        "totalCounts": total_counts,
        "collectionSlugs": all_slugs,
        "parts": parts_meta,
    }
    manifest_path = output_dir / "chunks_manifest.json"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    return manifest


def verify_and_reassemble_chunks(
    manifest_path: Path,
    enforce_max_bytes: Optional[int] = None,
) -> Tuple[Dict[str, Any], Dict[str, Any]]:
    """Verifies manifest, checksums, sizes, completeness, and reassembles logical bundle."""
    if not manifest_path.exists():
        raise FileNotFoundError(f"Chunk manifest not found: {manifest_path}")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    if manifest.get("format") != "sunnah_bundle_chunked_manifest" or manifest.get("schemaVersion") != 1:
        raise ValueError("Invalid chunk manifest format or schemaVersion.")

    total_parts = int(manifest.get("totalParts", 0))
    parts = manifest.get("parts", [])
    if total_parts < 1 or len(parts) != total_parts:
        raise ValueError(f"Manifest part count mismatch: totalParts={total_parts}, entries={len(parts)}.")

    manifest_id = str(manifest.get("chunkManifestId", "")).strip()
    source_version = str(manifest.get("sourceVersion", "")).strip()
    max_bytes = enforce_max_bytes or int(manifest.get("maxChunkBytes", DEFAULT_MAX_CHUNK_BYTES))

    seen_part_numbers: Set[int] = set()
    seen_file_names: Set[str] = set()
    merged_collections: Dict[str, Dict[str, Any]] = {}
    merged_books: Dict[str, Dict[str, Dict[str, Any]]] = {}

    for entry in sorted(parts, key=lambda p: int(p.get("partNumber", -1))):
        p_num = int(entry.get("partNumber", -1))
        file_name = str(entry.get("fileName", ""))
        expected_size = int(entry.get("sizeBytes", -1))
        expected_sha = str(entry.get("sha256", "")).lower()

        if p_num < 1 or p_num > total_parts or p_num in seen_part_numbers:
            raise ValueError(f"Invalid or duplicate partNumber {p_num}.")
        if not file_name or ".." in file_name or "/" in file_name or "\\" in file_name or file_name in seen_file_names:
            raise ValueError(f"Invalid or duplicate fileName '{file_name}'.")
        seen_part_numbers.add(p_num)
        seen_file_names.add(file_name)

        part_path = manifest_path.parent / file_name
        if not part_path.exists():
            raise FileNotFoundError(f"Missing chunk part file: {file_name}")

        actual_size = part_path.stat().st_size
        if actual_size != expected_size:
            raise ValueError(f"Size mismatch for {file_name}: expected={expected_size}, actual={actual_size}.")
        if actual_size > max_bytes:
            raise ValueError(f"Chunk {file_name} exceeds max bytes: {actual_size} > {max_bytes}.")

        actual_sha = sha256_file(part_path).lower()
        if actual_sha != expected_sha:
            raise ValueError(f"SHA-256 mismatch for {file_name}: expected={expected_sha}, actual={actual_sha}.")

        part_data = json.loads(part_path.read_text(encoding="utf-8"))
        if part_data.get("format") != "sunnah_bundle" or part_data.get("schemaVersion") != 1:
            raise ValueError(f"Invalid chunk bundle header in {file_name}.")
        if part_data.get("chunkManifestId") != manifest_id:
            raise ValueError(f"Mismatched chunkManifestId in {file_name}.")
        if part_data.get("sourceVersion") != source_version:
            raise ValueError(f"Mismatched sourceVersion in {file_name}.")
        if int(part_data.get("chunkPart", -1)) != p_num or int(part_data.get("chunkTotalParts", -1)) != total_parts:
            raise ValueError(f"Mismatched chunk numbering metadata in {file_name}.")

        part_counts = _compute_bundle_counts(part_data.get("collections", []))
        if part_counts != entry.get("counts"):
            raise ValueError(f"Part counts mismatch in {file_name}: actual={part_counts}, manifest={entry.get('counts')}.")

        for col in part_data.get("collections", []):
            slug = str(col["slug"])
            if slug not in merged_collections:
                col_copy = _collection_shell(col)
                col_copy["books"] = []
                merged_collections[slug] = col_copy
                merged_books[slug] = {}
            for book in col.get("books", []):
                b_num = str(book["bookNumber"])
                if b_num not in merged_books[slug]:
                    book_copy = _book_shell(book)
                    book_copy["chapters"] = []
                    book_copy["hadiths"] = []
                    merged_books[slug][b_num] = book_copy
                    merged_collections[slug]["books"].append(book_copy)
                target_book = merged_books[slug][b_num]
                target_book["chapters"].extend(copy.deepcopy(book.get("chapters", [])))
                target_book["hadiths"].extend(copy.deepcopy(book.get("hadiths", [])))

    if seen_part_numbers != set(range(1, total_parts + 1)):
        raise ValueError("Missing one or more chunk part numbers.")

    reassembled_collections = list(merged_collections.values())
    actual_total_counts = _compute_bundle_counts(reassembled_collections)
    if actual_total_counts != manifest.get("totalCounts"):
        raise ValueError(
            f"Reassembled total counts mismatch: actual={actual_total_counts}, manifest={manifest.get('totalCounts')}."
        )

    reassembled = {
        "format": "sunnah_bundle",
        "schemaVersion": 1,
        "source": manifest.get("source", "sunnah.com"),
        "sourceVersion": source_version,
        "generatedAtUtc": manifest.get("generatedAtUtc"),
        "attribution": manifest.get("attribution"),
        "counts": actual_total_counts,
        "collections": reassembled_collections,
    }
    return manifest, reassembled


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Create or verify chunked Sunnah.com JSON bundles (< 25 MB each).")
    parser.add_argument("--bundle", type=Path, default=None, help="Existing validated sunnah_bundle JSON file.")
    parser.add_argument("--snapshot-dir", type=Path, default=None, help="Preserved raw snapshot directory (read-only).")
    parser.add_argument("--output-dir", type=Path, default=None, help="Output directory for chunk files and manifest.")
    parser.add_argument("--source-version", type=str, default=None)
    parser.add_argument("--snapshot-id", type=str, default=None)
    parser.add_argument("--max-chunk-bytes", type=int, default=DEFAULT_MAX_CHUNK_BYTES)
    parser.add_argument("--verify-manifest", type=Path, default=None, help="Verify and reassemble an existing chunks_manifest.json.")
    args = parser.parse_args(argv)

    try:
        if args.verify_manifest is not None:
            manifest, _ = verify_and_reassemble_chunks(
                args.verify_manifest,
                enforce_max_bytes=args.max_chunk_bytes,
            )
            print(json.dumps({
                "status": "VERIFIED",
                "sourceVersion": manifest["sourceVersion"],
                "snapshotId": manifest["snapshotId"],
                "totalParts": manifest["totalParts"],
                "maxObservedBytes": max(p["sizeBytes"] for p in manifest["parts"]),
                "totalCounts": manifest["totalCounts"],
            }, ensure_ascii=False, indent=2))
            return 0

        if args.output_dir is None:
            raise ValueError("--output-dir is required when creating chunks.")
        manifest = create_chunked_export(
            output_dir=args.output_dir,
            bundle_path=args.bundle,
            snapshot_dir=args.snapshot_dir,
            source_version=args.source_version,
            snapshot_id=args.snapshot_id,
            max_chunk_bytes=args.max_chunk_bytes,
        )
        print(json.dumps(manifest, ensure_ascii=False, indent=2))
        return 0
    except (ValueError, FileNotFoundError) as exc:
        print(str(exc), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
