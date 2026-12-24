import { useCallback, useEffect, useRef, useState } from 'react';
import {
  ArrowDown,
  ArrowUp,
  Check,
  Copy,
  Download,
  Play,
  Plus,
  Shuffle,
  SkipForward,
  Square,
  Trash2,
} from 'lucide-react';
import { ActivityEvent, PlaylistStep, PlaylistStepMode, PreferredWorkflow, RoomPresence, SimulatorConfig } from '../types';
import {
  CMD_COLOR_THEMES,
  SAFE_CONSOLE_COMMANDS,
  generateDynamicPowerShellScript,
} from '../scripts/library';
import {
  QUEUE_PRESETS,
  formatMinutesTotal,
  presetToPlaylistStep,
} from '../scripts/presets';

interface Point {
  x: number;
  y: number;
}

interface Ripple {
  id: number;
  x: number;
  y: number;
  button: string;
}

interface ActivitySimulatorProps {
  running: boolean;
  onSetRunning: (next: boolean) => void;
  config: SimulatorConfig;
  onConfigChange: (next: SimulatorConfig) => void;
  cursor: Point;
  trail: Point[];
  activeKeyLabel: string;
  scrollOffset: number;
  events: ActivityEvent[];
  onClearEvents: () => void;
  presence: RoomPresence;
  onLocalCursorStep: (
    pos: Point,
    source: 'simulator',
    kind: 'move' | 'click' | 'scroll' | 'key',
    summary: string,
    extra?: { button?: 'left' | 'right' | 'middle'; dy?: number; key?: string }
  ) => void;
  onGoToBridge: () => void;
  onOpenPair: () => void;
  remoteRipple: Ripple | null;
  typedLine: string;
  workflows?: PreferredWorkflow[];
  activeWorkflowId?: string;
  onSelectWorkflow?: (wf: PreferredWorkflow) => void;
  onOpenSettings?: () => void;
}

interface ExcelRow {
  region: string;
  q1: number;
  q2: number;
  q3: number;
  q4: number;
  note: string;
}

const EXCEL_COLS = ['A', 'B', 'C', 'D', 'E', 'F', 'G'];
const EXCEL_HEADERS = ['Region', 'Q1', 'Q2', 'Q3', 'Q4', 'Total', 'Note'];

const INITIAL_EXCEL_ROWS: ExcelRow[] = [
  { region: 'North', q1: 48200, q2: 51400, q3: 49800, q4: 56300, note: 'Baseline' },
  { region: 'South', q1: 39500, q2: 42100, q3: 44900, q4: 48700, note: 'Checked' },
  { region: 'East', q1: 61200, q2: 64800, q3: 62300, q4: 69100, note: 'Pending' },
  { region: 'West', q1: 52800, q2: 55900, q3: 57400, q4: 61200, note: 'Verified' },
];

const EXTRA_REGIONS = [
  'Midwest', 'Coastal', 'Central', 'Highland', 'Metro',
  'Harbor', 'Summit', 'Valley', 'Mesa', 'Delta', 'Bay', 'Ridge',
];

const REVIEW_NOTES = [
  'Verified OK', 'Adjusted Q2', 'Rechecked sum', 'Updated est.',
  'Audit passed', 'Fixed variance', 'Q4 forecast', 'Confirmed',
];

function fmtMoney(n: number): string {
  return '$' + Math.round(n).toLocaleString('en-US');
}

function randInt(min: number, max: number): number {
  return Math.floor(Math.random() * (max - min + 1)) + min;
}

const PS_SAMPLES = [
  'Get-Date -Format "HH:mm:ss" | Out-Host',
  'Get-Process | Sort-Object CPU -Desc | Select -First 3 Name',
  'Test-Connection -Count 1 localhost | Select ResponseTime',
  'Get-ChildItem *.xlsx | Select-Object Name, LastWriteTime',
];

function formatClock(ts: number): string {
  const d = new Date(ts);
  return d.toLocaleTimeString([], { hour12: false, hour: '2-digit', minute: '2-digit', second: '2-digit' });
}

function isWithinWorkHours(start: string, end: string): boolean {
  const [sh, sm] = start.split(':').map(Number);
  const [eh, em] = end.split(':').map(Number);
  if ([sh, sm, eh, em].some((n) => Number.isNaN(n))) return true;
  const now = new Date();
  const curMin = now.getHours() * 60 + now.getMinutes();
  const startMin = sh * 60 + sm;
  const endMin = eh * 60 + em;
  if (startMin <= endMin) {
    return curMin >= startMin && curMin <= endMin;
  }
  return curMin >= startMin || curMin <= endMin;
}

export function ActivitySimulator({
  running,
  onSetRunning,
  config,
  onConfigChange,
  cursor,
  trail,
  activeKeyLabel,
  scrollOffset,
  events,
  onClearEvents,
  presence,
  onLocalCursorStep,
  onGoToBridge,
  onOpenPair,
  remoteRipple,
  typedLine,
  workflows = [],
  activeWorkflowId,
  onSelectWorkflow,
  onOpenSettings,
}: ActivitySimulatorProps) {
  const [elapsedSec, setElapsedSec] = useState(0);
  const [copiedPs, setCopiedPs] = useState(false);
  const [excelRows, setExcelRows] = useState<ExcelRow[]>(INITIAL_EXCEL_ROWS);
  const [activeCell, setActiveCell] = useState<{ r: number; c: number }>({ r: 1, c: 2 });
  const [editingText, setEditingText] = useState<string | null>(null);
  const [lastEditTag, setLastEditTag] = useState<string>('');
  const [psDraftCmd, setPsDraftCmd] = useState<string>('');
  const [onScheduledBreak, setOnScheduledBreak] = useState(false);
  const [outsideHours, setOutsideHours] = useState(false);
  const [readingNow, setReadingNow] = useState(false);
  const [deadZoneNow, setDeadZoneNow] = useState(false);
  const [playlistIndex, setPlaylistIndex] = useState(0);
  const [playlistStepSecLeft, setPlaylistStepSecLeft] = useState(0);
  const [queuePass, setQueuePass] = useState(1);
  const [showPresetPicker, setShowPresetPicker] = useState(false);
  const [queueTargetHours, setQueueTargetHours] = useState<number>(() => {
    try {
      const saved = Number(localStorage.getItem('joker_queue_hours_v1'));
      return Number.isFinite(saved) && saved >= 0 ? saved : 0;
    } catch {
      return 0;
    }
  });
  const [consoleColorIdx, setConsoleColorIdx] = useState(0);
  const [wakeLockOn, setWakeLockOn] = useState(false);
  const [psLines, setPsLines] = useState<string[]>([
    'Microsoft Windows Command Prompt / PowerShell',
    'color 0A  ·  Human character-by-character preview ready.',
  ]);
  const [simRipple, setSimRipple] = useState<Ripple | null>(null);
  const wakeLockRef = useRef<{ release: () => Promise<void> } | null>(null);
  const consoleColorRef = useRef(0);
  const excelRowsRef = useRef<ExcelRow[]>(INITIAL_EXCEL_ROWS);
  const actionCounterRef = useRef(0);

  const cursorRef = useRef(cursor);
  const configRef = useRef(config);
  const rafRef = useRef<number | null>(null);
  const nextTimerRef = useRef<number | null>(null);
  const rippleIdRef = useRef(1);
  const breakStateRef = useRef<{ elapsedActive: number; breakLeft: number }>({
    elapsedActive: 0,
    breakLeft: 0,
  });
  const playlistRef = useRef<{ idx: number; secLeft: number; pass: number }>({ idx: 0, secLeft: 0, pass: 1 });
  const queueHoursRef = useRef(queueTargetHours);
  const elapsedRef = useRef(0);

  useEffect(() => {
    return () => {
      if (wakeLockRef.current) {
        wakeLockRef.current.release().catch(() => {});
        wakeLockRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    queueHoursRef.current = queueTargetHours;
    try {
      localStorage.setItem('joker_queue_hours_v1', String(queueTargetHours));
    } catch {
      // ignore storage errors
    }
  }, [queueTargetHours]);

  useEffect(() => {
    excelRowsRef.current = excelRows;
  }, [excelRows]);

  useEffect(() => {
    cursorRef.current = cursor;
  }, [cursor]);

  useEffect(() => {
    configRef.current = config;
  }, [config]);

  const triggerRipple = useCallback((x: number, y: number, button: string) => {
    const id = rippleIdRef.current++;
    setSimRipple({ id, x, y, button });
    window.setTimeout(() => {
      setSimRipple((prev) => (prev?.id === id ? null : prev));
    }, 520);
  }, []);

  const animateBezierMove = useCallback(
    (target: Point, onDone?: () => void) => {
      const start = { ...cursorRef.current };
      const cfg = configRef.current;

      if (!cfg.naturalCurves) {
        onLocalCursorStep(target, 'simulator', 'move', `Moved to (${Math.round(target.x * 100)}%, ${Math.round(target.y * 100)}%)`);
        onDone?.();
        return;
      }

      const dx = target.x - start.x;
      const dy = target.y - start.y;
      const dist = Math.hypot(dx, dy);
      const perpX = dist > 0.001 ? -dy / dist : 0;
      const perpY = dist > 0.001 ? dx / dist : 0;
      const curveSign = Math.random() < 0.5 ? 1 : -1;
      const arc = Math.min(0.16, Math.max(0.03, dist * (0.2 + Math.random() * 0.25)));

      const c1 = {
        x: Math.max(0.04, Math.min(0.96, start.x + dx * 0.28 + perpX * curveSign * arc + (Math.random() - 0.5) * 0.03)),
        y: Math.max(0.05, Math.min(0.95, start.y + dy * 0.28 + perpY * curveSign * arc + (Math.random() - 0.5) * 0.03)),
      };
      const c2 = {
        x: Math.max(0.04, Math.min(0.96, start.x + dx * 0.72 + perpX * curveSign * arc * 0.5 + (Math.random() - 0.5) * 0.025)),
        y: Math.max(0.05, Math.min(0.95, start.y + dy * 0.72 + perpY * curveSign * arc * 0.5 + (Math.random() - 0.5) * 0.025)),
      };

      const doOvershoot = dist > 0.08 && Math.random() < 0.42;
      const overshootMag = doOvershoot ? 0.012 + Math.random() * 0.018 : 0;
      const endPoint = doOvershoot
        ? {
            x: Math.max(0.03, Math.min(0.97, target.x + (dx / dist) * overshootMag)),
            y: Math.max(0.04, Math.min(0.96, target.y + (dy / dist) * overshootMag)),
          }
        : target;

      const durationMs = 420 + Math.random() * 520 + dist * 220;
      const settleMs = doOvershoot ? 110 + Math.random() * 90 : 0;
      const startedAt = performance.now();

      const step = (now: number) => {
        const elapsed = now - startedAt;
        if (elapsed < durationMs) {
          const rawT = Math.min(1, elapsed / durationMs);
          // Smoothstep ease-in / ease-out cubic
          const t = rawT * rawT * (3 - 2 * rawT);
          const u = 1 - t;
          const jitterAmp = rawT > 0.1 && rawT < 0.9 ? 0.0018 : 0;
          const x =
            u * u * u * start.x +
            3 * u * u * t * c1.x +
            3 * u * t * t * c2.x +
            t * t * t * endPoint.x +
            (Math.random() - 0.5) * jitterAmp;
          const y =
            u * u * u * start.y +
            3 * u * u * t * c1.y +
            3 * u * t * t * c2.y +
            t * t * t * endPoint.y +
            (Math.random() - 0.5) * jitterAmp;
          onLocalCursorStep({ x, y }, 'simulator', 'move', '');
          rafRef.current = requestAnimationFrame(step);
        } else if (doOvershoot && elapsed < durationMs + settleMs) {
          const st = Math.min(1, (elapsed - durationMs) / settleMs);
          const e = 1 - Math.pow(1 - st, 2);
          const x = endPoint.x + (target.x - endPoint.x) * e;
          const y = endPoint.y + (target.y - endPoint.y) * e;
          onLocalCursorStep({ x, y }, 'simulator', 'move', '');
          rafRef.current = requestAnimationFrame(step);
        } else {
          onLocalCursorStep(
            target,
            'simulator',
            'move',
            `Bezier glide${doOvershoot ? ' (overshoot)' : ''} to (${Math.round(target.x * 100)}%, ${Math.round(target.y * 100)}%)`
          );
          onDone?.();
        }
      };

      rafRef.current = requestAnimationFrame(step);
    },
    [onLocalCursorStep]
  );

  // Elapsed timer + schedule break monitor + playlist rotator
  useEffect(() => {
    if (!running) {
      setOnScheduledBreak(false);
      setOutsideHours(false);
      setReadingNow(false);
      setDeadZoneNow(false);
      setPlaylistIndex(0);
      setPlaylistStepSecLeft(0);
      setQueuePass(1);
      breakStateRef.current = { elapsedActive: 0, breakLeft: 0 };
      playlistRef.current = { idx: 0, secLeft: 0, pass: 1 };
      return;
    }

    if (configRef.current.playlistEnabled && configRef.current.playlist.length > 0) {
      const firstSec = Math.max(1, configRef.current.playlist[0].minutes) * 60;
      playlistRef.current = { idx: 0, secLeft: firstSec, pass: 1 };
      setPlaylistIndex(0);
      setPlaylistStepSecLeft(firstSec);
      setQueuePass(1);
    }

    const id = window.setInterval(() => {
      const cfg = configRef.current;

      if (cfg.scheduleEnabled) {
        const inside = isWithinWorkHours(cfg.workStart, cfg.workEnd);
        setOutsideHours(!inside);
        if (!inside) return;

        if (breakStateRef.current.breakLeft > 0) {
          breakStateRef.current.breakLeft -= 1;
          setOnScheduledBreak(breakStateRef.current.breakLeft > 0);
          return;
        }

        if (cfg.breakEveryMin > 0 && cfg.breakLengthMin > 0) {
          breakStateRef.current.elapsedActive += 1;
          if (breakStateRef.current.elapsedActive >= cfg.breakEveryMin * 60) {
            breakStateRef.current.elapsedActive = 0;
            breakStateRef.current.breakLeft = cfg.breakLengthMin * 60;
            setOnScheduledBreak(true);
            return;
          }
        }
      } else {
        setOutsideHours(false);
        setOnScheduledBreak(false);
      }

      if (cfg.playlistEnabled && cfg.playlist.length > 0) {
        if (playlistRef.current.secLeft <= 1) {
          const isEndOfPass = playlistRef.current.idx >= cfg.playlist.length - 1;
          if (isEndOfPass && queueHoursRef.current === 0) {
            onSetRunning(false);
            return;
          }
          const nextIdx = (playlistRef.current.idx + 1) % cfg.playlist.length;
          const nextPass = isEndOfPass ? playlistRef.current.pass + 1 : playlistRef.current.pass;
          const nextSec = Math.max(1, cfg.playlist[nextIdx].minutes) * 60;
          playlistRef.current = { idx: nextIdx, secLeft: nextSec, pass: nextPass };
          setPlaylistIndex(nextIdx);
          setPlaylistStepSecLeft(nextSec);
          setQueuePass(nextPass);
        } else {
          playlistRef.current.secLeft -= 1;
          setPlaylistStepSecLeft(playlistRef.current.secLeft);
        }
      }

      const nextElapsed = elapsedRef.current + 1;
      elapsedRef.current = nextElapsed;
      setElapsedSec(nextElapsed);
      const limitMinutes =
        cfg.playlistEnabled && queueHoursRef.current > 0
          ? queueHoursRef.current * 60
          : cfg.durationMinutes;
      if (limitMinutes > 0 && nextElapsed >= limitMinutes * 60) {
        onSetRunning(false);
      }
    }, 1000);
    return () => window.clearInterval(id);
  }, [running, onSetRunning]);

  const activePlaylistStep: PlaylistStep | null =
    config.playlistEnabled && config.playlist.length > 0
      ? config.playlist[playlistIndex % config.playlist.length]
      : null;

  const effectiveMode = activePlaylistStep ? activePlaylistStep.mode : config.mode;
  const isPlaylistIdle = activePlaylistStep?.mode === 'idle';

  // Main simulation loop with true character-by-character typing & live Excel edits
  useEffect(() => {
    if (!running || onScheduledBreak || outsideHours || isPlaylistIdle) {
      if (nextTimerRef.current !== null) window.clearTimeout(nextTimerRef.current);
      if (rafRef.current !== null) cancelAnimationFrame(rafRef.current);
      setEditingText(null);
      setPsDraftCmd('');
      return;
    }

    let cancelled = false;

    const sleep = (ms: number) =>
      new Promise<void>((resolve) => {
        nextTimerRef.current = window.setTimeout(resolve, ms);
      });

    const charDelay = (ch: string, burstLeft: number) => {
      const wpm = Math.max(20, Math.min(120, configRef.current.typingWpm || 52));
      const scale = 52 / wpm;
      // Burst pacing: tight 80-160ms keystrokes scaled by WPM
      let d = (80 + Math.random() * 80) * scale;
      if (burstLeft <= 0) d += 140 + Math.random() * 240;
      if (ch === ' ' || ch === '=' || ch === '-' || ch === '|') d += 95 + Math.random() * 165;
      else if (ch === ',' || ch === ';' || ch === ':') d += 160 + Math.random() * 220;
      else if (ch === '.' || ch === '?' || ch === '!') d += 320 + Math.random() * 480;
      else if (Math.random() < 0.03) d += 380 + Math.random() * 460;
      return Math.max(45, Math.round(d));
    };

    const typeIntoCallback = async (
      startValue: string,
      targetValue: string,
      clearFirst: boolean,
      onUpdate: (current: string) => void
    ) => {
      let buf = startValue;
      if (clearFirst && buf.length > 0) {
        onUpdate(buf);
        await sleep(220);
        while (buf.length > 0 && !cancelled) {
          buf = buf.slice(0, -1);
          onUpdate(buf);
          await sleep(55 + Math.random() * 65);
        }
        await sleep(160);
      }

      let burstLeft = randInt(3, 7);
      for (let i = 0; i < targetValue.length; i++) {
        if (cancelled) return;
        const ch = targetValue[i];
        buf += ch;
        onUpdate(buf);
        burstLeft -= 1;
        await sleep(charDelay(ch, burstLeft));
        if (burstLeft <= 0) burstLeft = randInt(3, 7);
      }
    };

    const moveToPoint = (target: Point) =>
      new Promise<void>((resolve) => {
        animateBezierMove(target, resolve);
      });

    const runExcelEditStep = async () => {
      const rows = excelRowsRef.current;
      actionCounterRef.current += 1;
      const shouldAddNewRow = rows.length < 8 && actionCounterRef.current % 3 === 0;

      if (shouldAddNewRow) {
        const used = new Set(rows.map((r) => r.region));
        const pool = EXTRA_REGIONS.filter((r) => !used.has(r));
        const region = pool.length > 0 ? pool[randInt(0, pool.length - 1)] : `Branch ${rows.length + 1}`;
        const q1 = randInt(290, 680) * 100;
        const q2 = randInt(310, 710) * 100;
        const q3 = randInt(300, 730) * 100;
        const q4 = randInt(340, 780) * 100;
        const note = REVIEW_NOTES[randInt(0, REVIEW_NOTES.length - 1)];
        const newIdx = rows.length;

        const nextRows: ExcelRow[] = [...rows, { region: '', q1: 0, q2: 0, q3: 0, q4: 0, note: '' }];
        excelRowsRef.current = nextRows;
        setExcelRows(nextRows);

        const cells: Array<{ c: number; text: string; apply: (row: ExcelRow) => ExcelRow }> = [
          { c: 0, text: region, apply: (row) => ({ ...row, region }) },
          { c: 1, text: String(q1), apply: (row) => ({ ...row, q1 }) },
          { c: 2, text: String(q2), apply: (row) => ({ ...row, q2 }) },
          { c: 3, text: String(q3), apply: (row) => ({ ...row, q3 }) },
          { c: 4, text: String(q4), apply: (row) => ({ ...row, q4 }) },
          { c: 6, text: note, apply: (row) => ({ ...row, note }) },
        ];

        setLastEditTag(`Adding row ${newIdx + 2} (${region})...`);
        for (const step of cells) {
          if (cancelled) return;
          const tx = 0.14 + (step.c / 7) * 0.72;
          const ty = Math.min(0.82, 0.28 + (newIdx / 8) * 0.48);
          await moveToPoint({ x: tx, y: ty });
          if (cancelled) return;
          setActiveCell({ r: newIdx + 1, c: step.c });
          triggerRipple(tx, ty, 'left');
          setEditingText('');
          await typeIntoCallback('', step.text, false, (val) => setEditingText(val));
          if (cancelled) return;
          const updatedRows = excelRowsRef.current.map((row, i) => (i === newIdx ? step.apply(row) : row));
          excelRowsRef.current = updatedRows;
          setExcelRows(updatedRows);
          setEditingText(null);
          await sleep(180 + Math.random() * 240);
        }

        onLocalCursorStep(
          cursorRef.current,
          'simulator',
          'key',
          `Added new row ${newIdx + 2}: ${region} (Q1 ${fmtMoney(q1)}–Q4 ${fmtMoney(q4)})`,
          { key: 'Enter' }
        );
        setLastEditTag(`Added ${region} · =SUM updated`);
        return;
      }

      // Edit & correct an existing numeric value or review note character-by-character
      const targetRowIdx = randInt(0, Math.max(0, rows.length - 1));
      const editNote = Math.random() < 0.28;
      const targetColIdx = editNote ? 6 : randInt(1, 4);
      const row = rows[targetRowIdx];
      const cellRef = `${EXCEL_COLS[targetColIdx]}${targetRowIdx + 2}`;
      const tx = 0.15 + (targetColIdx / 7) * 0.7;
      const ty = Math.min(0.8, 0.27 + (targetRowIdx / Math.max(5, rows.length)) * 0.46);

      await moveToPoint({ x: tx, y: ty });
      if (cancelled) return;

      setActiveCell({ r: targetRowIdx + 1, c: targetColIdx });
      triggerRipple(tx, ty, 'left');
      onLocalCursorStep({ x: tx, y: ty }, 'simulator', 'click', `Editing cell ${cellRef}`, { button: 'left' });

      if (editNote) {
        const oldText = row.note;
        const newNote = REVIEW_NOTES[randInt(0, REVIEW_NOTES.length - 1)];
        setLastEditTag(`Rewriting ${cellRef}...`);
        await typeIntoCallback(oldText, newNote, true, (val) => setEditingText(val));
        if (cancelled) return;
        setExcelRows((prev) =>
          prev.map((r, i) => (i === targetRowIdx ? { ...r, note: newNote } : r))
        );
        setEditingText(null);
        onLocalCursorStep({ x: tx, y: ty }, 'simulator', 'key', `Updated note ${cellRef}: "${newNote}"`, { key: 'Enter' });
        setLastEditTag(`Updated ${cellRef}`);
      } else {
        const keys = ['q1', 'q2', 'q3', 'q4'] as const;
        const field = keys[targetColIdx - 1];
        const oldNum = row[field];
        const delta = randInt(-24, 34) * 100;
        const newNum = Math.max(18000, oldNum + (delta === 0 ? 1200 : delta));

        setLastEditTag(`Correcting ${cellRef} (${fmtMoney(oldNum)} → ${fmtMoney(newNum)})`);
        await typeIntoCallback(String(oldNum), String(newNum), true, (val) => setEditingText(val));
        if (cancelled) return;
        setExcelRows((prev) =>
          prev.map((r, i) => (i === targetRowIdx ? { ...r, [field]: newNum } : r))
        );
        setEditingText(null);
        onLocalCursorStep(
          { x: tx, y: ty },
          'simulator',
          'key',
          `Edited ${cellRef}: ${fmtMoney(oldNum)} → ${fmtMoney(newNum)}`,
          { key: 'Enter' }
        );
        setLastEditTag(`Saved ${cellRef} · =SUM updated`);
      }
    };

    const runPowerShellTypingStep = async (cfg: SimulatorConfig) => {
      if (cfg.consoleColors) {
        consoleColorRef.current = (consoleColorRef.current + 1) % CMD_COLOR_THEMES.length;
        setConsoleColorIdx(consoleColorRef.current);
      }
      const nextTheme = CMD_COLOR_THEMES[consoleColorRef.current];
      const entry = cfg.runBasicCommands
        ? SAFE_CONSOLE_COMMANDS[randInt(0, SAFE_CONSOLE_COMMANDS.length - 1)]
        : { cmd: PS_SAMPLES[randInt(0, PS_SAMPLES.length - 1)], output: ['Command completed cleanly.'] };

      const fullCmd = cfg.consoleColors ? `color ${nextTheme.code} && ${entry.cmd}` : entry.cmd;
      setPsDraftCmd('');
      await typeIntoCallback('', fullCmd, false, (val) => setPsDraftCmd(val));
      if (cancelled) return;
      await sleep(240 + Math.random() * 280);
      if (cancelled) return;
      setPsDraftCmd('');
      setPsLines((prev) => [...prev.slice(-4), `C:\\Workspace> ${fullCmd}`, ...entry.output.slice(0, 2)]);
      onLocalCursorStep(
        cursorRef.current,
        'simulator',
        'key',
        `Typed & ran: ${entry.cmd}`,
        { key: 'Enter' }
      );
    };

    const runCycle = async () => {
      while (!cancelled) {
        const cfg = configRef.current;
        const modeNow =
          cfg.playlistEnabled && cfg.playlist.length > 0
            ? cfg.playlist[playlistRef.current.idx % cfg.playlist.length].mode
            : cfg.mode;

        if (modeNow === 'idle') {
          await sleep(1500);
          continue;
        }

        if (modeNow === 'excel') {
          await runExcelEditStep();
        } else if (modeNow === 'powershell') {
          const tx = 0.25 + Math.random() * 0.5;
          const ty = 0.35 + Math.random() * 0.4;
          await moveToPoint({ x: tx, y: ty });
          if (cancelled) return;
          await runPowerShellTypingStep(cfg);
        } else {
          const radiusFactor = Math.max(0.06, Math.min(0.45, cfg.moveRadius / 380));
          const cur = cursorRef.current;
          const tx = Math.max(0.1, Math.min(0.9, cur.x + (Math.random() * 2 - 1) * radiusFactor));
          const ty = Math.max(0.12, Math.min(0.88, cur.y + (Math.random() * 2 - 1) * radiusFactor * 0.85));
          await moveToPoint({ x: tx, y: ty });
          if (cancelled) return;
          if (cfg.includeClicks && Math.random() < 0.45) {
            triggerRipple(tx, ty, 'left');
            onLocalCursorStep({ x: tx, y: ty }, 'simulator', 'click', 'Left click at cursor', { button: 'left' });
          }
          if (cfg.includeKeystrokes && Math.random() < 0.65) {
            onLocalCursorStep({ x: tx, y: ty }, 'simulator', 'key', `Sent keystroke ${cfg.keystrokeChoice}`, {
              key: cfg.keystrokeChoice,
            });
          }
        }

        if (cancelled) return;

        // Variable scroll bursts (3-5 ticks down -> reading pause -> occasional 1-2 ticks back up)
        if (cfg.readingPauses && Math.random() < 0.34) {
          const downTicks = randInt(3, 5);
          setReadingNow(true);
          onLocalCursorStep(cursorRef.current, 'simulator', 'scroll', `Scroll burst down (${downTicks} ticks)`, { dy: downTicks * 28 });
          for (let t = 0; t < downTicks; t++) {
            await sleep(140 + Math.random() * 160);
            if (cancelled) return;
          }
          await sleep(4200 + Math.random() * 5800);
          if (cancelled) return;
          if (Math.random() < 0.62) {
            const upTicks = randInt(1, 2);
            onLocalCursorStep(cursorRef.current, 'simulator', 'scroll', `Re-reading scroll back (${upTicks} ticks)`, { dy: -upTicks * 28 });
            await sleep(1600 + Math.random() * 2000);
            if (cancelled) return;
          }
          setReadingNow(false);
        } else if (cfg.readingPauses && actionCounterRef.current > 2 && Math.random() < 0.16) {
          // Dead-zone resting (preview uses 8-15s; Android APK uses 15-90s completely still)
          const restMs = randInt(8000, 15000);
          setDeadZoneNow(true);
          onLocalCursorStep(cursorRef.current, 'simulator', 'move', `Dead-zone rest (${Math.round(restMs / 1000)}s cursor still)`);
          await sleep(restMs);
          if (cancelled) return;
          setDeadZoneNow(false);
        } else if (cfg.includeScroll && Math.random() < 0.35) {
          const dy = Math.random() < 0.5 ? 60 : -60;
          onLocalCursorStep(cursorRef.current, 'simulator', 'scroll', dy > 0 ? 'Scrolled down' : 'Scrolled up', { dy });
        }

        const minMs = Math.max(600, cfg.intervalMinSec * 1000);
        const maxMs = Math.max(minMs, cfg.intervalMaxSec * 1000);
        await sleep(minMs + Math.random() * (maxMs - minMs));
      }
    };

    runCycle();

    return () => {
      cancelled = true;
      if (nextTimerRef.current !== null) window.clearTimeout(nextTimerRef.current);
      if (rafRef.current !== null) cancelAnimationFrame(rafRef.current);
    };
  }, [
    running,
    onScheduledBreak,
    outsideHours,
    isPlaylistIdle,
    animateBezierMove,
    onLocalCursorStep,
    triggerRipple,
  ]);

  const handleToggleRun = () => {
    if (running) {
      onSetRunning(false);
    } else {
      elapsedRef.current = 0;
      setElapsedSec(0);
      onSetRunning(true);
    }
  };

  const applyModePreset = (mode: SimulatorConfig['mode']) => {
    if (mode === 'excel') {
      onConfigChange({
        ...config,
        mode,
        playlistEnabled: false,
        intervalMinSec: 2,
        intervalMaxSec: 6,
        moveRadius: 120,
        keystrokeChoice: 'ArrowCycle',
        includeScroll: true,
        includeClicks: true,
        includeKeystrokes: true,
      });
    } else if (mode === 'powershell') {
      onConfigChange({
        ...config,
        mode,
        playlistEnabled: false,
        intervalMinSec: 3,
        intervalMaxSec: 8,
        moveRadius: 85,
        keystrokeChoice: 'F15',
        includeScroll: true,
        includeClicks: false,
        includeKeystrokes: true,
      });
    } else if (mode === 'subtle') {
      onConfigChange({
        ...config,
        mode,
        playlistEnabled: false,
        intervalMinSec: 5,
        intervalMaxSec: 12,
        moveRadius: 42,
        keystrokeChoice: 'F15',
        includeScroll: false,
        includeClicks: false,
        includeKeystrokes: true,
      });
    } else {
      onConfigChange({
        ...config,
        mode,
        playlistEnabled: false,
        intervalMinSec: 2,
        intervalMaxSec: 5,
        moveRadius: 110,
        keystrokeChoice: 'F15',
        includeScroll: true,
        includeClicks: true,
        includeKeystrokes: true,
      });
    }
  };

  const handleCopyPs = async () => {
    const code = generateDynamicPowerShellScript(config);
    try {
      await navigator.clipboard.writeText(code);
      setCopiedPs(true);
      window.setTimeout(() => setCopiedPs(false), 1800);
    } catch {
      // ignore
    }
  };

  const handleDownloadPs = () => {
    const code = generateDynamicPowerShellScript(config);
    const blob = new Blob([code], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `Joker-${config.mode}.ps1`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const formatDuration = (sec: number) => {
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  };

  const activeRipple = remoteRipple || simRipple;
  const polylinePoints = trail
    .map((p) => `${(p.x * 1000).toFixed(1)},${(p.y * 560).toFixed(1)}`)
    .join(' ');

  const statusText = !running
    ? 'Ready'
    : outsideHours
      ? 'Paused (outside work hours)'
      : onScheduledBreak
        ? 'On scheduled break'
        : isPlaylistIdle
          ? `Playlist idle · ${formatDuration(playlistStepSecLeft)}`
          : deadZoneNow
            ? 'Dead-zone rest (cursor still)'
            : readingNow
              ? 'Reading pause (scroll burst)'
              : activePlaylistStep
                ? `Playlist: ${activePlaylistStep.mode} · ${formatDuration(playlistStepSecLeft)}`
                : `Running · ${formatDuration(elapsedSec)}`;

  const handleAddPlaylistStep = () => {
    const newStep: PlaylistStep = {
      id: `step-${Date.now()}`,
      mode: 'excel',
      minutes: 5,
    };
    onConfigChange({ ...config, playlist: [...config.playlist, newStep] });
  };

  const handleUpdateStep = (id: string, patch: Partial<PlaylistStep>) => {
    onConfigChange({
      ...config,
      playlist: config.playlist.map((s) => (s.id === id ? { ...s, ...patch } : s)),
    });
  };

  const handleRemoveStep = (id: string) => {
    if (config.playlist.length <= 1) return;
    onConfigChange({
      ...config,
      playlist: config.playlist.filter((s) => s.id !== id),
    });
  };

  const handleMoveStep = (index: number, delta: -1 | 1) => {
    const target = index + delta;
    if (target < 0 || target >= config.playlist.length) return;
    const copy = [...config.playlist];
    const [item] = copy.splice(index, 1);
    copy.splice(target, 0, item);
    onConfigChange({ ...config, playlist: copy });
  };

  const handleSkipQueueStep = () => {
    if (!running || !config.playlistEnabled || config.playlist.length === 0) return;
    const nextIdx = (playlistRef.current.idx + 1) % config.playlist.length;
    const nextPass = nextIdx === 0 ? playlistRef.current.pass + 1 : playlistRef.current.pass;
    const nextSec = Math.max(1, config.playlist[nextIdx].minutes) * 60;
    playlistRef.current = { idx: nextIdx, secLeft: nextSec, pass: nextPass };
    setPlaylistIndex(nextIdx);
    setPlaylistStepSecLeft(nextSec);
    setQueuePass(nextPass);
  };

  const handleFill20Presets = (shuffle: boolean) => {
    const pool = shuffle
      ? [...QUEUE_PRESETS].sort(() => Math.random() - 0.5)
      : QUEUE_PRESETS;
    const chosen = pool.slice(0, 20).map(presetToPlaylistStep);
    onConfigChange({ ...config, playlistEnabled: true, playlist: chosen });
  };

  const totalQueueMinutes = config.playlist.reduce((acc, s) => acc + s.minutes, 0);

  return (
    <div className="mx-auto w-full max-w-[1280px] px-4 py-8 sm:px-6 lg:px-8">
      {/* Page Header */}
      <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-slate-900 sm:text-3xl dark:text-slate-100">
            Human activity simulator
          </h1>
          <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
            Preview natural mouse curves, paced keystrokes, and live phone remote control — or export straight to Windows PowerShell.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3 text-xs text-slate-600 dark:text-slate-400">
          <span className="inline-flex items-center gap-1.5">
            {running && !outsideHours && !onScheduledBreak && (
              <span className="h-2 w-2 rounded-full bg-teal-600 dark:bg-teal-400" aria-hidden="true" />
            )}
            {statusText}
          </span>
          <span aria-hidden="true">·</span>
          <span>
            {presence.phones > 0 ? `${presence.phones} phone paired` : 'No phone paired'}
          </span>
          {presence.phones === 0 && (
            <button
              type="button"
              onClick={onOpenPair}
              className="font-medium text-teal-700 underline-offset-4 hover:underline dark:text-teal-400"
            >
              Pair
            </button>
          )}
          <span aria-hidden="true">·</span>
          <span>
            {presence.bridges > 0 ? 'Windows bridge connected' : 'Browser preview mode'}
          </span>
        </div>
      </div>

      {/* Preferred Workflows Quick Picker */}
      {workflows.length > 0 && (
        <section className="mb-6">
          <div className="mb-2.5 flex items-center justify-between gap-2">
            <h2 className="text-sm font-semibold text-slate-900 dark:text-white">
              Preferred workflows
            </h2>
            {onOpenSettings && (
              <button
                type="button"
                onClick={onOpenSettings}
                className="jk-accent-text text-xs font-semibold hover:underline"
              >
                + Edit or add in Settings
              </button>
            )}
          </div>
          <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-4">
            {workflows.map((wf) => {
              const selected = wf.id === activeWorkflowId;
              return (
                <button
                  key={wf.id}
                  type="button"
                  onClick={() => onSelectWorkflow?.(wf)}
                  className={`flex min-h-[68px] flex-col items-start justify-center rounded-xl border p-3 text-left transition-colors ${
                    selected
                      ? 'bg-white shadow-sm dark:bg-[#1B243B]'
                      : 'border-slate-200 bg-white hover:bg-slate-50 dark:border-slate-800 dark:bg-[#131A2D] dark:hover:bg-[#1B243B]'
                  }`}
                  style={selected ? { borderColor: wf.colorHex, borderWidth: 2 } : undefined}
                >
                  <div className="flex w-full items-center gap-2">
                    <span
                      className="h-2.5 w-2.5 shrink-0 rounded-full"
                      style={{ backgroundColor: wf.colorHex }}
                    />
                    <span className="truncate text-xs font-bold text-slate-900 dark:text-white">
                      {wf.name}
                    </span>
                  </div>
                  <span className="mt-1 pl-[18px] text-[11px] text-slate-500 tabular-nums dark:text-slate-400">
                    {wf.typingWpm} WPM · {wf.intervalMinSec}–{wf.intervalMaxSec}s
                  </span>
                </button>
              );
            })}
          </div>
        </section>
      )}

      {/* Main Split: Live Stage + Controls */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-[minmax(0,1fr)_350px] lg:items-start">
        <div className="flex flex-col gap-4">
          <div className="relative overflow-hidden rounded-2xl border border-slate-800 bg-[#0B1220] shadow-sm">
            <div className="flex items-center justify-between border-b border-slate-800/80 px-4 py-2.5 text-xs text-slate-400">
              <div className="flex items-center gap-2 font-mono tabular-nums">
                <span>X {Math.round(cursor.x * 1920)}</span>
                <span aria-hidden="true">/</span>
                <span>Y {Math.round(cursor.y * 1080)}</span>
                <span aria-hidden="true">·</span>
                <span>Scroll {scrollOffset > 0 ? `+${scrollOffset}` : scrollOffset}</span>
              </div>
              <div className="flex items-center gap-3">
                {activeKeyLabel && (
                  <span className="font-mono text-teal-300">Key: {activeKeyLabel}</span>
                )}
                <span className="hidden sm:inline">
                  {effectiveMode === 'excel'
                    ? 'Excel Grid Preview'
                    : effectiveMode === 'powershell'
                      ? 'PowerShell Console Preview'
                      : effectiveMode === 'idle'
                        ? 'Idle Pause Phase'
                        : 'Desktop Trackpad Stage'}
                </span>
              </div>
            </div>

            <div className="relative aspect-[16/9] w-full select-none overflow-hidden">
              <div
                className="pointer-events-none absolute inset-0 opacity-25"
                style={{
                  backgroundImage:
                    'radial-gradient(rgba(148,163,184,0.45) 1px, transparent 1px)',
                  backgroundSize: '28px 28px',
                }}
              />

              {effectiveMode === 'excel' && (() => {
                const totals = excelRows.reduce(
                  (acc, row) => ({
                    q1: acc.q1 + row.q1,
                    q2: acc.q2 + row.q2,
                    q3: acc.q3 + row.q3,
                    q4: acc.q4 + row.q4,
                  }),
                  { q1: 0, q2: 0, q3: 0, q4: 0 }
                );
                const grandTotal = totals.q1 + totals.q2 + totals.q3 + totals.q4;
                const activeRowObj = excelRows[activeCell.r - 1];
                const cellRefName = `${EXCEL_COLS[activeCell.c] || 'A'}${activeCell.r + 1}`;
                const formulaBarText =
                  editingText !== null
                    ? editingText
                    : activeCell.c === 5 && activeRowObj
                      ? `=SUM(B${activeCell.r + 1}:E${activeCell.r + 1})`
                      : activeRowObj
                        ? String(
                            [
                              activeRowObj.region,
                              activeRowObj.q1,
                              activeRowObj.q2,
                              activeRowObj.q3,
                              activeRowObj.q4,
                              activeRowObj.q1 + activeRowObj.q2 + activeRowObj.q3 + activeRowObj.q4,
                              activeRowObj.note,
                            ][activeCell.c] ?? ''
                          )
                        : '';

                return (
                  <div className="pointer-events-none absolute inset-4 flex flex-col overflow-hidden rounded-lg border border-slate-700/70 bg-slate-900/80 sm:inset-7">
                    {/* Live Formula Bar */}
                    <div className="flex items-center gap-2 border-b border-slate-700/80 bg-slate-950/90 px-3 py-1.5 font-mono text-[11px]">
                      <span className="w-10 shrink-0 rounded bg-slate-800 px-1.5 py-0.5 text-center text-teal-300">
                        {cellRefName}
                      </span>
                      <span className="text-slate-500">fx</span>
                      <span className="min-w-0 flex-1 truncate text-slate-100">
                        {formulaBarText}
                        {editingText !== null && (
                          <span className="ml-0.5 inline-block h-3 w-1.5 animate-pulse bg-teal-400 align-middle" />
                        )}
                      </span>
                      {lastEditTag && (
                        <span className="hidden truncate text-[10px] text-teal-300/80 md:inline">
                          {lastEditTag}
                        </span>
                      )}
                    </div>

                    <div className="grid grid-cols-[28px_1.05fr_repeat(5,1fr)_1.25fr] border-b border-slate-700/70 bg-slate-800/80 font-mono text-[10px] text-slate-400">
                      <div className="px-1 py-1" />
                      {EXCEL_COLS.map((col, ci) => (
                        <div key={col} className="border-l border-slate-700/60 px-1.5 py-1 text-center">
                          {col} · {EXCEL_HEADERS[ci].slice(0, 4)}
                        </div>
                      ))}
                    </div>

                    <div className="flex-1 overflow-hidden">
                      {excelRows.map((row, rIdx) => {
                        const rowSum = row.q1 + row.q2 + row.q3 + row.q4;
                        const cells = [
                          row.region,
                          row.q1 ? fmtMoney(row.q1) : '',
                          row.q2 ? fmtMoney(row.q2) : '',
                          row.q3 ? fmtMoney(row.q3) : '',
                          row.q4 ? fmtMoney(row.q4) : '',
                          fmtMoney(rowSum),
                          row.note,
                        ];
                        return (
                          <div
                            key={`${rIdx}-${row.region}`}
                            className="grid grid-cols-[28px_1.05fr_repeat(5,1fr)_1.25fr] border-b border-slate-800/80 font-mono text-[11px] tabular-nums"
                          >
                            <div className="bg-slate-800/40 px-1 py-1.5 text-center text-slate-500">
                              {rIdx + 2}
                            </div>
                            {cells.map((val, cIdx) => {
                              const isSelected = activeCell.r === rIdx + 1 && activeCell.c === cIdx;
                              const isTypingHere = isSelected && editingText !== null;
                              return (
                                <div
                                  key={cIdx}
                                  className={`truncate border-l border-slate-800/80 px-1.5 py-1.5 transition-colors ${
                                    isSelected
                                      ? 'bg-teal-500/20 text-teal-100 ring-1 ring-inset ring-teal-400/90'
                                      : cIdx === 5
                                        ? 'font-medium text-teal-200/90'
                                        : 'text-slate-300'
                                  } ${cIdx >= 1 && cIdx <= 5 ? 'text-right' : 'text-left'}`}
                                >
                                  {isTypingHere ? (
                                    <>
                                      {editingText}
                                      <span className="ml-0.5 inline-block h-3 w-1 bg-teal-300 align-middle" />
                                    </>
                                  ) : (
                                    val
                                  )}
                                </div>
                              );
                            })}
                          </div>
                        );
                      })}

                      {/* Live Recalculated Total Row */}
                      <div className="grid grid-cols-[28px_1.05fr_repeat(5,1fr)_1.25fr] border-b border-slate-700/70 bg-slate-800/50 font-mono text-[11px] font-semibold text-white tabular-nums">
                        <div className="px-1 py-1.5 text-center text-slate-500">Σ</div>
                        <div className="border-l border-slate-700/60 px-1.5 py-1.5">Total</div>
                        <div className="border-l border-slate-700/60 px-1.5 py-1.5 text-right">{fmtMoney(totals.q1)}</div>
                        <div className="border-l border-slate-700/60 px-1.5 py-1.5 text-right">{fmtMoney(totals.q2)}</div>
                        <div className="border-l border-slate-700/60 px-1.5 py-1.5 text-right">{fmtMoney(totals.q3)}</div>
                        <div className="border-l border-slate-700/60 px-1.5 py-1.5 text-right">{fmtMoney(totals.q4)}</div>
                        <div className="border-l border-slate-700/60 px-1.5 py-1.5 text-right text-teal-300">{fmtMoney(grandTotal)}</div>
                        <div className="border-l border-slate-700/60 px-1.5 py-1.5 text-slate-400">{excelRows.length} rows</div>
                      </div>
                    </div>
                  </div>
                );
              })()}

              {effectiveMode === 'powershell' && (() => {
                const activeColor = config.consoleColors
                  ? CMD_COLOR_THEMES[consoleColorIdx % CMD_COLOR_THEMES.length]
                  : CMD_COLOR_THEMES[3];
                const activeTyped = psDraftCmd || typedLine;
                return (
                  <div
                    className={`pointer-events-none absolute inset-5 flex flex-col justify-between rounded-lg border border-slate-700/70 p-4 font-mono text-xs transition-colors duration-300 sm:inset-8 sm:p-5 ${activeColor.bgClass} ${activeColor.textClass}`}
                  >
                    <div className="flex items-center justify-between opacity-75">
                      <span>CMD / PowerShell — Live Char-by-Char Typing</span>
                      <span>color {activeColor.code} · {config.typingWpm} WPM</span>
                    </div>
                    <div className="flex flex-col gap-1.5 overflow-hidden">
                      {psLines.slice(-6).map((line, i) => (
                        <div key={i} className="truncate">
                          {line}
                        </div>
                      ))}
                      <div className="truncate text-white">
                        C:\Workspace&gt; {activeTyped}
                        <span className="ml-0.5 inline-block h-3.5 w-1.5 animate-pulse bg-current align-middle" />
                      </div>
                    </div>
                  </div>
                );
              })()}

              {effectiveMode !== 'powershell' && typedLine && (
                <div className="pointer-events-none absolute bottom-4 left-4 right-4 rounded-lg border border-slate-700/80 bg-slate-900/90 px-3.5 py-2 font-mono text-xs text-slate-100">
                  <span className="mr-2 text-slate-400">Typed:</span>
                  {typedLine}
                </div>
              )}

              <svg
                viewBox="0 0 1000 560"
                preserveAspectRatio="none"
                className="pointer-events-none absolute inset-0 h-full w-full"
              >
                {trail.length > 1 && (
                  <polyline
                    fill="none"
                    stroke="rgba(45, 212, 191, 0.55)"
                    strokeWidth="2"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    points={polylinePoints}
                  />
                )}
              </svg>

              {activeRipple && (
                <div
                  key={activeRipple.id}
                  className="pointer-events-none absolute h-12 w-12 -translate-x-1/2 -translate-y-1/2 animate-ping rounded-full border-2 border-teal-400/80"
                  style={{
                    left: `${activeRipple.x * 100}%`,
                    top: `${activeRipple.y * 100}%`,
                  }}
                />
              )}

              <div
                className="pointer-events-none absolute z-10 transition-transform duration-75"
                style={{
                  left: `${cursor.x * 100}%`,
                  top: `${cursor.y * 100}%`,
                  transform: 'translate(-2px, -2px)',
                }}
              >
                <svg width="24" height="24" viewBox="0 0 24 24" fill="none">
                  <path
                    d="M5 3L19 11.5L12.2 13L9 19.5L5 3Z"
                    fill="#F8FAFC"
                    stroke="#0F172A"
                    strokeWidth="1.7"
                    strokeLinejoin="round"
                  />
                </svg>
              </div>
            </div>
          </div>

          {/* Primary Action Strip */}
          <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white px-4 py-3 dark:border-slate-800 dark:bg-slate-900">
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={handleToggleRun}
                className={`inline-flex h-10 items-center gap-2 rounded-xl px-5 text-sm font-semibold transition-colors whitespace-nowrap shrink-0 ${
                  running
                    ? 'bg-rose-600 text-white hover:bg-rose-700'
                    : 'jk-btn-primary'
                }`}
              >
                {running ? <Square className="h-4 w-4 fill-current" /> : <Play className="h-4 w-4 fill-current" />}
                {running ? 'Stop simulation' : 'Start simulation'}
              </button>

              <button
                type="button"
                onClick={handleCopyPs}
                className="inline-flex h-10 items-center gap-2 rounded-lg border border-slate-200 bg-white px-4 text-sm font-medium text-slate-800 transition-colors hover:bg-slate-50 whitespace-nowrap shrink-0 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
              >
                {copiedPs ? <Check className="h-4 w-4 text-teal-600 dark:text-teal-400" /> : <Copy className="h-4 w-4" />}
                {copiedPs ? 'Copied PowerShell' : 'Copy .ps1 script'}
              </button>

              <button
                type="button"
                onClick={handleDownloadPs}
                className="inline-flex h-10 items-center gap-2 rounded-lg border border-slate-200 bg-white px-4 text-sm font-medium text-slate-800 transition-colors hover:bg-slate-50 whitespace-nowrap shrink-0 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
              >
                <Download className="h-4 w-4" />
                Download .ps1
              </button>

              <button
                type="button"
                onClick={async () => {
                  const nav = navigator as Navigator & {
                    wakeLock?: {
                      request: (t: 'screen') => Promise<{
                        release: () => Promise<void>;
                        addEventListener: (e: string, cb: () => void) => void;
                      }>;
                    };
                  };
                  if (wakeLockOn && wakeLockRef.current) {
                    await wakeLockRef.current.release().catch(() => {});
                    wakeLockRef.current = null;
                    setWakeLockOn(false);
                    return;
                  }
                  try {
                    const lock = await nav.wakeLock?.request('screen');
                    if (lock) {
                      wakeLockRef.current = lock;
                      setWakeLockOn(true);
                      lock.addEventListener('release', () => {
                        setWakeLockOn(false);
                        wakeLockRef.current = null;
                      });
                    }
                  } catch {
                    // ignore
                  }
                }}
                className={`inline-flex h-10 items-center gap-1.5 rounded-lg border px-3.5 text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
                  wakeLockOn
                    ? 'border-teal-600 bg-teal-50 text-teal-800 dark:border-teal-500/60 dark:bg-teal-950/60 dark:text-teal-300'
                    : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700'
                }`}
              >
                {wakeLockOn ? 'Screen awake' : 'Keep screen on'}
              </button>
            </div>

            {presence.bridges === 0 && (
              <button
                type="button"
                onClick={onGoToBridge}
                className="text-xs font-medium text-teal-700 underline-offset-4 hover:underline whitespace-nowrap dark:text-teal-400"
              >
                Enable real Windows cursor
              </button>
            )}
          </div>

          {/* End-to-End Multi-Hour Workflow Queue (Marathon) */}
          <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <label className="flex cursor-pointer items-center gap-2.5 text-sm font-semibold text-slate-900 dark:text-slate-100">
                  <input
                    type="checkbox"
                    checked={config.playlistEnabled}
                    onChange={(e) =>
                      onConfigChange({ ...config, playlistEnabled: e.target.checked })
                    }
                    className="h-4 w-4 rounded accent-teal-700"
                  />
                  End-to-end workflow queue ({config.playlist.length} steps · {formatMinutesTotal(totalQueueMinutes)})
                </label>
                <p className="mt-0.5 pl-6 text-xs text-slate-500 dark:text-slate-400">
                  Queue 20+ presets to run one after another for hours{running && config.playlistEnabled ? ` · Pass ${queuePass}, Step ${(playlistIndex % Math.max(1, config.playlist.length)) + 1}/${config.playlist.length}` : ''}.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-1.5">
                {running && config.playlistEnabled && (
                  <button
                    type="button"
                    onClick={handleSkipQueueStep}
                    className="inline-flex h-8 items-center gap-1 rounded-lg border border-teal-600/40 bg-teal-50 px-2.5 text-xs font-medium text-teal-800 hover:bg-teal-100 dark:bg-teal-950/50 dark:text-teal-300"
                  >
                    <SkipForward className="h-3.5 w-3.5" />
                    Skip step
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => handleFill20Presets(false)}
                  className="inline-flex h-8 items-center gap-1 rounded-lg bg-teal-700 px-2.5 text-xs font-medium text-white hover:bg-teal-800 dark:bg-teal-600 dark:hover:bg-teal-500"
                >
                  Fill 20 presets
                </button>
                <button
                  type="button"
                  onClick={() => handleFill20Presets(true)}
                  className="inline-flex h-8 items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700"
                >
                  <Shuffle className="h-3.5 w-3.5" />
                  Random 20
                </button>
                <button
                  type="button"
                  onClick={handleAddPlaylistStep}
                  className="inline-flex h-8 items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700"
                >
                  <Plus className="h-3.5 w-3.5" />
                  Add step
                </button>
              </div>
            </div>

            {/* Marathon target hours selector */}
            <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-xl bg-slate-50 px-3 py-2 text-xs dark:bg-slate-950/60">
              <div className="flex flex-wrap items-center gap-1.5">
                <span className="font-medium text-slate-600 dark:text-slate-400">Run target:</span>
                {[
                  [0, 'Once'],
                  [2, '2h'],
                  [4, '4h'],
                  [6, '6h'],
                  [8, '8h'],
                  [12, '12h'],
                ].map(([h, label]) => (
                  <button
                    key={String(h)}
                    type="button"
                    onClick={() => setQueueTargetHours(Number(h))}
                    className={`h-7 rounded-md px-2.5 font-medium transition-colors ${
                      queueTargetHours === h
                        ? 'bg-teal-700 text-white dark:bg-teal-600'
                        : 'bg-white text-slate-600 border border-slate-200 hover:text-slate-900 dark:bg-slate-900 dark:border-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {label}
                  </button>
                ))}
              </div>
              <button
                type="button"
                onClick={() => setShowPresetPicker((prev) => !prev)}
                className="font-medium text-teal-700 hover:underline dark:text-teal-400"
              >
                {showPresetPicker ? 'Hide 24 presets' : 'Browse 24 presets'}
              </button>
            </div>

            {/* Expandable 24-Preset Picker */}
            {showPresetPicker && (
              <div className="mt-3 grid max-h-64 grid-cols-1 gap-2 overflow-y-auto rounded-xl border border-slate-200 p-3 sm:grid-cols-2 dark:border-slate-800">
                {QUEUE_PRESETS.map((preset) => (
                  <div
                    key={preset.id}
                    className="flex items-center justify-between gap-2 rounded-lg border border-slate-100 bg-slate-50 px-3 py-2 dark:border-slate-800 dark:bg-slate-950/60"
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-1.5">
                        <span
                          className="h-2 w-2 shrink-0 rounded-full"
                          style={{ backgroundColor: preset.colorHex }}
                        />
                        <span className="truncate text-xs font-semibold text-slate-900 dark:text-slate-100">
                          {preset.name}
                        </span>
                      </div>
                      <div className="pl-3.5 text-[11px] text-slate-500 dark:text-slate-400">
                        {preset.mode} · {preset.minutes}m
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() =>
                        onConfigChange({
                          ...config,
                          playlistEnabled: true,
                          playlist: [...config.playlist, presetToPlaylistStep(preset)],
                        })
                      }
                      className="shrink-0 rounded-md border border-slate-200 bg-white px-2 py-1 text-[11px] font-medium text-slate-800 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
                    >
                      + Add
                    </button>
                  </div>
                ))}
              </div>
            )}

            <div className="mt-4 max-h-[420px] divide-y divide-slate-100 overflow-y-auto pr-1 dark:divide-slate-800">
              {config.playlist.map((step, idx) => {
                const isActive =
                  running && config.playlistEnabled && idx === playlistIndex % config.playlist.length;
                return (
                  <div
                    key={step.id}
                    className={`flex flex-wrap items-center justify-between gap-3 py-2.5 ${
                      isActive ? 'text-teal-700 dark:text-teal-300' : 'text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="w-6 font-mono text-xs text-slate-400 tabular-nums">
                        {idx + 1}.
                      </span>
                      {step.colorHex && (
                        <span
                          className="h-2 w-2 shrink-0 rounded-full"
                          style={{ backgroundColor: step.colorHex }}
                        />
                      )}
                      {step.name && (
                        <span className="max-w-[170px] truncate text-xs font-semibold text-slate-900 dark:text-slate-100">
                          {step.name}
                        </span>
                      )}
                      <select
                        value={step.mode}
                        onChange={(e) =>
                          handleUpdateStep(step.id, {
                            mode: e.target.value as PlaylistStepMode,
                          })
                        }
                        className="h-8 rounded-lg border border-slate-200 bg-white px-2 text-xs font-medium text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                      >
                        <option value="excel">Excel workbook</option>
                        <option value="powershell">PowerShell console</option>
                        <option value="balanced">Balanced desktop</option>
                        <option value="subtle">Subtle drift</option>
                        <option value="idle">Idle reading pause</option>
                      </select>

                      <label className="flex items-center gap-1.5 text-xs text-slate-500 dark:text-slate-400">
                        <input
                          type="number"
                          min={1}
                          max={240}
                          value={step.minutes}
                          onChange={(e) =>
                            handleUpdateStep(step.id, {
                              minutes: Math.max(1, Math.min(240, Number(e.target.value) || 1)),
                            })
                          }
                          className="h-8 w-16 rounded-lg border border-slate-200 bg-white px-2 font-mono text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                        />
                        min
                      </label>

                      {isActive && (
                        <span className="font-mono text-xs text-teal-700 tabular-nums dark:text-teal-400">
                          {formatDuration(playlistStepSecLeft)} left
                        </span>
                      )}
                    </div>

                    <div className="flex items-center gap-1">
                      <button
                        type="button"
                        aria-label="Move step up"
                        disabled={idx === 0}
                        onClick={() => handleMoveStep(idx, -1)}
                        className="flex h-7 w-7 items-center justify-center rounded-md text-slate-500 hover:bg-slate-100 disabled:opacity-30 dark:text-slate-400 dark:hover:bg-slate-800"
                      >
                        <ArrowUp className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        aria-label="Move step down"
                        disabled={idx === config.playlist.length - 1}
                        onClick={() => handleMoveStep(idx, 1)}
                        className="flex h-7 w-7 items-center justify-center rounded-md text-slate-500 hover:bg-slate-100 disabled:opacity-30 dark:text-slate-400 dark:hover:bg-slate-800"
                      >
                        <ArrowDown className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        aria-label="Remove step"
                        disabled={config.playlist.length <= 1}
                        onClick={() => handleRemoveStep(step.id)}
                        className="flex h-7 w-7 items-center justify-center rounded-md text-slate-500 hover:bg-red-50 hover:text-red-600 disabled:opacity-30 dark:text-slate-400 dark:hover:bg-red-950/40 dark:hover:text-red-400"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>

        {/* Right Settings Panel */}
        <aside className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
          <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">Activity pattern</h2>

          <div className="mt-3 grid grid-cols-2 gap-1 rounded-lg bg-slate-100 p-1 dark:bg-slate-800">
            {(
              [
                ['balanced', 'Balanced'],
                ['excel', 'Excel'],
                ['powershell', 'PowerShell'],
                ['subtle', 'Subtle'],
              ] as const
            ).map(([key, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => applyModePreset(key)}
                className={`h-9 rounded-md text-xs font-medium transition-colors whitespace-nowrap ${
                  config.mode === key
                    ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-900 dark:text-white'
                    : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="mt-5 flex flex-col gap-4 border-t border-slate-100 pt-4 dark:border-slate-800">
            <div>
              <div className="flex items-center justify-between text-xs">
                <span className="font-medium text-slate-700 dark:text-slate-300">Pause interval</span>
                <span className="font-mono text-slate-500 tabular-nums dark:text-slate-400">
                  {config.intervalMinSec}–{config.intervalMaxSec}s
                </span>
              </div>
              <div className="mt-2 grid grid-cols-2 gap-3">
                <label className="flex flex-col gap-1 text-[11px] text-slate-500 dark:text-slate-400">
                  Min (sec)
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
                    className="h-9 rounded-lg border border-slate-200 bg-white px-2.5 font-mono text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                  />
                </label>
                <label className="flex flex-col gap-1 text-[11px] text-slate-500 dark:text-slate-400">
                  Max (sec)
                  <input
                    type="number"
                    min={1}
                    max={120}
                    value={config.intervalMaxSec}
                    onChange={(e) => {
                      const val = Math.max(config.intervalMinSec, Math.min(120, Number(e.target.value) || 2));
                      onConfigChange({ ...config, intervalMaxSec: val });
                    }}
                    className="h-9 rounded-lg border border-slate-200 bg-white px-2.5 font-mono text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                  />
                </label>
              </div>
            </div>

            <label className="block">
              <div className="flex items-center justify-between text-xs">
                <span className="font-medium text-slate-700 dark:text-slate-300">Cursor drift radius</span>
                <span className="font-mono text-slate-500 tabular-nums dark:text-slate-400">{config.moveRadius}px</span>
              </div>
              <input
                type="range"
                min={20}
                max={220}
                step={5}
                value={config.moveRadius}
                onChange={(e) =>
                  onConfigChange({ ...config, moveRadius: Number(e.target.value) })
                }
                className="mt-2 w-full accent-teal-700"
              />
            </label>

            <label className="block">
              <div className="flex items-center justify-between text-xs">
                <span className="font-medium text-slate-700 dark:text-slate-300">Typing speed (char-by-char)</span>
                <span className="font-mono text-slate-500 tabular-nums dark:text-slate-400">{config.typingWpm} WPM</span>
              </div>
              <input
                type="range"
                min={22}
                max={110}
                step={2}
                value={config.typingWpm}
                onChange={(e) =>
                  onConfigChange({ ...config, typingWpm: Number(e.target.value) })
                }
                className="mt-2 w-full accent-teal-700"
              />
            </label>

            <label className="block">
              <span className="text-xs font-medium text-slate-700 dark:text-slate-300">Safe keystroke</span>
              <select
                value={config.keystrokeChoice}
                onChange={(e) =>
                  onConfigChange({
                    ...config,
                    keystrokeChoice: e.target.value as SimulatorConfig['keystrokeChoice'],
                  })
                }
                className="mt-1.5 h-9 w-full rounded-lg border border-slate-200 bg-white px-2.5 text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
              >
                <option value="F15">F15 (silent, non-intrusive)</option>
                <option value="Shift">Shift tap</option>
                <option value="ScrollLock">Scroll Lock</option>
                <option value="ArrowCycle">Arrow keys (Excel cells)</option>
              </select>
            </label>

            <label className="block">
              <span className="text-xs font-medium text-slate-700 dark:text-slate-300">Auto-stop duration</span>
              <select
                value={config.durationMinutes}
                onChange={(e) =>
                  onConfigChange({ ...config, durationMinutes: Number(e.target.value) })
                }
                className="mt-1.5 h-9 w-full rounded-lg border border-slate-200 bg-white px-2.5 text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
              >
                <option value={15}>15 minutes</option>
                <option value={30}>30 minutes</option>
                <option value={60}>1 hour</option>
                <option value={120}>2 hours</option>
                <option value={0}>Until stopped manually</option>
              </select>
            </label>

            {/* Behavior Checkboxes */}
            <div className="flex flex-col gap-2.5 border-t border-slate-100 pt-4 text-xs text-slate-700 dark:border-slate-800 dark:text-slate-300">
              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={config.naturalCurves}
                  onChange={(e) => onConfigChange({ ...config, naturalCurves: e.target.checked })}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Natural Bezier mouse curves
              </label>
              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={config.includeClicks}
                  onChange={(e) => onConfigChange({ ...config, includeClicks: e.target.checked })}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Occasional gentle clicks
              </label>
              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={config.includeScroll}
                  onChange={(e) => onConfigChange({ ...config, includeScroll: e.target.checked })}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Vertical scroll sweeps
              </label>
              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={config.readingPauses}
                  onChange={(e) => onConfigChange({ ...config, readingPauses: e.target.checked })}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Realistic reading pauses &amp; scroll-back
              </label>
              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={config.includeKeystrokes}
                  onChange={(e) => onConfigChange({ ...config, includeKeystrokes: e.target.checked })}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Include paced keystrokes
              </label>
              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={config.consoleColors}
                  onChange={(e) => onConfigChange({ ...config, consoleColors: e.target.checked })}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Cycle CMD / PowerShell colors
              </label>
              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={config.runBasicCommands}
                  onChange={(e) => onConfigChange({ ...config, runBasicCommands: e.target.checked })}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Run basic read-only commands (dir, tree, info)
              </label>
              <label className="flex cursor-pointer items-center gap-2.5 pt-1 text-slate-800 dark:text-slate-200">
                <input
                  type="checkbox"
                  checked={config.forwardToBridge}
                  onChange={(e) => onConfigChange({ ...config, forwardToBridge: e.target.checked })}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Send simulator moves to Windows bridge
              </label>
            </div>

            {/* Work-Hours Schedule & Automatic Breaks */}
            <div className="border-t border-slate-100 pt-4 dark:border-slate-800">
              <label className="flex cursor-pointer items-center gap-2.5 text-xs font-medium text-slate-800 dark:text-slate-200">
                <input
                  type="checkbox"
                  checked={config.scheduleEnabled}
                  onChange={(e) =>
                    onConfigChange({ ...config, scheduleEnabled: e.target.checked })
                  }
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Work-hours schedule &amp; breaks
              </label>

              {config.scheduleEnabled && (
                <div className="mt-3 grid grid-cols-2 gap-3 text-[11px] text-slate-500 dark:text-slate-400">
                  <label className="flex flex-col gap-1">
                    Start
                    <input
                      type="time"
                      value={config.workStart}
                      onChange={(e) =>
                        onConfigChange({ ...config, workStart: e.target.value })
                      }
                      className="h-9 rounded-lg border border-slate-200 bg-white px-2 font-mono text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                    />
                  </label>
                  <label className="flex flex-col gap-1">
                    End
                    <input
                      type="time"
                      value={config.workEnd}
                      onChange={(e) =>
                        onConfigChange({ ...config, workEnd: e.target.value })
                      }
                      className="h-9 rounded-lg border border-slate-200 bg-white px-2 font-mono text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                    />
                  </label>
                  <label className="flex flex-col gap-1">
                    Break every (min)
                    <input
                      type="number"
                      min={10}
                      max={180}
                      value={config.breakEveryMin}
                      onChange={(e) =>
                        onConfigChange({
                          ...config,
                          breakEveryMin: Math.max(10, Math.min(180, Number(e.target.value) || 55)),
                        })
                      }
                      className="h-9 rounded-lg border border-slate-200 bg-white px-2.5 font-mono text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                    />
                  </label>
                  <label className="flex flex-col gap-1">
                    Break length (min)
                    <input
                      type="number"
                      min={1}
                      max={60}
                      value={config.breakLengthMin}
                      onChange={(e) =>
                        onConfigChange({
                          ...config,
                          breakLengthMin: Math.max(1, Math.min(60, Number(e.target.value) || 5)),
                        })
                      }
                      className="h-9 rounded-lg border border-slate-200 bg-white px-2.5 font-mono text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                    />
                  </label>
                </div>
              )}
            </div>
          </div>
        </aside>
      </div>

      {/* Recent Activity Log */}
      <section className="mt-8 rounded-2xl border border-slate-200 bg-white dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center justify-between border-b border-slate-100 px-5 py-3.5 dark:border-slate-800">
          <div>
            <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">Recent activity</h2>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Live events from simulator runs, remote scripts, and your paired phone remote.
            </p>
          </div>
          {events.length > 0 && (
            <button
              type="button"
              onClick={onClearEvents}
              className="inline-flex h-8 items-center gap-1.5 rounded-lg px-2.5 text-xs font-medium text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-slate-100"
            >
              <Trash2 className="h-3.5 w-3.5" />
              Clear
            </button>
          )}
        </div>

        {events.length === 0 ? (
          <div className="px-5 py-8 text-center text-sm text-slate-500 dark:text-slate-400">
            No events yet. Start the simulator or drag on your paired phone trackpad to see live movement and keystrokes.
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-slate-100 text-slate-500 dark:border-slate-800 dark:text-slate-400">
                  <th className="px-5 py-2.5 font-medium">Time</th>
                  <th className="px-5 py-2.5 font-medium">Source</th>
                  <th className="px-5 py-2.5 font-medium">Type</th>
                  <th className="px-5 py-2.5 font-medium">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                {events.slice(0, 12).map((ev) => (
                  <tr key={ev.id} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/50">
                    <td className="px-5 py-2.5 font-mono text-slate-500 tabular-nums whitespace-nowrap dark:text-slate-400">
                      {formatClock(ev.ts)}
                    </td>
                    <td className="px-5 py-2.5 capitalize text-slate-700 whitespace-nowrap dark:text-slate-300">
                      {ev.source}
                    </td>
                    <td className="px-5 py-2.5 capitalize text-slate-500 whitespace-nowrap dark:text-slate-400">
                      {ev.kind}
                    </td>
                    <td className="px-5 py-2.5 text-slate-800 dark:text-slate-200">{ev.summary}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
