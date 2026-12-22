# RangeVault Dry-Fire Click Model Pipeline

Trains the lightweight **Stage 2** dry-fire click classifier from **numeric-only** user reports exported from Firestore (`dry_fire_reports`). Runs 100% locally on your laptop for **\$0**.

## 1. One-Time Setup
```powershell
python -m venv .venv
.venv\Scripts\pip install -r scripts/dryfire_ml/requirements.txt
```

## 2. Export New Reports (Keep JSON Outside Git!)
```powershell
.venv\Scripts\python scripts/dryfire_ml/export_firestore_reports.py `
  --credentials C:\secrets\firebase-service-account.json `
  --out C:\temp\dryfire_reports\reports.json
```

## 3. Train & Inspect Scorecard
```powershell
# Preview scorecard without changing app code:
.venv\Scripts\python scripts/dryfire_ml/train.py `
  --input C:\temp\dryfire_reports\reports.json `
  --dry-run

# When the scorecard beats Classic Rules, export shared Kotlin weights:
.venv\Scripts\python scripts/dryfire_ml/train.py `
  --input C:\temp\dryfire_reports\reports.json `
  --version v1-2026-12
```

This overwrites `composeApp/src/commonMain/kotlin/com/rangevault/domain/DryFireClickModelWeights.kt`, which runs identically on **Android, iOS, and Web** with zero runtime ML dependencies.

## 4. Safety Gate
Always run `./gradlew :composeApp:desktopTestTest` before committing new weights, and test side-by-side using the owner-only **Shadow Compare** mode (`dryFireModelBeta = true` on your own `users/{uid}` doc in Firebase Console).
