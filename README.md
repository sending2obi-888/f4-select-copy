# F4 & F5 System-Wide Macro — Lenovo Googlebook OS Suite (v2.2.0)

System-wide hardware key macros for **Lenovo Googlebook** (running **Googlebook OS** — Android 17 Desktop) that work **across ANY app and System UI window in the entire operating system** (**CDK CRM**, Chrome, Notes, Docs, desktop apps, and Linux **Apps Lab** windows) — **regardless of which keyboard layout or input method is active**:

- **`F4`** → **`1) Ctrl + A`** (Select All) → **`2) Ctrl + C`** (Copy) → **`3) Alt + V`**
- **`F5`** → **`Alt + V`** (Direct standalone hotkey)

---

## Why `Alt + V` Needs Shizuku (1-Tap) or Wireless Debugging on Googlebook OS

On **Googlebook OS** (Android 17 Desktop), **`Alt + V`** is handled at the OS `InputManager` / System UI global shortcut layer (outside normal app permissions). **`v2.2.0`** ships with **built-in 1-tap Shizuku integration** (`ShizukuProvider` + `ShizukuBridge`) as well as multi-user (`--user 10`) Wireless Debugging support to execute Android's native `/system/bin/cmd input keycombination KEYCODE_ALT_LEFT KEYCODE_V`:

1. Install **`f4-select-copy.apk`** (`v2.2.0`) on your Lenovo Googlebook and open **F4 & F5 Macro**.
2. **Easiest (Shizuku — 1 Tap, Zero Terminal)**:
   - With **Shizuku** running on your Googlebook, open **F4 & F5 Macro** and tap **`1-Tap Authorize Shizuku (Enable OS Alt+V)`** → click **Allow**.
   - This automatically unlocks Restricted Settings, turns ON the `F4 & F5` Accessibility listener, and enables genuine OS-wide `Alt + V` across all apps and System UI!
3. **Alternative (No Shizuku — Googlebook Linux Terminal)**:
   - Pair **Wireless debugging** in Googlebook's on-device **Linux Terminal** (`adb connect <IP:PORT>`), then tap **`Copy Terminal Command (No Shizuku)`** inside **F4 & F5 Macro** and paste it once.

---

## Building & Syncing to Google Drive
```bash
cd android && gradle assembleRelease
node scripts/upload-apk-to-drive.mjs --force
```
