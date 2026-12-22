#!/usr/bin/env python3
"""
Export numeric dry-fire click reports from Firestore (`dry_fire_reports`) into local JSON.

Usage:
    python scripts/dryfire_ml/export_firestore_reports.py \
        --credentials C:/path/to/firebase-service-account.json \
        --out scripts/dryfire_ml/data/reports.json

NEVER commit service account keys or exported user reports into this public repo.
"""

import argparse
import json
import os
from datetime import datetime, timezone
from pathlib import Path


def _serialize(value):
    if hasattr(value, "isoformat"):
        return value.isoformat()
    if isinstance(value, dict):
        return {k: _serialize(v) for k, v in value.items()}
    if isinstance(value, list):
        return [_serialize(v) for v in value]
    return value


def main():
    parser = argparse.ArgumentParser(description="Export dry_fire_reports from Firestore.")
    parser.add_argument(
        "--credentials",
        default=os.environ.get("GOOGLE_APPLICATION_CREDENTIALS", ""),
        help="Path to Firebase service account JSON (kept outside git).",
    )
    parser.add_argument(
        "--out",
        default="scripts/dryfire_ml/data/reports.json",
        help="Output JSON file path.",
    )
    parser.add_argument(
        "--limit",
        type=int,
        default=5000,
        help="Maximum documents to export.",
    )
    args = parser.parse_args()

    if not args.credentials or not Path(args.credentials).exists():
        raise SystemExit(
            "Missing Firebase service account JSON. Pass --credentials <path> "
            "or set GOOGLE_APPLICATION_CREDENTIALS."
        )

    import firebase_admin
    from firebase_admin import credentials, firestore

    cred = credentials.Certificate(args.credentials)
    firebase_admin.initialize_app(cred)
    db = firestore.client()

    docs = db.collection("dry_fire_reports").limit(args.limit).stream()
    rows = []
    for doc in docs:
        data = _serialize(doc.to_dict() or {})
        data["_docId"] = doc.id
        rows.append(data)

    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps(rows, indent=2), encoding="utf-8")
    print(f"Exported {len(rows)} reports -> {out_path} at {datetime.now(timezone.utc).isoformat()}")


if __name__ == "__main__":
    main()
