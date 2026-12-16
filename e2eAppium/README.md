# RangeVault Appium E2E Test Suite (`:e2eAppium`)

Kotlin + JUnit 5 + Appium 2 end-to-end test suite targeting locally-connected **Android** (Windows/macOS) and **iOS** (macOS) devices.

## 1. Prerequisites (Windows + Android)
1. **Install Appium 2 + UiAutomator2 driver** (one-time):
   ```powershell
   npm install -g appium
   appium driver install uiautomator2
   ```
2. **Prepare your Android test device (or Emulator):**
   - Enable **Developer Options → USB Debugging** and connect via USB (verify with `adb devices`).
   - Add your dedicated Google test account (e.g. `appiumtester.justin@gmail.com`) once under **Android Settings → Passwords & accounts → Add account → Google**.
   - *(Optional)* Set `authMode=demo` in `e2eAppium/local-test.properties` to run without any Google account.
3. **Configure local properties (never committed to Git):**
   - Copy `e2eAppium/local-test.properties.example` to `e2eAppium/local-test.properties` and set `testEmail`.

## 2. Build Debug APK & Run the Suite
1. **Build the Android Debug APK** (Appium installs `.apk`, not `.aab`):
   ```powershell
   .\gradlew.bat :androidApp:assembleDebug
   ```
2. **Start Appium 2 server** in a separate terminal:
   ```powershell
   appium
   ```
3. **Run the standard E2E suite** (excludes destructive account deletion):
   ```powershell
   .\gradlew.bat :e2eAppium:test
   ```
4. **Run the opt-in Destructive Account Deletion test** (only runs when `testEmail` contains `appium`):
   ```powershell
   .\gradlew.bat :e2eAppium:destructiveTest
   ```
5. **Failure screenshots** are automatically saved to `e2eAppium/screenshots/` (gitignored).

## 3. Running on macOS + iOS Later
1. Install Xcode + `appium driver install xcuitest`.
2. In `e2eAppium/local-test.properties`, set:
   ```properties
   platform=ios
   ios.deviceName=iPhone 16 Pro
   ios.udid=<your-device-or-simulator-udid>
   ios.bundleId=com.justinbroughton.rangevault
   ```
3. Run `./gradlew :e2eAppium:test` (all `E2eTags` map automatically to iOS `accessibilityIdentifier`).
