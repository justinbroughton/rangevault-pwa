#!/usr/bin/env python3
"""
Extracts all tr(en, es) and tr(isEs, en, es) calls from composeApp/src/commonMain Kotlin sources
into i18n/strings/en.json and i18n/strings/es.json, rewriting call sites to t("key", ...) or
L10n.str(locale, "key", ...).

Usage:
  python scripts/extract_i18n.py --dry-run   # Inspect parsed calls and edge cases without editing
  python scripts/extract_i18n.py --apply     # Write JSON catalogs and rewrite Kotlin files
"""

from __future__ import annotations

import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
COMMON_MAIN = ROOT / "composeApp" / "src" / "commonMain" / "kotlin"
STRINGS_DIR = ROOT / "i18n" / "strings"

SKIP_FILES = {
    COMMON_MAIN / "com" / "rangevault" / "i18n" / "L10n.kt",
}

FILE_PREFIX_MAP = {
    "AuthScreen.kt": "auth",
    "DashboardScreen.kt": "dash",
    "SessionLoggerScreen.kt": "session",
    "SessionsLogScreen.kt": "sessions",
    "AnalyticsScreen.kt": "analytics",
    "RangesScreen.kt": "ranges",
    "FirearmsScreen.kt": "firearms",
    "DataImportExportScreen.kt": "settings",
    "PendingRangeVisitsScreen.kt": "visits",
    "DryFireTimerDialog.kt": "dryfire",
    "DryFireClickReportDialog.kt": "dfreport",
    "DryFireSafetyCheckDialog.kt": "dfsafety",
    "TargetAnalyzerDialog.kt": "target",
    "PartnerShopComponents.kt": "partner",
    "PaywallDialog.kt": "paywall",
    "ComboDropdownField.kt": "combo",
    "IsoDatePickerField.kt": "datepicker",
    "CoachmarkBubble.kt": "coachmark",
    "RangeVaultApp.kt": "app",
    "RangeVaultViewModel.kt": "vm",
    "ProFeatureGate.kt": "pro",
    "DryFireAcousticEngine.kt": "acoustic",
    "SessionHistoryHelper.kt": "history",
}

IDENT_START = re.compile(r"[A-Za-z_]")
IDENT_CONT = re.compile(r"[A-Za-z0-9_]")


def is_word_char(ch: str) -> bool:
    return ch.isalnum() or ch == "_"


def skip_ws_and_comments(src: str, i: int) -> int:
    n = len(src)
    while i < n:
        if src[i].isspace():
            i += 1
        elif src.startswith("//", i):
            nl = src.find("\n", i)
            i = n if nl == -1 else nl + 1
        elif src.startswith("/*", i):
            end = src.find("*/", i + 2)
            i = n if end == -1 else end + 2
        else:
            break
    return i


def parse_kotlin_string(src: str, start: int) -> tuple[str, list[tuple[str, str]], int] | None:
    """
    Parses a double-quoted Kotlin string starting at src[start] == '"'.
    Returns (template_with_markers, expr_list, end_index_exclusive) or None if triple-quoted/invalid.
    Inside template_with_markers, interpolations are marked with sentinel \x00EXPR{k}\x00
    where expr_list[k] = (raw_expr_code, raw_token).
    """
    n = len(src)
    if start >= n or src[start] != '"':
        return None
    if src.startswith('"""', start):
        return None

    i = start + 1
    out: list[str] = []
    exprs: list[tuple[str, str]] = []

    while i < n:
        ch = src[i]
        if ch == "\\":
            if i + 1 >= n:
                return None
            nxt = src[i + 1]
            if nxt == "n":
                out.append("\n")
            elif nxt == "r":
                out.append("\r")
            elif nxt == "t":
                out.append("\t")
            elif nxt == '"':
                out.append('"')
            elif nxt == "\\":
                out.append("\\")
            elif nxt == "$":
                out.append("$")
            elif nxt == "'":
                out.append("'")
            elif nxt == "b":
                out.append("\b")
            elif nxt == "u" and i + 5 < n:
                code = int(src[i + 2 : i + 6], 16)
                out.append(chr(code))
                i += 6
                continue
            else:
                out.append(nxt)
            i += 2
            continue
        if ch == '"':
            return ("".join(out), exprs, i + 1)
        if ch == "$":
            if i + 1 < n and src[i + 1] == "{":
                # Parse balanced braces (handling nested strings & comments)
                j = i + 2
                depth = 1
                while j < n and depth > 0:
                    cj = src[j]
                    if cj == '"':
                        # skip nested string literal
                        j += 1
                        while j < n:
                            if src[j] == "\\":
                                j += 2
                            elif src[j] == '"':
                                j += 1
                                break
                            else:
                                j += 1
                        continue
                    if cj == "'":
                        j += 1
                        while j < n:
                            if src[j] == "\\":
                                j += 2
                            elif src[j] == "'":
                                j += 1
                                break
                            else:
                                j += 1
                        continue
                    if cj == "{":
                        depth += 1
                    elif cj == "}":
                        depth -= 1
                        if depth == 0:
                            break
                    j += 1
                if depth != 0:
                    return None
                expr_code = src[i + 2 : j].strip()
                raw_tok = src[i : j + 1]
                idx = len(exprs)
                exprs.append((expr_code, raw_tok))
                out.append(f"\x00EXPR{idx}\x00")
                i = j + 1
                continue
            elif i + 1 < n and IDENT_START.match(src[i + 1]):
                j = i + 2
                while j < n and IDENT_CONT.match(src[j]):
                    j += 1
                expr_code = src[i + 1 : j]
                raw_tok = src[i:j]
                idx = len(exprs)
                exprs.append((expr_code, raw_tok))
                out.append(f"\x00EXPR{idx}\x00")
                i = j
                continue
            else:
                out.append("$")
                i += 1
                continue
        out.append(ch)
        i += 1
    return None


def parse_call_args(src: str, open_paren: int) -> tuple[list[tuple[int, int]], int] | None:
    """
    Given src[open_paren] == '(', splits top-level comma-separated argument spans
    and returns ([(start, end), ...], close_paren_index).
    """
    n = len(src)
    i = open_paren + 1
    depth = 1
    args: list[tuple[int, int]] = []
    arg_start = i

    while i < n:
        ch = src[i]
        if src.startswith("//", i):
            nl = src.find("\n", i)
            i = n if nl == -1 else nl + 1
            continue
        if src.startswith("/*", i):
            end = src.find("*/", i + 2)
            i = n if end == -1 else end + 2
            continue
        if ch == '"':
            if src.startswith('"""', i):
                end = src.find('"""', i + 3)
                if end == -1:
                    return None
                i = end + 3
                continue
            parsed = parse_kotlin_string(src, i)
            if parsed is None:
                return None
            i = parsed[2]
            continue
        if ch == "'":
            i += 1
            while i < n:
                if src[i] == "\\":
                    i += 2
                elif src[i] == "'":
                    i += 1
                    break
                else:
                    i += 1
            continue
        if ch in "([{":
            depth += 1
            i += 1
            continue
        if ch in ")]}":
            depth -= 1
            if depth == 0:
                if ch != ")":
                    return None
                if src[arg_start:i].strip():
                    args.append((arg_start, i))
                return (args, i)
            i += 1
            continue
        if ch == "," and depth == 1:
            args.append((arg_start, i))
            arg_start = i + 1
            i += 1
            continue
        i += 1
    return None


def make_slug(text: str, max_len: int = 38) -> str:
    # Remove placeholder markers before slugifying
    clean = re.sub(r"\{\d+\}", "", text)
    clean = re.sub(r"[^A-Za-z0-9]+", "_", clean).strip("_").lower()
    if not clean:
        clean = "label"
    if len(clean) > max_len:
        clean = clean[:max_len].rstrip("_")
    return clean


def resolve_string_arg(src: str, span: tuple[int, int]) -> tuple[str, list[tuple[str, str]]] | None:
    s = skip_ws_and_comments(src, span[0])
    e = span[1]
    while e > s and src[e - 1].isspace():
        e -= 1
    if s >= e or src[s] != '"':
        return None
    parsed = parse_kotlin_string(src, s)
    if parsed is None:
        return None
    tmpl, exprs, end_pos = parsed
    if end_pos != e:
        return None
    return (tmpl, exprs)


def unify_placeholders(
    en_tmpl: str, en_exprs: list[tuple[str, str]],
    es_tmpl: str, es_exprs: list[tuple[str, str]]
) -> tuple[str, str, list[str]] | None:
    """
    Replaces \x00EXPRk\x00 markers with {idx} where identical expressions share the same idx.
    Returns (en_final, es_final, ordered_args) or None if an inline control-flow expression
    cannot be safely extracted automatically.
    """
    ordered_args: list[str] = []
    expr_to_idx: dict[str, int] = {}

    def has_risky_expr(expr_code: str) -> bool:
        return (
            "if (" in expr_code
            or "if(" in expr_code
            or "when (" in expr_code
            or "when(" in expr_code
            or "{" in expr_code
            or "}" in expr_code
            or "tr(" in expr_code
        )

    def normalize(tmpl: str, exprs: list[tuple[str, str]]) -> str | None:
        res = tmpl
        for k, (code, _raw) in enumerate(exprs):
            if has_risky_expr(code):
                return None
            if code not in expr_to_idx:
                expr_to_idx[code] = len(ordered_args)
                ordered_args.append(code)
            idx = expr_to_idx[code]
            res = res.replace(f"\x00EXPR{k}\x00", f"{{{idx}}}")
        return res

    en_final = normalize(en_tmpl, en_exprs)
    if en_final is None:
        return None
    es_final = normalize(es_tmpl, es_exprs)
    if es_final is None:
        return None

    # Check both use the exact same placeholder set
    ph_re = re.compile(r"\{(\d+)\}")
    if set(ph_re.findall(en_final)) != set(ph_re.findall(es_final)):
        return None

    return (en_final, es_final, ordered_args)


def find_tr_calls(src: str) -> list[tuple[int, int, list[tuple[int, int]]]]:
    """Finds all standalone tr(...) calls outside strings and comments."""
    calls: list[tuple[int, int, list[tuple[int, int]]]] = []
    n = len(src)
    i = 0
    while i < n:
        if src.startswith("//", i):
            nl = src.find("\n", i)
            i = n if nl == -1 else nl + 1
            continue
        if src.startswith("/*", i):
            end = src.find("*/", i + 2)
            i = n if end == -1 else end + 2
            continue
        if src[i] == '"':
            if src.startswith('"""', i):
                end = src.find('"""', i + 3)
                i = n if end == -1 else end + 3
                continue
            parsed = parse_kotlin_string(src, i)
            i = parsed[2] if parsed else i + 1
            continue
        if src[i] == "'":
            i += 1
            while i < n:
                if src[i] == "\\":
                    i += 2
                elif src[i] == "'":
                    i += 1
                    break
                else:
                    i += 1
            continue
        if src.startswith("tr(", i):
            prev = src[i - 1] if i > 0 else " "
            # Skip method calls like obj.tr( or identifiers like str(
            if not is_word_char(prev) and prev != ".":
                res = parse_call_args(src, i + 2)
                if res is not None:
                    args, close_idx = res
                    calls.append((i, close_idx + 1, args))
                    i = close_idx + 1
                    continue
        i += 1
    return calls


def main() -> None:
    dry_run = "--apply" not in sys.argv
    kt_files = sorted(COMMON_MAIN.rglob("*.kt"))

    en_catalog: dict[str, str] = {}
    es_catalog: dict[str, str] = {}
    pair_to_key: dict[tuple[str, str], str] = {}
    used_keys: set[str] = set()

    skipped: list[str] = []
    total_found = 0
    total_converted = 0
    file_replacements: dict[pathlib.Path, tuple[str, list[tuple[int, int, str]]]] = {}

    for path in kt_files:
        if path in SKIP_FILES:
            continue
        src = path.read_text(encoding="utf-8")
        if "tr(" not in src:
            continue

        prefix = FILE_PREFIX_MAP.get(path.name, path.stem.lower())
        calls = find_tr_calls(src)
        if not calls:
            continue

        repls: list[tuple[int, int, str]] = []
        for start, end, args in calls:
            total_found += 1
            line_no = src.count("\n", 0, start) + 1
            rel = path.relative_to(ROOT)

            is_three_arg = len(args) == 3
            if len(args) not in (2, 3):
                skipped.append(f"{rel}:{line_no}: unexpected arg count {len(args)}: {src[start:min(end, start+80)]}")
                continue

            en_span = args[1] if is_three_arg else args[0]
            es_span = args[2] if is_three_arg else args[1]
            flag_expr = src[args[0][0] : args[0][1]].strip() if is_three_arg else None

            en_parsed = resolve_string_arg(src, en_span)
            es_parsed = resolve_string_arg(src, es_span)
            if en_parsed is None or es_parsed is None:
                snippet = src[start:min(end, start + 110)].replace("\n", " ")
                skipped.append(f"{rel}:{line_no}: non-literal arg: {snippet}")
                continue

            unified = unify_placeholders(en_parsed[0], en_parsed[1], es_parsed[0], es_parsed[1])
            if unified is None:
                snippet = src[start:min(end, start + 110)].replace("\n", " ")
                skipped.append(f"{rel}:{line_no}: complex/mismatched expr: {snippet}")
                continue

            en_final, es_final, ordered_args = unified
            pair = (en_final, es_final)
            if pair in pair_to_key:
                key = pair_to_key[pair]
            else:
                slug = make_slug(en_final)
                base_key = f"{prefix}.{slug}"
                key = base_key
                n = 2
                while key in used_keys:
                    key = f"{base_key}_{n}"
                    n += 1
                used_keys.add(key)
                pair_to_key[pair] = key
                en_catalog[key] = en_final
                es_catalog[key] = es_final

            args_suffix = (", " + ", ".join(ordered_args)) if ordered_args else ""
            if is_three_arg:
                locale_expr = f"if ({flag_expr}) AppLocale.ES else AppLocale.EN"
                new_call = f'L10n.str({locale_expr}, "{key}"{args_suffix})'
            else:
                new_call = f't("{key}"{args_suffix})'
            repls.append((start, end, new_call))
            total_converted += 1

        if repls:
            file_replacements[path] = (src, repls)

    print(f"Found {total_found} tr(...) calls, converted {total_converted}, unique keys {len(en_catalog)}, skipped {len(skipped)}.")
    if skipped:
        print("\nSkipped calls (need manual handling):")
        for s in skipped:
            print("  " + s)

    if dry_run:
        print("\nDry run complete (no files modified).")
        return

    STRINGS_DIR.mkdir(parents=True, exist_ok=True)
    (STRINGS_DIR / "en.json").write_text(
        json.dumps(dict(sorted(en_catalog.items())), ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    (STRINGS_DIR / "es.json").write_text(
        json.dumps(dict(sorted(es_catalog.items())), ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )

    for path, (src, repls) in file_replacements.items():
        # Apply replacements from back to front so offsets stay valid
        updated = src
        for start, end, new_call in sorted(repls, key=lambda x: x[0], reverse=True):
            updated = updated[:start] + new_call + updated[end:]
        # Ensure L10n / t / AppLocale imports are present cleanly
        if "import com.rangevault.i18n.tr" in updated:
            imports = []
            if 't("' in updated:
                imports.append("import com.rangevault.i18n.t")
            if "L10n.str(" in updated:
                imports.append("import com.rangevault.i18n.L10n")
            if "AppLocale." in updated:
                imports.append("import com.rangevault.i18n.AppLocale")
            # Keep tr import only if skipped calls remain in this file
            if re.search(r'(?<![A-Za-z0-9_.])tr\(', updated):
                imports.append("import com.rangevault.i18n.tr")
            updated = updated.replace("import com.rangevault.i18n.tr", "\n".join(imports), 1)
        path.write_text(updated, encoding="utf-8")

    print(f"\nApplied! Wrote {STRINGS_DIR / 'en.json'} and {STRINGS_DIR / 'es.json'} and updated {len(file_replacements)} Kotlin files.")


if __name__ == "__main__":
    main()
