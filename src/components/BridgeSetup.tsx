import { useEffect, useState } from 'react';
import { Check, Copy, Download, Monitor, ShieldCheck, Smartphone } from 'lucide-react';
import { buildWindowsBridgeScript, resolveEffectiveWsUrl } from '../scripts/bridge';
import { RoomPresence } from '../types';
import { PWAInstallButton } from './PWAInstallButton';

interface BridgeSetupProps {
  code: string;
  relayUrl: string;
  staticOffline: boolean;
  presence: RoomPresence;
  onChangeRelayUrl: (nextUrl: string) => void;
  onOpenPair: () => void;
}

export function BridgeSetup({
  code,
  relayUrl,
  staticOffline,
  presence,
  onChangeRelayUrl,
  onOpenPair,
}: BridgeSetupProps) {
  const [copiedCmd, setCopiedCmd] = useState(false);
  const [allowRemoteScripts, setAllowRemoteScripts] = useState(true);
  const [relayDraft, setRelayDraft] = useState(relayUrl);
  const [savedRelay, setSavedRelay] = useState(false);

  useEffect(() => {
    setRelayDraft(relayUrl);
  }, [relayUrl]);

  const effectiveWsUrl = resolveEffectiveWsUrl(relayUrl);

  const runCommand = `powershell -ExecutionPolicy Bypass -File .\\KeyGlide-Bridge-${code}.ps1${
    allowRemoteScripts ? ' -AllowRemoteScripts' : ''
  }`;

  const handleCopyCommand = async () => {
    try {
      await navigator.clipboard.writeText(runCommand);
      setCopiedCmd(true);
      window.setTimeout(() => setCopiedCmd(false), 1800);
    } catch {
      // ignore
    }
  };

  const handleDownloadBridge = () => {
    const content = buildWindowsBridgeScript(effectiveWsUrl, code);
    const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `KeyGlide-Bridge-${code}.ps1`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  };

  const handleSaveRelay = (e: React.FormEvent) => {
    e.preventDefault();
    onChangeRelayUrl(relayDraft.trim());
    setSavedRelay(true);
    window.setTimeout(() => setSavedRelay(false), 1600);
  };

  return (
    <div className="mx-auto w-full max-w-[1000px] px-4 py-8 sm:px-6 lg:px-8">
      <div className="mb-8 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-slate-900 sm:text-3xl dark:text-slate-100">
            Connect to Windows desktop
          </h1>
          <p className="mt-2 max-w-2xl text-sm leading-relaxed text-slate-600 dark:text-slate-400">
            Install KeyGlide as a standalone app on your laptop and Android phone, then run the lightweight PowerShell bridge on Windows to drive your real mouse, keyboard, Excel, and PowerShell windows.
          </p>
        </div>
        <PWAInstallButton variant="primary" label="Install KeyGlide app" />
      </div>

      {/* Live Connection Summary */}
      <div className="mb-8 grid grid-cols-1 gap-4 sm:grid-cols-3">
        <div className="rounded-xl border border-slate-200 bg-white p-4 dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
            <Monitor className="h-4 w-4 text-slate-400" />
            Windows bridge
          </div>
          <div className="mt-2 flex items-center gap-2 text-lg font-semibold text-slate-900 dark:text-white">
            {presence.bridges > 0 && (
              <span className="h-2 w-2 rounded-full bg-teal-600 dark:bg-teal-400" aria-hidden="true" />
            )}
            {presence.bridges > 0 ? 'Connected' : staticOffline ? 'Needs relay URL' : 'Not connected'}
          </div>
          <div className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            Room code <span className="font-mono text-slate-800 dark:text-slate-200">{code}</span>
          </div>
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-4 dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
            <Smartphone className="h-4 w-4 text-slate-400" />
            Paired phone
          </div>
          <div className="mt-2 text-lg font-semibold text-slate-900 dark:text-white">
            {presence.phones > 0 ? `${presence.phones} active` : 'Waiting to pair'}
          </div>
          <button
            type="button"
            onClick={onOpenPair}
            className="mt-0.5 text-xs font-medium text-teal-700 underline-offset-4 hover:underline dark:text-teal-400"
          >
            Show pairing QR code
          </button>
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-4 dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
            <ShieldCheck className="h-4 w-4 text-slate-400" />
            Safety stop
          </div>
          <div className="mt-2 text-lg font-semibold text-slate-900 dark:text-white">Ctrl+C anytime</div>
          <div className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            Stop immediately inside PowerShell
          </div>
        </div>
      </div>

      {/* GitHub Pages / Custom Relay Endpoint */}
      <div className="mb-6 rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
        <div className="flex flex-col gap-1">
          <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">
            Relay server endpoint (optional for GitHub Pages)
          </h2>
          <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
            GitHub Pages serves only static files, so there is no built-in WebSocket server there. Leave blank when running <code className="text-[11px]">npm start</code> locally or hosting the Node server. If you host this UI on GitHub Pages, paste your deployed <code className="text-[11px]">wss://</code> relay URL below so both your phone QR code and Windows bridge connect to it.
          </p>
        </div>

        <form onSubmit={handleSaveRelay} className="mt-4 flex flex-col gap-2 sm:flex-row">
          <input
            type="text"
            value={relayDraft}
            onChange={(e) => setRelayDraft(e.target.value)}
            placeholder="https://your-keyglide-relay.example.com"
            className="h-10 min-w-0 flex-1 rounded-lg border border-slate-200 bg-slate-50 px-3 font-mono text-xs text-slate-900 placeholder:text-slate-400 focus:border-teal-600 focus:bg-white focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100 dark:focus:bg-slate-900"
          />
          <div className="flex items-center gap-2">
            <button
              type="submit"
              className="inline-flex h-10 shrink-0 items-center gap-1.5 rounded-lg bg-slate-900 px-4 text-xs font-medium text-white transition-colors hover:bg-slate-800 whitespace-nowrap dark:bg-slate-100 dark:text-slate-900 dark:hover:bg-white"
            >
              {savedRelay && <Check className="h-3.5 w-3.5 text-teal-400 dark:text-teal-700" />}
              {savedRelay ? 'Saved' : 'Save URL'}
            </button>
            {relayUrl && (
              <button
                type="button"
                onClick={() => {
                  setRelayDraft('');
                  onChangeRelayUrl('');
                }}
                className="inline-flex h-10 shrink-0 items-center rounded-lg border border-slate-200 px-3 text-xs font-medium text-slate-600 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-300 dark:hover:bg-slate-800"
              >
                Reset
              </button>
            )}
          </div>
        </form>
        <div className="mt-2 text-[11px] text-slate-500 dark:text-slate-400">
          Current bridge target: <code className="font-mono text-slate-700 dark:text-slate-300">{effectiveWsUrl}/ws</code>
        </div>
      </div>

      {/* 3-Step Setup */}
      <div className="divide-y divide-slate-100 overflow-hidden rounded-2xl border border-slate-200 bg-white dark:divide-slate-800 dark:border-slate-800 dark:bg-slate-900">
        <div className="flex flex-col gap-4 p-6 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">
              01. Download the local bridge script
            </h2>
            <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
              Generated right in your browser for session <span className="font-mono text-slate-900 dark:text-slate-100">{code}</span>. Uses only built-in Windows .NET and <code className="text-xs">user32.dll</code> APIs — no Python or Node needed on the target laptop.
            </p>
          </div>
          <button
            type="button"
            onClick={handleDownloadBridge}
            className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-lg bg-teal-700 px-4 text-sm font-medium text-white transition-colors hover:bg-teal-800 whitespace-nowrap dark:bg-teal-600 dark:hover:bg-teal-500"
          >
            <Download className="h-4 w-4" />
            Download .ps1
          </button>
        </div>

        <div className="p-6">
          <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">
            02. Run it in PowerShell
          </h2>
          <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
            Open PowerShell in the folder where the file was downloaded (typically <code className="text-xs">Downloads</code>) and paste:
          </p>

          <label className="mt-3 flex cursor-pointer items-center gap-2.5 text-xs font-medium text-slate-700 dark:text-slate-300">
            <input
              type="checkbox"
              checked={allowRemoteScripts}
              onChange={(e) => setAllowRemoteScripts(e.target.checked)}
              className="h-4 w-4 rounded accent-teal-700"
            />
            Allow launching PowerShell &amp; Excel scripts remotely from Scripts tab or Phone Remote
          </label>

          <div className="mt-3 flex flex-col gap-2 rounded-xl border border-slate-800 bg-[#0B1220] p-3 sm:flex-row sm:items-center sm:justify-between">
            <code className="overflow-x-auto font-mono text-xs text-teal-300">
              {runCommand}
            </code>
            <button
              type="button"
              onClick={handleCopyCommand}
              className="inline-flex h-8 shrink-0 items-center justify-center gap-1.5 rounded-lg border border-slate-700 bg-slate-800 px-3 text-xs font-medium text-slate-100 transition-colors hover:bg-slate-700 whitespace-nowrap"
            >
              {copiedCmd ? <Check className="h-3.5 w-3.5 text-teal-400" /> : <Copy className="h-3.5 w-3.5" />}
              {copiedCmd ? 'Copied' : 'Copy'}
            </button>
          </div>
        </div>

        <div className="p-6">
          <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">
            03. Control Excel &amp; PowerShell from your phone
          </h2>
          <p className="mt-1 text-sm leading-relaxed text-slate-600 dark:text-slate-400">
            Once the script prints <span className="font-mono text-xs text-slate-900 dark:text-slate-100">Connected!</span>, every drag, click, drag-lock selection, modifier shortcut, simulator toggle, and remote script launch from your phone runs live on your Windows laptop.
          </p>
        </div>
      </div>

      {/* Honest Bluetooth HID & Native Android APK */}
      <div className="mt-6 rounded-2xl border border-teal-200 bg-teal-50/70 p-5 text-xs leading-relaxed text-slate-700 dark:border-teal-900/70 dark:bg-teal-950/30 dark:text-slate-300">
        <div className="font-display text-sm font-semibold text-slate-900 dark:text-white">
          Want direct Bluetooth mouse &amp; keyboard access (no laptop bridge)?
        </div>
        <p className="mt-1.5">
          Standard web apps and PWAs cannot access Android&apos;s Bluetooth HID profile, so this repository also includes a full native Android Kotlin project at <code className="rounded bg-white/80 px-1.5 py-0.5 font-mono text-[11px] text-slate-900 dark:bg-slate-900 dark:text-teal-300">android-hid-app/</code> built on <code className="font-mono text-[11px]">BluetoothHidDevice</code> (Android 9+).
        </p>
        <p className="mt-1.5">
          Push to GitHub and run the <strong>Build KeyGlide Bluetooth HID APK</strong> workflow in the <strong>Actions</strong> tab to download your ready-to-install <code className="font-mono text-[11px]">app-debug.apk</code> — it pairs straight to your laptop over Bluetooth with character-by-character typing, typo fixes, live Excel edits, new rows, and PowerShell runners.
        </p>
      </div>
    </div>
  );
}
