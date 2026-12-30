#!/usr/bin/env python3
"""Bundle i18n/legal/*.json into composeApp/src/webMain/resources/legal-data.js."""
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
LEGAL_DIR = ROOT / "i18n" / "legal"
OUT_FILE = ROOT / "composeApp" / "src" / "webMain" / "resources" / "legal-data.js"
LOCALES = ["en", "es", "pt", "fr", "de", "it", "pl", "cs", "nl", "sv", "nb", "fi"]


def main() -> int:
    en_path = LEGAL_DIR / "en.json"
    en = json.loads(en_path.read_text(encoding="utf-8"))
    expected_keys = set(en.keys())

    data = {}
    errors = []
    for loc in LOCALES:
        p = LEGAL_DIR / f"{loc}.json"
        if not p.exists():
            errors.append(f"Missing {p}")
            continue
        d = json.loads(p.read_text(encoding="utf-8"))
        missing = sorted(expected_keys - set(d.keys()))
        extra = sorted(set(d.keys()) - expected_keys)
        if missing:
            errors.append(f"{loc}: missing keys {missing}")
        if extra:
            errors.append(f"{loc}: extra keys {extra}")
        data[loc] = d

    if errors:
        for e in errors:
            print("ERROR:", e, file=sys.stderr)
        return 1

    payload = json.dumps(data, ensure_ascii=False, separators=(",", ":"))
    OUT_FILE.write_text(f"window.RANGEVAULT_LEGAL_I18N = {payload};\n", encoding="utf-8")
    print(f"Generated {OUT_FILE} ({len(data)} locales, {len(expected_keys)} keys each, {OUT_FILE.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
