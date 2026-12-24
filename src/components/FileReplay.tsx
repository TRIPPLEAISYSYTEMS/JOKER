import { useCallback, useEffect, useRef, useState } from 'react';
import {
  Check,
  Copy,
  Download,
  FileSpreadsheet,
  FileCode2,
  Play,
  RotateCcw,
  Square,
  Upload,
} from 'lucide-react';
import {
  ParsedReplayData,
  ReplayLayoutMode,
  SAMPLE_EXCEL_REPLAY,
  SAMPLE_PS_REPLAY,
  buildReplayPowerShellScript,
  countReplayChars,
  estimateReplaySeconds,
  parseScriptText,
  parseWorkbookBuffer,
} from '../scripts/replay';
import { RoomPresence } from '../types';

interface FileReplayProps {
  presence: RoomPresence;
  onSend: (payload: Record<string, unknown>) => boolean;
  onGoToBridge: () => void;
}

const KEY_NEIGHBORS: Record<string, string> = {
  a: 's', s: 'd', d: 'f', e: 'r', r: 't', i: 'o', o: 'p', n: 'm', l: 'k',
  '0': '9', '1': '2', '2': '3', '3': '4', '4': '5', '5': '6', '6': '7', '7': '8', '8': '9', '9': '8',
};

function colLetter(index: number): string {
  let n = index;
  let out = '';
  do {
    out = String.fromCharCode(65 + (n % 26)) + out;
    n = Math.floor(n / 26) - 1;
  } while (n >= 0);
  return out;
}

function formatEst(sec: number): string {
  if (sec < 60) return `${sec}s`;
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  return `${m}m ${s}s`;
}

export function FileReplay({ presence, onSend, onGoToBridge }: FileReplayProps) {
  const [data, setData] = useState<ParsedReplayData>(SAMPLE_EXCEL_REPLAY);
  const [layout, setLayout] = useState<ReplayLayoutMode>('grid');
  const [wpm, setWpm] = useState(52);
  const [simulateTypos, setSimulateTypos] = useState(true);
  const [countdownSec, setCountdownSec] = useState(5);
  const [sendToBridge, setSendToBridge] = useState(true);
  const [dragActive, setDragActive] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');
  const [copiedPs, setCopiedPs] = useState(false);

  // Live replay state
  const [phase, setPhase] = useState<'idle' | 'countdown' | 'typing' | 'done'>('idle');
  const [countdownLeft, setCountdownLeft] = useState(0);
  const [typedGrid, setTypedGrid] = useState<string[][]>([]);
  const [activePos, setActivePos] = useState<{ r: number; c: number }>({ r: 0, c: 0 });
  const [typedChars, setTypedChars] = useState(0);
  const [lastTypoNote, setLastTypoNote] = useState('');

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const rawBufferRef = useRef<ArrayBuffer | null>(null);
  const cancelRef = useRef(false);
  const sendRef = useRef(onSend);
  const bridgeActiveRef = useRef(false);

  useEffect(() => {
    sendRef.current = onSend;
  }, [onSend]);

  useEffect(() => {
    bridgeActiveRef.current = sendToBridge && presence.bridges > 0;
  }, [sendToBridge, presence.bridges]);

  useEffect(() => {
    return () => {
      cancelRef.current = true;
    };
  }, []);

  const totalChars = countReplayChars(data.rows);
  const maxCols = data.rows.reduce((m, r) => Math.max(m, r.length), 1);
  const estSeconds = estimateReplaySeconds(data.rows, wpm, simulateTypos);
  const progressPct = totalChars > 0 ? Math.min(100, Math.round((typedChars / totalChars) * 100)) : 0;

  const stopAndReset = useCallback(() => {
    cancelRef.current = true;
    setPhase('idle');
    setCountdownLeft(0);
    setTypedGrid([]);
    setActivePos({ r: 0, c: 0 });
    setTypedChars(0);
    setLastTypoNote('');
  }, []);

  const loadFile = async (file: File) => {
    setErrorMsg('');
    stopAndReset();
    const ext = file.name.split('.').pop()?.toLowerCase() || '';

    try {
      if (ext === 'xlsx' || ext === 'xls' || ext === 'csv') {
        const buffer = await file.arrayBuffer();
        rawBufferRef.current = buffer;
        const parsed = parseWorkbookBuffer(buffer, file.name);
        setData(parsed);
        setLayout('grid');
      } else if (ext === 'ps1' || ext === 'bat' || ext === 'txt' || ext === 'bas') {
        rawBufferRef.current = null;
        const text = await file.text();
        const parsed = parseScriptText(text, file.name);
        setData(parsed);
        setLayout('column');
      } else {
        setErrorMsg('Please upload an Excel file (.xlsx, .xls, .csv) or script (.ps1, .bat, .txt).');
      }
    } catch {
      setErrorMsg('Could not read that file. Check that it is a valid Excel workbook or text script.');
    }
  };

  const handleSheetChange = (sheetName: string) => {
    if (!rawBufferRef.current) return;
    stopAndReset();
    const parsed = parseWorkbookBuffer(rawBufferRef.current, data.fileName, sheetName);
    setData(parsed);
  };

  const sleep = (ms: number) =>
    new Promise<void>((resolve) => {
      window.setTimeout(resolve, ms);
    });

  const handleStartReplay = async () => {
    if (phase === 'countdown' || phase === 'typing') {
      stopAndReset();
      return;
    }

    cancelRef.current = false;
    setErrorMsg('');
    setTypedChars(0);
    setLastTypoNote('');
    setActivePos({ r: 0, c: 0 });

    const rowsToType: string[][] =
      layout === 'column'
        ? data.rows.map((r) => [r.join(' | ')])
        : data.rows;
    const colsCount = layout === 'column' ? 1 : maxCols;

    setTypedGrid(rowsToType.map(() => Array.from({ length: colsCount }, () => '')));

    // Countdown so user can click first cell in Excel
    setPhase('countdown');
    for (let i = countdownSec; i >= 1; i--) {
      if (cancelRef.current) return;
      setCountdownLeft(i);
      await sleep(1000);
    }
    if (cancelRef.current) return;

    setPhase('typing');
    const baseMs = 60000 / (Math.max(18, Math.min(120, wpm)) * 5);
    let charsDone = 0;

    for (let r = 0; r < rowsToType.length; r++) {
      if (cancelRef.current) return;
      const row = rowsToType[r];

      for (let c = 0; c < row.length; c++) {
        if (cancelRef.current) return;
        setActivePos({ r, c });
        const cellText = row[c] || '';
        let buf = '';

        for (let i = 0; i < cellText.length; i++) {
          if (cancelRef.current) return;
          const ch = cellText[i];
          const lower = ch.toLowerCase();

          // Optional realistic typo + Backspace correction
          if (simulateTypos && lower in KEY_NEIGHBORS && Math.random() < 0.065) {
            const wrong = KEY_NEIGHBORS[lower];
            buf += wrong;
            setTypedGrid((prev) =>
              prev.map((pr, ri) =>
                ri === r ? pr.map((pc, ci) => (ci === c ? buf : pc)) : pr
              )
            );
            setLastTypoNote(`Typo '${wrong}' → Backspace → '${ch}'`);
            if (bridgeActiveRef.current) {
              sendRef.current({ type: 'key:text', text: wrong });
            }
            await sleep(145 + Math.random() * 195);
            if (cancelRef.current) return;
            buf = buf.slice(0, -1);
            setTypedGrid((prev) =>
              prev.map((pr, ri) =>
                ri === r ? pr.map((pc, ci) => (ci === c ? buf : pc)) : pr
              )
            );
            if (bridgeActiveRef.current) {
              sendRef.current({ type: 'key:press', key: 'Backspace' });
            }
            await sleep(95 + Math.random() * 115);
            if (cancelRef.current) return;
          }

          buf += ch;
          charsDone += 1;
          setTypedChars(charsDone);
          setTypedGrid((prev) =>
            prev.map((pr, ri) =>
              ri === r ? pr.map((pc, ci) => (ci === c ? buf : pc)) : pr
            )
          );
          if (bridgeActiveRef.current) {
            sendRef.current({ type: 'key:text', text: ch });
          }

          let delay = baseMs * (0.56 + Math.random() * 0.9);
          if (ch === ' ' || ch === ',' || ch === '.' || ch === '=') {
            delay += 55 + Math.random() * 110;
          }
          await sleep(Math.max(26, Math.round(delay)));
        }

        // Move across row with Tab (grid mode)
        if (layout === 'grid' && c < row.length - 1) {
          if (bridgeActiveRef.current) {
            sendRef.current({ type: 'key:press', key: 'Tab' });
          }
          await sleep(110 + Math.random() * 160);
        }
      }

      // Press Enter to move to next row (returns to starting column in Excel after Tabbing)
      if (bridgeActiveRef.current) {
        sendRef.current({ type: 'key:press', key: 'Enter' });
      }
      await sleep(150 + Math.random() * 240);
    }

    if (!cancelRef.current) {
      setPhase('done');
      setLastTypoNote('');
    }
  };

  const handleDownloadPs = () => {
    const content = buildReplayPowerShellScript({
      fileName: data.fileName,
      rows: data.rows,
      layout,
      wpm,
      simulateTypos,
      countdownSec,
    });
    const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    const stem = data.fileName.replace(/\.[^.]+$/, '').replace(/[^a-zA-Z0-9_-]/g, '_');
    a.download = `KeyGlide-Replay-${stem}.ps1`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  };

  const handleCopyPs = async () => {
    const content = buildReplayPowerShellScript({
      fileName: data.fileName,
      rows: data.rows,
      layout,
      wpm,
      simulateTypos,
      countdownSec,
    });
    try {
      await navigator.clipboard.writeText(content);
      setCopiedPs(true);
      window.setTimeout(() => setCopiedPs(false), 1800);
    } catch {
      // ignore
    }
  };

  const activeFormulaText =
    phase === 'typing' || phase === 'done'
      ? typedGrid[activePos.r]?.[activePos.c] ?? ''
      : data.rows[activePos.r]?.[activePos.c] ?? '';

  const previewRows = (phase === 'typing' || phase === 'done' ? typedGrid : data.rows).slice(0, 14);
  const displayCols = layout === 'column' ? 1 : Math.min(8, maxCols);
  const activeRefName = `${colLetter(activePos.c)}${activePos.r + 1}`;
  const isRunning = phase === 'countdown' || phase === 'typing';

  return (
    <div className="mx-auto w-full max-w-[1280px] px-4 py-8 sm:px-6 lg:px-8">
      <div className="mb-6 flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-slate-900 sm:text-3xl dark:text-slate-100">
            Upload &amp; type into Excel
          </h1>
          <p className="mt-1 max-w-2xl text-sm text-slate-600 dark:text-slate-400">
            Upload any Excel workbook (<code className="text-xs">.xlsx</code>, <code className="text-xs">.xls</code>, <code className="text-xs">.csv</code>) or PowerShell script (<code className="text-xs">.ps1</code>, <code className="text-xs">.bat</code>, <code className="text-xs">.txt</code>). Place your cursor in the first cell of a blank Excel sheet, hit simulate, and every cell types out one character at a time.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3 text-xs text-slate-600 dark:text-slate-400">
          <span>
            {presence.bridges > 0 ? 'Windows bridge connected (live typing)' : 'Preview / .ps1 export mode'}
          </span>
          {presence.bridges === 0 && (
            <button
              type="button"
              onClick={onGoToBridge}
              className="font-medium text-teal-700 underline-offset-4 hover:underline dark:text-teal-400"
            >
              Connect bridge
            </button>
          )}
        </div>
      </div>

      {/* Upload Dropzone */}
      <div
        onDragOver={(e) => {
          e.preventDefault();
          setDragActive(true);
        }}
        onDragLeave={() => setDragActive(false)}
        onDrop={(e) => {
          e.preventDefault();
          setDragActive(false);
          const f = e.dataTransfer.files?.[0];
          if (f) loadFile(f);
        }}
        className={`mb-6 flex flex-col gap-4 rounded-2xl border-2 border-dashed p-5 transition-colors sm:flex-row sm:items-center sm:justify-between ${
          dragActive
            ? 'border-teal-600 bg-teal-50/70 dark:bg-teal-950/30'
            : 'border-slate-300 bg-white dark:border-slate-700 dark:bg-slate-900'
        }`}
      >
        <div className="flex items-start gap-3">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-teal-50 text-teal-700 dark:bg-teal-950/70 dark:text-teal-400">
            {data.sourceType === 'excel' ? (
              <FileSpreadsheet className="h-5 w-5" />
            ) : (
              <FileCode2 className="h-5 w-5" />
            )}
          </div>
          <div>
            <div className="text-sm font-semibold text-slate-900 dark:text-slate-100">
              {data.fileName}
            </div>
            <div className="mt-0.5 flex flex-wrap items-center gap-x-2 text-xs text-slate-500 tabular-nums dark:text-slate-400">
              <span>{data.rows.length} rows</span>
              <span aria-hidden="true">·</span>
              <span>{layout === 'column' ? 1 : maxCols} col{maxCols === 1 || layout === 'column' ? '' : 's'}</span>
              <span aria-hidden="true">·</span>
              <span>{totalChars.toLocaleString()} chars</span>
              <span aria-hidden="true">·</span>
              <span>Est. {formatEst(estSeconds)} at {wpm} WPM</span>
            </div>
            {data.truncated && (
              <div className="mt-1 text-[11px] text-amber-600 dark:text-amber-400">
                Showing first {data.rows.length} of {data.totalSourceRows} rows for smooth browser &amp; script replay.
              </div>
            )}
            {errorMsg && (
              <div className="mt-1 text-xs font-medium text-red-600 dark:text-red-400">{errorMsg}</div>
            )}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input
            ref={fileInputRef}
            type="file"
            accept=".xlsx,.xls,.csv,.ps1,.bat,.txt,.bas"
            className="hidden"
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) loadFile(f);
              e.target.value = '';
            }}
          />
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 text-xs font-medium text-white transition-colors hover:bg-slate-800 whitespace-nowrap dark:bg-slate-100 dark:text-slate-900 dark:hover:bg-white"
          >
            <Upload className="h-3.5 w-3.5" />
            Upload file
          </button>
          <button
            type="button"
            onClick={() => {
              rawBufferRef.current = null;
              stopAndReset();
              setData(SAMPLE_EXCEL_REPLAY);
              setLayout('grid');
            }}
            className="inline-flex h-9 items-center rounded-lg border border-slate-200 bg-white px-3 text-xs font-medium text-slate-700 hover:bg-slate-50 whitespace-nowrap dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700"
          >
            Sample Excel
          </button>
          <button
            type="button"
            onClick={() => {
              rawBufferRef.current = null;
              stopAndReset();
              setData(SAMPLE_PS_REPLAY);
              setLayout('column');
            }}
            className="inline-flex h-9 items-center rounded-lg border border-slate-200 bg-white px-3 text-xs font-medium text-slate-700 hover:bg-slate-50 whitespace-nowrap dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700"
          >
            Sample .ps1
          </button>
        </div>
      </div>

      {/* Main Split: Live Excel Replay Stage + Settings */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-[minmax(0,1fr)_340px] lg:items-start">
        <div className="flex flex-col gap-4">
          <div className="relative overflow-hidden rounded-2xl border border-slate-800 bg-[#0B1220] shadow-sm">
            {/* Formula Bar */}
            <div className="flex items-center gap-2 border-b border-slate-800 bg-slate-950/90 px-3.5 py-2 font-mono text-xs">
              <span className="w-11 shrink-0 rounded bg-slate-800 px-1.5 py-0.5 text-center text-teal-300">
                {activeRefName}
              </span>
              <span className="text-slate-500">fx</span>
              <span className="min-w-0 flex-1 truncate text-slate-100">
                {activeFormulaText}
                {phase === 'typing' && (
                  <span className="ml-0.5 inline-block h-3.5 w-1.5 animate-pulse bg-teal-400 align-middle" />
                )}
              </span>
              <span className="shrink-0 text-[11px] text-slate-400 tabular-nums">
                {phase === 'countdown'
                  ? `Click A1 in ${countdownLeft}s`
                  : phase === 'done'
                    ? 'Done 100%'
                    : `${progressPct}%`}
              </span>
            </div>

            {/* Progress Bar */}
            <div className="h-1 w-full bg-slate-900">
              <div
                className="h-full bg-teal-500 transition-all duration-150"
                style={{ width: `${progressPct}%` }}
              />
            </div>

            {/* Grid Preview */}
            <div className="relative overflow-x-auto p-3 sm:p-4">
              {phase === 'countdown' && (
                <div className="absolute inset-0 z-20 flex flex-col items-center justify-center bg-[#0B1220]/90 p-6 text-center backdrop-blur-xs">
                  <div className="font-mono text-5xl font-bold text-teal-400 tabular-nums">
                    {countdownLeft}
                  </div>
                  <div className="mt-2 text-sm font-semibold text-white">
                    Click the first cell in your blank Excel sheet now
                  </div>
                  <div className="mt-1 text-xs text-slate-400">
                    {presence.bridges > 0 && sendToBridge
                      ? 'Typing will stream live into your laptop cell-by-cell.'
                      : 'Browser preview mode — download the .ps1 script to type directly into desktop Excel.'}
                  </div>
                </div>
              )}

              <table className="w-full min-w-[520px] border-collapse font-mono text-[11px] tabular-nums">
                <thead>
                  <tr className="bg-slate-800/80 text-slate-400">
                    <th className="w-9 border border-slate-700/70 px-2 py-1.5 text-center font-normal" />
                    {Array.from({ length: displayCols }).map((_, ci) => (
                      <th
                        key={ci}
                        className="border border-slate-700/70 px-2 py-1.5 text-center font-medium"
                      >
                        {colLetter(ci)}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {previewRows.map((row, ri) => (
                    <tr key={ri}>
                      <td className="border border-slate-800/90 bg-slate-900/70 px-2 py-1.5 text-center text-slate-500">
                        {ri + 1}
                      </td>
                      {Array.from({ length: displayCols }).map((_, ci) => {
                        const val = row[ci] ?? '';
                        const isActive = (phase === 'typing' || phase === 'countdown') && activePos.r === ri && activePos.c === ci;
                        return (
                          <td
                            key={ci}
                            className={`max-w-[220px] truncate border border-slate-800/90 px-2 py-1.5 ${
                              isActive
                                ? 'bg-teal-500/20 text-teal-100 ring-1 ring-inset ring-teal-400'
                                : phase === 'typing' && ri < activePos.r
                                  ? 'text-slate-200'
                                  : 'text-slate-400'
                            }`}
                          >
                            {val}
                            {isActive && phase === 'typing' && (
                              <span className="ml-0.5 inline-block h-3 w-1 bg-teal-300 align-middle" />
                            )}
                          </td>
                        );
                      })}
                    </tr>
                  ))}
                </tbody>
              </table>

              <div className="mt-3 flex flex-wrap items-center justify-between gap-2 text-[11px] text-slate-400">
                <span>
                  {lastTypoNote ||
                    (phase === 'done'
                      ? `Finished typing ${typedChars.toLocaleString()} characters across ${data.rows.length} rows.`
                      : data.rows.length > 14
                        ? `Previewing first 14 of ${data.rows.length} rows — all ${data.rows.length} rows will be typed.`
                        : `Ready to type ${totalChars.toLocaleString()} characters one-by-one.`)}
                </span>
                <span className="font-mono">{wpm} WPM</span>
              </div>
            </div>
          </div>

          {/* Primary Actions */}
          <div className="flex flex-wrap items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-3 dark:border-slate-800 dark:bg-slate-900">
            <button
              type="button"
              onClick={handleStartReplay}
              className={`inline-flex h-10 items-center gap-2 rounded-lg px-5 text-sm font-medium transition-colors whitespace-nowrap shrink-0 ${
                isRunning
                  ? 'bg-slate-900 text-white hover:bg-slate-800 dark:bg-slate-100 dark:text-slate-900'
                  : 'bg-teal-700 text-white hover:bg-teal-800 dark:bg-teal-600 dark:hover:bg-teal-500'
              }`}
            >
              {isRunning ? <Square className="h-4 w-4 fill-current" /> : <Play className="h-4 w-4 fill-current" />}
              {isRunning ? 'Stop typing' : 'Simulate typing'}
            </button>

            <button
              type="button"
              onClick={handleDownloadPs}
              className="inline-flex h-10 items-center gap-2 rounded-lg border border-slate-200 bg-white px-4 text-sm font-medium text-slate-800 transition-colors hover:bg-slate-50 whitespace-nowrap shrink-0 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
            >
              <Download className="h-4 w-4" />
              Download .ps1 typer
            </button>

            <button
              type="button"
              onClick={handleCopyPs}
              className="inline-flex h-10 items-center gap-2 rounded-lg border border-slate-200 bg-white px-4 text-sm font-medium text-slate-800 transition-colors hover:bg-slate-50 whitespace-nowrap shrink-0 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
            >
              {copiedPs ? <Check className="h-4 w-4 text-teal-600 dark:text-teal-400" /> : <Copy className="h-4 w-4" />}
              {copiedPs ? 'Copied' : 'Copy .ps1'}
            </button>

            {(phase === 'done' || typedChars > 0) && !isRunning && (
              <button
                type="button"
                onClick={stopAndReset}
                className="inline-flex h-10 items-center gap-1.5 rounded-lg px-3 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                Reset
              </button>
            )}
          </div>
        </div>

        {/* Settings Sidebar */}
        <aside className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
          <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">Replay settings</h2>

          <div className="mt-4 flex flex-col gap-4">
            {data.sourceType === 'excel' && data.sheetNames.length > 1 && (
              <label className="block">
                <span className="text-xs font-medium text-slate-700 dark:text-slate-300">Worksheet</span>
                <select
                  value={data.activeSheet}
                  onChange={(e) => handleSheetChange(e.target.value)}
                  className="mt-1.5 h-9 w-full rounded-lg border border-slate-200 bg-white px-2.5 text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                >
                  {data.sheetNames.map((name) => (
                    <option key={name} value={name}>
                      {name}
                    </option>
                  ))}
                </select>
              </label>
            )}

            <label className="block">
              <span className="text-xs font-medium text-slate-700 dark:text-slate-300">How to fill Excel</span>
              <select
                value={layout}
                onChange={(e) => {
                  stopAndReset();
                  setLayout(e.target.value as ReplayLayoutMode);
                }}
                className="mt-1.5 h-9 w-full rounded-lg border border-slate-200 bg-white px-2.5 text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
              >
                <option value="grid">Grid (Tab across row, Enter next row)</option>
                <option value="column">Single column / script lines (Enter each)</option>
              </select>
            </label>

            <label className="block">
              <span className="text-xs font-medium text-slate-700 dark:text-slate-300">
                Countdown to click first cell
              </span>
              <select
                value={countdownSec}
                onChange={(e) => setCountdownSec(Number(e.target.value))}
                className="mt-1.5 h-9 w-full rounded-lg border border-slate-200 bg-white px-2.5 text-xs text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
              >
                <option value={3}>3 seconds</option>
                <option value={5}>5 seconds</option>
                <option value={8}>8 seconds</option>
                <option value={10}>10 seconds</option>
              </select>
            </label>

            <label className="block">
              <div className="flex items-center justify-between text-xs">
                <span className="font-medium text-slate-700 dark:text-slate-300">Typing speed</span>
                <span className="font-mono text-slate-500 tabular-nums dark:text-slate-400">{wpm} WPM</span>
              </div>
              <input
                type="range"
                min={20}
                max={120}
                step={2}
                value={wpm}
                onChange={(e) => setWpm(Number(e.target.value))}
                className="mt-2 w-full accent-teal-700"
              />
            </label>

            <div className="flex flex-col gap-2.5 border-t border-slate-100 pt-4 text-xs text-slate-700 dark:border-slate-800 dark:text-slate-300">
              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={simulateTypos}
                  onChange={(e) => setSimulateTypos(e.target.checked)}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Simulate occasional typos &amp; backspace fixes
              </label>

              <label className="flex cursor-pointer items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={sendToBridge}
                  onChange={(e) => setSendToBridge(e.target.checked)}
                  className="h-4 w-4 rounded accent-teal-700"
                />
                Stream live to connected Windows bridge
              </label>
            </div>

            <div className="rounded-xl bg-slate-50 p-3.5 text-xs leading-relaxed text-slate-600 dark:bg-slate-800/70 dark:text-slate-300">
              <div className="font-semibold text-slate-900 dark:text-white">How to fill a brand-new Excel sheet</div>
              <ol className="mt-1.5 list-decimal space-y-1 pl-4 text-[11px]">
                <li>Upload your <code className="text-[11px]">.xlsx</code> or <code className="text-[11px]">.ps1</code> file above.</li>
                <li>Download the <code className="text-[11px]">.ps1</code> typer (or connect Windows bridge).</li>
                <li>Run it, click cell <strong>A1</strong> during the {countdownSec}s countdown, and hands off.</li>
              </ol>
              <div className="mt-2 text-[11px] text-slate-500 dark:text-slate-400">
                Stop anytime with <kbd className="rounded border border-slate-300 px-1 dark:border-slate-600">Ctrl+C</kbd> or by pushing your mouse to the top-left corner <span className="font-mono">(0,0)</span>.
              </div>
            </div>
          </div>
        </aside>
      </div>
    </div>
  );
}
