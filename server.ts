import 'dotenv/config';
import express from 'express';
import http from 'http';
import path from 'path';
import fs from 'fs';
import crypto from 'crypto';
import { fileURLToPath } from 'url';
import { WebSocketServer, WebSocket } from 'ws';
import QRCode from 'qrcode';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT) || 3000;
const isProd = process.env.NODE_ENV === 'production';

type ClientRole = 'laptop' | 'phone' | 'bridge';

interface ClientMeta {
  id: string;
  role: ClientRole;
  ws: WebSocket;
  joinedAt: number;
}

interface RoomState {
  code: string;
  cursorX: number;
  cursorY: number;
  simRunning: boolean;
  lastEventAt: number;
  clients: Map<string, ClientMeta>;
}

const rooms = new Map<string, RoomState>();
const CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const CODE_PATTERN = /^[A-Z0-9]{4,10}$/;

function generateRoomCode(): string {
  const bytes = crypto.randomBytes(6);
  let code = '';
  for (let i = 0; i < 6; i++) {
    code += CODE_ALPHABET[bytes[i] % CODE_ALPHABET.length];
  }
  return code;
}

function getOrCreateRoom(code: string): RoomState {
  let room = rooms.get(code);
  if (!room) {
    room = {
      code,
      cursorX: 0.5,
      cursorY: 0.5,
      simRunning: false,
      lastEventAt: Date.now(),
      clients: new Map(),
    };
    rooms.set(code, room);
  }
  return room;
}

function getPresence(room: RoomState) {
  let laptops = 0;
  let phones = 0;
  let bridges = 0;
  for (const c of room.clients.values()) {
    if (c.role === 'laptop') laptops++;
    else if (c.role === 'phone') phones++;
    else if (c.role === 'bridge') bridges++;
  }
  return { laptops, phones, bridges, total: room.clients.size };
}

function broadcast(room: RoomState, payload: Record<string, unknown>, excludeId?: string) {
  const raw = JSON.stringify(payload);
  for (const client of room.clients.values()) {
    if (excludeId && client.id === excludeId) continue;
    if (client.ws.readyState === WebSocket.OPEN) {
      client.ws.send(raw);
    }
  }
}

const SAFE_HOST_PATTERN = /^[a-zA-Z0-9.-]+(:\d{1,5})?$/;
const SAFE_IP6_HOST_PATTERN = /^\[[a-fA-F0-9:]+\](:\d{1,5})?$/;

function isValidHostHeader(host: string): boolean {
  if (!host || host.length > 255) return false;
  return SAFE_HOST_PATTERN.test(host) || SAFE_IP6_HOST_PATTERN.test(host);
}

function escapePsSingleQuote(value: string): string {
  return value.replace(/'/g, "''");
}

function sanitizePsComment(value: string): string {
  return value.replace(/[\r\n]+/g, ' ').replace(/#>/g, '').replace(/<#/g, '');
}

function resolveBaseUrl(req: express.Request): string {
  const protoHeader = (req.headers['x-forwarded-proto'] as string | undefined)?.split(',')[0]?.trim().toLowerCase();
  const hostHeader = (req.headers['x-forwarded-host'] as string | undefined)?.split(',')[0]?.trim() || req.headers.host?.trim();
  if (hostHeader && isValidHostHeader(hostHeader)) {
    const proto =
      protoHeader === 'http' || protoHeader === 'https'
        ? protoHeader
        : hostHeader.startsWith('localhost') || hostHeader.startsWith('127.0.0.1')
          ? 'http'
          : 'https';
    return `${proto}://${hostHeader}`;
  }
  const appUrl = process.env.APP_URL;
  if (appUrl && /^https?:\/\//.test(appUrl)) {
    try {
      const u = new URL(appUrl);
      if (u.protocol === 'http:' || u.protocol === 'https:') {
        return u.origin;
      }
    } catch {
      // Fall through to localhost default
    }
  }
  return `http://localhost:${PORT}`;
}

function buildBridgeScript(wsUrl: string, code: string): string {
  const parsedUrl = new URL(wsUrl);
  if (parsedUrl.protocol !== 'ws:' && parsedUrl.protocol !== 'wss:') {
    throw new Error('Bridge URL must use ws:// or wss://');
  }
  if (!CODE_PATTERN.test(code)) {
    throw new Error('Invalid room code');
  }
  const safeWsOrigin = parsedUrl.origin;
  const psWsUrl = escapePsSingleQuote(safeWsOrigin);
  const psCode = escapePsSingleQuote(code);
  const commentWsUrl = sanitizePsComment(safeWsOrigin);
  const commentCode = sanitizePsComment(code);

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
    # Windows key combo via keybd_event (VK_LWIN = 0x5B)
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
Write-Host "  Safety         : Move cursor to top-left corner or press Ctrl+C to quit."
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

// Periodically clean stale empty rooms
setInterval(() => {
  const cutoff = Date.now() - 10 * 60 * 1000;
  for (const [code, room] of rooms.entries()) {
    if (room.clients.size === 0 && room.lastEventAt < cutoff) {
      rooms.delete(code);
    }
  }
}, 60 * 1000);

async function startServer() {
  const app = express();
  app.disable('x-powered-by');
  app.set('trust proxy', 1);
  app.use(express.json({ limit: '64kb' }));

  app.get('/api/health', (_req, res) => {
    res.json({ ok: true, rooms: rooms.size });
  });

  app.get('/api/session/new', (_req, res) => {
    let code = generateRoomCode();
    while (rooms.has(code)) {
      code = generateRoomCode();
    }
    getOrCreateRoom(code);
    res.json({ code });
  });

  app.get('/api/qr', async (req, res) => {
    const rawCode = String(req.query.code || '').toUpperCase().trim();
    if (!CODE_PATTERN.test(rawCode)) {
      res.status(400).json({ error: 'Invalid room code' });
      return;
    }
    const baseUrl = resolveBaseUrl(req);
    const remoteUrl = `${baseUrl}/?mode=remote&code=${encodeURIComponent(rawCode)}`;
    try {
      const dataUrl = await QRCode.toDataURL(remoteUrl, {
        width: 320,
        margin: 2,
        color: {
          dark: '#0F172A',
          light: '#FFFFFF',
        },
      });
      res.json({ code: rawCode, remoteUrl, dataUrl });
    } catch {
      res.status(500).json({ error: 'Failed to generate QR code' });
    }
  });

  app.get('/api/bridge/script', (req, res) => {
    const rawCode = String(req.query.code || '').toUpperCase().trim();
    if (!CODE_PATTERN.test(rawCode)) {
      res.status(400).send('Invalid room code');
      return;
    }
    const baseUrl = resolveBaseUrl(req);
    const wsUrl = baseUrl.replace(/^http/, 'ws');
    const script = buildBridgeScript(wsUrl, rawCode);
    res.setHeader('Content-Type', 'text/plain; charset=utf-8');
    res.setHeader('Content-Disposition', `attachment; filename="Joker-Bridge-${rawCode}.ps1"`);
    res.send(script);
  });

  const server = http.createServer(app);
  const wss = new WebSocketServer({
    noServer: true,
    maxPayload: 16 * 1024,
  });

  server.on('upgrade', (req, socket, head) => {
    let reqUrl: URL;
    try {
      reqUrl = new URL(req.url || '/', `http://localhost:${PORT}`);
    } catch {
      socket.destroy();
      return;
    }
    if (reqUrl.pathname === '/ws') {
      wss.handleUpgrade(req, socket, head, (ws) => {
        wss.emit('connection', ws, req);
      });
    } else if (isProd) {
      socket.destroy();
    }
  });

  wss.on('connection', (ws, req) => {
    let parsed: URL;
    try {
      parsed = new URL(req.url || '/ws', `http://localhost:${PORT}`);
    } catch {
      ws.close(1008, 'Malformed URL');
      return;
    }
    const code = (parsed.searchParams.get('code') || '').toUpperCase().trim();
    const roleParam = (parsed.searchParams.get('role') || 'laptop').toLowerCase();
    const role: ClientRole =
      roleParam === 'phone' || roleParam === 'bridge' ? roleParam : 'laptop';

    if (!CODE_PATTERN.test(code)) {
      ws.close(1008, 'Invalid room code');
      return;
    }

    const room = getOrCreateRoom(code);
    const clientId = crypto.randomUUID();
    room.clients.set(clientId, { id: clientId, role, ws, joinedAt: Date.now() });
    room.lastEventAt = Date.now();

    // Send initial state to joining client
    ws.send(
      JSON.stringify({
        type: 'room:state',
        code,
        clientId,
        role,
        cursorX: room.cursorX,
        cursorY: room.cursorY,
        simRunning: room.simRunning,
        presence: getPresence(room),
      })
    );

    // Notify everyone in room of updated presence
    broadcast(room, {
      type: 'room:presence',
      code,
      presence: getPresence(room),
    });

    ws.on('message', (rawData) => {
      let msg: Record<string, unknown>;
      try {
        msg = JSON.parse(String(rawData));
      } catch {
        return;
      }

      const type = String(msg.type || '');
      room.lastEventAt = Date.now();

      if (type === 'ping') {
        ws.send(JSON.stringify({ type: 'pong', ts: Date.now() }));
        return;
      }

      if (type === 'mouse:move') {
        const dx = Number(msg.dx);
        const dy = Number(msg.dy);
        if (!Number.isFinite(dx) || !Number.isFinite(dy)) return;
        const clampedDx = Math.max(-240, Math.min(240, dx));
        const clampedDy = Math.max(-240, Math.min(240, dy));
        room.cursorX = Math.max(0.01, Math.min(0.99, room.cursorX + clampedDx / 900));
        room.cursorY = Math.max(0.01, Math.min(0.99, room.cursorY + clampedDy / 540));

        broadcast(
          room,
          {
            type: 'mouse:move',
            dx: clampedDx,
            dy: clampedDy,
            cursorX: room.cursorX,
            cursorY: room.cursorY,
            fromRole: role,
          },
          clientId
        );
        return;
      }

      if (type === 'mouse:abs') {
        const x = Number(msg.x);
        const y = Number(msg.y);
        if (!Number.isFinite(x) || !Number.isFinite(y)) return;
        room.cursorX = Math.max(0, Math.min(1, x));
        room.cursorY = Math.max(0, Math.min(1, y));
        broadcast(
          room,
          {
            type: 'mouse:abs',
            x: room.cursorX,
            y: room.cursorY,
            fromRole: role,
          },
          clientId
        );
        return;
      }

      if (type === 'mouse:click') {
        const button =
          msg.button === 'right' || msg.button === 'middle' ? msg.button : 'left';
        const state =
          msg.state === 'down' || msg.state === 'up' ? msg.state : 'click';
        broadcast(
          room,
          {
            type: 'mouse:click',
            button,
            state,
            double: Boolean(msg.double),
            cursorX: room.cursorX,
            cursorY: room.cursorY,
            fromRole: role,
            ts: Date.now(),
          },
          clientId
        );
        return;
      }

      if (type === 'mouse:scroll') {
        const dx = Math.max(-180, Math.min(180, Number(msg.dx) || 0));
        const dy = Math.max(-180, Math.min(180, Number(msg.dy) || 0));
        broadcast(
          room,
          {
            type: 'mouse:scroll',
            dx,
            dy,
            fromRole: role,
          },
          clientId
        );
        return;
      }

      if (type === 'key:press') {
        const key = String(msg.key || '').slice(0, 24);
        if (!key) return;
        const modifiers = Array.isArray(msg.modifiers)
          ? msg.modifiers
              .map((m) => String(m))
              .filter((m) => m === 'Ctrl' || m === 'Alt' || m === 'Shift' || m === 'Win')
          : [];
        broadcast(
          room,
          {
            type: 'key:press',
            key,
            modifiers,
            fromRole: role,
            ts: Date.now(),
          },
          clientId
        );
        return;
      }

      if (type === 'key:text') {
        const text = String(msg.text || '').slice(0, 500);
        if (!text) return;
        broadcast(
          room,
          {
            type: 'key:text',
            text,
            fromRole: role,
            ts: Date.now(),
          },
          clientId
        );
        return;
      }

      if (type === 'sim:control') {
        const action = String(msg.action || '');
        if (action === 'start' || action === 'stop' || action === 'toggle') {
          room.simRunning = action === 'start' ? true : action === 'stop' ? false : !room.simRunning;
          broadcast(room, {
            type: 'sim:state',
            running: room.simRunning,
            fromRole: role,
            ts: Date.now(),
          });
        }
        return;
      }

      if (type === 'sim:state') {
        room.simRunning = Boolean(msg.running);
        broadcast(
          room,
          {
            type: 'sim:state',
            running: room.simRunning,
            fromRole: role,
            ts: Date.now(),
          },
          clientId
        );
        return;
      }

      if (type === 'script:run') {
        const title = String(msg.title || 'Script').slice(0, 120);
        const language =
          msg.language === 'vba' ? 'vba' : msg.language === 'bat' ? 'bat' : 'powershell';
        const codeText = String(msg.code || '').slice(0, 12000);
        if (!codeText) return;
        broadcast(
          room,
          {
            type: 'script:run',
            title,
            language,
            code: codeText,
            fromRole: role,
            ts: Date.now(),
          },
          clientId
        );
      }
    });

    ws.on('close', () => {
      room.clients.delete(clientId);
      room.lastEventAt = Date.now();
      broadcast(room, {
        type: 'room:presence',
        code,
        presence: getPresence(room),
      });
    });
  });

  if (!isProd) {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: {
        middlewareMode: true,
        allowedHosts: true,
        ws: {
          server,
          path: '/__vite_hmr',
        },
        hmr: process.env.DISABLE_HMR !== 'true' ? { server, path: '/__vite_hmr' } : false,
      },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      const indexFile = path.join(distDir, 'index.html');
      if (fs.existsSync(indexFile)) {
        res.sendFile(indexFile);
      } else {
        res.status(404).send('Build output not found. Run npm run build first.');
      }
    });
  }

  server.listen(PORT, '0.0.0.0', () => {
    console.log(`Joker server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
