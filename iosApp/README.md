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
   - **Apple bundle ID**: `com.rangevault.app`
   - **App nickname**: `RangeVault iOS`
   - Download **`GoogleService-Info.plist`** and place it at:
     `iosApp/RangeVault/GoogleService-Info.plist`
   - *(The Xcode build script automatically bundles `GoogleService-Info.plist` and injects `REVERSED_CLIENT_ID` into `CFBundleURLTypes` for Google Sign-In — no manual Info.plist editing required!)*
3. **Create the app record in App Store Connect**:
   - Go to [App Store Connect](https://appstoreconnect.apple.com) → **My Apps → + → New App**
   - Platform: **iOS**, Name: **RangeVault**, Bundle ID: **`com.rangevault.app`**, SKU: `rangevault-ios`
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
