export type AppTab = 'simulator' | 'replay' | 'scripts' | 'remote' | 'settings' | 'bridge';
export type ThemeMode = 'light' | 'dark';
export type AccentTheme = 'joker' | 'cyan' | 'crimson' | 'emerald';

export interface PreferredWorkflow {
  id: string;
  name: string;
  mode: SimulatorConfig['mode'];
  colorHex: string;
  intervalMinSec: number;
  intervalMaxSec: number;
  durationMinutes: number;
  typingWpm: number;
  simulateTypos: boolean;
  readingPauses: boolean;
  scheduleEnabled: boolean;
}

export interface RoomPresence {
  laptops: number;
  phones: number;
  bridges: number;
  total: number;
}

export interface ActivityEvent {
  id: string;
  ts: number;
  source: 'simulator' | 'phone' | 'keyboard' | 'script';
  kind: 'move' | 'click' | 'scroll' | 'key' | 'text' | 'state';
  summary: string;
}

export type PlaylistStepMode = 'balanced' | 'excel' | 'powershell' | 'subtle' | 'idle';

export interface PlaylistStep {
  id: string;
  mode: PlaylistStepMode;
  minutes: number;
  name?: string;
  colorHex?: string;
}

export interface SimulatorConfig {
  mode: 'balanced' | 'excel' | 'powershell' | 'subtle';
  intervalMinSec: number;
  intervalMaxSec: number;
  moveRadius: number;
  naturalCurves: boolean;
  includeClicks: boolean;
  includeScroll: boolean;
  includeKeystrokes: boolean;
  readingPauses: boolean;
  consoleColors: boolean;
  runBasicCommands: boolean;
  typingWpm: number;
  simulateTypos: boolean;
  keystrokeChoice: 'F15' | 'Shift' | 'ScrollLock' | 'ArrowCycle';
  durationMinutes: number;
  forwardToBridge: boolean;
  // Schedule & break controls
  scheduleEnabled: boolean;
  workStart: string;
  workEnd: string;
  breakEveryMin: number;
  breakLengthMin: number;
  // Multi-step playlist
  playlistEnabled: boolean;
  playlist: PlaylistStep[];
}

export type ScriptCategory = 'excel' | 'powershell' | 'human';
export type ScriptLanguage = 'powershell' | 'vba' | 'bat';

export interface ScriptVariable {
  key: string;
  label: string;
  defaultValue: string;
  placeholder?: string;
}

export interface ScriptTemplate {
  id: string;
  title: string;
  category: ScriptCategory;
  language: ScriptLanguage;
  fileExt: string;
  summary: string;
  durationHint: string;
  targetApp: string;
  code: string;
  variables?: ScriptVariable[];
  isCustom?: boolean;
}
