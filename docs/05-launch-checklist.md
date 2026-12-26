# 05 — Launch Checklist

**Project:** Joker BT (Android Bluetooth HID APK + Static GitHub Pages Hub)  
**Repository:** `TRIPPLEAISYSYTEMS/JOKER`  
**Last Reviewed:** 2026-12-25

Do not treat a build as release-ready until every item below is specifically verified and ticked.

---

## Proof of the Four Preceding Documents

- [x] **01 Security Rules:** Built and checked in code — HTTPS-only URL validation, `usesCleartextTraffic="false"`, 256 KB JSON cap, `ScriptGuardrails` filtering, `FileReplayEngine` zip/size caps, zero hardcoded secrets, safe server headers.
- [x] **02 Login Rules:** Verified single-owner local model — no user accounts or admin panel, `JokerHidService` `exported="false"`, `neverForLocation` BT scan, OS lock screen + 10s default card-deck screensaver, no `REQUEST_INSTALL_PACKAGES`.
- [x] **03 Data Rules:** Built including deletion — zero cloud database, zero telemetry/payments, `allowBackup="false"`, on-device Clear Error Log / Remove Add-on / Uninstall erasure, regional privacy law matrix documented.
- [ ] **04 Threat Map:** Pre-launch checks run on device with zero open issues (**3 open owner items** tracked in `docs/04-threat-map.md`).

## Owner Pre-Release Sign-Off

- [ ] **Signing Secrets:** Add `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` in GitHub → Settings → Secrets and variables → Actions.
- [ ] **Fresh CI Build:** Run **Build Joker Bluetooth HID APK** in GitHub Actions and confirm green build with auto-incremented `versionCode`.
- [ ] **Clean Update Test:** Uninstall the old randomly-signed APK once, install the new build, then confirm the *next* CI build updates cleanly in-place with zero "package conflicts" error.
- [ ] **On-Device Guardrail Test:** In **Settings → Updates & Add-ons**, check updates against `https://trippleaisysytems.github.io/JOKER`, install a sample add-on pack, confirm safe items queue cleanly, and verify blocked commands are rejected.
- [ ] **Idle Screensaver Test:** Confirm tapping drops the card deck without bouncing back and returns after the configured idle delay (10s default).
- [ ] **Release Manifest Sync:** Update `public/apk/manifest.json` (`versionCode`, `versionName`, `sha256`, `apkUrl`) whenever publishing a new APK release.
- [ ] **Dependency Cleanup (Optional):** Remove unused legacy packages (`xlsx`, `ws`, `qrcode`) from `package.json` if not needed for future tooling.

---

> **Keep this in mind:** A build that works in a demo is not the same as a release that is verified, signed consistently, and documented in writing. Keep these five files updated whenever permissions, storage, or online endpoints change.
