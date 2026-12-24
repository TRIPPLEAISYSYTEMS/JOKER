import * as XLSX from 'xlsx';

export type ReplaySourceType = 'excel' | 'script';
export type ReplayLayoutMode = 'grid' | 'column';

export interface ParsedReplayData {
  fileName: string;
  sourceType: ReplaySourceType;
  sheetNames: string[];
  activeSheet: string;
  rows: string[][];
  truncated: boolean;
  totalSourceRows: number;
}

export interface ReplayScriptOptions {
  fileName: string;
  rows: string[][];
  layout: ReplayLayoutMode;
  wpm: number;
  simulateTypos: boolean;
  countdownSec: number;
}

export const MAX_REPLAY_ROWS = 250;
export const MAX_REPLAY_COLS = 26;

export function parseWorkbookBuffer(
  buffer: ArrayBuffer,
  fileName: string,
  requestedSheet?: string
): ParsedReplayData {
  const wb = XLSX.read(buffer, { type: 'array' });
  const sheetNames = wb.SheetNames.length > 0 ? wb.SheetNames : ['Sheet1'];
  const activeSheet =
    requestedSheet && sheetNames.includes(requestedSheet) ? requestedSheet : sheetNames[0];
  const ws = wb.Sheets[activeSheet];
  const rawRows: unknown[][] = ws
    ? XLSX.utils.sheet_to_json(ws, { header: 1, raw: false, defval: '' })
    : [];

  const totalSourceRows = rawRows.length;
  const trimmedRows = rawRows.slice(0, MAX_REPLAY_ROWS);

  let maxCols = 0;
  for (const r of trimmedRows) {
    if (Array.isArray(r) && r.length > maxCols) {
      maxCols = Math.min(MAX_REPLAY_COLS, r.length);
    }
  }
  maxCols = Math.max(1, maxCols);

  const normalized: string[][] = trimmedRows.map((r) => {
    const arr = Array.isArray(r) ? r : [r];
    const out: string[] = [];
    for (let c = 0; c < maxCols; c++) {
      out.push(arr[c] === null || arr[c] === undefined ? '' : String(arr[c]));
    }
    return out;
  });

  // Drop trailing completely empty rows
  while (normalized.length > 0 && normalized[normalized.length - 1].every((cell) => cell === '')) {
    normalized.pop();
  }

  return {
    fileName,
    sourceType: 'excel',
    sheetNames,
    activeSheet,
    rows: normalized.length > 0 ? normalized : [['']],
    truncated: totalSourceRows > MAX_REPLAY_ROWS,
    totalSourceRows,
  };
}

export function parseScriptText(text: string, fileName: string): ParsedReplayData {
  const lines = text.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n');
  const totalSourceRows = lines.length;
  const sliced = lines.slice(0, MAX_REPLAY_ROWS);
  while (sliced.length > 0 && sliced[sliced.length - 1] === '') {
    sliced.pop();
  }
  return {
    fileName,
    sourceType: 'script',
    sheetNames: ['Lines'],
    activeSheet: 'Lines',
    rows: (sliced.length > 0 ? sliced : ['']).map((line) => [line]),
    truncated: totalSourceRows > MAX_REPLAY_ROWS,
    totalSourceRows,
  };
}

export function countReplayChars(rows: string[][]): number {
  let total = 0;
  for (const row of rows) {
    for (const cell of row) {
      total += cell.length;
    }
  }
  return total;
}

export function estimateReplaySeconds(rows: string[][], wpm: number, simulateTypos: boolean): number {
  const safeWpm = Math.max(18, Math.min(120, wpm));
  const msPerChar = 60000 / (safeWpm * 5);
  const chars = countReplayChars(rows);
  const cells = rows.reduce((acc, r) => acc + r.length, 0);
  const typoPenalty = simulateTypos ? chars * 0.07 * 480 : 0;
  const totalMs = chars * msPerChar + cells * 260 + typoPenalty;
  return Math.max(1, Math.round(totalMs / 1000));
}

function encodeUtf8ToBase64(input: string): string {
  const bytes = new TextEncoder().encode(input);
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary);
}

/**
 * Generates a standalone Windows PowerShell script that decodes the uploaded rows/lines
 * safely from Base64 UTF-8 JSON, waits for the user to place their cursor in the first cell,
 * and types every cell strictly one character at a time with human WPM & optional typo fixes.
 */
export function buildReplayPowerShellScript(opts: ReplayScriptOptions): string {
  const safeWpm = Math.max(18, Math.min(120, Math.round(opts.wpm)));
  const safeCountdown = Math.max(1, Math.min(30, Math.round(opts.countdownSec)));
  const jsonPayload = JSON.stringify(opts.rows);
  const b64Payload = encodeUtf8ToBase64(jsonPayload);
  const safeTitle = opts.fileName.replace(/["`]/g, '');

  return `<#
  KeyGlide File Replay — Character-by-Character Excel Typer
  Source File : ${safeTitle}
  Rows        : ${opts.rows.length}
  Layout      : ${opts.layout === 'grid' ? 'Tab across columns, Enter next row' : 'Down single column (Enter per row)'}
  Speed       : ${safeWpm} WPM
  Typos       : ${opts.simulateTypos ? 'Enabled (realistic Backspace fixes)' : 'Disabled'}

  HOW TO USE:
    1. Open a blank Excel workbook (or the sheet you want to fill).
    2. Run this script in PowerShell.
    3. During the ${safeCountdown}-second countdown, click the FIRST cell (e.g., A1).
    4. Watch every cell type out one character at a time!
    Stop anytime: Press Ctrl+C in PowerShell or push mouse cursor to top-left corner (0,0).
#>

Add-Type -AssemblyName System.Windows.Forms
Add-Type @"
using System;
using System.Runtime.InteropServices;
public class ReplayAwake {
  [DllImport("kernel32.dll", SetLastError = true)]
  public static extern uint SetThreadExecutionState(uint esFlags);
  public const uint ES_CONTINUOUS = 0x80000000;
  public const uint ES_SYSTEM_REQUIRED = 0x00000001;
  public const uint ES_DISPLAY_REQUIRED = 0x00000002;
}
"@

$wpm = ${safeWpm}
$baseMs = [int](60000 / ($wpm * 5))
$simulateTypos = $${opts.simulateTypos ? 'true' : 'false'}
$layout = "${opts.layout}"
$countdown = ${safeCountdown}

$neighbor = @{
  'a'='s';'s'='d';'d'='f';'e'='r';'r'='t';'i'='o';'o'='p';'n'='m';'l'='k';
  '0'='9';'1'='2';'2'='3';'3'='4';'4'='5';'5'='6';'6'='7';'7'='8';'8'='9';'9'='8'
}

function Escape-SendKeyChar {
  param([char]$Ch)
  switch ($Ch) {
    '+' { return '{+}' }
    '^' { return '{^}' }
    '%' { return '{%}' }
    '~' { return '{~}' }
    '(' { return '{(}' }
    ')' { return '{)}' }
    '{' { return '{{}' }
    '}' { return '{}}' }
    '[' { return '{[}' }
    ']' { return '{]}' }
    default { return [string]$Ch }
  }
}

function Test-EmergencyStop {
  $p = [System.Windows.Forms.Cursor]::Position
  if ($p.X -le 3 -and $p.Y -le 3) {
    Write-Host ""
    Write-Host "Emergency corner stop (0,0) triggered." -ForegroundColor Yellow
    return $true
  }
  return $false
}

function Send-CharHuman {
  param([string]$Text)
  foreach ($ch in $Text.ToCharArray()) {
    if (Test-EmergencyStop) { throw "STOP" }
    $k = ([string]$ch).ToLower()
    if ($simulateTypos -and $neighbor.ContainsKey($k) -and (Get-Random -Minimum 1 -Maximum 101) -le 6) {
      [System.Windows.Forms.SendKeys]::SendWait($neighbor[$k])
      Start-Sleep -Milliseconds (Get-Random -Minimum 150 -Maximum 320)
      [System.Windows.Forms.SendKeys]::SendWait("{BACKSPACE}")
      Start-Sleep -Milliseconds (Get-Random -Minimum 95 -Maximum 200)
    }
    $esc = Escape-SendKeyChar -Ch $ch
    [System.Windows.Forms.SendKeys]::SendWait($esc)
    $minD = [Math]::Max(28, [int]($baseMs * 0.56))
    $maxD = [Math]::Max($minD + 20, [int]($baseMs * 1.48))
    $delay = Get-Random -Minimum $minD -Maximum $maxD
    if ($ch -eq ' ' -or $ch -eq ',' -or $ch -eq '.' -or $ch -eq '=') {
      $delay += Get-Random -Minimum 60 -Maximum 160
    }
    Start-Sleep -Milliseconds $delay
  }
}

$b64 = "${b64Payload}"
$json = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($b64))
$rows = @($json | ConvertFrom-Json)

Write-Host ""
Write-Host "KeyGlide File Replay — ${safeTitle}" -ForegroundColor Cyan
Write-Host "  Total rows : $($rows.Count)"
Write-Host "  Speed      : $wpm WPM"
Write-Host "  Action     : CLICK YOUR FIRST CELL IN EXCEL NOW!" -ForegroundColor Yellow
Write-Host ""

for ($i = $countdown; $i -ge 1; $i--) {
  Write-Host ("  Starting in {0}..." -f $i) -ForegroundColor Yellow
  Start-Sleep -Seconds 1
}

[ReplayAwake]::SetThreadExecutionState([ReplayAwake]::ES_CONTINUOUS -bor [ReplayAwake]::ES_SYSTEM_REQUIRED -bor [ReplayAwake]::ES_DISPLAY_REQUIRED) | Out-Null

try {
  for ($r = 0; $r -lt $rows.Count; $r++) {
    if (Test-EmergencyStop) { break }
    $row = $rows[$r]
    if ($layout -eq "column") {
      $text = if ($row -is [System.Array]) { ($row -join " | ") } else { [string]$row }
      Write-Host ("[{0}/{1}] {2}" -f ($r + 1), $rows.Count, $text.Substring(0, [Math]::Min(60, $text.Length))) -ForegroundColor Green
      if ($text.Length -gt 0) {
        Send-CharHuman -Text $text
      }
      [System.Windows.Forms.SendKeys]::SendWait("{ENTER}")
      Start-Sleep -Milliseconds (Get-Random -Minimum 160 -Maximum 380)
    } else {
      $cols = if ($row -is [System.Array]) { $row } else { @([string]$row) }
      Write-Host ("[{0}/{1}] Typing {2} cell(s)..." -f ($r + 1), $rows.Count, $cols.Count) -ForegroundColor Green
      for ($c = 0; $c -lt $cols.Count; $c++) {
        if (Test-EmergencyStop) { break }
        $cellText = [string]$cols[$c]
        if ($cellText.Length -gt 0) {
          Send-CharHuman -Text $cellText
        }
        if ($c -lt $cols.Count - 1) {
          [System.Windows.Forms.SendKeys]::SendWait("{TAB}")
          Start-Sleep -Milliseconds (Get-Random -Minimum 120 -Maximum 290)
        }
      }
      [System.Windows.Forms.SendKeys]::SendWait("{ENTER}")
      Start-Sleep -Milliseconds (Get-Random -Minimum 180 -Maximum 420)
    }
  }
  Write-Host ""
  Write-Host "Finished typing all rows!" -ForegroundColor Cyan
} catch {
  if ($_.Exception.Message -ne "STOP") {
    Write-Host ("Error: " + $_.Exception.Message) -ForegroundColor Red
  }
} finally {
  [ReplayAwake]::SetThreadExecutionState([ReplayAwake]::ES_CONTINUOUS) | Out-Null
  Write-Host "Normal Windows sleep settings restored." -ForegroundColor Gray
}
`;
}

export const SAMPLE_EXCEL_REPLAY: ParsedReplayData = {
  fileName: 'Sample_Q4_Orders.xlsx',
  sourceType: 'excel',
  sheetNames: ['Orders'],
  activeSheet: 'Orders',
  rows: [
    ['Order ID', 'Region', 'Product', 'Qty', 'Unit Price', 'Total'],
    ['ORD-1041', 'North', 'Desk Dock', '4', '129.00', '=D2*E2'],
    ['ORD-1042', 'South', 'Wireless Keypad', '12', '48.50', '=D3*E3'],
    ['ORD-1043', 'East', 'Ergonomic Mouse', '8', '64.00', '=D4*E4'],
    ['ORD-1044', 'West', 'USB-C Hub', '6', '52.25', '=D5*E5'],
    ['ORD-1045', 'Midwest', 'Laptop Stand', '5', '79.00', '=D6*E6'],
  ],
  truncated: false,
  totalSourceRows: 6,
};

export const SAMPLE_PS_REPLAY: ParsedReplayData = {
  fileName: 'health_check.ps1',
  sourceType: 'script',
  sheetNames: ['Lines'],
  activeSheet: 'Lines',
  rows: [
    ['# KeyGlide System Health Check'],
    ['Get-Date -Format "yyyy-MM-dd HH:mm:ss"'],
    ['Get-ChildItem -File | Select-Object -First 10 Name, Length'],
    ['Get-PSDrive -PSProvider FileSystem | Select Name, Free'],
    ['Get-Process | Sort-Object CPU -Desc | Select -First 5 Name'],
    ['winget upgrade'],
  ],
  truncated: false,
  totalSourceRows: 6,
};
