# F4 & F5 System-Wide Macro — Lenovo Googlebook OS Suite (v2.1.0)

System-wide hardware key macros for **Lenovo Googlebook** (running **Googlebook OS** — Android 17 Desktop) that work **across ANY app in the entire operating system** (**CDK CRM**, Chrome, Notes, Docs, desktop apps, and Linux **Apps Lab** windows) — **regardless of which keyboard layout or input method is active** (zero custom keyboard switching required!):

- **`F4`** → **`1) Ctrl + A`** (Select All) → **`2) Ctrl + C`** (Copy) → **`3) Alt + V`**
- **`F5`** → **`Alt + V`** (Direct standalone hotkey)

| Package | Path | Target Scope & Architecture |
| --- | --- | --- |
| **Native Googlebook OS System App (`v2.1.0` — Primary System-Wide Engine)** | [`android/`](./android) & [`releases/f4-select-copy.apk`](./releases/f4-select-copy.apk) | **Works across EVERY app on Googlebook OS**. Combines **Android 17 `AccessibilityInputConnection` (`FLAG_INPUT_METHOD_EDITOR`)** + **Multi-Display `getWindowsOnAllDisplays()`** + optional **`KeyInjectorDaemon` (`InputManagerGlobal.injectInputEvent`)** for both `F4` and `F5` with zero active-keyboard switching! |
| **Companion Chrome Extension (`v2.1.0` — Optional Browser-Only Engine)** | [`chromeos-extension/`](./chromeos-extension) & [`releases/f4-select-copy-chromebook.zip`](./releases/f4-select-copy-chromebook.zip) | Optional Chrome-only extension handling both `F4` (`Ctrl+A → Ctrl+C → Alt+V`) and `F5` (`Alt+V`) across browser tabs, `about:blank` CRM iframes, and closed Shadow DOM inside Chrome. |

---

## 1. Installing / Updating the System-Wide Googlebook OS App (`f4-select-copy.apk`)

1. Download **`f4-select-copy.apk`** (`v2.1.0`) on your Lenovo Googlebook and open it from **Files** (or Chrome Downloads) to install/update.
2. Open **F4 & F5 Macro** from your Googlebook app launcher:
   - **If Googlebook OS grays out the Accessibility switch ("Restricted setting")**: Tap **Step 1: Open App Info → ⋮ → Allow Restricted Settings**, click **`⋮`** in the top-right corner of App Info, and select **Allow restricted settings**.
   - Tap **Step 2: Turn ON in Googlebook Accessibility Settings** and switch ON **`F4 (Select/Copy/Alt+V) & F5 (Alt+V) — Googlebook OS`**.
3. **Top-Row `F4` & `F5` Tip on Lenovo Googlebook**: Press **`Fn + Esc`** once to lock the top row to standard function keys (`F1`–`F12`) so pressing `F4` or `F5` fires in a single keystroke (or tap **Record Key** next to either hotkey in the app to bind any physical key).

---

## 2. Building & Syncing to Google Drive
```bash
cd android && gradle assembleRelease
node scripts/upload-apk-to-drive.mjs --force
```
