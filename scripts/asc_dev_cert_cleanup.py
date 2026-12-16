#!/usr/bin/env python3
from __future__ import annotations
"""
Snapshot and revoke ephemeral Apple Development certificates created during a GitHub Actions
iOS build using the App Store Connect API (standard library + openssl only, zero pip deps).

Usage:
  python3 scripts/asc_dev_cert_cleanup.py snapshot <snapshot_file>
  python3 scripts/asc_dev_cert_cleanup.py cleanup  <snapshot_file>

Required env vars:
  ASC_KEY_ID      - App Store Connect API Key ID
  ASC_ISSUER_ID   - App Store Connect Issuer ID
  ASC_KEY_PATH    - Path to decoded AuthKey_<KEY_ID>.p8 file
"""

import base64
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request


API_BASE = "https://api.appstoreconnect.apple.com/v1"
DEV_CERT_TYPES = "DEVELOPMENT,IOS_DEVELOPMENT"


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def der_ecdsa_to_raw_rs(der: bytes, part_len: int = 32) -> bytes:
    """Convert an ASN.1 DER-encoded ECDSA signature into raw 64-byte R || S for JWT ES256."""
    idx = 0
    if len(der) < 8 or der[idx] != 0x30:
        raise ValueError("Invalid DER ECDSA signature header")
    idx += 1
    seq_len = der[idx]
    idx += 1
    if seq_len & 0x80:
        len_bytes = seq_len & 0x7F
        idx += len_bytes

    def read_int(pos: int) -> tuple[bytes, int]:
        if der[pos] != 0x02:
            raise ValueError("Expected ASN.1 INTEGER tag")
        pos += 1
        n = der[pos]
        pos += 1
        raw = der[pos : pos + n]
        pos += n
        # Strip leading sign-padding 0x00 bytes, then left-pad to 32 bytes
        raw = raw.lstrip(b"\x00")
        if len(raw) > part_len:
            raise ValueError(f"ECDSA integer too long ({len(raw)} bytes)")
        return raw.rjust(part_len, b"\x00"), pos

    r, idx = read_int(idx)
    s, idx = read_int(idx)
    return r + s


def build_asc_jwt(key_id: str, issuer_id: str, key_path: str) -> str:
    now = int(time.time())
    header = {"alg": "ES256", "kid": key_id, "typ": "JWT"}
    payload = {
        "iss": issuer_id,
        "iat": now,
        "exp": now + 600,
        "aud": "appstoreconnect-v1",
    }
    signing_input = (
        f"{b64url(json.dumps(header, separators=(',', ':')).encode('utf-8'))}."
        f"{b64url(json.dumps(payload, separators=(',', ':')).encode('utf-8'))}"
    ).encode("ascii")

    proc = subprocess.run(
        ["openssl", "dgst", "-sha256", "-sign", key_path],
        input=signing_input,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        check=True,
    )
    raw_sig = der_ecdsa_to_raw_rs(proc.stdout, part_len=32)
    return f"{signing_input.decode('ascii')}.{b64url(raw_sig)}"


def list_dev_cert_ids(token: str) -> list[str]:
    url = f"{API_BASE}/certificates?filter[certificateType]={DEV_CERT_TYPES}&limit=200"
    req = urllib.request.Request(
        url,
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/json",
        },
        method="GET",
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        body = json.loads(resp.read().decode("utf-8"))
    return [item["id"] for item in body.get("data", []) if "id" in item]


def revoke_cert(token: str, cert_id: str) -> None:
    url = f"{API_BASE}/certificates/{cert_id}"
    req = urllib.request.Request(
        url,
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/json",
        },
        method="DELETE",
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        _ = resp.read()


def main() -> int:
    if len(sys.argv) != 3 or sys.argv[1] not in ("snapshot", "cleanup"):
        print("Usage: asc_dev_cert_cleanup.py <snapshot|cleanup> <snapshot_file>", file=sys.stderr)
        return 2

    action = sys.argv[1]
    snapshot_path = sys.argv[2]

    key_id = os.environ.get("ASC_KEY_ID", "").strip()
    issuer_id = os.environ.get("ASC_ISSUER_ID", "").strip()
    key_path = os.environ.get("ASC_KEY_PATH", "").strip()

    if not key_id or not issuer_id or not key_path or not os.path.exists(key_path):
        print(f"[asc-cert-cleanup] Skipping {action}: ASC credentials/key file unavailable.")
        return 0

    try:
        token = build_asc_jwt(key_id, issuer_id, key_path)
    except Exception as exc:
        print(f"[asc-cert-cleanup] Warning: could not sign ASC JWT ({exc}); skipping {action}.")
        return 0

    if action == "snapshot":
        try:
            ids = list_dev_cert_ids(token)
            with open(snapshot_path, "w", encoding="utf-8") as f:
                json.dump(ids, f)
            print(f"[asc-cert-cleanup] Recorded {len(ids)} pre-existing Development certificate(s).")
        except Exception as exc:
            print(f"[asc-cert-cleanup] Warning: snapshot failed ({exc}); continuing build.")
        return 0

    # action == "cleanup"
    if not os.path.exists(snapshot_path):
        print("[asc-cert-cleanup] No pre-build snapshot found; skipping cleanup.")
        return 0

    try:
        with open(snapshot_path, "r", encoding="utf-8") as f:
            before_ids = set(json.load(f))
        after_ids = list_dev_cert_ids(token)
        new_ids = [cid for cid in after_ids if cid not in before_ids]
        if not new_ids:
            print("[asc-cert-cleanup] No newly minted Development certificates to revoke.")
            return 0
        for cid in new_ids:
            try:
                revoke_cert(token, cid)
                print(f"[asc-cert-cleanup] Revoked ephemeral CI Development certificate: {cid}")
            except urllib.error.HTTPError as http_err:
                print(f"[asc-cert-cleanup] Warning: failed to revoke {cid} (HTTP {http_err.code}).")
    except Exception as exc:
        print(f"[asc-cert-cleanup] Warning: cleanup failed ({exc}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
