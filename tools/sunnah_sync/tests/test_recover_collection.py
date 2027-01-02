"""Unit tests for Stage 1 official Sunnah.com API v1 targeted recovery."""

from __future__ import annotations

import gzip
import json
import sys
import tempfile
import unittest
from pathlib import Path
from typing import Dict, List, Tuple

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from recover_collection import recover_collection  # noqa: E402
from sunnah_client import SunnahApiClient  # noqa: E402


class FakeClock:
    def __init__(self) -> None:
        self.t = 100.0

    def monotonic(self) -> float:
        return self.t

    def sleep(self, seconds: float) -> None:
        self.t += seconds


def _malik_meta(total: int = 3, available: int = 3) -> Dict:
    return {
        "data": {
            "name": "malik",
            "hasBooks": "yes",
            "hasChapters": "yes",
            "collection": [
                {"lang": "en", "title": "Muwatta Malik", "shortIntro": "Compiled by Imam Malik."},
                {"lang": "ar", "title": "موطأ مالك", "shortIntro": "موطأ الإمام مالك"},
            ],
            "totalHadith": total,
            "totalAvailableHadith": available,
        }
    }


def _make_hadith(hnum: str, en_urn: int, ar_urn: int, ch_id: str = "1.00") -> Dict:
    return {
        "collection": "malik",
        "bookNumber": "1",
        "chapterId": ch_id,
        "hadithNumber": hnum,
        "hadith": [
            {
                "lang": "en",
                "urn": en_urn,
                "body": f"<p>English text {hnum}.</p>",
                "grades": [{"graded_by": "Darussalam", "grade": "Sahih"}],
            },
            {
                "lang": "ar",
                "urn": ar_urn,
                "body": f"<p>النص العربي {hnum}.</p>",
                "grades": [],
            },
        ],
    }


class RecoverCollectionTests(unittest.TestCase):
    def test_malik_empty_books_endpoint_triggers_canonical_book_iteration_and_pagination(self) -> None:
        calls: List[str] = []
        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/malik": (200, _malik_meta(total=3, available=3)),
            "/v1/collections/malik/books?page=1&limit=2": (
                200,
                {"data": [], "total": 0, "limit": 2, "previous": None, "next": None},
            ),
            "/v1/collections/malik/books/1": (
                200,
                {
                    "data": {
                        "bookNumber": "1",
                        "book": [
                            {"lang": "en", "name": "The Times of Prayer"},
                            {"lang": "ar", "name": "كتاب وقوت الصلاة"},
                        ],
                        "hadithStartNumber": 1,
                        "hadithEndNumber": 3,
                        "numberOfHadith": 3,
                    }
                },
            ),
            "/v1/collections/malik/books/1/chapters?page=1&limit=2": (
                200,
                {
                    "data": [
                        {
                            "chapterId": "1.00",
                            "chapter": [
                                {"lang": "en", "chapterNumber": "1", "chapterTitle": "Times of Prayer"},
                                {"lang": "ar", "chapterNumber": "1", "chapterTitle": "باب وقوت الصلاة"},
                            ],
                        }
                    ],
                    "total": 1,
                    "limit": 2,
                    "previous": None,
                    "next": None,
                },
            ),
            "/v1/collections/malik/books/1/hadiths?page=1&limit=2": (
                200,
                {
                    "data": [
                        _make_hadith("1", 500010, 400010),
                        _make_hadith("2a", 500020, 400020),
                    ],
                    "total": 3,
                    "limit": 2,
                    "previous": None,
                    "next": 2,
                },
            ),
            "/v1/collections/malik/books/1/hadiths?page=2&limit=2": (
                200,
                {
                    "data": [_make_hadith("2, 3", 500030, 400030)],
                    "total": 3,
                    "limit": 2,
                    "previous": 1,
                    "next": None,
                },
            ),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            calls.append(path)
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="dummy-recovery-test-secret",
            http_get=fake_get,
            sleep_fn=clock.sleep,
            monotonic_fn=clock.monotonic,
        )

        with tempfile.TemporaryDirectory() as tmpdir:
            out_root = Path(tmpdir) / "recovery"
            asset_dir = Path(tmpdir) / "assets" / "sunnah" / "recovery"
            report = recover_collection(
                client=client,
                collection_slug="malik",
                source_version="2027.01.02-recovery",
                output_dir=out_root,
                book_numbers_override=["1"],
                page_limit=2,
                install_android_asset_dir=asset_dir,
            )

            self.assertEqual(report["status"], "PASS")
            self.assertEqual(report["retrievalMode"], "canonical_book_iteration")
            self.assertEqual(report["counts"]["hadiths"], 3)
            self.assertEqual(report["counts"]["chapters"], 1)
            self.assertEqual(report["counts"]["grades"], 3)
            self.assertEqual(report["deltaVsAvailable"], 0)
            self.assertEqual(report["duplicateEnglishUrnCount"], 0)
            self.assertEqual(report["duplicateArabicUrnCount"], 0)

            bundle_text = Path(report["artifacts"]["bundleJson"]).read_text(encoding="utf-8")
            self.assertNotIn("dummy-recovery-test-secret", bundle_text)
            bundle = json.loads(bundle_text)
            self.assertEqual(bundle["format"], "sunnah_bundle")
            h_list = bundle["collections"][0]["books"][0]["hadiths"]
            self.assertEqual([h["hadithNumber"] for h in h_list], ["1", "2a", "2, 3"])
            self.assertEqual([h["englishUrn"] for h in h_list], [500010, 500020, 500030])
            self.assertEqual([h["arabicUrn"] for h in h_list], [400010, 400020, 400030])

            # Staged Android recovery asset matches manifest checksum and decompresses cleanly.
            manifest = json.loads((asset_dir / "manifest.json").read_text(encoding="utf-8"))
            self.assertEqual(len(manifest["patches"]), 1)
            gz_file = asset_dir / manifest["patches"][0]["bundleFile"]
            self.assertTrue(gz_file.exists())
            self.assertEqual(json.loads(gzip.decompress(gz_file.read_bytes()))["format"], "sunnah_bundle")

    def test_duplicate_urn_fails_validation_and_blocks_asset_staging(self) -> None:
        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/malik": (200, _malik_meta(total=2, available=2)),
            "/v1/collections/malik/books?page=1&limit=100": (
                200,
                {"data": [], "total": 0, "limit": 100, "previous": None, "next": None},
            ),
            "/v1/collections/malik/books/1": (
                200,
                {"data": {"bookNumber": "1", "book": [{"lang": "en", "name": "Times"}]}},
            ),
            "/v1/collections/malik/books/1/chapters?page=1&limit=100": (
                200,
                {"data": [], "total": 0, "limit": 100, "previous": None, "next": None},
            ),
            "/v1/collections/malik/books/1/hadiths?page=1&limit=100": (
                200,
                {
                    "data": [
                        _make_hadith("1", 500010, 400010),
                        _make_hadith("2", 500010, 400020),  # Duplicate englishUrn
                    ],
                    "total": 2,
                    "limit": 100,
                    "previous": None,
                    "next": None,
                },
            ),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="dummy-key-dup-test",
            http_get=fake_get,
            sleep_fn=clock.sleep,
            monotonic_fn=clock.monotonic,
        )

        with tempfile.TemporaryDirectory() as tmpdir:
            asset_dir = Path(tmpdir) / "assets" / "sunnah" / "recovery"
            report = recover_collection(
                client=client,
                collection_slug="malik",
                source_version="2027.01.02-recovery",
                output_dir=Path(tmpdir) / "recovery",
                book_numbers_override=["1"],
                install_android_asset_dir=asset_dir,
            )
            self.assertEqual(report["status"], "FAIL")
            self.assertEqual(report["duplicateEnglishUrnCount"], 1)
            self.assertFalse((asset_dir / "manifest.json").exists())

    def test_unretrievable_book_is_reported_without_fabricating_records(self) -> None:
        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/malik": (200, _malik_meta(total=2, available=2)),
            "/v1/collections/malik/books?page=1&limit=100": (
                200,
                {"data": [], "total": 0, "limit": 100, "previous": None, "next": None},
            ),
            "/v1/collections/malik/books/1": (
                200,
                {"data": {"bookNumber": "1", "book": [{"lang": "en", "name": "Times"}]}},
            ),
            "/v1/collections/malik/books/1/chapters?page=1&limit=100": (
                200,
                {"data": [], "total": 0, "limit": 100, "previous": None, "next": None},
            ),
            "/v1/collections/malik/books/1/hadiths?page=1&limit=100": (
                200,
                {"data": [_make_hadith("1", 500010, 400010)], "total": 1, "next": None},
            ),
            "/v1/collections/malik/books/2": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/2/chapters?page=1&limit=100": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/2/hadiths?page=1&limit=100": (404, {"message": "Not Found"}),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="dummy-key-404-test",
            http_get=fake_get,
            sleep_fn=clock.sleep,
            monotonic_fn=clock.monotonic,
        )

        with tempfile.TemporaryDirectory() as tmpdir:
            report = recover_collection(
                client=client,
                collection_slug="malik",
                source_version="2027.01.02-recovery",
                output_dir=Path(tmpdir) / "recovery",
                book_numbers_override=["1", "2"],
            )
            self.assertEqual(report["status"], "PARTIAL")
            self.assertEqual(report["counts"]["hadiths"], 1)
            self.assertEqual(report["deltaVsAvailable"], -1)
            self.assertTrue(any(e["bookNumber"] == "2" and e["stage"] == "list_hadiths" for e in report["bookErrors"]))


if __name__ == "__main__":
    unittest.main()
