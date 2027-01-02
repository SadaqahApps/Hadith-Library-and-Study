"""Signs, merges, and verifies detached ECDSA P-256 signatures for Sunnah recovery manifests.

Uses Python stdlib + system `openssl` CLI only (no third-party pip packages required).
Produces signatures compatible with Java/Android `Signature.getInstance("SHA256withECDSA")`
and X.509 SPKI DER Base64 public keys.
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Any, Dict

HEX_SHA256_RE = re.compile(r"^[0-9a-fA-F]{64}$")
SAFE_FILE_RE = re.compile(r"^[A-Za-z0-9._-]+\.(json|gzbin)$")
SAFE_SLUG_RE = re.compile(r"^[a-z0-9_-]+$")


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def sign_manifest_bytes(manifest_bytes: bytes, private_key_pem: bytes) -> str:
    """Signs raw manifest bytes with ECDSA P-256 / SHA-256, returning Base64 ASN.1 DER signature."""
    with tempfile.TemporaryDirectory() as tmpdir:
        tmp = Path(tmpdir)
        key_path = tmp / "private.pem"
        data_path = tmp / "manifest.json"
        sig_path = tmp / "manifest.sig.der"
        key_path.write_bytes(private_key_pem)
        key_path.chmod(0o600)
        data_path.write_bytes(manifest_bytes)
        subprocess.run(
            [
                "openssl",
                "dgst",
                "-sha256",
                "-sign",
                str(key_path),
                "-out",
                str(sig_path),
                str(data_path),
            ],
            check=True,
            capture_output=True,
        )
        return base64.b64encode(sig_path.read_bytes()).decode("ascii")


def verify_manifest_bytes(
    manifest_bytes: bytes, signature_b64: str, public_key_pem: bytes
) -> bool:
    """Verifies a detached Base64 ASN.1 DER ECDSA-SHA256 signature against raw manifest bytes."""
    sig_clean = "".join(signature_b64.split())
    try:
        sig_der = base64.b64decode(sig_clean, validate=True)
    except Exception:
        return False
    with tempfile.TemporaryDirectory() as tmpdir:
        tmp = Path(tmpdir)
        pub_path = tmp / "public.pem"
        data_path = tmp / "manifest.json"
        sig_path = tmp / "manifest.sig.der"
        pub_path.write_bytes(public_key_pem)
        data_path.write_bytes(manifest_bytes)
        sig_path.write_bytes(sig_der)
        result = subprocess.run(
            [
                "openssl",
                "dgst",
                "-sha256",
                "-verify",
                str(pub_path),
                "-signature",
                str(sig_path),
                str(data_path),
            ],
            check=False,
            capture_output=True,
        )
        return result.returncode == 0


def derive_public_key_pem_and_spki_b64(private_key_pem: bytes) -> tuple[bytes, str]:
    """Derives PEM public key and X.509 SPKI DER Base64 string for Android embedding."""
    with tempfile.TemporaryDirectory() as tmpdir:
        tmp = Path(tmpdir)
        priv_path = tmp / "private.pem"
        pub_pem_path = tmp / "public.pem"
        pub_der_path = tmp / "public.der"
        priv_path.write_bytes(private_key_pem)
        priv_path.chmod(0o600)
        subprocess.run(
            ["openssl", "pkey", "-in", str(priv_path), "-pubout", "-out", str(pub_pem_path)],
            check=True,
            capture_output=True,
        )
        subprocess.run(
            [
                "openssl",
                "pkey",
                "-in",
                str(priv_path),
                "-pubout",
                "-outform",
                "DER",
                "-out",
                str(pub_der_path),
            ],
            check=True,
            capture_output=True,
        )
        return pub_pem_path.read_bytes(), base64.b64encode(pub_der_path.read_bytes()).decode("ascii")


def merge_recovery_manifest(
    existing_manifest_path: Path | None,
    patch_manifest_path: Path,
    patch_file_path: Path,
    output_manifest_path: Path,
) -> Dict[str, Any]:
    """Validates a single recovery patch manifest + file checksum and merges into manifest.json."""
    entry = json.loads(patch_manifest_path.read_text(encoding="utf-8"))
    patch_id = str(entry.get("patchId", "")).strip()
    slug = str(entry.get("targetCollection", "")).strip()
    version = str(entry.get("sourceVersion", "")).strip()
    bundle_file = str(entry.get("bundleFile", "")).strip()
    expected_sha = str(entry.get("bundleSha256", "")).strip()
    expected_size = int(entry.get("bundleSizeBytes", 0))

    if not patch_id:
        raise ValueError("Patch manifest missing patchId.")
    if not SAFE_SLUG_RE.match(slug):
        raise ValueError(f"Invalid targetCollection slug: {slug!r}")
    if not version:
        raise ValueError("Patch manifest missing sourceVersion.")
    if not SAFE_FILE_RE.match(bundle_file) or ".." in bundle_file:
        raise ValueError(f"Invalid bundleFile name: {bundle_file!r}")
    if not HEX_SHA256_RE.match(expected_sha):
        raise ValueError("Patch manifest missing valid 64-hex bundleSha256.")
    if not patch_file_path.exists():
        raise FileNotFoundError(f"Patch file missing: {patch_file_path}")

    actual_size = patch_file_path.stat().st_size
    actual_sha = sha256_file(patch_file_path)
    if actual_size != expected_size or actual_size <= 0:
        raise ValueError(f"Patch size mismatch: expected={expected_size}, actual={actual_size}")
    if actual_sha.lower() != expected_sha.lower():
        raise ValueError(f"Patch SHA-256 mismatch: expected={expected_sha}, actual={actual_sha}")

    if existing_manifest_path and existing_manifest_path.exists():
        manifest = json.loads(existing_manifest_path.read_text(encoding="utf-8"))
        if manifest.get("schemaVersion") != 1 or manifest.get("source") != "sunnah.com":
            raise ValueError("Existing recovery manifest has invalid schemaVersion or source.")
    else:
        manifest = {"schemaVersion": 1, "source": "sunnah.com", "patches": []}

    patches = [p for p in manifest.get("patches", []) if p.get("patchId") != patch_id]
    entry_out: Dict[str, Any] = {
        "patchId": patch_id,
        "targetCollection": slug,
        "sourceVersion": version,
        "generatedAtUtc": str(entry.get("generatedAtUtc", "")),
        "bundleFile": bundle_file,
        "bundleSha256": actual_sha,
        "bundleSizeBytes": actual_size,
        "counts": entry.get("counts", {}),
        "attribution": str(entry.get("attribution", "Sunnah.com API v1 (https://sunnah.com)")),
    }
    patch_mode = str(entry.get("patchMode", "")).strip()
    if patch_mode:
        entry_out["patchMode"] = patch_mode
    patches.append(entry_out)
    manifest["patches"] = sorted(patches, key=lambda p: str(p.get("patchId", "")))
    output_manifest_path.parent.mkdir(parents=True, exist_ok=True)
    output_manifest_path.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return manifest


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Merge, sign, and verify Sunnah recovery manifests.")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_merge = sub.add_parser("merge", help="Validate and merge a patch manifest into manifest.json")
    p_merge.add_argument("--existing", type=Path, default=None)
    p_merge.add_argument("--patch-manifest", type=Path, required=True)
    p_merge.add_argument("--patch-file", type=Path, required=True)
    p_merge.add_argument("--output", type=Path, required=True)

    p_sign = sub.add_parser("sign", help="Sign manifest.json with ECDSA P-256 private key PEM")
    p_sign.add_argument("--manifest", type=Path, required=True)
    p_sign.add_argument("--private-key", type=Path, required=True)
    p_sign.add_argument("--signature-out", type=Path, required=True)
    p_sign.add_argument("--verify", action="store_true")

    args = parser.parse_args(argv)
    if args.cmd == "merge":
        merged = merge_recovery_manifest(
            existing_manifest_path=args.existing,
            patch_manifest_path=args.patch_manifest,
            patch_file_path=args.patch_file,
            output_manifest_path=args.output,
        )
        print(f"Merged manifest with {len(merged['patches'])} patch(es) -> {args.output}")
        return 0

    if args.cmd == "sign":
        manifest_bytes = args.manifest.read_bytes()
        private_pem = args.private_key.read_bytes()
        sig_b64 = sign_manifest_bytes(manifest_bytes, private_pem)
        args.signature_out.write_text(sig_b64 + "\n", encoding="utf-8")
        if args.verify:
            pub_pem, _ = derive_public_key_pem_and_spki_b64(private_pem)
            if not verify_manifest_bytes(manifest_bytes, sig_b64, pub_pem):
                print("ERROR: Self-verification of manifest signature failed!", file=sys.stderr)
                return 1
        print(f"Signed manifest -> {args.signature_out}")
        return 0

    return 1


if __name__ == "__main__":
    sys.exit(main())
