import { PlaylistStep, PlaylistStepMode } from '../types';

export interface QueuePreset {
  id: string;
  name: string;
  mode: PlaylistStepMode;
  minutes: number;
  colorHex: string;
  summary: string;
}

export const QUEUE_PRESETS: QueuePreset[] = [
  { id: 'qp-01', name: 'Morning Excel Check-In', mode: 'excel', minutes: 15, colorHex: '#10B981', summary: 'Cell edits & light review' },
  { id: 'qp-02', name: 'Email & Tab Research', mode: 'balanced', minutes: 20, colorHex: '#06B6D4', summary: 'Curved glides, scrolls & pauses' },
  { id: 'qp-03', name: 'Doc Proofread & Scroll', mode: 'subtle', minutes: 20, colorHex: '#8B5CF6', summary: 'Quiet reading drift & F15' },
  { id: 'qp-04', name: 'PowerShell System Audit', mode: 'powershell', minutes: 15, colorHex: '#F59E0B', summary: 'Clean read-only console checks' },
  { id: 'qp-05', name: 'Excel Budget Variance', mode: 'excel', minutes: 25, colorHex: '#10B981', summary: 'Formula checks & new rows' },
  { id: 'qp-06', name: 'Deep Web Research', mode: 'balanced', minutes: 30, colorHex: '#06B6D4', summary: 'Extended reading & scroll bursts' },
  { id: 'qp-07', name: 'Quiet Coffee Break', mode: 'idle', minutes: 10, colorHex: '#64748B', summary: 'Natural cursor rest pause' },
  { id: 'qp-08', name: 'Spreadsheet Formula Review', mode: 'excel', minutes: 20, colorHex: '#10B981', summary: 'Verify totals & notes' },
  { id: 'qp-09', name: 'Keep-Awake Reading Drift', mode: 'subtle', minutes: 15, colorHex: '#3B82F6', summary: 'Gentle movement only' },
  { id: 'qp-10', name: 'Excel Sales Forecast', mode: 'excel', minutes: 25, colorHex: '#10B981', summary: 'Q1–Q4 updates & sums' },
  { id: 'qp-11', name: 'Console Health Monitor', mode: 'powershell', minutes: 15, colorHex: '#F59E0B', summary: 'Disk, net & process checks' },
  { id: 'qp-12', name: 'Mixed Office Flow', mode: 'balanced', minutes: 30, colorHex: '#E11D48', summary: 'Active desktop movement' },
  { id: 'qp-13', name: 'Quarterly Report Scroll', mode: 'subtle', minutes: 25, colorHex: '#8B5CF6', summary: 'Slow scroll & reading rests' },
  { id: 'qp-14', name: 'Tab Comparison Sprint', mode: 'balanced', minutes: 20, colorHex: '#06B6D4', summary: 'Moderate pacing & clicks' },
  { id: 'qp-15', name: 'Lunch / Reading Rest', mode: 'idle', minutes: 25, colorHex: '#64748B', summary: 'Full idle cooldown block' },
  { id: 'qp-16', name: 'Excel Pivot Entry', mode: 'excel', minutes: 20, colorHex: '#10B981', summary: 'Structured row additions' },
  { id: 'qp-17', name: 'Network & Disk Check', mode: 'powershell', minutes: 15, colorHex: '#F59E0B', summary: 'Exact CMD/PS inspection' },
  { id: 'qp-18', name: 'Executive Deck Review', mode: 'subtle', minutes: 20, colorHex: '#8B5CF6', summary: 'Calm slide-by-slide pace' },
  { id: 'qp-19', name: 'Afternoon Keep-Awake', mode: 'subtle', minutes: 20, colorHex: '#3B82F6', summary: 'Subtle presence drift' },
  { id: 'qp-20', name: 'Market Research Sweep', mode: 'balanced', minutes: 25, colorHex: '#06B6D4', summary: 'Browsing & scroll-back' },
  { id: 'qp-21', name: 'EOD Excel Cleanup', mode: 'excel', minutes: 20, colorHex: '#10B981', summary: 'Final edits & saves' },
  { id: 'qp-22', name: 'Late Afternoon Doc Edit', mode: 'subtle', minutes: 20, colorHex: '#8B5CF6', summary: 'Proofreading pauses' },
  { id: 'qp-23', name: 'Final Log & Drive Check', mode: 'powershell', minutes: 10, colorHex: '#F59E0B', summary: 'End-of-day console sweep' },
  { id: 'qp-24', name: 'Evening Mixed Wrap-Up', mode: 'balanced', minutes: 25, colorHex: '#E11D48', summary: 'Wrap-up desktop flow' },
];

export function presetToPlaylistStep(preset: QueuePreset): PlaylistStep {
  return {
    id: `step-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
    mode: preset.mode,
    minutes: preset.minutes,
    name: preset.name,
    colorHex: preset.colorHex,
  };
}

export function formatMinutesTotal(totalMin: number): string {
  const h = Math.floor(totalMin / 60);
  const m = totalMin % 60;
  if (h === 0) return `${m}m`;
  if (m === 0) return `${h}h`;
  return `${h}h ${m}m`;
}
