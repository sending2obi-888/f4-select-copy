# F4 → Ctrl+A → Ctrl+C → Alt+V — Lenovo Googlebook OS System-Wide Suite (v2.0.0)

Pressing **`F4`** on your **Lenovo Googlebook** (running **Googlebook OS** — Android 17 Desktop) performs **three actions in sequence** in the active text window **across ANY app in the entire operating system** — **regardless of which keyboard layout or input method is active** (zero custom keyboard switching required!):

1. **`Ctrl + A`** (Select All)
2. **`Ctrl + C`** (Copy)
3. **`Alt + V`** (Third Action)

| Package | Path | Target Scope & Architecture |
| --- | --- | --- |
| **Native Googlebook OS System App (`v2.0.0` — Primary System-Wide Engine)** | [`android/`](./android) & [`releases/f4-select-copy.apk`](./releases/f4-select-copy.apk) | **Works across EVERY app on Googlebook OS** (CDK CRM, Chrome, Notes, Docs, native Android/Googlebook desktop apps, Flutter, Compose, and Linux Apps Lab). Combines **Android 17 `AccessibilityInputConnection` (`FLAG_INPUT_METHOD_EDITOR`)** + **Multi-Display `getWindowsOnAllDisplays()`** + optional **`KeyInjectorDaemon` (`InputManagerGlobal.injectInputEvent`)** with zero active-keyboard switching! |
| **Companion Chrome Extension (`v1.3.0` — Optional Browser-Only Engine)** | [`chromeos-extension/`](./chromeos-extension) & [`releases/f4-select-copy-chromebook.zip`](./releases/f4-select-copy-chromebook.zip) | Optional Chrome-only extension for browser tabs, `about:blank` CRM iframes, and closed Shadow DOM inside Chrome. |

---

## 1. Installing the System-Wide Googlebook OS App (`f4-select-copy.apk` — Recommended)

Because a **Lenovo Googlebook** runs **Googlebook OS** (APK-based Android 17 Desktop) rather than legacy ChromeOS, Chrome extensions only run inside the Chrome browser app. Installing **`f4-select-copy.apk`** enables **`F4` → `Ctrl+A` → `Ctrl+C` → `Alt+V`** across **every app in the system**:

1. Download **`f4-select-copy.apk`** on your Lenovo Googlebook and open it from the **Files** app (or Chrome Downloads) to install.
2. Open **F4 Select & Copy** from your Googlebook app launcher:
   - **If Googlebook OS grays out the Accessibility switch ("Restricted setting")**: Tap **Step 1: Open App Info → ⋮ → Allow Restricted Settings**, click the **`⋮`** menu in the top-right corner of App Info, and select **Allow restricted settings**.
   - Tap **Step 2: Turn ON in Googlebook Accessibility Settings** and switch ON **`F4 Select, Copy & Alt+V (Googlebook OS)`**.
3. **Top-Row `F4` Tip on Lenovo Googlebook**: Press **`Fn + Esc`** once to lock the top row to standard function keys (`F1`–`F12`) so pressing `F4` fires in a single keystroke (or tap **Record Custom Key** in the app to bind any physical key).
4. **Optional Full OS Hardware Key Injector (for Linux Apps Lab / Citrix / Global OS Hotkeys)**:
   - Standard Googlebook apps (including **CDK CRM**, WebViews, Compose, and native desktop windows) work out of the box via Step 2 above with zero Terminal commands!
   - For raw X11/Wayland Linux **Apps Lab** windows or global OS hotkeys outside text inputs, enable **Settings → System → Developer options → Wireless debugging**, connect `adb` in Googlebook's on-device **Linux Terminal**, and paste the 1-line activator copied from **Copy 1-Line Terminal Activator** inside the app.

---

## 2. Building & Syncing to Google Drive
```bash
cd android && gradle assembleRelease
node scripts/upload-apk-to-drive.mjs --force
```
