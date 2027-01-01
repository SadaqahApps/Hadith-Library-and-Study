"""Resumable hierarchical Sunnah.com API v1 snapshot acquirer.

Traverses Collection -> Book -> Chapter -> Hadith exclusively so global
/hadiths MAX_OFFSET errors are never encountered. Raw API responses are stored
immutably per run under <output_dir>/raw_snapshots/<snapshot_id>/.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional, Set

try:
    from .sunnah_client import (
        DEFAULT_DAILY_CAP,
        DEFAULT_MAX_RPS,
        MAX_PAGE_LIMIT,
        SunnahApiClient,
    )
except ImportError:
    from sunnah_client import (  # type: ignore
        DEFAULT_DAILY_CAP,
        DEFAULT_MAX_RPS,
        MAX_PAGE_LIMIT,
        SunnahApiClient,
    )


def utc_now_iso() -> str:
    return dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat()


def _safe_filename(raw: str) -> str:
    return "".join(ch if ch.isalnum() or ch in ("-", "_", ".") else "_" for ch in raw)


def _write_json_atomic(path: Path, payload: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    tmp.replace(path)


def _load_checkpoint(path: Path) -> Dict[str, Any]:
    if not path.exists():
        return {
            "schemaVersion": 1,
            "snapshotId": None,
            "completedCollections": [],
            "books": {},
        }
    return json.loads(path.read_text(encoding="utf-8"))


def sync_collections(
    client: SunnahApiClient,
    snapshot_dir: Path,
    checkpoint_path: Path,
    collection_filter: Optional[Set[str]] = None,
    dry_run: bool = False,
    page_limit: int = MAX_PAGE_LIMIT,
) -> Dict[str, Any]:
    """Acquires immutable raw API snapshots with resumable checkpoints."""
    checkpoint = _load_checkpoint(checkpoint_path)
    snapshot_id = checkpoint.get("snapshotId") or snapshot_dir.name
    checkpoint["snapshotId"] = snapshot_id

    snapshot_dir.mkdir(parents=True, exist_ok=True)
    started_at = utc_now_iso()

    collections_path = snapshot_dir / "collections.json"
    if collections_path.exists():
        all_collections = json.loads(collections_path.read_text(encoding="utf-8"))["data"]
    else:
        all_collections = client.list_collections(limit=page_limit)
        if not dry_run:
            _write_json_atomic(
                collections_path,
                {"fetchedAtUtc": started_at, "source": "https://api.sunnah.com/v1/collections", "data": all_collections},
            )

    selected_collections = [
        c for c in all_collections if not collection_filter or c.get("name") in collection_filter
    ]

    summary: Dict[str, Any] = {
        "snapshotId": snapshot_id,
        "startedAtUtc": started_at,
        "dryRun": dry_run,
        "selectedCollections": [c.get("name") for c in selected_collections],
        "counts": {
            "collections": len(selected_collections),
            "books": 0,
            "chapters": 0,
            "hadiths": 0,
        },
        "warnings": [],
    }

    if dry_run:
        summary["finishedAtUtc"] = utc_now_iso()
        summary["requestsUsedSession"] = client.total_requests_session
        return summary

    completed_collections: Set[str] = set(checkpoint.get("completedCollections", []))
    books_state: Dict[str, Any] = checkpoint.setdefault("books", {})

    for col in selected_collections:
        col_name = str(col.get("name", "")).strip()
        if not col_name:
            summary["warnings"].append("Encountered collection record with empty name; skipped.")
            continue

        col_dir = snapshot_dir / "collections" / _safe_filename(col_name)
        meta_path = col_dir / "collection.json"
        if not meta_path.exists():
            _write_json_atomic(
                meta_path,
                {
                    "fetchedAtUtc": utc_now_iso(),
                    "source": f"https://api.sunnah.com/v1/collections/{col_name}",
                    "data": col,
                },
            )

        if col_name in completed_collections and (col_dir / "books.json").exists():
            books = json.loads((col_dir / "books.json").read_text(encoding="utf-8"))["data"]
            summary["counts"]["books"] += len(books)
            for book in books:
                bnum = str(book.get("bookNumber", ""))
                bdir = col_dir / "books" / _safe_filename(bnum)
                if (bdir / "chapters.json").exists():
                    summary["counts"]["chapters"] += len(
                        json.loads((bdir / "chapters.json").read_text(encoding="utf-8"))["data"]
                    )
                if (bdir / "hadiths.json").exists():
                    summary["counts"]["hadiths"] += len(
                        json.loads((bdir / "hadiths.json").read_text(encoding="utf-8"))["data"]
                    )
            continue

        has_books = bool(col.get("hasBooks", True))
        has_chapters = bool(col.get("hasChapters", True))

        books_path = col_dir / "books.json"
        if books_path.exists():
            books = json.loads(books_path.read_text(encoding="utf-8"))["data"]
        elif has_books:
            books = client.list_books(col_name, limit=page_limit)
            _write_json_atomic(
                books_path,
                {
                    "fetchedAtUtc": utc_now_iso(),
                    "source": f"https://api.sunnah.com/v1/collections/{col_name}/books",
                    "data": books,
                },
            )
        else:
            books = []
            _write_json_atomic(
                books_path,
                {
                    "fetchedAtUtc": utc_now_iso(),
                    "source": f"https://api.sunnah.com/v1/collections/{col_name}/books",
                    "data": books,
                    "note": "Collection reports hasBooks=false; no books fetched.",
                },
            )

        summary["counts"]["books"] += len(books)

        for book in books:
            raw_book_num = str(book.get("bookNumber", ""))
            book_key = f"{col_name}:{raw_book_num}"
            book_dir = col_dir / "books" / _safe_filename(raw_book_num)
            book_state = books_state.setdefault(
                book_key,
                {"chaptersDone": False, "hadithsDone": False, "nextPage": 1},
            )

            chapters_path = book_dir / "chapters.json"
            if book_state.get("chaptersDone") and chapters_path.exists():
                chapters = json.loads(chapters_path.read_text(encoding="utf-8"))["data"]
            elif has_chapters:
                chapters = client.list_chapters(col_name, raw_book_num, limit=page_limit)
                _write_json_atomic(
                    chapters_path,
                    {
                        "fetchedAtUtc": utc_now_iso(),
                        "source": f"https://api.sunnah.com/v1/collections/{col_name}/books/{raw_book_num}/chapters",
                        "data": chapters,
                    },
                )
                book_state["chaptersDone"] = True
                _write_json_atomic(checkpoint_path, checkpoint)
            else:
                chapters = []
                _write_json_atomic(
                    chapters_path,
                    {
                        "fetchedAtUtc": utc_now_iso(),
                        "source": f"https://api.sunnah.com/v1/collections/{col_name}/books/{raw_book_num}/chapters",
                        "data": chapters,
                        "note": "Collection reports hasChapters=false; preserved as chapterless book.",
                    },
                )
                book_state["chaptersDone"] = True
                _write_json_atomic(checkpoint_path, checkpoint)

            summary["counts"]["chapters"] += len(chapters)

            hadiths_path = book_dir / "hadiths.json"
            pages_dir = book_dir / "pages"
            if book_state.get("hadithsDone") and hadiths_path.exists():
                existing_hadiths = json.loads(hadiths_path.read_text(encoding="utf-8"))["data"]
                summary["counts"]["hadiths"] += len(existing_hadiths)
                continue

            next_page = int(book_state.get("nextPage", 1))
            while True:
                page_path = pages_dir / f"page_{next_page:04d}.json"
                if page_path.exists():
                    payload = json.loads(page_path.read_text(encoding="utf-8"))["payload"]
                else:
                    payload = client.fetch_book_hadiths_page(
                        col_name, raw_book_num, page=next_page, limit=page_limit
                    )
                    _write_json_atomic(
                        page_path,
                        {
                            "fetchedAtUtc": utc_now_iso(),
                            "source": f"https://api.sunnah.com/v1/collections/{col_name}/books/{raw_book_num}/hadiths?page={next_page}&limit={page_limit}",
                            "payload": payload,
                        },
                    )

                page_items = payload.get("data", [])
                api_next = payload.get("next")
                if not api_next or not page_items:
                    break
                next_page = int(api_next)
                book_state["nextPage"] = next_page
                _write_json_atomic(checkpoint_path, checkpoint)

            # Assemble immutable book hadiths file from ordered raw page files.
            assembled: List[Dict[str, Any]] = []
            if pages_dir.exists():
                for pf in sorted(pages_dir.glob("page_*.json")):
                    pf_data = json.loads(pf.read_text(encoding="utf-8"))["payload"].get("data", [])
                    assembled.extend(pf_data)

            _write_json_atomic(
                hadiths_path,
                {
                    "fetchedAtUtc": utc_now_iso(),
                    "source": f"https://api.sunnah.com/v1/collections/{col_name}/books/{raw_book_num}/hadiths",
                    "data": assembled,
                },
            )
            book_state["hadithsDone"] = True
            _write_json_atomic(checkpoint_path, checkpoint)
            summary["counts"]["hadiths"] += len(assembled)

        completed_collections.add(col_name)
        checkpoint["completedCollections"] = sorted(completed_collections)
        _write_json_atomic(checkpoint_path, checkpoint)

    summary["finishedAtUtc"] = utc_now_iso()
    summary["requestsUsedSession"] = client.total_requests_session
    _write_json_atomic(snapshot_dir / "snapshot_meta.json", summary)
    return summary


def parse_args(argv: Optional[List[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Acquire immutable Sunnah.com API v1 snapshots.")
    parser.add_argument(
        "--snapshot-dir",
        type=Path,
        required=True,
        help="Target directory for this immutable raw API snapshot run.",
    )
    parser.add_argument(
        "--state-dir",
        type=Path,
        default=Path("tools/sunnah_sync/state"),
        help="Directory for resumable checkpoint and daily request counter files.",
    )
    parser.add_argument(
        "--collections",
        type=str,
        default="",
        help="Optional comma-separated collection slugs (e.g. bukhari,muslim).",
    )
    parser.add_argument("--max-rps", type=float, default=DEFAULT_MAX_RPS)
    parser.add_argument("--max-daily-requests", type=int, default=DEFAULT_DAILY_CAP)
    parser.add_argument("--page-limit", type=int, default=MAX_PAGE_LIMIT)
    parser.add_argument("--dry-run", action="store_true")
    return parser.parse_args(argv)


def main(argv: Optional[List[str]] = None) -> int:
    args = parse_args(argv)
    filter_set = {
        part.strip() for part in args.collections.split(",") if part.strip()
    } or None

    usage_file = args.state_dir / "daily_usage.json"
    checkpoint_path = args.state_dir / "checkpoint.json"
    client = SunnahApiClient(
        max_rps=args.max_rps,
        daily_cap=args.max_daily_requests,
        usage_file=usage_file,
    )
    summary = sync_collections(
        client=client,
        snapshot_dir=args.snapshot_dir,
        checkpoint_path=checkpoint_path,
        collection_filter=filter_set,
        dry_run=args.dry_run,
        page_limit=args.page_limit,
    )
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
