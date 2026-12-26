import {useEffect, useState} from 'react';
import {
  CheckCircle2,
  Copy,
  Download,
  ExternalLink,
  Layers,
  Moon,
  ShieldCheck,
  Smartphone,
  Sun,
  Terminal,
} from 'lucide-react';
import GovernanceDocs from './components/GovernanceDocs';

interface ApkManifest {
  versionCode: number;
  versionName: string;
  minAndroidApi?: number;
  publishedAt?: string;
  apkUrl?: string;
  sha256?: string;
  notes?: string;
}

interface AddonSummary {
  id: string;
  name: string;
  version: string;
  category: string;
  description: string;
  author?: string;
  packUrl: string;
  itemCount?: number;
}

interface AddonIndex {
  updatedAt?: string;
  addons: AddonSummary[];
}

function safeHttpsUrl(raw?: string): string | null {
  if (!raw) return null;
  try {
    const parsed = new URL(raw);
    if (parsed.protocol !== 'https:') return null;
    if (parsed.username || parsed.password) return null;
    return parsed.toString();
  } catch {
    return null;
  }
}

export default function App() {
  const [dark, setDark] = useState(true);
  const [manifest, setManifest] = useState<ApkManifest | null>(null);
  const [addons, setAddons] = useState<AddonSummary[]>([]);
  const [addonsUpdatedAt, setAddonsUpdatedAt] = useState('');
  const [loadError, setLoadError] = useState('');
  const [copiedUrl, setCopiedUrl] = useState(false);
  const [copiedSha, setCopiedSha] = useState(false);

  const hubUrl =
    typeof window !== 'undefined'
      ? `${window.location.origin}${window.location.pathname.replace(/\/$/, '')}`
      : 'https://trippleaisysytems.github.io/JOKER';

  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark);
  }, [dark]);

  useEffect(() => {
    let active = true;
    async function load() {
      try {
        const [mRes, aRes] = await Promise.all([
          fetch('./apk/manifest.json', {cache: 'no-store'}),
          fetch('./apk/addons/index.json', {cache: 'no-store'}),
        ]);
        if (!mRes.ok || !aRes.ok) {
          throw new Error('Could not read APK manifest or add-on index.');
        }
        const mData = (await mRes.json()) as ApkManifest;
        const aData = (await aRes.json()) as AddonIndex;
        if (!active) return;
        setManifest(mData);
        setAddons(Array.isArray(aData.addons) ? aData.addons : []);
        setAddonsUpdatedAt(aData.updatedAt || '');
      } catch (err) {
        if (!active) return;
        setLoadError(err instanceof Error ? err.message : 'Unable to load release metadata.');
      }
    }
    load();
    return () => {
      active = false;
    };
  }, []);

  const downloadUrl = safeHttpsUrl(manifest?.apkUrl);

  async function handleCopyHubUrl() {
    try {
      await navigator.clipboard.writeText(hubUrl);
      setCopiedUrl(true);
      setTimeout(() => setCopiedUrl(false), 1800);
    } catch {
      setCopiedUrl(false);
    }
  }

  async function handleCopySha() {
    if (!manifest?.sha256) return;
    try {
      await navigator.clipboard.writeText(manifest.sha256);
      setCopiedSha(true);
      setTimeout(() => setCopiedSha(false), 1800);
    } catch {
      setCopiedSha(false);
    }
  }

  return (
    <div className="min-h-screen bg-[#f3f5fb] text-slate-900 transition-colors dark:bg-[#0a0e1a] dark:text-slate-100">
      <div className="jk-stripe h-1 w-full" />

      <header className="mx-auto flex max-w-4xl items-center justify-between px-6 py-5">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-violet-600 text-white shadow-sm">
            <Smartphone className="h-5 w-5" />
          </div>
          <div>
            <h1 className="text-lg font-bold tracking-tight">Joker BT</h1>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Android APK &amp; GitHub Pages Hub
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={() => setDark((d) => !d)}
          className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-600 hover:bg-slate-50 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-300 dark:hover:bg-slate-800"
          aria-label="Toggle color theme"
        >
          {dark ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
        </button>
      </header>

      <main className="mx-auto max-w-4xl space-y-6 px-6 pb-16">
        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-slate-800 dark:bg-[#131a2d]">
          <div className="flex flex-col gap-5 sm:flex-row sm:items-start sm:justify-between">
            <div className="space-y-2">
              <p className="font-mono text-xs font-medium tracking-wider text-violet-600 uppercase dark:text-violet-400">
                Android-Only Project
              </p>
              <h2 className="text-2xl font-bold tracking-tight">
                {manifest
                  ? `Joker BT v${manifest.versionName}`
                  : 'Joker BT Android Release'}
              </h2>
              <p className="max-w-xl text-sm leading-relaxed text-slate-600 dark:text-slate-300">
                All web simulation and activity features have been removed. This GitHub Pages
                site now serves APK update manifests and guardrail-checked terminal add-on packs
                directly to the Android app over HTTPS.
              </p>
            </div>

            <div className="flex shrink-0 flex-col gap-2 sm:items-end">
              {downloadUrl ? (
                <a
                  href={downloadUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="jk-btn-primary inline-flex items-center justify-center gap-2 rounded-xl px-5 py-2.5 text-sm font-semibold transition-colors"
                >
                  <Download className="h-4 w-4" />
                  Download APK
                </a>
              ) : (
                <span className="inline-flex items-center justify-center gap-2 rounded-xl border border-slate-200 px-4 py-2 text-xs text-slate-500 dark:border-slate-700 dark:text-slate-400">
                  Release link unavailable
                </span>
              )}
              {manifest && (
                <span className="font-mono text-xs text-slate-500 dark:text-slate-400">
                  Build {manifest.versionCode}
                  {manifest.minAndroidApi ? ` · Android API ${manifest.minAndroidApi}+` : ''}
                  {manifest.publishedAt ? ` · ${manifest.publishedAt}` : ''}
                </span>
              )}
            </div>
          </div>

          {manifest?.notes && (
            <div className="mt-5 rounded-xl border border-slate-200 bg-slate-50 p-4 text-sm text-slate-700 dark:border-slate-800 dark:bg-slate-900/60 dark:text-slate-300">
              <p className="mb-1 text-xs font-semibold tracking-wide text-slate-500 uppercase dark:text-slate-400">
                Release Notes
              </p>
              <p>{manifest.notes}</p>
            </div>
          )}

          {manifest && (
            <div className="mt-3 flex flex-col gap-2 rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 sm:flex-row sm:items-center sm:justify-between dark:border-slate-800 dark:bg-slate-900/60">
              <div className="min-w-0">
                <p className="text-[11px] font-semibold tracking-wide text-slate-500 uppercase dark:text-slate-400">
                  APK Integrity (SHA-256)
                </p>
                <p className="truncate font-mono text-xs text-slate-700 dark:text-slate-300">
                  {manifest.sha256
                    ? manifest.sha256
                    : 'Auto-populated by GitHub Actions on the next APK build'}
                </p>
              </div>
              {manifest.sha256 && (
                <button
                  type="button"
                  onClick={handleCopySha}
                  className="inline-flex shrink-0 items-center justify-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800"
                >
                  {copiedSha ? (
                    <CheckCircle2 className="h-3.5 w-3.5 text-emerald-500" />
                  ) : (
                    <Copy className="h-3.5 w-3.5" />
                  )}
                  {copiedSha ? 'Copied' : 'Copy SHA-256'}
                </button>
              )}
            </div>
          )}

          {loadError && (
            <p className="mt-4 rounded-xl border border-amber-300 bg-amber-50 px-4 py-2.5 text-xs text-amber-800 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-300">
              {loadError}
            </p>
          )}
        </section>

        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-slate-800 dark:bg-[#131a2d]">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <h3 className="text-base font-semibold">Connect the APK to This Site</h3>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                In Joker BT on Android, open Settings → Updates &amp; Add-ons and enter your
                GitHub Pages HTTPS URL.
              </p>
            </div>
            <button
              type="button"
              onClick={handleCopyHubUrl}
              className="inline-flex items-center justify-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800"
            >
              {copiedUrl ? <CheckCircle2 className="h-3.5 w-3.5 text-emerald-500" /> : <Copy className="h-3.5 w-3.5" />}
              {copiedUrl ? 'Copied' : 'Copy URL'}
            </button>
          </div>

          <div className="mt-4 grid gap-3 sm:grid-cols-2">
            <a
              href="./apk/manifest.json"
              target="_blank"
              rel="noopener noreferrer"
              className="flex items-center justify-between rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 text-xs font-mono hover:border-violet-400 dark:border-slate-800 dark:bg-slate-900/60 dark:hover:border-violet-500"
            >
              <span>./apk/manifest.json</span>
              <ExternalLink className="h-3.5 w-3.5 text-slate-400" />
            </a>
            <a
              href="./apk/addons/index.json"
              target="_blank"
              rel="noopener noreferrer"
              className="flex items-center justify-between rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 text-xs font-mono hover:border-violet-400 dark:border-slate-800 dark:bg-slate-900/60 dark:hover:border-violet-500"
            >
              <span>./apk/addons/index.json</span>
              <ExternalLink className="h-3.5 w-3.5 text-slate-400" />
            </a>
          </div>
        </section>

        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-slate-800 dark:bg-[#131a2d]">
          <div className="mb-4 flex items-center justify-between">
            <div className="flex items-center gap-2">
              <Layers className="h-4 w-4 text-violet-600 dark:text-violet-400" />
              <h3 className="text-base font-semibold">Published Add-on Packs</h3>
            </div>
            {addonsUpdatedAt && (
              <span className="font-mono text-xs text-slate-500 dark:text-slate-400">
                Updated {addonsUpdatedAt}
              </span>
            )}
          </div>

          {addons.length === 0 ? (
            <p className="text-sm text-slate-500 dark:text-slate-400">
              No add-on packs are currently listed in <code>./apk/addons/index.json</code>.
            </p>
          ) : (
            <div className="grid gap-3 sm:grid-cols-2">
              {addons.map((addon) => {
                const packHref = `./apk/addons/${addon.packUrl.replace(/^\.\//, '')}`;
                return (
                  <div
                    key={addon.id}
                    className="flex flex-col justify-between rounded-xl border border-slate-200 bg-slate-50 p-4 dark:border-slate-800 dark:bg-slate-900/60"
                  >
                    <div>
                      <div className="flex items-center justify-between gap-2">
                        <h4 className="text-sm font-semibold">{addon.name}</h4>
                        <span className="font-mono text-xs text-slate-500 dark:text-slate-400">
                          v{addon.version}
                        </span>
                      </div>
                      <p className="mt-1.5 text-xs leading-relaxed text-slate-600 dark:text-slate-300">
                        {addon.description}
                      </p>
                    </div>
                    <div className="mt-3 flex items-center justify-between pt-2 text-xs text-slate-500 dark:text-slate-400">
                      <span className="font-mono">
                        {addon.category}
                        {typeof addon.itemCount === 'number' ? ` · ${addon.itemCount} items` : ''}
                      </span>
                      <a
                        href={packHref}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex items-center gap-1 font-medium text-violet-600 hover:underline dark:text-violet-400"
                      >
                        JSON
                        <ExternalLink className="h-3 w-3" />
                      </a>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        <GovernanceDocs />

        <section className="grid gap-4 sm:grid-cols-2">
          <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-slate-800 dark:bg-[#131a2d]">
            <div className="mb-2 flex items-center gap-2 text-sm font-semibold">
              <ShieldCheck className="h-4 w-4 text-emerald-500" />
              Safety Guarantees
            </div>
            <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-300">
              Add-ons are strictly declarative JSON packs checked by the APK&apos;s terminal
              guardrails before saving or queueing. Only HTTPS GitHub Pages links are accepted,
              and APK updates open in Android&apos;s browser for user-confirmed installation.
            </p>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-slate-800 dark:bg-[#131a2d]">
            <div className="mb-2 flex items-center gap-2 text-sm font-semibold">
              <Terminal className="h-4 w-4 text-cyan-500" />
              Build the APK
            </div>
            <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-300">
              Open <code className="font-mono">android-hid-app/</code> in Android Studio or run
              the GitHub Actions <code className="font-mono">Build Joker Bluetooth HID APK</code>{' '}
              workflow to compile and download <code className="font-mono">app-debug.apk</code>.
            </p>
          </div>
        </section>
      </main>
    </div>
  );
}
