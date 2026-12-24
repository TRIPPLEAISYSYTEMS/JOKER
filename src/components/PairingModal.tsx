import { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { Check, Copy, RefreshCw, Smartphone, X } from 'lucide-react';
import { buildRemoteShareUrl } from '../scripts/bridge';
import { RoomPresence } from '../types';
import { PWAInstallButton } from './PWAInstallButton';

interface PairingModalProps {
  open: boolean;
  code: string;
  relayUrl?: string;
  staticOffline?: boolean;
  presence: RoomPresence;
  onClose: () => void;
  onRegenerateCode: () => void;
  onOpenRemote: () => void;
}

export function PairingModal({
  open,
  code,
  relayUrl = '',
  staticOffline = false,
  presence,
  onClose,
  onRegenerateCode,
  onOpenRemote,
}: PairingModalProps) {
  const [qrUrl, setQrUrl] = useState<string>('');
  const [remoteUrl, setRemoteUrl] = useState<string>('');
  const [loading, setLoading] = useState(false);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (!open || !code) return;
    let active = true;
    const shareUrl = buildRemoteShareUrl(code, relayUrl);
    setRemoteUrl(shareUrl);
    setLoading(true);
    QRCode.toDataURL(shareUrl, {
      width: 320,
      margin: 2,
      color: {
        dark: '#0F172A',
        light: '#FFFFFF',
      },
    })
      .then((dataUrl) => {
        if (active) setQrUrl(dataUrl);
      })
      .catch(() => {
        if (active) setQrUrl('');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [open, code, relayUrl]);

  if (!open) return null;

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(remoteUrl || buildRemoteShareUrl(code, relayUrl));
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      // Fallback ignored
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/55 p-4 backdrop-blur-xs"
      role="dialog"
      aria-modal="true"
      aria-labelledby="pair-modal-title"
      onClick={onClose}
    >
      <div
        className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-xl dark:border-slate-800 dark:bg-slate-900"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-4 border-b border-slate-100 pb-4 dark:border-slate-800">
          <div>
            <h2 id="pair-modal-title" className="text-xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
              Pair your phone
            </h2>
            <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
              Scan the QR code to open the standalone trackpad and keyboard remote for this session.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close pairing dialog"
            className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg text-slate-500 transition-colors hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-slate-100"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="mt-6 grid grid-cols-1 gap-6 sm:grid-cols-[200px_1fr] sm:items-center">
          <div className="mx-auto flex h-[200px] w-[200px] items-center justify-center rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-700">
            {loading ? (
              <div className="h-40 w-40 animate-pulse rounded-lg bg-slate-200 dark:bg-slate-700" />
            ) : qrUrl ? (
              <img
                src={qrUrl}
                alt={`QR code to pair phone with room ${code}`}
                className="h-full w-full rounded-md object-contain"
              />
            ) : (
              <Smartphone className="h-12 w-12 text-slate-400" />
            )}
          </div>

          <div className="flex flex-col gap-4">
            <div>
              <div className="text-xs font-medium text-slate-500 dark:text-slate-400">Session code</div>
              <div className="mt-1 flex items-center gap-3">
                <span className="font-mono text-3xl font-semibold tracking-[0.18em] text-slate-900 tabular-nums dark:text-white">
                  {code}
                </span>
                <button
                  type="button"
                  onClick={onRegenerateCode}
                  title="Generate new pairing code"
                  className="flex h-9 w-9 items-center justify-center rounded-lg border border-slate-200 text-slate-600 transition-colors hover:bg-slate-50 hover:text-slate-900 dark:border-slate-700 dark:text-slate-300 dark:hover:bg-slate-800 dark:hover:text-white"
                >
                  <RefreshCw className="h-4 w-4" />
                </button>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-slate-600 dark:text-slate-400">
              <span>{presence.phones} {presence.phones === 1 ? 'phone' : 'phones'} connected</span>
              <span aria-hidden="true">·</span>
              <span>{presence.bridges} Windows {presence.bridges === 1 ? 'bridge' : 'bridges'}</span>
              <span aria-hidden="true">·</span>
              <span>{presence.laptops} {presence.laptops === 1 ? 'browser' : 'browsers'}</span>
            </div>

            <div className="flex flex-wrap items-center gap-2 pt-1">
              <button
                type="button"
                onClick={handleCopy}
                className="inline-flex h-10 items-center gap-2 rounded-lg border border-slate-200 bg-white px-4 text-sm font-medium text-slate-800 transition-colors hover:bg-slate-50 whitespace-nowrap shrink-0 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
              >
                {copied ? <Check className="h-4 w-4 text-teal-600 dark:text-teal-400" /> : <Copy className="h-4 w-4" />}
                {copied ? 'Link copied' : 'Copy remote link'}
              </button>
              <button
                type="button"
                onClick={() => {
                  onClose();
                  onOpenRemote();
                }}
                className="inline-flex h-10 items-center gap-2 rounded-lg bg-teal-700 px-4 text-sm font-medium text-white transition-colors hover:bg-teal-800 whitespace-nowrap shrink-0 dark:bg-teal-600 dark:hover:bg-teal-500"
              >
                Open phone view
              </button>
            </div>
          </div>
        </div>

        <div className="mt-6 flex flex-col gap-3 border-t border-slate-100 pt-4 sm:flex-row sm:items-center sm:justify-between dark:border-slate-800">
          <p className="text-xs leading-relaxed text-slate-500 dark:text-slate-400">
            {staticOffline
              ? 'Static hosting mode active: add a WSS relay URL in Bridge Setup to sync your phone and Windows laptop live.'
              : 'Mobile browsers cannot act as Bluetooth HID keyboards natively. Pairing connects over secure WebSocket to the local Windows bridge.'}
          </p>
          <PWAInstallButton variant="compact" label="Install app" />
        </div>
      </div>
    </div>
  );
}
