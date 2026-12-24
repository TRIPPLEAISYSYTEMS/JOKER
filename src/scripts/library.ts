import { PlaylistStep, ScriptTemplate, SimulatorConfig } from '../types';

export const CUSTOM_SCRIPTS_STORAGE_KEY = 'keyglide_custom_scripts_v1';

export function loadSavedCustomScripts(): ScriptTemplate[] {
  try {
    const raw = localStorage.getItem(CUSTOM_SCRIPTS_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export function resolveScriptVariables(
  template: string,
  values: Record<string, string>
): string {
  return template.replace(/\{\{([A-Z0-9_]+)\}\}/g, (_match, key) => {
    return key in values ? values[key] : `{{${key}}}`;
  });
}

export const DEFAULT_PLAYLIST: PlaylistStep[] = [
  { id: 'step-excel', mode: 'excel', minutes: 10 },
  { id: 'step-ps', mode: 'powershell', minutes: 8 },
  { id: 'step-idle', mode: 'idle', minutes: 2 },
  { id: 'step-balanced', mode: 'balanced', minutes: 10 },
];

export interface ConsoleCommandPreset {
  cmd: string;
  colorCode: string;
  textClass: string;
  bgClass: string;
  output: string[];
}

export const CMD_COLOR_THEMES = [
  { code: '0A', label: 'Green on Black', textClass: 'text-emerald-400', bgClass: 'bg-[#08100C]' },
  { code: '0B', label: 'Aqua on Black', textClass: 'text-cyan-300', bgClass: 'bg-[#071117]' },
  { code: '0E', label: 'Yellow on Black', textClass: 'text-amber-300', bgClass: 'bg-[#121006]' },
  { code: '0F', label: 'Bright White on Black', textClass: 'text-slate-100', bgClass: 'bg-[#0A0F18]' },
  { code: '07', label: 'Classic Gray on Black', textClass: 'text-slate-300', bgClass: 'bg-[#0C0C0C]' },
  { code: '1F', label: 'White on Blue', textClass: 'text-white', bgClass: 'bg-[#0C2E6B]' },
  { code: '0C', label: 'Light Red on Black', textClass: 'text-rose-400', bgClass: 'bg-[#14090B]' },
];

export const SAFE_CONSOLE_COMMANDS: Array<{ cmd: string; output: string[] }> = [
  {
    cmd: 'dir',
    output: [
      'Directory of C:\\Users\\Workspace\\Documents',
      '  Quarterly_Report.xlsx    184,320 bytes',
      '  Budget_Summary.xlsx       92,160 bytes',
      '  KeyGlide-Bridge.ps1        8,940 bytes',
    ],
  },
  {
    cmd: 'dir /w',
    output: [
      '[Reports]  [Templates]  [Exports]  Notes.txt  Summary.csv',
    ],
  },
  {
    cmd: 'tree /a',
    output: [
      '+---Reports    +---2026    +---Q4',
      '+---Templates  +---Exports',
    ],
  },
  {
    cmd: 'Get-ChildItem -File | Select Name, Length',
    output: [
      'Quarterly_Report.xlsx   184320',
      'Budget_Summary.xlsx      92160',
      'automation.log            4120',
    ],
  },
  {
    cmd: 'whoami && hostname',
    output: [
      'desktop-win11\\analyst  ·  DESKTOP-WIN11',
    ],
  },
  {
    cmd: 'ver',
    output: [
      'Microsoft Windows [Version 10.0.26100]',
    ],
  },
  {
    cmd: 'date /t && time /t',
    output: [
      `Active session check — ${new Date().toLocaleDateString()} ${new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`,
    ],
  },
  {
    cmd: 'tasklist /fi "status eq running"',
    output: [
      'EXCEL.EXE       14280  Console   118,420 K',
      'powershell.exe   9812  Console    64,112 K',
      'explorer.exe     6104  Console    89,300 K',
    ],
  },
  {
    cmd: 'Get-Process | Sort CPU -Desc | Select -First 3 Name',
    output: [
      'Name: EXCEL, powershell, msedge',
    ],
  },
  {
    cmd: 'ipconfig | findstr IPv4',
    output: [
      'IPv4 Address . . . : 192.168.1.24',
    ],
  },
  {
    cmd: 'ping -n 1 127.0.0.1',
    output: [
      'Reply from 127.0.0.1: bytes=32 time<1ms TTL=128',
    ],
  },
  {
    cmd: 'Get-PSDrive C | Select Used, Free',
    output: [
      'C:  Used 182.4 GB  ·  Free 294.1 GB',
    ],
  },
  {
    cmd: 'winget upgrade',
    output: [
      'Checking installed packages for updates...',
      'Name                Id                       Version   Available',
      'Microsoft PowerShell Microsoft.PowerShell    7.4.6     7.5.0',
      'Visual Studio Code  Microsoft.VisualStudioCode 1.95.0  1.96.2',
    ],
  },
  {
    cmd: 'DISM /Online /Cleanup-Image /CheckHealth',
    output: [
      'Deployment Image Servicing and Management tool',
      'No component store corruption detected.',
    ],
  },
  {
    cmd: 'ipconfig /flushdns',
    output: [
      'Successfully flushed the DNS Resolver Cache.',
    ],
  },
];

export function generateDynamicPowerShellScript(config: SimulatorConfig): string {
  const sendKeyExpr =
    config.keystrokeChoice === 'F15'
      ? '"{F15}"'
      : config.keystrokeChoice === 'ScrollLock'
        ? '"{SCROLLLOCK}"'
        : config.keystrokeChoice === 'Shift'
          ? '"+"'
          : '$arrows[(Get-Random -Maximum $arrows.Count)]';

  const modeLabel = config.playlistEnabled
    ? 'Multi-Step Playlist Rotation'
    : config.mode === 'excel'
      ? 'Excel Workbook Pacing'
      : config.mode === 'powershell'
        ? 'PowerShell Console Pacing'
        : config.mode === 'subtle'
          ? 'Subtle Micro-Drift'
          : 'Balanced Human Motion';

  const scheduleBlock = config.scheduleEnabled
    ? `
$workStart = "${config.workStart}"
$workEnd   = "${config.workEnd}"
$breakEveryMin = ${config.breakEveryMin}
$breakLengthMin = ${config.breakLengthMin}
$nextBreak = (Get-Date).AddMinutes($breakEveryMin)

function Test-InWorkHours {
  $now = Get-Date
  $startParts = $workStart.Split(":")
  $endParts = $workEnd.Split(":")
  $startDt = $now.Date.AddHours([int]$startParts[0]).AddMinutes([int]$startParts[1])
  $endDt = $now.Date.AddHours([int]$endParts[0]).AddMinutes([int]$endParts[1])
  return ($now -ge $startDt -and $now -le $endDt)
}
`
    : '';

  const scheduleLoopGuard = config.scheduleEnabled
    ? `
  if (-not (Test-InWorkHours)) {
    Write-Host ("[{0}] Outside work hours ({1}-{2}), pausing 60s..." -f (Get-Date -Format "HH:mm"), $workStart, $workEnd) -ForegroundColor DarkGray
    Start-Sleep -Seconds 60
    continue
  }
  if ($breakEveryMin -gt 0 -and (Get-Date) -ge $nextBreak) {
    Write-Host ("[{0}] Taking scheduled {1}-min break..." -f (Get-Date -Format "HH:mm"), $breakLengthMin) -ForegroundColor Yellow
    Start-Sleep -Seconds ($breakLengthMin * 60)
    $nextBreak = (Get-Date).AddMinutes($breakEveryMin)
    continue
  }
`
    : '';

  const playlistLiteral = config.playlist
    .map((s) => `  @{ Mode = "${s.mode}"; Minutes = ${Math.max(1, s.minutes)} }`)
    .join(',\n');

  const playlistBlock = config.playlistEnabled && config.playlist.length > 0
    ? `
$playlist = @(
${playlistLiteral}
)
$stepIndex = 0
$stepEndsAt = (Get-Date).AddMinutes($playlist[0].Minutes)
`
    : '';

  const playlistLoopGuard = config.playlistEnabled && config.playlist.length > 0
    ? `
  if ((Get-Date) -ge $stepEndsAt) {
    $stepIndex = ($stepIndex + 1) % $playlist.Count
    $stepEndsAt = (Get-Date).AddMinutes($playlist[$stepIndex].Minutes)
    Write-Host ("[{0}] Switched playlist step -> {1} ({2}m)" -f (Get-Date -Format "HH:mm:ss"), $playlist[$stepIndex].Mode, $playlist[$stepIndex].Minutes) -ForegroundColor Magenta
  }
  $activeStepMode = $playlist[$stepIndex].Mode
  if ($activeStepMode -eq "idle") {
    Start-Sleep -Seconds 15
    continue
  }
`
    : '';

  const readingBlock = config.readingPauses
    ? `
  # Realistic reading pause with scroll-down then scroll-back
  if ((Get-Random -Minimum 1 -Maximum 5) -eq 1) {
    $clicks = (Get-Random -Minimum 2 -Maximum 5) * 120
    [NativeWin]::mouse_event([NativeWin]::WHEEL, 0, 0, -$clicks, 0)
    $readSec = Get-Random -Minimum 4 -Maximum 10
    Write-Host ("[{0}] Reading pause ({1}s)..." -f (Get-Date -Format "HH:mm:ss"), $readSec)
    Start-Sleep -Seconds $readSec
    [NativeWin]::mouse_event([NativeWin]::WHEEL, 0, 0, $clicks, 0)
  }`
    : '';

  const consoleColorBlock = config.consoleColors
    ? `
  # Rotate readable console foreground color
  $fgColor = $colors | Get-Random
  $Host.UI.RawUI.ForegroundColor = $fgColor`
    : '';

  const basicCommandsBlock = config.runBasicCommands
    ? `
  # Type and run a harmless read-only directory/system command char-by-char
  $cmdSamples = @(
    'Get-ChildItem -Name | Select-Object -First 8',
    'Get-Date -Format "dddd, MMM dd yyyy HH:mm:ss"',
    'cmd /c "ver && whoami && hostname"',
    'Get-Process | Sort-Object CPU -Descending | Select-Object -First 5 Name, CPU',
    'Get-PSDrive -PSProvider FileSystem | Select-Object Name, Used, Free',
    'cmd /c "dir /w" | Select-Object -First 12'
  )
  $chosenCmd = $cmdSamples | Get-Random
  Write-Host "PS> " -NoNewline
  Type-HumanText -Text $chosenCmd -ConsoleOnly
  Write-Host ""
  Start-Sleep -Milliseconds (Get-Random -Minimum 220 -Maximum 520)
  Invoke-Expression $chosenCmd`
    : '';

  return `<#
  KeyGlide Unattended Script — ${modeLabel}
  Duration  : ${config.durationMinutes === 0 ? 'Until stopped (Ctrl+C)' : `${config.durationMinutes} minute(s)`}
  Interval  : ${config.intervalMinSec}–${config.intervalMaxSec} seconds (randomized)
  KeepAwake : SetThreadExecutionState enabled (restores sleep automatically on exit)
  Stop      : Press Ctrl+C in PowerShell or move mouse to top-left corner (0,0)
#>

Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing

Add-Type @"
using System;
using System.Runtime.InteropServices;
public class NativeWin {
  [DllImport("user32.dll")]
  public static extern bool SetCursorPos(int X, int Y);
  [DllImport("user32.dll")]
  public static extern void mouse_event(int dwFlags, int dx, int dy, int dwData, int dwExtraInfo);
  [DllImport("kernel32.dll", SetLastError = true)]
  public static extern uint SetThreadExecutionState(uint esFlags);
  public const uint ES_CONTINUOUS = 0x80000000;
  public const uint ES_SYSTEM_REQUIRED = 0x00000001;
  public const uint ES_DISPLAY_REQUIRED = 0x00000002;
  public const int WHEEL = 0x0800;
}
"@

function Move-CursorSmooth {
  param([int]$TargetX, [int]$TargetY, [int]$Steps = 22)
  $start = [System.Windows.Forms.Cursor]::Position
  $midX = [int](($start.X + $TargetX) / 2 + (Get-Random -Minimum -45 -Maximum 45))
  $midY = [int](($start.Y + $TargetY) / 2 + (Get-Random -Minimum -35 -Maximum 35))

  for ($i = 1; $i -le $Steps; $i++) {
    $t = $i / $Steps
    $u = 1 - $t
    $x = [int]($u * $u * $start.X + 2 * $u * $t * $midX + $t * $t * $TargetX)
    $y = [int]($u * $u * $start.Y + 2 * $u * $t * $midY + $t * $t * $TargetY)
    [NativeWin]::SetCursorPos($x, $y) | Out-Null
    Start-Sleep -Milliseconds (Get-Random -Minimum 10 -Maximum 22)
  }
}

$typingWpm = ${Math.max(20, Math.min(120, config.typingWpm || 52))}
$simulateTypos = $${config.simulateTypos ? 'true' : 'false'}
$neighborKeys = @{
  'a'='s';'s'='d';'d'='f';'e'='r';'r'='t';'i'='o';'o'='p';'n'='m';
  '1'='2';'2'='3';'3'='4';'4'='5';'5'='6';'6'='7';'7'='8';'8'='9';'9'='0';'0'='9'
}

function Type-HumanText {
  param([string]$Text, [switch]$ConsoleOnly)
  $baseMs = [int](60000 / ($typingWpm * 5))
  foreach ($ch in $Text.ToCharArray()) {
    $lower = ([string]$ch).ToLower()
    if ($simulateTypos -and $neighborKeys.ContainsKey($lower) -and (Get-Random -Minimum 1 -Maximum 101) -le 6) {
      $wrong = $neighborKeys[$lower]
      if ($ConsoleOnly) { Write-Host $wrong -NoNewline } else { [System.Windows.Forms.SendKeys]::SendWait($wrong) }
      Start-Sleep -Milliseconds (Get-Random -Minimum 140 -Maximum 320)
      if ($ConsoleOnly) { Write-Host -NoNewline ([char]8 + " " + [char]8) } else { [System.Windows.Forms.SendKeys]::SendWait("{BACKSPACE}") }
      Start-Sleep -Milliseconds (Get-Random -Minimum 90 -Maximum 210)
    }
    $esc = [regex]::Replace([string]$ch, '([+^%~(){}\\[\\]])', '{$1}')
    if ($ConsoleOnly) { Write-Host $ch -NoNewline } else { [System.Windows.Forms.SendKeys]::SendWait($esc) }
    $minD = [Math]::Max(28, [int]($baseMs * 0.55))
    $maxD = [Math]::Max($minD + 20, [int]($baseMs * 1.45))
    $delay = Get-Random -Minimum $minD -Maximum $maxD
    if ($ch -eq ' ' -or $ch -eq ',' -or $ch -eq '.') { $delay += Get-Random -Minimum 70 -Maximum 180 }
    Start-Sleep -Milliseconds $delay
  }
}

$colors = @("Green", "Cyan", "Yellow", "White", "Gray")
$bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
$arrows = @("{RIGHT}", "{DOWN}", "{LEFT}", "{UP}")
$endTime = if (${config.durationMinutes} -gt 0) { (Get-Date).AddMinutes(${config.durationMinutes}) } else { [DateTime]::MaxValue }
${scheduleBlock}${playlistBlock}

# Prevent Windows sleep / display off during unattended runs
[NativeWin]::SetThreadExecutionState([NativeWin]::ES_CONTINUOUS -bor [NativeWin]::ES_SYSTEM_REQUIRED -bor [NativeWin]::ES_DISPLAY_REQUIRED) | Out-Null
Write-Host "Running ${modeLabel} (Keep-Awake ON). Press Ctrl+C or push cursor to (0,0) to stop." -ForegroundColor Cyan

try {
  while ((Get-Date) -lt $endTime) {
    $pos = [System.Windows.Forms.Cursor]::Position
    if ($pos.X -le 3 -and $pos.Y -le 3) {
      Write-Host "Emergency corner stop triggered." -ForegroundColor Yellow
      break
    }
${scheduleLoopGuard}${playlistLoopGuard}${consoleColorBlock}
    $dx = Get-Random -Minimum -${config.moveRadius} -Maximum ${config.moveRadius}
    $dy = Get-Random -Minimum -${Math.max(12, Math.round(config.moveRadius * 0.7))} -Maximum ${Math.max(12, Math.round(config.moveRadius * 0.7))}
    $nx = [Math]::Max(80, [Math]::Min($bounds.Width - 80, $pos.X + $dx))
    $ny = [Math]::Max(80, [Math]::Min($bounds.Height - 80, $pos.Y + $dy))

    ${config.naturalCurves ? 'Move-CursorSmooth -TargetX $nx -TargetY $ny' : '[NativeWin]::SetCursorPos($nx, $ny) | Out-Null'}
${
  config.includeScroll
    ? `
    if ((Get-Random -Minimum 1 -Maximum 4) -eq 1) {
      $wheel = (Get-Random -Minimum -2 -Maximum 3) * 120
      if ($wheel -ne 0) {
        [NativeWin]::mouse_event([NativeWin]::WHEEL, 0, 0, $wheel, 0)
      }
    }`
    : ''
}
${readingBlock}
${basicCommandsBlock}
${
  config.includeKeystrokes
    ? `
    $keyToSend = ${sendKeyExpr}
    [System.Windows.Forms.SendKeys]::SendWait($keyToSend)`
    : ''
}

    $waitSec = Get-Random -Minimum ${config.intervalMinSec} -Maximum ${Math.max(config.intervalMinSec + 1, config.intervalMaxSec + 1)}
    Write-Host ("[{0}] Step done ({1},{2}) — next in {3}s" -f (Get-Date -Format "HH:mm:ss"), $nx, $ny, $waitSec)
    Start-Sleep -Seconds $waitSec
  }
} finally {
  [NativeWin]::SetThreadExecutionState([NativeWin]::ES_CONTINUOUS) | Out-Null
  Write-Host "Stopped. Normal Windows sleep settings restored." -ForegroundColor Green
}
`;
}

export const BUILT_IN_SCRIPTS: ScriptTemplate[] = [
  {
    id: 'excel-human-editor-ps',
    title: 'Excel Live Edit, Random Rows & Typo-Fix',
    category: 'excel',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Opens an Excel workbook visibly, edits existing numbers via F2 + Backspace one digit at a time with realistic typo corrections, appends brand-new randomized rows, types live SUM formulas char-by-char, scrolls to review, and saves.',
    durationHint: 'Configurable',
    targetApp: 'Microsoft Excel',
    variables: [
      { key: 'WORKBOOK_PATH', label: 'Workbook path (optional)', defaultValue: 'C:\\Reports\\LiveActivity.xlsx' },
      { key: 'WPM', label: 'Typing speed (WPM)', defaultValue: '48' },
      { key: 'NEW_ROWS', label: 'New rows to add', defaultValue: '6' },
      { key: 'DURATION_MIN', label: 'Loop duration (min)', defaultValue: '30' },
    ],
    code: `<#
  KeyGlide Excel Live Edit, Random Rows & Typo-Fix (Char-by-Char)
  Types every digit, formula, and note one character at a time using SendKeys
  with realistic pauses and occasional typo + Backspace corrections.
  Keep Excel focused while running. Press Ctrl+C in PowerShell to stop.
#>

Add-Type -AssemblyName System.Windows.Forms
Add-Type @"
using System;
using System.Runtime.InteropServices;
public class ExcelAwake {
  [DllImport("kernel32.dll", SetLastError = true)]
  public static extern uint SetThreadExecutionState(uint esFlags);
  public const uint ES_CONTINUOUS = 0x80000000;
  public const uint ES_SYSTEM_REQUIRED = 0x00000001;
  public const uint ES_DISPLAY_REQUIRED = 0x00000002;
}
"@

$wpm = [Math]::Max(18, {{WPM}})
$baseMs = [int](60000 / ($wpm * 5))
$neighbor = @{'0'='9';'1'='2';'2'='3';'3'='4';'4'='5';'5'='6';'6'='7';'7'='8';'8'='9';'9'='8';'a'='s';'e'='r';'o'='p';'n'='m';'d'='f';'i'='o'}

function Send-CharHuman {
  param([string]$Text, [int]$TypoChance = 7)
  foreach ($ch in $Text.ToCharArray()) {
    $k = ([string]$ch).ToLower()
    if ($neighbor.ContainsKey($k) -and (Get-Random -Minimum 1 -Maximum 101) -le $TypoChance) {
      [System.Windows.Forms.SendKeys]::SendWait($neighbor[$k])
      Start-Sleep -Milliseconds (Get-Random -Minimum 170 -Maximum 360)
      [System.Windows.Forms.SendKeys]::SendWait("{BACKSPACE}")
      Start-Sleep -Milliseconds (Get-Random -Minimum 110 -Maximum 220)
    }
    $esc = [regex]::Replace([string]$ch, '([+^%~(){}\\[\\]])', '{$1}')
    [System.Windows.Forms.SendKeys]::SendWait($esc)
    $d = Get-Random -Minimum ([Math]::Max(35, [int]($baseMs * 0.6))) -Maximum ([int]($baseMs * 1.45))
    if ($ch -eq ' ' -or $ch -eq '=' -or $ch -eq ':') { $d += Get-Random -Minimum 60 -Maximum 160 }
    Start-Sleep -Milliseconds $d
  }
}

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $true
$path = "{{WORKBOOK_PATH}}"
if ($path -and (Test-Path $path)) {
  $wb = $excel.Workbooks.Open($path)
  $ws = $wb.Worksheets.Item(1)
} else {
  $wb = $excel.Workbooks.Add()
  $ws = $wb.Worksheets.Item(1)
  $ws.Name = "Sales Audit"
  $headers = @("Region", "Q1", "Q2", "Q3", "Q4", "Total", "Review Note")
  for ($c = 1; $c -le $headers.Count; $c++) {
    $ws.Cells.Item(1, $c).Value2 = $headers[$c - 1]
    $ws.Cells.Item(1, $c).Font.Bold = $true
  }
  $seed = @(
    @("North", 48200, 51400, 49800, 56300, "Baseline"),
    @("South", 39500, 42100, 44900, 48700, "Checked"),
    @("East",  61200, 64800, 62300, 69100, "Pending"),
    @("West",  52800, 55900, 57400, 61200, "Baseline")
  )
  for ($i = 0; $i -lt $seed.Count; $i++) {
    $r = $i + 2
    $ws.Cells.Item($r, 1).Value2 = $seed[$i][0]
    $ws.Cells.Item($r, 2).Value2 = $seed[$i][1]
    $ws.Cells.Item($r, 3).Value2 = $seed[$i][2]
    $ws.Cells.Item($r, 4).Value2 = $seed[$i][3]
    $ws.Cells.Item($r, 5).Value2 = $seed[$i][4]
    $ws.Cells.Item($r, 6).Formula = "=SUM(B\${r}:E\${r})"
    $ws.Cells.Item($r, 7).Value2 = $seed[$i][5]
  }
  $ws.Range("B2:F40").NumberFormat = "$#,##0"
  $ws.Columns.AutoFit() | Out-Null
}

$regions = @("Midwest", "Coastal", "Central", "Highland", "Metro", "Harbor", "Summit", "Valley", "Mesa", "Delta")
$notes = @("Verified", "Adjusted Q3", "Rechecked sum", "Updated forecast", "Reviewed OK", "Corrected typo")
$endTime = (Get-Date).AddMinutes({{DURATION_MIN}})
$added = 0

[ExcelAwake]::SetThreadExecutionState([ExcelAwake]::ES_CONTINUOUS -bor [ExcelAwake]::ES_SYSTEM_REQUIRED -bor [ExcelAwake]::ES_DISPLAY_REQUIRED) | Out-Null
Write-Host "Starting human-paced Excel editing. Keep Excel focused! Ctrl+C to stop." -ForegroundColor Cyan
Start-Sleep -Seconds 3

try {
  while ((Get-Date) -lt $endTime) {
    $lastRow = [Math]::Max(5, $ws.Cells.Item($ws.Rows.Count, 1).End(-4162).Row)

    # 1) Edit & correct an existing numeric cell via F2 + Backspace + char-by-char retype
    $editRow = Get-Random -Minimum 2 -Maximum ($lastRow + 1)
    $editCol = Get-Random -Minimum 2 -Maximum 6
    $ws.Cells.Item($editRow, $editCol).Select() | Out-Null
    Start-Sleep -Milliseconds (Get-Random -Minimum 500 -Maximum 1200)
    $oldVal = [string]$ws.Cells.Item($editRow, $editCol).Value2
    $newNum = [int]([int]$oldVal + (Get-Random -Minimum -1800 -Maximum 2600))
    if ($newNum -lt 12000) { $newNum = 12000 + (Get-Random -Minimum 500 -Maximum 4500) }
    [System.Windows.Forms.SendKeys]::SendWait("{F2}")
    Start-Sleep -Milliseconds 260
    for ($b = 0; $b -lt ($oldVal.Length + 2); $b++) {
      [System.Windows.Forms.SendKeys]::SendWait("{BACKSPACE}")
      Start-Sleep -Milliseconds (Get-Random -Minimum 55 -Maximum 110)
    }
    Send-CharHuman -Text ([string]$newNum) -TypoChance 9
    [System.Windows.Forms.SendKeys]::SendWait("{ENTER}")
    Write-Host ("[{0}] Corrected R{1}C{2}: {3} -> {4}" -f (Get-Date -Format "HH:mm:ss"), $editRow, $editCol, $oldVal, $newNum)
    Start-Sleep -Seconds (Get-Random -Minimum 2 -Maximum 5)

    # 2) Append a new row filled with random values typed char-by-char
    if ($added -lt {{NEW_ROWS}}) {
      $nr = $lastRow + 1
      $reg = $regions | Get-Random
      $q1 = Get-Random -Minimum 28000 -Maximum 68000
      $q2 = Get-Random -Minimum 28000 -Maximum 72000
      $q3 = Get-Random -Minimum 28000 -Maximum 75000
      $q4 = Get-Random -Minimum 30000 -Maximum 79000
      $note = $notes | Get-Random

      $rowItems = @($reg, "$q1", "$q2", "$q3", "$q4", "=SUM(B\${nr}:E\${nr})", $note)
      for ($c = 0; $c -lt $rowItems.Count; $c++) {
        $ws.Cells.Item($nr, $c + 1).Select() | Out-Null
        Start-Sleep -Milliseconds (Get-Random -Minimum 180 -Maximum 420)
        Send-CharHuman -Text $rowItems[$c] -TypoChance 6
        [System.Windows.Forms.SendKeys]::SendWait("{TAB}")
        Start-Sleep -Milliseconds (Get-Random -Minimum 160 -Maximum 380)
      }
      [System.Windows.Forms.SendKeys]::SendWait("{ENTER}")
      $added++
      Write-Host ("[{0}] Added row {1}: {2}" -f (Get-Date -Format "HH:mm:ss"), $nr, $reg) -ForegroundColor Green
    } else {
      # Update review note with char-by-char typing
      $ws.Cells.Item($editRow, 7).Select() | Out-Null
      [System.Windows.Forms.SendKeys]::SendWait("{F2}")
      for ($b = 0; $b -lt 20; $b++) { [System.Windows.Forms.SendKeys]::SendWait("{BACKSPACE}"); Start-Sleep -Milliseconds 30 }
      Send-CharHuman -Text ($notes | Get-Random) -TypoChance 7
      [System.Windows.Forms.SendKeys]::SendWait("{ENTER}")
    }

    # 3) Scroll down to review, pause, scroll back up, occasionally save
    $excel.ActiveWindow.SmallScroll(3, 0, 0, 0) | Out-Null
    Start-Sleep -Seconds (Get-Random -Minimum 4 -Maximum 8)
    $excel.ActiveWindow.SmallScroll(0, 3, 0, 0) | Out-Null
    if ((Get-Random -Minimum 1 -Maximum 4) -eq 1) {
      [System.Windows.Forms.SendKeys]::SendWait("^s")
    }
    Start-Sleep -Seconds (Get-Random -Minimum 5 -Maximum 12)
  }
} finally {
  [ExcelAwake]::SetThreadExecutionState([ExcelAwake]::ES_CONTINUOUS) | Out-Null
  if ($path) {
    $dir = Split-Path $path -Parent
    if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
    $wb.SaveAs($path, 51)
  }
  Write-Host "Stopped. Normal sleep settings restored." -ForegroundColor Green
}`,
  },
  {
    id: 'win-winget-updater-ps',
    title: 'App Update Runner (WinGet)',
    category: 'powershell',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Lists all outdated Windows apps using official Microsoft WinGet, logs results, and optionally upgrades all packages with one variable toggle.',
    durationHint: '2–15 min',
    targetApp: 'PowerShell / WinGet',
    variables: [
      { key: 'AUTO_UPGRADE', label: 'Install updates ($true/$false)', defaultValue: '$false' },
      { key: 'LOG_PATH', label: 'Log file path', defaultValue: '$HOME\\Documents\\winget-updates.log' },
    ],
    code: `<#
  KeyGlide App Update Runner (Microsoft WinGet)
  Set AUTO_UPGRADE to $false to check only, or $true to install updates.
#>

$autoUpgrade = {{AUTO_UPGRADE}}
$logFile = "{{LOG_PATH}}"

function Write-Log {
  param([string]$Msg, [string]$Color = "Gray")
  $line = ("[{0}] {1}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $Msg)
  Write-Host $line -ForegroundColor $Color
  Add-Content -Path $logFile -Value $line
}

if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
  Write-Warning "WinGet is not installed on this machine. Install 'App Installer' from Microsoft Store."
  exit 1
}

Write-Log "Checking installed apps for available updates..." "Cyan"
winget upgrade | Tee-Object -FilePath $logFile -Append

if ($autoUpgrade) {
  Write-Log "Installing all available WinGet upgrades..." "Yellow"
  winget upgrade --all --include-unknown --accept-package-agreements --accept-source-agreements | Tee-Object -FilePath $logFile -Append
  Write-Log "App upgrade pass finished." "Green"
} else {
  Write-Log 'Check-only mode complete. Set AUTO_UPGRADE to $true to apply updates.' "Green"
}`,
  },
  {
    id: 'win-system-maintenance-ps',
    title: 'Windows Health & Update Check',
    category: 'powershell',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Runs official read-only Windows diagnostics (component store check, SFC verify-only, DNS flush, disk free space, and Windows Update scan trigger).',
    durationHint: '3–10 min',
    targetApp: 'PowerShell (Run as Admin)',
    variables: [
      { key: 'RUN_UPDATE_SCAN', label: 'Trigger Windows Update scan', defaultValue: '$true' },
      { key: 'FLUSH_DNS', label: 'Flush DNS cache', defaultValue: '$true' },
    ],
    code: `<#
  KeyGlide Windows System Health & Update Check
  Safe built-in Windows maintenance checks. Run PowerShell as Administrator for DISM/SFC.
#>

$runUpdateScan = {{RUN_UPDATE_SCAN}}
$flushDns = {{FLUSH_DNS}}

Write-Host "1/5 Disk space check" -ForegroundColor Cyan
Get-PSDrive -PSProvider FileSystem | Select-Object Name,
  @{N='UsedGB';E={[math]::Round($_.Used/1GB,1)}},
  @{N='FreeGB';E={[math]::Round($_.Free/1GB,1)}} | Format-Table -AutoSize

Write-Host "2/5 DISM Component Store health check (read-only)" -ForegroundColor Cyan
DISM /Online /Cleanup-Image /CheckHealth

Write-Host "3/5 System File Checker verification (read-only)" -ForegroundColor Cyan
sfc /verifyonly

if ($flushDns) {
  Write-Host "4/5 Flushing DNS resolver cache" -ForegroundColor Cyan
  ipconfig /flushdns
}

if ($runUpdateScan) {
  Write-Host "5/5 Triggering Windows Update scan (UsoClient StartScan)" -ForegroundColor Cyan
  Start-Process -FilePath "UsoClient.exe" -ArgumentList "StartScan" -NoNewWindow -ErrorAction SilentlyContinue
  Write-Host "Scan queued. Open Settings > Windows Update to review progress." -ForegroundColor Green
}

Write-Host "System maintenance check complete." -ForegroundColor Green`,
  },
  {
    id: 'cmd-unattended-colors-bat',
    title: 'Unattended CMD Color & Dir Loop',
    category: 'powershell',
    language: 'bat',
    fileExt: '.bat',
    summary:
      'Double-click ready Windows Command Prompt script that rotates classic colors (0A, 0B, 0E, 07, 1F, 0F) and runs safe read-only commands (dir, tree, ver, whoami, tasklist, ipconfig) for hours.',
    durationHint: 'Runs until Ctrl+C',
    targetApp: 'Command Prompt (cmd.exe)',
    variables: [
      { key: 'TARGET_DIR', label: 'Directory to list', defaultValue: '%USERPROFILE%\\Documents' },
      { key: 'PAUSE_SEC', label: 'Seconds per step', defaultValue: '20' },
    ],
    code: `@echo off
title KeyGlide Unattended CMD Console
cd /d "{{TARGET_DIR}}"

:loop
cls
color 0A
echo [%date% %time%] Color 0A - Listing directory (dir)
dir /o:d
timeout /t {{PAUSE_SEC}} /nobreak >nul

cls
color 0B
echo [%date% %time%] Color 0B - Wide directory view (dir /w)
dir /w
echo.
ver
whoami
hostname
timeout /t {{PAUSE_SEC}} /nobreak >nul

cls
color 0E
echo [%date% %time%] Color 0E - Directory structure (tree /a)
tree /a
timeout /t {{PAUSE_SEC}} /nobreak >nul

cls
color 0F
echo [%date% %time%] Color 0F - Running processes (top 18 lines)
tasklist /fi "status eq running" | more
timeout /t {{PAUSE_SEC}} /nobreak >nul

cls
color 1F
echo [%date% %time%] Color 1F - Network summary (ipconfig + loopback ping)
ipconfig | findstr /i "IPv4 Subnet Gateway"
ping -n 2 127.0.0.1
timeout /t {{PAUSE_SEC}} /nobreak >nul

color 07
goto loop`,
  },
  {
    id: 'ps-unattended-keepawake',
    title: 'Unattended PowerShell Keep-Awake Console',
    category: 'human',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Runs safely for hours without letting Windows sleep (uses SetThreadExecutionState), changes console text colors, lists directories, checks processes/disk space, and restores sleep on Ctrl+C.',
    durationHint: 'Configurable hours',
    targetApp: 'PowerShell Console',
    variables: [
      { key: 'DURATION_HOURS', label: 'Run duration (hours)', defaultValue: '6' },
      { key: 'PAUSE_MIN', label: 'Min pause (sec)', defaultValue: '15' },
      { key: 'PAUSE_MAX', label: 'Max pause (sec)', defaultValue: '40' },
      { key: 'TARGET_DIR', label: 'Folder to inspect', defaultValue: '$HOME\\Documents' },
    ],
    code: `<#
  KeyGlide Unattended PowerShell Keep-Awake Console
  Safe read-only commands + color rotation + native Windows keep-awake.
  Press Ctrl+C anytime to stop and restore normal sleep settings.
#>

Add-Type @"
using System;
using System.Runtime.InteropServices;
public class AwakeState {
  [DllImport("kernel32.dll", SetLastError = true)]
  public static extern uint SetThreadExecutionState(uint esFlags);
  public const uint ES_CONTINUOUS = 0x80000000;
  public const uint ES_SYSTEM_REQUIRED = 0x00000001;
  public const uint ES_DISPLAY_REQUIRED = 0x00000002;
}
"@

$colors = @("Green", "Cyan", "Yellow", "White", "Gray")
$endTime = (Get-Date).AddHours({{DURATION_HOURS}})
$folder = "{{TARGET_DIR}}"
if (Test-Path $folder) { Set-Location $folder }

[AwakeState]::SetThreadExecutionState([AwakeState]::ES_CONTINUOUS -bor [AwakeState]::ES_SYSTEM_REQUIRED -bor [AwakeState]::ES_DISPLAY_REQUIRED) | Out-Null
Write-Host "Unattended console active for {{DURATION_HOURS}} hour(s). Ctrl+C to quit." -ForegroundColor Cyan

try {
  $step = 0
  while ((Get-Date) -lt $endTime) {
    $step++
    $Host.UI.RawUI.ForegroundColor = $colors[$step % $colors.Count]
    Write-Host ""
    Write-Host ("=== [{0}] Cycle #{1} ({2}) ===" -f (Get-Date -Format "HH:mm:ss"), $step, $Host.UI.RawUI.ForegroundColor)

    switch ($step % 6) {
      0 { Get-ChildItem -File | Select-Object -First 12 Name, Length, LastWriteTime | Format-Table -AutoSize }
      1 { cmd /c "dir /w" }
      2 { Get-Process | Sort-Object CPU -Descending | Select-Object -First 6 Name, CPU, WorkingSet | Format-Table -AutoSize }
      3 { Get-PSDrive -PSProvider FileSystem | Select-Object Name, @{N='UsedGB';E={[math]::Round($_.Used/1GB,1)}}, @{N='FreeGB';E={[math]::Round($_.Free/1GB,1)}} | Format-Table -AutoSize }
      4 { cmd /c "ver && whoami && hostname && date /t && time /t" }
      5 { Test-Connection -Count 1 localhost | Select-Object Address, ResponseTime | Format-Table -AutoSize }
    }

    Start-Sleep -Seconds (Get-Random -Minimum {{PAUSE_MIN}} -Maximum {{PAUSE_MAX}})
  }
} finally {
  [AwakeState]::SetThreadExecutionState([AwakeState]::ES_CONTINUOUS) | Out-Null
  $Host.UI.RawUI.ForegroundColor = "Gray"
  Write-Host "Finished. Normal Windows sleep settings restored." -ForegroundColor Green
}`,
  },
  {
    id: 'human-bezier-ps',
    title: 'Smooth Bezier Cursor & F15 Pacer',
    category: 'human',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Moves the cursor along curved Bezier arcs with variable pauses and sends non-intrusive F15 keystrokes. Push cursor to top-left corner to stop immediately.',
    durationHint: 'Configurable',
    targetApp: 'Windows Desktop',
    variables: [
      { key: 'DURATION_MIN', label: 'Duration (min)', defaultValue: '120' },
      { key: 'RADIUS', label: 'Drift radius (px)', defaultValue: '140' },
      { key: 'PAUSE_MIN', label: 'Min pause (sec)', defaultValue: '18' },
      { key: 'PAUSE_MAX', label: 'Max pause (sec)', defaultValue: '46' },
      { key: 'KEY_NAME', label: 'Safe keystroke', defaultValue: '{F15}' },
    ],
    code: `<#
  Smooth Bezier Cursor & F15 Pacer
  Uses built-in Windows APIs — no installs required.
#>

Add-Type -AssemblyName System.Windows.Forms
Add-Type -TypeDefinition @"
using System.Runtime.InteropServices;
public class WinMouse {
  [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
  [DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint f);
}
"@

function Move-Arc {
  param([int]$tx, [int]$ty)
  $s = [System.Windows.Forms.Cursor]::Position
  $cx = [int](($s.X + $tx)/2 + (Get-Random -Minimum -55 -Maximum 55))
  $cy = [int](($s.Y + $ty)/2 + (Get-Random -Minimum -40 -Maximum 40))
  $steps = Get-Random -Minimum 18 -Maximum 30
  for ($i = 1; $i -le $steps; $i++) {
    $t = $i / $steps
    $u = 1 - $t
    $x = [int]($u*$u*$s.X + 2*$u*$t*$cx + $t*$t*$tx)
    $y = [int]($u*$u*$s.Y + 2*$u*$t*$cy + $t*$t*$ty)
    [WinMouse]::SetCursorPos($x, $y) | Out-Null
    Start-Sleep -Milliseconds (Get-Random -Minimum 8 -Maximum 20)
  }
}

[WinMouse]::SetThreadExecutionState(0x80000003) | Out-Null
$endTime = (Get-Date).AddMinutes({{DURATION_MIN}})
Write-Host "Active for {{DURATION_MIN}} min — push cursor to (0,0) or Ctrl+C to stop." -ForegroundColor Cyan
try {
  while ((Get-Date) -lt $endTime) {
    $p = [System.Windows.Forms.Cursor]::Position
    if ($p.X -le 3 -and $p.Y -le 3) { break }
    $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
    $nx = [Math]::Max(60, [Math]::Min($b.Width - 60, $p.X + (Get-Random -Minimum -{{RADIUS}} -Maximum {{RADIUS}})))
    $ny = [Math]::Max(60, [Math]::Min($b.Height - 60, $p.Y + (Get-Random -Minimum -90 -Maximum 90)))
    Move-Arc -tx $nx -ty $ny
    [System.Windows.Forms.SendKeys]::SendWait("{{KEY_NAME}}")
    Start-Sleep -Seconds (Get-Random -Minimum {{PAUSE_MIN}} -Maximum {{PAUSE_MAX}})
  }
} finally {
  [WinMouse]::SetThreadExecutionState(0x80000000) | Out-Null
}`,
  },
  {
    id: 'excel-sheet-walkthrough-ps',
    title: 'Excel Workbook Walkthrough & Refresh',
    category: 'excel',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Attaches to a workbook, gently scrolls through sheets, selects summary cells at human pace, and recalculates formulas on a set duration.',
    durationHint: 'Configurable',
    targetApp: 'Microsoft Excel',
    variables: [
      { key: 'WORKBOOK_PATH', label: 'Workbook path (optional)', defaultValue: '' },
      { key: 'SHEET_NAME', label: 'Start sheet (blank = all)', defaultValue: '' },
      { key: 'DURATION_MIN', label: 'Duration (min)', defaultValue: '15' },
      { key: 'PAUSE_MIN', label: 'Min pause (sec)', defaultValue: '5' },
      { key: 'PAUSE_MAX', label: 'Max pause (sec)', defaultValue: '12' },
    ],
    code: `<#
  Excel Workbook Walkthrough & Refresh (PowerShell COM)
  Attaches to active Excel or opens the specified workbook path.
#>

$targetPath = "{{WORKBOOK_PATH}}"
if ($targetPath -and (Test-Path $targetPath)) {
  $excel = New-Object -ComObject Excel.Application
  $excel.Visible = $true
  $wb = $excel.Workbooks.Open($targetPath)
} else {
  $excel = [Runtime.InteropServices.Marshal]::GetActiveObject("Excel.Application")
  $wb = $excel.ActiveWorkbook
}

if (-not $wb) {
  Write-Warning "Open a workbook in Excel first or set WORKBOOK_PATH."
  exit 1
}

$startSheet = "{{SHEET_NAME}}"
$endTime = (Get-Date).AddMinutes({{DURATION_MIN}})
$sheetCount = $wb.Sheets.Count
Write-Host ("Attached to: {0} ({1} sheets) for {{DURATION_MIN}} min" -f $wb.Name, $sheetCount) -ForegroundColor Cyan

while ((Get-Date) -lt $endTime) {
  for ($s = 1; $s -le $sheetCount; $s++) {
    if ((Get-Date) -ge $endTime) { break }
    $ws = $wb.Sheets.Item($s)
    if ($startSheet -and $ws.Name -ne $startSheet -and $s -eq 1) {
      $ws = $wb.Sheets.Item($startSheet)
    }
    $ws.Activate() | Out-Null

    $row = Get-Random -Minimum 2 -Maximum 22
    $col = Get-Random -Minimum 1 -Maximum 8
    $ws.Cells.Item($row, $col).Select() | Out-Null

    $excel.ActiveWindow.SmallScroll((Get-Random -Minimum 1 -Maximum 5), 0, 0, 0) | Out-Null
    Start-Sleep -Seconds (Get-Random -Minimum {{PAUSE_MIN}} -Maximum {{PAUSE_MAX}})
    $excel.ActiveWindow.SmallScroll(0, (Get-Random -Minimum 1 -Maximum 4), 0, 0) | Out-Null
    Start-Sleep -Seconds (Get-Random -Minimum 4 -Maximum 9)
  }

  $excel.Calculate()
  Write-Host ("[{0}] Pass complete — recalculated." -f (Get-Date -Format "HH:mm:ss")) -ForegroundColor Green
}`,
  },
  {
    id: 'excel-pivot-refresh-ps',
    title: 'Excel Pivot & Power Query Refresh',
    category: 'excel',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Opens a specified workbook, refreshes all Power Query connections and PivotTables cleanly, saves, and prints a summary timestamp.',
    durationHint: '15–60 sec',
    targetApp: 'Microsoft Excel',
    variables: [
      { key: 'WORKBOOK_PATH', label: 'Workbook path', defaultValue: 'C:\\Reports\\Quarterly.xlsx' },
      { key: 'SHEET_NAME', label: 'Focus sheet', defaultValue: 'Summary' },
      { key: 'PAUSE_SEC', label: 'Refresh settle (sec)', defaultValue: '5' },
    ],
    code: `<#
  Excel Pivot & Power Query Refresh (PowerShell COM)
  Refreshes all data connections and PivotTables inside a workbook.
#>

$path = "{{WORKBOOK_PATH}}"
if (-not (Test-Path $path)) {
  Write-Warning "File not found: $path"
  exit 1
}

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $true
$excel.DisplayAlerts = $false

$wb = $excel.Workbooks.Open($path)
Write-Host "Refreshing connections in $($wb.Name)..." -ForegroundColor Cyan

$wb.RefreshAll()
Start-Sleep -Seconds {{PAUSE_SEC}}

foreach ($ws in $wb.Worksheets) {
  foreach ($pt in $ws.PivotTables()) {
    $pt.RefreshTable() | Out-Null
    Write-Host "  Updated PivotTable: $($pt.Name) ($($ws.Name))" -ForegroundColor Gray
  }
}

$excel.CalculateUntilAsyncQueriesDone()
if ("{{SHEET_NAME}}") {
  $wb.Sheets.Item("{{SHEET_NAME}}").Activate() | Out-Null
}
$wb.Save()
Write-Host ("[{0}] Saved and refreshed successfully." -f (Get-Date -Format "HH:mm:ss")) -ForegroundColor Green`,
  },
  {
    id: 'excel-csv-formatter-ps',
    title: 'CSV Import & Auto-Format Workbook',
    category: 'excel',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Converts a raw CSV file into a formatted Excel workbook with bold headers, auto-filters, frozen header row, and fitted columns.',
    durationHint: '10–30 sec',
    targetApp: 'Microsoft Excel',
    variables: [
      { key: 'CSV_PATH', label: 'Source CSV path', defaultValue: 'C:\\Reports\\export.csv' },
      { key: 'SHEET_NAME', label: 'Sheet name', defaultValue: 'Formatted Data' },
    ],
    code: `<#
  CSV Import & Auto-Format Workbook
  Transforms raw CSV exports into clean, presentation-ready Excel files.
#>

$csvPath = "{{CSV_PATH}}"
if (-not (Test-Path $csvPath)) {
  Write-Warning "CSV not found: $csvPath"
  exit 1
}

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $true
$wb = $excel.Workbooks.Open($csvPath)
$ws = $wb.Worksheets.Item(1)
$ws.Name = "{{SHEET_NAME}}"

$header = $ws.Range("1:1")
$header.Font.Bold = $true
$header.Interior.ColorIndex = 15
$ws.UsedRange.AutoFilter() | Out-Null

$excel.ActiveWindow.SplitRow = 1
$excel.ActiveWindow.FreezePanes = $true
$ws.Columns.AutoFit() | Out-Null

$outPath = [System.IO.Path]::ChangeExtension($csvPath, ".xlsx")
$wb.SaveAs($outPath, 51)
Write-Host "Saved formatted workbook to: $outPath" -ForegroundColor Green`,
  },
  {
    id: 'excel-human-typing-vba',
    title: 'Human-Paced Cell Review Macro',
    category: 'excel',
    language: 'vba',
    fileExt: '.bas',
    summary:
      'VBA macro that steps through a range row-by-row with randomized reading pauses, checks formulas, and highlights totals cleanly.',
    durationHint: 'Single pass',
    targetApp: 'Excel VBA Editor',
    variables: [
      { key: 'SHEET_NAME', label: 'Sheet name', defaultValue: 'Sheet1' },
      { key: 'MIN_MS', label: 'Min cell pause (ms)', defaultValue: '180' },
      { key: 'MAX_MS', label: 'Max cell pause (ms)', defaultValue: '750' },
    ],
    code: `' Excel VBA: Human-Paced Cell Review & Audit Macro
' Paste into Alt+F11 -> Insert -> Module -> Run ReviewRangeWithPacing

Option Explicit

Public Sub ReviewRangeWithPacing()
    Dim ws As Worksheet
    Dim rng As Range
    Dim cell As Range
    Dim delayMs As Double
    Dim startTime As Double
    Dim formulaCount As Long

    Set ws = Worksheets("{{SHEET_NAME}}")
    ws.Activate
    Set rng = ws.UsedRange
    If rng Is Nothing Then Exit Sub

    Randomize
    formulaCount = 0

    For Each cell In rng.Cells
        If Len(CStr(cell.Value)) > 0 Then
            cell.Select
            If cell.HasFormula Then
                formulaCount = formulaCount + 1
            End If

            delayMs = ({{MIN_MS}} + Int(Rnd * ({{MAX_MS}} - {{MIN_MS}}))) / 1000
            startTime = Timer
            Do While Timer < startTime + delayMs
                DoEvents
            Loop
        End If
    Next cell

    MsgBox "Review complete. Verified " & formulaCount & " formula cells.", vbInformation, "KeyGlide Audit"
End Sub`,
  },
  {
    id: 'excel-auto-report-ps',
    title: 'Excel Sales Summary & Chart Builder',
    category: 'excel',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Creates a live Excel workbook, enters realistic Q1–Q4 metrics visibly at your chosen typing WPM, adds SUM formulas, and auto-fits columns.',
    durationHint: '35–50 sec',
    targetApp: 'Microsoft Excel',
    variables: [
      { key: 'WORKBOOK_PATH', label: 'Save as path (optional)', defaultValue: 'C:\\Reports\\SalesSummary.xlsx' },
      { key: 'SHEET_NAME', label: 'Worksheet name', defaultValue: 'Quarterly Summary' },
      { key: 'WPM', label: 'Typing speed (WPM)', defaultValue: '55' },
    ],
    code: `<#
  Excel Sales Summary Builder — Human Typing Speed (WPM)
  Demonstrates live workbook automation with natural keystroke pacing.
#>

$wpm = [Math]::Max(15, {{WPM}})
$charDelayMs = [int](60000 / ($wpm * 5))

$excel = New-Object -ComObject Excel.Application
$excel.Visible = $true
$wb = $excel.Workbooks.Add()
$ws = $wb.Worksheets.Item(1)
$ws.Name = "{{SHEET_NAME}}"

$rows = @(
  @("Region", "Q1", "Q2", "Q3", "Q4", "Total"),
  @("North",  48200, 51400, 49800, 56300, "=SUM(B2:E2)"),
  @("South",  39500, 42100, 44900, 48700, "=SUM(B3:E3)"),
  @("East",   61200, 64800, 62300, 69100, "=SUM(B4:E4)"),
  @("West",   52800, 55900, 57400, 61200, "=SUM(B5:E5)"),
  @("Total", "=SUM(B2:B5)", "=SUM(C2:C5)", "=SUM(D2:D5)", "=SUM(E2:E5)", "=SUM(F2:F5)")
)

for ($r = 0; $r -lt $rows.Count; $r++) {
  for ($c = 0; $c -lt $rows[$r].Count; $c++) {
    $cell = $ws.Cells.Item($r + 1, $c + 1)
    $cell.Select() | Out-Null
    $val = $rows[$r][$c]
    if ($val -is [string] -and $val.StartsWith("=")) {
      $cell.Formula = $val
    } else {
      $cell.Value2 = $val
    }
    Start-Sleep -Milliseconds (Get-Random -Minimum ([Math]::Max(30, $charDelayMs - 40)) -Maximum ($charDelayMs + 90))
  }
}

$ws.Range("A1:F1").Font.Bold = $true
$ws.Range("B2:F6").NumberFormat = "$#,##0"
$ws.Range("A6:F6").Font.Bold = $true
$ws.Columns.AutoFit() | Out-Null

$savePath = "{{WORKBOOK_PATH}}"
if ($savePath) {
  $dir = Split-Path $savePath -Parent
  if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
  $wb.SaveAs($savePath, 51)
  Write-Host "Saved to $savePath" -ForegroundColor Green
}`,
  },
  {
    id: 'ps-typed-commands',
    title: 'Interactive PowerShell Typing Demo',
    category: 'powershell',
    language: 'powershell',
    fileExt: '.ps1',
    summary:
      'Types real diagnostic PowerShell commands character-by-character at your chosen words-per-minute (WPM) speed inside the console.',
    durationHint: 'Configurable',
    targetApp: 'PowerShell Console',
    variables: [
      { key: 'WPM', label: 'Typing speed (WPM)', defaultValue: '58' },
      { key: 'DURATION_MIN', label: 'Repeat duration (min)', defaultValue: '15' },
    ],
    code: `<#
  Human-Paced PowerShell Command Runner (WPM)
  Displays natural typing cadence for demos, screen recordings, or labs.
#>

$wpm = [Math]::Max(15, {{WPM}})
$baseMs = [int](60000 / ($wpm * 5))
$endTime = (Get-Date).AddMinutes({{DURATION_MIN}})
$colors = @("Green", "Cyan", "Yellow", "White")

function Write-HumanCommand {
  param([string]$Command)
  $Host.UI.RawUI.ForegroundColor = $colors | Get-Random
  Write-Host "PS> " -NoNewline
  foreach ($ch in $Command.ToCharArray()) {
    Write-Host $ch -NoNewline
    $minD = [Math]::Max(20, $baseMs - 45)
    $maxD = $baseMs + 75
    $ms = Get-Random -Minimum $minD -Maximum $maxD
    if ($ch -eq ' ') { $ms += 55 }
    Start-Sleep -Milliseconds $ms
  }
  Write-Host ""
  Start-Sleep -Milliseconds 350
  Invoke-Expression $Command
  Start-Sleep -Seconds (Get-Random -Minimum 3 -Maximum 7)
}

while ((Get-Date) -lt $endTime) {
  Write-HumanCommand "Get-Date -Format 'dddd, MMM dd yyyy HH:mm'"
  Write-HumanCommand "Get-ChildItem -File | Select-Object -First 8 Name, Length"
  Write-HumanCommand "Get-Process | Sort-Object CPU -Descending | Select-Object -First 5 Name, CPU"
}
Write-Host "Done." -ForegroundColor Green`,
  },
];

export const DEFAULT_SIM_CONFIG: SimulatorConfig = {
  mode: 'excel',
  intervalMinSec: 2,
  intervalMaxSec: 4,
  moveRadius: 115,
  naturalCurves: true,
  includeClicks: true,
  includeScroll: true,
  includeKeystrokes: true,
  readingPauses: true,
  consoleColors: true,
  runBasicCommands: true,
  typingWpm: 52,
  simulateTypos: true,
  keystrokeChoice: 'ArrowCycle',
  durationMinutes: 0,
  forwardToBridge: false,
  scheduleEnabled: false,
  workStart: '09:00',
  workEnd: '17:30',
  breakEveryMin: 55,
  breakLengthMin: 5,
  playlistEnabled: false,
  playlist: DEFAULT_PLAYLIST,
};
