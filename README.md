# RangeVault PWA

An offline-first Progressive Web App (PWA) written in **Kotlin Multiplatform (`wasmJs` + `js` fallback)** with **Compose Multiplatform (Material 3)** and **Firebase (Firestore, Auth, Cloud Storage)** for tracking live-fire range visits, dry-fire practice, training classes, competitive matches, firearm maintenance, and bulk CSV archives.

## Key Capabilities

- **100% Shared Kotlin Core (`wasmJs` primary + `js` fallback):** Shared UI, domain math, RFC-4180 CSV parser/exporter, SHA-256 `importHash`, and state management compiled to WasmGC with automatic JS fallback via `boot.js`.
- **Offline-First Firestore Persistence:** Configured with `persistentLocalCache` + `persistentMultipleTabManager` (100 MB cache ceiling), `WriteBatch` + atomic `FieldValue.increment()` round deltas, and real-time `onSnapshotsInSync` status badge.
- **Offline Target Photo Queue:** Client-side HTML5 Canvas WebP compression (max 1600px long edge, 0.80 quality) stored in IndexedDB (`pending_photo_uploads`) until connectivity returns.
- **Hardened Firebase Security:**
  - `firestore.rules`: strict owner-only access (`request.auth.uid == userId`) with field/type/enum/bounds validation and fail-closed default deny.
  - `storage.rules`: splits `read, delete` from `create, update` (avoiding `request.resource == null` bugs), enforces `< 5 MB`, and strictly allowlists raster image MIME types (`image/webp`, `image/jpeg`, `image/png` — excluding SVG).
  - `firebase.json`: strict Content-Security-Policy (external `boot.js`, no inline scripts), `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Permissions-Policy`, and HSTS.
- **Offline Demo Mode:** Immediately testable out of the box with sample pistols, sessions, maintenance logs, and an interactive offline queue simulator in the top bar before configuring Firebase keys.

## Quick Start (Local Development)

### 1. Run Unit Tests
```bash
./gradlew :composeApp:desktopTestTest
```

### 2. Run Dev Server (WasmGC on `http://127.0.0.1:8080`)
```bash
./gradlew :composeApp:wasmJsBrowserDevelopmentRun
```

### 3. Build Production PWA Bundle (`wasmJs` + `js` fallback -> `dist/`)
```bash
./gradlew :composeApp:assemblePwaDist
```

## Connecting Firebase & Deploying to Firebase Hosting

1. Create a Firebase project and enable **Authentication** (Google + Email/Password + Email Link), **Cloud Firestore**, **Cloud Storage**, and **Firebase Hosting**.
2. Copy `firebase-config.example.js` to `firebase-config.js` (gitignored) and populate your Firebase Web App config:
   ```bash
   cp firebase-config.example.js firebase-config.js
   ```
3. Build the unified PWA distribution:
   ```bash
   ./gradlew :composeApp:assemblePwaDist
   ```
4. Deploy rules, indexes, and hosting via Firebase CLI:
   ```bash
   firebase login
   firebase use --add
   firebase deploy --only firestore:rules,firestore:indexes,storage,hosting
   ```

## Project Structure

- `composeApp/src/commonMain/kotlin/com/rangevault/`: Shared Kotlin models, SHA-256, `RoundCountCalculator`, `CsvEngine`, `RangeRepository` (`FirebaseRangeRepository` & `DemoRangeRepository`), `RangeVaultViewModel`, and Compose Material 3 UI screens.
- `composeApp/src/webMain/js/rangevault-bridge.mjs`: Modular Firebase v11.9.1 SDK + IndexedDB WebP photo queue + native camera/CSV file bridges.
- `composeApp/src/webMain/resources/`: `index.html`, `styles.css`, `boot.js` (WasmGC/JS loader), `manifest.json`, `sw.js`, and SVG PWA icons.
- `composeApp/src/commonTest/kotlin/com/rangevault/`: Unit tests for round-count deltas, cleaning thresholds, 30-day/YTD rollups, SHA-256, RFC-4180 CSV grouping/dedup/batch-chunking, and offline queue behavior.
- `firebase.json`, `firestore.rules`, `storage.rules`, `firestore.indexes.json`: Firebase deployment & hardened security config.
