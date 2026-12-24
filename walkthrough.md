# Security Summary

**Reviewed Files**: 42
**Issues Resolved**: 10

### Issues Resolved
| Area | File | Line | What Was Happening | Impact | Status | How It Was Fixed |
|---|---|---|---|---|---|---|
| PowerShell Command Injection via Headers | `server.ts` | 102–140 | Unvalidated `Host` / `X-Forwarded-Proto` headers and `APP_URL` were interpolated directly into generated PowerShell bridge script strings and comments. | High | Fixed | Added strict host/IPv6/protocol validation (`SAFE_HOST_PATTERN`, `isValidHostHeader`), `new URL(...)` checks on `APP_URL` and `ws:`/`wss:` origins, single-quote escaping (`escapePsSingleQuote`), and comment marker stripping (`sanitizePsComment`). |
| Client-Side Bridge Script Injection | `src/scripts/bridge.ts` | 65–88 | Bridge URL and room code values were interpolated into PowerShell script literals and comments without escaping. | High | Fixed | Applied the same `ws:`/`wss:` origin validation, single-quote escaping, and comment sanitization as the server. |
| Filename Injection in Replay Script | `src/scripts/replay.ts` | 138–149 | Uploaded filenames were inserted directly into a PowerShell comment block and double-quoted `Write-Host` string, allowing `#>` or `$()` breakout. | High | Fixed | Sanitized filenames to strip newlines, `<#`/`#>`, quotes, backticks, and `$`, capped length at 100 characters, and switched `Write-Host` to a single-quoted literal. |
| Unbounded Spreadsheet & ZIP Expansion | `android-hid-app/app/src/main/java/com/joker/bthid/FileReplayEngine.kt` | 26, 113–153, 245–250 | Reading selected files and decompressing `.xlsx` ZIP entries had no size or entry limits, risking memory exhaustion from crafted archives. | High | Fixed | Added `readBytesBounded` enforcing a 15 MB input file cap, 200 ZIP entry cap, 10 MB per-entry cap, and 30 MB total uncompressed cap. |
| Path Traversal in XLSX Relationships | `android-hid-app/app/src/main/java/com/joker/bthid/FileReplayEngine.kt` | 129–144, 272 | Workbook relationship targets did not resolve `..` segments or confirm paths stayed inside `xl/`. | Medium | Fixed | Added `normalizeZipTargetPath` to resolve relative segments and discard any target escaping `xl/`. |
| Unbounded Web Workbook Uploads | `src/scripts/replay.ts`, `src/components/FileReplay.tsx` | 27–34 | Browser workbook parsing did not cap uploaded file byte size prior to parsing. | Medium | Fixed | Enforced a 15 MB `MAX_REPLAY_FILE_BYTES` limit before reading or parsing uploaded files. |
| Unsafe Remote Script Default | `src/components/BridgeSetup.tsx` | 25 | Remote script execution (`-AllowRemoteScripts`) defaulted to enabled in the generated setup command. | Medium | Fixed | Changed the default React state to `false` so remote script execution is strictly opt-in. |
| Unvalidated Relay Query Parameter | `src/App.tsx` | 34, 54–56 | The `?relay=` URL parameter and saved storage values were accepted without format checks, and storage calls were unguarded. | Low | Fixed | Added `isValidRelayParam` validation and wrapped `localStorage` access in `try/catch` helpers. |
| Android 14+ Foreground Service Permission Crash | `android-hid-app/app/src/main/java/com/joker/bthid/JokerHidService.kt`, `MainActivity.kt` | 1086, 241 | Starting the connected-device foreground service or Bluetooth intents without checking `BLUETOOTH_CONNECT` could crash with a `SecurityException`. | Medium | Fixed | Checked `hasBluetoothConnectPermission()` before starting the service and wrapped `startForeground` and Bluetooth `startActivity` calls in error handling that logs and stops gracefully. |
| Third-Party Dependency Advisories (`xlsx`) | `package.json` | — | `bun audit` flagged `xlsx@0.18.5` (direct dependency) for Prototype Pollution and ReDoS with no newer release published on npm; `glob`/`minimatch` (build-time dev transitive deps) also had moderate advisories. | High | Needs Follow-Up | Mitigated input exposure with a 15 MB upload cap; replacing `xlsx` requires either switching to the SheetJS CDN tarball (`>=0.20.2`) or migrating to another spreadsheet parser outside the npm registry. |

### Safeguards Verified
| Area | File | How It's Protected |
|---|---|---|
| Secrets & Environment Variables | `.env.example`, `server.ts` | No hardcoded API keys or credentials exist in source code; `.env.example` contains placeholders only. |
| Server Metadata & Upgrade Parsing | `server.ts` | `x-powered-by` is disabled, and WebSocket upgrade/connection URL parsing is wrapped in `try/catch` to reject malformed requests safely. |
| WebSocket Frame Bounds | `server.ts`, `src/scripts/bridge.ts` | Fragmented incoming WebSocket frames are buffered into a `MemoryStream` until `EndOfMessage` with a 64 KB cap. |
| Code Correctness & Stability | `WorkflowStore.kt`, `JokerHidService.kt`, `MainActivity.kt`, `HumanWorkflows.kt`, `ScriptLibrary.kt`, `src/scripts/library.ts`, `src/hooks/useRelaySocket.ts`, `src/components/PhoneRemote.tsx`, `src/components/ActivitySimulator.tsx` | Fixed the Kotlin syntax error (`"review" to "Doc Review"`), SendKeys escaping regexes, single-row PowerShell JSON unwrapping, async HID re-registration race, main-thread `sendKey` blocking, drag-lock release on panic stop, stale React timers/closures/presence state, overnight work-hours logic, and `Get-Random` / `SeekBar` bounds. |

---

## PoC Verification

### PowerShell Command Injection via HTTP Headers
#### Summary
| Field | Value |
|---|---|
| Issue Type | Command Injection (Header & Script Template) |
| Impact | High |
| Affected File | `server.ts:102-140` |
| Test Scenario | `GET /api/bridge.ps1?code=ABC123` with header `Host: evil.com'); Calc.exe; #` and `X-Forwarded-Proto: https;whoami` |

#### How It Was Fixed
`resolveBaseUrl` now accepts only `http` or `https` protocols and validates `Host` against strict hostname/IPv4/IPv6 regexes before constructing URLs. `buildBridgeScript` additionally parses the WebSocket URL to enforce `ws:`/`wss:`, escapes single quotes via `escapePsSingleQuote`, and strips `<#`, `#>`, CR, and LF via `sanitizePsComment`.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Malicious `Host` and `X-Forwarded-Proto` arrive at `/api/bridge.ps1` (`server.ts:452`) | Input enters `resolveBaseUrl(req)` |
| 2 | `isValidHostHeader(hostHeader)` (`server.ts:89-91, 105`) rejects `evil.com'); Calc.exe; #` and protocol check rejects `https;whoami` | Falls back to validated `APP_URL` or `localhost` default |
| 3 | `buildBridgeScript` escapes literals (`server.ts:137-138`) and strips comment breakouts (`server.ts:139-140`) | **Handled Safely** |

#### Conclusion
**Fix Verified** - Crafted `Host` or `X-Forwarded-Proto` headers can no longer break out of PowerShell string literals or comment blocks.

---

### Filename Breakout in Generated Replay Script
#### Summary
| Field | Value |
|---|---|
| Issue Type | Command Injection (Uploaded Filename) |
| Impact | High |
| Affected File | `src/scripts/replay.ts:138-149` |
| Test Scenario | Upload workbook named `report #> $(Start-Process calc) <#.xlsx` |

#### How It Was Fixed
`safeTitle` strips line breaks, `<#`, `#>`, quotes, backticks, and `$`, and caps length to 100 characters. `Write-Host` renders the title inside a single-quoted PowerShell literal (`psTitle`).

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Crafted filename enters replay script generator (`src/scripts/replay.ts:138`) | Reaches `safeTitle` sanitizer |
| 2 | Comment markers (`<#`, `#>`) and subexpression tokens (`$`, quotes, backticks) are stripped; single quotes are doubled (`src/scripts/replay.ts:145`) | Neutralized string produced |
| 3 | Inserted into comment header and single-quoted `Write-Host` (`src/scripts/replay.ts:149`) | **Handled Safely** |

#### Conclusion
**Fix Verified** - Uploaded filenames cannot execute arbitrary PowerShell commands when the generated replay script is run.

---

### Crafted XLSX Archive Memory Exhaustion & Path Traversal
#### Summary
| Field | Value |
|---|---|
| Issue Type | Resource Exhaustion & Zip Path Traversal |
| Impact | High |
| Affected File | `android-hid-app/app/src/main/java/com/joker/bthid/FileReplayEngine.kt:113-153, 245-272` |
| Test Scenario | Select a `.xlsx` containing 500 entries, a 50 MB uncompressed `sheet1.xml`, or a relationship target `../../etc/passwd` |

#### How It Was Fixed
`readBytesBounded` stops reading immediately if a file exceeds 15 MB, any ZIP entry exceeds 10 MB, or total uncompressed data exceeds 30 MB; entry count is capped at 200. `normalizeZipTargetPath` resolves `.` and `..` segments and returns `null` for any path leaving `xl/`.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Malicious `.xlsx` is passed to `parseUri` (`FileReplayEngine.kt:153`) | Stream read via `readBytesBounded` (15 MB cap) |
| 2 | During ZIP extraction, entry counter (`FileReplayEngine.kt:245`) and `readBytesBounded` (`FileReplayEngine.kt:250`) throw `IllegalArgumentException` on excess | Decompression aborts before OOM |
| 3 | Relationship target `../../etc/passwd` passes into `normalizeZipTargetPath` (`FileReplayEngine.kt:272`), which returns `null` | **Handled Safely** |

#### Conclusion
**Fix Verified** - Oversized archives are rejected with a clear error and relationship paths cannot escape the `xl/` directory.

---

### Unvalidated Bridge Setup Defaults & Relay Query Parameter
#### Summary
| Field | Value |
|---|---|
| Issue Type | Unsafe Default & Unvalidated Input |
| Impact | Medium |
| Affected File | `src/components/BridgeSetup.tsx:25`, `src/App.tsx:34, 54-56` |
| Test Scenario | Opening the app with `?relay=ws://evil.example/../../bad` or copying the default bridge setup command |

#### How It Was Fixed
`BridgeSetup` defaults `allowRemoteScripts` to `false` so remote command execution requires explicit user opt-in. `App.tsx` validates `?relay=` and stored relay values through `isValidRelayParam` before accepting them.

#### Step-by-Step Trace
| Step | What Happens in the Code | Outcome |
|---|---|---|
| 1 | Invalid `?relay=` parameter arrives at app startup (`src/App.tsx:54`) | Checked by `isValidRelayParam` |
| 2 | Rejected values fall back to empty string `''` | Malformed relay ignored |
| 3 | Default setup command omits `-AllowRemoteScripts` (`src/components/BridgeSetup.tsx:25, 36`) | **Handled Safely** |

#### Conclusion
**Fix Verified** - Remote script execution is opt-in only and malformed relay parameters are discarded on startup.

---

## Independent Review Verdict
- **Post-Fix Code & Logic Approval Score**: **9.0 / 10** (Conditional on upstream `xlsx` replacement and local Android Gradle build verification).
- **Web / Server Verification**: `compile_applet` (Vite/production build) and `lint_applet` (`tsc --noEmit`) both passed cleanly after fixes.
- **Android Note**: All Kotlin source fixes were verified by static code inspection because Android/Gradle build tooling is not installed in this container.
