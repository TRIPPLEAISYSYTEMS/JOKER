import { useCallback, useEffect, useRef, useState } from 'react';
import { Code2, FileSpreadsheet, HelpCircle, Home, Moon, Settings, Smartphone, Sun } from 'lucide-react';
import { ActivitySimulator } from './components/ActivitySimulator';
import { BridgeSetup } from './components/BridgeSetup';
import { CardDeckWallpaper } from './components/CardDeckWallpaper';
import { FileReplay } from './components/FileReplay';
import { OfflineIndicator } from './components/OfflineIndicator';
import { OnboardingModal } from './components/OnboardingModal';
import { PairingModal } from './components/PairingModal';
import { PhoneRemote } from './components/PhoneRemote';
import { PWAInstallButton } from './components/PWAInstallButton';
import { ScriptStudio } from './components/ScriptStudio';
import { DEFAULT_WORKFLOWS, SettingsView } from './components/SettingsView';
import { IncomingRelayEvent, useRelaySocket } from './hooks/useRelaySocket';
import { generateClientRoomCode, isLikelyStaticHost } from './scripts/bridge';
import { DEFAULT_SIM_CONFIG } from './scripts/library';
import { AccentTheme, ActivityEvent, AppTab, PreferredWorkflow, SimulatorConfig, ThemeMode } from './types';

function safeGetStorage(key: string): string {
  try {
    return localStorage.getItem(key) || '';
  } catch {
    return '';
  }
}

function safeSetStorage(key: string, value: string): void {
  try {
    localStorage.setItem(key, value);
  } catch {
    // ignore storage errors in restricted iframes / private mode
  }
}

function isValidRelayParam(raw: string): boolean {
  if (!raw || raw.length > 300) return false;
  if (/[\s"'`$;<>\\]/.test(raw)) return false;
  if (/^(https?|wss?):\/\//i.test(raw)) {
    try {
      const u = new URL(raw);
      return u.protocol === 'http:' || u.protocol === 'https:' || u.protocol === 'ws:' || u.protocol === 'wss:';
    } catch {
      return false;
    }
  }
  return /^[a-zA-Z0-9.-]+(:\d{1,5})?(\/[a-zA-Z0-9/_-]*)?$/.test(raw);
}

function readInitialParams(): { mode: 'desktop' | 'remote'; code: string; relay: string } {
  const params = new URLSearchParams(window.location.search);
  const rawMode = params.get('mode');
  const rawCode = (params.get('code') || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  const savedCode = safeGetStorage('keyglide_room_code').toUpperCase();
  const rawRelay = (params.get('relay') || '').trim();
  const validRawRelay = isValidRelayParam(rawRelay) ? rawRelay : '';
  const savedRelay = safeGetStorage('keyglide_relay_url').trim();
  const validSavedRelay = isValidRelayParam(savedRelay) ? savedRelay : '';
  return {
    mode: rawMode === 'remote' ? 'remote' : 'desktop',
    code: rawCode.length >= 4 ? rawCode : savedCode.length >= 4 ? savedCode : '',
    relay: validRawRelay || validSavedRelay,
  };
}

function readInitialTheme(): ThemeMode {
  try {
    const saved = localStorage.getItem('keyglide_theme');
    if (saved === 'dark' || saved === 'light') return saved;
  } catch {
    // ignore
  }
  return 'dark';
}

function readInitialAccent(): AccentTheme {
  try {
    const saved = localStorage.getItem('keyglide_accent');
    if (saved === 'joker' || saved === 'cyan' || saved === 'crimson' || saved === 'emerald') {
      return saved;
    }
  } catch {
    // ignore
  }
  return 'joker';
}

function readInitialWorkflows(): PreferredWorkflow[] {
  try {
    const raw = localStorage.getItem('keyglide_workflows_v1');
    if (raw) {
      const parsed = JSON.parse(raw);
      if (Array.isArray(parsed) && parsed.length > 0) return parsed;
    }
  } catch {
    // ignore
  }
  return DEFAULT_WORKFLOWS;
}

function readInitialSimConfig(): SimulatorConfig {
  try {
    const raw = localStorage.getItem('keyglide_sim_config_v2');
    if (raw) {
      const parsed = JSON.parse(raw);
      return {
        ...DEFAULT_SIM_CONFIG,
        ...parsed,
        simulateTypos: false,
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
  const [accent, setAccent] = useState<AccentTheme>(readInitialAccent);
  const [workflows, setWorkflows] = useState<PreferredWorkflow[]>(readInitialWorkflows);
  const [activeWorkflowId, setActiveWorkflowId] = useState<string>(
    () => safeGetStorage('keyglide_active_workflow_id') || readInitialWorkflows()[0].id
  );
  const [standaloneRemote, setStandaloneRemote] = useState(initial.mode === 'remote');
  const [activeTab, setActiveTab] = useState<AppTab>(
    initial.mode === 'remote' ? 'remote' : 'simulator'
  );
  const [roomCode, setRoomCode] = useState<string>(initial.code);
  const [relayUrl, setRelayUrl] = useState<string>(initial.relay);
  const [pairModalOpen, setPairModalOpen] = useState(false);
  const [onboardingOpen, setOnboardingOpen] = useState<boolean>(() => {
    try {
      return !localStorage.getItem('joker_onboarding_done_v1');
    } catch {
      return false;
    }
  });

  const handleCloseOnboarding = useCallback(() => {
    setOnboardingOpen(false);
    try {
      localStorage.setItem('joker_onboarding_done_v1', '1');
    } catch {
      // ignore
    }
  }, []);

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
  const [replayRunning, setReplayRunning] = useState(false);
  const [scriptRunning, setScriptRunning] = useState(false);
  const [deckWallpaperEnabled, setDeckWallpaperEnabled] = useState<boolean>(() => {
    return safeGetStorage('joker_deck_wallpaper_v1') !== '0';
  });
  const [deckWallpaperPreview, setDeckWallpaperPreview] = useState(false);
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
  const scriptRunTimerRef = useRef<number | null>(null);
  const rippleIdRef = useRef(1);
  const eventIdRef = useRef(1);

  useEffect(() => {
    return () => {
      if (keyClearTimerRef.current !== null) {
        window.clearTimeout(keyClearTimerRef.current);
        keyClearTimerRef.current = null;
      }
      if (scriptRunTimerRef.current !== null) {
        window.clearTimeout(scriptRunTimerRef.current);
        scriptRunTimerRef.current = null;
      }
    };
  }, []);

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

  useEffect(() => {
    document.documentElement.dataset.accent = accent;
    try {
      localStorage.setItem('keyglide_accent', accent);
    } catch {
      // ignore
    }
  }, [accent]);

  useEffect(() => {
    try {
      localStorage.setItem('keyglide_workflows_v1', JSON.stringify(workflows));
    } catch {
      // ignore
    }
  }, [workflows]);

  const toggleTheme = useCallback(() => {
    setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'));
  }, []);

  const handleUseWorkflow = useCallback((wf: PreferredWorkflow, goHome = false) => {
    setActiveWorkflowId(wf.id);
    try {
      localStorage.setItem('keyglide_active_workflow_id', wf.id);
    } catch {
      // ignore
    }
    setSimConfig((prev) => ({
      ...prev,
      mode: wf.mode,
      intervalMinSec: wf.intervalMinSec,
      intervalMaxSec: wf.intervalMaxSec,
      durationMinutes: wf.durationMinutes,
      typingWpm: wf.typingWpm,
      simulateTypos: false,
      readingPauses: wf.readingPauses,
      scheduleEnabled: wf.scheduleEnabled,
    }));
    if (goHome) setActiveTab('simulator');
  }, []);

  const handleUpsertWorkflow = useCallback((wf: PreferredWorkflow) => {
    const cleanWf: PreferredWorkflow = { ...wf, simulateTypos: false };
    setWorkflows((prev) => {
      const idx = prev.findIndex((item) => item.id === cleanWf.id);
      if (idx >= 0) {
        const copy = [...prev];
        copy[idx] = cleanWf;
        return copy;
      }
      return [...prev, cleanWf];
    });
    setActiveWorkflowId(cleanWf.id);
  }, []);

  const handleDeleteWorkflow = useCallback((id: string) => {
    const filtered = workflows.filter((item) => item.id !== id);
    const next = filtered.length > 0 ? filtered : DEFAULT_WORKFLOWS;
    setWorkflows(next);
    if (activeWorkflowId === id) {
      setActiveWorkflowId(next[0].id);
      safeSetStorage('keyglide_active_workflow_id', next[0].id);
    }
  }, [workflows, activeWorkflowId]);

  const handleResetWorkflows = useCallback(() => {
    setWorkflows(DEFAULT_WORKFLOWS);
    handleUseWorkflow(DEFAULT_WORKFLOWS[0], false);
  }, [handleUseWorkflow]);

  const fetchNewCode = useCallback(async () => {
    if (isLikelyStaticHost()) {
      const generated = generateClientRoomCode();
      setRoomCode(generated);
      safeSetStorage('keyglide_room_code', generated);
      return;
    }
    try {
      const res = await fetch('/api/session/new');
      if (!res.ok) throw new Error('no backend');
      const data = await res.json();
      if (data.code) {
        setRoomCode(data.code);
        safeSetStorage('keyglide_room_code', data.code);
        return;
      }
    } catch {
      // Static / offline fallback
    }
    const fallback = generateClientRoomCode();
    setRoomCode(fallback);
    safeSetStorage('keyglide_room_code', fallback);
  }, []);

  useEffect(() => {
    if (!roomCode) {
      fetchNewCode();
    } else {
      safeSetStorage('keyglide_room_code', roomCode);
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

      if (ev.type === 'mouse:abs' && typeof ev.x === 'number' && typeof ev.y === 'number') {
        const next = { x: Math.max(0, Math.min(1, ev.x)), y: Math.max(0, Math.min(1, ev.y)) };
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
        setScriptRunning(true);
        if (scriptRunTimerRef.current !== null) {
          window.clearTimeout(scriptRunTimerRef.current);
        }
        scriptRunTimerRef.current = window.setTimeout(() => {
          setScriptRunning(false);
        }, 16000);
      }
      return ok;
    },
    [send, pushEvent]
  );

  const handleToggleDeckWallpaper = useCallback(() => {
    setDeckWallpaperEnabled((prev) => {
      const next = !prev;
      safeSetStorage('joker_deck_wallpaper_v1', next ? '1' : '0');
      if (!next) setDeckWallpaperPreview(false);
      return next;
    });
  }, []);

  const handleToggleDeckPreview = useCallback(() => {
    setDeckWallpaperEnabled(true);
    safeSetStorage('joker_deck_wallpaper_v1', '1');
    setDeckWallpaperPreview((prev) => !prev);
  }, []);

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
      <div className="min-h-dvh bg-[#F8FAFC] pt-[env(safe-area-inset-top)] pb-[env(safe-area-inset-bottom)] text-[#0F172A] dark:bg-[#070D17] dark:text-slate-100">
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

  const showDeckWallpaper =
    deckWallpaperEnabled && (localSimRunning || replayRunning || scriptRunning || deckWallpaperPreview);

  return (
    <div
      data-deck-active={showDeckWallpaper ? 'true' : 'false'}
      className="relative flex min-h-screen flex-col bg-[#F3F5FB] text-[#0F172A] dark:bg-[#0A0E1A] dark:text-slate-100"
    >
      <CardDeckWallpaper active={showDeckWallpaper} theme={theme} />

      {/* Strictly 3-zone Top Bar Contract */}
      <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/95 pt-[env(safe-area-inset-top)] backdrop-blur-sm dark:border-slate-800 dark:bg-[#131A2D]/95">
        <div className="jk-stripe h-[3px] w-full" aria-hidden="true" />
        <div className="mx-auto flex h-14 max-w-[1280px] items-center justify-between gap-8 px-4 sm:px-6 md:h-16 lg:px-8">
          <button
            type="button"
            onClick={() => setActiveTab('simulator')}
            className="flex items-center gap-2 font-display text-lg font-bold tracking-tight text-slate-900 whitespace-nowrap shrink-0 dark:text-white"
          >
            <img
              src="./pwa-192x192.png"
              alt="Joker"
              className="h-7 w-7 rounded-lg bg-[#070D17] object-contain p-0.5"
            />
            <span>Joker</span>
          </button>

          <nav className="hidden items-center gap-6 md:flex">
            {(
              [
                ['simulator', 'Home'],
                ['replay', 'Replay'],
                ['scripts', 'Scripts'],
                ['remote', 'Remote'],
                ['settings', 'Settings'],
              ] as const
            ).map(([tab, label]) => (
              <button
                key={tab}
                type="button"
                onClick={() => setActiveTab(tab)}
                className={`relative py-1 text-sm font-semibold transition-colors whitespace-nowrap shrink-0 ${
                  activeTab === tab
                    ? 'jk-accent-text'
                    : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
                }`}
              >
                {label}
                {activeTab === tab && (
                  <span
                    className="absolute -bottom-[21px] left-0 right-0 h-[2.5px] rounded-full"
                    style={{ backgroundColor: 'var(--jk-primary)' }}
                  />
                )}
              </button>
            ))}
          </nav>

          <div className="flex shrink-0 items-center gap-2">
            <button
              type="button"
              onClick={() => setOnboardingOpen(true)}
              aria-label="Open feature tutorial"
              title="Feature tutorial"
              className="inline-flex h-9 w-9 items-center justify-center rounded-xl border border-slate-200 bg-slate-50 text-slate-700 transition-colors hover:bg-slate-100 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-200 dark:hover:bg-slate-700"
            >
              <HelpCircle className="h-4 w-4" />
            </button>
            <button
              type="button"
              onClick={() => setPairModalOpen(true)}
              className="jk-btn-primary inline-flex h-9 items-center rounded-xl px-4 text-xs font-semibold transition-colors whitespace-nowrap shrink-0"
            >
              Pair phone
            </button>
          </div>
        </div>
      </header>

      <main className="relative z-10 flex-1 pb-20 md:pb-0">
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
            workflows={workflows}
            activeWorkflowId={activeWorkflowId}
            onSelectWorkflow={(wf) => handleUseWorkflow(wf, false)}
            onOpenSettings={() => setActiveTab('settings')}
          />
        )}

        {activeTab === 'replay' && (
          <FileReplay
            presence={presence}
            onSend={send}
            onGoToBridge={() => setActiveTab('bridge')}
            onRunningChange={setReplayRunning}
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

        {activeTab === 'settings' && (
          <SettingsView
            theme={theme}
            accent={accent}
            config={simConfig}
            workflows={workflows}
            activeWorkflowId={activeWorkflowId}
            presence={presence}
            onToggleTheme={toggleTheme}
            onChangeAccent={setAccent}
            onConfigChange={setSimConfig}
            onUpsertWorkflow={handleUpsertWorkflow}
            onDeleteWorkflow={handleDeleteWorkflow}
            onResetWorkflows={handleResetWorkflows}
            onUseWorkflow={handleUseWorkflow}
            onOpenBridge={() => setActiveTab('bridge')}
            onOpenPair={() => setPairModalOpen(true)}
            onOpenTutorial={() => setOnboardingOpen(true)}
            deckWallpaperEnabled={deckWallpaperEnabled}
            deckWallpaperPreview={deckWallpaperPreview}
            onToggleDeckWallpaper={handleToggleDeckWallpaper}
            onToggleDeckPreview={handleToggleDeckPreview}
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

      {/* Native Mobile Fixed Bottom Navigation Bar */}
      <nav
        aria-label="Primary navigation"
        className="fixed bottom-0 left-0 right-0 z-40 grid grid-cols-5 border-t border-slate-200 bg-white/95 pb-safe backdrop-blur-md md:hidden dark:border-slate-800 dark:bg-[#131A2D]/95"
      >
        {(
          [
            ['simulator', 'Home', Home],
            ['replay', 'Replay', FileSpreadsheet],
            ['scripts', 'Scripts', Code2],
            ['remote', 'Remote', Smartphone],
            ['settings', 'Settings', Settings],
          ] as const
        ).map(([tab, label, Icon]) => {
          const active = activeTab === tab || (tab === 'settings' && activeTab === 'bridge');
          return (
            <button
              key={tab}
              type="button"
              onClick={() => setActiveTab(tab)}
              className={`flex min-h-[54px] flex-col items-center justify-center gap-0.5 text-[10px] font-semibold transition-colors ${
                active ? 'jk-accent-text' : 'text-slate-500 dark:text-slate-400'
              }`}
            >
              <span
                className="mb-0.5 h-[3px] w-7 rounded-full"
                style={{ backgroundColor: active ? 'var(--jk-primary)' : 'transparent' }}
              />
              <Icon className="h-[19px] w-[19px]" />
              <span>{label}</span>
            </button>
          );
        })}
      </nav>

      {/* Footer with Install & Appearance Controls (hidden on mobile bottom-nav overlap) */}
      <footer className="relative z-10 mt-12 hidden border-t border-slate-200 bg-white/90 backdrop-blur-sm md:block dark:border-slate-800 dark:bg-[#131A2D]/90">
        <div className="mx-auto flex max-w-[1280px] flex-wrap items-center justify-between gap-4 px-4 py-5 text-xs text-slate-500 sm:px-6 lg:px-8 dark:text-slate-400">
          <span>Joker · Local input simulator &amp; phone remote</span>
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
      <OnboardingModal open={onboardingOpen && !standaloneRemote} onClose={handleCloseOnboarding} />
      <OfflineIndicator />
    </div>
  );
}
