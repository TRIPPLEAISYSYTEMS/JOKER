import { useEffect, useRef, useState } from 'react';
import {
  ArrowDown,
  ArrowLeft,
  ArrowRight,
  ArrowUp,
  CornerDownLeft,
  Delete,
  Keyboard,
  Lock,
  Moon,
  MousePointer2,
  Play,
  Send,
  Square,
  Sun,
  Unlock,
} from 'lucide-react';
import { BUILT_IN_SCRIPTS, loadSavedCustomScripts, resolveScriptVariables } from '../scripts/library';
import { RoomPresence, ScriptTemplate, ThemeMode } from '../types';
import { PWAInstallButton } from './PWAInstallButton';

type ModifierKey = 'Ctrl' | 'Alt' | 'Shift' | 'Win';

interface PhoneRemoteProps {
  code: string;
  connected: boolean;
  staticOffline?: boolean;
  simRunning: boolean;
  presence: RoomPresence;
  theme: ThemeMode;
  standalone?: boolean;
  onToggleTheme: () => void;
  onChangeCode: (nextCode: string) => void;
  onSend: (payload: Record<string, unknown>) => boolean;
  onExitStandalone?: () => void;
}

const MODIFIERS: ModifierKey[] = ['Ctrl', 'Alt', 'Shift', 'Win'];

const SHORTCUTS: Array<{ label: string; key: string; modifiers?: string[] }> = [
  { label: 'Ctrl+C', key: 'c', modifiers: ['Ctrl'] },
  { label: 'Ctrl+V', key: 'v', modifiers: ['Ctrl'] },
  { label: 'Ctrl+S', key: 's', modifiers: ['Ctrl'] },
  { label: 'Ctrl+Z', key: 'z', modifiers: ['Ctrl'] },
  { label: 'Alt+Tab', key: 'Tab', modifiers: ['Alt'] },
  { label: 'Filter', key: 'l', modifiers: ['Ctrl', 'Shift'] },
  { label: 'F2 Edit', key: 'F2' },
  { label: 'F5 Run', key: 'F5' },
  { label: 'F9 Calc', key: 'F9' },
  { label: 'Esc', key: 'Escape' },
  { label: 'Tab', key: 'Tab' },
  { label: 'PgUp', key: 'PageUp' },
  { label: 'PgDn', key: 'PageDown' },
];

const QUICK_SCRIPTS = BUILT_IN_SCRIPTS.filter(
  (s) => s.language === 'powershell' || s.language === 'bat'
).slice(0, 6);

export function PhoneRemote({
  code,
  connected,
  staticOffline = false,
  simRunning,
  presence,
  theme,
  standalone = false,
  onToggleTheme,
  onChangeCode,
  onSend,
  onExitStandalone,
}: PhoneRemoteProps) {
  const [sensitivity, setSensitivity] = useState(1.6);
  const [textDraft, setTextDraft] = useState('');
  const [liveTyping, setLiveTyping] = useState(true);
  const [dragLocked, setDragLocked] = useState(false);
  const [quickScripts, setQuickScripts] = useState<ScriptTemplate[]>(() => [
    ...loadSavedCustomScripts().filter((s) => s.language === 'powershell' || s.language === 'bat'),
    ...QUICK_SCRIPTS,
  ]);
  const [wakeLockOn, setWakeLockOn] = useState(false);
  const [activeMods, setActiveMods] = useState<ModifierKey[]>([]);
  const [lastFeedback, setLastFeedback] = useState('Touch pad to move cursor');
  const [codeInput, setCodeInput] = useState(code);
  const [editingCode, setEditingCode] = useState(false);

  const wakeLockRef = useRef<{ release: () => Promise<void> } | null>(null);
  const activePointers = useRef<Map<number, { x: number; y: number }>>(new Map());
  const gestureStartRef = useRef<{ time: number; moved: number; maxPointers: number }>({
    time: 0,
    moved: 0,
    maxPointers: 0,
  });
  const scrollPointerRef = useRef<{ id: number; lastY: number } | null>(null);
  const pendingDeltaRef = useRef<{ dx: number; dy: number }>({ dx: 0, dy: 0 });
  const throttleTimerRef = useRef<number | null>(null);
  const sendTextTimerRef = useRef<number | null>(null);
  const prevDraftRef = useRef('');
  const dragLockedRef = useRef(dragLocked);
  const onSendRef = useRef(onSend);

  useEffect(() => {
    dragLockedRef.current = dragLocked;
  }, [dragLocked]);

  useEffect(() => {
    onSendRef.current = onSend;
  }, [onSend]);

  useEffect(() => {
    return () => {
      if (throttleTimerRef.current !== null) {
        window.clearTimeout(throttleTimerRef.current);
        throttleTimerRef.current = null;
      }
      if (sendTextTimerRef.current !== null) {
        window.clearTimeout(sendTextTimerRef.current);
        sendTextTimerRef.current = null;
      }
      if (wakeLockRef.current) {
        wakeLockRef.current.release().catch(() => {});
        wakeLockRef.current = null;
      }
      if (dragLockedRef.current) {
        onSendRef.current({ type: 'mouse:click', button: 'left', state: 'up' });
      }
    };
  }, []);

  const vibrate = (ms = 10) => {
    try {
      navigator.vibrate?.(ms);
    } catch {
      // Not supported
    }
  };

  const toggleWakeLock = async () => {
    const nav = navigator as Navigator & {
      wakeLock?: { request: (type: 'screen') => Promise<{ release: () => Promise<void>; addEventListener: (e: string, cb: () => void) => void }> };
    };
    if (!nav.wakeLock) {
      setLastFeedback('Wake lock unavailable on this browser');
      return;
    }
    if (wakeLockOn && wakeLockRef.current) {
      await wakeLockRef.current.release().catch(() => {});
      wakeLockRef.current = null;
      setWakeLockOn(false);
      setLastFeedback('Screen sleep restored');
      return;
    }
    try {
      const lock = await nav.wakeLock.request('screen');
      wakeLockRef.current = lock;
      setWakeLockOn(true);
      setLastFeedback('Screen kept awake');
      lock.addEventListener('release', () => {
        setWakeLockOn(false);
        wakeLockRef.current = null;
      });
    } catch {
      setLastFeedback('Wake lock declined');
    }
  };

  const toggleDragLock = () => {
    const next = !dragLocked;
    setDragLocked(next);
    onSend({ type: 'mouse:click', button: 'left', state: next ? 'down' : 'up' });
    setLastFeedback(next ? 'Drag locked (left button held)' : 'Drag released');
    vibrate(14);
  };

  const toggleModifier = (mod: ModifierKey) => {
    setActiveMods((prev) =>
      prev.includes(mod) ? prev.filter((m) => m !== mod) : [...prev, mod]
    );
    vibrate(8);
  };

  const flushDelta = () => {
    const { dx, dy } = pendingDeltaRef.current;
    pendingDeltaRef.current = { dx: 0, dy: 0 };
    throttleTimerRef.current = null;
    if (Math.abs(dx) < 0.2 && Math.abs(dy) < 0.2) return;
    onSend({ type: 'mouse:move', dx, dy });
  };

  const queueMove = (dx: number, dy: number) => {
    pendingDeltaRef.current.dx += dx;
    pendingDeltaRef.current.dy += dy;
    if (throttleTimerRef.current === null) {
      throttleTimerRef.current = window.setTimeout(flushDelta, 16);
    }
  };

  const handlePadPointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    activePointers.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
    const count = activePointers.current.size;
    if (count === 1) {
      gestureStartRef.current = { time: performance.now(), moved: 0, maxPointers: 1 };
    } else if (count > gestureStartRef.current.maxPointers) {
      gestureStartRef.current.maxPointers = count;
    }
  };

  const handlePadPointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const prev = activePointers.current.get(e.pointerId);
    if (!prev) return;
    const dx = e.clientX - prev.x;
    const dy = e.clientY - prev.y;
    activePointers.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
    gestureStartRef.current.moved += Math.hypot(dx, dy);

    if (activePointers.current.size >= 2) {
      onSend({ type: 'mouse:scroll', dx: 0, dy: dy * 1.4 });
      setLastFeedback('Scrolling');
    } else {
      queueMove(dx * sensitivity, dy * sensitivity);
    }
  };

  const handlePadPointerUp = (e: React.PointerEvent<HTMLDivElement>) => {
    activePointers.current.delete(e.pointerId);
    if (activePointers.current.size > 0) return;

    const elapsed = performance.now() - gestureStartRef.current.time;
    const { moved, maxPointers } = gestureStartRef.current;

    if (elapsed < 260 && moved < 12 && !dragLocked) {
      if (maxPointers >= 2) {
        onSend({ type: 'mouse:click', button: 'right' });
        setLastFeedback('Right click');
        vibrate(18);
      } else {
        onSend({ type: 'mouse:click', button: 'left' });
        setLastFeedback('Left click');
        vibrate(10);
      }
    }
  };

  const handleScrollStripDown = (e: React.PointerEvent<HTMLDivElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    scrollPointerRef.current = { id: e.pointerId, lastY: e.clientY };
  };

  const handleScrollStripMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!scrollPointerRef.current || scrollPointerRef.current.id !== e.pointerId) return;
    const dy = e.clientY - scrollPointerRef.current.lastY;
    scrollPointerRef.current.lastY = e.clientY;
    if (Math.abs(dy) >= 1) {
      onSend({ type: 'mouse:scroll', dx: 0, dy: dy * 1.8 });
      setLastFeedback(dy > 0 ? 'Scroll down' : 'Scroll up');
    }
  };

  const handleScrollStripUp = (e: React.PointerEvent<HTMLDivElement>) => {
    if (scrollPointerRef.current?.id === e.pointerId) {
      scrollPointerRef.current = null;
    }
  };

  const sendClick = (button: 'left' | 'right' | 'middle', isDouble = false) => {
    if (dragLocked && button === 'left') {
      toggleDragLock();
      return;
    }
    onSend({ type: 'mouse:click', button, double: isDouble });
    setLastFeedback(
      isDouble ? 'Double click' : button === 'right' ? 'Right click' : button === 'middle' ? 'Middle click' : 'Left click'
    );
    vibrate(button === 'right' ? 18 : 12);
  };

  const sendKey = (key: string, explicitMods?: string[], label?: string) => {
    const mergedMods = explicitMods ?? activeMods;
    onSend({
      type: 'key:press',
      key,
      modifiers: mergedMods.length > 0 ? mergedMods : undefined,
    });
    const comboText =
      label || (mergedMods.length > 0 ? `${mergedMods.join('+')}+${key}` : key);
    setLastFeedback(`Key: ${comboText}`);
    if (!explicitMods && activeMods.length > 0) {
      setActiveMods([]);
    }
    vibrate(10);
  };

  const handleDraftChange = (val: string) => {
    const prev = prevDraftRef.current;
    setTextDraft(val);
    prevDraftRef.current = val;

    if (!liveTyping) return;
    if (val.length > prev.length && val.startsWith(prev)) {
      const added = val.slice(prev.length);
      if (added.length === 1 && activeMods.length > 0) {
        sendKey(added);
      } else {
        onSend({ type: 'key:text', text: added });
        setLastFeedback(`Live: ${added}`);
      }
    } else if (val.length < prev.length) {
      const count = prev.length - val.length;
      for (let i = 0; i < count; i++) {
        onSend({ type: 'key:press', key: 'Backspace' });
      }
      setLastFeedback('Backspace');
    }
  };

  const handleSendText = (e: React.FormEvent) => {
    e.preventDefault();
    if (!textDraft) return;
    if (!liveTyping) {
      if (sendTextTimerRef.current !== null) {
        window.clearTimeout(sendTextTimerRef.current);
        sendTextTimerRef.current = null;
      }
      const payload = textDraft;
      setLastFeedback(`Typing ${payload.length} chars one-by-one...`);
      let idx = 0;
      const sendNextChar = () => {
        if (idx >= payload.length) {
          sendTextTimerRef.current = null;
          setLastFeedback(`Typed ${payload.length} chars`);
          return;
        }
        const ch = payload[idx++];
        onSendRef.current({ type: 'key:text', text: ch });
        const delay = ch === ' ' ? 140 + Math.random() * 120 : 65 + Math.random() * 95;
        sendTextTimerRef.current = window.setTimeout(sendNextChar, delay);
      };
      sendNextChar();
    }
    setTextDraft('');
    prevDraftRef.current = '';
    vibrate(12);
  };

  const handleQuickScript = (script: ScriptTemplate) => {
    const defaults: Record<string, string> = {};
    for (const v of script.variables || []) {
      defaults[v.key] = v.defaultValue;
    }
    const resolved = script.variables
      ? resolveScriptVariables(script.code, defaults)
      : script.code;
    onSend({
      type: 'script:run',
      title: script.title,
      language: script.language,
      code: resolved,
    });
    setLastFeedback(`Sent: ${script.title.split(' ').slice(0, 3).join(' ')}`);
    vibrate(14);
  };

  useEffect(() => {
    setQuickScripts([
      ...loadSavedCustomScripts().filter((s) => s.language === 'powershell' || s.language === 'bat'),
      ...QUICK_SCRIPTS,
    ]);
  }, []);

  const handleToggleSimulator = () => {
    onSend({ type: 'sim:control', action: 'toggle' });
    setLastFeedback(simRunning ? 'Stopped laptop simulator' : 'Started laptop simulator');
    vibrate(14);
  };

  const handleApplyCode = (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = codeInput.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 10);
    if (cleaned.length >= 4) {
      onChangeCode(cleaned);
      setEditingCode(false);
    }
  };

  const containerClass = standalone
    ? 'mx-auto flex min-h-dvh w-full max-w-6xl flex-col px-4 py-3 pb-safe pt-safe'
    : 'mx-auto w-full max-w-[1280px] px-4 py-8 sm:px-6 lg:px-8';

  return (
    <div className={containerClass}>
      {/* Header / Pairing Strip */}
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          {standalone ? (
            <div className="flex items-center gap-2.5">
              <img
                src="./pwa-192x192.png"
                alt="Joker"
                className="h-6 w-6 rounded-md bg-[#070D17] object-contain p-0.5"
              />
              <h1 className="text-lg font-semibold tracking-tight text-slate-900 dark:text-white">
                Joker
              </h1>
              <span className="text-xs text-slate-500 dark:text-slate-400">
                {connected ? 'Connected' : staticOffline ? 'No relay URL' : 'Reconnecting'}
              </span>
            </div>
          ) : (
            <>
              <h1 className="text-2xl font-semibold tracking-tight text-slate-900 sm:text-3xl dark:text-slate-100">
                Phone mouse &amp; keyboard
              </h1>
              <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
                Drag to move, lock left-click for Excel selections, combine modifiers, or launch scripts right from your phone.
              </p>
            </>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-3">
          {editingCode ? (
            <form onSubmit={handleApplyCode} className="flex items-center gap-2">
              <input
                type="text"
                value={codeInput}
                onChange={(e) => setCodeInput(e.target.value.toUpperCase())}
                maxLength={10}
                placeholder="ROOM"
                className="h-9 w-28 rounded-lg border border-slate-300 bg-white px-2.5 font-mono text-sm uppercase tracking-wider text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-900 dark:text-white"
              />
              <button
                type="submit"
                className="h-9 rounded-lg bg-teal-700 px-3 text-xs font-medium text-white hover:bg-teal-800 dark:bg-teal-600 dark:hover:bg-teal-500"
              >
                Join
              </button>
              <button
                type="button"
                onClick={() => {
                  setCodeInput(code);
                  setEditingCode(false);
                }}
                className="h-9 rounded-lg px-2 text-xs text-slate-500 hover:text-slate-800 dark:text-slate-400 dark:hover:text-slate-100"
              >
                Cancel
              </button>
            </form>
          ) : (
            <div className="flex items-center gap-2 text-xs text-slate-600 dark:text-slate-400">
              <span>
                Code <strong className="font-mono text-slate-900 dark:text-white">{code}</strong>
              </span>
              <span aria-hidden="true">·</span>
              <span>
                {presence.laptops} browser / {presence.bridges} Windows bridge
              </span>
              <button
                type="button"
                onClick={() => {
                  setCodeInput(code);
                  setEditingCode(true);
                }}
                className="ml-1 font-medium text-teal-700 underline-offset-4 hover:underline dark:text-teal-400"
              >
                Switch
              </button>
            </div>
          )}

          {standalone && (
            <button
              type="button"
              onClick={onToggleTheme}
              aria-label="Toggle theme"
              className="flex h-9 w-9 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
            >
              {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
            </button>
          )}

          {standalone && <PWAInstallButton variant="compact" label="Install" />}

          {standalone && onExitStandalone && (
            <button
              type="button"
              onClick={onExitStandalone}
              className="h-9 rounded-lg border border-slate-200 bg-white px-3 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
            >
              Laptop view
            </button>
          )}
        </div>
      </div>

      {/* Main Layout */}
      <div className="grid flex-1 grid-cols-1 gap-5 lg:grid-cols-[minmax(0,1fr)_390px]">
        {/* Trackpad Section */}
        <div className="flex flex-col gap-3">
          {/* Quick Utility Row: Drag Lock, Wake Lock, Simulator Toggle */}
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={toggleDragLock}
              className={`inline-flex h-10 items-center gap-1.5 rounded-lg border px-3 text-xs font-medium transition-colors whitespace-nowrap ${
                dragLocked
                  ? 'border-teal-600 bg-teal-700 text-white dark:border-teal-500 dark:bg-teal-600'
                  : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800'
              }`}
            >
              {dragLocked ? <Lock className="h-3.5 w-3.5" /> : <Unlock className="h-3.5 w-3.5" />}
              {dragLocked ? 'Drag locked' : 'Drag lock'}
            </button>

            <button
              type="button"
              onClick={toggleWakeLock}
              className={`inline-flex h-10 items-center gap-1.5 rounded-lg border px-3 text-xs font-medium transition-colors whitespace-nowrap ${
                wakeLockOn
                  ? 'border-teal-600 bg-teal-50 text-teal-800 dark:border-teal-500/60 dark:bg-teal-950/60 dark:text-teal-300'
                  : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800'
              }`}
            >
              {wakeLockOn ? 'Screen awake' : 'Keep screen on'}
            </button>

            <button
              type="button"
              onClick={handleToggleSimulator}
              className={`inline-flex h-10 items-center gap-1.5 rounded-lg px-3.5 text-xs font-medium transition-colors whitespace-nowrap ${
                simRunning
                  ? 'bg-slate-900 text-white hover:bg-slate-800 dark:bg-slate-100 dark:text-slate-900'
                  : 'border border-slate-200 bg-white text-slate-800 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800'
              }`}
            >
              {simRunning ? <Square className="h-3 w-3 fill-current" /> : <Play className="h-3 w-3 fill-current" />}
              {simRunning ? 'Pause simulator' : 'Run simulator'}
            </button>
          </div>

          <div className="flex flex-1 gap-2">
            {/* Multi-Touch Trackpad */}
            <div
              role="application"
              aria-label="Touch trackpad surface"
              onPointerDown={handlePadPointerDown}
              onPointerMove={handlePadPointerMove}
              onPointerUp={handlePadPointerUp}
              onPointerCancel={handlePadPointerUp}
              className={`relative flex min-h-[290px] flex-1 cursor-crosshair touch-none select-none flex-col items-center justify-center overflow-hidden rounded-2xl border bg-[#0B1220] text-slate-400 sm:min-h-[380px] ${
                dragLocked
                  ? 'border-teal-500 ring-2 ring-teal-500/30'
                  : 'border-slate-800 active:border-teal-500/70'
              }`}
            >
              <div
                className="pointer-events-none absolute inset-0 opacity-20"
                style={{
                  backgroundImage:
                    'radial-gradient(rgba(148,163,184,0.45) 1px, transparent 1px)',
                  backgroundSize: '26px 26px',
                }}
              />
              <MousePointer2 className="pointer-events-none h-7 w-7 text-slate-600" />
              <div className="pointer-events-none mt-2 text-xs font-medium text-slate-300">
                {lastFeedback}
              </div>
              <div className="pointer-events-none mt-1 text-[11px] text-slate-500">
                Tap left click · 2-finger tap right click · 2-finger drag scroll
              </div>
            </div>

            {/* Dedicated Scroll Strip */}
            <div
              role="slider"
              aria-label="Vertical scroll strip"
              aria-valuenow={0}
              onPointerDown={handleScrollStripDown}
              onPointerMove={handleScrollStripMove}
              onPointerUp={handleScrollStripUp}
              onPointerCancel={handleScrollStripUp}
              className="flex w-12 shrink-0 touch-none select-none flex-col items-center justify-between rounded-2xl border border-slate-800 bg-[#111927] py-4 text-[10px] font-medium text-slate-400 active:border-teal-500/70"
            >
              <ArrowUp className="h-3.5 w-3.5" />
              <span className="rotate-90 whitespace-nowrap tracking-wider">SCROLL</span>
              <ArrowDown className="h-3.5 w-3.5" />
            </div>
          </div>

          {/* Tactile Mouse Buttons */}
          <div className="grid grid-cols-3 gap-2">
            <button
              type="button"
              onClick={() => sendClick('left', false)}
              className="h-12 rounded-xl border border-slate-200 bg-white text-sm font-medium text-slate-900 transition-colors active:scale-[0.98] active:bg-slate-100 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100 dark:hover:bg-slate-800"
            >
              {dragLocked ? 'Release' : 'Left click'}
            </button>
            <button
              type="button"
              onClick={() => sendClick('left', true)}
              className="h-12 rounded-xl border border-slate-200 bg-white text-sm font-medium text-slate-900 transition-colors active:scale-[0.98] active:bg-slate-100 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100 dark:hover:bg-slate-800"
            >
              Double
            </button>
            <button
              type="button"
              onClick={() => sendClick('right', false)}
              className="h-12 rounded-xl border border-slate-200 bg-white text-sm font-medium text-slate-900 transition-colors active:scale-[0.98] active:bg-slate-100 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100 dark:hover:bg-slate-800"
            >
              Right click
            </button>
          </div>

          {/* Pointer Speed Control */}
          <div className="flex items-center justify-between gap-4 rounded-xl border border-slate-200 bg-white px-4 py-2.5 text-xs dark:border-slate-800 dark:bg-slate-900">
            <span className="font-medium text-slate-700 whitespace-nowrap dark:text-slate-300">Trackpad speed</span>
            <input
              type="range"
              min={0.7}
              max={3.2}
              step={0.1}
              value={sensitivity}
              onChange={(e) => setSensitivity(Number(e.target.value))}
              className="w-full max-w-[200px] accent-teal-700"
            />
            <span className="w-9 text-right font-mono text-slate-600 tabular-nums dark:text-slate-400">
              {sensitivity.toFixed(1)}x
            </span>
          </div>
        </div>

        {/* Keyboard, Modifiers & Quick Scripts Panel */}
        <div className="flex flex-col gap-4 rounded-2xl border border-slate-200 bg-white p-4 dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-sm font-semibold text-slate-900 dark:text-slate-100">
              <Keyboard className="h-4 w-4 text-slate-500 dark:text-slate-400" />
              Keyboard &amp; hotkeys
            </div>
            <label className="flex cursor-pointer items-center gap-1.5 text-[11px] font-medium text-slate-600 dark:text-slate-400">
              <input
                type="checkbox"
                checked={liveTyping}
                onChange={(e) => setLiveTyping(e.target.checked)}
                className="h-3.5 w-3.5 rounded accent-teal-700"
              />
              Live type
            </label>
          </div>

          <form onSubmit={handleSendText} className="flex gap-2">
            <input
              type="text"
              value={textDraft}
              onChange={(e) => handleDraftChange(e.target.value)}
              placeholder={liveTyping ? 'Typing sends immediately...' : 'Type text or PowerShell command...'}
              className="h-11 min-w-0 flex-1 rounded-xl border border-slate-200 bg-slate-50 px-3 text-sm text-slate-900 placeholder:text-slate-400 focus:border-teal-600 focus:bg-white focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100 dark:focus:bg-slate-900"
            />
            <button
              type="submit"
              aria-label="Send text"
              className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-teal-700 text-white transition-colors hover:bg-teal-800 active:scale-[0.97] dark:bg-teal-600 dark:hover:bg-teal-500"
            >
              <Send className="h-4 w-4" />
            </button>
          </form>

          {/* Sticky Modifier Row */}
          <div className="grid grid-cols-4 gap-1.5">
            {MODIFIERS.map((mod) => {
              const active = activeMods.includes(mod);
              return (
                <button
                  key={mod}
                  type="button"
                  onClick={() => toggleModifier(mod)}
                  className={`h-10 rounded-lg border font-mono text-xs font-medium transition-colors ${
                    active
                      ? 'border-teal-600 bg-teal-700 text-white dark:border-teal-500 dark:bg-teal-600'
                      : 'border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700'
                  }`}
                >
                  {mod}
                </button>
              );
            })}
          </div>

          <div className="grid grid-cols-3 gap-2">
            <button
              type="button"
              onClick={() => sendKey('Backspace', undefined, 'Backspace')}
              className="inline-flex h-11 items-center justify-center gap-1.5 rounded-lg border border-slate-200 bg-white text-xs font-medium text-slate-800 hover:bg-slate-50 active:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
            >
              <Delete className="h-4 w-4" />
              Bksp
            </button>
            <button
              type="button"
              onClick={() => sendKey('Space', undefined, 'Space')}
              className="h-11 rounded-lg border border-slate-200 bg-white text-xs font-medium text-slate-800 hover:bg-slate-50 active:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
            >
              Space
            </button>
            <button
              type="button"
              onClick={() => sendKey('Enter', undefined, 'Enter')}
              className="inline-flex h-11 items-center justify-center gap-1.5 rounded-lg bg-slate-900 text-xs font-medium text-white hover:bg-slate-800 active:scale-[0.98] dark:bg-slate-100 dark:text-slate-900 dark:hover:bg-white"
            >
              <CornerDownLeft className="h-4 w-4" />
              Enter
            </button>
          </div>

          {/* Arrow Pad */}
          <div className="border-t border-slate-100 pt-3 dark:border-slate-800">
            <div className="mb-2 text-xs font-medium text-slate-500 dark:text-slate-400">Navigation</div>
            <div className="mx-auto grid max-w-[200px] grid-cols-3 gap-1.5">
              <div />
              <button
                type="button"
                aria-label="Arrow Up"
                onClick={() => sendKey('ArrowUp')}
                className="flex h-11 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-800 hover:bg-slate-50 active:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
              >
                <ArrowUp className="h-4 w-4" />
              </button>
              <div />
              <button
                type="button"
                aria-label="Arrow Left"
                onClick={() => sendKey('ArrowLeft')}
                className="flex h-11 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-800 hover:bg-slate-50 active:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
              >
                <ArrowLeft className="h-4 w-4" />
              </button>
              <button
                type="button"
                aria-label="Arrow Down"
                onClick={() => sendKey('ArrowDown')}
                className="flex h-11 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-800 hover:bg-slate-50 active:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
              >
                <ArrowDown className="h-4 w-4" />
              </button>
              <button
                type="button"
                aria-label="Arrow Right"
                onClick={() => sendKey('ArrowRight')}
                className="flex h-11 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-800 hover:bg-slate-50 active:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
              >
                <ArrowRight className="h-4 w-4" />
              </button>
            </div>
          </div>

          {/* Excel & PowerShell Hotkeys */}
          <div className="border-t border-slate-100 pt-3 dark:border-slate-800">
            <div className="mb-2 text-xs font-medium text-slate-500 dark:text-slate-400">
              Excel &amp; PowerShell shortcuts
            </div>
            <div className="grid grid-cols-3 gap-1.5">
              {SHORTCUTS.map((sc) => (
                <button
                  key={sc.label}
                  type="button"
                  onClick={() => sendKey(sc.key, sc.modifiers, sc.label)}
                  className="h-11 rounded-lg border border-slate-200 bg-slate-50/70 px-1.5 font-mono text-[11px] font-medium text-slate-800 transition-colors hover:bg-slate-100 active:scale-[0.98] dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
                >
                  {sc.label}
                </button>
              ))}
            </div>
          </div>

          {/* Quick Remote Script Launchers */}
          <div className="border-t border-slate-100 pt-3 dark:border-slate-800">
            <div className="mb-2 text-xs font-medium text-slate-500 dark:text-slate-400">
              Quick-launch PowerShell scripts
            </div>
            <div className="grid grid-cols-1 gap-1.5">
              {quickScripts.slice(0, 6).map((script) => (
                <button
                  key={script.id}
                  type="button"
                  onClick={() => handleQuickScript(script)}
                  className="flex h-10 items-center justify-between gap-2 rounded-lg border border-slate-200 bg-white px-3 text-left text-xs font-medium text-slate-800 transition-colors hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-800/80 dark:text-slate-100 dark:hover:bg-slate-700"
                >
                  <span className="truncate">{script.title}</span>
                  <Play className="h-3.5 w-3.5 shrink-0 text-teal-700 dark:text-teal-400" />
                </button>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
