import { useState } from 'react';
import {
  Check,
  Edit3,
  HelpCircle,
  Moon,
  Play,
  Plus,
  RotateCcw,
  Sun,
  Trash2,
  Wifi,
  X,
} from 'lucide-react';
import {
  AccentTheme,
  PreferredWorkflow,
  RoomPresence,
  SimulatorConfig,
  ThemeMode,
} from '../types';

export const DEFAULT_WORKFLOWS: PreferredWorkflow[] = [
  {
    id: 'wf-excel',
    name: 'Excel Live Edit',
    mode: 'excel',
    colorHex: '#10B981',
    intervalMinSec: 2,
    intervalMaxSec: 6,
    durationMinutes: 0,
    typingWpm: 50,
    simulateTypos: false,
    readingPauses: true,
    scheduleEnabled: false,
  },
  {
    id: 'wf-balanced',
    name: 'Balanced Desktop',
    mode: 'balanced',
    colorHex: '#06B6D4',
    intervalMinSec: 3,
    intervalMaxSec: 8,
    durationMinutes: 30,
    typingWpm: 52,
    simulateTypos: false,
    readingPauses: true,
    scheduleEnabled: false,
  },
  {
    id: 'wf-ps',
    name: 'PowerShell Live',
    mode: 'powershell',
    colorHex: '#F59E0B',
    intervalMinSec: 3,
    intervalMaxSec: 8,
    durationMinutes: 0,
    typingWpm: 48,
    simulateTypos: false,
    readingPauses: true,
    scheduleEnabled: false,
  },
  {
    id: 'wf-subtle',
    name: 'Subtle Keep-Awake',
    mode: 'subtle',
    colorHex: '#8B5CF6',
    intervalMinSec: 5,
    intervalMaxSec: 12,
    durationMinutes: 60,
    typingWpm: 44,
    simulateTypos: false,
    readingPauses: true,
    scheduleEnabled: true,
  },
];

const ACCENT_OPTIONS: Array<{ id: AccentTheme; label: string; swatch: string; note: string }> = [
  { id: 'joker', label: 'Joker', swatch: '#8B5CF6', note: 'Violet · Cyan · Rose' },
  { id: 'cyan', label: 'Cyan', swatch: '#06B6D4', note: 'Cyan · Indigo · Emerald' },
  { id: 'crimson', label: 'Crimson', swatch: '#E11D48', note: 'Rose · Amber · Violet' },
  { id: 'emerald', label: 'Emerald', swatch: '#10B981', note: 'Emerald · Teal · Cyan' },
];

const WORKFLOW_COLORS = ['#8B5CF6', '#06B6D4', '#E11D48', '#10B981', '#F59E0B', '#3B82F6'];

const MODE_LABELS: Record<SimulatorConfig['mode'], string> = {
  excel: 'Excel Live',
  balanced: 'Balanced',
  powershell: 'PowerShell',
  subtle: 'Subtle',
};

interface SettingsViewProps {
  theme: ThemeMode;
  accent: AccentTheme;
  config: SimulatorConfig;
  workflows: PreferredWorkflow[];
  activeWorkflowId: string;
  presence: RoomPresence;
  onToggleTheme: () => void;
  onChangeAccent: (next: AccentTheme) => void;
  onConfigChange: (next: SimulatorConfig) => void;
  onUpsertWorkflow: (wf: PreferredWorkflow) => void;
  onDeleteWorkflow: (id: string) => void;
  onResetWorkflows: () => void;
  onUseWorkflow: (wf: PreferredWorkflow, goHome?: boolean) => void;
  onOpenBridge: () => void;
  onOpenPair: () => void;
  onOpenTutorial?: () => void;
  deckWallpaperEnabled?: boolean;
  deckWallpaperPreview?: boolean;
  onToggleDeckWallpaper?: () => void;
  onToggleDeckPreview?: () => void;
}

export function SettingsView({
  theme,
  accent,
  config,
  workflows,
  activeWorkflowId,
  presence,
  onToggleTheme,
  onChangeAccent,
  onConfigChange,
  onUpsertWorkflow,
  onDeleteWorkflow,
  onResetWorkflows,
  onUseWorkflow,
  onOpenBridge,
  onOpenPair,
  onOpenTutorial,
  deckWallpaperEnabled = true,
  deckWallpaperPreview = false,
  onToggleDeckWallpaper,
  onToggleDeckPreview,
}: SettingsViewProps) {
  const [editing, setEditing] = useState<PreferredWorkflow | null>(null);
  const [isNew, setIsNew] = useState(false);

  const openNewEditor = () => {
    setIsNew(true);
    setEditing({
      id: `wf-${Date.now()}`,
      name: '',
      mode: config.mode,
      colorHex: '#8B5CF6',
      intervalMinSec: config.intervalMinSec,
      intervalMaxSec: config.intervalMaxSec,
      durationMinutes: config.durationMinutes,
      typingWpm: config.typingWpm,
      simulateTypos: false,
      readingPauses: config.readingPauses,
      scheduleEnabled: config.scheduleEnabled,
    });
  };

  const openEditEditor = (wf: PreferredWorkflow) => {
    setIsNew(false);
    setEditing({ ...wf });
  };

  const handleSaveEditor = (e: React.FormEvent) => {
    e.preventDefault();
    if (!editing) return;
    const minSec = Math.max(1, Math.min(60, Number(editing.intervalMinSec) || 2));
    const maxSec = Math.max(minSec, Math.min(120, Number(editing.intervalMaxSec) || 6));
    onUpsertWorkflow({
      ...editing,
      name: editing.name.trim() || 'My Workflow',
      intervalMinSec: minSec,
      intervalMaxSec: maxSec,
      typingWpm: Math.max(22, Math.min(110, Number(editing.typingWpm) || 50)),
    });
    setEditing(null);
  };

  return (
    <div className="mx-auto w-full max-w-[1120px] px-4 py-6 pb-24 sm:px-6 md:py-8 md:pb-12">
      <div className="mb-6">
        <h1 className="text-2xl font-bold tracking-tight text-slate-900 sm:text-3xl dark:text-white">
          Settings
        </h1>
        <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
          Pick your theme colors, manage preferred workflows, and adjust general defaults in one place.
        </p>
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2 lg:items-start">
        {/* Left Column: Theme + Preferred Workflows */}
        <div className="flex flex-col gap-6">
          {/* Theme & Colors */}
          <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-[#131A2D]">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                  Theme &amp; colors
                </h2>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Matches the accent palette on the Joker APK.
                </p>
              </div>
              <button
                type="button"
                onClick={onToggleTheme}
                className="inline-flex h-10 items-center gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-xs font-semibold text-slate-800 transition-colors hover:bg-slate-100 whitespace-nowrap shrink-0 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-100 dark:hover:bg-slate-700"
              >
                {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
                {theme === 'dark' ? 'Light mode' : 'Dark mode'}
              </button>
            </div>

            <div className="mt-4 grid grid-cols-2 gap-2.5 sm:grid-cols-4">
              {ACCENT_OPTIONS.map((opt) => {
                const selected = opt.id === accent;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => onChangeAccent(opt.id)}
                    className={`flex min-h-[56px] flex-col items-start justify-center rounded-xl border px-3 py-2 text-left transition-colors ${
                      selected
                        ? 'border-transparent text-white shadow-sm'
                        : 'border-slate-200 bg-slate-50 text-slate-800 hover:bg-slate-100 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-100 dark:hover:bg-slate-700/80'
                    }`}
                    style={selected ? { backgroundColor: opt.swatch } : undefined}
                  >
                    <div className="flex w-full items-center justify-between gap-1">
                      <span className="text-xs font-bold">{opt.label}</span>
                      {selected && <Check className="h-3.5 w-3.5" />}
                    </div>
                    <span
                      className={`mt-0.5 text-[10px] ${
                        selected ? 'text-white/85' : 'text-slate-500 dark:text-slate-400'
                      }`}
                    >
                      {opt.note.split(' · ')[0]}
                    </span>
                  </button>
                );
              })}
            </div>

            {onToggleDeckWallpaper && (
              <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-3.5 dark:border-slate-800">
                <label className="inline-flex cursor-pointer items-center gap-2 text-xs font-medium text-slate-700 dark:text-slate-300">
                  <input
                    type="checkbox"
                    checked={deckWallpaperEnabled}
                    onChange={onToggleDeckWallpaper}
                    className="h-4 w-4 rounded border-slate-300 text-teal-600 focus:ring-teal-500"
                  />
                  <span>Shuffling card-deck wallpaper when workflows or scripts run</span>
                </label>
                {onToggleDeckPreview && (
                  <button
                    type="button"
                    onClick={onToggleDeckPreview}
                    className={`inline-flex h-8 items-center rounded-lg border px-3 text-xs font-semibold transition-colors whitespace-nowrap shrink-0 ${
                      deckWallpaperPreview
                        ? 'jk-btn-primary border-transparent'
                        : 'border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-200 dark:hover:bg-slate-700'
                    }`}
                  >
                    {deckWallpaperPreview ? 'Hide deck' : 'Preview deck'}
                  </button>
                )}
              </div>
            )}
          </section>

          {/* Preferred Workflows Manager */}
          <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-[#131A2D]">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                  Preferred workflows ({workflows.length})
                </h2>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Add, edit, or delete presets shown on the Home runner.
                </p>
              </div>
              <button
                type="button"
                onClick={openNewEditor}
                className="jk-btn-primary inline-flex h-10 items-center gap-1.5 rounded-xl px-3.5 text-xs font-semibold transition-colors whitespace-nowrap shrink-0"
              >
                <Plus className="h-4 w-4" />
                Add workflow
              </button>
            </div>

            <div className="mt-4 flex flex-col gap-3">
              {workflows.map((wf) => {
                const isActive = wf.id === activeWorkflowId;
                return (
                  <div
                    key={wf.id}
                    className={`rounded-xl border p-3.5 transition-colors ${
                      isActive
                        ? 'bg-slate-50 dark:bg-[#1B243B]'
                        : 'border-slate-200 bg-white dark:border-slate-700/80 dark:bg-[#0F1526]'
                    }`}
                    style={isActive ? { borderColor: wf.colorHex } : undefined}
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="min-w-0">
                        <div className="flex items-center gap-2">
                          <span
                            className="inline-block h-2.5 w-2.5 shrink-0 rounded-full"
                            style={{ backgroundColor: wf.colorHex }}
                          />
                          <span className="truncate text-sm font-semibold text-slate-900 dark:text-white">
                            {wf.name}
                          </span>
                          {isActive && (
                            <span className="text-[11px] font-semibold" style={{ color: wf.colorHex }}>
                              Active
                            </span>
                          )}
                        </div>
                        <p className="mt-1 pl-[18px] text-xs text-slate-500 tabular-nums dark:text-slate-400">
                          {MODE_LABELS[wf.mode]} · {wf.typingWpm} WPM · {wf.intervalMinSec}–{wf.intervalMaxSec}s ·{' '}
                          {wf.durationMinutes === 0 ? 'Continuous' : `${wf.durationMinutes}m`}
                        </p>
                      </div>

                      <div className="flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => onUseWorkflow(wf, true)}
                          className="inline-flex h-9 items-center gap-1 rounded-lg px-2.5 text-xs font-semibold text-white transition-opacity hover:opacity-90"
                          style={{ backgroundColor: wf.colorHex }}
                        >
                          <Play className="h-3.5 w-3.5 fill-current" />
                          Use
                        </button>
                        <button
                          type="button"
                          onClick={() => openEditEditor(wf)}
                          aria-label={`Edit ${wf.name}`}
                          className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-200 dark:hover:bg-slate-700"
                        >
                          <Edit3 className="h-3.5 w-3.5" />
                        </button>
                        <button
                          type="button"
                          onClick={() => onDeleteWorkflow(wf.id)}
                          aria-label={`Delete ${wf.name}`}
                          className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-slate-200 bg-white text-rose-600 hover:bg-rose-50 dark:border-slate-700 dark:bg-[#1B243B] dark:text-rose-400 dark:hover:bg-rose-950/50"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>

            <button
              type="button"
              onClick={onResetWorkflows}
              className="mt-4 inline-flex h-9 items-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-3 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-300 dark:hover:bg-slate-700"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              Reset default workflows
            </button>
          </section>
        </div>

        {/* Right Column: General Settings + Connection */}
        <div className="flex flex-col gap-6">
          <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-[#131A2D]">
            <h2 className="text-base font-semibold text-slate-900 dark:text-white">
              General defaults
            </h2>
            <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
              Applied immediately to the simulator and saved locally.
            </p>

            <div className="mt-5 flex flex-col gap-4">
              <label className="block">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-medium text-slate-700 dark:text-slate-300">
                    Typing speed (char-by-char)
                  </span>
                  <span className="font-mono text-slate-500 tabular-nums dark:text-slate-400">
                    {config.typingWpm} WPM
                  </span>
                </div>
                <input
                  type="range"
                  min={22}
                  max={110}
                  step={2}
                  value={config.typingWpm}
                  onChange={(e) => onConfigChange({ ...config, typingWpm: Number(e.target.value) })}
                  className="mt-2 w-full accent-[var(--jk-primary)]"
                />
              </label>

              <label className="block">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-medium text-slate-700 dark:text-slate-300">
                    Cursor drift radius
                  </span>
                  <span className="font-mono text-slate-500 tabular-nums dark:text-slate-400">
                    {config.moveRadius}px
                  </span>
                </div>
                <input
                  type="range"
                  min={20}
                  max={220}
                  step={5}
                  value={config.moveRadius}
                  onChange={(e) => onConfigChange({ ...config, moveRadius: Number(e.target.value) })}
                  className="mt-2 w-full accent-[var(--jk-primary)]"
                />
              </label>

              <div className="grid grid-cols-2 gap-3">
                <label className="flex flex-col gap-1 text-xs text-slate-600 dark:text-slate-400">
                  Min pause (sec)
                  <input
                    type="number"
                    min={1}
                    max={60}
                    value={config.intervalMinSec}
                    onChange={(e) => {
                      const val = Math.max(1, Math.min(60, Number(e.target.value) || 1));
                      onConfigChange({
                        ...config,
                        intervalMinSec: val,
                        intervalMaxSec: Math.max(val, config.intervalMaxSec),
                      });
                    }}
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-3 font-mono text-xs text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  />
                </label>
                <label className="flex flex-col gap-1 text-xs text-slate-600 dark:text-slate-400">
                  Max pause (sec)
                  <input
                    type="number"
                    min={1}
                    max={120}
                    value={config.intervalMaxSec}
                    onChange={(e) => {
                      const val = Math.max(config.intervalMinSec, Math.min(120, Number(e.target.value) || 2));
                      onConfigChange({ ...config, intervalMaxSec: val });
                    }}
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-3 font-mono text-xs text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  />
                </label>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <label className="flex flex-col gap-1 text-xs text-slate-600 dark:text-slate-400">
                  Safe keystroke
                  <select
                    value={config.keystrokeChoice}
                    onChange={(e) =>
                      onConfigChange({
                        ...config,
                        keystrokeChoice: e.target.value as SimulatorConfig['keystrokeChoice'],
                      })
                    }
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-2.5 text-xs text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  >
                    <option value="F15">F15 (silent)</option>
                    <option value="Shift">Shift tap</option>
                    <option value="ScrollLock">Scroll Lock</option>
                    <option value="ArrowCycle">Arrow keys</option>
                  </select>
                </label>
                <label className="flex flex-col gap-1 text-xs text-slate-600 dark:text-slate-400">
                  Auto-stop duration
                  <select
                    value={config.durationMinutes}
                    onChange={(e) =>
                      onConfigChange({ ...config, durationMinutes: Number(e.target.value) })
                    }
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-2.5 text-xs text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  >
                    <option value={15}>15 minutes</option>
                    <option value={30}>30 minutes</option>
                    <option value={60}>1 hour</option>
                    <option value={120}>2 hours</option>
                    <option value={0}>Until stopped</option>
                  </select>
                </label>
              </div>

              <div className="flex flex-col gap-2.5 border-t border-slate-100 pt-4 text-xs text-slate-700 dark:border-slate-800 dark:text-slate-300">
                {[
                  ['naturalCurves', 'Curved Bezier mouse paths & overshoot'],
                  ['includeClicks', 'Occasional gentle clicks'],
                  ['includeScroll', 'Vertical scroll bursts'],
                  ['readingPauses', 'Reading pauses & dead-zone rests'],
                  ['includeKeystrokes', 'Include paced keystrokes'],
                  ['consoleColors', 'Cycle CMD / PowerShell colors'],
                  ['runBasicCommands', 'Run basic read-only commands'],
                  ['forwardToBridge', 'Forward moves to Windows bridge'],
                ].map(([key, label]) => (
                  <label key={key} className="flex min-h-[28px] cursor-pointer items-center gap-2.5">
                    <input
                      type="checkbox"
                      checked={Boolean(config[key as keyof SimulatorConfig])}
                      onChange={(e) =>
                        onConfigChange({ ...config, [key]: e.target.checked })
                      }
                      className="h-4 w-4 rounded accent-[var(--jk-primary)]"
                    />
                    {label}
                  </label>
                ))}
              </div>
            </div>
          </section>

          {/* Pairing & Bridge Shortcut */}
          <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-[#131A2D]">
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                  Connection &amp; Windows bridge
                </h2>
                <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
                  {presence.phones} phone paired · {presence.bridges} bridge online. On the Android APK, paired Bluetooth PCs appear right here.
                </p>
              </div>
              <Wifi className="jk-accent-text h-5 w-5 shrink-0" />
            </div>

            <div className="mt-4 flex flex-wrap gap-2">
              <button
                type="button"
                onClick={onOpenPair}
                className="jk-btn-primary inline-flex h-10 items-center rounded-xl px-4 text-xs font-semibold transition-colors"
              >
                Pair phone
              </button>
              <button
                type="button"
                onClick={onOpenBridge}
                className="inline-flex h-10 items-center rounded-xl border border-slate-200 bg-slate-50 px-4 text-xs font-semibold text-slate-800 hover:bg-slate-100 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-100 dark:hover:bg-slate-700"
              >
                Bridge setup guide
              </button>
            </div>
          </section>

          {onOpenTutorial && (
            <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-[#131A2D]">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                    Help &amp; feature tutorial
                  </h2>
                  <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
                    Replay the 7-step tour covering Bluetooth setup, Queue Marathon, 1,000 scripts, Replay, Remote, and Safety alerts.
                  </p>
                </div>
                <HelpCircle className="jk-accent-text h-5 w-5 shrink-0" />
              </div>

              <div className="mt-4">
                <button
                  type="button"
                  onClick={onOpenTutorial}
                  className="jk-btn-primary inline-flex h-10 items-center gap-2 rounded-xl px-4 text-xs font-semibold transition-colors"
                >
                  Start tutorial
                </button>
              </div>
            </section>
          )}
        </div>
      </div>

      {/* Add / Edit Workflow Modal */}
      {editing && (
        <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/60 p-0 backdrop-blur-sm sm:items-center sm:p-4">
          <form
            onSubmit={handleSaveEditor}
            className="w-full max-w-md rounded-t-3xl border border-slate-200 bg-white p-5 shadow-2xl sm:rounded-2xl dark:border-slate-700 dark:bg-[#131A2D]"
          >
            <div className="flex items-center justify-between">
              <h3 className="text-lg font-bold text-slate-900 dark:text-white">
                {isNew ? 'Add preferred workflow' : 'Edit workflow'}
              </h3>
              <button
                type="button"
                onClick={() => setEditing(null)}
                aria-label="Close"
                className="flex h-9 w-9 items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 dark:text-slate-400 dark:hover:bg-slate-800"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="mt-4 flex flex-col gap-3.5 text-xs">
              <label className="flex flex-col gap-1 text-slate-600 dark:text-slate-300">
                Name
                <input
                  type="text"
                  required
                  value={editing.name}
                  onChange={(e) => setEditing({ ...editing, name: e.target.value })}
                  placeholder="e.g. Afternoon Excel Review"
                  className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-3 text-sm text-slate-900 focus:outline-none dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                />
              </label>

              <div className="grid grid-cols-2 gap-3">
                <label className="flex flex-col gap-1 text-slate-600 dark:text-slate-300">
                  Base routine
                  <select
                    value={editing.mode}
                    onChange={(e) =>
                      setEditing({ ...editing, mode: e.target.value as SimulatorConfig['mode'] })
                    }
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-2.5 text-sm text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  >
                    <option value="excel">Excel Live</option>
                    <option value="balanced">Balanced</option>
                    <option value="powershell">PowerShell</option>
                    <option value="subtle">Subtle</option>
                  </select>
                </label>

                <label className="flex flex-col gap-1 text-slate-600 dark:text-slate-300">
                  Typing WPM
                  <input
                    type="number"
                    min={22}
                    max={110}
                    value={editing.typingWpm}
                    onChange={(e) => setEditing({ ...editing, typingWpm: Number(e.target.value) })}
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-3 font-mono text-sm text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  />
                </label>
              </div>

              <div className="grid grid-cols-3 gap-2.5">
                <label className="flex flex-col gap-1 text-slate-600 dark:text-slate-300">
                  Min (s)
                  <input
                    type="number"
                    min={1}
                    max={60}
                    value={editing.intervalMinSec}
                    onChange={(e) => setEditing({ ...editing, intervalMinSec: Number(e.target.value) })}
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-2.5 font-mono text-sm text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  />
                </label>
                <label className="flex flex-col gap-1 text-slate-600 dark:text-slate-300">
                  Max (s)
                  <input
                    type="number"
                    min={1}
                    max={120}
                    value={editing.intervalMaxSec}
                    onChange={(e) => setEditing({ ...editing, intervalMaxSec: Number(e.target.value) })}
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-2.5 font-mono text-sm text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  />
                </label>
                <label className="flex flex-col gap-1 text-slate-600 dark:text-slate-300">
                  Minutes
                  <input
                    type="number"
                    min={0}
                    max={480}
                    value={editing.durationMinutes}
                    onChange={(e) => setEditing({ ...editing, durationMinutes: Number(e.target.value) })}
                    className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-2.5 font-mono text-sm text-slate-900 dark:border-slate-700 dark:bg-[#1B243B] dark:text-white"
                  />
                </label>
              </div>

              <div>
                <span className="mb-1.5 block text-slate-600 dark:text-slate-300">Accent color</span>
                <div className="flex items-center gap-2.5">
                  {WORKFLOW_COLORS.map((hex) => (
                    <button
                      key={hex}
                      type="button"
                      onClick={() => setEditing({ ...editing, colorHex: hex })}
                      aria-label={`Color ${hex}`}
                      className={`h-9 w-9 rounded-full border-2 transition-transform ${
                        editing.colorHex === hex ? 'scale-110 border-slate-900 dark:border-white' : 'border-transparent'
                      }`}
                      style={{ backgroundColor: hex }}
                    />
                  ))}
                </div>
              </div>

              <div className="flex flex-col gap-2 pt-1 text-slate-700 dark:text-slate-300">
                <label className="flex cursor-pointer items-center gap-2">
                  <input
                    type="checkbox"
                    checked={editing.readingPauses}
                    onChange={(e) => setEditing({ ...editing, readingPauses: e.target.checked })}
                    className="h-4 w-4 accent-[var(--jk-primary)]"
                  />
                  Variable scroll bursts &amp; reading pauses
                </label>
                <label className="flex cursor-pointer items-center gap-2">
                  <input
                    type="checkbox"
                    checked={editing.scheduleEnabled}
                    onChange={(e) => setEditing({ ...editing, scheduleEnabled: e.target.checked })}
                    className="h-4 w-4 accent-[var(--jk-primary)]"
                  />
                  Work-hours schedule &amp; automatic breaks
                </label>
              </div>
            </div>

            <div className="mt-5 flex gap-2.5">
              <button
                type="button"
                onClick={() => setEditing(null)}
                className="h-11 flex-1 rounded-xl border border-slate-200 bg-slate-50 text-sm font-semibold text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-200"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="jk-btn-primary h-11 flex-[1.4] rounded-xl text-sm font-semibold transition-colors"
              >
                {isNew ? 'Create workflow' : 'Save changes'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
