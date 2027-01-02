"""Targeted official Sunnah.com API v1 recovery/update pipeline (one collection at a time).

Supports all 29 collection slugs in the verified 2027.01.01 catalog, recovering or
updating strictly ONE selected collection per execution. Never guesses missing book
IDs, never scrapes HTML, never touches the original 2027.01.01 snapshot or chunked
parts, never logs credentials, and never fabricates missing records.

Retrieval strategy (in order, without guessing book IDs):
1. Primary `books_index`: `GET /v1/collections/{slug}/books` -> per-book chapters & hadiths.
2. Direct `canonical_book_hadiths`: ONLY when `/books` returns empty AND a verified
   canonical book list exists (currently `malik`: 1..61 confirmed on sunnah.com) or an
   explicit `--books` override is passed. Calls
   `GET /v1/collections/{slug}/books/{bookNumber}/hadiths` directly without requiring
   book metadata (`GET /books/{bookNumber}`) to succeed first.
3. Non-guessing `collection_hadiths_endpoint`: `GET /v1/hadiths?collection={slug}`
   (documented in spec.v1.yml) fallback when `/books` returns empty (without a verified
   book list) OR when the retrieved hadith count is still below `totalAvailableHadith`.
   Discovers any additional `bookNumber`s directly from official API records and
   deduplicates by URN / natural key.
4. Clean `UNAVAILABLE_AT_SOURCE` reporting when a collection reports 0 available hadiths
   and returns empty/404 from the API (never crashes, never fabricates, never publishes).

Supports `--patch-mode` (`recovery`, `update`, `correction`) for newly available records
and separately validated corrections while keeping the exact `sunnah_bundle` v1 schema.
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
    from .sunnah_client import (
        DEFAULT_DAILY_CAP,
        DEFAULT_MAX_RPS,
        MAX_PAGE_LIMIT,
        SunnahApiClient,
        SunnahApiError,
    )
except ImportError:
    from sunnah_client import (  # type: ignore
        DEFAULT_DAILY_CAP,
        DEFAULT_MAX_RPS,
        MAX_PAGE_LIMIT,
        SunnahApiClient,
        SunnahApiError,
    )

# Verified canonical book numbers for official collections when /books returns empty.
# Only collections whose complete book list is independently verified belong here.
# Do NOT add guessed book ranges for `bulugh`, `mishkat`, `adab`, `thulathiyyat`, or
# metadata-only collections.
CANONICAL_BOOKS: Dict[str, List[str]] = {
    "malik": [str(n) for n in range(1, 62)],
}

# Verified 2027.01.01 catalog snapshot metadata extracted directly from
# public/assets/aistudio/chunks_manifest_5a1879a6.json and its six JSON parts.
VERIFIED_2027_01_01_CATALOG: Dict[str, Dict[str, Any]] = {
    "abdurrazzaq": {"hasBooks": True, "hasChapters": True, "totalHadith": 21958, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "abudawud": {"hasBooks": True, "hasChapters": True, "totalHadith": 5276, "totalAvailableHadith": 5276, "snapshotBooks": 43, "snapshotHadiths": 5276, "snapshotStatus": "complete"},
    "adab": {"hasBooks": True, "hasChapters": True, "totalHadith": 1322, "totalAvailableHadith": 1326, "snapshotBooks": 50, "snapshotHadiths": 1185, "snapshotStatus": "partial"},
    "ahmad": {"hasBooks": True, "hasChapters": False, "totalHadith": 28199, "totalAvailableHadith": 1359, "snapshotBooks": 7, "snapshotHadiths": 1359, "snapshotStatus": "complete_vs_available"},
    "bayhaqi": {"hasBooks": True, "hasChapters": True, "totalHadith": 22000, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "bukhari": {"hasBooks": True, "hasChapters": True, "totalHadith": 7291, "totalAvailableHadith": 7277, "snapshotBooks": 97, "snapshotHadiths": 7277, "snapshotStatus": "complete"},
    "bulugh": {"hasBooks": True, "hasChapters": True, "totalHadith": 1582, "totalAvailableHadith": 1767, "snapshotBooks": 5, "snapshotHadiths": 378, "snapshotStatus": "partial"},
    "daraqutni": {"hasBooks": True, "hasChapters": True, "totalHadith": 4750, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "darimi": {"hasBooks": True, "hasChapters": True, "totalHadith": 3406, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "forty": {"hasBooks": True, "hasChapters": False, "totalHadith": 122, "totalAvailableHadith": 122, "snapshotBooks": 3, "snapshotHadiths": 122, "snapshotStatus": "complete"},
    "hakim": {"hasBooks": True, "hasChapters": True, "totalHadith": 9029, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "hisn": {"hasBooks": False, "hasChapters": True, "totalHadith": 268, "totalAvailableHadith": 268, "snapshotBooks": 2, "snapshotHadiths": 268, "snapshotStatus": "complete"},
    "ibnabishayba": {"hasBooks": True, "hasChapters": True, "totalHadith": 39098, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "ibnhibban": {"hasBooks": True, "hasChapters": True, "totalHadith": 7491, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "ibnkhuzayma": {"hasBooks": True, "hasChapters": True, "totalHadith": 3573, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "ibnmajah": {"hasBooks": True, "hasChapters": True, "totalHadith": 4341, "totalAvailableHadith": 4345, "snapshotBooks": 38, "snapshotHadiths": 4345, "snapshotStatus": "complete"},
    "malik": {"hasBooks": True, "hasChapters": True, "totalHadith": 1973, "totalAvailableHadith": 1973, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "missing_all"},
    "mishkat": {"hasBooks": True, "hasChapters": True, "totalHadith": 6285, "totalAvailableHadith": 5319, "snapshotBooks": 28, "snapshotHadiths": 5015, "snapshotStatus": "partial"},
    "muslim": {"hasBooks": True, "hasChapters": True, "totalHadith": 7470, "totalAvailableHadith": 7459, "snapshotBooks": 57, "snapshotHadiths": 7459, "snapshotStatus": "complete"},
    "nasai": {"hasBooks": True, "hasChapters": True, "totalHadith": 5766, "totalAvailableHadith": 5768, "snapshotBooks": 52, "snapshotHadiths": 5768, "snapshotStatus": "complete"},
    "nasaikubra": {"hasBooks": True, "hasChapters": True, "totalHadith": 12000, "totalAvailableHadith": 0, "snapshotBooks": 0, "snapshotHadiths": 0, "snapshotStatus": "metadata_only"},
    "nawawi40": {"hasBooks": False, "hasChapters": False, "totalHadith": 42, "totalAvailableHadith": 42, "snapshotBooks": 1, "snapshotHadiths": 42, "snapshotStatus": "complete"},
    "qudsi40": {"hasBooks": False, "hasChapters": False, "totalHadith": 40, "totalAvailableHadith": 40, "snapshotBooks": 1, "snapshotHadiths": 40, "snapshotStatus": "complete"},
    "riyadussalihin": {"hasBooks": True, "hasChapters": True, "totalHadith": 1895, "totalAvailableHadith": 1896, "snapshotBooks": 20, "snapshotHadiths": 1896, "snapshotStatus": "complete"},
    "shahwaliullah40": {"hasBooks": False, "hasChapters": False, "totalHadith": 40, "totalAvailableHadith": 40, "snapshotBooks": 1, "snapshotHadiths": 40, "snapshotStatus": "complete"},
    "shamail": {"hasBooks": True, "hasChapters": False, "totalHadith": 398, "totalAvailableHadith": 402, "snapshotBooks": 57, "snapshotHadiths": 402, "snapshotStatus": "complete"},
    "thulathiyyat": {"hasBooks": True, "hasChapters": True, "totalHadith": 568, "totalAvailableHadith": 393, "snapshotBooks": 1, "snapshotHadiths": 332, "snapshotStatus": "partial"},
    "tirmidhi": {"hasBooks": True, "hasChapters": True, "totalHadith": 3956, "totalAvailableHadith": 4053, "snapshotBooks": 49, "snapshotHadiths": 4053, "snapshotStatus": "complete"},
    "virtues": {"hasBooks": False, "hasChapters": True, "totalHadith": 60, "totalAvailableHadith": 93, "snapshotBooks": 1, "snapshotHadiths": 93, "snapshotStatus": "complete"},
}

SUPPORTED_COLLECTIONS: Tuple[str, ...] = tuple(sorted(VERIFIED_2027_01_01_CATALOG.keys()))
PATCH_MODES: Tuple[str, ...] = ("recovery", "update", "correction")

SOURCE_ATTRIBUTION = "Sunnah.com API v1 (https://sunnah.com)"
LICENSE_INFO = (
    "Source rights retained by Sunnah.com and respective translators/publishers; "
    "see https://sunnah.com/about"
)


def _utc_now_iso() -> str:
    return dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat()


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


def _sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _lang_map(entries: Optional[List[Dict[str, Any]]]) -> Dict[str, Dict[str, Any]]:
    out: Dict[str, Dict[str, Any]] = {}
    for entry in entries or []:
        lang = str(entry.get("lang", "")).strip()
        if lang:
            out[lang] = entry
    return out


def _as_bool_flag(value: Any) -> Optional[bool]:
    if isinstance(value, bool):
        return value
    if isinstance(value, str):
        lowered = value.strip().lower()
        if lowered in ("yes", "true", "1"):
            return True
        if lowered in ("no", "false", "0"):
            return False
    return None


def _write_json_atomic(path: Path, payload: Any, indent: Optional[int] = 2) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    text = json.dumps(payload, ensure_ascii=False, indent=indent) + "\n"
    tmp.write_text(text, encoding="utf-8")
    tmp.replace(path)


def _extract_pagination_meta(payload: Dict[str, Any]) -> Dict[str, Any]:
    return {
        "total": payload.get("total"),
        "limit": payload.get("limit"),
        "previous": payload.get("previous"),
        "next": payload.get("next"),
    }


def _fetch_paginated_hadiths_with_meta(
    fetch_page_with_meta_fn: Any,
    limit: int,
    label: str,
) -> Tuple[List[Dict[str, Any]], Optional[int], List[str], List[Dict[str, Any]]]:
    """Fetches every page sequentially, recording redacted response diagnostics
    and distinguishing HTTP 200 valid empty responses, HTTP 200 error payloads,
    unexpected JSON schemas, and non-empty hadith retrieval.
    """
    items: List[Dict[str, Any]] = []
    seen_pages: Set[int] = set()
    page = 1
    expected_total: Optional[int] = None
    warnings: List[str] = []
    page_diagnostics: List[Dict[str, Any]] = []

    while True:
        if page in seen_pages:
            warnings.append(f"{label}: pagination cycle detected at page {page}; stopped.")
            break
        seen_pages.add(page)

        payload, meta = fetch_page_with_meta_fn(page=page, limit=limit)
        req_url = meta.get("requestUrl")
        http_status = meta.get("httpStatus")
        content_type = meta.get("contentType")
        body_length = meta.get("bodyLength")
        raw_excerpt = meta.get("responseExcerpt")

        if not isinstance(payload, dict):
            diag = {
                "page": page,
                "requestUrl": req_url,
                "httpStatus": http_status,
                "contentType": content_type,
                "bodyLength": body_length,
                "jsonType": type(payload).__name__,
                "topLevelKeys": [],
                "pagination": None,
                "returnedCount": 0,
                "classification": "non_object_json",
                "responseExcerpt": raw_excerpt,
            }
            page_diagnostics.append(diag)
            raise SunnahApiError(
                f"{label}: page {page} expected JSON object, got {type(payload).__name__}.",
                status_code=http_status,
                request_url=req_url,
                response_excerpt=raw_excerpt,
            )

        top_keys = sorted(str(k) for k in payload.keys())
        pagination = _extract_pagination_meta(payload)
        page_items = payload.get("data")
        has_data_list = isinstance(page_items, list)
        returned_count = len(page_items) if has_data_list else 0

        has_error_value = bool(payload.get("error"))
        has_empty_error_meta = (
            (not has_data_list or returned_count == 0)
            and any(
                payload.get(k) not in (None, "", False, [], {})
                for k in ("error", "message", "statusCode", "errorCode")
            )
        )
        if has_error_value or has_empty_error_meta:
            diag = {
                "page": page,
                "requestUrl": req_url,
                "httpStatus": http_status,
                "contentType": content_type,
                "bodyLength": body_length,
                "jsonType": "dict",
                "topLevelKeys": top_keys,
                "pagination": pagination,
                "returnedCount": returned_count,
                "classification": "http_200_error_payload",
                "responseExcerpt": raw_excerpt,
            }
            page_diagnostics.append(diag)
            raise SunnahApiError(
                f"{label}: page {page} returned HTTP {http_status} error payload (keys={top_keys}).",
                status_code=http_status,
                request_url=req_url,
                response_excerpt=raw_excerpt,
            )

        if not has_data_list:
            diag = {
                "page": page,
                "requestUrl": req_url,
                "httpStatus": http_status,
                "contentType": content_type,
                "bodyLength": body_length,
                "jsonType": "dict",
                "topLevelKeys": top_keys,
                "pagination": pagination,
                "returnedCount": 0,
                "classification": "missing_data_list",
                "responseExcerpt": raw_excerpt,
            }
            page_diagnostics.append(diag)
            raise SunnahApiError(
                f"{label}: page {page} response missing 'data' list (keys={top_keys}).",
                status_code=http_status,
                request_url=req_url,
                response_excerpt=raw_excerpt,
            )

        if expected_total is None and payload.get("total") is not None:
            expected_total = _safe_int(payload.get("total"))

        api_next = payload.get("next")
        if returned_count > 0:
            classification = "records_returned"
        elif expected_total is not None and expected_total > 0:
            classification = "empty_data_with_nonzero_total"
            warnings.append(
                f"{label}: page {page} returned empty 'data' list despite API total={expected_total}."
            )
        elif api_next:
            classification = "empty_data_with_next_cursor"
            warnings.append(
                f"{label}: page {page} returned empty 'data' list despite next={api_next!r}."
            )
        else:
            classification = "empty_data"

        diag = {
            "page": page,
            "requestUrl": req_url,
            "httpStatus": http_status,
            "contentType": content_type,
            "bodyLength": body_length,
            "jsonType": "dict",
            "topLevelKeys": top_keys,
            "pagination": pagination,
            "returnedCount": returned_count,
            "classification": classification,
        }
        if classification != "records_returned":
            diag["responseExcerpt"] = raw_excerpt
        page_diagnostics.append(diag)

        items.extend(page_items)
        if not api_next or not page_items:
            break
        next_page = _safe_int(api_next)
        if next_page is None:
            warnings.append(f"{label}: non-integer next cursor {api_next!r} on page {page}.")
            break
        page = next_page

    if expected_total is not None and len(items) != expected_total:
        warnings.append(
            f"{label}: pagination count mismatch: fetched={len(items)} vs API total={expected_total}."
        )
    return items, expected_total, warnings, page_diagnostics


def _fetch_paginated_hadiths(
    fetch_page_fn: Any,
    limit: int,
    label: str,
) -> Tuple[List[Dict[str, Any]], Optional[int], List[str]]:
    """Fetches every page sequentially, verifying `total`, `next`, and loop safety."""
    items, expected_total, warnings, _ = _fetch_paginated_hadiths_with_meta(
        fetch_page_with_meta_fn=lambda page, limit: (fetch_page_fn(page=page, limit=limit), {}),
        limit=limit,
        label=label,
    )
    return items, expected_total, warnings


def _convert_chapters(raw_chapters: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
    chapters_out: List[Dict[str, Any]] = []
    for ch_sort, ch_raw in enumerate(raw_chapters):
        ch_langs = _lang_map(ch_raw.get("chapter"))
        en_ch = ch_langs.get("en", {})
        ar_ch = ch_langs.get("ar", {})
        ch_num_en = en_ch.get("chapterNumber")
        ch_num_ar = ar_ch.get("chapterNumber")
        chapters_out.append(
            {
                "sourceChapterId": str(ch_raw.get("chapterId", "")).strip(),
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
    return chapters_out


def _convert_hadiths(
    raw_hadiths: List[Dict[str, Any]],
    col_slug: str,
    col_title_en: str,
    source_version: str,
) -> List[Dict[str, Any]]:
    hadiths_out: List[Dict[str, Any]] = []
    for h_sort, h_raw in enumerate(raw_hadiths):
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

        en_urn = _safe_int(en_h.get("urn"))
        ar_urn = _safe_int(ar_h.get("urn"))
        if h_num:
            source_url = f"https://sunnah.com/{col_slug}:{h_num}"
            col_ref = f"{col_title_en or col_slug} {h_num}"
        else:
            fallback_urn = en_urn if en_urn is not None else ar_urn
            source_url = (
                f"https://sunnah.com/urn/{fallback_urn}" if fallback_urn is not None else None
            )
            col_ref = (col_title_en or col_slug) + (
                f" (URN {fallback_urn})" if fallback_urn is not None else ""
            )

        hadiths_out.append(
            {
                "hadithNumber": h_num,
                "sourceChapterId": h_ch_id_str,
                "collectionReference": col_ref,
                "englishUrn": en_urn,
                "arabicUrn": ar_urn,
                "rawArabicBody": ar_h.get("body"),
                "rawEnglishBody": en_h.get("body"),
                "sourceUrl": source_url,
                "sourceProvenance": f"Sunnah.com API v1 ({source_version}, recovery)",
                "sortOrder": h_sort,
                "grades": grades_out,
            }
        )
    return hadiths_out


def validate_recovered_collection(
    col_payload: Dict[str, Any],
    expected_available_hadith: Optional[int],
    book_errors: List[Dict[str, Any]],
    pagination_warnings: List[str],
    book_api_totals: Dict[str, Optional[int]],
) -> Dict[str, Any]:
    """Runs duplicate, URN, count, and completeness checks on recovered records."""
    en_urns: collections.Counter[int] = collections.Counter()
    ar_urns: collections.Counter[int] = collections.Counter()
    exact_keys: collections.Counter[Tuple[str, str, Optional[int], Optional[int]]] = (
        collections.Counter()
    )
    shared_hnums: collections.Counter[str] = collections.Counter()
    errors: List[str] = []
    warnings: List[str] = list(pagination_warnings)
    book_mismatches: List[Dict[str, Any]] = []
    missing_both_bodies = 0
    missing_arabic = 0
    missing_english = 0
    missing_hnum_with_urn = 0
    unidentifiable = 0
    total_chapters = 0
    total_hadiths = 0
    total_grades = 0

    for book in col_payload.get("books", []):
        bnum = str(book.get("bookNumber", ""))
        chapters = book.get("chapters", [])
        hadiths = book.get("hadiths", [])
        total_chapters += len(chapters)
        total_hadiths += len(hadiths)

        api_book_total = book_api_totals.get(bnum)
        meta_num_hadith = _safe_int(book.get("numberOfHadith"))
        if api_book_total is not None and len(hadiths) != api_book_total:
            msg = f"Book '{bnum}': fetched {len(hadiths)} hadiths != page API total {api_book_total}."
            errors.append(msg)
            book_mismatches.append(
                {"bookNumber": bnum, "fetched": len(hadiths), "apiTotal": api_book_total}
            )
        elif meta_num_hadith is not None and len(hadiths) != meta_num_hadith:
            msg = (
                f"Book '{bnum}': fetched {len(hadiths)} hadiths != "
                f"book.numberOfHadith {meta_num_hadith}."
            )
            warnings.append(msg)
            book_mismatches.append(
                {"bookNumber": bnum, "fetched": len(hadiths), "bookMetadataCount": meta_num_hadith}
            )

        for h in hadiths:
            hnum = str(h.get("hadithNumber") or "").strip()
            en_urn = _safe_int(h.get("englishUrn"))
            ar_urn = _safe_int(h.get("arabicUrn"))
            ar_body = (h.get("rawArabicBody") or "").strip()
            en_body = (h.get("rawEnglishBody") or "").strip()
            total_grades += len(h.get("grades", []))

            if en_urn is not None:
                en_urns[en_urn] += 1
            if ar_urn is not None:
                ar_urns[ar_urn] += 1
            if hnum:
                shared_hnums[hnum] += 1
            elif en_urn is not None or ar_urn is not None:
                missing_hnum_with_urn += 1
            else:
                unidentifiable += 1
                errors.append(f"Book '{bnum}': hadith missing both hadithNumber and URNs.")

            exact_keys[(bnum, hnum, en_urn, ar_urn)] += 1

            if not ar_body and not en_body:
                missing_both_bodies += 1
            elif not ar_body:
                missing_arabic += 1
            elif not en_body:
                missing_english += 1

    dup_en_urns = sorted(k for k, v in en_urns.items() if v > 1)
    dup_ar_urns = sorted(k for k, v in ar_urns.items() if v > 1)
    dup_exact = [
        {"bookNumber": k[0], "hadithNumber": k[1], "englishUrn": k[2], "arabicUrn": k[3], "count": v}
        for k, v in exact_keys.items()
        if v > 1
    ]

    if dup_en_urns:
        errors.append(f"Duplicate englishUrn values detected: {len(dup_en_urns)} (sample: {dup_en_urns[:5]}).")
    if dup_ar_urns:
        errors.append(f"Duplicate arabicUrn values detected: {len(dup_ar_urns)} (sample: {dup_ar_urns[:5]}).")
    if dup_exact:
        errors.append(f"Exact duplicate hadith records detected: {len(dup_exact)}.")
    if book_errors:
        warnings.append(f"{len(book_errors)} book endpoint request(s) failed or returned empty.")

    delta_vs_available: Optional[int] = None
    if expected_available_hadith is not None:
        delta_vs_available = total_hadiths - expected_available_hadith
        if delta_vs_available != 0:
            warnings.append(
                f"Recovered count {total_hadiths} differs from totalAvailableHadith "
                f"{expected_available_hadith} (delta={delta_vs_available:+d})."
            )

    if errors:
        status = "FAIL"
    elif book_errors or (delta_vs_available is not None and delta_vs_available != 0):
        status = "PARTIAL"
    else:
        status = "PASS"

    return {
        "status": status,
        "counts": {
            "collections": 1,
            "books": len(col_payload.get("books", [])),
            "chapters": total_chapters,
            "hadiths": total_hadiths,
            "grades": total_grades,
        },
        "expectedAvailableHadith": expected_available_hadith,
        "deltaVsAvailable": delta_vs_available,
        "uniqueEnglishUrns": len(en_urns),
        "uniqueArabicUrns": len(ar_urns),
        "duplicateEnglishUrnCount": len(dup_en_urns),
        "duplicateArabicUrnCount": len(dup_ar_urns),
        "duplicateExactRecordCount": len(dup_exact),
        "sharedHadithNumberCount": sum(1 for v in shared_hnums.values() if v > 1),
        "missingHadithNumberWithUrn": missing_hnum_with_urn,
        "unidentifiableHadiths": unidentifiable,
        "missingBothBodies": missing_both_bodies,
        "missingArabicOnly": missing_arabic,
        "missingEnglishOnly": missing_english,
        "bookMismatches": book_mismatches,
        "bookErrors": book_errors,
        "errors": errors,
        "warnings": warnings,
    }


def _hadith_identity_keys(h_raw: Dict[str, Any], book_num: str) -> Set[Tuple[str, Any]]:
    """Returns deduplication keys from official API hadith object (URNs + natural key)."""
    keys: Set[Tuple[str, Any]] = set()
    langs = _lang_map(h_raw.get("hadith"))
    en_urn = _safe_int(langs.get("en", {}).get("urn"))
    ar_urn = _safe_int(langs.get("ar", {}).get("urn"))
    if en_urn is not None:
        keys.add(("en_urn", en_urn))
    if ar_urn is not None:
        keys.add(("ar_urn", ar_urn))
    h_num = str(h_raw.get("hadithNumber") or "").strip()
    if h_num and not keys:
        keys.add(("nat", (book_num, h_num)))
    return keys


def _record_raw_keys(existing_keys: Set[Tuple[str, Any]], h_converted: Dict[str, Any], book_num: str) -> None:
    en_urn = _safe_int(h_converted.get("englishUrn"))
    ar_urn = _safe_int(h_converted.get("arabicUrn"))
    if en_urn is not None:
        existing_keys.add(("en_urn", en_urn))
    if ar_urn is not None:
        existing_keys.add(("ar_urn", ar_urn))
    h_num = str(h_converted.get("hadithNumber") or "").strip()
    if h_num and en_urn is None and ar_urn is None:
        existing_keys.add(("nat", (book_num, h_num)))


def _format_book_error(book_number: str, stage: str, err: SunnahApiError) -> Dict[str, Any]:
    entry: Dict[str, Any] = {
        "bookNumber": book_number,
        "stage": stage,
        "error": str(err),
    }
    if err.request_url is not None:
        entry["requestUrl"] = err.request_url
    if err.status_code is not None:
        entry["httpStatus"] = err.status_code
    if err.response_excerpt is not None:
        entry["responseExcerpt"] = err.response_excerpt
    return entry


def _validate_raw_identity(
    raw_hadiths: List[Dict[str, Any]],
    expected_slug: str,
    expected_book_number: Optional[str],
    label: str,
) -> List[str]:
    """Verifies returned API records belong to the requested collection (and book, when scoped)."""
    errors: List[str] = []
    expected_col_lower = expected_slug.strip().lower()
    for idx, h_raw in enumerate(raw_hadiths):
        raw_col = h_raw.get("collection")
        if raw_col is not None and str(raw_col).strip():
            if str(raw_col).strip().lower() != expected_col_lower:
                errors.append(
                    f"{label}[{idx}]: collection mismatch (expected '{expected_slug}', got '{raw_col}')."
                )
        if expected_book_number is not None:
            raw_bn = h_raw.get("bookNumber")
            if raw_bn is not None and str(raw_bn).strip():
                if str(raw_bn).strip() != expected_book_number:
                    errors.append(
                        f"{label}[{idx}]: bookNumber mismatch (expected '{expected_book_number}', got '{raw_bn}')."
                    )
    return errors


def _discover_and_merge_from_collection_hadiths(
    client: SunnahApiClient,
    slug: str,
    col_title_en: str,
    source_version: str,
    patch_mode: str,
    has_chapters: Optional[bool],
    page_limit: int,
    books_out: List[Dict[str, Any]],
    existing_keys: Set[Tuple[str, Any]],
    book_errors: List[Dict[str, Any]],
    pagination_warnings: List[str],
    book_api_totals: Dict[str, Optional[int]],
    attempted_book_meta: Optional[Set[str]] = None,
    attempted_book_chapters: Optional[Set[str]] = None,
    identity_errors: Optional[List[str]] = None,
) -> Tuple[int, bool]:
    """Queries documented GET /v1/hadiths?collection={slug} and merges any API-reported
    records not already retrieved via /books, grouping strictly by API-reported bookNumber
    (never guessing numeric book IDs). Returns `(added_count, succeeded)`.
    """
    try:
        all_hadiths_raw, _, p_warn = _fetch_paginated_hadiths(
            fetch_page_fn=lambda page, limit: client.fetch_collection_hadiths_page(
                slug, page=page, limit=limit
            ),
            limit=page_limit,
            label=f"/hadiths?collection={slug}",
        )
        pagination_warnings.extend(p_warn)
    except SunnahApiError as err:
        book_errors.append(_format_book_error("*", "collection_hadiths_fallback", err))
        return 0, False

    if not all_hadiths_raw:
        return 0, True

    if identity_errors is not None:
        identity_errors.extend(
            _validate_raw_identity(all_hadiths_raw, slug, None, f"/hadiths?collection={slug}")
        )

    discovered_by_book: Dict[str, List[Dict[str, Any]]] = {}
    added_count = 0
    for h_raw in all_hadiths_raw:
        raw_bn = h_raw.get("bookNumber")
        bn = str(raw_bn).strip() if raw_bn is not None and str(raw_bn).strip() else "unassigned"
        h_keys = _hadith_identity_keys(h_raw, bn)
        if h_keys and (h_keys & existing_keys):
            continue
        discovered_by_book.setdefault(bn, []).append(h_raw)
        existing_keys.update(h_keys)
        added_count += 1

    if added_count == 0:
        return 0, True

    books_by_num = {str(b.get("bookNumber", "")): b for b in books_out}
    for bn, raw_items in discovered_by_book.items():
        converted = _convert_hadiths(raw_items, slug, col_title_en, source_version)
        for h_conv in converted:
            h_conv["sourceProvenance"] = f"Sunnah.com API v1 ({source_version}, {patch_mode})"
        if bn in books_by_num:
            target = books_by_num[bn]
            base_sort = len(target["hadiths"])
            for offset, h_conv in enumerate(converted):
                h_conv["sortOrder"] = base_sort + offset
            target["hadiths"].extend(converted)
            book_api_totals[bn] = None
            pagination_warnings.append(
                f"{slug}/books/{bn}: supplemented with {len(converted)} additional record(s) from /hadiths?collection={slug}."
            )
            continue

        book_raw: Dict[str, Any] = {"bookNumber": bn}
        chapters_raw: List[Dict[str, Any]] = []
        if bn != "unassigned":
            if attempted_book_meta is None or bn not in attempted_book_meta:
                try:
                    b_resp = client.get_book(slug, bn)
                    b_data = b_resp.get("data", b_resp) if isinstance(b_resp, dict) else {}
                    if isinstance(b_data, dict):
                        book_raw = b_data
                except SunnahApiError as err:
                    book_errors.append(_format_book_error(bn, "get_book_fallback", err))
            if has_chapters is not False and (attempted_book_chapters is None or bn not in attempted_book_chapters):
                try:
                    chapters_raw = client.list_chapters(slug, bn, limit=page_limit)
                except SunnahApiError as err:
                    book_errors.append(_format_book_error(bn, "list_chapters_fallback", err))
        else:
            pagination_warnings.append(
                f"/hadiths?collection={slug}: {len(raw_items)} record(s) omitted bookNumber; grouped under 'unassigned'."
            )

        book_langs = _lang_map(book_raw.get("book"))
        en_book = book_langs.get("en", {})
        ar_book = book_langs.get("ar", {})
        book_api_totals.setdefault(bn, None)
        new_book = {
            "bookNumber": bn,
            "titleEnglish": en_book.get("name") or ("Unassigned" if bn == "unassigned" else f"Book {bn}"),
            "titleArabic": ar_book.get("name"),
            "hadithStartNumber": _safe_int(book_raw.get("hadithStartNumber")),
            "hadithEndNumber": _safe_int(book_raw.get("hadithEndNumber")),
            "numberOfHadith": _safe_int(book_raw.get("numberOfHadith")) or len(converted),
            "sortOrder": len(books_out),
            "chapters": _convert_chapters(chapters_raw),
            "hadiths": converted,
        }
        books_out.append(new_book)
        books_by_num[bn] = new_book

    return added_count, True


def recover_collection(
    client: SunnahApiClient,
    collection_slug: str,
    source_version: str,
    output_dir: Path,
    book_numbers_override: Optional[Sequence[str]] = None,
    page_limit: int = MAX_PAGE_LIMIT,
    install_android_asset_dir: Optional[Path] = None,
    patch_mode: str = "recovery",
) -> Dict[str, Any]:
    """Recovers or updates ONE collection via official Sunnah.com API v1 endpoints."""
    slug = collection_slug.strip()
    if not slug:
        raise ValueError("collection_slug must be non-empty.")
    if slug not in VERIFIED_2027_01_01_CATALOG:
        raise ValueError(
            f"Unsupported collection slug '{slug}'. Expected one of the 29 verified "
            f"2027.01.01 catalog collections."
        )
    if patch_mode not in PATCH_MODES:
        raise ValueError(f"Unsupported patch_mode '{patch_mode}'. Expected one of {PATCH_MODES}.")

    catalog_entry = VERIFIED_2027_01_01_CATALOG[slug]
    generated_at = _utc_now_iso()
    generated_ms = int(dt.datetime.now(dt.timezone.utc).timestamp() * 1000)

    col_meta = client.get_collection(slug)
    col_data = col_meta.get("data", col_meta) if isinstance(col_meta, dict) else {}
    if not isinstance(col_data, dict):
        raise SunnahApiError(f"Unexpected collection metadata payload for '{slug}'.")

    col_langs = _lang_map(col_data.get("collection"))
    en_col = col_langs.get("en", {})
    ar_col = col_langs.get("ar", {})
    col_title_en = en_col.get("title") or slug
    expected_total_hadith = _safe_int(col_data.get("totalHadith"))
    expected_available = _safe_int(col_data.get("totalAvailableHadith"))
    has_books = _as_bool_flag(col_data.get("hasBooks"))
    if has_books is None:
        has_books = catalog_entry["hasBooks"]
    has_chapters = _as_bool_flag(col_data.get("hasChapters"))
    if has_chapters is None:
        has_chapters = catalog_entry["hasChapters"]

    retrieval_mode = "books_index"
    books_from_index = client.list_books(slug, limit=page_limit)
    book_entries: List[Tuple[str, Dict[str, Any]]] = []
    book_errors: List[Dict[str, Any]] = []
    pagination_warnings: List[str] = []
    identity_errors: List[str] = []
    book_api_totals: Dict[str, Optional[int]] = {}
    attempted_book_meta: Set[str] = set()
    attempted_book_chapters: Set[str] = set()
    used_collection_fallback = False
    collection_fallback_hadiths_added = 0
    collection_fallback_succeeded: Optional[bool] = None
    book_hadiths_http_200_count = 0
    book_hadiths_with_records_count = 0
    book_hadiths_empty_count = 0
    book_hadiths_failed_count = 0
    book_meta_not_found_count = 0
    book_hadiths_diagnostics: List[Dict[str, Any]] = []

    if books_from_index and not book_numbers_override:
        for b in books_from_index:
            bn = str(b.get("bookNumber", "")).strip()
            if bn:
                book_entries.append((bn, b))
                attempted_book_meta.add(bn)
    elif book_numbers_override or slug in CANONICAL_BOOKS:
        # Query GET /collections/{slug}/books/{bn}/hadiths directly without requiring
        # GET /collections/{slug}/books/{bn} metadata to succeed first.
        retrieval_mode = "canonical_book_hadiths"
        candidate_books = list(book_numbers_override or CANONICAL_BOOKS[slug])
        for bn in candidate_books:
            book_entries.append((bn, {"bookNumber": bn}))
    else:
        # No books returned by /books and no verified canonical list: never guess book IDs.
        # Fall back to documented GET /v1/hadiths?collection={slug} directly.
        retrieval_mode = "collection_hadiths_endpoint"

    books_out: List[Dict[str, Any]] = []
    existing_keys: Set[Tuple[str, Any]] = set()
    for book_sort, (bn, book_raw) in enumerate(book_entries):
        # 1. Fetch book hadiths directly first so a 404 on book metadata never blocks recovery.
        book_diag: Dict[str, Any]
        try:
            hadiths_raw, api_book_total, p_warn, page_diags = _fetch_paginated_hadiths_with_meta(
                fetch_page_with_meta_fn=lambda page, limit, _bn=bn: client.fetch_book_hadiths_page_with_meta(
                    slug, _bn, page=page, limit=limit
                ),
                limit=page_limit,
                label=f"{slug}/books/{bn}/hadiths",
            )
            book_api_totals[bn] = api_book_total
            pagination_warnings.extend(p_warn)
            book_hadiths_http_200_count += 1
            first_page_diag = page_diags[0] if page_diags else {}
            if hadiths_raw:
                book_hadiths_with_records_count += 1
                book_diag = {
                    "bookNumber": bn,
                    "outcome": "records_returned",
                    "recordCount": len(hadiths_raw),
                    "pagesFetched": len(page_diags),
                    "httpStatus": first_page_diag.get("httpStatus"),
                    "requestUrl": first_page_diag.get("requestUrl"),
                    "contentType": first_page_diag.get("contentType"),
                    "bodyLength": first_page_diag.get("bodyLength"),
                    "topLevelKeys": first_page_diag.get("topLevelKeys"),
                    "pagination": first_page_diag.get("pagination"),
                    "classification": first_page_diag.get("classification"),
                }
            else:
                book_hadiths_empty_count += 1
                book_diag = {
                    "bookNumber": bn,
                    "outcome": first_page_diag.get("classification") or "empty_data",
                    "recordCount": 0,
                    "pagesFetched": len(page_diags),
                    "httpStatus": first_page_diag.get("httpStatus"),
                    "requestUrl": first_page_diag.get("requestUrl"),
                    "contentType": first_page_diag.get("contentType"),
                    "bodyLength": first_page_diag.get("bodyLength"),
                    "topLevelKeys": first_page_diag.get("topLevelKeys"),
                    "pagination": first_page_diag.get("pagination"),
                    "classification": first_page_diag.get("classification"),
                    "responseExcerpt": first_page_diag.get("responseExcerpt"),
                }
        except SunnahApiError as err:
            book_hadiths_failed_count += 1
            book_errors.append(_format_book_error(bn, "list_hadiths", err))
            hadiths_raw = []
            book_diag = {
                "bookNumber": bn,
                "outcome": "failed",
                "recordCount": 0,
                "pagesFetched": 0,
                "httpStatus": err.status_code,
                "requestUrl": err.request_url,
                "responseExcerpt": err.response_excerpt,
                "error": str(err),
            }
        book_hadiths_diagnostics.append(book_diag)

        # 2. Fetch optional book metadata (titles/ranges) in canonical mode, recording 404s cleanly.
        if retrieval_mode == "canonical_book_hadiths":
            attempted_book_meta.add(bn)
            try:
                b_resp = client.get_book(slug, bn)
                b_data = b_resp.get("data", b_resp) if isinstance(b_resp, dict) else {}
                if isinstance(b_data, dict):
                    book_raw = b_data
            except SunnahApiError as err:
                if err.status_code == 404:
                    book_meta_not_found_count += 1
                book_errors.append(_format_book_error(bn, "get_book", err))

        book_langs = _lang_map(book_raw.get("book"))
        en_book = book_langs.get("en", {})
        ar_book = book_langs.get("ar", {})

        # 3. Fetch chapters when applicable (never let missing chapter metadata discard hadiths).
        chapters_raw: List[Dict[str, Any]] = []
        if has_chapters is not False:
            attempted_book_chapters.add(bn)
            try:
                chapters_raw = client.list_chapters(slug, bn, limit=page_limit)
            except SunnahApiError as err:
                book_errors.append(_format_book_error(bn, "list_chapters", err))

        if not hadiths_raw and not chapters_raw:
            empty_entry: Dict[str, Any] = {
                "bookNumber": bn,
                "stage": "empty_book",
                "error": f"No chapters or hadiths returned for {slug}/books/{bn}.",
                "returnedCount": 0,
                "outcome": book_diag.get("outcome"),
            }
            for key in (
                "requestUrl",
                "httpStatus",
                "contentType",
                "bodyLength",
                "topLevelKeys",
                "pagination",
                "classification",
                "responseExcerpt",
            ):
                if book_diag.get(key) is not None:
                    empty_entry[key] = book_diag[key]
            book_errors.append(empty_entry)
            continue

        identity_errors.extend(
            _validate_raw_identity(hadiths_raw, slug, bn, f"{slug}/books/{bn}/hadiths")
        )

        converted_hadiths = _convert_hadiths(hadiths_raw, slug, col_title_en, source_version)
        for h_conv in converted_hadiths:
            h_conv["sourceProvenance"] = f"Sunnah.com API v1 ({source_version}, {patch_mode})"
            _record_raw_keys(existing_keys, h_conv, bn)

        books_out.append(
            {
                "bookNumber": bn,
                "titleEnglish": en_book.get("name") or f"Book {bn}",
                "titleArabic": ar_book.get("name"),
                "hadithStartNumber": _safe_int(book_raw.get("hadithStartNumber")),
                "hadithEndNumber": _safe_int(book_raw.get("hadithEndNumber")),
                "numberOfHadith": _safe_int(book_raw.get("numberOfHadith")) or len(hadiths_raw),
                "sortOrder": book_sort,
                "chapters": _convert_chapters(chapters_raw),
                "hadiths": converted_hadiths,
            }
        )

    fetched_so_far = sum(len(b["hadiths"]) for b in books_out)
    needs_collection_fallback = (
        retrieval_mode == "collection_hadiths_endpoint"
        or (expected_available is not None and fetched_so_far < expected_available)
    )
    if needs_collection_fallback:
        used_collection_fallback = True
        collection_fallback_hadiths_added, collection_fallback_succeeded = (
            _discover_and_merge_from_collection_hadiths(
                client=client,
                slug=slug,
                col_title_en=col_title_en,
                source_version=source_version,
                patch_mode=patch_mode,
                has_chapters=has_chapters,
                page_limit=page_limit,
                books_out=books_out,
                existing_keys=existing_keys,
                book_errors=book_errors,
                pagination_warnings=pagination_warnings,
                book_api_totals=book_api_totals,
                attempted_book_meta=attempted_book_meta,
                attempted_book_chapters=attempted_book_chapters,
                identity_errors=identity_errors,
            )
        )
        if retrieval_mode != "collection_hadiths_endpoint" and collection_fallback_hadiths_added > 0:
            retrieval_mode = f"{retrieval_mode}+collection_hadiths_fallback"

    total_hadiths = sum(len(b["hadiths"]) for b in books_out)
    col_payload: Dict[str, Any] = {
        "slug": slug,
        "nameEnglish": col_title_en,
        "nameArabic": ar_col.get("title"),
        "shortIntroEnglish": en_col.get("shortIntro"),
        "shortIntroArabic": ar_col.get("shortIntro"),
        "hasBooks": has_books,
        "hasChapters": has_chapters,
        "totalHadithCount": expected_total_hadith if expected_total_hadith is not None else total_hadiths,
        "totalAvailableHadith": expected_available,
        "sourceAttribution": SOURCE_ATTRIBUTION,
        "licenseInfo": LICENSE_INFO,
        "sourceVersion": source_version,
        "lastSyncedAtEpochMs": generated_ms,
        "books": books_out,
    }

    report = validate_recovered_collection(
        col_payload=col_payload,
        expected_available_hadith=expected_available,
        book_errors=book_errors,
        pagination_warnings=pagination_warnings,
        book_api_totals=book_api_totals,
    )
    if identity_errors:
        report["errors"].extend(identity_errors)
        report["status"] = "FAIL"

    # Cleanly mark collections with zero digitized records at source instead of failing or fabricating.
    if total_hadiths == 0 and not books_out and (expected_available == 0 or expected_available is None):
        report["status"] = "UNAVAILABLE_AT_SOURCE"
        report["warnings"].append(
            f"Collection '{slug}' currently has no digitized hadith records available via "
            "Sunnah.com API v1 (totalAvailableHadith=0 or endpoint returned empty). "
            "No patch was generated or published."
        )

    report["collectionSlug"] = slug
    report["patchMode"] = patch_mode
    report["sourceVersion"] = source_version
    report["retrievalMode"] = retrieval_mode
    report["usedCollectionFallback"] = used_collection_fallback
    report["collectionFallbackAttempted"] = used_collection_fallback
    report["collectionFallbackSucceeded"] = collection_fallback_succeeded
    report["collectionFallbackHadithsAdded"] = collection_fallback_hadiths_added
    report["bookHadithsHttp200Count"] = book_hadiths_http_200_count
    report["bookHadithsWithRecordsCount"] = book_hadiths_with_records_count
    report["bookHadithsEmptyCount"] = book_hadiths_empty_count
    report["bookHadithsEndpointSucceededCount"] = book_hadiths_with_records_count
    report["bookHadithsEndpointFailedCount"] = book_hadiths_failed_count
    report["bookMetaNotFoundCount"] = book_meta_not_found_count
    report["bookHadithsDiagnostics"] = book_hadiths_diagnostics
    report["identityErrorCount"] = len(identity_errors)
    report["snapshotBaseline"] = catalog_entry
    report["generatedAtUtc"] = generated_at
    report["requestsUsedSession"] = client.total_requests_session

    out_dir = output_dir / slug / source_version
    out_dir.mkdir(parents=True, exist_ok=True)
    report_path = out_dir / "recovery_report.json"

    if report["status"] == "UNAVAILABLE_AT_SOURCE":
        report["artifacts"] = {"reportJson": str(report_path)}
        _write_json_atomic(report_path, report)
        return report

    bundle_name = f"sunnah_recovery_{slug}_{source_version}.json"
    gz_name = f"{bundle_name}.gzbin"
    bundle_path = out_dir / bundle_name
    gz_path = out_dir / gz_name
    manifest_path = out_dir / "recovery_manifest.json"

    bundle_payload = {
        "format": "sunnah_bundle",
        "schemaVersion": 1,
        "source": "sunnah.com",
        "sourceVersion": source_version,
        "generatedAtUtc": generated_at,
        "generatedAtEpochMs": generated_ms,
        "attribution": (
            f"Targeted {patch_mode} patch for '{slug}' acquired from {SOURCE_ATTRIBUTION}. "
            "Original Arabic and English text, URNs, and metadata preserved verbatim."
        ),
        "counts": report["counts"],
        "collections": [col_payload],
    }

    bundle_bytes = (json.dumps(bundle_payload, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    bundle_path.write_bytes(bundle_bytes)
    gz_bytes = gzip.compress(bundle_bytes, compresslevel=9)
    gz_path.write_bytes(gz_bytes)

    patch_manifest = {
        "schemaVersion": 1,
        "source": "sunnah.com",
        "patchId": f"{slug}-{source_version}",
        "patchMode": patch_mode,
        "targetCollection": slug,
        "sourceVersion": source_version,
        "generatedAtUtc": generated_at,
        "bundleFile": gz_name,
        "bundleSha256": _sha256_bytes(gz_bytes),
        "bundleSizeBytes": len(gz_bytes),
        "uncompressedFile": bundle_name,
        "uncompressedSha256": _sha256_bytes(bundle_bytes),
        "uncompressedSizeBytes": len(bundle_bytes),
        "counts": report["counts"],
        "expectedAvailableHadith": expected_available,
        "reconciliationStatus": report["status"],
        "attribution": SOURCE_ATTRIBUTION,
    }
    _write_json_atomic(manifest_path, patch_manifest)

    report["artifacts"] = {
        "bundleJson": str(bundle_path),
        "bundleGzbin": str(gz_path),
        "manifestJson": str(manifest_path),
        "reportJson": str(report_path),
        "bundleSha256": patch_manifest["bundleSha256"],
        "uncompressedSha256": patch_manifest["uncompressedSha256"],
    }
    _write_json_atomic(report_path, report)

    if install_android_asset_dir is not None and report["status"] in ("PASS", "PARTIAL"):
        if report["duplicateEnglishUrnCount"] > 0 or report["duplicateArabicUrnCount"] > 0:
            raise SunnahApiError("Refusing to stage Android recovery asset with duplicate URNs.")
        install_android_asset_dir.mkdir(parents=True, exist_ok=True)
        asset_gz_path = install_android_asset_dir / gz_name
        asset_gz_path.write_bytes(gz_bytes)
        index_path = install_android_asset_dir / "manifest.json"
        if index_path.exists():
            index_data = json.loads(index_path.read_text(encoding="utf-8"))
        else:
            index_data = {"schemaVersion": 1, "source": "sunnah.com", "patches": []}
        patches = [
            p for p in index_data.get("patches", []) if p.get("patchId") != patch_manifest["patchId"]
        ]
        patches.append(
            {
                "patchId": patch_manifest["patchId"],
                "targetCollection": slug,
                "sourceVersion": source_version,
                "generatedAtUtc": generated_at,
                "bundleFile": gz_name,
                "bundleSha256": patch_manifest["bundleSha256"],
                "bundleSizeBytes": patch_manifest["bundleSizeBytes"],
                "counts": patch_manifest["counts"],
                "attribution": SOURCE_ATTRIBUTION,
            }
        )
        index_data["patches"] = patches
        _write_json_atomic(index_path, index_data)

    return report


def parse_args(argv: Optional[List[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Targeted official Sunnah.com API v1 recovery/update for one collection."
    )
    parser.add_argument(
        "--collection",
        required=True,
        choices=SUPPORTED_COLLECTIONS,
        help="Single verified collection slug from the 2027.01.01 catalog.",
    )
    parser.add_argument(
        "--patch-mode",
        default="recovery",
        choices=PATCH_MODES,
        help="Patch intent: recovery (missing records), update (new source records), or correction.",
    )
    parser.add_argument(
        "--source-version",
        default=dt.datetime.now(dt.timezone.utc).strftime("%Y.%m.%d") + "-recovery",
        help="Version tag for the recovery/update patch dataset.",
    )
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=Path("tools/sunnah_sync/recovery"),
        help="Separate output root for recovered/updated datasets.",
    )
    parser.add_argument(
        "--books",
        default="",
        help="Optional comma-separated verified book numbers to iterate explicitly.",
    )
    parser.add_argument("--max-rps", type=float, default=DEFAULT_MAX_RPS)
    parser.add_argument("--max-daily-requests", type=int, default=DEFAULT_DAILY_CAP)
    parser.add_argument("--page-limit", type=int, default=MAX_PAGE_LIMIT)
    parser.add_argument(
        "--install-android-asset",
        action="store_true",
        help="Stage the verified gzipped recovery patch under app/src/main/assets/sunnah/recovery/.",
    )
    return parser.parse_args(argv)


def main(argv: Optional[List[str]] = None) -> int:
    args = parse_args(argv)
    books_override = [b.strip() for b in args.books.split(",") if b.strip()] or None
    client = SunnahApiClient(
        max_rps=args.max_rps,
        daily_cap=args.max_daily_requests,
        usage_file=args.output_dir / "state" / "daily_usage.json",
    )
    asset_dir = Path("app/src/main/assets/sunnah/recovery") if args.install_android_asset else None
    report = recover_collection(
        client=client,
        collection_slug=args.collection,
        source_version=args.source_version,
        output_dir=args.output_dir,
        book_numbers_override=books_override,
        page_limit=args.page_limit,
        install_android_asset_dir=asset_dir,
        patch_mode=args.patch_mode,
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if report["status"] in ("PASS", "PARTIAL", "UNAVAILABLE_AT_SOURCE") else 1


if __name__ == "__main__":
    sys.exit(main())
