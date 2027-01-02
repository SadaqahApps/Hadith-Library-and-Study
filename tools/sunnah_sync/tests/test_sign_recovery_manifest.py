"""Unit tests for Sunnah recovery manifest merging and ECDSA P-256 signing/verification."""

from __future__ import annotations

import base64
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import sign_recovery_manifest as srm


def _generate_p256_private_key_pem() -> bytes:
    proc = subprocess.run(
        ["openssl", "ecparam", "-name", "prime256v1", "-genkey", "-noout"],
        check=True,
        capture_output=True,
    )
    return proc.stdout


class SignRecoveryManifestTest(unittest.TestCase):
    def test_sign_verify_and_tamper_detection(self) -> None:
        priv_a = _generate_p256_private_key_pem()
        pub_a_pem, spki_a_b64 = srm.derive_public_key_pem_and_spki_b64(priv_a)
        priv_b = _generate_p256_private_key_pem()
        pub_b_pem, _ = srm.derive_public_key_pem_and_spki_b64(priv_b)

        # Ensure derived SPKI is valid DER bytes.
        spki_der = base64.b64decode(spki_a_b64, validate=True)
        self.assertGreater(len(spki_der), 64)

        manifest_bytes = json.dumps(
            {"schemaVersion": 1, "source": "sunnah.com", "patches": []},
            indent=2,
        ).encode("utf-8")

        sig_b64 = srm.sign_manifest_bytes(manifest_bytes, priv_a)
        self.assertTrue(srm.verify_manifest_bytes(manifest_bytes, sig_b64, pub_a_pem))

        # Tampering with a single byte must fail verification.
        tampered = manifest_bytes + b" "
        self.assertFalse(srm.verify_manifest_bytes(tampered, sig_b64, pub_a_pem))

        # Verifying against the wrong public key must fail.
        self.assertFalse(srm.verify_manifest_bytes(manifest_bytes, sig_b64, pub_b_pem))

        # Malformed base64 signature must return False rather than crashing.
        self.assertFalse(srm.verify_manifest_bytes(manifest_bytes, "!!!not-base64!!!", pub_a_pem))

    def test_merge_creates_and_preserves_existing_patches_and_replaces_same_id(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            patch1_file = tmp / "recovery_malik_v1.json.gzbin"
            patch1_file.write_bytes(b"fake-gzip-malik-bytes")
            patch1_manifest = tmp / "patch1_manifest.json"
            patch1_manifest.write_text(
                json.dumps(
                    {
                        "patchId": "malik-2027.01.02",
                        "targetCollection": "malik",
                        "sourceVersion": "2027.01.02-recovery",
                        "generatedAtUtc": "2027-01-02T00:00:00Z",
                        "bundleFile": patch1_file.name,
                        "bundleSha256": srm.sha256_file(patch1_file),
                        "bundleSizeBytes": patch1_file.stat().st_size,
                        "counts": {"collections": 1, "books": 61, "hadiths": 1973},
                    }
                ),
                encoding="utf-8",
            )
            output_manifest = tmp / "manifest.json"

            merged1 = srm.merge_recovery_manifest(None, patch1_manifest, patch1_file, output_manifest)
            self.assertEqual(merged1["schemaVersion"], 1)
            self.assertEqual(merged1["source"], "sunnah.com")
            self.assertEqual([p["patchId"] for p in merged1["patches"]], ["malik-2027.01.02"])

            patch2_file = tmp / "recovery_bulugh_v1.json.gzbin"
            patch2_file.write_bytes(b"fake-gzip-bulugh-bytes")
            patch2_manifest = tmp / "patch2_manifest.json"
            patch2_manifest.write_text(
                json.dumps(
                    {
                        "patchId": "bulugh-2027.01.03",
                        "targetCollection": "bulugh",
                        "sourceVersion": "2027.01.03-recovery",
                        "generatedAtUtc": "2027-01-03T00:00:00Z",
                        "bundleFile": patch2_file.name,
                        "bundleSha256": srm.sha256_file(patch2_file),
                        "bundleSizeBytes": patch2_file.stat().st_size,
                        "counts": {"collections": 1, "books": 16, "hadiths": 1389},
                    }
                ),
                encoding="utf-8",
            )

            merged2 = srm.merge_recovery_manifest(
                output_manifest, patch2_manifest, patch2_file, output_manifest
            )
            self.assertEqual(
                [p["patchId"] for p in merged2["patches"]],
                ["bulugh-2027.01.03", "malik-2027.01.02"],
            )

    def test_merge_rejects_bad_checksum_size_filename_and_slug(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            patch_file = tmp / "recovery_malik.json.gzbin"
            patch_file.write_bytes(b"payload-bytes")
            valid_sha = srm.sha256_file(patch_file)
            valid_size = patch_file.stat().st_size
            output_manifest = tmp / "manifest.json"

            base = {
                "patchId": "malik-v1",
                "targetCollection": "malik",
                "sourceVersion": "2027.01.02-recovery",
                "bundleFile": patch_file.name,
                "bundleSha256": valid_sha,
                "bundleSizeBytes": valid_size,
            }

            cases = [
                {**base, "bundleSha256": "0" * 64},
                {**base, "bundleSizeBytes": valid_size + 1},
                {**base, "bundleFile": "../evil.json.gzbin"},
                {**base, "targetCollection": "Bad Slug!"},
            ]
            for idx, entry in enumerate(cases):
                pm = tmp / f"bad_{idx}.json"
                pm.write_text(json.dumps(entry), encoding="utf-8")
                with self.assertRaises(ValueError):
                    srm.merge_recovery_manifest(None, pm, patch_file, output_manifest)

    def test_cli_merge_and_sign_with_self_verify(self) -> None:
        priv = _generate_p256_private_key_pem()
        pub_pem, _ = srm.derive_public_key_pem_and_spki_b64(priv)
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            patch_file = tmp / "malik.json.gzbin"
            patch_file.write_bytes(b"sample-patch-content")
            patch_manifest = tmp / "recovery_manifest.json"
            patch_manifest.write_text(
                json.dumps(
                    {
                        "patchId": "malik-2027.01.02",
                        "targetCollection": "malik",
                        "sourceVersion": "2027.01.02-recovery",
                        "bundleFile": patch_file.name,
                        "bundleSha256": srm.sha256_file(patch_file),
                        "bundleSizeBytes": patch_file.stat().st_size,
                    }
                ),
                encoding="utf-8",
            )
            out_manifest = tmp / "manifest.json"
            priv_path = tmp / "priv.pem"
            priv_path.write_bytes(priv)
            sig_path = tmp / "manifest.json.sig"

            rc_merge = srm.main(
                [
                    "merge",
                    "--patch-manifest",
                    str(patch_manifest),
                    "--patch-file",
                    str(patch_file),
                    "--output",
                    str(out_manifest),
                ]
            )
            self.assertEqual(rc_merge, 0)

            rc_sign = srm.main(
                [
                    "sign",
                    "--manifest",
                    str(out_manifest),
                    "--private-key",
                    str(priv_path),
                    "--signature-out",
                    str(sig_path),
                    "--verify",
                ]
            )
            self.assertEqual(rc_sign, 0)
            self.assertTrue(
                srm.verify_manifest_bytes(
                    out_manifest.read_bytes(),
                    sig_path.read_text(encoding="utf-8"),
                    pub_pem,
                )
            )


if __name__ == "__main__":
    unittest.main()
