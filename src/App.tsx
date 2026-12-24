import { useCallback, useEffect, useRef, useState } from 'react';
import { Moon, Sun } from 'lucide-react';
import { ActivitySimulator } from './components/ActivitySimulator';
import { BridgeSetup } from './components/BridgeSetup';
import { FileReplay } from './components/FileReplay';
import { OfflineIndicator } from './components/OfflineIndicator';
import { PairingModal } from './components/PairingModal';
import { PhoneRemote } from './components/PhoneRemote';
import { PWAInstallButton } from './components/PWAInstallButton';
import { ScriptStudio } from './components/ScriptStudio';
import { IncomingRelayEvent, useRelaySocket } from './hooks/useRelaySocket';
import { generateClientRoomCode, isLikelyStaticHost } from './scripts/bridge';
import { DEFAULT_SIM_CONFIG } from './scripts/library';
import { ActivityEvent, AppTab, SimulatorConfig, ThemeMode } from './types';

function readInitialParams(): { mode: 'desktop' | 'remote'; code: string; relay: string } {
  const params = new URLSearchParams(window.location.search);
  const rawMode = params.get('mode');
  const rawCode = (params.get('code') || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  const savedCode = (localStorage.getItem('keyglide_room_code') || '').toUpperCase();
  const rawRelay = (params.get('relay') || '').trim();
  const savedRelay = (localStorage.getItem('keyglide_relay_url') || '').trim();
  return {
    mode: rawMode === 'remote' ? 'remote' : 'desktop',
    code: rawCode.length >= 4 ? rawCode : savedCode.length >= 4 ? savedCode : '',
    relay: rawRelay || savedRelay,
  };
}

function readInitialTheme(): ThemeMode {
  try {
    const saved = localStorage.getItem('keyglide_theme');
    if (saved === 'dark' || saved === 'light') return saved;
  } catch {
    // ignore
  }
  return 'light';
}

function readInitialSimConfig(): SimulatorConfig {
  try {
    const raw = localStorage.getItem('keyglide_sim_config_v2');
    if (raw) {
      const parsed = JSON.parse(raw);
      return {
        ...DEFAULT_SIM_CONFIG,
        ...parsed,
        playlist:
          Array.isArray(parsed.playlist) && parsed.playlist.length > 0
            ? parsed.playlist
            : DEFAULT_SIM_CONFIG.playlist,
      };
    }
  } catch {
    // ignore
  }
  return DEFAULT_SIM_CONFIG;
}

export default function App() {
  const initial = readInitialParams();
  const [theme, setTheme] = useState<ThemeMode>(readInitialTheme);
  const [standaloneRemote, setStandaloneRemote] = useState(initial.mode === 'remote');
  const [activeTab, setActiveTab] = useState<AppTab>(
    initial.mode === 'remote' ? 'remote' : 'simulator'
  );
  const [roomCode, setRoomCode] = useState<string>(initial.code);
  const [relayUrl, setRelayUrl] = useState<string>(initial.relay);
  const [pairModalOpen, setPairModalOpen] = useState(false);

  useEffect(() => {
    try {
      if (relayUrl) {
        localStorage.setItem('keyglide_relay_url', relayUrl);
      } else {
        localStorage.removeItem('keyglide_relay_url');
      }
    } catch {
      // ignore
    }
  }, [relayUrl]);

  const [simConfig, setSimConfig] = useState<SimulatorConfig>(readInitialSimConfig);

  useEffect(() => {
    try {
      localStorage.setItem('keyglide_sim_config_v2', JSON.stringify(simConfig));
    } catch {
      // ignore
    }
  }, [simConfig]);
  const [localSimRunning, setLocalSimRunning] = useState(false);
  const [cursor, setCursor] = useState<{ x: number; y: number }>({ x: 0.5, y: 0.5 });
  const [trail, setTrail] = useState<Array<{ x: number; y: number }>>([{ x: 0.5, y: 0.5 }]);
  const [scrollOffset, setScrollOffset] = useState(0);
  const [activeKeyLabel, setActiveKeyLabel] = useState('');
  const [typedLine, setTypedLine] = useState('');
  const [events, setEvents] = useState<ActivityEvent[]>([]);
  const [remoteRipple, setRemoteRipple] = useState<{
    id: number;
    x: number;
    y: number;
    button: string;
  } | null>(null);

  const keyClearTimerRef = useRef<number | null>(null);
  const rippleIdRef = useRef(1);
  const eventIdRef = useRef(1);

  useEffect(() => {
    const root = document.documentElement;
    if (theme === 'dark') {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
    try {
      localStorage.setItem('keyglide_theme', theme);
    } catch {
      // ignore
    }
  }, [theme]);

  const toggleTheme = useCallback(() => {
    setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'));
  }, []);

  const fetchNewCode = useCallback(async () => {
    if (isLikelyStaticHost()) {
      const generated = generateClientRoomCode();
      setRoomCode(generated);
      localStorage.setItem('keyglide_room_code', generated);
      return;
    }
    try {
      const res = await fetch('/api/session/new');
      if (!res.ok) throw new Error('no backend');
      const data = await res.json();
      if (data.code) {
        setRoomCode(data.code);
        localStorage.setItem('keyglide_room_code', data.code);
        return;
      }
    } catch {
      // Static / offline fallback
    }
    const fallback = generateClientRoomCode();
    setRoomCode(fallback);
    localStorage.setItem('keyglide_room_code', fallback);
  }, []);

  useEffect(() => {
    if (!roomCode) {
      fetchNewCode();
    } else {
      localStorage.setItem('keyglide_room_code', roomCode);
    }
  }, [roomCode, fetchNewCode]);

  const pushEvent = useCallback(
    (source: ActivityEvent['source'], kind: ActivityEvent['kind'], summary: string) => {
      if (!summary) return;
      const entry: ActivityEvent = {
        id: `ev-${eventIdRef.current++}`,
        ts: Date.now(),
        source,
        kind,
        summary,
      };
      setEvents((prev) => [entry, ...prev.slice(0, 49)]);
    },
    []
  );

  const flashKeyLabel = useCallback((label: string) => {
    setActiveKeyLabel(label);
    if (keyClearTimerRef.current !== null) {
      window.clearTimeout(keyClearTimerRef.current);
    }
    keyClearTimerRef.current = window.setTimeout(() => {
      setActiveKeyLabel('');
    }, 1800);
  }, []);

  const handleIncomingRelay = useCallback(
    (ev: IncomingRelayEvent) => {
      if (ev.type === 'sim:state' && typeof ev.running === 'boolean') {
        setLocalSimRunning(ev.running);
        pushEvent(
          'phone',
          'state',
          ev.running ? 'Simulator started remotely' : 'Simulator paused remotely'
        );
        return;
      }

      if (ev.type === 'script:run' && ev.title) {
        pushEvent('script', 'state', `Remote script sent: ${ev.title}`);
        return;
      }

      if (ev.type === 'mouse:move' && typeof ev.cursorX === 'number' && typeof ev.cursorY === 'number') {
        const next = { x: ev.cursorX, y: ev.cursorY };
        setCursor(next);
        setTrail((prev) => [...prev.slice(-34), next]);
        return;
      }

      if (ev.type === 'mouse:click') {
        if (ev.state === 'down' || ev.state === 'up') {
          pushEvent('phone', 'click', ev.state === 'down' ? 'Drag lock engaged' : 'Drag lock released');
          return;
        }
        const x = typeof ev.cursorX === 'number' ? ev.cursorX : 0.5;
        const y = typeof ev.cursorY === 'number' ? ev.cursorY : 0.5;
        const id = rippleIdRef.current++;
        const btn = ev.button || 'left';
        setRemoteRipple({ id, x, y, button: btn });
        window.setTimeout(() => {
          setRemoteRipple((prev) => (prev?.id === id ? null : prev));
        }, 520);
        pushEvent('phone', 'click', `${ev.double ? 'Double ' : ''}${btn} click from phone`);
        return;
      }

      if (ev.type === 'mouse:scroll') {
        const dy = Math.round(ev.dy || 0);
        setScrollOffset((prev) => prev + dy);
        pushEvent('phone', 'scroll', `Scrolled ${dy > 0 ? 'down' : 'up'} (${Math.abs(dy)})`);
        return;
      }

      if (ev.type === 'key:press' && ev.key) {
        const combo =
          ev.modifiers && ev.modifiers.length > 0
            ? `${ev.modifiers.join('+')}+${ev.key}`
            : ev.key;
        flashKeyLabel(combo);
        pushEvent('phone', 'key', `Shortcut ${combo}`);
        if (ev.key === 'Enter') {
          setTypedLine('');
        } else if (ev.key === 'Backspace') {
          setTypedLine((prev) => prev.slice(0, -1));
        }
        return;
      }

      if (ev.type === 'key:text' && ev.text) {
        setTypedLine((prev) => (ev.text!.length === 1 ? prev + ev.text : ev.text!));
        flashKeyLabel(`"${ev.text.slice(0, 14)}${ev.text.length > 14 ? '…' : ''}"`);
        pushEvent('phone', 'text', `Typed: ${ev.text}`);
      }
    },
    [pushEvent, flashKeyLabel]
  );

  const socketRole = standaloneRemote || activeTab === 'remote' ? 'phone' : 'laptop';
  const { connected, staticOffline, presence, simRunning, send } = useRelaySocket({
    code: roomCode,
    role: socketRole,
    relayUrl,
    onEvent: handleIncomingRelay,
  });

  useEffect(() => {
    setLocalSimRunning(simRunning);
  }, [simRunning]);

  const handleSetSimRunning = useCallback(
    (next: boolean) => {
      setLocalSimRunning(next);
      send({ type: 'sim:state', running: next });
    },
    [send]
  );

  const handleRunRemoteScript = useCallback(
    (script: { title: string; language: 'powershell' | 'vba' | 'bat'; code: string }) => {
      const ok = send({
        type: 'script:run',
        title: script.title,
        language: script.language,
        code: script.code,
      });
      if (ok) {
        pushEvent('script', 'state', `Sent to Windows bridge: ${script.title}`);
      }
      return ok;
    },
    [send, pushEvent]
  );

  const handleLocalCursorStep = useCallback(
    (
      pos: { x: number; y: number },
      source: 'simulator',
      kind: 'move' | 'click' | 'scroll' | 'key',
      summary: string,
      extra?: { button?: 'left' | 'right' | 'middle'; dy?: number; key?: string }
    ) => {
      setCursor(pos);
      setTrail((prev) => [...prev.slice(-34), pos]);

      if (kind === 'scroll' && typeof extra?.dy === 'number') {
        setScrollOffset((prev) => prev + extra.dy!);
      }
      if (kind === 'key' && extra?.key) {
        flashKeyLabel(extra.key);
      }
      if (summary) {
        pushEvent(source, kind, summary);
      }

      if (simConfig.forwardToBridge) {
        if (kind === 'move') {
          send({ type: 'mouse:abs', x: pos.x, y: pos.y });
        } else if (kind === 'click') {
          send({ type: 'mouse:click', button: extra?.button || 'left' });
        } else if (kind === 'scroll' && typeof extra?.dy === 'number') {
          send({ type: 'mouse:scroll', dx: 0, dy: extra.dy });
        } else if (kind === 'key' && extra?.key) {
          send({ type: 'key:press', key: extra.key });
        }
      }
    },
    [flashKeyLabel, pushEvent, send, simConfig.forwardToBridge]
  );

  if (standaloneRemote) {
    return (
      <div className="min-h-dvh bg-[#F8FAFC] text-[#0F172A] dark:bg-[#070D17] dark:text-slate-100">
        <PhoneRemote
          code={roomCode || '------'}
          connected={connected}
          staticOffline={staticOffline}
          simRunning={localSimRunning}
          presence={presence}
          theme={theme}
          standalone
          onToggleTheme={toggleTheme}
          onChangeCode={(next) => {
            setRoomCode(next);
            const url = new URL(window.location.href);
            url.searchParams.set('code', next);
            window.history.replaceState({}, '', url.toString());
          }}
          onSend={send}
          onExitStandalone={() => {
            setStandaloneRemote(false);
            setActiveTab('simulator');
            const url = new URL(window.location.href);
            url.searchParams.delete('mode');
            window.history.replaceState({}, '', url.toString());
          }}
        />
        <OfflineIndicator />
      </div>
    );
  }

  return (
    <div className="flex min-h-screen flex-col bg-[#F8FAFC] text-[#0F172A] dark:bg-[#070D17] dark:text-slate-100">
      {/* Strictly 3-zone Top Bar Contract */}
      <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/95 backdrop-blur-sm dark:border-slate-800 dark:bg-slate-900/95">
        <div className="mx-auto flex h-16 max-w-[1280px] items-center justify-between gap-8 px-4 sm:px-6 lg:px-8">
          <button
            type="button"
            onClick={() => setActiveTab('simulator')}
            className="font-display text-lg font-bold tracking-tight text-slate-900 whitespace-nowrap shrink-0 dark:text-white"
          >
            KeyGlide
          </button>

          <nav className="hidden items-center gap-6 md:flex">
            {(
              [
                ['simulator', 'Simulator'],
                ['replay', 'File Replay'],
                ['scripts', 'Scripts'],
                ['remote', 'Phone Remote'],
                ['bridge', 'Bridge Setup'],
              ] as const
            ).map(([tab, label]) => (
              <button
                key={tab}
                type="button"
                onClick={() => setActiveTab(tab)}
                className={`relative py-1 text-sm font-medium transition-colors whitespace-nowrap shrink-0 ${
                  activeTab === tab
                    ? 'text-teal-700 dark:text-teal-400'
                    : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
                }`}
              >
                {label}
                {activeTab === tab && (
                  <span className="absolute -bottom-[21px] left-0 right-0 h-[2px] bg-teal-700 dark:bg-teal-400" />
                )}
              </button>
            ))}
          </nav>

          <div className="shrink-0">
            <button
              type="button"
              onClick={() => setPairModalOpen(true)}
              className="inline-flex h-9 items-center rounded-lg bg-slate-900 px-4 text-xs font-medium text-white transition-colors hover:bg-slate-800 whitespace-nowrap shrink-0 dark:bg-slate-100 dark:text-slate-900 dark:hover:bg-white"
            >
              Pair phone
            </button>
          </div>
        </div>

        <div className="flex items-center gap-1 overflow-x-auto border-t border-slate-100 px-4 py-1.5 md:hidden dark:border-slate-800">
          {(
            [
              ['simulator', 'Simulator'],
              ['replay', 'Replay'],
              ['scripts', 'Scripts'],
              ['remote', 'Remote'],
              ['bridge', 'Bridge'],
            ] as const
          ).map(([tab, label]) => (
            <button
              key={tab}
              type="button"
              onClick={() => setActiveTab(tab)}
              className={`h-8 rounded-md px-3 text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
                activeTab === tab
                  ? 'bg-teal-50 text-teal-700 dark:bg-teal-950/60 dark:text-teal-300'
                  : 'text-slate-600 dark:text-slate-400'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
      </header>

      <main className="flex-1">
        {activeTab === 'simulator' && (
          <ActivitySimulator
            running={localSimRunning}
            onSetRunning={handleSetSimRunning}
            config={simConfig}
            onConfigChange={setSimConfig}
            cursor={cursor}
            trail={trail}
            activeKeyLabel={activeKeyLabel}
            scrollOffset={scrollOffset}
            events={events}
            onClearEvents={() => setEvents([])}
            presence={presence}
            onLocalCursorStep={handleLocalCursorStep}
            onGoToBridge={() => setActiveTab('bridge')}
            onOpenPair={() => setPairModalOpen(true)}
            remoteRipple={remoteRipple}
            typedLine={typedLine}
          />
        )}

        {activeTab === 'replay' && (
          <FileReplay
            presence={presence}
            onSend={send}
            onGoToBridge={() => setActiveTab('bridge')}
          />
        )}

        {activeTab === 'scripts' && (
          <ScriptStudio
            presence={presence}
            onRunRemoteScript={handleRunRemoteScript}
            onGoToBridge={() => setActiveTab('bridge')}
          />
        )}

        {activeTab === 'remote' && (
          <PhoneRemote
            code={roomCode || '------'}
            connected={connected}
            staticOffline={staticOffline}
            simRunning={localSimRunning}
            presence={presence}
            theme={theme}
            onToggleTheme={toggleTheme}
            onChangeCode={(next) => setRoomCode(next)}
            onSend={send}
          />
        )}

        {activeTab === 'bridge' && (
          <BridgeSetup
            code={roomCode || '------'}
            relayUrl={relayUrl}
            staticOffline={staticOffline}
            presence={presence}
            onChangeRelayUrl={setRelayUrl}
            onOpenPair={() => setPairModalOpen(true)}
          />
        )}
      </main>

      {/* Footer with Install & Appearance Controls */}
      <footer className="mt-12 border-t border-slate-200 bg-white dark:border-slate-800 dark:bg-slate-900">
        <div className="mx-auto flex max-w-[1280px] flex-wrap items-center justify-between gap-4 px-4 py-5 text-xs text-slate-500 sm:px-6 lg:px-8 dark:text-slate-400">
          <span>KeyGlide · Local input simulator &amp; phone remote</span>
          <div className="flex flex-wrap items-center gap-3">
            <span>
              Session code:{' '}
              <span className="font-mono text-slate-700 dark:text-slate-200">
                {roomCode || '------'}
              </span>
            </span>
            <PWAInstallButton variant="compact" label="Install app" />
            <button
              type="button"
              onClick={toggleTheme}
              className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-2.5 text-xs font-medium text-slate-700 transition-colors hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700"
            >
              {theme === 'dark' ? <Sun className="h-3.5 w-3.5" /> : <Moon className="h-3.5 w-3.5" />}
              {theme === 'dark' ? 'Light mode' : 'Dark mode'}
            </button>
          </div>
        </div>
      </footer>

      <PairingModal
        open={pairModalOpen}
        code={roomCode}
        relayUrl={relayUrl}
        staticOffline={staticOffline}
        presence={presence}
        onClose={() => setPairModalOpen(false)}
        onRegenerateCode={fetchNewCode}
        onOpenRemote={() => setActiveTab('remote')}
      />
      <OfflineIndicator />
    </div>
  );
}
