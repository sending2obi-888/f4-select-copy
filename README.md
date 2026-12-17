# F4 → Ctrl+A → Ctrl+C → Alt+V — Lenovo Chromebook Suite (v1.3.0)

Pressing **`F4`** on your Lenovo Chromebook ("Googlebook") performs **three actions in sequence** in the active text window — **regardless of which keyboard layout or input method is active** (zero custom keyboard switching required!):

1. **`Ctrl + A`** (Select All)
2. **`Ctrl + C`** (Copy)
3. **`Alt + V`** (Third Action)

| Package | Path | How It Works (Any Keyboard Active) |
| --- | --- | --- |
| **ChromeOS Extension (v1.3.0)** | [`chromeos-extension/`](./chromeos-extension) & [`releases/f4-select-copy-chromebook.zip`](./releases/f4-select-copy-chromebook.zip) | Works across all Chrome tabs, standalone PWAs (**CDK CRM**), `about:blank`/`document.write()` CRM iframes, closed Shadow DOM, sandboxed clipboards, and Citrix/Canvas via native `Input.dispatchKeyEvent` (`Ctrl+A` → `Ctrl+C` → `Alt+V`) |
| **Native Android APK (v1.3.0)** | [`android/`](./android) & [`releases/f4-select-copy.apk`](./releases/f4-select-copy.apk) | Background `AccessibilityService` (`flagRequestFilterKeyEvents`) intercepts physical `F4` across Android apps regardless of which keyboard is active |

---

## 1. Installing / Updating the ChromeOS Extension
1. Unzip `releases/f4-select-copy-chromebook.zip` into **`My files → Downloads`** in the ChromeOS Files app.
2. Open `chrome://extensions`, toggle ON **Developer mode**, click **Load unpacked** (or click **Reload ↻** if updating), and select `f4-select-copy-chromebook`.
3. Optional top-row shortcut tip: In `chrome://os-settings/per-device-keyboard`, enable **“Treat top-row keys as function keys”** so pressing the 4th top-row key sends `F4` in one tap (or press `Launcher/Search + 4th top-row key`).

## 2. Installing the Android APK (`f4-select-copy.apk`)
- Install `f4-select-copy.apk` on your Chromebook (`adb install -r releases/f4-select-copy.apk`).
- Open **F4 Select & Copy**, tap **1. Enable in Accessibility Settings**, and switch ON **F4 Select & Copy Macro**.

## 3. Building & Syncing to Google Drive
```bash
cd android && gradle assembleRelease
node scripts/upload-apk-to-drive.mjs --force
```
