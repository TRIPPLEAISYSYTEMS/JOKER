# 03 — Data Rules

**Project:** Joker BT (Android Bluetooth HID APK + Static GitHub Pages Hub)  
**Repository:** `TRIPPLEAISYSYTEMS/JOKER`  
**Last Reviewed:** 2026-12-25

Written record of what data Joker BT stores, where it lives, how it is protected, when it is deleted, and which privacy laws apply.

---

## 1. What client information does it keep? Is every item actually needed?

**Status: Verified (Data Minimisation)**

Joker BT collects **zero personal client data, zero analytics, and zero cloud telemetry**. All state stays locally on the phone owner's device in private `SharedPreferences`:

| Preference Store | What Is Stored | Why It Is Needed |
| :--- | :--- | :--- |
| `joker_bt_prefs` | Theme/accent, idle screensaver delay, typing speed/ratio defaults, preferred workflows, queue, queue/completion config, selected paired PC Bluetooth address, GitHub Pages base URL | Restores user settings and connects to the chosen PC |
| `joker_custom_scripts_prefs` | User-saved local pure-terminal script templates | Re-runs saved scripts without retyping |
| `joker_addons_prefs` | Downloaded declarative JSON add-on packs (max 30 packs, guardrail-filtered) | Offline access to installed terminal packs |
| Local error log | App error category, message, timestamp (no personal names/files/passwords) | On-device troubleshooting |
| Hub browser `localStorage` | Interactive Launch Checklist tick marks (only on the GitHub Pages hub) | Saves your personal checklist progress locally in your browser |

- **No files uploaded to any server.** `.xlsx`, `.csv`, and `.ps1` files in File Replay are parsed strictly in phone RAM via `FileReplayEngine.kt`.
- **No external tracking scripts, cookies, or telemetry endpoints** exist.

## 2. Does any card number touch our database, or does a payment provider hold it?

**Status: Verified (No Payments)**

Joker BT has **no checkout, billing, subscriptions, or payment processing**. Card numbers are never requested, processed, transmitted, or stored anywhere.

## 3. Is it encrypted all the way, and where is it stored?

**Status: Verified**

- **Database location:** There is **no cloud database**. Data lives exclusively inside the Android app's private storage directory on the user's phone (`Context.MODE_PRIVATE`).
- **Backups:** Disabled via `android:allowBackup="false"` so local preferences are not uploaded to cloud backups or pulled via ADB backup.
- **Transit encryption:**
  - Outbound fetches to GitHub Pages use **HTTPS/TLS** only (`GitHubPagesClient.kt` + `android:usesCleartextTraffic="false"`).
  - Outbound PC control uses **Bluetooth HID link-layer encryption**.

## 4. When is data deleted, and who verifies it happened?

**Status: Verified (User-Controlled Deletion)**

- **Individual items:**
  - Clear Error Log: **Settings → Error Log & Alerts → Clear** (deletes immediately).
  - Remove Add-on Pack: **Settings → Updates & Add-ons → Installed Packs → Remove** (deletes immediately).
  - Delete Custom Script: Scripts tab delete button (deletes immediately).
- **Full erasure:** Android **App Info → Storage → Clear storage** or **Uninstall Joker BT** permanently deletes all local `SharedPreferences` immediately.
- **Checklist progress on web hub:** Reset button in the Launch Checklist tab clears `localStorage` immediately.
- **Retention limit:** Since no central database exists, no orphaned client records remain after a user removes an item or uninstalls the app.

## 5. Which countries do users live in, and which privacy law applies?

Because Joker BT stores no server-side personal data, has no accounts, and sets no tracking cookies, core obligations are minimized — however, if you distribute the APK publicly or add accounts/cloud features in the future, review these laws before launch:

| Region | Law to Check | Joker BT Status Today |
| :--- | :--- | :--- |
| **European Union** | **GDPR** | No server-side PII, no cookies, no analytics; local-only data minimisation applies |
| **United Kingdom** | **UK GDPR** | No server-side PII, no cookies, no analytics; local-only data minimisation applies |
| **Brazil** | **LGPD** | No server-side PII collected or shared with third parties |
| **Canada** | **PIPEDA** (plus AB, BC, or Québec provincial laws) | No server-side PII collected or disclosed |
| **Any future cloud feature** | Re-assess all regions above before shipping | Update this document before adding login, analytics, or a backend database |
