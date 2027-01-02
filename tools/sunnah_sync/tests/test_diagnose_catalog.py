"""Unit tests for the read-only combined production catalog diagnostic."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path
from typing import Dict, List, Tuple

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from diagnose_catalog import (  # noqa: E402
    TARGET_COLLECTIONS,
    diagnose_catalog,
    probe_single_hadith,
    render_markdown_summary,
)
from sunnah_client import SunnahApiClient  # noqa: E402


class FakeClock:
    def __init__(self) -> None:
        self.t = 10.0

    def monotonic(self) -> float:
        return self.t

    def sleep(self, seconds: float) -> None:
        self.t += seconds


def _col_obj(name: str, total: int, available: int, has_books: str = "yes") -> Dict:
    return {
        "name": name,
        "hasBooks": has_books,
        "hasChapters": "yes",
        "collection": [{"lang": "en", "title": name.title()}],
        "totalHadith": total,
        "totalAvailableHadith": available,
    }


class DiagnoseCatalogTests(unittest.TestCase):
    def test_combined_five_collection_diagnostic_pagination_comparison_and_redaction(self) -> None:
        observed_urls: List[str] = []
        fixtures: Dict[str, Tuple[int, Dict[str, str], str]] = {
            "/v1/collections?page=1&limit=2": (
                200,
                {"Content-Type": "application/json"},
                json.dumps(
                    {
                        "data": [
                            _col_obj("malik", 1973, 1973),
                            _col_obj("bulugh", 1582, 1767),
                        ],
                        "total": 4,
                        "limit": 2,
                        "previous": None,
                        "next": 2,
                    }
                ),
            ),
            "/v1/collections?page=2&limit=2": (
                200,
                {"Content-Type": "application/json"},
                json.dumps(
                    {
                        "data": [
                            _col_obj("mishkat", 6285, 5000),  # contradicts 5319
                            _col_obj("adab", 1322, 1326),
                        ],
                        "total": 4,
                        "limit": 2,
                        "previous": 1,
                        "next": None,
                    }
                ),
            ),
            "/v1/collections/malik": (
                200,
                {"Content-Type": "application/json"},
                json.dumps({"data": _col_obj("malik", 1973, 1973)}),
            ),
            "/v1/collections/malik/books?page=1&limit=2": (
                200,
                {"Content-Type": "application/json"},
                json.dumps({"data": [], "total": 0, "limit": 2, "previous": None, "next": None}),
            ),
            "/v1/collections/bulugh": (
                200,
                {"Content-Type": "application/json"},
                json.dumps({"data": _col_obj("bulugh", 1582, 1767)}),
            ),
            "/v1/collections/bulugh/books?page=1&limit=2": (
                200,
                {"Content-Type": "application/json"},
                json.dumps(
                    {
                        "data": [{"bookNumber": "1"}, {"bookNumber": "2"}],
                        "total": 3,
                        "limit": 2,
                        "previous": None,
                        "next": 2,
                    }
                ),
            ),
            "/v1/collections/bulugh/books?page=2&limit=2": (
                200,
                {"Content-Type": "application/json"},
                json.dumps(
                    {
                        "data": [{"bookNumber": "3"}],
                        "total": 3,
                        "limit": 2,
                        "previous": 1,
                        "next": None,
                    }
                ),
            ),
            "/v1/collections/mishkat": (
                200,
                {"Content-Type": "application/json"},
                json.dumps({"data": _col_obj("mishkat", 6285, 5000)}),
            ),
            "/v1/collections/mishkat/books?page=1&limit=2": (
                200,
                {"Content-Type": "application/json"},
                json.dumps(
                    {
                        "data": [{"bookNumber": "1"}, {"bookNumber": "introduction"}],
                        "total": 2,
                        "limit": 2,
                        "previous": None,
                        "next": None,
                    }
                ),
            ),
            "/v1/collections/adab": (
                200,
                {"Content-Type": "application/json"},
                json.dumps({"data": _col_obj("adab", 1322, 1326)}),
            ),
            "/v1/collections/adab/books?page=1&limit=2": (
                200,
                {"Content-Type": "application/json"},
                json.dumps(
                    {
                        "data": [{"bookNumber": "1"}, {"bookNumber": "2"}],
                        "total": 2,
                        "limit": 2,
                        "previous": None,
                        "next": None,
                    }
                ),
            ),
            # Simulate thulathiyyat returning 404 on detail and 403 on books without aborting run.
            "/v1/collections/thulathiyyat": (
                404,
                {"Content-Type": "application/json"},
                json.dumps({"message": "Not Found"}),
            ),
            "/v1/collections/thulathiyyat/books?page=1&limit=2": (
                403,
                {"Content-Type": "application/json"},
                json.dumps({"message": "Forbidden"}),
            ),
            "/v1/collections/malik/hadiths/1": (
                404,
                {"Content-Type": "application/json"},
                json.dumps({"message": "Not Found"}),
            ),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            observed_urls.append(url)
            self.assertEqual(headers.get("X-API-Key"), "diag-combined-secret")
            self.assertTrue(url.startswith("https://api.sunnah.com/v1/"))
            path = url.replace("https://api.sunnah.com", "")
            return fixtures[path]

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="diag-combined-secret",
            http_get=fake_get,
            sleep_fn=clock.sleep,
            monotonic_fn=clock.monotonic,
        )

        with tempfile.TemporaryDirectory() as tmpdir:
            snap_dir = Path(tmpdir) / "snapshot"
            snap_dir.mkdir()
            (snap_dir / "sunnah_bundle_2027.01.01.part001of001.json").write_text(
                json.dumps(
                    {
                        "collections": [
                            {"slug": "malik", "books": []},
                            {"slug": "bulugh", "books": [{"bookNumber": "1"}, {"bookNumber": "3"}]},
                            {"slug": "mishkat", "books": [{"bookNumber": "1"}, {"bookNumber": "introduction"}]},
                            {"slug": "adab", "books": [{"bookNumber": "1"}, {"bookNumber": "2"}]},
                            {"slug": "thulathiyyat", "books": [{"bookNumber": "3"}]},
                        ]
                    }
                ),
                encoding="utf-8",
            )

            report = diagnose_catalog(
                client=client,
                collections=TARGET_COLLECTIONS,
                page_limit=2,
                snapshot_dir=snap_dir,
            )

            # Verify only the single documented probe /v1/collections/malik/hadiths/1 was hit.
            hadith_urls = [u for u in observed_urls if "/hadiths" in u]
            self.assertEqual(hadith_urls, ["https://api.sunnah.com/v1/collections/malik/hadiths/1"])
            self.assertEqual(report["malikHadith1Probe"]["httpStatus"], 404)
            self.assertFalse(report["malikHadith1Probe"]["validHadithReturned"])

            # Verify /v1/collections pagination metadata.
            list_req = report["collectionsListRequest"]
            self.assertEqual(len(list_req["pages"]), 2)
            self.assertEqual(list_req["totalCollectionsReturned"], 4)
            self.assertEqual(list_req["pages"][0]["httpStatus"], 200)
            self.assertEqual(list_req["pages"][0]["contentType"], "application/json")
            self.assertGreater(list_req["pages"][0]["bodyLength"], 0)
            self.assertEqual(
                list_req["pages"][0]["topLevelKeys"],
                ["data", "limit", "next", "previous", "total"],
            )
            self.assertEqual(list_req["pages"][0]["pagination"]["next"], 2)

            # Malik: exists, 0 active books, contradicts canonical 1..61, supports 1973.
            malik = report["collections"]["malik"]
            self.assertTrue(malik["existsInProductionApi"])
            self.assertFalse(malik["hasActiveBooks"])
            self.assertEqual(malik["comparison"]["availableHadithComparison"], "supports")
            self.assertFalse(malik["comparison"]["bookNumbersMatchCanonical"])
            self.assertEqual(len(malik["comparison"]["bookNumbersOnlyInCanonical"]), 61)
            self.assertTrue(malik["comparison"]["bookNumbersMatchSnapshot"])

            # Bulugh: paginated books (1, 2, 3) vs snapshot (1, 3) -> onlyInLive = ["2"].
            bulugh = report["collections"]["bulugh"]
            self.assertTrue(bulugh["hasActiveBooks"])
            self.assertEqual(len(bulugh["booksRequests"]["pages"]), 2)
            self.assertEqual(bulugh["booksRequests"]["liveBookNumbers"], ["1", "2", "3"])
            self.assertFalse(bulugh["comparison"]["bookNumbersMatchSnapshot"])
            self.assertEqual(bulugh["comparison"]["bookNumbersOnlyInLiveVsSnapshot"], ["2"])
            self.assertEqual(bulugh["comparison"]["availableHadithComparison"], "supports")

            # Mishkat: live 5000 vs snapshot 5319 -> contradicts (-319), books match snapshot.
            mishkat = report["collections"]["mishkat"]
            self.assertEqual(mishkat["comparison"]["availableHadithComparison"], "contradicts")
            self.assertEqual(mishkat["comparison"]["availableHadithDelta"], -319)
            self.assertTrue(mishkat["comparison"]["bookNumbersMatchSnapshot"])

            # Adab: supports and books match snapshot.
            adab = report["collections"]["adab"]
            self.assertEqual(adab["comparison"]["availableHadithComparison"], "supports")
            self.assertTrue(adab["comparison"]["bookNumbersMatchSnapshot"])

            # Thulathiyyat: missing from list, 404 detail, 403 books -> indeterminate, no crash.
            thu = report["collections"]["thulathiyyat"]
            self.assertFalse(thu["existsInProductionApi"])
            self.assertFalse(thu["existsInCollectionsList"])
            self.assertFalse(thu["existsInCollectionEndpoint"])
            self.assertFalse(thu["hasActiveBooks"])
            self.assertEqual(thu["collectionDetailRequest"]["httpStatus"], 404)
            self.assertEqual(thu["booksRequests"]["pages"][0]["httpStatus"], 403)
            self.assertEqual(thu["comparison"]["availableHadithComparison"], "indeterminate")
            self.assertIsNone(thu["comparison"]["bookNumbersMatchSnapshot"])

            # Secret must never appear in serialized report or markdown summary.
            summary_md = render_markdown_summary(report)
            self.assertNotIn("diag-combined-secret", json.dumps(report))
            self.assertNotIn("diag-combined-secret", summary_md)
            self.assertIn("`malik`", summary_md)
            self.assertIn("`thulathiyyat`", summary_md)
            self.assertIn("GET /v1/collections/malik/hadiths/1", summary_md)

    def test_probe_single_hadith_response_handling(self) -> None:
        valid_hadith = {
            "collection": "malik",
            "bookNumber": "1",
            "chapterId": "1.00",
            "hadithNumber": "1",
            "hadith": [
                {"lang": "en", "urn": 500010, "body": "<p>Test English body.</p>"},
                {"lang": "ar", "urn": 400010, "body": "<p>نص عربي تجريبي</p>"},
            ],
        }
        wrong_col = dict(valid_hadith, collection="bukhari")

        cases = [
            (
                "wrapped_valid",
                200,
                {"Content-Type": "application/json; charset=utf-8"},
                json.dumps({"data": valid_hadith}),
                True,
                ["data"],
            ),
            (
                "top_level_valid",
                200,
                {"Content-Type": "application/json"},
                json.dumps(valid_hadith),
                True,
                ["bookNumber", "chapterId", "collection", "hadith", "hadithNumber"],
            ),
            (
                "http_200_empty_obj",
                200,
                {"Content-Type": "application/json"},
                json.dumps({}),
                False,
                [],
            ),
            (
                "http_200_message_only",
                200,
                {"Content-Type": "application/json"},
                json.dumps({"message": "Not Found"}),
                False,
                ["message"],
            ),
            (
                "http_200_non_object_list",
                200,
                {"Content-Type": "application/json"},
                json.dumps([]),
                False,
                [],
            ),
            (
                "http_200_collection_mismatch",
                200,
                {"Content-Type": "application/json"},
                json.dumps({"data": wrong_col}),
                False,
                ["data"],
            ),
            (
                "http_404_error",
                404,
                {"Content-Type": "application/json"},
                json.dumps({"message": "Hadith not found"}),
                False,
                [],
            ),
        ]

        for label, status, headers_out, body, expect_valid, expect_keys in cases:
            with self.subTest(case=label):
                def fake_get(
                    url: str,
                    headers: Dict[str, str],
                    timeout: float,
                    _status: int = status,
                    _headers_out: Dict[str, str] = headers_out,
                    _body: str = body,
                ) -> Tuple[int, Dict[str, str], str]:
                    self.assertEqual(url, "https://api.sunnah.com/v1/collections/malik/hadiths/1")
                    self.assertEqual(headers.get("X-API-Key"), "probe-secret-key")
                    return _status, _headers_out, _body

                clock = FakeClock()
                client = SunnahApiClient(
                    api_key="probe-secret-key",
                    http_get=fake_get,
                    sleep_fn=clock.sleep,
                    monotonic_fn=clock.monotonic,
                )
                result = probe_single_hadith(client, collection_slug="malik", hadith_number="1")
                self.assertEqual(result["requestUrl"], "https://api.sunnah.com/v1/collections/malik/hadiths/1")
                self.assertEqual(result["httpStatus"], status)
                self.assertEqual(result["validHadithReturned"], expect_valid)
                self.assertEqual(result["topLevelKeys"], expect_keys)
                if status == 200:
                    self.assertEqual(result["bodyLength"], len(body.encode("utf-8")))
                    self.assertEqual(result["contentType"], headers_out["Content-Type"])
                if expect_valid:
                    self.assertEqual(result["recordSummary"]["collection"], "malik")
                    self.assertEqual(result["recordSummary"]["hadithNumber"], "1")
                    self.assertEqual(result["recordSummary"]["languages"], ["ar", "en"])
                    self.assertEqual(result["recordSummary"]["urns"], {"ar": 400010, "en": 500010})
                    self.assertNotIn("responseExcerpt", result)
                else:
                    self.assertIsNone(result["recordSummary"])
                self.assertNotIn("probe-secret-key", json.dumps(result))


if __name__ == "__main__":
    unittest.main()
