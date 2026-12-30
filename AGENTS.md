# RangeVault Workspace Rules

## Keep Support, FAQ, Privacy, and EULA/Terms Pages in Sync

Whenever making functional, UI, navigation, pricing/trial, permissions, localization, or data-handling changes, review and update every affected user-facing documentation and legal page in the same change:

- **Tracked web source pages** (edit these — `dist/` is gitignored and overwritten by web builds):
  - `composeApp/src/webMain/resources/support.html` (Support & FAQ)
  - `composeApp/src/webMain/resources/privacy.html` (Privacy Policy)
  - `composeApp/src/webMain/resources/terms.html` (Terms / EULA)
  - All 12 locales live in `i18n/legal/*.json`; regenerate `composeApp/src/webMain/resources/legal-data.js` via `python scripts/generate_legal_i18n.py`.
- **In-app legal, paywall, and trial disclosures** (all 12 locales via `i18n/strings/*.json` + `python scripts/generate_i18n.py`):
  - Billing / trial disclosures such as `paywall.payment_will_be_charged_to_your_apple`
  - Trial duration strings, Pro vs. free feature claims, and account-deletion instructions
- **Deployment**: After updating any of the legal/support pages or `i18n/legal/*.json`, run `python scripts/generate_legal_i18n.py`, mirror `support.html`, `privacy.html`, `terms.html`, `legal-lang.js`, and `legal-data.js` into `dist/` (or rebuild web), and run `npx firebase-tools deploy --only hosting --project range-vault` so the live site matches the repository.
- **Exact UI labels**: Match current tab names (`Home`, `Log`, `Analytics`, `Ranges`, `Firearms`, and top-right gear icon `Settings & Data` / `Ajustes y datos`), button labels, dry-fire timer controls (`Mic Tuning`, `Mic Click Stop` / `Par Beep Only`, `Standard` / `Quiet Striker`), and per-range geofence defaults (`500 ft / 150 m`).
