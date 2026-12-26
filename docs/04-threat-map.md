# 04 — Threat Map

**Project:** Joker BT (Android Bluetooth HID APK + Static GitHub Pages Hub)  
**Repository:** `TRIPPLEAISYSYTEMS/JOKER`  
**Last Reviewed:** 2026-12-25

Every real entry point into Joker BT, its risk rating, the protection already built in, and what still needs checking before wide distribution.

---

## 1. Entry Points & Risk Ratings

| Entry Point | What Could Go Wrong | Risk Rating | Protection Built In |
| :--- | :--- | :--- | :--- |
| **Login page** | Brute-force password guessing | **N/A (Low)** | No login page or password endpoint exists in the APK or GitHub Pages hub. Phone access uses Android lock screen. |
| **Contact / input forms** | Script injection or unsafe URLs | **Low** | No public contact form. Base URL editor in APK Settings enforces `https://*.github.io` only (no credentials, query, fragment, IP literals, or `localhost`). |
| **File uploads (File Replay)** | Malicious `.xlsx` zip bombs or unsafe `.ps1` scripts | **Medium** | Parsed 100% on-phone inside `FileReplayEngine.kt` with strict caps (`15 MB` file, `200` zip entries, `10 MB`/entry, `30 MB` total, `250×26` cells). Sample scripts are pure-terminal and guardrail-checked. |
| **Online Updates & Add-ons (GitHub Pages)** | Malicious/compromised JSON pack, HTTP downgrade, or huge payload | **Medium** | HTTPS-only at both app and OS layers (`usesCleartextTraffic="false"`), manual redirect validation (max 3 hops), allowlisted GitHub/Pages hosts, `256 KB` JSON cap, `8s` timeouts, declarative JSON only, and every command filtered by `ScriptGuardrails`. APK links open in browser for user-confirmed install. |
| **Bluetooth HID Pairing & Background Service** | Unintended typing on wrong window or stuck keys | **Medium** | `JokerHidService` is `exported="false"`. Explicit target confirmation dialog before running. Physical keyboard remains primary. Notification bar `Pause/Resume` & `STOP` always accessible. `try/finally` `sendReleaseAll()` releases stuck keys. |
| **Admin panel / API** | Unauthorized remote access to hub server | **Low** | No admin panel exists. `server.ts` serves only static assets and read-only `GET /api/health`, with `x-powered-by` disabled, `64 KB` body limit, and security headers (`nosniff`, `no-referrer`, `Permissions-Policy`, HSTS in production). |
| **CI/CD Signing Pipeline (`.github/workflows/build-apk.yml`)** | Signing key drift causing update conflicts or leaked keystore | **Medium** | Keystore is never committed to Git. Supports GitHub Repository Secrets (`ANDROID_KEYSTORE_*`) decoded to `$RUNNER_TEMP` and removed in `if: always()`. Falls back to cached `debug.keystore` with auto-incrementing `github.run_number` version codes. |
| **Local Storage & Backups** | Extracting app preferences via ADB or cloud backup | **Low** | `android:allowBackup="false"` and `Context.MODE_PRIVATE`. Zero secrets or passwords are stored locally. |

## 2. Pre-Launch Security Testing Plan

- **Who runs it:** Repository maintainer (`TRIPPLEAISYSYTEMS`) before tagging a public release.
- **When:** **Before** wide distribution or adding any new network/backend feature — never after.
- **Minimum checks to run:**
  1. Confirm `GitHubPagesClient` rejects `http://`, IP literals (`http://127.0.0.1`), and non-`github.io` hosts.
  2. Test installing a sample add-on JSON containing a blocked command (e.g., `whoami` or `Get-ChildItem`) and verify `ScriptGuardrails` drops it with a blocked count.
  3. Confirm `adb backup com.joker.bthid` returns empty due to `android:allowBackup="false"`.
  4. Verify GitHub Actions builds two consecutive APKs with increasing `versionCode` that update cleanly over each other on Android with zero package conflict.
  5. Run `npm run lint`, `npm run build`, and audit remaining npm dependencies if deploying the Node server (`server.ts`) anywhere beyond GitHub Pages.

## 3. Current Open Issues

- **Open Issue #1 (Low — Build/Ops):** Configure permanent `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` in GitHub Secrets so signing never relies on expiring Actions cache.
- **Open Issue #2 (Low — Dependencies):** Legacy unused packages (`xlsx@0.18.5`, `ws`, `qrcode`, `@google/genai`) remain listed in `package.json` even though the web hub no longer imports them. Removing unused packages will shrink the install surface (note: GitHub Pages serves only compiled static HTML/JS/CSS and JSON).
- **Open Issue #3 (Info — Verification):** Run the latest `Build Joker Bluetooth HID APK` GitHub Actions job and verify the on-device checks listed above.
