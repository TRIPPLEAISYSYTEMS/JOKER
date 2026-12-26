# 01 — Security Rules

**Project:** Joker BT (Android Bluetooth HID APK + Static GitHub Pages Hub)  
**Repository:** `TRIPPLEAISYSYTEMS/JOKER`  
**Last Reviewed:** 2026-12-25

Written answers to how Joker BT handles input, keeps secrets out of code, enforces encryption, and ships updates.

---

## 1. Is every field checked before anything is saved, not just in the browser?

**Status: Verified (Adapted to Architecture)**

Joker BT has **no backend database or web forms that save user data**. All active runtime execution happens on the Android device, where validation runs right before storage and again before execution:

- **GitHub Pages Base URL (`GitHubPagesClient.kt`)**: Validated via `java.net.URI` — requires `https://`, rejects embedded credentials (`user:pass@`), rejects query strings/fragments, rejects raw IPv4/IPv6 literals and `localhost`, restricts hosts to `*.github.io`, and restricts ports to `443`.
- **Add-on Downloads (`GitHubPagesClient.kt` & `AddonStore.kt`)**: Redirects are handled manually (max 3 hops) with every redirect target re-validated. JSON payloads are capped at **256 KB** with **8-second** connect/read timeouts. Item IDs are stripped to `[a-zA-Z0-9._-]`, max 50 items per pack, max 16 KB per payload.
- **Terminal Guardrails (`ScriptGuardrails.kt`)**: Every downloaded add-on command and queued script is checked against blocked rules (personal identity/env variables, personal folders, network/IP dumps, file opening/GUI/COM launches, disk writes, system/power/registry changes, interactive pagers, recursive scans) both **on install** and **when added to the queue**.
- **File Replay Parsing (`FileReplayEngine.kt`)**: Local `.xlsx`/`.csv`/`.ps1` uploads enforce hard bounds (`15 MB` file cap, `200` zip entries max, `10 MB` per entry, `30 MB` total uncompressed, `250` rows × `26` columns max).
- **Hub Server (`server.ts`)**: Exposes only a read-only `GET /api/health` route plus static assets, with `express.json({ limit: '64kb' })`, `x-powered-by` disabled, and safe response headers (`X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `Permissions-Policy: camera=(), microphone=(), geolocation=()`, and `Strict-Transport-Security` in production).

## 2. What happens when someone types code into a form instead of a message?

**Status: Verified**

- **Web Hub (`src/App.tsx`)**: All data (`manifest.json`, `addons/index.json`, governance docs) is rendered through React's safe text bindings — zero `dangerouslySetInnerHTML`, zero `innerHTML`, zero `eval`. External links pass `safeHttpsUrl()` before rendering.
- **Android APK (`AddonStore.kt`, `ScriptGuardrails.kt`)**: Add-ons are strictly **declarative JSON data** (never DEX, JAR, or executable plugins). Any disallowed script line is dropped before saving or queueing.
- **Local Script Editor**: Users intentionally author PowerShell/CMD terminal scripts for their own paired PC; those scripts are filtered through `ScriptGuardrails` and require an explicit target confirmation dialog (`askSafeTargetCheck`) before running.

## 3. Where do passwords and keys live? Are any written into the code?

**Status: Verified (with optional permanent signing secret action)**

- **No hardcoded API keys, tokens, or passwords** exist in `android-hid-app/`, `src/`, or `server.ts`.
- **Android Signing Key**: `.github/workflows/build-apk.yml` never stores keystores or passwords in Git. It checks for optional GitHub Repository Secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`), decodes any secret keystore only into `$RUNNER_TEMP` during the build, and deletes it in an `if: always()` cleanup step. When secrets are not set, it caches `~/.android/debug.keystore` via `actions/cache@v4` so CI builds keep a consistent signature.
- **Environment Placeholders**: `.env.example` contains only blank placeholders (`PORT`, `APP_URL`, `VITE_BASE_PATH`, `GEMINI_API_KEY`).

## 4. How many wrong passwords before a login is slowed down or locked?

**Status: Not Applicable**

Joker BT has **no user login, password form, or account database**. Access to the APK on the phone is gated by Android's own device lock screen (PIN, pattern, biometric). Bluetooth HID pairing is gated by the operating system's Bluetooth pairing PIN/confirmation dialog.

## 5. Is data encrypted, and who installs updates, and how often?

**Status: Verified**

- **In transit**:
  - Update manifests and add-on packs use **HTTPS/TLS only** — enforced both in `GitHubPagesClient.kt` and at the OS layer via `android:usesCleartextTraffic="false"` in `AndroidManifest.xml`.
  - Phone-to-PC input uses standard **Bluetooth HID link-layer encryption**.
- **At rest**:
  - App data stays strictly inside Android's private app sandbox (`Context.MODE_PRIVATE`). Cloud/ADB backup extraction is blocked via `android:allowBackup="false"`.
- **Updates & ownership**:
  - **Owner:** Repository maintainer (`TRIPPLEAISYSYTEMS`).
  - **Cadence:** APK builds auto-increment `versionCode`/`versionName` via GitHub Actions on every push to `main` touching `android-hid-app/**`. Users check for updates manually in **Settings → Updates & Add-ons** and confirm APK installation via Android's browser/package installer (no silent background installs).
  - **Dependency review:** Review Android/Gradle and npm dependencies monthly or before major releases.
