#!/usr/bin/env python3
"""
Train the RangeVault Stage-2 dry-fire click classifier from exported `dry_fire_reports`
JSON files, run honest Leave-One-Firearm-Out & Leave-One-Device-Out scoring, print an
old-vs-new scorecard, and export pure Kotlin weights to DryFireClickModelWeights.kt.

Zero cloud GPUs or runtime ML SDKs required: the exported model runs identically in
pure Kotlin across Android, iOS, and Web.
"""

import argparse
import json
from pathlib import Path
from typing import Dict, List, Tuple

import numpy as np
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import precision_score, recall_score, roc_auc_score
from sklearn.model_selection import LeaveOneGroupOut

FEATURE_NAMES = [
    "peak",
    "crest_factor",
    "centroid_khz",
    "hi_lo_ratio",
    "pct_10k",
    "pct_12k",
    "abs_10k",
    "abs_12k",
    "dur20_ms",
    "e20",
    "tail",
    "e6",
    "tail_over_e20",
    "tail_over_early",
    "is_quiet_striker",
] + [f"band_{i}" for i in range(16)]

DEFAULT_KOTLIN_OUT = Path(
    "composeApp/src/commonMain/kotlin/com/rangevault/domain/DryFireClickModelWeights.kt"
)


def extract_features(ev: Dict, click_class: str) -> np.ndarray:
    e20 = float(ev.get("e20") or 0.0)
    e6 = float(ev.get("e6") or 0.0)
    tail = float(ev.get("tail") or 0.0)
    tail_over_e20 = float(np.clip(tail / e20, 0.0, 2.0)) if e20 > 1e-6 else 0.0
    tail_over_early = float(np.clip(tail / e6, 0.0, 4.0)) if e6 > 1e-6 else 0.0
    bands = list(ev.get("bandSpectrum") or [])
    feats = [
        float(np.clip(float(ev.get("peak") or 0.0), 0.0, 1.0)),
        float(np.clip(float(ev.get("crestFactor") or 0.0), 0.0, 20.0)),
        float(np.clip(float(ev.get("centroidHz") or 0.0) / 1000.0, 0.0, 24.0)),
        float(np.clip(float(ev.get("hiLoRatio") or 0.0), 0.0, 60.0)),
        float(np.clip(float(ev.get("pct10k") or 0.0), 0.0, 1.0)),
        float(np.clip(float(ev.get("pct12k") or 0.0), 0.0, 1.0)),
        float(np.clip(float(ev.get("abs10k") or 0.0), 0.0, 25.0)),
        float(np.clip(float(ev.get("abs12k") or 0.0), 0.0, 25.0)),
        float(np.clip(float(ev.get("dur20Ms") or 0.0), 0.0, 120.0)),
        float(np.clip(e20, 0.0, 5.0)),
        float(np.clip(tail, 0.0, 5.0)),
        float(np.clip(e6, 0.0, 5.0)),
        tail_over_e20,
        tail_over_early,
        1.0 if str(click_class).upper() == "QUIET_STRIKER" else 0.0,
    ]
    for i in range(16):
        val = float(bands[i]) if i < len(bands) else 0.0
        feats.append(float(np.clip(val, 0.0, 10.0)))
    return np.asarray(feats, dtype=np.float64)


def load_reports(input_paths: List[Path]) -> List[Dict]:
    rows: List[Dict] = []
    for input_path in input_paths:
        if input_path.is_file():
            data = json.loads(input_path.read_text(encoding="utf-8"))
            rows.extend(data if isinstance(data, list) else [data])
        else:
            for p in sorted(input_path.glob("*.json")):
                data = json.loads(p.read_text(encoding="utf-8"))
                if isinstance(data, list):
                    rows.extend(data)
                elif isinstance(data, dict):
                    rows.append(data)
    return rows


def build_dataset(reports: List[Dict]) -> Tuple[np.ndarray, np.ndarray, np.ndarray, np.ndarray, np.ndarray, np.ndarray, Dict[str, int]]:
    xs, ys, firearms, devices, classic, classes = [], [], [], [], [], []
    label_counts = {"trigger_click": 0, "holster_noise": 0, "safety_noise": 0}
    for rep in reports:
        mfr = str(rep.get("manufacturer") or "").strip()
        mdl = str(rep.get("model") or "").strip()
        combined = f"{mfr} {mdl}".strip()
        firearm = (combined or str(rep.get("firearmName") or "unspecified")).strip().lower()
        device = str(rep.get("deviceInfo") or rep.get("platform") or "unknown").strip().lower()
        click_class = str(rep.get("clickClass") or "STANDARD").upper()
        for ev in rep.get("events") or []:
            if ev.get("kind") != "SPIKE":
                continue
            label = str(ev.get("label") or "unlabeled").lower()
            if label == "trigger_click":
                y = 1
                label_counts["trigger_click"] += 1
            elif label in ("holster_noise", "safety_noise"):
                y = 0
                label_counts[label] += 1
            else:
                continue
            xs.append(extract_features(ev, click_class))
            ys.append(y)
            firearms.append(firearm)
            devices.append(device)
            classic.append(1 if ev.get("classicAccepted") else 0)
            classes.append("QUIET_STRIKER" if click_class == "QUIET_STRIKER" else "STANDARD")
    if not xs:
        raise SystemExit(
            "No labeled SPIKE events found (expected label='trigger_click', 'holster_noise', or 'safety_noise'). "
            "Collect guided reports first!"
        )
    return (
        np.vstack(xs),
        np.asarray(ys, dtype=np.int32),
        np.asarray(firearms),
        np.asarray(devices),
        np.asarray(classic, dtype=np.int32),
        np.asarray(classes),
        label_counts,
    )


def eval_group_cv(X: np.ndarray, y: np.ndarray, groups: np.ndarray, name: str, c_val: float) -> float:
    unique = np.unique(groups)
    if len(unique) < 2:
        print(f"  [skip] {name}: need >= 2 distinct groups (have {len(unique)})")
        return float("nan")
    logo = LeaveOneGroupOut()
    oof = np.zeros(len(y), dtype=np.float64)
    for train_idx, test_idx in logo.split(X, y, groups):
        if len(np.unique(y[train_idx])) < 2:
            oof[test_idx] = 0.5
            continue
        mean = X[train_idx].mean(axis=0)
        std = X[train_idx].std(axis=0)
        std[std < 1e-6] = 1.0
        clf = LogisticRegression(alpha=1.0 / max(c_val, 1e-6), class_weight="balanced", max_iter=1000)
        clf.fit((X[train_idx] - mean) / std, y[train_idx])
        oof[test_idx] = clf.predict_proba((X[test_idx] - mean) / std)[:, 1]
    preds = (oof >= 0.52).astype(np.int32)
    auc = roc_auc_score(y, oof) if len(np.unique(y)) == 2 else float("nan")
    rec = recall_score(y, preds, zero_division=0)
    prec = precision_score(y, preds, zero_division=0)
    fpr = float(((preds == 1) & (y == 0)).sum() / max(1, (y == 0).sum()))
    print(f"  {name} ({len(unique)} groups): ROC-AUC={auc:.3f} | Recall={rec:.1%} | Precision={prec:.1%} | False-Positive={fpr:.1%}")
    return float(auc)


def lodo_auc_score(X_fit: np.ndarray, y: np.ndarray, devices: np.ndarray, alpha: float) -> float:
    unique = np.unique(devices)
    if len(unique) < 2 or len(np.unique(y)) < 2:
        return float("nan")
    oof = np.zeros(len(y), dtype=np.float64)
    for train_idx, test_idx in LeaveOneGroupOut().split(X_fit, y, devices):
        if len(np.unique(y[train_idx])) < 2:
            oof[test_idx] = 0.5
            continue
        mean = X_fit[train_idx].mean(axis=0)
        std = X_fit[train_idx].std(axis=0)
        std[std < 1e-6] = 1.0
        clf = LogisticRegression(alpha=alpha, class_weight="balanced", max_iter=1000)
        clf.fit((X_fit[train_idx] - mean) / std, y[train_idx])
        oof[test_idx] = clf.predict_proba((X_fit[test_idx] - mean) / std)[:, 1]
    return float(roc_auc_score(y, oof))


def fmt_array(arr: np.ndarray, per_line: int = 8) -> str:
    items = [f"{float(v):.6f}" for v in arr]
    lines = []
    for i in range(0, len(items), per_line):
        lines.append("        " + ", ".join(items[i : i + per_line]))
    return ",\n".join(lines)


def fit_model(
    X: np.ndarray,
    y: np.ndarray,
    devices: np.ndarray,
    c_val: float,
    drop_class_flag: bool = False,
    force_mask_bands: bool = False,
):
    has_bands = np.abs(X[:, 15:]).sum(axis=1) > 1e-6
    band_coverage = float(has_bands.mean())
    band_device_count = int(len(np.unique(devices[has_bands]))) if has_bands.any() else 0
    active_mask = np.ones(X.shape[1], dtype=bool)
    if drop_class_flag:
        active_mask[14] = False
    if force_mask_bands or band_coverage < 0.50 or band_device_count < 2:
        active_mask[15:] = False
    X_fit = np.where(active_mask, X, 0.0)
    means = X_fit.mean(axis=0)
    stds = X_fit.std(axis=0)
    stds[stds < 1e-6] = 1.0
    clf = LogisticRegression(alpha=1.0 / max(c_val, 1e-6), class_weight="balanced", max_iter=1000)
    clf.fit((X_fit - means) / stds, y)
    weights = np.where(active_mask, clf.coef_[0], 0.0)
    return X_fit, float(clf.intercept_[0]), weights, means, stds, band_coverage, band_device_count


def select_best_config(X: np.ndarray, y: np.ndarray, devices: np.ndarray, drop_class_flag: bool):
    """Selects (mask_bands, alpha) per class by honest Leave-One-Device-Out ROC-AUC.
    Only enables 16-bin bandSpectrum when it improves LODO AUC by >= 0.01 over NO-BANDS.
    """
    has_bands = np.abs(X[:, 15:]).sum(axis=1) > 1e-6
    band_coverage = float(has_bands.mean())
    band_device_count = int(len(np.unique(devices[has_bands]))) if has_bands.any() else 0
    allow_bands = band_coverage >= 0.50 and band_device_count >= 2

    best_nobands = None  # (auc, alpha)
    for alpha in (1.0, 5.0):
        Xn = X.copy()
        if drop_class_flag:
            Xn[:, 14] = 0.0
        Xn[:, 15:] = 0.0
        auc = lodo_auc_score(Xn, y, devices, alpha)
        if best_nobands is None or (not np.isnan(auc) and auc > best_nobands[0]):
            best_nobands = (auc, alpha)

    best_bands = None
    if allow_bands:
        for alpha in (1.0, 5.0):
            Xb = X.copy()
            if drop_class_flag:
                Xb[:, 14] = 0.0
            auc = lodo_auc_score(Xb, y, devices, alpha)
            if best_bands is None or (not np.isnan(auc) and auc > best_bands[0]):
                best_bands = (auc, alpha)

    use_bands = False
    chosen_alpha = best_nobands[1]
    if best_bands is not None and not np.isnan(best_bands[0]) and not np.isnan(best_nobands[0]):
        if best_bands[0] >= best_nobands[0] + 0.01:
            use_bands = True
            chosen_alpha = best_bands[1]
    return not use_bands, chosen_alpha, best_nobands, best_bands


def write_kotlin_weights(
    out_path: Path,
    version: str,
    sample_count: int,
    global_model: Tuple[float, np.ndarray, np.ndarray, np.ndarray],
    standard_model: Tuple[int, float, np.ndarray, np.ndarray, np.ndarray],
    quiet_model: Tuple[int, float, np.ndarray, np.ndarray, np.ndarray],
):
    g_int, g_w, g_m, g_s = global_model
    s_n, s_int, s_w, s_m, s_s = standard_model
    q_n, q_int, q_w, q_m, q_s = quiet_model
    content = f"""package com.rangevault.domain

/**
 * Generated numeric weights for [DryFireClickModel].
 *
 * Replace this file automatically by running:
 *   python scripts/dryfire_ml/train.py --input <exported_reports_dir>
 */
object DryFireClickModelWeights {{
    const val MODEL_VERSION: String = "{version}"
    const val TRAINING_SAMPLE_COUNT: Int = {sample_count}
    const val STANDARD_SAMPLE_COUNT: Int = {s_n}
    const val QUIET_SAMPLE_COUNT: Int = {q_n}
    const val INTERCEPT: Double = {g_int:.6f}

    // Matches DryFireClickModel.FEATURE_NAMES ({len(FEATURE_NAMES)} features)
    val WEIGHTS: DoubleArray = doubleArrayOf(
{fmt_array(g_w)}
    )

    val FEATURE_MEANS: DoubleArray = doubleArrayOf(
{fmt_array(g_m)}
    )

    val FEATURE_STDS: DoubleArray = doubleArrayOf(
{fmt_array(g_s)}
    )

    const val STANDARD_INTERCEPT: Double = {s_int:.6f}
    val STANDARD_WEIGHTS: DoubleArray = doubleArrayOf(
{fmt_array(s_w)}
    )

    val STANDARD_MEANS: DoubleArray = doubleArrayOf(
{fmt_array(s_m)}
    )

    val STANDARD_STDS: DoubleArray = doubleArrayOf(
{fmt_array(s_s)}
    )

    const val QUIET_INTERCEPT: Double = {q_int:.6f}
    val QUIET_WEIGHTS: DoubleArray = doubleArrayOf(
{fmt_array(q_w)}
    )

    val QUIET_MEANS: DoubleArray = doubleArrayOf(
{fmt_array(q_m)}
    )

    val QUIET_STDS: DoubleArray = doubleArrayOf(
{fmt_array(q_s)}
    )
}}
"""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(content, encoding="utf-8")
    print(f"Wrote {out_path} ({version}, {sample_count} samples: STANDARD={s_n}, QUIET_STRIKER={q_n})")


def main():
    parser = argparse.ArgumentParser(description="Train RangeVault dry-fire click classifier.")
    parser.add_argument("--input", required=True, nargs="+", help="One or more JSON files/dirs of exported dry_fire_reports.")
    parser.add_argument("--version", default="v3-split", help="Model version label embedded in Kotlin.")
    parser.add_argument("--c", type=float, default=1.0, help="LogisticRegression inverse regularization.")
    parser.add_argument("--out", default=str(DEFAULT_KOTLIN_OUT), help="Output Kotlin weights path.")
    parser.add_argument("--dry-run", action="store_true", help="Print scorecard without overwriting Kotlin file.")
    args = parser.parse_args()

    reports = load_reports([Path(p) for p in args.input])
    X, y, firearms, devices, classic, classes, label_counts = build_dataset(reports)
    pos = int((y == 1).sum())
    neg = int((y == 0).sum())
    print(f"Loaded {len(y)} labeled spikes ({pos} real clicks, {neg} negatives: "
          f"{label_counts['holster_noise']} holster, {label_counts['safety_noise']} safety) across "
          f"{len(np.unique(firearms))} firearms and {len(np.unique(devices))} devices.")

    classic_rec = recall_score(y, classic, zero_division=0)
    classic_fpr = float(((classic == 1) & (y == 0)).sum() / max(1, (y == 0).sum()))
    print(f"\nClassic Rules baseline: Recall={classic_rec:.1%} | False-Positive={classic_fpr:.1%}")

    if len(np.unique(y)) < 2:
        raise SystemExit("Need both positive (trigger_click) and negative (holster_noise) examples to train.")

    X_fit, g_int, g_w, g_m, g_s, bcov, bdev = fit_model(X, y, devices, args.c, drop_class_flag=False)
    print(f"Global bandSpectrum coverage: {bcov:.0%} across {bdev} device(s)")
    print("\nGlobal honest hide-one-out validation:")
    eval_group_cv(X_fit, y, firearms, "Leave-One-Firearm-Out", args.c)
    eval_group_cv(X_fit, y, devices, "Leave-One-Device-Out", args.c)

    # Split STANDARD and QUIET_STRIKER models (falling back to global if a class lacks >=20 examples)
    class_models = {}
    for cls_name in ("STANDARD", "QUIET_STRIKER"):
        mask = classes == cls_name
        n_cls = int(mask.sum())
        if n_cls >= 20 and len(np.unique(y[mask])) == 2:
            Xc, yc, dc = X[mask], y[mask], devices[mask]
            mask_bands, best_alpha, nb_res, b_res = select_best_config(Xc, yc, dc, drop_class_flag=True)
            chosen_c = 1.0 / best_alpha
            mode_label = "NO-BANDS" if mask_bands else "16-BANDS"
            Xc_fit, c_int, c_w, c_m, c_s, c_bcov, c_bdev = fit_model(
                Xc, yc, dc, chosen_c, drop_class_flag=True, force_mask_bands=mask_bands
            )
            b_str = f"{b_res[0]:.3f} (alpha={b_res[1]:.1f})" if b_res is not None else "n/a"
            print(f"\n[{cls_name}] n={n_cls} ({int((yc==1).sum())} pos, {int((yc==0).sum())} neg) | bands={c_bcov:.0%} / {c_bdev} dev")
            print(f"    Auto-selected: {mode_label} alpha={best_alpha:.1f} (NO-BANDS={nb_res[0]:.3f} @ a={nb_res[1]:.1f} vs 16-BANDS={b_str})")
            eval_group_cv(Xc_fit, yc, dc, f"  {cls_name} LODO", chosen_c)
            class_models[cls_name] = (n_cls, c_int, c_w, c_m, c_s)
        else:
            print(f"\n[{cls_name}] n={n_cls} (<20 or single label) — falling back to global weights.")
            class_models[cls_name] = (n_cls, g_int, g_w, g_m, g_s)

    if not args.dry_run:
        write_kotlin_weights(
            out_path=Path(args.out),
            version=args.version,
            sample_count=len(y),
            global_model=(g_int, g_w, g_m, g_s),
            standard_model=class_models["STANDARD"],
            quiet_model=class_models["QUIET_STRIKER"],
        )
    else:
        print("\n(--dry-run set: Kotlin weights file NOT overwritten)")


if __name__ == "__main__":
    main()
