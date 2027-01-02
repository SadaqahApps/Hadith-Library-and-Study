"""Diagnostic-only production API v1 catalog audit for incomplete collections.

Queries ONLY catalog endpoints (no hadith recovery, no patch publishing):
  1. GET /v1/collections?page=1&limit=100 (follows pagination)
  2. GET /v1/collections/{collection}
  3. GET /v1/collections/{collection}/books?page=1&limit=100 (follows pagination)
  4. GET /v1/collections/malik/hadiths/1 (single read-only probe)

Compares live production catalog metadata against the verified 2027.01.01
snapshot catalog for all five incomplete collections in a single run.
Never logs or serializes SUNNAH_API_KEY, never guesses book IDs, and never
modifies snapshot chunks, recovery state, or Android files.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence, Set, Tuple

try:
    from .recover_collection import CANONICAL_BOOKS, VERIFIED_2027_01_01_CATALOG
    from .sunnah_client import (
        DEFAULT_DAILY_CAP,
        DEFAULT_MAX_RPS,
        MAX_PAGE_LIMIT,
        SunnahApiClient,
        SunnahApiError,
    )
except ImportError:
    from recover_collection import CANONICAL_BOOKS, VERIFIED_2027_01_01_CATALOG  # type: ignore
    from sunnah_client import (  # type: ignore
        DEFAULT_DAILY_CAP,
        DEFAULT_MAX_RPS,
        MAX_PAGE_LIMIT,
        SunnahApiClient,
        SunnahApiError,
    )

TARGET_COLLECTIONS: Tuple[str, ...] = (
    "malik",
    "bulugh",
    "mishkat",
    "adab",
    "thulathiyyat",
)

# Verified snapshot reference counts stated for comparison.
SNAPSHOT_BOOK_REF_COUNTS: Dict[str, Optional[int]] = {
    "malik": 61,  # Canonical verified book list (1..61); 0 books present in 2027.01.01 snapshot.
    "bulugh": None,
    "mishkat": None,
    "adab": None,
    "thulathiyyat": None,
}

DEFAULT_SNAPSHOT_DIR = Path("public/assets/aistudio")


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


def _write_text_atomic(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(text, encoding="utf-8")
    tmp.replace(path)


def _extract_pagination(payload: Any) -> Optional[Dict[str, Any]]:
    if not isinstance(payload, dict):
        return None
    return {
        "total": payload.get("total"),
        "limit": payload.get("limit"),
        "previous": payload.get("previous"),
        "next": payload.get("next"),
    }


def _extract_top_keys(payload: Any) -> List[str]:
    if not isinstance(payload, dict):
        return []
    return sorted(str(k) for k in payload.keys())


def load_snapshot_book_numbers(
    snapshot_dir: Path,
    collections: Sequence[str] = TARGET_COLLECTIONS,
) -> Dict[str, List[str]]:
    """Reads exact bookNumber strings from the verified 2027.01.01 snapshot parts (read-only)."""
    targets = set(collections)
    found: Dict[str, List[str]] = {}
    if not snapshot_dir.exists():
        return found
    for part_path in sorted(snapshot_dir.glob("sunnah_bundle_*.part*.json")):
        try:
            payload = json.loads(part_path.read_text(encoding="utf-8"))
        except Exception:
            continue
        for col in payload.get("collections", []):
            slug = str(col.get("slug", "")).strip()
            if slug in targets:
                found[slug] = [str(b.get("bookNumber", "")) for b in col.get("books", [])]
    return found


def _summarize_collection_object(col_obj: Any) -> Optional[Dict[str, Any]]:
    if not isinstance(col_obj, dict):
        return None
    titles: Dict[str, Any] = {}
    for entry in col_obj.get("collection") or []:
        if isinstance(entry, dict):
            lang = str(entry.get("lang", "")).strip()
            if lang:
                titles[lang] = entry.get("title")
    return {
        "name": col_obj.get("name"),
        "hasBooks": col_obj.get("hasBooks"),
        "hasChapters": col_obj.get("hasChapters"),
        "totalHadith": col_obj.get("totalHadith"),
        "totalAvailableHadith": col_obj.get("totalAvailableHadith"),
        "titles": titles,
    }


def _fetch_paginated_endpoint(
    client: SunnahApiClient,
    path: str,
    limit: int,
    item_kind: str,
) -> Tuple[List[Dict[str, Any]], List[Dict[str, Any]], Optional[str]]:
    """Fetches all pages for a catalog endpoint, recording per-page diagnostics without guessing."""
    pages: List[Dict[str, Any]] = []
    items: List[Dict[str, Any]] = []
    seen_pages: Set[int] = set()
    page = 1
    error_message: Optional[str] = None

    while True:
        if page in seen_pages:
            error_message = f"Pagination cycle detected at page {page} on {path}."
            break
        seen_pages.add(page)
        try:
            payload, meta = client.get_json_with_meta(path, params={"page": page, "limit": limit})
        except SunnahApiError as err:
            pages.append(
                {
                    "page": page,
                    "requestUrl": err.request_url,
                    "httpStatus": err.status_code,
                    "contentType": None,
                    "bodyLength": None,
                    "topLevelKeys": [],
                    "pagination": None,
                    "returnedCount": 0,
                    "responseExcerpt": err.response_excerpt,
                    "error": str(err),
                }
            )
            error_message = str(err)
            break

        top_keys = _extract_top_keys(payload)
        pagination = _extract_pagination(payload)
        data_items = payload.get("data") if isinstance(payload, dict) else None
        is_list = isinstance(data_items, list)
        returned_count = len(data_items) if is_list else 0

        page_record: Dict[str, Any] = {
            "page": page,
            "requestUrl": meta.get("requestUrl"),
            "httpStatus": meta.get("httpStatus"),
            "contentType": meta.get("contentType"),
            "bodyLength": meta.get("bodyLength"),
            "topLevelKeys": top_keys,
            "pagination": pagination,
            "returnedCount": returned_count,
        }
        if item_kind == "books" and is_list:
            page_record["bookNumbers"] = [
                str(b.get("bookNumber", "")) if isinstance(b, dict) else repr(b)
                for b in data_items
            ]
        elif item_kind == "collections" and is_list:
            page_record["collectionNames"] = [
                str(c.get("name", "")) if isinstance(c, dict) else repr(c)
                for c in data_items
            ]

        if not isinstance(payload, dict):
            page_record["responseExcerpt"] = meta.get("responseExcerpt")
            page_record["error"] = f"Expected JSON object, got {type(payload).__name__}."
            pages.append(page_record)
            error_message = page_record["error"]
            break

        if not is_list:
            page_record["responseExcerpt"] = meta.get("responseExcerpt")
            page_record["error"] = f"Missing 'data' list (keys={top_keys})."
            pages.append(page_record)
            error_message = page_record["error"]
            break

        if returned_count == 0:
            page_record["responseExcerpt"] = meta.get("responseExcerpt")

        pages.append(page_record)
        items.extend(x for x in data_items if isinstance(x, dict))

        api_next = pagination.get("next") if pagination else None
        if not api_next or returned_count == 0:
            break
        next_page = _safe_int(api_next)
        if next_page is None:
            error_message = f"Non-integer next cursor {api_next!r} on page {page}."
            break
        page = next_page

    return pages, items, error_message


def _compare_book_sets(
    live_books: List[str],
    reference_books: Optional[List[str]],
    books_endpoint_ok: bool,
) -> Dict[str, Any]:
    if not books_endpoint_ok or reference_books is None:
        return {
            "matches": None,
            "onlyInLive": [],
            "onlyInReference": [],
        }
    live_set = set(live_books)
    ref_set = set(reference_books)
    return {
        "matches": live_set == ref_set and len(live_books) == len(reference_books),
        "onlyInLive": [b for b in live_books if b not in ref_set],
        "onlyInReference": [b for b in reference_books if b not in live_set],
    }


def probe_single_hadith(
    client: SunnahApiClient,
    collection_slug: str = "malik",
    hadith_number: str = "1",
) -> Dict[str, Any]:
    """Single read-only probe against GET /v1/collections/{collection}/hadiths/{hadithNumber}.

    Records redacted URL, HTTP status, Content-Type, body length, top-level JSON keys,
    and whether a valid hadith record for the requested collection was returned.
    """
    try:
        payload, meta = client.get_hadith_by_number_with_meta(collection_slug, hadith_number)
    except SunnahApiError as err:
        return {
            "requestUrl": err.request_url,
            "httpStatus": err.status_code,
            "contentType": None,
            "bodyLength": None,
            "topLevelKeys": [],
            "validHadithReturned": False,
            "recordSummary": None,
            "responseExcerpt": err.response_excerpt,
            "error": str(err),
        }

    top_keys = _extract_top_keys(payload)
    candidate: Optional[Dict[str, Any]] = None
    if isinstance(payload, dict):
        if isinstance(payload.get("data"), dict):
            candidate = payload["data"]
        elif any(k in payload for k in ("hadith", "hadithNumber", "bookNumber", "collection")):
            candidate = payload

    valid = False
    record_summary: Optional[Dict[str, Any]] = None
    if isinstance(candidate, dict):
        raw_col = candidate.get("collection")
        col_matches = (
            raw_col is None
            or not str(raw_col).strip()
            or str(raw_col).strip().lower() == collection_slug.strip().lower()
        )
        lang_entries = candidate.get("hadith")
        valid_lang_list = (
            isinstance(lang_entries, list)
            and len(lang_entries) > 0
            and any(isinstance(e, dict) and bool(str(e.get("body") or "").strip()) for e in lang_entries)
        )
        has_id = bool(str(candidate.get("hadithNumber") or "").strip()) or (
            isinstance(lang_entries, list)
            and any(isinstance(e, dict) and e.get("urn") is not None for e in lang_entries)
        )
        if col_matches and valid_lang_list and has_id:
            valid = True
            record_summary = {
                "collection": candidate.get("collection"),
                "bookNumber": candidate.get("bookNumber"),
                "chapterId": candidate.get("chapterId"),
                "hadithNumber": candidate.get("hadithNumber"),
                "languages": sorted(
                    str(e.get("lang", "")).strip()
                    for e in lang_entries
                    if isinstance(e, dict) and str(e.get("lang", "")).strip()
                ),
                "urns": {
                    str(e.get("lang", "")).strip(): e.get("urn")
                    for e in lang_entries
                    if isinstance(e, dict) and str(e.get("lang", "")).strip() and e.get("urn") is not None
                },
            }

    result: Dict[str, Any] = {
        "requestUrl": meta.get("requestUrl"),
        "httpStatus": meta.get("httpStatus"),
        "contentType": meta.get("contentType"),
        "bodyLength": meta.get("bodyLength"),
        "topLevelKeys": top_keys,
        "validHadithReturned": valid,
        "recordSummary": record_summary,
        "error": None,
    }
    if not valid:
        result["responseExcerpt"] = meta.get("responseExcerpt")
    return result


def diagnose_catalog(
    client: SunnahApiClient,
    collections: Sequence[str] = TARGET_COLLECTIONS,
    page_limit: int = MAX_PAGE_LIMIT,
    snapshot_dir: Path = DEFAULT_SNAPSHOT_DIR,
) -> Dict[str, Any]:
    """Runs the combined read-only production catalog diagnostic for all target collections."""
    generated_at = _utc_now_iso()
    clamped_limit = max(1, min(MAX_PAGE_LIMIT, page_limit))
    snapshot_books_map = load_snapshot_book_numbers(snapshot_dir, collections=collections)

    # 1. GET /v1/collections (with pagination)
    list_pages, list_items, list_error = _fetch_paginated_endpoint(
        client=client,
        path="/collections",
        limit=clamped_limit,
        item_kind="collections",
    )
    list_succeeded = list_error is None and any(p.get("httpStatus") == 200 for p in list_pages)
    listed_by_name: Dict[str, Dict[str, Any]] = {}
    for item in list_items:
        name = str(item.get("name", "")).strip()
        if name:
            listed_by_name[name] = item

    collection_reports: Dict[str, Dict[str, Any]] = {}
    for slug in collections:
        catalog_baseline = VERIFIED_2027_01_01_CATALOG.get(slug, {})
        snap_books = snapshot_books_map.get(slug, [])
        canonical_books = CANONICAL_BOOKS.get(slug)

        in_list: Optional[bool] = (slug in listed_by_name) if list_succeeded else None
        list_entry_summary = (
            _summarize_collection_object(listed_by_name[slug]) if slug in listed_by_name else None
        )

        # 2. GET /v1/collections/{collection}
        detail_record: Dict[str, Any]
        detail_summary: Optional[Dict[str, Any]] = None
        detail_http_200 = False
        try:
            detail_payload, detail_meta = client.get_json_with_meta(f"/collections/{slug}")
            detail_http_200 = detail_meta.get("httpStatus") == 200
            detail_obj = (
                detail_payload.get("data", detail_payload)
                if isinstance(detail_payload, dict)
                else None
            )
            detail_summary = _summarize_collection_object(detail_obj)
            detail_record = {
                "requestUrl": detail_meta.get("requestUrl"),
                "httpStatus": detail_meta.get("httpStatus"),
                "contentType": detail_meta.get("contentType"),
                "bodyLength": detail_meta.get("bodyLength"),
                "topLevelKeys": _extract_top_keys(detail_payload),
                "pagination": _extract_pagination(detail_payload),
                "collection": detail_summary,
                "error": None,
            }
            if detail_summary is None:
                detail_record["responseExcerpt"] = detail_meta.get("responseExcerpt")
        except SunnahApiError as err:
            detail_record = {
                "requestUrl": err.request_url,
                "httpStatus": err.status_code,
                "contentType": None,
                "bodyLength": None,
                "topLevelKeys": [],
                "pagination": None,
                "collection": None,
                "responseExcerpt": err.response_excerpt,
                "error": str(err),
            }

        # 3. GET /v1/collections/{collection}/books (with pagination)
        books_pages, book_items, books_error = _fetch_paginated_endpoint(
            client=client,
            path=f"/collections/{slug}/books",
            limit=clamped_limit,
            item_kind="books",
        )
        books_endpoint_ok = books_error is None and any(
            p.get("httpStatus") == 200 for p in books_pages
        )
        live_book_numbers = [str(b.get("bookNumber", "")) for b in book_items]
        has_active_books = len(live_book_numbers) > 0

        # Use detail endpoint first, falling back to /v1/collections entry if available.
        effective_summary = detail_summary or list_entry_summary
        live_available = (
            _safe_int(effective_summary.get("totalAvailableHadith"))
            if effective_summary
            else None
        )
        live_total = (
            _safe_int(effective_summary.get("totalHadith"))
            if effective_summary
            else None
        )
        snapshot_available = _safe_int(catalog_baseline.get("totalAvailableHadith"))

        if live_available is None or snapshot_available is None:
            avail_comparison = "indeterminate"
            avail_delta: Optional[int] = None
        elif live_available == snapshot_available:
            avail_comparison = "supports"
            avail_delta = 0
        else:
            avail_comparison = "contradicts"
            avail_delta = live_available - snapshot_available

        snap_compare = _compare_book_sets(
            live_book_numbers,
            snap_books if slug in snapshot_books_map else None,
            books_endpoint_ok=books_endpoint_ok,
        )
        canonical_compare = _compare_book_sets(
            live_book_numbers,
            canonical_books,
            books_endpoint_ok=books_endpoint_ok,
        )

        # Preserve distinction between /collections presence and detail endpoint status.
        exists_in_api = bool(in_list) or (detail_http_200 and detail_summary is not None)

        collection_reports[slug] = {
            "slug": slug,
            "existsInProductionApi": exists_in_api,
            "existsInCollectionsList": in_list,
            "existsInCollectionEndpoint": detail_http_200 and detail_summary is not None,
            "hasActiveBooks": has_active_books,
            "collectionsListEntry": list_entry_summary,
            "collectionDetailRequest": detail_record,
            "booksRequests": {
                "pages": books_pages,
                "error": books_error,
                "liveBookCount": len(live_book_numbers),
                "liveBookNumbers": live_book_numbers,
            },
            "snapshotReference": {
                "totalHadith": catalog_baseline.get("totalHadith"),
                "totalAvailableHadith": snapshot_available,
                "snapshotBooks": catalog_baseline.get("snapshotBooks"),
                "snapshotHadiths": catalog_baseline.get("snapshotHadiths"),
                "snapshotStatus": catalog_baseline.get("snapshotStatus"),
                "snapshotBookNumbersPresent": snap_books,
                "referenceCanonicalBookCount": SNAPSHOT_BOOK_REF_COUNTS.get(slug),
                "canonicalBookNumbers": canonical_books,
            },
            "comparison": {
                "liveTotalHadith": live_total,
                "liveTotalAvailableHadith": live_available,
                "snapshotTotalAvailableHadith": snapshot_available,
                "availableHadithComparison": avail_comparison,
                "availableHadithDelta": avail_delta,
                "bookNumbersMatchSnapshot": snap_compare["matches"],
                "bookNumbersOnlyInLiveVsSnapshot": snap_compare["onlyInLive"],
                "bookNumbersOnlyInSnapshot": snap_compare["onlyInReference"],
                "bookNumbersMatchCanonical": canonical_compare["matches"],
                "bookNumbersOnlyInLiveVsCanonical": canonical_compare["onlyInLive"],
                "bookNumbersOnlyInCanonical": canonical_compare["onlyInReference"],
            },
        }

    malik_probe = probe_single_hadith(client=client, collection_slug="malik", hadith_number="1")

    return {
        "schemaVersion": 1,
        "diagnosticType": "production_catalog_audit",
        "generatedAtUtc": generated_at,
        "targetCollections": list(collections),
        "collectionsListRequest": {
            "pages": list_pages,
            "totalCollectionsReturned": len(list_items),
            "allCollectionNames": sorted(listed_by_name.keys()),
            "error": list_error,
        },
        "collections": collection_reports,
        "malikHadith1Probe": malik_probe,
        "requestsUsedSession": client.total_requests_session,
    }


def render_markdown_summary(report: Dict[str, Any]) -> str:
    """Renders a concise combined Markdown summary without any secrets."""
    lines = [
        "# Sunnah.com Production API Catalog Diagnostic",
        "",
        f"- Generated (UTC): `{report.get('generatedAtUtc')}`",
        f"- API requests used: `{report.get('requestsUsedSession')}`",
        f"- Collections returned by `GET /v1/collections`: `{report['collectionsListRequest']['totalCollectionsReturned']}`",
    ]
    list_err = report["collectionsListRequest"].get("error")
    if list_err:
        lines.append(f"- `/v1/collections` error: `{list_err}`")

    lines.extend(
        [
            "",
            "| Collection | In `/collections` | Detail HTTP | Live `totalAvailableHadith` | Snapshot `totalAvailableHadith` | Status | Books HTTP | Live Books | Snapshot Match | Canonical Match |",
            "|---|---|---:|---:|---:|---|---:|---:|---|---|",
        ]
    )

    for slug in report["targetCollections"]:
        entry = report["collections"][slug]
        comp = entry["comparison"]
        detail_http = entry["collectionDetailRequest"].get("httpStatus")
        books_pages = entry["booksRequests"]["pages"]
        books_http = books_pages[0].get("httpStatus") if books_pages else None
        live_book_count = entry["booksRequests"]["liveBookCount"]
        lines.append(
            f"| `{slug}` | `{entry['existsInCollectionsList']}` | `{detail_http}` "
            f"| `{comp['liveTotalAvailableHadith']}` | `{comp['snapshotTotalAvailableHadith']}` "
            f"| `{comp['availableHadithComparison']}` | `{books_http}` | `{live_book_count}` "
            f"| `{comp['bookNumbersMatchSnapshot']}` | `{comp['bookNumbersMatchCanonical']}` |"
        )

    probe = report.get("malikHadith1Probe")
    if isinstance(probe, dict):
        lines.extend(
            [
                "",
                "## Single Hadith Probe (`GET /v1/collections/malik/hadiths/1`)",
                "",
                f"- URL: `{probe.get('requestUrl')}`",
                f"- HTTP status: `{probe.get('httpStatus')}`",
                f"- Content-Type: `{probe.get('contentType')}`",
                f"- Body length: `{probe.get('bodyLength')}` bytes",
                f"- Top-level keys: `{probe.get('topLevelKeys')}`",
                f"- Valid hadith returned: `{probe.get('validHadithReturned')}`",
            ]
        )

    lines.append("")
    return "\n".join(lines)


def parse_args(argv: Optional[List[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Read-only production API v1 catalog audit for the 5 incomplete collections."
    )
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=Path("tools/sunnah_sync/diagnostics"),
        help="Directory to write catalog_report.json and catalog_summary.md.",
    )
    parser.add_argument(
        "--snapshot-dir",
        type=Path,
        default=DEFAULT_SNAPSHOT_DIR,
        help="Read-only path to the verified 2027.01.01 snapshot parts.",
    )
    parser.add_argument("--max-rps", type=float, default=DEFAULT_MAX_RPS)
    parser.add_argument("--max-daily-requests", type=int, default=DEFAULT_DAILY_CAP)
    parser.add_argument("--page-limit", type=int, default=MAX_PAGE_LIMIT)
    return parser.parse_args(argv)


def main(argv: Optional[List[str]] = None) -> int:
    args = parse_args(argv)
    client = SunnahApiClient(
        max_rps=args.max_rps,
        daily_cap=args.max_daily_requests,
    )
    report = diagnose_catalog(
        client=client,
        collections=TARGET_COLLECTIONS,
        page_limit=args.page_limit,
        snapshot_dir=args.snapshot_dir,
    )
    report_path = args.output_dir / "catalog_report.json"
    summary_path = args.output_dir / "catalog_summary.md"
    _write_text_atomic(report_path, json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    summary_md = render_markdown_summary(report)
    _write_text_atomic(summary_path, summary_md)
    print(summary_md)
    print(f"Wrote combined report to {report_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
