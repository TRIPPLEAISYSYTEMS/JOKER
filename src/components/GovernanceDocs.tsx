import {useEffect, useState} from 'react';
import {
  CheckCircle2,
  ClipboardCheck,
  Copy,
  Database,
  FileCheck2,
  KeyRound,
  RotateCcw,
  ShieldAlert,
  ShieldCheck,
} from 'lucide-react';

type DocTab = 'security' | 'login' | 'data' | 'threat' | 'launch';

interface ChecklistItem {
  id: string;
  label: string;
  detail: string;
  defaultChecked: boolean;
  ownerAction?: boolean;
}

const STORAGE_KEY = 'joker_five_docs_checklist_v1';

const LAUNCH_ITEMS: ChecklistItem[] = [
  {
    id: 'sec-rules',
    label: '01 Security Rules — Built and verified in code',
    detail:
      'HTTPS-only GitHub Pages client, usesCleartextTraffic="false", 256 KB JSON cap, ScriptGuardrails filtering, FileReplay zip/size bounds, zero hardcoded secrets, safe hub headers.',
    defaultChecked: true,
  },
  {
    id: 'login-rules',
    label: '02 Login Rules — Least-privilege access verified',
    detail:
      'No in-app accounts or admin panel; JokerHidService exported="false", neverForLocation BT scan, OS lock screen + 10s default card-deck screensaver, no silent install permission.',
    defaultChecked: true,
  },
  {
    id: 'data-rules',
    label: '03 Data Rules — Local-only storage & deletion built',
    detail:
      'No cloud database, no payments, no analytics, allowBackup="false", on-device Clear Log / Remove Add-on / Uninstall erasure, privacy law table documented.',
    defaultChecked: true,
  },
  {
    id: 'signing-secrets',
    label: 'Add permanent signing secrets in GitHub Settings',
    detail:
      'Set ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, and ANDROID_KEY_PASSWORD so signing never depends on expiring Actions cache.',
    defaultChecked: false,
    ownerAction: true,
  },
  {
    id: 'ci-build',
    label: 'Run fresh APK build & confirm in-place update',
    detail:
      'Run Build Joker Bluetooth HID APK in GitHub Actions, uninstall any old mismatched APK once, then verify the next build updates with zero package conflict.',
    defaultChecked: false,
    ownerAction: true,
  },
  {
    id: 'on-device-test',
    label: 'Run on-device guardrail & screensaver checks',
    detail:
      'Confirm Update Check reaches GitHub Pages, blocked commands are dropped from add-ons, and tapping drops the deck cleanly with a 10s idle reset.',
    defaultChecked: false,
    ownerAction: true,
  },
  {
    id: 'manifest-sync',
    label: 'Sync manifest.json on each new release',
    detail:
      'Update public/apk/manifest.json (versionCode, versionName, sha256, apkUrl) whenever publishing a new APK.',
    defaultChecked: false,
    ownerAction: true,
  },
  {
    id: 'dep-cleanup',
    label: 'Clean up unused legacy npm dependencies (optional)',
    detail:
      'Legacy packages (xlsx, ws, qrcode) are no longer imported by the static hub; remove them if not needed.',
    defaultChecked: false,
    ownerAction: true,
  },
];

const DEFAULT_CHECKS: Record<string, boolean> = Object.fromEntries(
  LAUNCH_ITEMS.map((item) => [item.id, item.defaultChecked]),
);

const TABS: {id: DocTab; num: string; title: string; icon: typeof ShieldCheck}[] = [
  {id: 'security', num: '01', title: 'Security Rules', icon: ShieldCheck},
  {id: 'login', num: '02', title: 'Login Rules', icon: KeyRound},
  {id: 'data', num: '03', title: 'Data Rules', icon: Database},
  {id: 'threat', num: '04', title: 'Threat Map', icon: ShieldAlert},
  {id: 'launch', num: '05', title: 'Launch Checklist', icon: ClipboardCheck},
];

function StatusTag({
  tone,
  children,
}: {
  tone: 'ok' | 'info' | 'warn';
  children: string;
}) {
  const cls =
    tone === 'ok'
      ? 'border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-900 dark:bg-emerald-950/40 dark:text-emerald-300'
      : tone === 'warn'
        ? 'border-amber-200 bg-amber-50 text-amber-800 dark:border-amber-900 dark:bg-amber-950/40 dark:text-amber-300'
        : 'border-slate-200 bg-slate-100 text-slate-700 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-300';
  return (
    <span className={`inline-block rounded-md border px-2 py-0.5 font-mono text-[11px] font-medium ${cls}`}>
      {children}
    </span>
  );
}

export default function GovernanceDocs() {
  const [activeTab, setActiveTab] = useState<DocTab>('security');
  const [checks, setChecks] = useState<Record<string, boolean>>(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (!saved) return DEFAULT_CHECKS;
      const parsed = JSON.parse(saved) as Record<string, boolean>;
      return {...DEFAULT_CHECKS, ...parsed};
    } catch {
      return DEFAULT_CHECKS;
    }
  });
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(checks));
    } catch {
      // Ignore storage quota errors in restricted browsing contexts.
    }
  }, [checks]);

  const completedCount = LAUNCH_ITEMS.filter((item) => checks[item.id]).length;

  function toggleItem(id: string) {
    setChecks((prev) => ({...prev, [id]: !prev[id]}));
  }

  function resetChecklist() {
    setChecks(DEFAULT_CHECKS);
  }

  async function copySummary() {
    const lines = [
      'Joker BT — Five Documents Launch Status',
      `Repository: TRIPPLEAISYSYTEMS/JOKER`,
      `Checklist: ${completedCount}/${LAUNCH_ITEMS.length} verified`,
      '',
      ...LAUNCH_ITEMS.map((item) => `[${checks[item.id] ? 'x' : ' '}] ${item.label}`),
    ];
    try {
      await navigator.clipboard.writeText(lines.join('\n'));
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  }

  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-slate-800 dark:bg-[#131a2d]">
      <div className="mb-4 flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <FileCheck2 className="h-4 w-4 text-violet-600 dark:text-violet-400" />
            <h3 className="text-base font-semibold">Five Security &amp; Governance Documents</h3>
          </div>
          <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            Written answers backed by the live codebase in{' '}
            <code className="font-mono">docs/01–05-*.md</code>.
          </p>
        </div>
        <span className="font-mono text-xs text-slate-500 dark:text-slate-400">
          {completedCount}/{LAUNCH_ITEMS.length} ticked
        </span>
      </div>

      <div className="mb-5 flex gap-2 overflow-x-auto pb-1">
        {TABS.map((tab) => {
          const Icon = tab.icon;
          const active = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => setActiveTab(tab.id)}
              className={`inline-flex shrink-0 items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors ${
                active
                  ? 'border-violet-600 bg-violet-600 text-white'
                  : 'border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300 dark:hover:bg-slate-800'
              }`}
            >
              <Icon className="h-3.5 w-3.5" />
              <span className="font-mono opacity-80">{tab.num}</span>
              <span>{tab.title}</span>
            </button>
          );
        })}
      </div>

      {activeTab === 'security' && (
        <div className="space-y-3 text-xs leading-relaxed text-slate-700 dark:text-slate-300">
          <div className="rounded-xl border border-slate-200 bg-slate-50 p-4 dark:border-slate-800 dark:bg-slate-900/60">
            <div className="mb-1 flex items-center justify-between gap-2">
              <p className="font-semibold text-slate-900 dark:text-slate-100">
                Input checking &amp; code-injection protection
              </p>
              <StatusTag tone="ok">Verified</StatusTag>
            </div>
            <p>
              The GitHub Pages URL editor enforces <code className="font-mono">https://*.github.io</code>{' '}
              only (no credentials, query strings, IP literals, or localhost). Downloads cap JSON at{' '}
              <strong>256 KB</strong> with <strong>8s timeouts</strong> and manual redirect checks.
              Every add-on command passes <code className="font-mono">ScriptGuardrails</code> on
              install and before queueing. Web UI renders all content as safe text bindings.
            </p>
          </div>

          <div className="rounded-xl border border-slate-200 bg-slate-50 p-4 dark:border-slate-800 dark:bg-slate-900/60">
            <div className="mb-1 flex items-center justify-between gap-2">
              <p className="font-semibold text-slate-900 dark:text-slate-100">
                Passwords, keys &amp; signing secrets
              </p>
              <StatusTag tone="ok">No Secrets in Code</StatusTag>
            </div>
            <p>
              Zero hardcoded API keys, tokens, or passwords exist in source. Optional permanent
              Android signing uses GitHub Repository Secrets decoded only to temporary CI storage
              and wiped after every job.
            </p>
          </div>

          <div className="rounded-xl border border-slate-200 bg-slate-50 p-4 dark:border-slate-800 dark:bg-slate-900/60">
            <div className="mb-1 flex items-center justify-between gap-2">
              <p className="font-semibold text-slate-900 dark:text-slate-100">
                Encryption, backups &amp; updates
              </p>
              <StatusTag tone="ok">Verified</StatusTag>
            </div>
            <p>
              Cleartext HTTP is blocked at both app and OS levels (
              <code className="font-mono">usesCleartextTraffic=&quot;false&quot;</code>). Android
              backups are disabled (<code className="font-mono">allowBackup=&quot;false&quot;</code>).
              Updates are checked manually over HTTPS and confirmed through Android&apos;s browser.
            </p>
          </div>
        </div>
      )}

      {activeTab === 'login' && (
        <div className="space-y-3 text-xs text-slate-700 dark:text-slate-300">
          <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-slate-800">
            <table className="w-full min-w-[520px] border-collapse text-left">
              <thead className="bg-slate-100 text-[11px] font-semibold tracking-wide text-slate-600 uppercase dark:bg-slate-900 dark:text-slate-400">
                <tr>
                  <th className="px-4 py-2.5">Role</th>
                  <th className="px-4 py-2.5">Access Method</th>
                  <th className="px-4 py-2.5">What They Can Access</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    Phone Owner
                  </td>
                  <td className="px-4 py-2.5">Android screen lock</td>
                  <td className="px-4 py-2.5">Local workflows, scripts, add-ons, settings, BT pairing</td>
                </tr>
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    Connected PC
                  </td>
                  <td className="px-4 py-2.5">OS Bluetooth HID pairing</td>
                  <td className="px-4 py-2.5">Keyboard/mouse reports only (zero phone data)</td>
                </tr>
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    Maintainer
                  </td>
                  <td className="px-4 py-2.5">GitHub account (2FA)</td>
                  <td className="px-4 py-2.5">Code, Actions builds, Pages manifest, Secrets</td>
                </tr>
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    Hub Visitor
                  </td>
                  <td className="px-4 py-2.5">Public HTTPS browser</td>
                  <td className="px-4 py-2.5">Read-only APK notes, add-on JSONs, and these 5 docs</td>
                </tr>
              </tbody>
            </table>
          </div>
          <p className="leading-relaxed text-slate-600 dark:text-slate-400">
            Least-privilege enforced: no accounts or cookies, <code className="font-mono">JokerHidService</code>{' '}
            is not exported, Bluetooth scan uses <code className="font-mono">neverForLocation</code>,
            and no silent package-install permission is requested.
          </p>
        </div>
      )}

      {activeTab === 'data' && (
        <div className="space-y-3 text-xs text-slate-700 dark:text-slate-300">
          <div className="rounded-xl border border-slate-200 bg-slate-50 p-4 dark:border-slate-800 dark:bg-slate-900/60">
            <div className="mb-1 flex items-center justify-between gap-2">
              <p className="font-semibold text-slate-900 dark:text-slate-100">
                Local-only storage &amp; deletion
              </p>
              <StatusTag tone="ok">Zero Cloud DB</StatusTag>
            </div>
            <p className="leading-relaxed">
              No personal client data, no payment card numbers, no analytics, and no uploaded files
              leave the phone. Saved settings, scripts, error logs, and add-ons live in private
              Android storage with backups disabled. Users can delete individual logs, scripts, or
              add-ons immediately, or wipe everything by clearing storage / uninstalling.
            </p>
          </div>

          <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-slate-800">
            <table className="w-full min-w-[420px] border-collapse text-left">
              <thead className="bg-slate-100 text-[11px] font-semibold tracking-wide text-slate-600 uppercase dark:bg-slate-900 dark:text-slate-400">
                <tr>
                  <th className="px-4 py-2.5">Region</th>
                  <th className="px-4 py-2.5">Law to Check</th>
                  <th className="px-4 py-2.5">Current Posture</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                <tr>
                  <td className="px-4 py-2">European Union</td>
                  <td className="px-4 py-2 font-mono">GDPR</td>
                  <td className="px-4 py-2">No server-side PII, cookies, or tracking</td>
                </tr>
                <tr>
                  <td className="px-4 py-2">United Kingdom</td>
                  <td className="px-4 py-2 font-mono">UK GDPR</td>
                  <td className="px-4 py-2">No server-side PII, cookies, or tracking</td>
                </tr>
                <tr>
                  <td className="px-4 py-2">Brazil</td>
                  <td className="px-4 py-2 font-mono">LGPD</td>
                  <td className="px-4 py-2">No server-side PII collected or shared</td>
                </tr>
                <tr>
                  <td className="px-4 py-2">Canada</td>
                  <td className="px-4 py-2 font-mono">PIPEDA / AB / BC / QC</td>
                  <td className="px-4 py-2">No server-side PII collected or disclosed</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      )}

      {activeTab === 'threat' && (
        <div className="space-y-3 text-xs text-slate-700 dark:text-slate-300">
          <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-slate-800">
            <table className="w-full min-w-[540px] border-collapse text-left">
              <thead className="bg-slate-100 text-[11px] font-semibold tracking-wide text-slate-600 uppercase dark:bg-slate-900 dark:text-slate-400">
                <tr>
                  <th className="px-4 py-2.5">Entry Point</th>
                  <th className="px-4 py-2.5">Risk</th>
                  <th className="px-4 py-2.5">Protection Built In</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    Login page
                  </td>
                  <td className="px-4 py-2.5"><StatusTag tone="info">N/A</StatusTag></td>
                  <td className="px-4 py-2.5">None exists; OS screen lock protects device access</td>
                </tr>
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    URL / script inputs
                  </td>
                  <td className="px-4 py-2.5"><StatusTag tone="ok">Low</StatusTag></td>
                  <td className="px-4 py-2.5">Strict HTTPS GitHub Pages allowlist + ScriptGuardrails</td>
                </tr>
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    File Replay uploads
                  </td>
                  <td className="px-4 py-2.5"><StatusTag tone="warn">Medium</StatusTag></td>
                  <td className="px-4 py-2.5">On-phone parser with 15 MB / zip-bomb / 250×26 row caps</td>
                </tr>
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    Online add-ons &amp; updates
                  </td>
                  <td className="px-4 py-2.5"><StatusTag tone="warn">Medium</StatusTag></td>
                  <td className="px-4 py-2.5">TLS only, 256 KB cap, manual redirects, declarative JSON only</td>
                </tr>
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    Bluetooth HID service
                  </td>
                  <td className="px-4 py-2.5"><StatusTag tone="warn">Medium</StatusTag></td>
                  <td className="px-4 py-2.5">Not exported, target confirm dialog, notification STOP, key release</td>
                </tr>
                <tr>
                  <td className="px-4 py-2.5 font-semibold text-slate-900 dark:text-slate-100">
                    Hub server &amp; CI signing
                  </td>
                  <td className="px-4 py-2.5"><StatusTag tone="ok">Low</StatusTag></td>
                  <td className="px-4 py-2.5">Read-only health route, security headers, temp secret cleanup</td>
                </tr>
              </tbody>
            </table>
          </div>
          <p className="leading-relaxed text-slate-600 dark:text-slate-400">
            Open items before wide release: configure permanent GitHub signing secrets, run the
            on-device verification pass in the Launch Checklist, and optionally prune unused legacy
            packages from <code className="font-mono">package.json</code>.
          </p>
        </div>
      )}

      {activeTab === 'launch' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-xs text-slate-600 dark:text-slate-400">
              Tick each item only after verifying it in code or on your device. Saved locally in
              your browser.
            </p>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={copySummary}
                className="inline-flex items-center gap-1 rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800"
              >
                {copied ? (
                  <CheckCircle2 className="h-3.5 w-3.5 text-emerald-500" />
                ) : (
                  <Copy className="h-3.5 w-3.5" />
                )}
                {copied ? 'Copied' : 'Copy Status'}
              </button>
              <button
                type="button"
                onClick={resetChecklist}
                className="inline-flex items-center gap-1 rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300 dark:hover:bg-slate-800"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                Reset
              </button>
            </div>
          </div>

          <div className="space-y-2">
            {LAUNCH_ITEMS.map((item) => {
              const checked = !!checks[item.id];
              return (
                <label
                  key={item.id}
                  className="flex cursor-pointer items-start gap-3 rounded-xl border border-slate-200 bg-slate-50 p-3.5 transition-colors hover:border-violet-400 dark:border-slate-800 dark:bg-slate-900/60 dark:hover:border-violet-500"
                >
                  <input
                    type="checkbox"
                    checked={checked}
                    onChange={() => toggleItem(item.id)}
                    className="mt-0.5 h-4 w-4 rounded accent-violet-600"
                  />
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span
                        className={`text-xs font-semibold ${
                          checked
                            ? 'text-emerald-700 dark:text-emerald-300'
                            : 'text-slate-900 dark:text-slate-100'
                        }`}
                      >
                        {item.label}
                      </span>
                      {item.ownerAction && !checked && (
                        <StatusTag tone="warn">Owner Check</StatusTag>
                      )}
                    </div>
                    <p className="mt-0.5 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                      {item.detail}
                    </p>
                  </div>
                </label>
              );
            })}
          </div>
        </div>
      )}
    </section>
  );
}
