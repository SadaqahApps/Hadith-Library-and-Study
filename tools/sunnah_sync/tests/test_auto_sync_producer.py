"""Unit tests for the automated incremental Sunnah.com sync producer."""

from __future__ import annotations

import gzip
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from typing import Dict, Tuple

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from auto_sync_producer import (  # noqa: E402
    CollectionBaseline,
    compute_incremental_delta,
    render_markdown_summary,
    run_auto_sync,
)
from sign_recovery_manifest import (  # noqa: E402
    derive_public_key_pem_and_spki_b64,
    sign_manifest_bytes,
    verify_manifest_bytes,
)
from sunnah_client import SunnahApiClient  # noqa: E402


class FakeClock:
    def __init__(self) -> None:
        self.t = 50.0

    def monotonic(self) -> float:
        return self.t

    def sleep(self, seconds: float) -> None:
        self.t += seconds


def _api_hadith(
    slug: str,
    book_num: str,
    hnum: str,
    en_urn: int,
    ar_urn: int,
    en_body: str,
    ar_body: str,
    grade: str = "Sahih",
    ch_id: str = "1.00",
) -> Dict:
    return {
        "collection": slug,
        "bookNumber": book_num,
        "chapterId": ch_id,
        "hadithNumber": hnum,
        "hadith": [
            {
                "lang": "en",
                "urn": en_urn,
                "body": en_body,
                "grades": ([{"graded_by": "Darussalam", "grade": grade}] if grade else []),
            },
            {
                "lang": "ar",
                "urn": ar_urn,
                "body": ar_body,
                "grades": [],
            },
        ],
    }


def _snap_hadith(
    hnum: str,
    en_urn: int,
    ar_urn: int,
    en_body: str,
    ar_body: str,
    grade: str = "Sahih",
    ch_id: str = "1.00",
) -> Dict:
    return {
        "hadithNumber": hnum,
        "sourceChapterId": ch_id,
        "englishUrn": en_urn,
        "arabicUrn": ar_urn,
        "rawEnglishBody": en_body,
        "rawArabicBody": ar_body,
        "grades": (
            [{"lang": "en", "gradedBy": "Darussalam", "grade": grade, "sortOrder": 0}]
            if grade
            else []
        ),
    }


def _generate_ec_keypair(tmpdir: Path) -> Tuple[bytes, bytes]:
    priv_path = tmpdir / "test_priv.pem"
    subprocess.run(
        ["openssl", "ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(priv_path)],
        check=True,
        capture_output=True,
    )
    priv_pem = priv_path.read_bytes()
    pub_pem, _ = derive_public_key_pem_and_spki_b64(priv_pem)
    return priv_pem, pub_pem


class AutoSyncProducerTests(unittest.TestCase):
    def test_delta_detection_blocks_empty_overwrites_and_skips_unchanged(self) -> None:
        baseline = CollectionBaseline("bulugh")
        baseline.register_collection_payload(
            {
                "slug": "bulugh",
                "books": [
                    {
                        "bookNumber": "1",
                        "hadiths": [
                            _snap_hadith("1", 1001, 2001, "<p>Existing 1</p>", "<p>نص 1</p>", grade="Sahih"),
                            _snap_hadith("2", 1002, 2002, "<p>Existing 2</p>", "<p>نص 2</p>", grade="Hasan"),
                            _snap_hadith("3", 1003, 2003, "<p>Existing 3</p>", "<p>نص 3</p>", grade="Sahih"),
                        ],
                    }
                ],
            }
        )

        live_col = {
            "slug": "bulugh",
            "books": [
                {
                    "bookNumber": "1",
                    "titleEnglish": "Purification",
                    "chapters": [],
                    "hadiths": [
                        # Unchanged
                        _snap_hadith("1", 1001, 2001, "<p>Existing 1</p>", "<p>نص 1</p>", grade="Sahih"),
                        # Legitimate correction (updated English text)
                        _snap_hadith("2", 1002, 2002, "<p>Corrected 2</p>", "<p>نص 2</p>", grade="Hasan"),
                        # Unsafe empty Arabic overwrite + dropped grades -> MUST BE BLOCKED
                        _snap_hadith("3", 1003, 2003, "<p>Existing 3</p>", "", grade=""),
                        # Brand new record
                        _snap_hadith("4", 1004, 2004, "<p>New 4</p>", "<p>نص 4</p>", grade="Sahih"),
                    ],
                }
            ],
        }

        delta = compute_incremental_delta(live_col, baseline)
        self.assertEqual(delta["unchangedCount"], 1)
        self.assertEqual(delta["correctedCount"], 1)
        self.assertEqual(delta["newCount"], 1)
        self.assertEqual(len(delta["blockedOverwrites"]), 1)
        self.assertIn("empty Arabic body", delta["blockedOverwrites"][0])
        self.assertIn("dropped grades", delta["blockedOverwrites"][0])
        delta_nums = [h["hadithNumber"] for h in delta["deltaBooks"][0]["hadiths"]]
        self.assertEqual(delta_nums, ["2", "4"])

    def test_auto_sync_fault_isolation_overlay_no_duplicates_and_signature_verify(self) -> None:
        # 4 collections in one run:
        # - bulugh: 1 existing in snapshot, 1 already in prior patch, 1 brand-new -> publishes ONLY 1 new record
        # - adab: 1 existing in snapshot, identical live -> no_changes (no patch published)
        # - malik: advertised 1973, 0 books, empty book-hadiths, 403 fallback -> unavailable_at_source (no empty patch)
        # - mishkat: HTTP 500 -> api_error (must NOT block bulugh!)
        def fake_get(url: str, headers: Dict[str, str], timeout: float) -> Tuple[int, Dict[str, str], str]:
            self.assertEqual(headers.get("X-API-Key"), "auto-sync-secret-key")
            path = url.replace("https://api.sunnah.com", "")
            ct = {"Content-Type": "application/json"}

            if path == "/v1/collections/bulugh":
                return 200, ct, json.dumps({
                    "data": {
                        "name": "bulugh",
                        "hasBooks": "yes",
                        "hasChapters": "yes",
                        "collection": [{"lang": "en", "title": "Bulugh al-Maram"}],
                        "totalHadith": 1582,
                        "totalAvailableHadith": 3,
                    }
                })
            if path.startswith("/v1/collections/bulugh/books?"):
                return 200, ct, json.dumps({
                    "data": [{"bookNumber": "1", "book": [{"lang": "en", "name": "Purification"}], "numberOfHadith": 3}],
                    "total": 1,
                    "next": None,
                })
            if path.startswith("/v1/collections/bulugh/books/1/chapters?"):
                return 200, ct, json.dumps({"data": [], "total": 0, "next": None})
            if path.startswith("/v1/collections/bulugh/books/1/hadiths?"):
                return 200, ct, json.dumps({
                    "data": [
                        _api_hadith("bulugh", "1", "1", 1001, 2001, "<p>Snap 1</p>", "<p>عربي 1</p>"),
                        _api_hadith("bulugh", "1", "2", 1002, 2002, "<p>Prior patch 2</p>", "<p>عربي 2</p>"),
                        _api_hadith("bulugh", "1", "3", 1003, 2003, "<p>Brand new 3</p>", "<p>عربي 3</p>"),
                    ],
                    "total": 3,
                    "next": None,
                })

            if path == "/v1/collections/adab":
                return 200, ct, json.dumps({
                    "data": {
                        "name": "adab",
                        "hasBooks": "yes",
                        "hasChapters": "yes",
                        "collection": [{"lang": "en", "title": "Al-Adab Al-Mufrad"}],
                        "totalHadith": 1,
                        "totalAvailableHadith": 1,
                    }
                })
            if path.startswith("/v1/collections/adab/books?"):
                return 200, ct, json.dumps({
                    "data": [{"bookNumber": "1", "book": [{"lang": "en", "name": "Parents"}], "numberOfHadith": 1}],
                    "total": 1,
                    "next": None,
                })
            if path.startswith("/v1/collections/adab/books/1/chapters?"):
                return 200, ct, json.dumps({"data": [], "total": 0, "next": None})
            if path.startswith("/v1/collections/adab/books/1/hadiths?"):
                return 200, ct, json.dumps({
                    "data": [_api_hadith("adab", "1", "1", 3001, 4001, "<p>Adab 1</p>", "<p>أدب 1</p>")],
                    "total": 1,
                    "next": None,
                })

            if path == "/v1/collections/malik":
                return 200, ct, json.dumps({
                    "data": {
                        "name": "malik",
                        "hasBooks": "yes",
                        "hasChapters": "yes",
                        "collection": [{"lang": "en", "title": "Muwatta Malik"}],
                        "totalHadith": 1973,
                        "totalAvailableHadith": 1973,
                    }
                })
            if path.startswith("/v1/collections/malik/books?"):
                return 200, ct, json.dumps({"data": [], "total": 0, "next": None})
            if path.startswith("/v1/collections/malik/books/") and "/hadiths?" in path:
                return 200, ct, json.dumps({"data": [], "total": 0, "next": None})
            if path.startswith("/v1/hadiths?collection=malik"):
                return 403, ct, json.dumps({"message": "Missing Authentication Token"})
            if path.startswith("/v1/collections/malik/books/"):
                return 404, ct, json.dumps({"message": "Not Found"})

            if path == "/v1/collections/mishkat":
                return 500, ct, json.dumps({"message": "Server Error"})

            return 404, ct, json.dumps({"message": "Not Found"})

        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            snap_dir = tmp / "snapshot"
            snap_dir.mkdir()
            (snap_dir / "sunnah_bundle_2027.01.01.part001of001.json").write_text(
                json.dumps(
                    {
                        "collections": [
                            {
                                "slug": "bulugh",
                                "books": [
                                    {
                                        "bookNumber": "1",
                                        "hadiths": [_snap_hadith("1", 1001, 2001, "<p>Snap 1</p>", "<p>عربي 1</p>")],
                                    }
                                ],
                            },
                            {
                                "slug": "adab",
                                "books": [
                                    {
                                        "bookNumber": "1",
                                        "hadiths": [_snap_hadith("1", 3001, 4001, "<p>Adab 1</p>", "<p>أدب 1</p>")],
                                    }
                                ],
                            },
                            {"slug": "malik", "books": []},
                        ]
                    }
                ),
                encoding="utf-8",
            )

            # Seed one previously published recovery patch for bulugh hadith #2.
            existing_dir = tmp / "existing_recovery"
            existing_dir.mkdir()
            prior_gz = existing_dir / "sunnah_patch_bulugh_2027.01.01-auto.json.gzbin"
            prior_payload = {
                "format": "sunnah_bundle",
                "schemaVersion": 1,
                "collections": [
                    {
                        "slug": "bulugh",
                        "books": [
                            {
                                "bookNumber": "1",
                                "hadiths": [_snap_hadith("2", 1002, 2002, "<p>Prior patch 2</p>", "<p>عربي 2</p>")],
                            }
                        ],
                    }
                ],
            }
            prior_bytes = gzip.compress(json.dumps(prior_payload).encode("utf-8"))
            prior_gz.write_bytes(prior_bytes)
            (existing_dir / "manifest.json").write_text(
                json.dumps(
                    {
                        "schemaVersion": 1,
                        "source": "sunnah.com",
                        "patches": [
                            {
                                "patchId": "bulugh-2027.01.01-auto",
                                "targetCollection": "bulugh",
                                "sourceVersion": "2027.01.01-auto",
                                "generatedAtUtc": "2027-01-01T04:15:00+00:00",
                                "bundleFile": prior_gz.name,
                                "bundleSha256": "0" * 64,
                                "bundleSizeBytes": len(prior_bytes),
                            }
                        ],
                    }
                ),
                encoding="utf-8",
            )

            clock = FakeClock()
            client = SunnahApiClient(
                api_key="auto-sync-secret-key",
                http_get=fake_get,
                sleep_fn=clock.sleep,
                monotonic_fn=clock.monotonic,
                max_retries=0,
            )
            work_dir = tmp / "work"
            stage_dir = tmp / "stage"

            report = run_auto_sync(
                client=client,
                snapshot_dir=snap_dir,
                work_dir=work_dir,
                staged_release_dir=stage_dir,
                existing_patches_dir=existing_dir,
                collections=["bulugh", "adab", "malik", "mishkat"],
                run_version="2027.01.02-auto",
            )

            self.assertTrue(report["hasNewPatches"])
            self.assertEqual(report["collectionsChecked"], 4)
            self.assertEqual(report["totals"]["newRecordsFound"], 1)
            self.assertEqual(report["totals"]["correctedRecordsFound"], 0)
            self.assertEqual(report["totals"]["publishedRecords"], 1)
            self.assertEqual(report["totals"]["patchesStaged"], 1)
            self.assertEqual(report["totals"]["totalManifestPatches"], 2)
            self.assertEqual(report["totals"]["noChanges"], 1)
            self.assertEqual(report["totals"]["unavailableAtSource"], 1)
            self.assertEqual(report["totals"]["apiErrors"], 1)
            self.assertEqual(report["publishedPatchIds"], ["bulugh-2027.01.02-auto"])

            # Verify merged manifest preserves prior patch AND adds the new delta-only patch.
            manifest_bytes = (stage_dir / "manifest.json").read_bytes()
            merged_manifest = json.loads(manifest_bytes.decode("utf-8"))
            self.assertEqual(
                [p["patchId"] for p in merged_manifest["patches"]],
                ["bulugh-2027.01.01-auto", "bulugh-2027.01.02-auto"],
            )

            new_gz = stage_dir / report["publishedPatchFiles"][0]
            new_bundle = json.loads(gzip.decompress(new_gz.read_bytes()).decode("utf-8"))
            self.assertEqual(new_bundle["format"], "sunnah_bundle")
            self.assertEqual(new_bundle["schemaVersion"], 1)
            self.assertEqual(len(new_bundle["collections"]), 1)
            hadiths = new_bundle["collections"][0]["books"][0]["hadiths"]
            self.assertEqual([h["hadithNumber"] for h in hadiths], ["3"])

            # Sign and verify merged manifest with ECDSA P-256 just like the workflow.
            priv_pem, pub_pem = _generate_ec_keypair(tmp)
            sig_b64 = sign_manifest_bytes(manifest_bytes, priv_pem)
            self.assertTrue(verify_manifest_bytes(manifest_bytes, sig_b64, pub_pem))

            # Operational summary and report contain zero API key leakage.
            summary_md = render_markdown_summary(report)
            self.assertNotIn("auto-sync-secret-key", json.dumps(report))
            self.assertNotIn("auto-sync-secret-key", summary_md)
            self.assertIn("`bulugh-2027.01.02-auto`", summary_md)
            self.assertIn("`unavailable_at_source`", summary_md)


if __name__ == "__main__":
    unittest.main()
