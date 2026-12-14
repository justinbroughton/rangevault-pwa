# RangeVault iOS (Xcode + TestFlight)

Native iOS target sharing the Kotlin Multiplatform UI, business logic, and 12" Splatterburst CV analyzer from `:composeApp` with a Swift + Swift Package Manager native layer for Firebase Auth/Firestore, Google Sign-In, PhotosUI, and 500-ft CoreLocation geofencing.

## Prerequisites on Your Mac
- **Xcode 16+** (from the Mac App Store)
- **JDK 17+** (e.g. `brew install --cask temurin@21`) so Gradle can build `:composeApp:embedAndSignAppleFrameworkForXcode`
- **Apple Developer Program** (\$99/year) signed into Xcode → Settings → Accounts

## One-Time Setup (5 Minutes)
1. **Clone / pull the repo on your Mac**:
   ```bash
   git clone https://github.com/justinbroughton/rangevault-pwa.git
   cd rangevault-pwa
   ```
2. **Add iOS app in Firebase Console** (`range-vault` project → Project Settings → Your apps → Add app → iOS):
   - **Apple bundle ID**: `com.justinbroughton.rangevault`
   - **App nickname**: `RangeVault iOS`
   - Download **`GoogleService-Info.plist`** and place it at:
     `iosApp/RangeVault/GoogleService-Info.plist`
   - *(The Xcode build script automatically bundles `GoogleService-Info.plist` and injects `REVERSED_CLIENT_ID` into `CFBundleURLTypes` for Google Sign-In — no manual Info.plist editing required!)*
3. **Create the app record in App Store Connect**:
   - Go to [App Store Connect](https://appstoreconnect.apple.com) → **My Apps → + → New App**
   - Platform: **iOS**, Name: **RangeVault**, Bundle ID: **`com.justinbroughton.rangevault`**, SKU: `rangevault-ios`
4. **Open in Xcode & select your Signing Team**:
   - Open `iosApp/RangeVault.xcodeproj` in Xcode.
   - Wait ~1 minute for Xcode to finish resolving the `firebase-ios-sdk` and `GoogleSignIn-iOS` Swift Packages.
   - Select the **RangeVault** project → **RangeVault** target → **Signing & Capabilities** → pick your Apple Developer **Team** (Automatically manage signing is already enabled).
5. **Archive & Upload to TestFlight**:
   - Set destination in Xcode's top bar to **Any iOS Device (arm64)**.
   - Click **Product → Archive**.
   - In the Organizer window, click **Distribute App → TestFlight & App Store → Upload**.
   - Once processed (~5 min), open App Store Connect → **TestFlight → Internal Testing** → create a group (e.g. `Family`) and add yourself + your wife. Install Apple's free **TestFlight** app on each iPhone and tap **Install**.

## Updating Later
- Bump `CURRENT_PROJECT_VERSION` (build number) in Xcode (or `iosApp/RangeVault.xcodeproj/project.pbxproj`), run `git pull`, then **Product → Archive → Distribute App**. TestFlight notifies your iPhones automatically.

## Cloud Build & TestFlight via GitHub Actions (No Local Mac / Xcode Needed)
The workflow at `.github/workflows/ios-testflight.yml` runs on Apple Silicon `macos-15` runners and supports two modes from GitHub → **Actions → iOS Build & TestFlight → Run workflow**:

1. **`verify-build` (no Apple Developer credentials required):** Resolves Swift Packages and compiles the full Kotlin + Swift Release iOS build to confirm zero errors.
2. **`testflight` (signed Archive + direct upload to TestFlight):** Uses Apple's Cloud-Managed Automatic Signing via an App Store Connect API Key (no local Keychain `.p12` export required). Add these 5 repository secrets in GitHub → **Settings → Secrets and variables → Actions**:
   - `GOOGLE_SERVICE_INFO_PLIST_BASE64` — `base64 -i iosApp/RangeVault/GoogleService-Info.plist | tr -d '\n'`
   - `APPLE_TEAM_ID` — 10-character Team ID from Apple Developer → Membership
   - `ASC_KEY_ID` — Key ID from App Store Connect → Users and Access → Integrations → App Store Connect API (Admin role, required for automatic cloud signing)
   - `ASC_ISSUER_ID` — Issuer ID shown above the API keys table in App Store Connect
   - `ASC_PRIVATE_KEY_BASE64` — `base64 -i AuthKey_<KEYID>.p8 | tr -d '\n'`
