"""Automatic scheduled Sunnah.com incremental sync producer.

Reuses the existing SunnahApiClient, recover_collection(), VERIFIED_2027_01_01_CATALOG,
and sign_recovery_manifest.merge_recovery_manifest() without duplicating retrieval,
validation, patch format, or signing code.

For each supported collection independently:
  1. Loads the verified read-only baseline from the 2027.01.01 staged snapshot chunks
     plus any previously published recovery patches (ordered chronologically).
  2. Retrieves live collection data via official Sunnah.com API v1 endpoints only.
  3. Safely skips unavailable/empty/failed collections (never publishing empty patches
     and never halting remaining collections).
  4. Computes an incremental delta identifying genuinely `new` records, legitimate
     `corrected` records, and `unchanged` records while blocking empty/incomplete
     overwrites of valid existing fields.
  5. Validates delta identity, URNs, duplicates, text completeness, and checksums,
     writes a standard `sunnah_bundle` v1 gzipped patch, and merges it into
     `manifest.json` while preserving all previously published patches.
  6. Writes concise `auto_sync_report.json` and `auto_sync_summary.md` reports with
     zero secret exposure.

Never modifies the 2027.01.01 snapshot, staged chunks, or existing published patches.
"""

from __future__ import annotations

import argparse
import collections
import datetime as dt
import gzip
import hashlib
import json
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence, Set, Tuple

try:
    from .recover_collection import (
        DEFAULT_DAILY_CAP,
        DEFAULT_MAX_RPS,
        MAX_PAGE_LIMIT,
        SOURCE_ATTRIBUTION,
        SUPPORTED_COLLECTIONS,
        VERIFIED_2027_01_01_CATALOG,
        recover_collection,
    )
    from .sign_recovery_manifest import merge_recovery_manifest
    from .sunnah_client import DailyQuotaExceededError, SunnahApiClient, SunnahApiError
except ImportError:
    from recover_collection import (  # type: ignore
        DEFAULT_DAILY_CAP,
        DEFAULT_MAX_RPS,
        MAX_PAGE_LIMIT,
        SOURCE_ATTRIBUTION,
        SUPPORTED_COLLECTIONS,
        VERIFIED_2027_01_01_CATALOG,
        recover_collection,
    )
    from sign_recovery_manifest import merge_recovery_manifest  # type: ignore
    from sunnah_client import (  # type: ignore
        DailyQuotaExceededError,
        SunnahApiClient,
        SunnahApiError,
    )

DEFAULT_SNAPSHOT_DIR = Path("public/assets/aistudio")


def _utc_now_iso() -> str:
    return dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat()


def _sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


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


def _norm_text(value: Any) -> str:
    if value is None:
        return ""
    return str(value).strip()


def _write_text_atomic(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(text, encoding="utf-8")
    tmp.replace(path)


def _write_json_atomic(path: Path, payload: Any) -> None:
    _write_text_atomic(path, json.dumps(payload, ensure_ascii=False, indent=2) + "\n")


def _canonical_grades(grades: Optional[Sequence[Dict[str, Any]]]) -> List[Tuple[str, str, str, int]]:
    out: List[Tuple[str, str, str, int]] = []
    for idx, g in enumerate(grades or []):
        sort_raw = _safe_int(g.get("sortOrder"))
        out.append(
            (
                _norm_text(g.get("lang")),
                _norm_text(g.get("gradedBy")),
                _norm_text(g.get("grade")),
                sort_raw if sort_raw is not None and sort_raw >= 0 else idx,
            )
        )
    return out


class CollectionBaseline:
    """In-memory index of known verified records for ONE collection."""

    def __init__(self, slug: str) -> None:
        self.slug = slug
        self.by_en_urn: Dict[int, Dict[str, Any]] = {}
        self.by_ar_urn: Dict[int, Dict[str, Any]] = {}
        self.by_nat_key: Dict[Tuple[str, str], Dict[str, Any]] = {}
        self.total_records: int = 0

    def register_collection_payload(self, col_payload: Dict[str, Any]) -> None:
        for book in col_payload.get("books", []) or []:
            book_num = _norm_text(book.get("bookNumber"))
            for hadith in book.get("hadiths", []) or []:
                en_urn = _safe_int(hadith.get("englishUrn"))
                ar_urn = _safe_int(hadith.get("arabicUrn"))
                h_num = _norm_text(hadith.get("hadithNumber"))
                record = {
                    "bookNumber": book_num,
                    "hadithNumber": h_num,
                    "sourceChapterId": _norm_text(hadith.get("sourceChapterId")) or None,
                    "englishUrn": en_urn,
                    "arabicUrn": ar_urn,
                    "rawArabicBody": hadith.get("rawArabicBody"),
                    "rawEnglishBody": hadith.get("rawEnglishBody"),
                    "grades": _canonical_grades(hadith.get("grades")),
                }
                if en_urn is not None:
                    self.by_en_urn[en_urn] = record
                if ar_urn is not None:
                    self.by_ar_urn[ar_urn] = record
                if book_num and h_num:
                    self.by_nat_key[(book_num, h_num)] = record
                self.total_records += 1

    def find_match(self, hadith: Dict[str, Any], book_num: str) -> Tuple[Optional[Dict[str, Any]], bool]:
        """Matches incoming hadith using the same URN-first rules as SunnahRefreshImporter.

        Returns `(matched_record, urn_conflict_detected)`.
        """
        en_urn = _safe_int(hadith.get("englishUrn"))
        ar_urn = _safe_int(hadith.get("arabicUrn"))
        h_num = _norm_text(hadith.get("hadithNumber"))
        has_incoming_urn = en_urn is not None or ar_urn is not None

        if has_incoming_urn:
            match = (
                self.by_en_urn.get(en_urn)
                if en_urn is not None and en_urn in self.by_en_urn
                else (self.by_ar_urn.get(ar_urn) if ar_urn is not None else None)
            )
            if match is not None:
                en_conflict = (
                    en_urn is not None
                    and match["englishUrn"] is not None
                    and en_urn != match["englishUrn"]
                )
                ar_conflict = (
                    ar_urn is not None
                    and match["arabicUrn"] is not None
                    and ar_urn != match["arabicUrn"]
                )
                if en_conflict or ar_conflict:
                    return None, True
                return match, False

        if book_num and h_num and (book_num, h_num) in self.by_nat_key:
            nat_match = self.by_nat_key[(book_num, h_num)]
            nat_has_urn = nat_match["englishUrn"] is not None or nat_match["arabicUrn"] is not None
            if not has_incoming_urn or not nat_has_urn:
                return nat_match, False
            # Both have distinct URNs -> keep separate as a distinct narration.
            return None, False

        return None, False


def _read_bundle_bytes(path: Path) -> Dict[str, Any]:
    raw = path.read_bytes()
    if raw[:2] == b"\x1f\x8b":
        raw = gzip.decompress(raw)
    return json.loads(raw.decode("utf-8"))


def load_baselines(
    snapshot_dir: Path,
    existing_patches_dir: Optional[Path],
    target_collections: Sequence[str],
) -> Tuple[Dict[str, CollectionBaseline], Set[str], List[str]]:
    """Loads verified baseline records (read-only) from the 2027.01.01 snapshot chunks
    and overlays previously published patches from `sunnah-recovery-latest`.

    Returns `(baselines_by_slug, collections_with_incomplete_overlay, warnings)`.
    """
    targets = set(target_collections)
    baselines: Dict[str, CollectionBaseline] = {slug: CollectionBaseline(slug) for slug in targets}
    incomplete_collections: Set[str] = set()
    warnings: List[str] = []

    if snapshot_dir.exists():
        for part_path in sorted(snapshot_dir.glob("sunnah_bundle_*.part*.json")):
            try:
                payload = json.loads(part_path.read_text(encoding="utf-8"))
            except Exception as exc:
                warnings.append(f"Failed reading snapshot part {part_path.name}: {exc}")
                continue
            for col in payload.get("collections", []) or []:
                slug = _norm_text(col.get("slug"))
                if slug in baselines:
                    baselines[slug].register_collection_payload(col)
    else:
        warnings.append(f"Snapshot directory not found: {snapshot_dir}")

    if existing_patches_dir and existing_patches_dir.exists():
        manifest_path = existing_patches_dir / "manifest.json"
        if manifest_path.exists():
            try:
                manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
            except Exception as exc:
                warnings.append(f"Failed reading existing recovery manifest: {exc}")
                incomplete_collections.update(targets)
                return baselines, incomplete_collections, warnings

            patches = sorted(
                manifest.get("patches", []) or [],
                key=lambda p: (_norm_text(p.get("generatedAtUtc")), _norm_text(p.get("patchId"))),
            )
            for entry in patches:
                slug = _norm_text(entry.get("targetCollection"))
                if slug not in baselines:
                    continue
                bundle_file = _norm_text(entry.get("bundleFile"))
                patch_path = existing_patches_dir / bundle_file
                if not bundle_file or ".." in bundle_file or not patch_path.exists():
                    warnings.append(
                        f"Missing previously published patch file '{bundle_file}' for '{slug}'; "
                        "skipping collection to prevent duplicate republishing."
                    )
                    incomplete_collections.add(slug)
                    continue
                try:
                    patch_payload = _read_bundle_bytes(patch_path)
                    for col in patch_payload.get("collections", []) or []:
                        if _norm_text(col.get("slug")) == slug:
                            baselines[slug].register_collection_payload(col)
                except Exception as exc:
                    warnings.append(
                        f"Failed reading existing patch '{bundle_file}' for '{slug}': {exc}"
                    )
                    incomplete_collections.add(slug)

    return baselines, incomplete_collections, warnings


def compute_incremental_delta(
    live_col_payload: Dict[str, Any],
    baseline: CollectionBaseline,
) -> Dict[str, Any]:
    """Compares live validated collection payload against baseline records.

    Returns dict with `deltaBooks`, `newCount`, `correctedCount`, `unchangedCount`,
    `blockedOverwrites`, and `urnConflicts`.
    """
    delta_books: List[Dict[str, Any]] = []
    new_count = 0
    corrected_count = 0
    unchanged_count = 0
    blocked_overwrites: List[str] = []
    urn_conflicts: List[str] = []
    slug = _norm_text(live_col_payload.get("slug"))

    for book in live_col_payload.get("books", []) or []:
        book_num = _norm_text(book.get("bookNumber"))
        book_delta_hadiths: List[Dict[str, Any]] = []

        for hadith in book.get("hadiths", []) or []:
            en_urn = _safe_int(hadith.get("englishUrn"))
            ar_urn = _safe_int(hadith.get("arabicUrn"))
            h_num = _norm_text(hadith.get("hadithNumber"))
            ar_body = _norm_text(hadith.get("rawArabicBody"))
            en_body = _norm_text(hadith.get("rawEnglishBody"))

            if not ar_body and not en_body:
                blocked_overwrites.append(
                    f"{slug}:{book_num}:{h_num or en_urn or ar_urn}: skipped record with both bodies empty."
                )
                continue

            match, urn_conflict = baseline.find_match(hadith, book_num)
            if urn_conflict:
                urn_conflicts.append(
                    f"{slug}:{book_num}:{h_num}: partial URN conflict (en={en_urn}, ar={ar_urn}); skipped."
                )
                continue

            if match is None:
                book_delta_hadiths.append(hadith)
                new_count += 1
                continue

            # Guard against replacing valid existing fields with empty/null values.
            existing_ar = _norm_text(match.get("rawArabicBody"))
            existing_en = _norm_text(match.get("rawEnglishBody"))
            existing_ch = _norm_text(match.get("sourceChapterId"))
            incoming_ch = _norm_text(hadith.get("sourceChapterId"))
            existing_grades = match.get("grades") or []
            incoming_grades = _canonical_grades(hadith.get("grades"))

            unsafe_wipe_reasons: List[str] = []
            if existing_ar and not ar_body:
                unsafe_wipe_reasons.append("empty Arabic body")
            if existing_en and not en_body:
                unsafe_wipe_reasons.append("empty English body")
            if match.get("englishUrn") is not None and en_urn is None:
                unsafe_wipe_reasons.append("missing englishUrn")
            if match.get("arabicUrn") is not None and ar_urn is None:
                unsafe_wipe_reasons.append("missing arabicUrn")
            if existing_ch and not incoming_ch:
                unsafe_wipe_reasons.append("missing sourceChapterId")

            bodies_changed = (ar_body != existing_ar) or (en_body != existing_en)
            if existing_grades and not incoming_grades:
                unsafe_wipe_reasons.append("dropped grades")

            if unsafe_wipe_reasons:
                blocked_overwrites.append(
                    f"{slug}:{book_num}:{h_num or en_urn or ar_urn}: blocked overwrite ({', '.join(unsafe_wipe_reasons)})."
                )
                continue

            metadata_changed = (
                book_num != match.get("bookNumber")
                or h_num != match.get("hadithNumber")
                or incoming_ch != existing_ch
                or en_urn != match.get("englishUrn")
                or ar_urn != match.get("arabicUrn")
                or incoming_grades != existing_grades
            )
            if bodies_changed or metadata_changed:
                book_delta_hadiths.append(hadith)
                corrected_count += 1
            else:
                unchanged_count += 1

        if book_delta_hadiths:
            delta_book = dict(book)
            delta_book["hadiths"] = book_delta_hadiths
            delta_books.append(delta_book)

    return {
        "deltaBooks": delta_books,
        "newCount": new_count,
        "correctedCount": corrected_count,
        "unchangedCount": unchanged_count,
        "blockedOverwrites": blocked_overwrites,
        "urnConflicts": urn_conflicts,
    }


def _validate_delta_bundle(slug: str, delta_books: List[Dict[str, Any]]) -> Tuple[Dict[str, int], List[str]]:
    en_urns: collections.Counter[int] = collections.Counter()
    ar_urns: collections.Counter[int] = collections.Counter()
    exact_keys: collections.Counter[Tuple[str, str, Optional[int], Optional[int]]] = collections.Counter()
    errors: List[str] = []
    chapters = 0
    hadiths = 0
    grades = 0

    for book in delta_books:
        bn = _norm_text(book.get("bookNumber"))
        chapters += len(book.get("chapters", []) or [])
        for h in book.get("hadiths", []) or []:
            hadiths += 1
            hnum = _norm_text(h.get("hadithNumber"))
            en_urn = _safe_int(h.get("englishUrn"))
            ar_urn = _safe_int(h.get("arabicUrn"))
            ar_body = _norm_text(h.get("rawArabicBody"))
            en_body = _norm_text(h.get("rawEnglishBody"))
            grades += len(h.get("grades", []) or [])

            if not hnum and en_urn is None and ar_urn is None:
                errors.append(f"{slug}:{bn}: delta hadith missing both hadithNumber and URNs.")
            if not ar_body and not en_body:
                errors.append(f"{slug}:{bn}:{hnum}: delta hadith missing both Arabic and English body.")
            if en_urn is not None:
                en_urns[en_urn] += 1
            if ar_urn is not None:
                ar_urns[ar_urn] += 1
            exact_keys[(bn, hnum, en_urn, ar_urn)] += 1

    dup_en = [k for k, v in en_urns.items() if v > 1]
    dup_ar = [k for k, v in ar_urns.items() if v > 1]
    dup_exact = [k for k, v in exact_keys.items() if v > 1]
    if dup_en:
        errors.append(f"{slug}: duplicate englishUrn values in delta patch: {len(dup_en)}.")
    if dup_ar:
        errors.append(f"{slug}: duplicate arabicUrn values in delta patch: {len(dup_ar)}.")
    if dup_exact:
        errors.append(f"{slug}: duplicate exact records in delta patch: {len(dup_exact)}.")

    counts = {
        "collections": 1,
        "books": len(delta_books),
        "chapters": chapters,
        "hadiths": hadiths,
        "grades": grades,
    }
    return counts, errors


def run_auto_sync(
    client: SunnahApiClient,
    snapshot_dir: Path,
    work_dir: Path,
    staged_release_dir: Path,
    existing_patches_dir: Optional[Path] = None,
    collections: Sequence[str] = SUPPORTED_COLLECTIONS,
    run_version: Optional[str] = None,
    page_limit: int = MAX_PAGE_LIMIT,
) -> Dict[str, Any]:
    """Runs incremental sync across all selected collections independently."""
    started_at = _utc_now_iso()
    version_base = run_version or (dt.datetime.now(dt.timezone.utc).strftime("%Y.%m.%d") + "-auto")
    generated_ms = int(dt.datetime.now(dt.timezone.utc).timestamp() * 1000)

    selected = [s.strip() for s in collections if s.strip()]
    for s in selected:
        if s not in VERIFIED_2027_01_01_CATALOG:
            raise ValueError(f"Unsupported collection slug '{s}'.")

    baselines, incomplete_overlays, baseline_warnings = load_baselines(
        snapshot_dir=snapshot_dir,
        existing_patches_dir=existing_patches_dir,
        target_collections=selected,
    )

    staged_release_dir.mkdir(parents=True, exist_ok=True)
    current_manifest_path: Optional[Path] = None
    existing_manifest_src = (
        existing_patches_dir / "manifest.json"
        if existing_patches_dir and (existing_patches_dir / "manifest.json").exists()
        else None
    )
    if existing_manifest_src is not None:
        current_manifest_path = existing_manifest_src

    results: List[Dict[str, Any]] = []
    published_patch_ids: List[str] = []
    published_patch_files: List[str] = []
    total_new = 0
    total_corrected = 0
    total_published_hadiths = 0
    quota_exhausted = False

    for slug in selected:
        if slug in incomplete_overlays:
            results.append(
                {
                    "collection": slug,
                    "status": "baseline_incomplete",
                    "newRecords": 0,
                    "correctedRecords": 0,
                    "unchangedRecords": 0,
                    "publishedRecords": 0,
                    "patchId": None,
                    "detail": "Previously published patch file missing/unreadable; skipped to avoid duplicates.",
                }
            )
            continue

        if quota_exhausted:
            results.append(
                {
                    "collection": slug,
                    "status": "quota_deferred",
                    "newRecords": 0,
                    "correctedRecords": 0,
                    "unchangedRecords": 0,
                    "publishedRecords": 0,
                    "patchId": None,
                    "detail": "Daily API request cap reached earlier in this run; deferred to next scheduled run.",
                }
            )
            continue

        try:
            rec_report = recover_collection(
                client=client,
                collection_slug=slug,
                source_version=version_base,
                output_dir=work_dir / "runs",
                page_limit=page_limit,
                patch_mode="update",
            )
        except DailyQuotaExceededError as err:
            quota_exhausted = True
            results.append(
                {
                    "collection": slug,
                    "status": "quota_deferred",
                    "newRecords": 0,
                    "correctedRecords": 0,
                    "unchangedRecords": 0,
                    "publishedRecords": 0,
                    "patchId": None,
                    "detail": str(err),
                }
            )
            continue
        except SunnahApiError as err:
            results.append(
                {
                    "collection": slug,
                    "status": "api_error",
                    "newRecords": 0,
                    "correctedRecords": 0,
                    "unchangedRecords": 0,
                    "publishedRecords": 0,
                    "patchId": None,
                    "detail": str(err),
                }
            )
            continue
        except Exception as err:
            results.append(
                {
                    "collection": slug,
                    "status": "api_error",
                    "newRecords": 0,
                    "correctedRecords": 0,
                    "unchangedRecords": 0,
                    "publishedRecords": 0,
                    "patchId": None,
                    "detail": f"Unexpected error: {err}",
                }
            )
            continue

        rec_status = rec_report.get("status")
        live_count = int(rec_report.get("counts", {}).get("hadiths", 0))
        if rec_status == "UNAVAILABLE_AT_SOURCE" or (rec_status in ("PASS", "PARTIAL") and live_count == 0):
            results.append(
                {
                    "collection": slug,
                    "status": "unavailable_at_source",
                    "newRecords": 0,
                    "correctedRecords": 0,
                    "unchangedRecords": 0,
                    "publishedRecords": 0,
                    "patchId": None,
                    "advertisedAvailable": rec_report.get("expectedAvailableHadith"),
                    "bookHadithsHttp200Count": rec_report.get("bookHadithsHttp200Count"),
                    "bookHadithsEmptyCount": rec_report.get("bookHadithsEmptyCount"),
                    "detail": "No retrievable hadiths available from official API endpoints; will retry next run.",
                }
            )
            continue

        if rec_status not in ("PASS", "PARTIAL"):
            results.append(
                {
                    "collection": slug,
                    "status": "validation_failed",
                    "newRecords": 0,
                    "correctedRecords": 0,
                    "unchangedRecords": 0,
                    "publishedRecords": 0,
                    "patchId": None,
                    "detail": "; ".join(rec_report.get("errors", [])) or f"Recovery status={rec_status}",
                }
            )
            continue

        bundle_json_path = Path(rec_report["artifacts"]["bundleJson"])
        live_bundle = json.loads(bundle_json_path.read_text(encoding="utf-8"))
        live_col = live_bundle["collections"][0]
        delta = compute_incremental_delta(live_col, baselines[slug])
        new_count = delta["newCount"]
        corrected_count = delta["correctedCount"]
        unchanged_count = delta["unchangedCount"]
        total_new += new_count
        total_corrected += corrected_count

        if new_count == 0 and corrected_count == 0:
            results.append(
                {
                    "collection": slug,
                    "status": "no_changes",
                    "newRecords": 0,
                    "correctedRecords": 0,
                    "unchangedRecords": unchanged_count,
                    "publishedRecords": 0,
                    "patchId": None,
                    "blockedOverwrites": delta["blockedOverwrites"],
                    "urnConflicts": delta["urnConflicts"],
                    "advertisedAvailable": rec_report.get("expectedAvailableHadith"),
                    "retrievedHadiths": live_count,
                    "detail": "All retrieved records match verified baseline.",
                }
            )
            continue

        delta_counts, delta_errors = _validate_delta_bundle(slug, delta["deltaBooks"])
        if delta_errors:
            results.append(
                {
                    "collection": slug,
                    "status": "validation_failed",
                    "newRecords": new_count,
                    "correctedRecords": corrected_count,
                    "unchangedRecords": unchanged_count,
                    "publishedRecords": 0,
                    "patchId": None,
                    "blockedOverwrites": delta["blockedOverwrites"],
                    "urnConflicts": delta["urnConflicts"],
                    "detail": "; ".join(delta_errors),
                }
            )
            continue

        if baselines[slug].total_records == 0:
            patch_mode = "recovery"
        elif new_count > 0 and corrected_count == 0:
            patch_mode = "update"
        elif corrected_count > 0 and new_count == 0:
            patch_mode = "correction"
        else:
            patch_mode = "update"

        patch_id = f"{slug}-{version_base}"
        patch_bundle_name = f"sunnah_patch_{slug}_{version_base}.json"
        gz_name = f"{patch_bundle_name}.gzbin"

        delta_col_payload = dict(live_col)
        delta_col_payload["sourceVersion"] = version_base
        delta_col_payload["lastSyncedAtEpochMs"] = generated_ms
        delta_col_payload["books"] = delta["deltaBooks"]

        delta_bundle_payload = {
            "format": "sunnah_bundle",
            "schemaVersion": 1,
            "source": "sunnah.com",
            "sourceVersion": version_base,
            "generatedAtUtc": started_at,
            "generatedAtEpochMs": generated_ms,
            "attribution": (
                f"Automated incremental {patch_mode} patch for '{slug}' acquired from {SOURCE_ATTRIBUTION}. "
                "Original Arabic and English text, URNs, and metadata preserved verbatim."
            ),
            "counts": delta_counts,
            "collections": [delta_col_payload],
        }

        delta_bytes = (
            json.dumps(delta_bundle_payload, ensure_ascii=False, indent=2) + "\n"
        ).encode("utf-8")
        gz_bytes = gzip.compress(delta_bytes, compresslevel=9)
        gz_path = staged_release_dir / gz_name
        gz_path.write_bytes(gz_bytes)

        patch_manifest_path = work_dir / "manifests" / f"{patch_id}.json"
        patch_manifest = {
            "schemaVersion": 1,
            "source": "sunnah.com",
            "patchId": patch_id,
            "patchMode": patch_mode,
            "targetCollection": slug,
            "sourceVersion": version_base,
            "generatedAtUtc": started_at,
            "bundleFile": gz_name,
            "bundleSha256": _sha256_bytes(gz_bytes),
            "bundleSizeBytes": len(gz_bytes),
            "counts": delta_counts,
            "expectedAvailableHadith": rec_report.get("expectedAvailableHadith"),
            "reconciliationStatus": rec_status,
            "attribution": SOURCE_ATTRIBUTION,
        }
        _write_json_atomic(patch_manifest_path, patch_manifest)

        out_manifest_path = staged_release_dir / "manifest.json"
        merge_recovery_manifest(
            existing_manifest_path=current_manifest_path,
            patch_manifest_path=patch_manifest_path,
            patch_file_path=gz_path,
            output_manifest_path=out_manifest_path,
        )
        current_manifest_path = out_manifest_path

        published_patch_ids.append(patch_id)
        published_patch_files.append(gz_name)
        total_published_hadiths += delta_counts["hadiths"]
        results.append(
            {
                "collection": slug,
                "status": "patch_staged",
                "patchMode": patch_mode,
                "newRecords": new_count,
                "correctedRecords": corrected_count,
                "unchangedRecords": unchanged_count,
                "publishedRecords": delta_counts["hadiths"],
                "patchId": patch_id,
                "bundleFile": gz_name,
                "bundleSha256": patch_manifest["bundleSha256"],
                "blockedOverwrites": delta["blockedOverwrites"],
                "urnConflicts": delta["urnConflicts"],
                "detail": f"Validated {patch_mode} patch staged with {delta_counts['hadiths']} record(s).",
            }
        )

    final_manifest_patch_count = 0
    if current_manifest_path and current_manifest_path.exists():
        final_manifest_patch_count = len(
            json.loads(current_manifest_path.read_text(encoding="utf-8")).get("patches", [])
        )

    return {
        "schemaVersion": 1,
        "syncType": "automated_incremental_sync",
        "generatedAtUtc": started_at,
        "runVersion": version_base,
        "collectionsChecked": len(selected),
        "hasNewPatches": len(published_patch_ids) > 0,
        "totals": {
            "newRecordsFound": total_new,
            "correctedRecordsFound": total_corrected,
            "publishedRecords": total_published_hadiths,
            "patchesStaged": len(published_patch_ids),
            "totalManifestPatches": final_manifest_patch_count,
            "noChanges": sum(1 for r in results if r["status"] == "no_changes"),
            "unavailableAtSource": sum(1 for r in results if r["status"] == "unavailable_at_source"),
            "apiErrors": sum(1 for r in results if r["status"] == "api_error"),
            "validationFailures": sum(1 for r in results if r["status"] == "validation_failed"),
            "quotaDeferred": sum(1 for r in results if r["status"] == "quota_deferred"),
            "baselineIncomplete": sum(1 for r in results if r["status"] == "baseline_incomplete"),
        },
        "publishedPatchIds": published_patch_ids,
        "publishedPatchFiles": published_patch_files,
        "baselineWarnings": baseline_warnings,
        "quotaExhausted": quota_exhausted,
        "requestsUsedSession": client.total_requests_session,
        "collections": results,
    }


def render_markdown_summary(report: Dict[str, Any]) -> str:
    t = report["totals"]
    lines = [
        "# Sunnah.com Automatic Incremental Sync Report",
        "",
        f"- Run version: `{report.get('runVersion')}`",
        f"- Generated (UTC): `{report.get('generatedAtUtc')}`",
        f"- Collections checked: `{report.get('collectionsChecked')}`",
        f"- New records found: `{t['newRecordsFound']}`",
        f"- Corrected records found: `{t['correctedRecordsFound']}`",
        f"- Records validated & staged: `{t['publishedRecords']}` across `{t['patchesStaged']}` patch(es)",
        f"- Total patches in manifest: `{t['totalManifestPatches']}`",
        f"- No changes: `{t['noChanges']}` | Unavailable at source: `{t['unavailableAtSource']}` | API errors: `{t['apiErrors']}` | Validation failures: `{t['validationFailures']}` | Quota deferred: `{t['quotaDeferred']}`",
        f"- API requests used: `{report.get('requestsUsedSession')}`",
    ]
    if report["publishedPatchIds"]:
        lines.append(f"- Patch IDs: `{', '.join(report['publishedPatchIds'])}`")
    lines.extend(
        [
            "",
            "| Collection | Status | New | Corrected | Unchanged | Published | Patch ID | Notes |",
            "|---|---|---:|---:|---:|---:|---|---|",
        ]
    )
    for r in report["collections"]:
        note = str(r.get("detail") or "").replace("|", "/").replace("\n", " ")[:120]
        lines.append(
            f"| `{r['collection']}` | `{r['status']}` | `{r['newRecords']}` "
            f"| `{r['correctedRecords']}` | `{r['unchangedRecords']}` | `{r['publishedRecords']}` "
            f"| `{r.get('patchId') or '-'}` | {note} |"
        )
    lines.append("")
    return "\n".join(lines)


def parse_args(argv: Optional[List[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Automated incremental Sunnah.com sync producer for sunnah-recovery-latest."
    )
    parser.add_argument("--snapshot-dir", type=Path, default=DEFAULT_SNAPSHOT_DIR)
    parser.add_argument("--existing-patches-dir", type=Path, default=None)
    parser.add_argument("--work-dir", type=Path, default=Path("tools/sunnah_sync/auto_sync_work"))
    parser.add_argument(
        "--staged-release-dir",
        type=Path,
        default=Path("tools/sunnah_sync/auto_sync_release"),
    )
    parser.add_argument(
        "--collections",
        default="",
        help="Optional comma-separated collection slugs (blank = all 29 supported collections).",
    )
    parser.add_argument("--run-version", default="")
    parser.add_argument("--max-rps", type=float, default=DEFAULT_MAX_RPS)
    parser.add_argument("--max-daily-requests", type=int, default=DEFAULT_DAILY_CAP)
    parser.add_argument("--page-limit", type=int, default=MAX_PAGE_LIMIT)
    return parser.parse_args(argv)


def main(argv: Optional[List[str]] = None) -> int:
    args = parse_args(argv)
    cols = (
        [c.strip() for c in args.collections.split(",") if c.strip()]
        if args.collections.strip()
        else list(SUPPORTED_COLLECTIONS)
    )
    client = SunnahApiClient(
        max_rps=args.max_rps,
        daily_cap=args.max_daily_requests,
        usage_file=args.work_dir / "state" / "daily_usage.json",
    )
    report = run_auto_sync(
        client=client,
        snapshot_dir=args.snapshot_dir,
        work_dir=args.work_dir,
        staged_release_dir=args.staged_release_dir,
        existing_patches_dir=args.existing_patches_dir,
        collections=cols,
        run_version=args.run_version.strip() or None,
        page_limit=args.page_limit,
    )
    report_path = args.work_dir / "auto_sync_report.json"
    summary_path = args.work_dir / "auto_sync_summary.md"
    _write_json_atomic(report_path, report)
    summary_md = render_markdown_summary(report)
    _write_text_atomic(summary_path, summary_md)
    print(summary_md)
    return 0


if __name__ == "__main__":
    sys.exit(main())
