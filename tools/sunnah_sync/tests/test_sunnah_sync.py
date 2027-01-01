"""Unit tests for Sunnah.com acquisition, rate limiting, checkpoints, and 5-gate validation."""

from __future__ import annotations

import datetime as dt
import json
import sys
import tempfile
import unittest
from pathlib import Path
from typing import Dict, List, Tuple

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from build_app_bundle import export_validated_bundle  # noqa: E402
from sunnah_client import DailyQuotaExceededError, SunnahApiClient  # noqa: E402
from sync_sunnah import sync_collections  # noqa: E402
from validate_export import validate_snapshot  # noqa: E402


class FakeClock:
    def __init__(self) -> None:
        self.t = 100.0
        self.sleeps: List[float] = []

    def monotonic(self) -> float:
        return self.t

    def sleep(self, seconds: float) -> None:
        self.sleeps.append(seconds)
        self.t += seconds

    def now_utc(self) -> dt.datetime:
        return dt.datetime(2027, 1, 1, 3, 0, 0, tzinfo=dt.timezone.utc)


def _sample_fixtures() -> Dict[str, Dict]:
    return {
        "/v1/collections?page=1&limit=100": {
            "data": [
                {
                    "name": "bukhari",
                    "hasBooks": True,
                    "hasChapters": True,
                    "collection": [
                        {"lang": "en", "title": "Sahih al-Bukhari", "shortIntro": "Compiled by Imam al-Bukhari."},
                        {"lang": "ar", "title": "صحيح البخاري", "shortIntro": "الجامع المسند الصحيح."},
                    ],
                    "totalHadith": 3,
                    "totalAvailableHadith": 3,
                },
                {
                    "name": "nawawi40",
                    "hasBooks": True,
                    "hasChapters": False,
                    "collection": [
                        {"lang": "en", "title": "40 Hadith Nawawi", "shortIntro": "Forty selected traditions."},
                        {"lang": "ar", "title": "الأربعون النووية", "shortIntro": "أربعون حديثًا."},
                    ],
                    "totalHadith": 1,
                    "totalAvailableHadith": 1,
                },
            ],
            "total": 2,
            "limit": 100,
            "previous": None,
            "next": None,
        },
        "/v1/collections/bukhari/books?page=1&limit=100": {
            "data": [
                {
                    "bookNumber": "introduction",
                    "book": [
                        {"lang": "en", "name": "Introduction"},
                        {"lang": "ar", "name": "مقدمة"},
                    ],
                    "hadithStartNumber": 1,
                    "hadithEndNumber": 1,
                    "numberOfHadith": 1,
                },
                {
                    "bookNumber": "8b",
                    "book": [
                        {"lang": "en", "name": "Sutra of the Worshipper"},
                        {"lang": "ar", "name": "كتاب السترة"},
                    ],
                    "hadithStartNumber": 6924,
                    "hadithEndNumber": 6926,
                    "numberOfHadith": 2,
                },
            ],
            "total": 2,
            "limit": 100,
            "previous": None,
            "next": None,
        },
        "/v1/collections/bukhari/books/introduction/chapters?page=1&limit=100": {
            "data": [
                {
                    "bookNumber": "introduction",
                    "chapterId": "1.00",
                    "chapter": [
                        {
                            "lang": "en",
                            "chapterNumber": "1",
                            "chapterTitle": "How Revelation Began",
                            "intro": "English chapter intro.",
                            "ending": "English chapter ending.",
                        },
                        {
                            "lang": "ar",
                            "chapterNumber": "1أ",
                            "chapterTitle": "كيف كان بدء الوحي",
                            "intro": "مقدمة عربية.",
                            "ending": "خاتمة عربية.",
                        },
                    ],
                }
            ],
            "total": 1,
            "limit": 100,
            "previous": None,
            "next": None,
        },
        "/v1/collections/bukhari/books/introduction/hadiths?page=1&limit=100": {
            "data": [
                {
                    "collection": "bukhari",
                    "bookNumber": "introduction",
                    "chapterId": "1.00",
                    "hadithNumber": "1",
                    "hadith": [
                        {
                            "lang": "en",
                            "chapterNumber": "1",
                            "chapterTitle": "How Revelation Began",
                            "urn": 1,
                            "body": "<p>Narrated 'Umar bin Al-Khattab: <b>Actions</b> are judged by intentions.</p>",
                            "grades": [
                                {"graded_by": "Al-Albani", "grade": "Sahih"},
                                {"graded_by": "Darussalam", "grade": "Sahih"},
                            ],
                        },
                        {
                            "lang": "ar",
                            "chapterNumber": "1أ",
                            "chapterTitle": "كيف كان بدء الوحي",
                            "urn": 10001,
                            "body": "<p>إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ &amp; وَإِنَّمَا لِكُلِّ امْرِئٍ مَا نَوَى</p>",
                            "grades": [],
                        },
                    ],
                }
            ],
            "total": 1,
            "limit": 100,
            "previous": None,
            "next": None,
        },
        "/v1/collections/bukhari/books/8b/chapters?page=1&limit=100": {
            "data": [],
            "total": 0,
            "limit": 100,
            "previous": None,
            "next": None,
        },
        "/v1/collections/bukhari/books/8b/hadiths?page=1&limit=100": {
            "data": [
                {
                    "collection": "bukhari",
                    "bookNumber": "8b",
                    "chapterId": None,
                    "hadithNumber": "6924, 6925",
                    "hadith": [
                        {
                            "lang": "en",
                            "urn": 6924,
                            "body": "<p>Combined hadith report without a chapter.</p>",
                            "grades": [],
                        },
                        {
                            "lang": "ar",
                            "urn": 16924,
                            "body": "<p>حديث مدمج بدون باب.</p>",
                            "grades": [],
                        },
                    ],
                }
            ],
            "total": 1,
            "limit": 100,
            "previous": None,
            "next": 2,
        },
        "/v1/collections/bukhari/books/8b/hadiths?page=2&limit=100": {
            "data": [
                {
                    "collection": "bukhari",
                    "bookNumber": "8b",
                    "chapterId": None,
                    "hadithNumber": "6926",
                    "hadith": [
                        {"lang": "en", "urn": 6926, "body": "<p>Second page hadith.</p>", "grades": []},
                        {"lang": "ar", "urn": 16926, "body": "<p>الحديث الثاني.</p>", "grades": []},
                    ],
                }
            ],
            "total": 2,
            "limit": 100,
            "previous": 1,
            "next": None,
        },
        "/v1/collections/nawawi40/books?page=1&limit=100": {
            "data": [
                {
                    "bookNumber": "1",
                    "book": [{"lang": "en", "name": "Forty Hadith"}, {"lang": "ar", "name": "الأربعون"}],
                    "hadithStartNumber": 1,
                    "hadithEndNumber": 1,
                    "numberOfHadith": 1,
                }
            ],
            "total": 1,
            "limit": 100,
            "previous": None,
            "next": None,
        },
        "/v1/collections/nawawi40/books/1/hadiths?page=1&limit=100": {
            "data": [
                {
                    "collection": "nawawi40",
                    "bookNumber": "1",
                    "chapterId": None,
                    "hadithNumber": "1",
                    "hadith": [
                        {"lang": "en", "urn": 20001, "body": "<p>Actions are but by intentions.</p>", "grades": []},
                        {"lang": "ar", "urn": 30001, "body": "<p>إنما الأعمال بالنيات.</p>", "grades": []},
                    ],
                }
            ],
            "total": 1,
            "limit": 100,
            "previous": None,
            "next": None,
        },
    }


class SunnahSyncTests(unittest.TestCase):
    def test_rate_limiter_daily_cap_and_retry_after(self) -> None:
        clock = FakeClock()
        responses: List[Tuple[int, Dict[str, str], str]] = [
            (429, {"retry-after": "3"}, '{"message":"rate limited"}'),
            (503, {}, '{"message":"temporary error"}'),
            (200, {}, '{"data":[],"next":null}'),
        ]
        seen_headers: List[Dict[str, str]] = []

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            seen_headers.append(headers)
            return responses.pop(0)

        with tempfile.TemporaryDirectory() as tmpdir:
            usage_file = Path(tmpdir) / "usage.json"
            client = SunnahApiClient(
                api_key="test-secret-key-1234567890",
                max_rps=4.0,
                daily_cap=3,
                usage_file=usage_file,
                http_get=fake_get,
                sleep_fn=clock.sleep,
                monotonic_fn=clock.monotonic,
                now_utc_fn=clock.now_utc,
            )
            payload = client.get_json("/collections")
            self.assertEqual(payload, {"data": [], "next": None})
            self.assertEqual(seen_headers[0]["X-API-Key"], "test-secret-key-1234567890")
            self.assertIn(3.0, clock.sleeps)
            self.assertEqual(client.requests_today, 3)

            with self.assertRaises(DailyQuotaExceededError):
                client.get_json("/collections")

    def test_hierarchical_sync_bundle_and_five_gates(self) -> None:
        fixtures = _sample_fixtures()
        clock = FakeClock()
        calls: List[str] = []

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            calls.append(path)
            if path not in fixtures:
                return 404, {}, f"missing fixture for {path}"
            return 200, {}, json.dumps(fixtures[path])

        with tempfile.TemporaryDirectory() as tmpdir:
            root = Path(tmpdir)
            snapshot_dir = root / "raw_snapshots" / "2027-01-01"
            state_dir = root / "state"
            out_dir = root / "dist"
            checkpoint_path = state_dir / "checkpoint.json"

            client = SunnahApiClient(
                api_key="dummy-non-secret-test-key",
                max_rps=4.0,
                daily_cap=100,
                usage_file=state_dir / "daily_usage.json",
                http_get=fake_get,
                sleep_fn=clock.sleep,
                monotonic_fn=clock.monotonic,
                now_utc_fn=clock.now_utc,
            )

            summary = sync_collections(client, snapshot_dir, checkpoint_path)
            self.assertEqual(summary["counts"], {"collections": 2, "books": 3, "chapters": 1, "hadiths": 4})
            self.assertFalse(any(c.startswith("/v1/hadiths") for c in calls))

            calls_before = len(calls)
            sync_collections(client, snapshot_dir, checkpoint_path)
            self.assertEqual(len(calls), calls_before)

            report = export_validated_bundle(snapshot_dir, out_dir, source_version="2027.01.01")
            self.assertEqual(report["status"], "PASS")
            self.assertEqual(report["counts"]["nonNumericBooks"], 2)
            self.assertEqual(report["counts"]["combinedHadithNumbers"], 1)
            self.assertEqual(report["counts"]["chapterlessBooks"], 2)
            self.assertEqual(report["counts"]["chapterlessHadiths"], 3)
            self.assertEqual(report["counts"]["divergentChapterMetadata"], 1)
            self.assertEqual(report["counts"]["grades"], 2)

            bundle_text = (out_dir / "sunnah_bundle_2027.01.01.json").read_text(encoding="utf-8")
            self.assertNotIn("dummy-non-secret-test-key", bundle_text)
            bundle = json.loads(bundle_text)
            h1 = bundle["collections"][0]["books"][0]["hadiths"][0]
            self.assertIn("<b>Actions</b>", h1["rawEnglishBody"])
            self.assertIn("&amp;", h1["rawArabicBody"])
            self.assertEqual(len(h1["grades"]), 2)

    def test_validation_handles_sentinel_zero_format_diff_shared_numbers_and_missing_number_with_urn(self) -> None:
        fixtures = _sample_fixtures()
        clock = FakeClock()

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            return 200, {}, json.dumps(fixtures[path])

        with tempfile.TemporaryDirectory() as tmpdir:
            root = Path(tmpdir)
            snapshot_dir = root / "raw_snapshots" / "edge"
            state_dir = root / "state"
            out_dir = root / "dist"
            client = SunnahApiClient(
                api_key="dummy-key-999999999",
                http_get=fake_get,
                sleep_fn=clock.sleep,
                monotonic_fn=clock.monotonic,
                now_utc_fn=clock.now_utc,
            )
            sync_collections(client, snapshot_dir, state_dir / "checkpoint.json", collection_filter={"bukhari"})

            hadiths_file = snapshot_dir / "collections" / "bukhari" / "books" / "introduction" / "hadiths.json"
            data = json.loads(hadiths_file.read_text(encoding="utf-8"))
            # 1) Format diff: chapterId '1' vs chapter '1.00'
            data["data"][0]["chapterId"] = "1"
            # 2) Distinct narration sharing displayed hadithNumber '1' with unique URNs
            data["data"].append({
                "collection": "bukhari",
                "bookNumber": "introduction",
                "chapterId": "0.00",  # 3) Sentinel chapterId '0.00' preserved as unlinked
                "hadithNumber": "1",
                "hadith": [
                    {"lang": "en", "urn": 2, "body": "<p>Variant narration.</p>", "grades": []},
                    {"lang": "ar", "urn": 10002, "body": "<p>رواية أخرى.</p>", "grades": []},
                ],
            })
            # 4) Record missing hadithNumber but carrying valid URN (like Mishkat)
            data["data"].append({
                "collection": "bukhari",
                "bookNumber": "introduction",
                "chapterId": "0.00",
                "hadithNumber": "",
                "hadith": [
                    {"lang": "en", "urn": 3, "body": "<p>Unnumbered hadith.</p>", "grades": []},
                    {"lang": "ar", "urn": 10003, "body": "<p>حديث بلا رقم.</p>", "grades": []},
                ],
            })
            hadiths_file.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")

            report = export_validated_bundle(snapshot_dir, out_dir, source_version="2027.01.02")
            self.assertEqual(report["status"], "PASS_WITH_WARNINGS")
            self.assertEqual(report["totalErrors"], 0)
            # All 5 acquired records (3 in introduction + 2 in 8b) counted & exported 1:1.
            self.assertEqual(report["counts"]["hadiths"], 5)
            self.assertEqual(report["counts"]["chapterIdFormatDifferences"], 1)
            self.assertEqual(report["counts"]["sentinelZeroChapterIds"], 2)
            self.assertEqual(report["counts"]["sharedHadithNumbers"], 1)
            self.assertEqual(report["counts"]["missingHadithNumberWithUrn"], 1)

            bundle = json.loads((out_dir / "sunnah_bundle_2027.01.02.json").read_text(encoding="utf-8"))
            intro_hadiths = bundle["collections"][0]["books"][0]["hadiths"]
            self.assertEqual(len(intro_hadiths), 3)
            # Missing hadithNumber stays "" and uses URN URL without inventing a number.
            self.assertEqual(intro_hadiths[2]["hadithNumber"], "")
            self.assertEqual(intro_hadiths[2]["sourceUrl"], "https://sunnah.com/urn/3")
            # Raw sentinel chapterId preserved verbatim.
            self.assertEqual(intro_hadiths[1]["sourceChapterId"], "0.00")

    def test_validation_still_blocks_missing_nonzero_chapter_duplicate_urn_and_unidentifiable_record(self) -> None:
        fixtures = _sample_fixtures()
        clock = FakeClock()

        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            path = url.replace("https://api.sunnah.com", "")
            return 200, {}, json.dumps(fixtures[path])

        with tempfile.TemporaryDirectory() as tmpdir:
            root = Path(tmpdir)
            snapshot_dir = root / "raw_snapshots" / "bad"
            state_dir = root / "state"
            out_dir = root / "dist"
            client = SunnahApiClient(
                api_key="dummy-key-999999999",
                http_get=fake_get,
                sleep_fn=clock.sleep,
                monotonic_fn=clock.monotonic,
                now_utc_fn=clock.now_utc,
            )
            sync_collections(client, snapshot_dir, state_dir / "checkpoint.json", collection_filter={"bukhari"})

            hadiths_file = snapshot_dir / "collections" / "bukhari" / "books" / "introduction" / "hadiths.json"
            data = json.loads(hadiths_file.read_text(encoding="utf-8"))
            data["data"][0]["chapterId"] = "56.00"  # Genuine missing chapter in chaptered book
            data["data"].append(dict(data["data"][0]))  # Exact duplicate URN pair
            data["data"].append({  # Unidentifiable: no hadithNumber AND no URN
                "collection": "bukhari",
                "bookNumber": "introduction",
                "chapterId": None,
                "hadithNumber": "",
                "hadith": [{"lang": "en", "body": "Corrupt."}],
            })
            hadiths_file.write_text(json.dumps(data), encoding="utf-8")

            report = validate_snapshot(snapshot_dir)
            self.assertEqual(report["status"], "FAIL")
            self.assertFalse(report["gates"]["gate2_hierarchy_integrity"]["passed"])
            self.assertFalse(report["gates"]["gate3_exact_id_integrity"]["passed"])
            self.assertEqual(report["errorCategories"]["missing_chapter_in_chaptered_book"], 2)
            self.assertEqual(report["errorCategories"]["duplicate_urn_record"], 1)
            self.assertEqual(report["errorCategories"]["unidentifiable_hadith"], 1)
            self.assertEqual(report["counts"]["hadiths"], 5)  # Even invalid records counted 1:1

            with self.assertRaises(RuntimeError):
                export_validated_bundle(snapshot_dir, out_dir, source_version="2027.01.03")
            self.assertFalse((out_dir / "sunnah_bundle_2027.01.03.json").exists())

    def test_chapterless_books_shamail_forty_qudsi40_warn_and_preserve_all_records(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            root = Path(tmpdir)
            snapshot_dir = root / "raw_snapshots" / "2027-01-01"
            out_dir = root / "dist"
            (snapshot_dir / "collections").mkdir(parents=True)
            (snapshot_dir / "collections.json").write_text(
                json.dumps({"fetchedAtUtc": "2027-01-01T00:00:00Z", "data": []}),
                encoding="utf-8",
            )

            specs = [
                ("shamail", "Ash-Shama'il Al-Muhammadiyah", 402, "1.00", 500000),
                ("forty", "40 Hadith an-Nawawi", 40, "56.00", 600000),
                ("qudsi40", "40 Hadith Qudsi", 40, "1.00", 700000),
            ]
            for slug, title, count, raw_ch_id, base_urn in specs:
                col_dir = snapshot_dir / "collections" / slug
                book_dir = col_dir / "books" / "1"
                book_dir.mkdir(parents=True)
                (col_dir / "collection.json").write_text(
                    json.dumps({
                        "data": {
                            "name": slug,
                            "hasBooks": True,
                            "hasChapters": False,
                            "collection": [{"lang": "en", "title": title}],
                            "totalHadith": count,
                        }
                    }),
                    encoding="utf-8",
                )
                (col_dir / "books.json").write_text(
                    json.dumps({
                        "data": [{
                            "bookNumber": "1",
                            "book": [{"lang": "en", "name": title}],
                            "numberOfHadith": count,
                        }]
                    }),
                    encoding="utf-8",
                )
                (book_dir / "chapters.json").write_text(
                    json.dumps({"data": []}),
                    encoding="utf-8",
                )
                hadiths = []
                for idx in range(1, count + 1):
                    # Alternate nonzero chapter IDs such as 1.00 and 56.00 to verify exact preservation.
                    ch_id = raw_ch_id if idx % 2 == 1 else "56.00"
                    hadiths.append({
                        "collection": slug,
                        "bookNumber": "1",
                        "chapterId": ch_id,
                        "hadithNumber": str(idx),
                        "hadith": [
                            {"lang": "en", "urn": base_urn + idx, "body": f"<p>{slug} #{idx}</p>", "grades": []},
                            {"lang": "ar", "urn": base_urn + 10000 + idx, "body": f"<p>حديث {idx}</p>", "grades": []},
                        ],
                    })
                (book_dir / "hadiths.json").write_text(
                    json.dumps({"data": hadiths}, ensure_ascii=False),
                    encoding="utf-8",
                )

            # Add Mishkat chaptered book containing: sentinel 0.00, shared displayed number with distinct URNs,
            # and missing displayed hadithNumber with valid URN.
            mishkat_dir = snapshot_dir / "collections" / "mishkat"
            mishkat_book_dir = mishkat_dir / "books" / "1"
            mishkat_book_dir.mkdir(parents=True)
            (mishkat_dir / "collection.json").write_text(
                json.dumps({
                    "data": {
                        "name": "mishkat",
                        "hasBooks": True,
                        "hasChapters": True,
                        "collection": [{"lang": "en", "title": "Mishkat al-Masabih"}],
                        "totalHadith": 4,
                    }
                }),
                encoding="utf-8",
            )
            (mishkat_dir / "books.json").write_text(
                json.dumps({"data": [{"bookNumber": "1", "book": [{"lang": "en", "name": "Faith"}], "numberOfHadith": 4}]}),
                encoding="utf-8",
            )
            (mishkat_book_dir / "chapters.json").write_text(
                json.dumps({"data": [{"bookNumber": "1", "chapterId": "1.00", "chapter": []}]}),
                encoding="utf-8",
            )
            (mishkat_book_dir / "hadiths.json").write_text(
                json.dumps({
                    "data": [
                        {
                            "collection": "mishkat", "bookNumber": "1", "chapterId": "0.00", "hadithNumber": "10",
                            "hadith": [{"lang": "en", "urn": 800001, "body": "<p>Sentinel 0.00</p>", "grades": []}],
                        },
                        {
                            "collection": "mishkat", "bookNumber": "1", "chapterId": "1.00", "hadithNumber": "11",
                            "hadith": [{"lang": "en", "urn": 800002, "body": "<p>Shared 11 A</p>", "grades": []}],
                        },
                        {
                            "collection": "mishkat", "bookNumber": "1", "chapterId": "1.00", "hadithNumber": "11",
                            "hadith": [{"lang": "en", "urn": 800003, "body": "<p>Shared 11 B</p>", "grades": []}],
                        },
                        {
                            "collection": "mishkat", "bookNumber": "1", "chapterId": "1.00", "hadithNumber": "",
                            "hadith": [
                                {"lang": "en", "urn": 800004, "body": "<p>Unnumbered Mishkat</p>", "grades": []},
                                {"lang": "ar", "urn": 810004, "body": "<p>حديث مشكاة</p>", "grades": []},
                            ],
                        },
                    ]
                }, ensure_ascii=False),
                encoding="utf-8",
            )

            report = export_validated_bundle(snapshot_dir, out_dir, source_version="2027.01.01")
            self.assertEqual(report["status"], "PASS_WITH_WARNINGS")
            self.assertEqual(report["totalErrors"], 0)
            for gate_data in report["gates"].values():
                self.assertTrue(gate_data["passed"])

            self.assertEqual(report["counts"]["chapters"], 1)  # Zero chapters fabricated for shamail/forty/qudsi40
            self.assertEqual(report["counts"]["chapterlessBooks"], 3)
            self.assertEqual(report["counts"]["unlinkedChapterIdInChapterlessBooks"], 482)
            self.assertEqual(report["warningCategories"]["unlinked_chapter_id_in_chapterless_book"], 482)
            self.assertEqual(report["counts"]["sentinelZeroChapterIds"], 1)
            self.assertEqual(report["counts"]["sharedHadithNumbers"], 1)
            self.assertEqual(report["counts"]["missingHadithNumberWithUrn"], 1)
            self.assertEqual(report["counts"]["hadiths"], 486)  # 402 + 40 + 40 + 4

            # Verify exact raw chapterId preservation per affected collection in temp bundle.
            bundle = json.loads((out_dir / "sunnah_bundle_2027.01.01.json").read_text(encoding="utf-8"))
            by_slug = {c["slug"]: c for c in bundle["collections"]}
            self.assertEqual(len(by_slug["shamail"]["books"][0]["chapters"]), 0)
            self.assertEqual(len(by_slug["shamail"]["books"][0]["hadiths"]), 402)
            self.assertEqual(by_slug["shamail"]["books"][0]["hadiths"][0]["sourceChapterId"], "1.00")
            self.assertEqual(by_slug["shamail"]["books"][0]["hadiths"][1]["sourceChapterId"], "56.00")
            self.assertEqual(len(by_slug["forty"]["books"][0]["chapters"]), 0)
            self.assertEqual(len(by_slug["forty"]["books"][0]["hadiths"]), 40)
            self.assertEqual(by_slug["forty"]["books"][0]["hadiths"][0]["sourceChapterId"], "56.00")
            self.assertEqual(len(by_slug["qudsi40"]["books"][0]["chapters"]), 0)
            self.assertEqual(len(by_slug["qudsi40"]["books"][0]["hadiths"]), 40)
            self.assertEqual(by_slug["qudsi40"]["books"][0]["hadiths"][0]["sourceChapterId"], "1.00")
            self.assertEqual(by_slug["mishkat"]["books"][0]["hadiths"][0]["sourceChapterId"], "0.00")
            self.assertEqual(by_slug["mishkat"]["books"][0]["hadiths"][3]["hadithNumber"], "")
            self.assertEqual(by_slug["mishkat"]["books"][0]["hadiths"][3]["englishUrn"], 800004)


if __name__ == "__main__":
    unittest.main()
