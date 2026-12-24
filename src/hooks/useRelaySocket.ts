import { useCallback, useEffect, useRef, useState } from 'react';
import { isLikelyStaticHost, resolveEffectiveWsUrl } from '../scripts/bridge';
import { RoomPresence } from '../types';

export type RelayRole = 'laptop' | 'phone';

export interface IncomingRelayEvent {
  type: string;
  dx?: number;
  dy?: number;
  x?: number;
  y?: number;
  cursorX?: number;
  cursorY?: number;
  button?: 'left' | 'right' | 'middle';
  state?: 'click' | 'down' | 'up';
  double?: boolean;
  key?: string;
  modifiers?: string[];
  text?: string;
  running?: boolean;
  title?: string;
  language?: 'powershell' | 'vba' | 'bat';
  code?: string;
  fromRole?: string;
  ts?: number;
}

interface UseRelaySocketOptions {
  code: string;
  role: RelayRole;
  relayUrl?: string;
  onEvent?: (event: IncomingRelayEvent) => void;
}

export function useRelaySocket({ code, role, relayUrl = '', onEvent }: UseRelaySocketOptions) {
  const [connected, setConnected] = useState(false);
  const [staticOffline, setStaticOffline] = useState(false);
  const [simRunning, setSimRunning] = useState(false);
  const [presence, setPresence] = useState<RoomPresence>({
    laptops: 0,
    phones: 0,
    bridges: 0,
    total: 0,
  });
  const wsRef = useRef<WebSocket | null>(null);
  const onEventRef = useRef(onEvent);
  const reconnectTimerRef = useRef<number | null>(null);

  useEffect(() => {
    onEventRef.current = onEvent;
  }, [onEvent]);

  useEffect(() => {
    const resetRoomState = () => {
      setPresence({ laptops: 0, phones: 0, bridges: 0, total: 0 });
      setSimRunning(false);
    };

    if (!code || !/^[A-Z0-9]{4,10}$/.test(code)) {
      setConnected(false);
      resetRoomState();
      return;
    }

    const trimmedRelay = relayUrl.trim();
    if (!trimmedRelay && isLikelyStaticHost()) {
      setConnected(false);
      setStaticOffline(true);
      resetRoomState();
      return;
    }

    setStaticOffline(false);
    resetRoomState();
    let unmounted = false;
    let attempt = 0;

    const connect = () => {
      if (unmounted) return;
      const baseWs = resolveEffectiveWsUrl(trimmedRelay);
      const url = `${baseWs}/ws?code=${encodeURIComponent(code)}&role=${role}`;

      let ws: WebSocket;
      try {
        ws = new WebSocket(url);
      } catch {
        setConnected(false);
        return;
      }
      wsRef.current = ws;

      ws.onopen = () => {
        if (!unmounted) {
          attempt = 0;
          setConnected(true);
        }
      };

      ws.onmessage = (e) => {
        try {
          const data = JSON.parse(String(e.data));
          if (data.type === 'room:state' || data.type === 'room:presence') {
            if (data.presence) {
              setPresence(data.presence as RoomPresence);
            }
            if (typeof data.simRunning === 'boolean') {
              setSimRunning(data.simRunning);
            }
            return;
          }
          if (data.type === 'sim:state') {
            setSimRunning(Boolean(data.running));
            onEventRef.current?.(data as IncomingRelayEvent);
            return;
          }
          if (data.type === 'pong') return;
          onEventRef.current?.(data as IncomingRelayEvent);
        } catch {
          // Ignore malformed payloads
        }
      };

      ws.onclose = () => {
        if (!unmounted) {
          setConnected(false);
          resetRoomState();
          wsRef.current = null;
          attempt += 1;
          const delay = Math.min(30000, 1800 * Math.pow(1.6, Math.min(attempt - 1, 6)));
          reconnectTimerRef.current = window.setTimeout(connect, delay);
        }
      };

      ws.onerror = () => {
        ws.close();
      };
    };

    connect();

    const heartbeat = window.setInterval(() => {
      if (wsRef.current?.readyState === WebSocket.OPEN) {
        wsRef.current.send(JSON.stringify({ type: 'ping' }));
      }
    }, 25000);

    return () => {
      unmounted = true;
      window.clearInterval(heartbeat);
      if (reconnectTimerRef.current !== null) {
        window.clearTimeout(reconnectTimerRef.current);
      }
      if (wsRef.current) {
        wsRef.current.close();
        wsRef.current = null;
      }
    };
  }, [code, role, relayUrl]);

  const send = useCallback((payload: Record<string, unknown>) => {
    if (wsRef.current?.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify(payload));
      return true;
    }
    return false;
  }, []);

  return { connected, staticOffline, presence, simRunning, send };
}
