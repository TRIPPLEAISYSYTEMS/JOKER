const CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

export function generateClientRoomCode(): string {
  const bytes = new Uint8Array(6);
  if (typeof crypto !== 'undefined' && crypto.getRandomValues) {
    crypto.getRandomValues(bytes);
  } else {
    for (let i = 0; i < 6; i++) {
      bytes[i] = Math.floor(Math.random() * 256);
    }
  }
  let code = '';
  for (let i = 0; i < 6; i++) {
    code += CODE_ALPHABET[bytes[i] % CODE_ALPHABET.length];
  }
  return code;
}

/**
 * Normalizes a user-supplied relay server URL (http/https/ws/wss) into a base origin without trailing slash.
 */
export function normalizeRelayWsUrl(raw: string): string {
  const trimmed = raw.trim().replace(/\/+$/, '');
  if (!trimmed) return '';
  const stripped = trimmed.replace(/\/ws$/i, '');
  if (/^wss?:\/\//i.test(stripped)) return stripped;
  if (/^https:\/\//i.test(stripped)) return stripped.replace(/^https:\/\//i, 'wss://');
  if (/^http:\/\//i.test(stripped)) return stripped.replace(/^http:\/\//i, 'ws://');
  // Assume HTTPS/WSS for bare domains, WS for localhost/LAN
  if (/^(localhost|127\.0\.0\.1|10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(stripped)) {
    return `ws://${stripped}`;
  }
  return `wss://${stripped}`;
}

export function resolveEffectiveWsUrl(customRelayUrl: string): string {
  const normalized = normalizeRelayWsUrl(customRelayUrl);
  if (normalized) return normalized;
  if (typeof window === 'undefined') return 'ws://localhost:3000';
  const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
  return `${proto}//${window.location.host}`;
}

export function isLikelyStaticHost(): boolean {
  if (typeof window === 'undefined') return false;
  const host = window.location.hostname.toLowerCase();
  return host.endsWith('.github.io') || host.endsWith('.pages.dev') || host.endsWith('.netlify.app');
}

export function buildRemoteShareUrl(code: string, customRelayUrl = ''): string {
  const url = new URL(window.location.href);
  url.search = '';
  url.hash = '';
  url.searchParams.set('mode', 'remote');
  url.searchParams.set('code', code);
  const cleanedRelay = customRelayUrl.trim();
  if (cleanedRelay) {
    url.searchParams.set('relay', cleanedRelay);
  }
  return url.toString();
}

const ROOM_CODE_PATTERN = /^[A-Z0-9]{4,10}$/;

function escapePsSingleQuote(value: string): string {
  return value.replace(/'/g, "''");
}

function sanitizePsComment(value: string): string {
  return value.replace(/[\r\n]+/g, ' ').replace(/#>/g, '').replace(/<#/g, '');
}

export function buildWindowsBridgeScript(wsUrl: string, code: string): string {
  let safeWsOrigin = 'ws://localhost:3000';
  try {
    const parsed = new URL(normalizeRelayWsUrl(wsUrl) || wsUrl);
    if (parsed.protocol === 'ws:' || parsed.protocol === 'wss:') {
      safeWsOrigin = parsed.origin;
    }
  } catch {
    safeWsOrigin = 'ws://localhost:3000';
  }
  const normalizedCode = code.toUpperCase().trim();
  const safeCode = ROOM_CODE_PATTERN.test(normalizedCode) ? normalizedCode : 'INVALID';
  const psWsUrl = escapePsSingleQuote(safeWsOrigin);
  const psCode = escapePsSingleQuote(safeCode);
  const commentWsUrl = sanitizePsComment(safeWsOrigin);
  const commentCode = sanitizePsComment(safeCode);

  return `<#
  Joker Windows Local Bridge
  Connects this Windows laptop to your paired phone and web simulator over WebSocket.
  Zero third-party packages required — uses built-in Windows .NET & user32.dll APIs.

  Room Code: ${commentCode}
  Server:    ${commentWsUrl}

  Stop anytime with Ctrl+C inside this PowerShell window.
#>

param(
  [string]$ServerUrl = '${psWsUrl}',
  [string]$RoomCode  = '${psCode}',
  [switch]$AllowRemoteScripts
)

$ErrorActionPreference = "Stop"

# Compile tiny C# helper for smooth mouse + keyboard input via user32.dll
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing

Add-Type @"
using System;
using System.Runtime.InteropServices;

public class JokerInput {
  [DllImport("user32.dll")]
  public static extern void mouse_event(int dwFlags, int dx, int dy, int dwData, int dwExtraInfo);

  [DllImport("user32.dll")]
  public static extern bool SetCursorPos(int X, int Y);

  [DllImport("user32.dll")]
  public static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);

  [DllImport("kernel32.dll", SetLastError = true)]
  public static extern uint SetThreadExecutionState(uint esFlags);

  public const uint ES_CONTINUOUS       = 0x80000000;
  public const uint ES_SYSTEM_REQUIRED  = 0x00000001;
  public const uint ES_DISPLAY_REQUIRED = 0x00000002;

  public const int MOUSEEVENTF_LEFTDOWN   = 0x02;
  public const int MOUSEEVENTF_LEFTUP     = 0x04;
  public const int MOUSEEVENTF_RIGHTDOWN  = 0x08;
  public const int MOUSEEVENTF_RIGHTUP    = 0x10;
  public const int MOUSEEVENTF_MIDDLEDOWN = 0x20;
  public const int MOUSEEVENTF_MIDDLEUP   = 0x40;
  public const int MOUSEEVENTF_WHEEL      = 0x0800;
  public const uint KEYEVENTF_KEYUP       = 0x0002;
}
"@

function Invoke-KeyCombo {
  param([string]$KeyName, [string[]]$Modifiers)
  $sendMap = @{
    "Enter"      = "{ENTER}"
    "Backspace"  = "{BACKSPACE}"
    "Tab"        = "{TAB}"
    "Escape"     = "{ESC}"
    "ArrowUp"    = "{UP}"
    "ArrowDown"  = "{DOWN}"
    "ArrowLeft"  = "{LEFT}"
    "ArrowRight" = "{RIGHT}"
    "Home"       = "{HOME}"
    "End"        = "{END}"
    "PageUp"     = "{PGUP}"
    "PageDown"   = "{PGDN}"
    "Delete"     = "{DELETE}"
    "Space"      = " "
    "F2"         = "{F2}"
    "F5"         = "{F5}"
    "F9"         = "{F9}"
    "F11"        = "{F11}"
    "F15"        = "{F15}"
  }

  $prefix = ""
  if ($Modifiers) {
    if ($Modifiers -contains "Ctrl")  { $prefix += "^" }
    if ($Modifiers -contains "Alt")   { $prefix += "%" }
    if ($Modifiers -contains "Shift") { $prefix += "+" }
  }

  if ($KeyName -eq "Win" -or ($Modifiers -and $Modifiers -contains "Win")) {
    [JokerInput]::keybd_event(0x5B, 0, 0, [UIntPtr]::Zero)
    if ($KeyName -ne "Win" -and $KeyName.Length -eq 1) {
      $vk = [byte][char]$KeyName.ToUpper()
      [JokerInput]::keybd_event($vk, 0, 0, [UIntPtr]::Zero)
      Start-Sleep -Milliseconds 30
      [JokerInput]::keybd_event($vk, 0, [JokerInput]::KEYEVENTF_KEYUP, [UIntPtr]::Zero)
    }
    Start-Sleep -Milliseconds 30
    [JokerInput]::keybd_event(0x5B, 0, [JokerInput]::KEYEVENTF_KEYUP, [UIntPtr]::Zero)
    return
  }

  if ($sendMap.ContainsKey($KeyName)) {
    [System.Windows.Forms.SendKeys]::SendWait($prefix + $sendMap[$KeyName])
  } elseif ($KeyName.Length -eq 1) {
    $escapedKey = [regex]::Replace($KeyName.ToLower(), '([+^%~(){}\[\]])', '{$1}')
    [System.Windows.Forms.SendKeys]::SendWait($prefix + $escapedKey)
  }
}

$wsUri = "$ServerUrl/ws?code=$RoomCode&role=bridge"
Write-Host ""
Write-Host "Joker Bridge starting..." -ForegroundColor Cyan
Write-Host "  Room Code      : $RoomCode"
Write-Host "  Endpoint       : $wsUri"
Write-Host "  Remote Scripts : $(if ($AllowRemoteScripts) { 'Enabled (opt-in)' } else { 'Disabled (pass -AllowRemoteScripts to allow)' })"
Write-Host "  Keep Awake     : Enabled (SetThreadExecutionState)"
Write-Host "  Auto-Reconnect : Enabled (retries every 3s if network drops)"
Write-Host "  Safety         : Press Ctrl+C anytime to quit."
Write-Host ""

# Keep system and display awake while unattended
[JokerInput]::SetThreadExecutionState([JokerInput]::ES_CONTINUOUS -bor [JokerInput]::ES_SYSTEM_REQUIRED -bor [JokerInput]::ES_DISPLAY_REQUIRED) | Out-Null

$ct = [System.Threading.CancellationToken]::None
$buffer = New-Object byte[] 16384
$segment = New-Object System.ArraySegment[byte] -ArgumentList @(,$buffer)

try {
  while ($true) {
    $ws = New-Object System.Net.WebSockets.ClientWebSocket
    try {
      $ws.ConnectAsync([Uri]$wsUri, $ct).Wait()
      Write-Host ("[{0}] Connected! Ready for unattended phone & web controls." -f (Get-Date -Format "HH:mm:ss")) -ForegroundColor Green

      while ($ws.State -eq [System.Net.WebSockets.WebSocketState]::Open) {
        $ms = New-Object System.IO.MemoryStream
        $closed = $false
        $tooLarge = $false
        try {
          do {
            $result = $ws.ReceiveAsync($segment, $ct).GetAwaiter().GetResult()
            if ($result.MessageType -eq [System.Net.WebSockets.WebSocketMessageType]::Close) {
              $closed = $true
              break
            }
            if ($ms.Length + $result.Count -gt 65536) {
              $tooLarge = $true
            } elseif ($result.Count -gt 0) {
              $ms.Write($buffer, 0, $result.Count)
            }
          } while (-not $result.EndOfMessage)
          if ($closed) { break }
          if ($tooLarge) { continue }
          $json = [System.Text.Encoding]::UTF8.GetString($ms.ToArray())
        } finally {
          $ms.Dispose()
        }
        try {
          $msg = $json | ConvertFrom-Json
          switch ($msg.type) {
            "mouse:move" {
              $cur = [System.Windows.Forms.Cursor]::Position
              $dx = [int][Math]::Round([double]$msg.dx)
              $dy = [int][Math]::Round([double]$msg.dy)
              [JokerInput]::SetCursorPos($cur.X + $dx, $cur.Y + $dy) | Out-Null
            }
            "mouse:abs" {
              $bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
              $x = [int][Math]::Round([double]$msg.x * $bounds.Width)
              $y = [int][Math]::Round([double]$msg.y * $bounds.Height)
              [JokerInput]::SetCursorPos($x, $y) | Out-Null
            }
            "mouse:click" {
              if ($msg.state -eq "down") {
                if ($msg.button -eq "right") {
                  [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_RIGHTDOWN, 0, 0, 0, 0)
                } else {
                  [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_LEFTDOWN, 0, 0, 0, 0)
                }
              } elseif ($msg.state -eq "up") {
                if ($msg.button -eq "right") {
                  [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_RIGHTUP, 0, 0, 0, 0)
                } else {
                  [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_LEFTUP, 0, 0, 0, 0)
                }
              } elseif ($msg.button -eq "right") {
                [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_RIGHTDOWN, 0, 0, 0, 0)
                Start-Sleep -Milliseconds 25
                [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_RIGHTUP, 0, 0, 0, 0)
              } elseif ($msg.button -eq "middle") {
                [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_MIDDLEDOWN, 0, 0, 0, 0)
                Start-Sleep -Milliseconds 25
                [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_MIDDLEUP, 0, 0, 0, 0)
              } else {
                $taps = if ($msg.double) { 2 } else { 1 }
                for ($i = 0; $i -lt $taps; $i++) {
                  [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_LEFTDOWN, 0, 0, 0, 0)
                  Start-Sleep -Milliseconds 20
                  [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_LEFTUP, 0, 0, 0, 0)
                  if ($i -eq 0 -and $taps -eq 2) { Start-Sleep -Milliseconds 60 }
                }
              }
            }
            "mouse:scroll" {
              $delta = [int][Math]::Round(-[double]$msg.dy * 2.5)
              if ($delta -ne 0) {
                [JokerInput]::mouse_event([JokerInput]::MOUSEEVENTF_WHEEL, 0, 0, $delta, 0)
              }
            }
            "key:press" {
              Invoke-KeyCombo -KeyName ([string]$msg.key) -Modifiers $msg.modifiers
            }
            "key:text" {
              if ($msg.text) {
                $escaped = [regex]::Replace([string]$msg.text, '([+^%~(){}\[\]])', '{$1}')
                [System.Windows.Forms.SendKeys]::SendWait($escaped)
              }
            }
            "script:run" {
              if (-not $AllowRemoteScripts) {
                Write-Host "Blocked remote script '$($msg.title)'. Re-run with -AllowRemoteScripts to allow." -ForegroundColor Yellow
              } elseif ($msg.language -eq "powershell" -and $msg.code) {
                $tmpFile = Join-Path $env:TEMP ("joker-run-" + [Guid]::NewGuid().ToString("N") + ".ps1")
                Set-Content -Path $tmpFile -Value ([string]$msg.code) -Encoding UTF8
                Write-Host "Launching PowerShell script: $($msg.title)" -ForegroundColor Cyan
                Start-Process powershell -ArgumentList "-NoExit", "-ExecutionPolicy", "Bypass", "-File", $tmpFile
              } elseif ($msg.language -eq "bat" -and $msg.code) {
                $tmpFile = Join-Path $env:TEMP ("joker-run-" + [Guid]::NewGuid().ToString("N") + ".bat")
                Set-Content -Path $tmpFile -Value ([string]$msg.code) -Encoding ASCII
                Write-Host "Launching CMD batch script: $($msg.title)" -ForegroundColor Cyan
                Start-Process cmd.exe -ArgumentList "/k", $tmpFile
              }
            }
          }
        } catch {
          Write-Host "Ignored malformed message: $($_.Exception.Message)" -ForegroundColor DarkYellow
        }
      }
    } catch {
      Write-Host ("[{0}] Connection dropped — retrying in 3s..." -f (Get-Date -Format "HH:mm:ss")) -ForegroundColor Yellow
    } finally {
      $ws.Dispose()
    }
    Start-Sleep -Seconds 3
  }
} finally {
  # Restore normal Windows sleep behavior on exit
  [JokerInput]::SetThreadExecutionState([JokerInput]::ES_CONTINUOUS) | Out-Null
  Write-Host "Bridge stopped. Normal sleep settings restored." -ForegroundColor Gray
}
`;
}
