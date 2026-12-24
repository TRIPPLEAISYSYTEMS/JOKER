import { useEffect, useState } from 'react';
import {
  Bluetooth,
  BookOpen,
  ChevronLeft,
  ChevronRight,
  FileSpreadsheet,
  ListChecks,
  Palette,
  Smartphone,
  Sparkles,
  X,
} from 'lucide-react';

interface OnboardingModalProps {
  open: boolean;
  onClose: () => void;
}

interface TourStep {
  badge: string;
  title: string;
  subtitle: string;
  color: string;
  icon: typeof Sparkles;
  points: string[];
}

const TOUR_STEPS: TourStep[] = [
  {
    badge: 'Welcome',
    title: 'Welcome to Joker',
    subtitle: 'Local input automation, Bluetooth HID control, and realistic workflows.',
    color: '#8B5CF6',
    icon: Sparkles,
    points: [
      'On the Android APK, all processing happens 100% on your phone over Bluetooth HID—no PC driver or relay software required.',
      'Keeps Bluetooth alive with a foreground service, live battery status, and one-tap emergency STOP.',
      'Tap the ? button in the top header anytime to revisit this feature guide.',
    ],
  },
  {
    badge: 'Bluetooth',
    title: 'Pair & Connect Your PC',
    subtitle: 'Connect directly to your paired Windows or Mac computer.',
    color: '#06B6D4',
    icon: Bluetooth,
    points: [
      'On Android, open Settings → Bluetooth & Paired PC, choose your computer from the paired list, and tap Connect.',
      'Use Pair New to make your phone discoverable, or Reset HID Profile if a PC was paired before installing Joker.',
      'If pairing or connecting fails, Notification Center alerts explain the exact reason and fix.',
    ],
  },
  {
    badge: 'Home',
    title: 'Single Run & Queue Marathon',
    subtitle: 'Switch between realistic single sessions or hours-long chains.',
    color: '#10B981',
    icon: ListChecks,
    points: [
      'Single Run uses curved Bezier mouse movement, variable scroll bursts, dead-zone rests, and safe navigation shortcuts.',
      'Queue Marathon lets you stack 20+ presets to run end-to-end for 2h to 12h with configurable break gaps.',
      'Use Pause, Skip step, or the red STOP control whenever you need to interrupt immediately.',
    ],
  },
  {
    badge: 'Scripts',
    title: '1,000-Option Scripts Library',
    subtitle: 'Curated, clean commands organized across five categories.',
    color: '#F59E0B',
    icon: BookOpen,
    points: [
      'Browse Excel (250), CMD (250), PowerShell (250), Mouse (150), and Tests (100) options.',
      'Caps Lock LED detection keeps uppercase/lowercase accurate so commands never get mangled.',
      'Anti-repeat shuffling and typo-free exact typing keep every command clean.',
    ],
  },
  {
    badge: 'Replay',
    title: 'File Replay (.xlsx, .csv, .ps1, .bat)',
    subtitle: 'Stream your own spreadsheets and scripts step-by-step.',
    color: '#EC4899',
    icon: FileSpreadsheet,
    points: [
      'Load local Excel, CSV, PowerShell, or batch files and replay rows or commands at a human pace.',
      'Skips comment lines automatically and tracks live step progress so nothing gets lost.',
      'Always focus a safe target window before starting automated typing.',
    ],
  },
  {
    badge: 'Remote',
    title: 'Remote Trackpad & Live Typing',
    subtitle: 'Turn your phone screen into a wireless keyboard and mouse.',
    color: '#3B82F6',
    icon: Smartphone,
    points: [
      'Precision touchpad with tap-to-click, right-click, double-click, drag lock, and scrolling.',
      'Send modifier keys (Ctrl, Alt, Win, Shift), quick shortcuts, or type text char-by-char.',
      'Perfect for focusing the right window on your PC right before starting a run.',
    ],
  },
  {
    badge: 'Settings',
    title: 'Themes, Workflows & Alerts',
    subtitle: 'Customize the look, presets, defaults, and diagnostics.',
    color: '#E11D48',
    icon: Palette,
    points: [
      'Toggle Dark or Light mode and pick from Joker, Cyan, Crimson, or Emerald accent palettes.',
      'Create, edit, or delete preferred workflows and tune WPM speed, pauses, and safe-target checks.',
      'Review, copy, share, or test Bluetooth popup notifications under Error Log & Alerts.',
    ],
  },
];

export function OnboardingModal({ open, onClose }: OnboardingModalProps) {
  const [stepIndex, setStepIndex] = useState(0);

  useEffect(() => {
    if (open) setStepIndex(0);
  }, [open]);

  if (!open) return null;

  const step = TOUR_STEPS[stepIndex];
  const Icon = step.icon;
  const isFirst = stepIndex === 0;
  const isLast = stepIndex === TOUR_STEPS.length - 1;

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-black/65 p-0 backdrop-blur-sm sm:items-center sm:p-4"
      role="dialog"
      aria-modal="true"
      aria-label="Joker feature tutorial"
    >
      <div className="w-full max-w-lg overflow-hidden rounded-t-3xl border border-slate-200 bg-white shadow-2xl sm:rounded-2xl dark:border-slate-700 dark:bg-[#131A2D]">
        <div className="h-1.5 w-full" style={{ backgroundColor: step.color }} />

        <div className="p-5 sm:p-6">
          {/* Header row */}
          <div className="flex items-center justify-between gap-3">
            <div className="flex items-center gap-2.5">
              <span
                className="inline-flex h-9 w-9 items-center justify-center rounded-xl text-white shadow-sm"
                style={{ backgroundColor: step.color }}
              >
                <Icon className="h-5 w-5" />
              </span>
              <div className="flex items-center gap-2">
                <span
                  className="rounded-full px-2.5 py-0.5 text-[10px] font-bold uppercase tracking-wider text-white"
                  style={{ backgroundColor: step.color }}
                >
                  {step.badge}
                </span>
                <span className="text-xs font-semibold text-slate-500 tabular-nums dark:text-slate-400">
                  {stepIndex + 1} / {TOUR_STEPS.length}
                </span>
              </div>
            </div>

            <button
              type="button"
              onClick={onClose}
              aria-label="Close tutorial"
              className="flex h-8 w-8 items-center justify-center rounded-lg text-slate-500 transition-colors hover:bg-slate-100 dark:text-slate-400 dark:hover:bg-slate-800"
            >
              <X className="h-4 w-4" />
            </button>
          </div>

          {/* Title & Subtitle */}
          <h2 className="mt-4 text-xl font-bold tracking-tight text-slate-900 dark:text-white">
            {step.title}
          </h2>
          <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">{step.subtitle}</p>

          {/* Feature bullets */}
          <ul className="mt-4 flex flex-col gap-2.5 rounded-xl border border-slate-200 bg-slate-50 p-4 text-sm text-slate-700 dark:border-slate-700/80 dark:bg-[#0F1526] dark:text-slate-200">
            {step.points.map((point) => (
              <li key={point} className="flex items-start gap-2.5 leading-snug">
                <span
                  className="mt-1.5 h-2 w-2 shrink-0 rounded-full"
                  style={{ backgroundColor: step.color }}
                />
                <span>{point}</span>
              </li>
            ))}
          </ul>

          {/* Progress dots */}
          <div className="mt-5 flex items-center justify-center gap-1.5">
            {TOUR_STEPS.map((item, idx) => {
              const active = idx === stepIndex;
              return (
                <button
                  key={item.badge}
                  type="button"
                  aria-label={`Go to step ${idx + 1}: ${item.title}`}
                  onClick={() => setStepIndex(idx)}
                  className="h-2 rounded-full transition-all"
                  style={{
                    width: active ? '24px' : '8px',
                    backgroundColor: active ? step.color : 'rgba(148, 163, 184, 0.45)',
                  }}
                />
              );
            })}
          </div>

          {/* Navigation buttons */}
          <div className="mt-5 flex items-center justify-between gap-2 pb-safe">
            {!isLast ? (
              <button
                type="button"
                onClick={onClose}
                className="h-10 rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-xs font-semibold text-slate-600 transition-colors hover:bg-slate-100 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-300 dark:hover:bg-slate-700"
              >
                Skip
              </button>
            ) : (
              <span />
            )}

            <div className="flex items-center gap-2">
              {!isFirst && (
                <button
                  type="button"
                  onClick={() => setStepIndex((prev) => Math.max(0, prev - 1))}
                  className="inline-flex h-10 items-center gap-1 rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-xs font-semibold text-slate-700 transition-colors hover:bg-slate-100 dark:border-slate-700 dark:bg-[#1B243B] dark:text-slate-200 dark:hover:bg-slate-700"
                >
                  <ChevronLeft className="h-4 w-4" />
                  Back
                </button>
              )}
              <button
                type="button"
                onClick={() => {
                  if (isLast) {
                    onClose();
                  } else {
                    setStepIndex((prev) => Math.min(TOUR_STEPS.length - 1, prev + 1));
                  }
                }}
                className="inline-flex h-10 items-center gap-1 rounded-xl px-5 text-xs font-semibold text-white transition-opacity hover:opacity-90"
                style={{ backgroundColor: step.color }}
              >
                {isLast ? 'Get Started' : 'Next'}
                {!isLast && <ChevronRight className="h-4 w-4" />}
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
