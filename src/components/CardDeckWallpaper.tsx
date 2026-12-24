import { useEffect, useRef } from 'react';
import { ThemeMode } from '../types';

type DeckPattern =
  | 'FAN_ARC'
  | 'RIFFLE_WEAVE'
  | 'SPIRAL_VORTEX'
  | 'ORBIT_RINGS'
  | 'CASCADE_GRID'
  | 'DIAMOND_RIBBON';

const PATTERNS: DeckPattern[] = [
  'FAN_ARC',
  'RIFFLE_WEAVE',
  'SPIRAL_VORTEX',
  'ORBIT_RINGS',
  'CASCADE_GRID',
  'DIAMOND_RIBBON',
];

const CARD_PALETTES: Array<[string, string]> = [
  ['#8B5CF6', '#6D28D9'], // Royal Violet
  ['#06B6D4', '#0284C7'], // Electric Cyan
  ['#F43F5E', '#BE123C'], // Crimson Rose
  ['#10B981', '#047857'], // Emerald
  ['#F59E0B', '#D97706'], // Warm Amber
  ['#3B82F6', '#1D4ED8'], // Cobalt Blue
  ['#EC4899', '#9D174D'], // Magenta
  ['#6366F1', '#4338CA'], // Indigo
];

const RANKS = ['A', 'K', 'Q', 'J', '10', '9', '8', '7'];
const SUITS = ['♠', '♥', '♦', '♣', '★'];

interface CardSpec {
  id: number;
  primary: string;
  secondary: string;
  rank: string;
  suit: string;
  faceUp: boolean;
}

interface Pose {
  x: number;
  y: number;
  angleDeg: number;
  scale: number;
  alpha: number;
  zOrder: number;
}

const DECK_SPECS: CardSpec[] = Array.from({ length: 32 }, (_, idx) => {
  const [primary, secondary] = CARD_PALETTES[idx % CARD_PALETTES.length];
  return {
    id: idx,
    primary,
    secondary,
    rank: RANKS[idx % RANKS.length],
    suit: SUITS[idx % SUITS.length],
    faceUp: idx % 3 !== 0,
  };
});

function easeInOutCubic(x: number): number {
  return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
}

function lerp(a: number, b: number, t: number): number {
  return a + (b - a) * t;
}

function lerpAngle(a: number, b: number, t: number): number {
  let diff = (b - a) % 360;
  if (diff > 180) diff -= 360;
  if (diff < -180) diff += 360;
  return a + diff * t;
}

function permuteOrder(prev: number[], step: number): number[] {
  const next = new Array<number>(32);
  if (step % 3 === 0) {
    for (let i = 0; i < 16; i++) {
      next[i * 2] = prev[i];
      next[i * 2 + 1] = prev[16 + i];
    }
  } else if (step % 3 === 1) {
    const cut = 11;
    for (let i = 0; i < 32; i++) {
      next[i] = prev[(i + cut) % 32];
    }
  } else {
    for (let i = 0; i < 32; i += 2) {
      next[i] = prev[31 - i];
      next[i + 1] = prev[30 - i];
    }
  }
  return next;
}

function computeTargetPoses(
  pattern: DeckPattern,
  order: number[],
  w: number,
  h: number,
  tSec: number,
  out: Pose[]
) {
  const cx = w * 0.5;
  const cy = h * 0.5;
  const minDim = Math.min(w, h);

  for (let cardIdx = 0; cardIdx < 32; cardIdx++) {
    const slot = order[cardIdx];
    const norm = slot / 31;
    const pose = out[cardIdx];

    switch (pattern) {
      case 'FAN_ARC': {
        const spreadDeg = 136;
        const deg = -spreadDeg * 0.5 + norm * spreadDeg + Math.sin(tSec * 1.1 + norm * 4) * 3;
        const rad = ((deg - 90) * Math.PI) / 180;
        const radius = minDim * 0.45;
        pose.x = cx + Math.cos(rad) * radius * 1.15;
        pose.y = cy + h * 0.14 + Math.sin(rad) * radius * 0.88;
        pose.angleDeg = deg * 0.72;
        pose.scale = 0.86 + 0.18 * (1 - Math.abs(norm - 0.5) * 2);
        pose.alpha = 0.88;
        pose.zOrder = slot;
        break;
      }
      case 'RIFFLE_WEAVE': {
        const isLeft = slot % 2 === 0;
        const rank = Math.floor(slot / 2);
        const laneX = isLeft ? cx - w * 0.24 : cx + w * 0.24;
        const weave = (Math.sin(tSec * 1.6 - rank * 0.22) + 1) * 0.5;
        pose.x = lerp(laneX, cx + (isLeft ? -22 : 22), weave);
        pose.y = h * 0.16 + (rank / 15) * (h * 0.68);
        pose.angleDeg = (isLeft ? -18 : 18) * (1 - weave * 0.7);
        pose.scale = 0.84 + weave * 0.18;
        pose.alpha = 0.88;
        pose.zOrder = rank * 2 + (isLeft ? 0 : 1);
        break;
      }
      case 'SPIRAL_VORTEX': {
        const goldenAngle = 2.3999632;
        const angle = slot * goldenAngle + tSec * 0.52;
        const r = (0.14 + 0.86 * Math.sqrt(norm)) * minDim * 0.46;
        pose.x = cx + Math.cos(angle) * r * (w / minDim) * 0.78;
        pose.y = cy + Math.sin(angle) * r;
        pose.angleDeg = (angle * 180) / Math.PI + 90;
        pose.scale = 0.68 + 0.38 * norm;
        pose.alpha = 0.8 + 0.18 * norm;
        pose.zOrder = slot;
        break;
      }
      case 'ORBIT_RINGS': {
        const outer = slot >= 12;
        const ringIdx = outer ? slot - 12 : slot;
        const ringCount = outer ? 20 : 12;
        const baseAngle = (ringIdx / ringCount) * Math.PI * 2;
        const spin = tSec * (outer ? 0.42 : -0.64);
        const angle = baseAngle + spin;
        const rx = w * (outer ? 0.36 : 0.19);
        const ry = h * (outer ? 0.34 : 0.18);
        pose.x = cx + Math.cos(angle) * rx;
        pose.y = cy + Math.sin(angle) * ry;
        pose.angleDeg = (angle * 180) / Math.PI + 90;
        pose.scale = outer ? 0.82 : 0.96;
        pose.alpha = 0.86;
        pose.zOrder = outer ? slot : 32 + slot;
        break;
      }
      case 'CASCADE_GRID': {
        const cols = 8;
        const rows = 4;
        const col = slot % cols;
        const row = Math.floor(slot / cols);
        const cellW = (w * 0.82) / cols;
        const cellH = (h * 0.72) / rows;
        const sway = Math.sin(tSec * 1.35 + row * 0.6 + col * 0.35) * 14;
        pose.x = w * 0.09 + col * cellW + cellW * 0.5 + sway;
        pose.y = h * 0.14 + row * cellH + cellH * 0.5;
        pose.angleDeg = (col - 3.5) * 4.5 + Math.sin(tSec + slot * 0.3) * 5;
        pose.scale = 0.82;
        pose.alpha = 0.84;
        pose.zOrder = row * cols + col;
        break;
      }
      case 'DIAMOND_RIBBON': {
        const waveT = norm * Math.PI * 2 + tSec * 1.3;
        const ribbon = slot % 2;
        const diag = (norm - 0.5) * w * 0.78;
        const perp = Math.sin(waveT) * h * 0.16 + (ribbon === 0 ? -h * 0.07 : h * 0.07);
        pose.x = cx + diag;
        pose.y = cy + (norm - 0.5) * h * 0.52 + perp;
        pose.angleDeg = -24 + Math.cos(waveT) * 20;
        pose.scale = 0.82 + 0.18 * ((Math.sin(waveT) + 1) * 0.5);
        pose.alpha = 0.88;
        pose.zOrder = slot;
        break;
      }
    }
  }
}

function drawRoundedRectPath(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  ctx.beginPath();
  ctx.roundRect(x, y, w, h, r);
}

interface CardDeckWallpaperProps {
  active: boolean;
  theme: ThemeMode;
}

export function CardDeckWallpaper({ active, theme }: CardDeckWallpaperProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    if (!active) return;
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const prefersReducedMotion =
      typeof window !== 'undefined' &&
      window.matchMedia &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    let order = Array.from({ length: 32 }, (_, i) => i);
    let patternIdx = 0;
    let patternElapsed = 0;
    const transitionDur = 1.65;
    const holdDur = 3.15;
    const cycleDur = transitionDur + holdDur;
    let clockSec = 0;

    const makePoses = (): Pose[] =>
      Array.from({ length: 32 }, () => ({ x: 0, y: 0, angleDeg: 0, scale: 1, alpha: 1, zOrder: 0 }));

    const startPoses = makePoses();
    const targetPoses = makePoses();
    const renderPoses = makePoses();
    const sortOrder = Array.from({ length: 32 }, (_, i) => i);

    let width = window.innerWidth;
    let height = window.innerHeight;
    let dpr = Math.min(2, window.devicePixelRatio || 1);

    const resize = () => {
      width = window.innerWidth;
      height = window.innerHeight;
      dpr = Math.min(2, window.devicePixelRatio || 1);
      canvas.width = Math.max(1, Math.floor(width * dpr));
      canvas.height = Math.max(1, Math.floor(height * dpr));
      canvas.style.width = `${width}px`;
      canvas.style.height = `${height}px`;
      computeTargetPoses(PATTERNS[patternIdx], order, width, height, clockSec, targetPoses);
      for (let i = 0; i < 32; i++) {
        Object.assign(startPoses[i], targetPoses[i]);
        Object.assign(renderPoses[i], targetPoses[i]);
      }
    };

    resize();
    window.addEventListener('resize', resize);

    const renderFrame = () => {
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, width, height);

      const isDark = theme === 'dark';
      const cardW = Math.max(64, Math.min(126, Math.min(width, height) * 0.13));
      const cardH = cardW * 1.42;
      const cornerR = cardW * 0.12;
      const opacityScale = isDark ? 0.52 : 0.42;

      sortOrder.sort((a, b) => renderPoses[a].zOrder - renderPoses[b].zOrder);

      for (let s = 0; s < sortOrder.length; s++) {
        const idx = sortOrder[s];
        const spec = DECK_SPECS[idx];
        const pose = renderPoses[idx];
        const alpha = Math.max(0, Math.min(1, pose.alpha * opacityScale));
        if (alpha <= 0.01) continue;

        ctx.save();
        ctx.translate(pose.x, pose.y);
        ctx.rotate((pose.angleDeg * Math.PI) / 180);
        ctx.scale(pose.scale, pose.scale);
        ctx.globalAlpha = alpha;

        const left = -cardW * 0.5;
        const top = -cardH * 0.5;

        // Soft drop shadow
        ctx.fillStyle = 'rgba(0, 0, 0, 0.35)';
        drawRoundedRectPath(ctx, left + 3, top + 6, cardW, cardH, cornerR);
        ctx.fill();

        if (spec.faceUp) {
          ctx.fillStyle = isDark ? '#141B2E' : '#FFFFFF';
          drawRoundedRectPath(ctx, left, top, cardW, cardH, cornerR);
          ctx.fill();

          ctx.lineWidth = 2;
          ctx.strokeStyle = spec.primary;
          ctx.stroke();

          const pad = cardW * 0.08;
          ctx.lineWidth = 1;
          ctx.strokeStyle = spec.secondary;
          drawRoundedRectPath(ctx, left + pad, top + pad, cardW - pad * 2, cardH - pad * 2, cornerR * 0.7);
          ctx.stroke();

          ctx.fillStyle = isDark ? '#F8FAFC' : spec.secondary;
          ctx.font = `700 ${Math.round(cardW * 0.2)}px "Plus Jakarta Sans", sans-serif`;
          ctx.textAlign = 'left';
          ctx.textBaseline = 'top';
          ctx.fillText(spec.rank, left + pad * 1.7, top + pad * 1.4);

          ctx.fillStyle = spec.primary;
          ctx.font = `700 ${Math.round(cardW * 0.44)}px sans-serif`;
          ctx.textAlign = 'center';
          ctx.textBaseline = 'middle';
          ctx.fillText(spec.suit, 0, 2);
        } else {
          const grad = ctx.createLinearGradient(left, top, left + cardW, top + cardH);
          grad.addColorStop(0, spec.primary);
          grad.addColorStop(1, spec.secondary);
          ctx.fillStyle = grad;
          drawRoundedRectPath(ctx, left, top, cardW, cardH, cornerR);
          ctx.fill();

          ctx.lineWidth = 1.6;
          ctx.strokeStyle = 'rgba(255, 255, 255, 0.72)';
          ctx.stroke();

          const pad = cardW * 0.1;
          ctx.lineWidth = 1.2;
          ctx.strokeStyle = 'rgba(255, 255, 255, 0.5)';
          drawRoundedRectPath(ctx, left + pad, top + pad, cardW - pad * 2, cardH - pad * 2, cornerR * 0.65);
          ctx.stroke();

          ctx.beginPath();
          ctx.moveTo(0, -cardH * 0.22);
          ctx.lineTo(cardW * 0.22, 0);
          ctx.lineTo(0, cardH * 0.22);
          ctx.lineTo(-cardW * 0.22, 0);
          ctx.closePath();
          ctx.stroke();
        }

        ctx.restore();
      }
    };

    if (prefersReducedMotion) {
      renderFrame();
      return () => window.removeEventListener('resize', resize);
    }

    let rafId = 0;
    let lastTs = performance.now();

    const tick = (now: number) => {
      const dt = Math.min(0.05, Math.max(0.004, (now - lastTs) / 1000));
      lastTs = now;
      clockSec += dt;
      patternElapsed += dt;

      if (patternElapsed >= cycleDur) {
        patternElapsed -= cycleDur;
        for (let i = 0; i < 32; i++) {
          Object.assign(startPoses[i], renderPoses[i]);
        }
        patternIdx = (patternIdx + 1) % PATTERNS.length;
        order = permuteOrder(order, patternIdx);
      }

      computeTargetPoses(PATTERNS[patternIdx], order, width, height, clockSec, targetPoses);
      const baseT = Math.min(1, Math.max(0, patternElapsed / transitionDur));

      for (let i = 0; i < 32; i++) {
        const slot = order[i];
        const stagger = (slot / 32) * 0.28;
        const localT = Math.min(1, Math.max(0, (baseT - stagger) / (1 - 0.28)));
        const ease = easeInOutCubic(localT);
        const s = startPoses[i];
        const e = targetPoses[i];
        const liftArc = Math.sin(localT * Math.PI) * (i % 2 === 0 ? -16 : 12);

        renderPoses[i].x = lerp(s.x, e.x, ease);
        renderPoses[i].y = lerp(s.y, e.y, ease) + liftArc;
        renderPoses[i].angleDeg = lerpAngle(s.angleDeg, e.angleDeg, ease);
        renderPoses[i].scale = lerp(s.scale, e.scale, ease) + Math.sin(localT * Math.PI) * 0.08;
        renderPoses[i].alpha = lerp(s.alpha, e.alpha, ease);
        renderPoses[i].zOrder = lerp(s.zOrder, e.zOrder, ease);
      }

      renderFrame();
      rafId = requestAnimationFrame(tick);
    };

    rafId = requestAnimationFrame(tick);

    return () => {
      cancelAnimationFrame(rafId);
      window.removeEventListener('resize', resize);
    };
  }, [active, theme]);

  return (
    <canvas
      ref={canvasRef}
      aria-hidden="true"
      className={`pointer-events-none fixed inset-0 z-0 transition-opacity duration-500 ${
        active ? 'opacity-100' : 'opacity-0'
      }`}
    />
  );
}
