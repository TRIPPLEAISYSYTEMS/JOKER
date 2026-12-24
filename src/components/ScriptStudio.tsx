import { useEffect, useMemo, useState } from 'react';
import { Check, Copy, Download, Play, Plus, Search, Trash2, X } from 'lucide-react';
import { BUILT_IN_SCRIPTS, resolveScriptVariables } from '../scripts/library';
import {
  CATALOG_ITEMS,
  CatalogCategory,
  countCatalogByCategory,
  wrapPowerShellForCmd,
} from '../scripts/catalog';
import { RoomPresence, ScriptCategory, ScriptLanguage, ScriptTemplate } from '../types';

const CUSTOM_STORAGE_KEY = 'keyglide_custom_scripts_v1';

function loadCustomScripts(): ScriptTemplate[] {
  try {
    const raw = localStorage.getItem(CUSTOM_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

interface ScriptStudioProps {
  presence: RoomPresence;
  onRunRemoteScript: (script: { title: string; language: ScriptLanguage; code: string }) => boolean;
  onGoToBridge: () => void;
}

export function ScriptStudio({ presence, onRunRemoteScript, onGoToBridge }: ScriptStudioProps) {
  const [studioMode, setStudioMode] = useState<'catalog' | 'templates'>('catalog');
  const [catalogCategory, setCatalogCategory] = useState<'all' | CatalogCategory>('all');
  const [catalogQuery, setCatalogQuery] = useState('');
  const [catalogLimit, setCatalogLimit] = useState(30);
  const [wrapPsForCmd, setWrapPsForCmd] = useState(false);

  const [customScripts, setCustomScripts] = useState<ScriptTemplate[]>(loadCustomScripts);
  const [filter, setFilter] = useState<'all' | ScriptCategory>('all');
  const [query, setQuery] = useState('');
  const [selectedId, setSelectedId] = useState<string>(BUILT_IN_SCRIPTS[0].id);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [runNotice, setRunNotice] = useState<string>('');
  const [composerOpen, setComposerOpen] = useState(false);
  const [variableValues, setVariableValues] = useState<Record<string, Record<string, string>>>({});

  const [draftTitle, setDraftTitle] = useState('');
  const [draftCategory, setDraftCategory] = useState<ScriptCategory>('excel');
  const [draftLanguage, setDraftLanguage] = useState<ScriptLanguage>('powershell');
  const [draftSummary, setDraftSummary] = useState('');
  const [draftCode, setDraftCode] = useState('');

  useEffect(() => {
    try {
      localStorage.setItem(CUSTOM_STORAGE_KEY, JSON.stringify(customScripts));
    } catch {
      // Ignore storage quota errors
    }
  }, [customScripts]);

  const allScripts = useMemo(
    () => [...customScripts, ...BUILT_IN_SCRIPTS],
    [customScripts]
  );

  const filteredScripts = useMemo(() => {
    const q = query.trim().toLowerCase();
    return allScripts.filter((s) => {
      if (filter !== 'all' && s.category !== filter) return false;
      if (!q) return true;
      return (
        s.title.toLowerCase().includes(q) ||
        s.summary.toLowerCase().includes(q) ||
        s.targetApp.toLowerCase().includes(q) ||
        s.language.toLowerCase().includes(q)
      );
    });
  }, [allScripts, filter, query]);

  const filteredCatalog = useMemo(() => {
    const q = catalogQuery.trim().toLowerCase();
    return CATALOG_ITEMS.filter((item) => {
      if (catalogCategory !== 'all' && item.category !== catalogCategory) return false;
      if (!q) return true;
      return (
        item.title.toLowerCase().includes(q) ||
        item.payload.toLowerCase().includes(q) ||
        item.note.toLowerCase().includes(q)
      );
    });
  }, [catalogCategory, catalogQuery]);

  const shownCatalog = useMemo(
    () => filteredCatalog.slice(0, catalogLimit),
    [filteredCatalog, catalogLimit]
  );

  const handleCopyText = async (id: string, text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedId(id);
      window.setTimeout(() => setCopiedId(null), 1600);
    } catch {
      // ignore
    }
  };

  const handleRunCatalogItem = (id: string, title: string, category: CatalogCategory, payload: string) => {
    if (presence.bridges === 0) {
      setRunNotice('Connect your Windows bridge first to run commands on your PC.');
      window.setTimeout(() => setRunNotice(''), 4000);
      return;
    }
    const lang: ScriptLanguage =
      category === 'cmd' || (category === 'powershell' && wrapPsForCmd) ? 'bat' : 'powershell';
    const ok = onRunRemoteScript({ title, language: lang, code: payload });
    setRunNotice(ok ? `Sent "${title}" (${id}) to Windows bridge.` : 'Unable to send — check connection.');
    window.setTimeout(() => setRunNotice(''), 3500);
  };

  const selectedScript =
    filteredScripts.find((s) => s.id === selectedId) ||
    allScripts.find((s) => s.id === selectedId) ||
    filteredScripts[0] ||
    null;

  const activeVarValues = useMemo(() => {
    if (!selectedScript?.variables) return {};
    const saved = variableValues[selectedScript.id] || {};
    const merged: Record<string, string> = {};
    for (const v of selectedScript.variables) {
      merged[v.key] = v.key in saved ? saved[v.key] : v.defaultValue;
    }
    return merged;
  }, [selectedScript, variableValues]);

  const resolvedCode = useMemo(() => {
    if (!selectedScript) return '';
    return selectedScript.variables
      ? resolveScriptVariables(selectedScript.code, activeVarValues)
      : selectedScript.code;
  }, [selectedScript, activeVarValues]);

  const handleVarChange = (scriptId: string, varKey: string, val: string) => {
    setVariableValues((prev) => ({
      ...prev,
      [scriptId]: {
        ...(prev[scriptId] || {}),
        [varKey]: val,
      },
    }));
  };

  const handleCopy = async () => {
    if (!selectedScript) return;
    try {
      await navigator.clipboard.writeText(resolvedCode);
      setCopiedId(selectedScript.id);
      window.setTimeout(() => setCopiedId(null), 1800);
    } catch {
      // ignore
    }
  };

  const handleDownload = () => {
    if (!selectedScript) return;
    const blob = new Blob([resolvedCode], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    const safeName = selectedScript.title
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '-')
      .replace(/^-|-$/g, '');
    a.download = `${safeName || 'script'}${selectedScript.fileExt}`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const handleSendToBridge = () => {
    if (!selectedScript) return;
    if (presence.bridges === 0) {
      setRunNotice('Connect your Windows bridge first to launch scripts remotely.');
      window.setTimeout(() => setRunNotice(''), 4000);
      return;
    }
    const ok = onRunRemoteScript({
      title: selectedScript.title,
      language: selectedScript.language,
      code: resolvedCode,
    });
    setRunNotice(
      ok
        ? `Sent "${selectedScript.title}" to Windows bridge.`
        : 'Unable to send — check connection.'
    );
    window.setTimeout(() => setRunNotice(''), 3500);
  };

  const handleSaveCustom = (e: React.FormEvent) => {
    e.preventDefault();
    if (!draftTitle.trim() || !draftCode.trim()) return;
    const newItem: ScriptTemplate = {
      id: `custom-${Date.now()}`,
      title: draftTitle.trim(),
      category: draftCategory,
      language: draftLanguage,
      fileExt: draftLanguage === 'vba' ? '.bas' : draftLanguage === 'bat' ? '.bat' : '.ps1',
      summary: draftSummary.trim() || 'Custom saved automation script.',
      durationHint: 'Custom',
      targetApp:
        draftLanguage === 'bat'
          ? 'Command Prompt (cmd.exe)'
          : draftCategory === 'excel'
            ? 'Microsoft Excel'
            : 'PowerShell',
      code: draftCode,
      isCustom: true,
    };
    setCustomScripts((prev) => [newItem, ...prev]);
    setSelectedId(newItem.id);
    setDraftTitle('');
    setDraftSummary('');
    setDraftCode('');
    setComposerOpen(false);
  };

  const handleDeleteCustom = (id: string) => {
    setCustomScripts((prev) => prev.filter((s) => s.id !== id));
    if (selectedId === id) {
      setSelectedId(BUILT_IN_SCRIPTS[0].id);
    }
  };

  return (
    <div className="mx-auto w-full max-w-[1280px] px-4 py-8 sm:px-6 lg:px-8">
      <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-slate-900 sm:text-3xl dark:text-slate-100">
            Scripts &amp; 1,000-Option Library
          </h1>
          <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
            Clean, verified Excel formulas, pure CMD commands, PowerShell cmdlets, mouse patterns, and input tests — typed with zero typos and automatic Caps Lock safety.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <div className="inline-flex rounded-lg bg-slate-100 p-1 dark:bg-slate-800/80">
            <button
              type="button"
              onClick={() => setStudioMode('catalog')}
              className={`h-8 rounded-md px-3 text-xs font-medium transition-colors whitespace-nowrap ${
                studioMode === 'catalog'
                  ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-900 dark:text-white'
                  : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
              }`}
            >
              1,000 Library
            </button>
            <button
              type="button"
              onClick={() => setStudioMode('templates')}
              className={`h-8 rounded-md px-3 text-xs font-medium transition-colors whitespace-nowrap ${
                studioMode === 'templates'
                  ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-900 dark:text-white'
                  : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
              }`}
            >
              Templates &amp; Custom
            </button>
          </div>

          <button
            type="button"
            onClick={() => {
              setStudioMode('templates');
              setComposerOpen(true);
            }}
            className="inline-flex h-10 items-center justify-center gap-2 rounded-lg bg-teal-700 px-4 text-sm font-medium text-white transition-colors hover:bg-teal-800 whitespace-nowrap shrink-0 dark:bg-teal-600 dark:hover:bg-teal-500"
          >
            <Plus className="h-4 w-4" />
            New script
          </button>
        </div>
      </div>

      {studioMode === 'catalog' && (
        <div className="space-y-4">
          <div className="flex flex-col gap-3 rounded-2xl border border-slate-200 bg-white p-4 dark:border-slate-800 dark:bg-slate-900">
            <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
              <div className="flex flex-wrap items-center gap-1 rounded-lg bg-slate-100 p-1 dark:bg-slate-800/80">
                {(
                  [
                    ['all', `All (${countCatalogByCategory('all')})`],
                    ['excel', `Excel (${countCatalogByCategory('excel')})`],
                    ['cmd', `CMD (${countCatalogByCategory('cmd')})`],
                    ['powershell', `PS (${countCatalogByCategory('powershell')})`],
                    ['mouse', `Mouse (${countCatalogByCategory('mouse')})`],
                    ['tests', `Tests (${countCatalogByCategory('tests')})`],
                  ] as const
                ).map(([key, label]) => (
                  <button
                    key={key}
                    type="button"
                    onClick={() => {
                      setCatalogCategory(key);
                      setCatalogLimit(30);
                    }}
                    className={`h-8 rounded-md px-3 text-xs font-medium transition-colors whitespace-nowrap ${
                      catalogCategory === key
                        ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-900 dark:text-white'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
                    }`}
                  >
                    {label}
                  </button>
                ))}
              </div>

              <div className="relative w-full lg:w-72">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
                <input
                  type="text"
                  value={catalogQuery}
                  onChange={(e) => {
                    setCatalogQuery(e.target.value);
                    setCatalogLimit(30);
                  }}
                  placeholder="Search 1,000 Excel, CMD, PS, mouse, tests..."
                  className="h-10 w-full rounded-lg border border-slate-200 bg-white pl-9 pr-3 text-sm text-slate-900 placeholder:text-slate-400 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                />
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-600 dark:text-slate-400">
              <label className="inline-flex cursor-pointer items-center gap-2 select-none">
                <input
                  type="checkbox"
                  checked={wrapPsForCmd}
                  onChange={(e) => setWrapPsForCmd(e.target.checked)}
                  className="h-4 w-4 rounded border-slate-300 text-teal-600 focus:ring-teal-500"
                />
                <span>Wrap PowerShell items for CMD (<code className="font-mono">powershell -Command &quot;...&quot;</code>)</span>
              </label>
              <span>
                Showing <strong className="text-slate-900 dark:text-slate-100">{shownCatalog.length}</strong> of{' '}
                <strong className="text-slate-900 dark:text-slate-100">{filteredCatalog.length}</strong> clean options
              </span>
            </div>

            {runNotice && (
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-slate-100 px-3 py-2 text-xs text-slate-700 dark:bg-slate-800 dark:text-slate-200">
                <span>{runNotice}</span>
                {presence.bridges === 0 && (
                  <button
                    type="button"
                    onClick={onGoToBridge}
                    className="font-medium text-teal-700 underline-offset-4 hover:underline dark:text-teal-400"
                  >
                    Open Bridge Setup
                  </button>
                )}
              </div>
            )}
          </div>

          {shownCatalog.length === 0 ? (
            <div className="rounded-2xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-400">
              No matching options for &quot;{catalogQuery}&quot;.
            </div>
          ) : (
            <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
              {shownCatalog.map((item) => {
                const payload =
                  wrapPsForCmd && item.category === 'powershell'
                    ? wrapPowerShellForCmd(item.payload)
                    : item.payload;
                const badgeClass =
                  item.category === 'excel'
                    ? 'text-emerald-700 bg-emerald-50 border-emerald-200 dark:text-emerald-300 dark:bg-emerald-950/50 dark:border-emerald-800'
                    : item.category === 'cmd'
                      ? 'text-amber-700 bg-amber-50 border-amber-200 dark:text-amber-300 dark:bg-amber-950/50 dark:border-amber-800'
                      : item.category === 'powershell'
                        ? 'text-cyan-700 bg-cyan-50 border-cyan-200 dark:text-cyan-300 dark:bg-cyan-950/50 dark:border-cyan-800'
                        : item.category === 'mouse'
                          ? 'text-pink-700 bg-pink-50 border-pink-200 dark:text-pink-300 dark:bg-pink-950/50 dark:border-pink-800'
                          : 'text-violet-700 bg-violet-50 border-violet-200 dark:text-violet-300 dark:bg-violet-950/50 dark:border-violet-800';
                const badgeText =
                  item.category === 'powershell' && wrapPsForCmd
                    ? 'PS→CMD'
                    : item.category === 'powershell'
                      ? 'PS'
                      : item.category === 'tests'
                        ? 'TEST'
                        : item.category.toUpperCase();

                return (
                  <div
                    key={item.id}
                    className="flex flex-col justify-between rounded-2xl border border-slate-200 bg-white p-4 dark:border-slate-800 dark:bg-slate-900"
                  >
                    <div>
                      <div className="flex items-start justify-between gap-2">
                        <h3 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                          {item.title}
                        </h3>
                        <span
                          className={`shrink-0 rounded-md border px-2 py-0.5 text-[10px] font-semibold tracking-wide ${badgeClass}`}
                        >
                          {badgeText}
                        </span>
                      </div>
                      <pre className="mt-2.5 overflow-x-auto rounded-lg bg-[#0B1220] px-3 py-2 font-mono text-[11.5px] leading-relaxed text-slate-200">
                        <code>{payload}</code>
                      </pre>
                      <p className="mt-2 text-xs text-slate-500 dark:text-slate-400">{item.note}</p>
                    </div>

                    <div className="mt-3 flex flex-wrap items-center gap-2">
                      {(item.category === 'cmd' || item.category === 'powershell') && (
                        <button
                          type="button"
                          onClick={() => handleRunCatalogItem(item.id, item.title, item.category, payload)}
                          className="inline-flex h-8 items-center gap-1.5 rounded-lg bg-teal-700 px-3 text-xs font-medium text-white transition-colors hover:bg-teal-800 dark:bg-teal-600 dark:hover:bg-teal-500"
                        >
                          <Play className="h-3 w-3 fill-current" />
                          Run on laptop
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() => handleCopyText(item.id, payload)}
                        className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 text-xs font-medium text-slate-800 transition-colors hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
                      >
                        {copiedId === item.id ? (
                          <Check className="h-3.5 w-3.5 text-teal-600 dark:text-teal-400" />
                        ) : (
                          <Copy className="h-3.5 w-3.5" />
                        )}
                        {copiedId === item.id ? 'Copied' : 'Copy'}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {filteredCatalog.length > shownCatalog.length && (
            <div className="flex justify-center pt-2">
              <button
                type="button"
                onClick={() => setCatalogLimit((prev) => prev + 30)}
                className="h-10 rounded-lg border border-slate-200 bg-white px-5 text-sm font-medium text-slate-800 transition-colors hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100 dark:hover:bg-slate-800"
              >
                Show 30 more ({filteredCatalog.length - shownCatalog.length} remaining)
              </button>
            </div>
          )}
        </div>
      )}

      {studioMode === 'templates' && (
        <>
      {/* Filter & Search Toolbar */}
      <div className="mb-6 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex flex-wrap items-center gap-1 rounded-lg bg-slate-100 p-1 dark:bg-slate-800/80">
          {(
            [
              ['all', 'All scripts'],
              ['excel', 'Excel'],
              ['powershell', 'PowerShell'],
              ['human', 'Human activity'],
            ] as const
          ).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => setFilter(key)}
              className={`h-8 rounded-md px-3 text-xs font-medium transition-colors whitespace-nowrap ${
                filter === key
                  ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-900 dark:text-white'
                  : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        <div className="relative w-full sm:w-64">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search scripts..."
            className="h-10 w-full rounded-lg border border-slate-200 bg-white pl-9 pr-3 text-sm text-slate-900 placeholder:text-slate-400 focus:border-teal-600 focus:outline-none dark:border-slate-800 dark:bg-slate-900 dark:text-slate-100"
          />
        </div>
      </div>

      {/* Master-Detail Split */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-[340px_minmax(0,1fr)] lg:items-start">
        <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white dark:border-slate-800 dark:bg-slate-900">
          {filteredScripts.length === 0 ? (
            <div className="p-6 text-center text-sm text-slate-500 dark:text-slate-400">
              No matching scripts found.
            </div>
          ) : (
            <ul className="divide-y divide-slate-100 dark:divide-slate-800">
              {filteredScripts.map((script) => {
                const active = selectedScript?.id === script.id;
                return (
                  <li key={script.id}>
                    <button
                      type="button"
                      onClick={() => {
                        setSelectedId(script.id);
                        setRunNotice('');
                      }}
                      className={`w-full px-4 py-3.5 text-left transition-colors ${
                        active
                          ? 'bg-teal-50/75 dark:bg-teal-950/40'
                          : 'hover:bg-slate-50 dark:hover:bg-slate-800/60'
                      }`}
                    >
                      <div className="text-sm font-medium text-slate-900 dark:text-slate-100">
                        {script.title}
                      </div>
                      <div className="mt-1 flex flex-wrap items-center gap-x-1.5 text-xs text-slate-500 dark:text-slate-400">
                        <span className="capitalize">{script.category}</span>
                        <span aria-hidden="true">·</span>
                        <span>
                          {script.language === 'vba'
                            ? 'VBA Macro'
                            : script.language === 'bat'
                              ? 'CMD Batch'
                              : 'PowerShell'}
                        </span>
                        {script.isCustom && (
                          <>
                            <span aria-hidden="true">·</span>
                            <span className="text-teal-700 dark:text-teal-400">Saved</span>
                          </>
                        )}
                      </div>
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
        </div>

        {/* Script Inspector */}
        {selectedScript ? (
          <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white dark:border-slate-800 dark:bg-slate-900">
            <div className="border-b border-slate-100 p-5 dark:border-slate-800">
              <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
                <div className="max-w-2xl">
                  <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
                    {selectedScript.title}
                  </h2>
                  <div className="mt-1 flex flex-wrap items-center gap-x-2 text-xs text-slate-500 dark:text-slate-400">
                    <span>{selectedScript.targetApp}</span>
                    <span aria-hidden="true">·</span>
                    <span>
                      {selectedScript.language === 'vba'
                        ? 'VBA Macro (.bas)'
                        : selectedScript.language === 'bat'
                          ? 'CMD Batch (.bat)'
                          : 'PowerShell (.ps1)'}
                    </span>
                    <span aria-hidden="true">·</span>
                    <span>{selectedScript.durationHint}</span>
                  </div>
                  <p className="mt-3 text-sm leading-relaxed text-slate-600 dark:text-slate-300">
                    {selectedScript.summary}
                  </p>
                </div>

                <div className="flex shrink-0 flex-wrap items-center gap-2">
                  {(selectedScript.language === 'powershell' || selectedScript.language === 'bat') && (
                    <button
                      type="button"
                      onClick={handleSendToBridge}
                      className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-teal-700 px-3.5 text-xs font-medium text-white transition-colors hover:bg-teal-800 whitespace-nowrap dark:bg-teal-600 dark:hover:bg-teal-500"
                    >
                      <Play className="h-3.5 w-3.5 fill-current" />
                      Run on laptop
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={handleCopy}
                    className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3.5 text-xs font-medium text-slate-800 transition-colors hover:bg-slate-50 whitespace-nowrap dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
                  >
                    {copiedId === selectedScript.id ? (
                      <Check className="h-3.5 w-3.5 text-teal-600 dark:text-teal-400" />
                    ) : (
                      <Copy className="h-3.5 w-3.5" />
                    )}
                    {copiedId === selectedScript.id ? 'Copied' : 'Copy'}
                  </button>
                  <button
                    type="button"
                    onClick={handleDownload}
                    className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 text-xs font-medium text-white transition-colors hover:bg-slate-800 whitespace-nowrap dark:bg-slate-100 dark:text-slate-900 dark:hover:bg-white"
                  >
                    <Download className="h-3.5 w-3.5" />
                    Download {selectedScript.fileExt}
                  </button>
                  {selectedScript.isCustom && (
                    <button
                      type="button"
                      onClick={() => handleDeleteCustom(selectedScript.id)}
                      aria-label="Delete custom script"
                      className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-slate-200 text-slate-500 transition-colors hover:bg-red-50 hover:text-red-600 dark:border-slate-700 dark:text-slate-400 dark:hover:bg-red-950/40 dark:hover:text-red-400"
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
                  )}
                </div>
              </div>

              {runNotice && (
                <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-lg bg-slate-100 px-3 py-2 text-xs text-slate-700 dark:bg-slate-800 dark:text-slate-200">
                  <span>{runNotice}</span>
                  {presence.bridges === 0 && (
                    <button
                      type="button"
                      onClick={onGoToBridge}
                      className="font-medium text-teal-700 underline-offset-4 hover:underline dark:text-teal-400"
                    >
                      Open Bridge Setup
                    </button>
                  )}
                </div>
              )}

              {/* Live Variable Customizer */}
              {selectedScript.variables && selectedScript.variables.length > 0 && (
                <div className="mt-4 border-t border-slate-100 pt-4 dark:border-slate-800">
                  <div className="mb-2.5 text-xs font-medium text-slate-500 dark:text-slate-400">
                    Customize variables (updates code below live)
                  </div>
                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
                    {selectedScript.variables.map((v) => (
                      <label key={v.key} className="flex flex-col gap-1 text-[11px] font-medium text-slate-600 dark:text-slate-400">
                        {v.label}
                        <input
                          type="text"
                          value={activeVarValues[v.key] ?? v.defaultValue}
                          onChange={(e) => handleVarChange(selectedScript.id, v.key, e.target.value)}
                          className="h-9 rounded-lg border border-slate-200 bg-slate-50 px-2.5 font-mono text-xs font-normal text-slate-900 focus:border-teal-600 focus:bg-white focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100 dark:focus:bg-slate-900"
                        />
                      </label>
                    ))}
                  </div>
                </div>
              )}
            </div>

            <div className="bg-[#0B1220] p-5">
              <pre className="code-scroll max-h-[500px] overflow-auto font-mono text-[12.5px] leading-relaxed text-slate-200">
                <code>{resolvedCode}</code>
              </pre>
            </div>
          </div>
        ) : (
          <div className="rounded-2xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-400">
            Select a script from the list to inspect and download it.
          </div>
        )}
      </div>
        </>
      )}

      {/* Custom Script Modal */}
      {composerOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/55 p-4 backdrop-blur-xs"
          role="dialog"
          aria-modal="true"
          onClick={() => setComposerOpen(false)}
        >
          <form
            onSubmit={handleSaveCustom}
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-xl rounded-2xl border border-slate-200 bg-white p-6 shadow-xl dark:border-slate-800 dark:bg-slate-900"
          >
            <div className="flex items-center justify-between border-b border-slate-100 pb-4 dark:border-slate-800">
              <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">Save custom script</h2>
              <button
                type="button"
                onClick={() => setComposerOpen(false)}
                className="flex h-9 w-9 items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 dark:text-slate-400 dark:hover:bg-slate-800"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="mt-4 flex flex-col gap-4">
              <label className="block text-xs font-medium text-slate-700 dark:text-slate-300">
                Title
                <input
                  type="text"
                  required
                  value={draftTitle}
                  onChange={(e) => setDraftTitle(e.target.value)}
                  placeholder="e.g., Daily Pivot Refresh"
                  className="mt-1.5 h-10 w-full rounded-lg border border-slate-200 bg-white px-3 text-sm font-normal text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                />
              </label>

              <div className="grid grid-cols-2 gap-3">
                <label className="block text-xs font-medium text-slate-700 dark:text-slate-300">
                  Category
                  <select
                    value={draftCategory}
                    onChange={(e) => setDraftCategory(e.target.value as ScriptCategory)}
                    className="mt-1.5 h-10 w-full rounded-lg border border-slate-200 bg-white px-2.5 text-sm font-normal text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                  >
                    <option value="excel">Excel</option>
                    <option value="powershell">PowerShell</option>
                    <option value="human">Human Activity</option>
                  </select>
                </label>

                <label className="block text-xs font-medium text-slate-700 dark:text-slate-300">
                  Language
                  <select
                    value={draftLanguage}
                    onChange={(e) => setDraftLanguage(e.target.value as ScriptLanguage)}
                    className="mt-1.5 h-10 w-full rounded-lg border border-slate-200 bg-white px-2.5 text-sm font-normal text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                  >
                    <option value="powershell">PowerShell (.ps1)</option>
                    <option value="bat">CMD Batch (.bat)</option>
                    <option value="vba">Excel VBA (.bas)</option>
                  </select>
                </label>
              </div>

              <label className="block text-xs font-medium text-slate-700 dark:text-slate-300">
                Description
                <input
                  type="text"
                  value={draftSummary}
                  onChange={(e) => setDraftSummary(e.target.value)}
                  placeholder="Short note on what this script runs"
                  className="mt-1.5 h-10 w-full rounded-lg border border-slate-200 bg-white px-3 text-sm font-normal text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                />
              </label>

              <label className="block text-xs font-medium text-slate-700 dark:text-slate-300">
                Script code
                <textarea
                  required
                  rows={8}
                  value={draftCode}
                  onChange={(e) => setDraftCode(e.target.value)}
                  placeholder="Paste your PowerShell or VBA script here..."
                  className="mt-1.5 w-full rounded-lg border border-slate-200 bg-slate-50 p-3 font-mono text-xs font-normal text-slate-900 focus:border-teal-600 focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
                />
              </label>
            </div>

            <div className="mt-6 flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setComposerOpen(false)}
                className="h-10 rounded-lg border border-slate-200 px-4 text-sm font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-300 dark:hover:bg-slate-800"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="h-10 rounded-lg bg-teal-700 px-5 text-sm font-medium text-white hover:bg-teal-800 dark:bg-teal-600 dark:hover:bg-teal-500"
              >
                Save script
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
