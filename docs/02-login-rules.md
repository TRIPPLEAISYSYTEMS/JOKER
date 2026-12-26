# 02 — Login Rules

**Project:** Joker BT (Android Bluetooth HID APK + Static GitHub Pages Hub)  
**Repository:** `TRIPPLEAISYSYTEMS/JOKER`  
**Last Reviewed:** 2026-12-25

Written record of who can access each surface, how sessions expire, and who can change permissions.

---

## 1. Who signs in, and does each role have its own sign-in?

**Status: Verified (Single-Owner Local App Model)**

Joker BT has **no in-app accounts, no client sign-ins, and no shared team logins**. Instead, access is separated cleanly across four roles using platform-native authentication:

| Role | How They Access Joker BT | What They Can See | What They Can Change |
| :--- | :--- | :--- | :--- |
| **Phone Owner** | Android device lock screen (PIN / biometric) | Local workflows, queue, custom scripts, installed add-on packs, paired PC address, local error log | Add/remove scripts & add-ons, edit settings, pair/unpair PCs, start/pause/stop Bluetooth HID |
| **Connected PC** | OS Bluetooth HID pairing confirmation | Standard keyboard & mouse HID reports only (no phone files, no phone settings, no phone prefs) | Cannot read from or change Joker BT settings on the phone |
| **Repository Maintainer** | GitHub account (with 2FA recommended) | Source code, Actions APK builds, GitHub Pages content, Secrets configuration | Publish new APK releases, update `manifest.json` & add-on packs, manage signing secrets |
| **Public Hub Visitor** | Open HTTPS browser (`trippleaisysytems.github.io/JOKER`) | Public APK release notes, public add-on JSON packs, and these 5 governance docs | Read-only (no write endpoints, no user data, no admin panel) |

## 2. How long before someone is signed out automatically, and is it enforced?

**Status: Verified (OS-Enforced)**

- **No web sessions or cookies exist** on the GitHub Pages hub or in `server.ts`.
- **Android APK:** Protected by the phone's OS screen-lock timeout. Inside the app, the **card-deck screensaver** activates after **10 seconds of inactivity by default** (configurable 5s–5m in Settings) to cover on-screen menus while keeping the background service controllable from the notification bar (`Pause/Resume`, `STOP`).
- **Bluetooth HID link:** Ends immediately on **STOP**, **Disconnect**, Bluetooth off, or moving out of radio range; all keys/buttons are released in a `finally` block (`sendReleaseAll()`).

## 3. Least-privilege check: can anyone see more than they need?

**Status: Verified**

- `JokerHidService` is declared `android:exported="false"` so other Android apps cannot bind to or trigger it.
- Only `MainActivity` is exported (`MAIN`/`LAUNCHER`) so the user can open the app.
- Bluetooth permissions request `neverForLocation` on `BLUETOOTH_SCAN` (no location access requested).
- No camera, microphone, contacts, SMS, storage-wide, or accessibility permissions are requested.
- No `REQUEST_INSTALL_PACKAGES` permission is requested — APK updates open in Android's browser with explicit user approval.

## 4. Who can change those permissions, and is it written down?

**Status: Verified**

- **Android permissions:** Controlled solely in `android-hid-app/app/src/main/AndroidManifest.xml`, tracked by Git commit history, and granted/revoked at runtime by the phone owner in Android App Info.
- **GitHub Pages & release access:** Controlled solely by the repository owner under GitHub **Settings → Collaborators & teams** and **Settings → Secrets and variables → Actions**.
- **Rule:** Changes to permissions or signing access must be committed and reviewed in Git history — never applied silently at runtime.
