# F4 Select All & Copy — Lenovo Chromebook Suite (Works With Any Active Keyboard)

Pressing **`F4`** on your Lenovo Chromebook ("Googlebook") performs two actions in sequence in the active text window — **regardless of which keyboard layout or input method is active** (zero custom keyboard switching required!):

1. **`Ctrl + A`** (Select All)
2. **`Ctrl + C`** (Copy)

| Package | Path | How It Works (Any Keyboard Active) |
| --- | --- | --- |
| **ChromeOS Extension** | [`chromeos-extension/`](./chromeos-extension) & [`releases/f4-select-copy-chromebook.zip`](./releases/f4-select-copy-chromebook.zip) | Automatically injects across all open & new Chrome tabs, text inputs, rich editors, and Google Docs—uses your normal active keyboard |
| **Native Android APK** | [`android/`](./android) & [`releases/f4-select-copy.apk`](./releases/f4-select-copy.apk) | Background `AccessibilityService` (`flagRequestFilterKeyEvents`) intercepts physical `F4` across all Android apps regardless of which keyboard is active |

---

## 1. Installing the ChromeOS Extension on Lenovo Chromebook
1. Unzip `releases/f4-select-copy-chromebook.zip` into **`My files → Downloads`** in the ChromeOS Files app.
2. Open `chrome://extensions`, toggle ON **Developer mode**, click **Load unpacked**, and select `f4-select-copy-chromebook`.
3. Optional top-row shortcut tip: In `chrome://os-settings/per-device-keyboard`, enable **“Treat top-row keys as function keys”** so pressing the 4th top-row key sends `F4` in one tap (or press `Launcher/Search + 4th top-row key`).

## 2. Installing the Android APK (`f4-select-copy.apk`)
- Install `f4-select-copy.apk` on your Chromebook (via Files app if Developer Mode / Linux ADB is enabled: `adb install -r releases/f4-select-copy.apk`).
- Open **F4 Select & Copy**, tap **1. Enable in Accessibility Settings**, and switch ON **F4 Select & Copy Macro**. Your normal keyboard stays active!

## 3. Building & Syncing to Google Drive
```bash
cd android && gradle assembleRelease
node scripts/upload-apk-to-drive.mjs --force
```
