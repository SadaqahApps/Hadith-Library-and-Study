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
            self.assertEqual(report["retrievalMode"], "canonical_book_hadiths")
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

    def test_catalog_and_workflow_match_all_29_verified_slugs(self) -> None:
        from recover_collection import SUPPORTED_COLLECTIONS, VERIFIED_2027_01_01_CATALOG

        repo_root = Path(__file__).resolve().parents[3]
        chunks_manifest = json.loads(
            (repo_root / "public/assets/aistudio/chunks_manifest_5a1879a6.json").read_text(encoding="utf-8")
        )
        manifest_slugs = sorted(chunks_manifest["collectionSlugs"])
        self.assertEqual(len(manifest_slugs), 29)
        self.assertEqual(list(SUPPORTED_COLLECTIONS), manifest_slugs)
        self.assertEqual(sorted(VERIFIED_2027_01_01_CATALOG.keys()), manifest_slugs)

        # Ensure workflow choice options match the exact 29 verified slugs.
        workflow_text = (repo_root / ".github/workflows/recover-sunnah-collection.yml").read_text(encoding="utf-8")
        in_collection_options = False
        workflow_slugs: List[str] = []
        for line in workflow_text.splitlines():
            stripped = line.strip()
            if stripped == "collection:":
                in_collection_options = True
                continue
            if in_collection_options and stripped == "patch_mode:":
                break
            if in_collection_options and stripped.startswith("- "):
                workflow_slugs.append(stripped[2:].strip())
        self.assertEqual(workflow_slugs, manifest_slugs)

    def test_rejects_unknown_collection_slug_and_invalid_patch_mode(self) -> None:
        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            raise AssertionError("Should not issue HTTP calls for invalid collection or patch mode")

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="dummy-key-invalid-slug",
            http_get=fake_get,
            sleep_fn=clock.sleep,
            monotonic_fn=clock.monotonic,
        )
        with tempfile.TemporaryDirectory() as tmpdir:
            with self.assertRaises(ValueError):
                recover_collection(client, "nonexistent", "2027.01.02-recovery", Path(tmpdir))
            with self.assertRaises(ValueError):
                recover_collection(client, "malik", "2027.01.02-bad", Path(tmpdir), patch_mode="overwrite")

    def test_partial_books_endpoint_discovers_missing_books_via_collection_hadiths_fallback(self) -> None:
        h1 = _make_hadith("1", 900001, 910001, ch_id="1.00")
        h1["collection"] = "bulugh"
        h1["bookNumber"] = "1"
        h2 = _make_hadith("2", 900002, 910002, ch_id="2.00")
        h2["collection"] = "bulugh"
        h2["bookNumber"] = "2"

        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/bulugh": (
                200,
                {
                    "data": {
                        "name": "bulugh",
                        "hasBooks": "yes",
                        "hasChapters": "yes",
                        "collection": [{"lang": "en", "title": "Bulugh al-Maram"}],
                        "totalHadith": 2,
                        "totalAvailableHadith": 2,
                    }
                },
            ),
            "/v1/collections/bulugh/books?page=1&limit=100": (
                200,
                {
                    "data": [{"bookNumber": "1", "book": [{"lang": "en", "name": "Purification"}], "numberOfHadith": 1}],
                    "total": 1,
                    "next": None,
                },
            ),
            "/v1/collections/bulugh/books/1/chapters?page=1&limit=100": (200, {"data": [], "total": 0, "next": None}),
            "/v1/collections/bulugh/books/1/hadiths?page=1&limit=100": (
                200,
                {"data": [h1], "total": 1, "next": None},
            ),
            "/v1/hadiths?collection=bulugh&page=1&limit=100": (
                200,
                {"data": [h1, h2], "total": 2, "next": None},
            ),
            "/v1/collections/bulugh/books/2": (
                200,
                {"data": {"bookNumber": "2", "book": [{"lang": "en", "name": "Prayer"}], "numberOfHadith": 1}},
            ),
            "/v1/collections/bulugh/books/2/chapters?page=1&limit=100": (200, {"data": [], "total": 0, "next": None}),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="dummy-key-fallback",
            http_get=fake_get,
            sleep_fn=clock.sleep,
            monotonic_fn=clock.monotonic,
        )
        with tempfile.TemporaryDirectory() as tmpdir:
            report = recover_collection(
                client=client,
                collection_slug="bulugh",
                source_version="2027.01.02-update",
                output_dir=Path(tmpdir) / "recovery",
                patch_mode="update",
            )
            self.assertEqual(report["status"], "PASS")
            self.assertTrue(report["usedCollectionFallback"])
            self.assertEqual(report["retrievalMode"], "books_index+collection_hadiths_fallback")
            self.assertEqual(report["patchMode"], "update")
            self.assertEqual(report["counts"]["books"], 2)
            self.assertEqual(report["counts"]["hadiths"], 2)
            self.assertEqual(report["duplicateEnglishUrnCount"], 0)
            manifest = json.loads(Path(report["artifacts"]["manifestJson"]).read_text(encoding="utf-8"))
            self.assertEqual(manifest["patchMode"], "update")

    def test_metadata_only_collection_reports_unavailable_without_fabricating_or_staging(self) -> None:
        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/abdurrazzaq": (
                200,
                {
                    "data": {
                        "name": "abdurrazzaq",
                        "hasBooks": "yes",
                        "hasChapters": "yes",
                        "collection": [{"lang": "en", "title": "Musannaf Abd al-Razzaq"}],
                        "totalHadith": 21958,
                        "totalAvailableHadith": 0,
                    }
                },
            ),
            "/v1/collections/abdurrazzaq/books?page=1&limit=100": (
                200,
                {"data": [], "total": 0, "next": None},
            ),
            "/v1/hadiths?collection=abdurrazzaq&page=1&limit=100": (404, {"message": "Not Found"}),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="dummy-key-meta-only",
            http_get=fake_get,
            sleep_fn=clock.sleep,
            monotonic_fn=clock.monotonic,
        )
        with tempfile.TemporaryDirectory() as tmpdir:
            asset_dir = Path(tmpdir) / "assets"
            report = recover_collection(
                client=client,
                collection_slug="abdurrazzaq",
                source_version="2027.01.02-recovery",
                output_dir=Path(tmpdir) / "recovery",
                install_android_asset_dir=asset_dir,
            )
            self.assertEqual(report["status"], "UNAVAILABLE_AT_SOURCE")
            self.assertEqual(report["counts"]["hadiths"], 0)
            self.assertTrue(Path(report["artifacts"]["reportJson"]).exists())
            self.assertNotIn("bundleGzbin", report["artifacts"])
            self.assertFalse((asset_dir / "manifest.json").exists())

    def test_chapterless_collection_succeeds_without_fetching_chapters_and_supports_correction_mode(self) -> None:
        h1 = _make_hadith("1", 700001, 710001, ch_id="0")
        h1["collection"] = "ahmad"
        h1["bookNumber"] = "1"
        calls: List[str] = []
        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/ahmad": (
                200,
                {
                    "data": {
                        "name": "ahmad",
                        "hasBooks": "yes",
                        "hasChapters": "no",
                        "collection": [{"lang": "en", "title": "Musnad Ahmad"}],
                        "totalHadith": 28199,
                        "totalAvailableHadith": 1,
                    }
                },
            ),
            "/v1/collections/ahmad/books?page=1&limit=100": (
                200,
                {
                    "data": [{"bookNumber": "1", "book": [{"lang": "en", "name": "Musnad Abu Bakr"}], "numberOfHadith": 1}],
                    "total": 1,
                    "next": None,
                },
            ),
            "/v1/collections/ahmad/books/1/hadiths?page=1&limit=100": (
                200,
                {"data": [h1], "total": 1, "next": None},
            ),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            calls.append(path)
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="dummy-key-ahmad",
            http_get=fake_get,
            sleep_fn=clock.sleep,
            monotonic_fn=clock.monotonic,
        )
        with tempfile.TemporaryDirectory() as tmpdir:
            report = recover_collection(
                client=client,
                collection_slug="ahmad",
                source_version="2027.01.02-correction",
                output_dir=Path(tmpdir) / "recovery",
                patch_mode="correction",
            )
            self.assertEqual(report["status"], "PASS")
            self.assertEqual(report["patchMode"], "correction")
            self.assertFalse(any("/chapters" in c for c in calls))
            bundle = json.loads(Path(report["artifacts"]["bundleJson"]).read_text(encoding="utf-8"))
            self.assertIn("correction", bundle["collections"][0]["books"][0]["hadiths"][0]["sourceProvenance"])

    def test_malik_recovers_via_documented_hadiths_endpoint_with_api_key_and_pagination(self) -> None:
        observed_requests: List[Tuple[str, Dict[str, str]]] = []
        h1 = _make_hadith("1", 500010, 400010, ch_id="1.00")
        h1["bookNumber"] = "1"
        h2 = _make_hadith("2", 500020, 400020, ch_id="2.00")
        h2["bookNumber"] = "2"

        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/malik": (200, _malik_meta(total=2, available=2)),
            "/v1/collections/malik/books?page=1&limit=1": (
                200,
                {"data": [], "total": 0, "limit": 1, "previous": None, "next": None},
            ),
            "/v1/collections/malik/books/1": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/1/chapters?page=1&limit=1": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/1/hadiths?page=1&limit=1": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/2": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/2/chapters?page=1&limit=1": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/2/hadiths?page=1&limit=1": (404, {"message": "Not Found"}),
            "/v1/hadiths?collection=malik&page=1&limit=1": (
                200,
                {"data": [h1], "total": 2, "limit": 1, "previous": None, "next": 2},
            ),
            "/v1/hadiths?collection=malik&page=2&limit=1": (
                200,
                {"data": [h2], "total": 2, "limit": 1, "previous": 1, "next": None},
            ),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            observed_requests.append((url, dict(headers)))
            self.assertTrue(url.startswith("https://api.sunnah.com/v1/"))
            self.assertNotIn("/collections/malik/hadiths", url)
            self.assertEqual(headers.get("X-API-Key"), "test-secret-header-value")
            path = url.replace("https://api.sunnah.com", "")
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="test-secret-header-value",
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
                page_limit=1,
            )

            self.assertEqual(report["status"], "PARTIAL")
            self.assertTrue(report["usedCollectionFallback"])
            self.assertEqual(report["retrievalMode"], "canonical_book_hadiths+collection_hadiths_fallback")
            self.assertEqual(report["counts"]["books"], 2)
            self.assertEqual(report["counts"]["hadiths"], 2)
            self.assertEqual(report["deltaVsAvailable"], 0)
            self.assertEqual(report["duplicateEnglishUrnCount"], 0)
            self.assertEqual(report["duplicateArabicUrnCount"], 0)

            # Confirm documented /v1/hadiths?collection=malik pagination was called AND
            # failed get_book/list_chapters for books 1 and 2 were NOT repeated unnecessarily.
            urls = [u for u, _ in observed_requests]
            self.assertIn("https://api.sunnah.com/v1/hadiths?collection=malik&page=1&limit=1", urls)
            self.assertIn("https://api.sunnah.com/v1/hadiths?collection=malik&page=2&limit=1", urls)
            self.assertEqual(urls.count("https://api.sunnah.com/v1/collections/malik/books/1"), 1)
            self.assertEqual(urls.count("https://api.sunnah.com/v1/collections/malik/books/2"), 1)

            # Secret key must never appear in report or bundle files.
            report_text = Path(report["artifacts"]["reportJson"]).read_text(encoding="utf-8")
            bundle_text = Path(report["artifacts"]["bundleJson"]).read_text(encoding="utf-8")
            self.assertNotIn("test-secret-header-value", report_text)
            self.assertNotIn("test-secret-header-value", bundle_text)

    def test_malik_fallback_http_403_is_recorded_without_crashing_or_fabricating(self) -> None:
        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            self.assertEqual(headers.get("X-API-Key"), "test-key")
            path = url.replace("https://api.sunnah.com", "")
            if path == "/v1/collections/malik":
                return 200, {}, json.dumps(_malik_meta(total=1973, available=1973))
            if path.startswith("/v1/collections/malik/books?"):
                return 200, {}, json.dumps({"data": [], "total": 0, "next": None})
            if path.startswith("/v1/hadiths?collection=malik"):
                return 403, {}, json.dumps({"message": "Forbidden"})
            return 404, {}, json.dumps({"message": "Not Found"})

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="test-key",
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
                book_numbers_override=["1"],
            )
            self.assertEqual(report["status"], "PARTIAL")
            self.assertEqual(report["counts"]["hadiths"], 0)
            self.assertEqual(report["deltaVsAvailable"], -1973)
            self.assertTrue(report["usedCollectionFallback"])
            self.assertTrue(report["collectionFallbackAttempted"])
            self.assertFalse(report["collectionFallbackSucceeded"])
            self.assertEqual(report["collectionFallbackHadithsAdded"], 0)
            self.assertEqual(report["bookHadithsHttp200Count"], 0)
            self.assertEqual(report["bookHadithsWithRecordsCount"], 0)
            self.assertEqual(report["bookHadithsEmptyCount"], 0)
            self.assertEqual(report["bookHadithsEndpointSucceededCount"], 0)
            self.assertEqual(report["bookHadithsEndpointFailedCount"], 1)
            self.assertEqual(report["bookMetaNotFoundCount"], 1)
            self.assertEqual(report["identityErrorCount"], 0)
            self.assertTrue(
                any(
                    e["stage"] == "collection_hadiths_fallback"
                    and e.get("httpStatus") == 403
                    and e.get("requestUrl")
                    == "https://api.sunnah.com/v1/hadiths?collection=malik&page=1&limit=100"
                    and "Forbidden" in e.get("responseExcerpt", "")
                    and "HTTP 403" in e["error"]
                    and "https://api.sunnah.com/v1/hadiths?collection=malik&page=1&limit=100" in e["error"]
                    and "test-key" not in e["error"]
                    and "test-key" not in e.get("responseExcerpt", "")
                    for e in report["bookErrors"]
                )
            )
            self.assertTrue(
                any(
                    e["stage"] == "list_hadiths"
                    and e.get("httpStatus") == 404
                    and e.get("requestUrl")
                    == "https://api.sunnah.com/v1/collections/malik/books/1/hadiths?page=1&limit=100"
                    and "Not Found" in e.get("responseExcerpt", "")
                    for e in report["bookErrors"]
                )
            )
            self.assertTrue(
                any(
                    e["stage"] == "get_book"
                    and e.get("httpStatus") == 404
                    and e.get("requestUrl")
                    == "https://api.sunnah.com/v1/collections/malik/books/1"
                    and "HTTP 404" in e["error"]
                    and "https://api.sunnah.com/v1/collections/malik/books/1" in e["error"]
                    for e in report["bookErrors"]
                )
            )

    def test_url_construction_retains_v1_prefix_for_book_and_hadith_requests(self) -> None:
        for base in ("https://api.sunnah.com/v1", "https://api.sunnah.com/v1/"):
            observed: List[Tuple[str, str]] = []

            def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
                observed.append((url, headers.get("X-API-Key", "")))
                return 200, {}, json.dumps({"data": [], "next": None})

            clock = FakeClock()
            client = SunnahApiClient(
                api_key="dummy-url-check-key",
                base_url=base,
                http_get=fake_get,
                sleep_fn=clock.sleep,
                monotonic_fn=clock.monotonic,
            )
            client.get_collection("malik")
            client.list_books("malik", limit=100)
            client.get_book("malik", "1")
            client.list_chapters("malik", "1", limit=100)
            client.fetch_book_hadiths_page("malik", "1", page=1, limit=100)
            client.fetch_collection_hadiths_page("malik", page=1, limit=100)
            client.fetch_collection_hadiths_page("malik", page=1, limit=100, book_number="1")

            self.assertEqual(
                [u for u, _ in observed],
                [
                    "https://api.sunnah.com/v1/collections/malik",
                    "https://api.sunnah.com/v1/collections/malik/books?page=1&limit=100",
                    "https://api.sunnah.com/v1/collections/malik/books/1",
                    "https://api.sunnah.com/v1/collections/malik/books/1/chapters?page=1&limit=100",
                    "https://api.sunnah.com/v1/collections/malik/books/1/hadiths?page=1&limit=100",
                    "https://api.sunnah.com/v1/hadiths?collection=malik&page=1&limit=100",
                    "https://api.sunnah.com/v1/hadiths?collection=malik&page=1&limit=100&bookNumber=1",
                ],
            )
            self.assertTrue(all(k == "dummy-url-check-key" for _, k in observed))

        # Reject base URLs missing /v1 or using non-HTTPS scheme.
        for bad_base in ("https://api.sunnah.com", "https://api.sunnah.com/", "http://api.sunnah.com/v1"):
            with self.assertRaises(ValueError):
                SunnahApiClient(api_key="dummy-key", base_url=bad_base)

    def test_malik_recovers_directly_from_book_hadiths_when_book_metadata_404s(self) -> None:
        from recover_collection import CANONICAL_BOOKS

        self.assertEqual(CANONICAL_BOOKS["malik"], [str(n) for n in range(1, 62)])

        observed_requests: List[Tuple[str, Dict[str, str]]] = []
        h1 = _make_hadith("1", 500010, 400010, ch_id="1.00")
        h2 = _make_hadith("2", 500020, 400020, ch_id="1.00")

        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/malik": (200, _malik_meta(total=2, available=2)),
            "/v1/collections/malik/books?page=1&limit=1": (
                200,
                {"data": [], "total": 0, "limit": 1, "previous": None, "next": None},
            ),
            "/v1/collections/malik/books/1/hadiths?page=1&limit=1": (
                200,
                {"data": [h1], "total": 2, "limit": 1, "previous": None, "next": 2},
            ),
            "/v1/collections/malik/books/1/hadiths?page=2&limit=1": (
                200,
                {"data": [h2], "total": 2, "limit": 1, "previous": 1, "next": None},
            ),
            "/v1/collections/malik/books/1": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/1/chapters?page=1&limit=1": (404, {"message": "Not Found"}),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            observed_requests.append((url, dict(headers)))
            self.assertTrue(url.startswith("https://api.sunnah.com/v1/"))
            self.assertEqual(headers.get("X-API-Key"), "direct-book-hadiths-secret")
            path = url.replace("https://api.sunnah.com", "")
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="direct-book-hadiths-secret",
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
                book_numbers_override=["1"],
                page_limit=1,
            )

            urls = [u for u, _ in observed_requests]
            idx_hadiths_p1 = urls.index(
                "https://api.sunnah.com/v1/collections/malik/books/1/hadiths?page=1&limit=1"
            )
            idx_hadiths_p2 = urls.index(
                "https://api.sunnah.com/v1/collections/malik/books/1/hadiths?page=2&limit=1"
            )
            idx_book_meta = urls.index("https://api.sunnah.com/v1/collections/malik/books/1")
            self.assertLess(idx_hadiths_p1, idx_hadiths_p2)
            self.assertLess(idx_hadiths_p2, idx_book_meta)
            self.assertFalse(any("/hadiths?collection=" in u for u in urls))

            self.assertEqual(report["status"], "PARTIAL")
            self.assertEqual(report["retrievalMode"], "canonical_book_hadiths")
            self.assertFalse(report["usedCollectionFallback"])
            self.assertFalse(report["collectionFallbackAttempted"])
            self.assertIsNone(report["collectionFallbackSucceeded"])
            self.assertEqual(report["collectionFallbackHadithsAdded"], 0)
            self.assertEqual(report["bookHadithsHttp200Count"], 1)
            self.assertEqual(report["bookHadithsWithRecordsCount"], 1)
            self.assertEqual(report["bookHadithsEmptyCount"], 0)
            self.assertEqual(report["bookHadithsEndpointSucceededCount"], 1)
            self.assertEqual(report["bookHadithsEndpointFailedCount"], 0)
            self.assertEqual(report["bookMetaNotFoundCount"], 1)
            self.assertEqual(report["identityErrorCount"], 0)
            diag = report["bookHadithsDiagnostics"][0]
            self.assertEqual(diag["outcome"], "records_returned")
            self.assertEqual(diag["recordCount"], 2)
            self.assertEqual(diag["pagesFetched"], 2)
            self.assertEqual(diag["httpStatus"], 200)
            self.assertEqual(
                diag["requestUrl"],
                "https://api.sunnah.com/v1/collections/malik/books/1/hadiths?page=1&limit=1",
            )
            self.assertGreater(diag["bodyLength"], 0)
            self.assertEqual(diag["topLevelKeys"], ["data", "limit", "next", "previous", "total"])
            self.assertEqual(diag["pagination"], {"total": 2, "limit": 1, "previous": None, "next": 2})
            self.assertEqual(diag["classification"], "records_returned")
            self.assertNotIn("responseExcerpt", diag)
            self.assertEqual(report["counts"]["hadiths"], 2)
            self.assertEqual(report["deltaVsAvailable"], 0)
            self.assertEqual(report["duplicateEnglishUrnCount"], 0)
            self.assertEqual(report["duplicateArabicUrnCount"], 0)

            report_text = Path(report["artifacts"]["reportJson"]).read_text(encoding="utf-8")
            bundle_text = Path(report["artifacts"]["bundleJson"]).read_text(encoding="utf-8")
            self.assertNotIn("direct-book-hadiths-secret", report_text)
            self.assertNotIn("direct-book-hadiths-secret", bundle_text)

    def test_book_hadiths_identity_mismatch_fails_validation_and_blocks_staging(self) -> None:
        wrong_collection = _make_hadith("1", 500010, 400010)
        wrong_collection["collection"] = "bukhari"
        wrong_book = _make_hadith("2", 500020, 400020)
        wrong_book["bookNumber"] = "2"

        fixtures: Dict[str, Tuple[int, Dict]] = {
            "/v1/collections/malik": (200, _malik_meta(total=2, available=2)),
            "/v1/collections/malik/books?page=1&limit=100": (
                200,
                {"data": [], "total": 0, "limit": 100, "previous": None, "next": None},
            ),
            "/v1/collections/malik/books/1/hadiths?page=1&limit=100": (
                200,
                {"data": [wrong_collection, wrong_book], "total": 2, "limit": 100, "next": None},
            ),
            "/v1/collections/malik/books/1": (404, {"message": "Not Found"}),
            "/v1/collections/malik/books/1/chapters?page=1&limit=100": (404, {"message": "Not Found"}),
        }

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            status, payload = fixtures[path]
            return status, {}, json.dumps(payload)

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="dummy-key-mismatch",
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
            self.assertEqual(report["identityErrorCount"], 2)
            self.assertTrue(any("collection mismatch" in e for e in report["errors"]))
            self.assertTrue(any("bookNumber mismatch" in e for e in report["errors"]))
            self.assertFalse((asset_dir / "manifest.json").exists())

    def test_http_200_empty_data_is_not_counted_as_retrieved_and_records_diagnostics(self) -> None:
        empty_body = json.dumps(
            {"data": [], "total": 0, "limit": 100, "previous": None, "next": None}
        )

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            if path == "/v1/collections/malik":
                return 200, {"Content-Type": "application/json"}, json.dumps(_malik_meta(total=1973, available=1973))
            if path.startswith("/v1/collections/malik/books?"):
                return 200, {"Content-Type": "application/json"}, json.dumps({"data": [], "total": 0, "next": None})
            if path == "/v1/collections/malik/books/1/hadiths?page=1&limit=100":
                return 200, {"Content-Type": "application/json; charset=utf-8"}, empty_body
            if path.startswith("/v1/hadiths?collection=malik"):
                return 403, {"Content-Type": "application/json"}, json.dumps({"message": "Missing Authentication Token"})
            return 404, {"Content-Type": "application/json"}, json.dumps({"message": "Not Found"})

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="diag-secret-value",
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
                book_numbers_override=["1"],
            )
            self.assertEqual(report["status"], "PARTIAL")
            self.assertEqual(report["counts"]["hadiths"], 0)
            self.assertEqual(report["bookHadithsHttp200Count"], 1)
            self.assertEqual(report["bookHadithsWithRecordsCount"], 0)
            self.assertEqual(report["bookHadithsEmptyCount"], 1)
            self.assertEqual(report["bookHadithsEndpointSucceededCount"], 0)
            self.assertEqual(report["bookHadithsEndpointFailedCount"], 0)
            self.assertEqual(report["bookMetaNotFoundCount"], 1)

            diag = report["bookHadithsDiagnostics"][0]
            self.assertEqual(diag["outcome"], "empty_data")
            self.assertEqual(diag["classification"], "empty_data")
            self.assertEqual(diag["httpStatus"], 200)
            self.assertEqual(
                diag["requestUrl"],
                "https://api.sunnah.com/v1/collections/malik/books/1/hadiths?page=1&limit=100",
            )
            self.assertEqual(diag["contentType"], "application/json; charset=utf-8")
            self.assertEqual(diag["bodyLength"], len(empty_body.encode("utf-8")))
            self.assertEqual(diag["topLevelKeys"], ["data", "limit", "next", "previous", "total"])
            self.assertEqual(diag["pagination"], {"total": 0, "limit": 100, "previous": None, "next": None})
            self.assertEqual(diag["recordCount"], 0)
            self.assertIn('"data": []', diag["responseExcerpt"])

            empty_err = next(e for e in report["bookErrors"] if e["stage"] == "empty_book")
            self.assertEqual(empty_err["httpStatus"], 200)
            self.assertEqual(empty_err["classification"], "empty_data")
            self.assertEqual(empty_err["returnedCount"], 0)
            self.assertEqual(empty_err["topLevelKeys"], ["data", "limit", "next", "previous", "total"])
            self.assertEqual(empty_err["bodyLength"], len(empty_body.encode("utf-8")))

    def test_http_200_empty_data_with_nonzero_total_flags_warning(self) -> None:
        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            if path == "/v1/collections/malik":
                return 200, {}, json.dumps(_malik_meta(total=10, available=10))
            if path.startswith("/v1/collections/malik/books?"):
                return 200, {}, json.dumps({"data": [], "total": 0, "next": None})
            if path == "/v1/collections/malik/books/1/hadiths?page=1&limit=100":
                return 200, {"Content-Type": "application/json"}, json.dumps(
                    {"data": [], "total": 10, "limit": 100, "previous": None, "next": None}
                )
            if path.startswith("/v1/hadiths?collection=malik"):
                return 403, {}, json.dumps({"message": "Missing Authentication Token"})
            return 404, {}, json.dumps({"message": "Not Found"})

        clock = FakeClock()
        client = SunnahApiClient(
            api_key="diag-nonzero-total-key",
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
                book_numbers_override=["1"],
            )
            self.assertEqual(report["bookHadithsHttp200Count"], 1)
            self.assertEqual(report["bookHadithsEmptyCount"], 1)
            self.assertEqual(report["bookHadithsEndpointSucceededCount"], 0)
            self.assertEqual(report["bookHadithsDiagnostics"][0]["classification"], "empty_data_with_nonzero_total")
            self.assertTrue(any("empty 'data' list despite API total=10" in w for w in report["warnings"]))

    def test_http_200_error_and_unexpected_schemas_fail_book_endpoint_safely(self) -> None:
        cases = [
            ("http_200_error_obj", json.dumps({"data": [], "message": "Backend unavailable"}), "error payload"),
            ("non_object_json", json.dumps([]), "expected JSON object, got list"),
            ("missing_data_key", json.dumps({"hadiths": [{"hadithNumber": "1"}]}), "missing 'data' list"),
        ]
        for label, body, expected_msg in cases:
            with self.subTest(case=label):
                def fake_get(
                    url: str, headers: Dict[str, str], timeout: float, _body: str = body
                ) -> Tuple[int, Dict[str, str], str]:
                    path = url.replace("https://api.sunnah.com", "")
                    if path == "/v1/collections/malik":
                        return 200, {}, json.dumps(_malik_meta(total=1, available=1))
                    if path.startswith("/v1/collections/malik/books?"):
                        return 200, {}, json.dumps({"data": [], "total": 0, "next": None})
                    if path == "/v1/collections/malik/books/1/hadiths?page=1&limit=100":
                        return 200, {"Content-Type": "application/json"}, _body
                    if path.startswith("/v1/hadiths?collection=malik"):
                        return 403, {}, json.dumps({"message": "Missing Authentication Token"})
                    return 404, {}, json.dumps({"message": "Not Found"})

                clock = FakeClock()
                client = SunnahApiClient(
                    api_key="diag-schema-key",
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
                        book_numbers_override=["1"],
                    )
                    self.assertEqual(report["bookHadithsHttp200Count"], 0)
                    self.assertEqual(report["bookHadithsWithRecordsCount"], 0)
                    self.assertEqual(report["bookHadithsEndpointSucceededCount"], 0)
                    self.assertEqual(report["bookHadithsEndpointFailedCount"], 1)
                    self.assertEqual(report["bookHadithsDiagnostics"][0]["outcome"], "failed")
                    self.assertEqual(report["bookHadithsDiagnostics"][0]["httpStatus"], 200)
                    self.assertIn(expected_msg, report["bookHadithsDiagnostics"][0]["error"])


if __name__ == "__main__":
    unittest.main()
