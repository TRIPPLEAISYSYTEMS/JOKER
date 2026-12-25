package com.joker.bthid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Built-in & user-saved pure terminal scripts stored locally on the phone.
 * Zero personal data exposure, zero file opens, zero disk writes, zero settings changes.
 * All scripts are checked by ScriptGuardrails before execution.
 */
object ScriptLibrary {

    private const val PREFS_NAME = "joker_custom_scripts_prefs"
    private const val KEY_CUSTOM = "custom_scripts_json"
    private const val PS_VAR = "$"

    data class ScriptVar(
        val key: String,
        val label: String,
        val defaultValue: String
    )

    data class ScriptItem(
        val id: String,
        val title: String,
        val category: String, // "powershell", "cmd", "custom"
        val language: String, // "powershell", "cmd"
        val summary: String,
        val variables: List<ScriptVar>,
        val template: String,
        val quickCommand: String = "",
        val isCustom: Boolean = false
    )

    val BUILT_IN: List<ScriptItem> = listOf(
        ScriptItem(
            id = "ps-synthetic-metrics-loop",
            title = "Synthetic Metrics Stream (Terminal Only)",
            category = "powershell",
            language = "powershell",
            summary = "Pure in-memory telemetry simulation printing timestamps, synthetic latency, and batch counts with zero personal data or disk access.",
            variables = listOf(
                ScriptVar("CYCLES", "Loop count", "12"),
                ScriptVar("PAUSE_SEC", "Seconds between lines", "8")
            ),
            template = listOf(
                "# Pure Terminal Synthetic Metrics (No PII, No Files)",
                "for (${PS_VAR}i = 1; ${PS_VAR}i -le {{CYCLES}}; ${PS_VAR}i++) {",
                "  ${PS_VAR}lat = Get-Random -Minimum 4 -Maximum 42",
                "  ${PS_VAR}rps = Get-Random -Minimum 120 -Maximum 680",
                "  ${PS_VAR}ok = [Math]::Round((Get-Random -Minimum 975 -Maximum 1000) / 10.0, 1)",
                "  Write-Host \"[#${PS_VAR}i $(Get-Date -Format 'HH:mm:ss')] latency=${PS_VAR}lat ms | rps=${PS_VAR}rps | pass=${PS_VAR}ok%\" -ForegroundColor Cyan",
                "  Start-Sleep -Seconds {{PAUSE_SEC}}",
                "}",
                "Write-Host 'Synthetic metrics stream completed.' -ForegroundColor Green"
            ).joinToString("\n"),
            quickCommand = "1..4 | ForEach-Object { Write-Host \"[SAMPLE] #${PS_VAR}_ latency=\$(Get-Random -Min 5 -Max 38)ms\" -ForegroundColor Cyan }"
        ),
        ScriptItem(
            id = "ps-json-pipeline-lab",
            title = "In-Memory JSON Pipeline & Aggregation",
            category = "powershell",
            language = "powershell",
            summary = "Builds synthetic order records strictly in RAM, serializes to JSON, parses back, and summarizes totals in the console.",
            variables = listOf(
                ScriptVar("ROW_COUNT", "Synthetic rows", "16")
            ),
            template = listOf(
                "# Pure In-Memory JSON Pipeline (Zero Disk I/O)",
                "${PS_VAR}regions = @('North','South','East','West','Central')",
                "${PS_VAR}rows = 1..{{ROW_COUNT}} | ForEach-Object {",
                "  [PSCustomObject]@{",
                "    Id = \"ORD-${PS_VAR}_\"",
                "    Region = (${PS_VAR}regions | Get-Random)",
                "    Qty = Get-Random -Minimum 1 -Maximum 25",
                "    Unit = Get-Random -Minimum 15 -Maximum 140",
                "  }",
                "}",
                "${PS_VAR}json = ${PS_VAR}rows | ConvertTo-Json -Compress",
                "${PS_VAR}parsed = ${PS_VAR}json | ConvertFrom-Json",
                "${PS_VAR}parsed | Group-Object Region | ForEach-Object {",
                "  ${PS_VAR}sum = (${PS_VAR}_.Group | ForEach-Object { ${PS_VAR}_.Qty * ${PS_VAR}_.Unit } | Measure-Object -Sum).Sum",
                "  [PSCustomObject]@{ Region = ${PS_VAR}_.Name; Orders = ${PS_VAR}_.Count; Total = ${PS_VAR}sum }",
                "} | Format-Table -AutoSize"
            ).joinToString("\n"),
            quickCommand = "[PSCustomObject]@{id='ORD-1';qty=(Get-Random -Min 1 -Max 20);ok=\$true} | ConvertTo-Json -Compress"
        ),
        ScriptItem(
            id = "ps-math-benchmark",
            title = "Pure Math & Prime Sieve Benchmark",
            category = "powershell",
            language = "powershell",
            summary = "Runs lightweight in-memory prime checks, Fibonacci series, and stopwatch timing inside the terminal.",
            variables = listOf(
                ScriptVar("LIMIT", "Max number to check", "200")
            ),
            template = listOf(
                "# Pure In-Memory Math Benchmark",
                "${PS_VAR}sw = [Diagnostics.Stopwatch]::StartNew()",
                "${PS_VAR}primes = 2..{{LIMIT}} | Where-Object {",
                "  ${PS_VAR}n = ${PS_VAR}_",
                "  -not (2..[Math]::Max(2, [Math]::Floor([Math]::Sqrt(${PS_VAR}n))) | Where-Object { ${PS_VAR}n -ne ${PS_VAR}_ -and (${PS_VAR}n % ${PS_VAR}_ -eq 0) })",
                "}",
                "${PS_VAR}sw.Stop()",
                "Write-Host \"Found ${PS_VAR}(${PS_VAR}primes.Count) primes <= {{LIMIT}} in ${PS_VAR}(${PS_VAR}sw.ElapsedMilliseconds)ms\" -ForegroundColor Green",
                "${PS_VAR}primes | Select-Object -Last 10"
            ).joinToString("\n"),
            quickCommand = "(2..60 | Where-Object { \$n=\$_; -not (2..7 | Where-Object { \$n -ne \$_ -and \$n % \$_ -eq 0 }) }) -join ', '"
        ),
        ScriptItem(
            id = "ps-hash-sampler",
            title = "In-Memory Token & SHA-256 Sampler",
            category = "powershell",
            language = "powershell",
            summary = "Generates random alphanumeric strings purely in memory and outputs truncated SHA-256 digests.",
            variables = listOf(
                ScriptVar("SAMPLES", "Tokens to generate", "8")
            ),
            template = listOf(
                "# Pure In-Memory SHA-256 Sampler (Never Reads Disk)",
                "${PS_VAR}sha = [Security.Cryptography.SHA256]::Create()",
                "1..{{SAMPLES}} | ForEach-Object {",
                "  ${PS_VAR}tok = [guid]::NewGuid().ToString().Substring(0, 12)",
                "  ${PS_VAR}bytes = [Text.Encoding]::UTF8.GetBytes(${PS_VAR}tok)",
                "  ${PS_VAR}hash = [BitConverter]::ToString(${PS_VAR}sha.ComputeHash(${PS_VAR}bytes)).Replace('-', '').Substring(0, 16)",
                "  Write-Host \"[#${PS_VAR}_] token=${PS_VAR}tok  digest=${PS_VAR}hash\"",
                "}",
                "${PS_VAR}sha.Dispose()"
            ).joinToString("\n"),
            quickCommand = "1..4 | ForEach-Object { [guid]::NewGuid().ToString().Substring(0,12) }"
        ),
        ScriptItem(
            id = "ps-simulated-build",
            title = "Simulated Build & Test Console Log",
            category = "powershell",
            language = "powershell",
            summary = "Emits clean terminal-only build, lint, and synthetic test phases with randomized durations and zero external commands.",
            variables = listOf(
                ScriptVar("ROUNDS", "Build cycles", "4"),
                ScriptVar("DELAY_SEC", "Step delay (sec)", "4")
            ),
            template = listOf(
                "# Simulated Build & Test Runner (Terminal Only)",
                "${PS_VAR}steps = @('parse','compile','optimize','unit-tests','checksum','summary')",
                "for (${PS_VAR}r = 1; ${PS_VAR}r -le {{ROUNDS}}; ${PS_VAR}r++) {",
                "  Write-Host \"=== RUN ${PS_VAR}r/{{ROUNDS}} ($(Get-Date -Format 'HH:mm:ss')) ===\" -ForegroundColor Yellow",
                "  foreach (${PS_VAR}s in ${PS_VAR}steps) {",
                "    ${PS_VAR}ms = Get-Random -Minimum 40 -Maximum 260",
                "    Write-Host \"  [OK] ${PS_VAR}s completed in ${PS_VAR}ms ms\" -ForegroundColor Green",
                "    Start-Sleep -Seconds {{DELAY_SEC}}",
                "  }",
                "}",
                "Write-Host 'All simulated stages passed.' -ForegroundColor Cyan"
            ).joinToString("\n"),
            quickCommand = "Write-Host '[OK] build=0 errors, tests=48/48 passed' -ForegroundColor Green"
        ),
        ScriptItem(
            id = "cmd-console-pulse",
            title = "CMD Safe Color & Counter Pulse",
            category = "cmd",
            language = "cmd",
            summary = "Pure anonymous CMD loop showing counters, dates, loopback check, and console color transitions.",
            variables = listOf(
                ScriptVar("CYCLES", "Loop count", "5"),
                ScriptVar("PAUSE_SEC", "Pause between steps", "8")
            ),
            template = listOf(
                "@echo off",
                "title Terminal Pulse Console",
                "for /L %%N in (1,1,{{CYCLES}}) do (",
                "  color 0A",
                "  echo [PASS %%N/{{CYCLES}}] %DATE% %TIME%",
                "  ver",
                "  timeout /t {{PAUSE_SEC}} /nobreak >nul",
                "  color 0B",
                "  echo [LOOPBACK] checking local stack",
                "  ping -n 1 127.0.0.1 >nul && echo [OK] loopback responsive",
                "  timeout /t {{PAUSE_SEC}} /nobreak >nul",
                ")",
                "color 07",
                "echo Pulse routine finished."
            ).joinToString("\n"),
            quickCommand = "color 0A && ver && date /t && time /t"
        ),
        ScriptItem(
            id = "cmd-arithmetic-tables",
            title = "CMD Pure Arithmetic & Table Generator",
            category = "cmd",
            language = "cmd",
            summary = "Computes synthetic multiplication/checksum sequences purely in cmd.exe with zero file or system exposure.",
            variables = listOf(
                ScriptVar("STEPS", "Rows to compute", "10")
            ),
            template = listOf(
                "@echo off",
                "setlocal enabledelayedexpansion",
                "set ACC=0",
                "for /L %%I in (1,1,{{STEPS}}) do (",
                "  set /a SQ=%%I*%%I",
                "  set /a ACC=!ACC!+!SQ!",
                "  echo step=%%I  sq=!SQ!  running_sum=!ACC!",
                ")",
                "echo Final checksum=!ACC!"
            ).joinToString("\n"),
            quickCommand = "for /L %i in (1,1,5) do @set /a s=%i*%i >nul & call echo %i done"
        )
    )

    fun lineCount(code: String): Int =
        code.lineSequence().count { it.isNotBlank() && !it.trimStart().startsWith("#") && !it.trimStart().startsWith("REM ", ignoreCase = true) }

    fun resolveCode(item: ScriptItem, overrides: Map<String, String>): String {
        var out = item.template
        for (v in item.variables) {
            val value = overrides[v.key]?.takeIf { it.isNotBlank() } ?: v.defaultValue
            out = out.replace("{{${v.key}}}", value)
        }
        return out
    }

    fun loadCustomScripts(context: Context): List<ScriptItem> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<ScriptItem>()
            for (i in 0 until arr.length()) {
                try {
                    val obj = arr.getJSONObject(i)
                    list.add(
                        ScriptItem(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            category = "custom",
                            language = obj.optString("language", "powershell"),
                            summary = obj.optString("summary", "Custom script saved on phone"),
                            variables = emptyList(),
                            template = obj.getString("template"),
                            quickCommand = obj.optString("quickCommand", ""),
                            isCustom = true
                        )
                    )
                } catch (_: Throwable) {
                }
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveCustomScript(context: Context, title: String, language: String, body: String): ScriptItem {
        val existing = loadCustomScripts(context).toMutableList()
        val item = ScriptItem(
            id = "custom-${System.currentTimeMillis()}",
            title = title.trim().ifEmpty { "Custom Script" },
            category = "custom",
            language = language,
            summary = "Saved locally on your phone (guardrail-checked on run)",
            variables = emptyList(),
            template = body,
            quickCommand = body.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty(),
            isCustom = true
        )
        existing.add(0, item)
        persistCustomScripts(context, existing)
        return item
    }

    fun deleteCustomScript(context: Context, id: String) {
        val filtered = loadCustomScripts(context).filterNot { it.id == id }
        persistCustomScripts(context, filtered)
    }

    private fun persistCustomScripts(context: Context, list: List<ScriptItem>) {
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("title", item.title)
            obj.put("language", item.language)
            obj.put("summary", item.summary)
            obj.put("template", item.template)
            obj.put("quickCommand", item.quickCommand)
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM, arr.toString())
            .apply()
    }
}
