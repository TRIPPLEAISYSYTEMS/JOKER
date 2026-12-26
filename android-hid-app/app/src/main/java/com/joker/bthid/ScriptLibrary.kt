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
        ),
        ScriptItem(
            id = "py-monte-carlo-pi",
            title = "Python Monte Carlo Pi Convergence",
            category = "python",
            language = "python",
            summary = "Estimates Pi in pure memory using randomized unit-circle dart sampling and prints live convergence error across batches.",
            variables = listOf(
                ScriptVar("ROUNDS", "Batch rounds", "8"),
                ScriptVar("SAMPLES", "Darts per round", "25000")
            ),
            template = listOf(
                "# Pure Terminal Python Monte Carlo Pi (Zero Disk / Zero Network)",
                "import math, random, time",
                "inside = 0",
                "total = 0",
                "for r in range(1, {{ROUNDS}} + 1):",
                "    for _ in range({{SAMPLES}}):",
                "        x, y = random.random(), random.random()",
                "        if x * x + y * y <= 1.0:",
                "            inside += 1",
                "    total += {{SAMPLES}}",
                "    est = 4.0 * inside / total",
                "    err = abs(math.pi - est)",
                "    print(f'[R{r}] n={total:,}  pi~={est:.6f}  err={err:.6f}')",
                "    time.sleep(1.2)"
            ).joinToString("\n"),
            quickCommand = "python -c \"import random,math; n=50000; h=sum(random.random()**2+random.random()**2<=1 for _ in range(n)); est=4*h/n; print(f'pi~={est:.6f} err={abs(math.pi-est):.6f}')\""
        ),
        ScriptItem(
            id = "py-matrix-algebra",
            title = "Python Matrix Multiply & Determinant Lab",
            category = "python",
            language = "python",
            summary = "Generates random integer 3x3 matrices in RAM, computes matrix products, traces, transposes, and exact determinants.",
            variables = listOf(
                ScriptVar("TRIALS", "Matrix experiments", "5")
            ),
            template = listOf(
                "# Pure In-Memory 3x3 Linear Algebra (No External Packages)",
                "import random",
                "def det3(m):",
                "    return (m[0][0]*(m[1][1]*m[2][2]-m[1][2]*m[2][1])",
                "          - m[0][1]*(m[1][0]*m[2][2]-m[1][2]*m[2][0])",
                "          + m[0][2]*(m[1][0]*m[2][1]-m[1][1]*m[2][0]))",
                "def mul(a, b):",
                "    return [[sum(a[i][k]*b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]",
                "for t in range(1, {{TRIALS}} + 1):",
                "    a = [[random.randint(-9, 9) for _ in range(3)] for _ in range(3)]",
                "    b = [[random.randint(-9, 9) for _ in range(3)] for _ in range(3)]",
                "    c = mul(a, b)",
                "    tr = sum(c[i][i] for i in range(3))",
                "    print(f'=== Trial {t} | det(A)={det3(a)} det(B)={det3(b)} det(AB)={det3(c)} trace={tr} ===')",
                "    for row in c:",
                "        print('  ', [f'{v:4d}' for v in row])"
            ).joinToString("\n"),
            quickCommand = "python -c \"import random; m=[[random.randint(1,9) for _ in range(3)] for _ in range(3)]; print('trace=', sum(m[i][i] for i in range(3)), m)\""
        ),
        ScriptItem(
            id = "py-prime-goldbach",
            title = "Python Prime Sieve, Twin Primes & Goldbach",
            category = "python",
            language = "python",
            summary = "Runs Sieve of Eratosthenes purely in memory, counts twin prime pairs, and verifies Goldbach decompositions.",
            variables = listOf(
                ScriptVar("LIMIT", "Upper bound", "500")
            ),
            template = listOf(
                "# Pure Terminal Sieve of Eratosthenes & Goldbach Check",
                "n = {{LIMIT}}",
                "sieve = [True] * (n + 1)",
                "sieve[0] = sieve[1] = False",
                "for i in range(2, int(n ** 0.5) + 1):",
                "    if sieve[i]:",
                "        for j in range(i * i, n + 1, i):",
                "            sieve[j] = False",
                "primes = [i for i, ok in enumerate(sieve) if ok]",
                "twins = [(p, p + 2) for p in primes if p + 2 <= n and sieve[p + 2]]",
                "print(f'Primes <= {n}: {len(primes)} | Largest: {primes[-1]} | Twin pairs: {len(twins)}')",
                "print('Sample twins:', twins[-6:])",
                "pset = set(primes)",
                "for even in range(40, min(n, 62), 4):",
                "    pair = next((p, even - p) for p in primes if (even - p) in pset)",
                "    print(f'  Goldbach {even} = {pair[0]} + {pair[1]}')"
            ).joinToString("\n"),
            quickCommand = "python -c \"p=[n for n in range(2,120) if all(n%d for d in range(2,int(n**0.5)+1))]; print(len(p),'primes, last 8:',p[-8:])\""
        ),
        ScriptItem(
            id = "py-fib-stats",
            title = "Python Fibonacci, Golden Ratio & Statistics",
            category = "python",
            language = "python",
            summary = "Computes Fibonacci sequences, tracks convergence to phi, and prints mean, median, variance, and std deviation.",
            variables = listOf(
                ScriptVar("TERMS", "Fibonacci terms", "24")
            ),
            template = listOf(
                "# Pure Terminal Fibonacci & Statistics Suite",
                "import math, statistics",
                "phi = (1 + math.sqrt(5)) / 2",
                "fib = [1, 1]",
                "for _ in range({{TERMS}} - 2):",
                "    fib.append(fib[-1] + fib[-2])",
                "for i in range(max(2, len(fib) - 6), len(fib)):",
                "    ratio = fib[i] / fib[i - 1]",
                "    print(f'F({i+1:2d})={fib[i]:8d}  ratio={ratio:.10f}  diff={abs(ratio-phi):.2e}')",
                "sample = [x % 97 for x in fib]",
                "print(f'mod97 mean={statistics.mean(sample):.2f} median={statistics.median(sample)} stdev={statistics.pstdev(sample):.2f}')"
            ).joinToString("\n"),
            quickCommand = "python -c \"f=[1,1]; [f.append(f[-1]+f[-2]) for _ in range(12)]; print(f)\""
        ),
        ScriptItem(
            id = "py-collatz-lab",
            title = "Python Collatz Stopping-Time Lab",
            category = "python",
            language = "python",
            summary = "Tests Collatz trajectories across integer ranges in memory and reports longest stopping-time chains and peaks.",
            variables = listOf(
                ScriptVar("MAX_N", "Range upper bound", "250")
            ),
            template = listOf(
                "# Pure Terminal Collatz Conjecture Lab",
                "def collatz_stats(x):",
                "    steps, peak = 0, x",
                "    while x != 1:",
                "        x = x // 2 if x % 2 == 0 else 3 * x + 1",
                "        peak = max(peak, x)",
                "        steps += 1",
                "    return steps, peak",
                "best = (0, 0, 0)",
                "for n in range(1, {{MAX_N}} + 1):",
                "    s, pk = collatz_stats(n)",
                "    if s > best[0]:",
                "        best = (s, n, pk)",
                "    if n % 50 == 0:",
                "        print(f'  scanned 1..{n} | leader n={best[1]} steps={best[0]} peak={best[2]}')",
                "print(f'Done! Longest in 1..{{MAX_N}}: n={best[1]} ({best[0]} steps, peak={best[2]})')"
            ).joinToString("\n"),
            quickCommand = "python -c \"c=lambda n:0 if n==1 else 1+c(n//2 if n%2==0 else 3*n+1); print('best:', max((c(i),i) for i in range(1,120)))\""
        ),
        ScriptItem(
            id = "cmd-fibonacci-loop",
            title = "CMD Fibonacci & Running Checksum",
            category = "cmd",
            language = "cmd",
            summary = "Pure cmd.exe integer Fibonacci generator with running sum and checksum — zero external tools, zero PII.",
            variables = listOf(
                ScriptVar("STEPS", "Sequence terms", "18")
            ),
            template = listOf(
                "@echo off",
                "setlocal enabledelayedexpansion",
                "set A=0",
                "set B=1",
                "set SUM=0",
                "for /L %%I in (1,1,{{STEPS}}) do (",
                "  set /a C=!A!+!B!",
                "  set /a SUM=!SUM!+!B!",
                "  echo term=%%I  fib=!B!  running_sum=!SUM!",
                "  set A=!B!",
                "  set B=!C!",
                ")",
                "echo Done. Final checksum=!SUM!"
            ).joinToString("\n"),
            quickCommand = "cmd /v:on /c \"set a=0&set b=1&for /l %i in (1,1,10) do @set /a c=!a!+!b!>nul & echo !b! & set a=!b! & set b=!c!\""
        ),
        ScriptItem(
            id = "cmd-prime-checker",
            title = "CMD Pure Prime & Factor Scanner",
            category = "cmd",
            language = "cmd",
            summary = "Pure batch trial-division prime checker finding primes and smallest divisors purely in cmd.exe arithmetic.",
            variables = listOf(
                ScriptVar("LIMIT", "Max integer", "45")
            ),
            template = listOf(
                "@echo off",
                "setlocal enabledelayedexpansion",
                "set PCOUNT=0",
                "for /L %%N in (2,1,{{LIMIT}}) do (",
                "  set ISPRIME=1",
                "  set DIV=0",
                "  for /L %%D in (2,1,15) do (",
                "    set /a DD=%%D*%%D",
                "    if !DD! LEQ %%N if !ISPRIME! EQU 1 (",
                "      set /a R=%%N %% %%D",
                "      if !R! EQU 0 (set ISPRIME=0 & set DIV=%%D)",
                "    )",
                "  )",
                "  if !ISPRIME! EQU 1 (set /a PCOUNT+=1 & echo [PRIME] %%N) else (echo [COMP ] %%N  min_factor=!DIV!)",
                ")",
                "echo Total primes found: !PCOUNT!"
            ).joinToString("\n"),
            quickCommand = "cmd /v:on /c \"for /l %n in (2,1,20) do @set /a r=%n%%3>nul & call echo %n mod3=%r%\""
        ),
        ScriptItem(
            id = "cmd-triangle-checksum",
            title = "CMD Triangular, Square & Cube Table",
            category = "cmd",
            language = "cmd",
            summary = "Builds a formatted math table of n, n^2, n^3, and triangular numbers strictly inside cmd.exe.",
            variables = listOf(
                ScriptVar("ROWS", "Table rows", "15")
            ),
            template = listOf(
                "@echo off",
                "setlocal enabledelayedexpansion",
                "set TOT=0",
                "echo   N   ^|   SQ   ^|   CUBE  ^|  TRIANGULAR",
                "echo ------+--------+---------+------------",
                "for /L %%N in (1,1,{{ROWS}}) do (",
                "  set /a SQ=%%N*%%N",
                "  set /a CB=%%N*%%N*%%N",
                "  set /a TR=%%N*(%%N+1)/2",
                "  set /a TOT=!TOT!+!TR!",
                "  echo   %%N   ^|   !SQ!   ^|   !CB!   ^|   !TR!",
                ")",
                "echo Matrix checksum=!TOT!"
            ).joinToString("\n"),
            quickCommand = "cmd /v:on /c \"for /l %n in (1,1,8) do @set /a s=%n*%n>nul & set /a t=%n*(%n+1)/2>nul & echo n=%n sq=!s! tri=!t!\""
        ),
        ScriptItem(
            id = "ps-mandelbrot-ascii",
            title = "PowerShell Mandelbrot ASCII Fractal",
            category = "powershell",
            language = "powershell",
            summary = "Renders a crisp classic Mandelbrot set directly inside PowerShell using pure complex-number math and ASCII shading.",
            variables = listOf(
                ScriptVar("MAX_ITER", "Iteration depth", "28")
            ),
            template = listOf(
                "# Pure In-Memory Mandelbrot ASCII Fractal",
                "${PS_VAR}chars = ' .:-=+*#%@'",
                "for (${PS_VAR}y = -12; ${PS_VAR}y -le 12; ${PS_VAR}y++) {",
                "  ${PS_VAR}line = ''",
                "  for (${PS_VAR}x = -34; ${PS_VAR}x -le 14; ${PS_VAR}x++) {",
                "    ${PS_VAR}cr = ${PS_VAR}x / 20.0; ${PS_VAR}ci = ${PS_VAR}y / 10.0",
                "    ${PS_VAR}zr = 0.0; ${PS_VAR}zi = 0.0; ${PS_VAR}i = 0",
                "    while ((${PS_VAR}zr*${PS_VAR}zr + ${PS_VAR}zi*${PS_VAR}zi -le 4.0) -and (${PS_VAR}i -lt {{MAX_ITER}})) {",
                "      ${PS_VAR}nt = ${PS_VAR}zr*${PS_VAR}zr - ${PS_VAR}zi*${PS_VAR}zi + ${PS_VAR}cr",
                "      ${PS_VAR}zi = 2.0*${PS_VAR}zr*${PS_VAR}zi + ${PS_VAR}ci",
                "      ${PS_VAR}zr = ${PS_VAR}nt; ${PS_VAR}i++",
                "    }",
                "    ${PS_VAR}idx = [Math]::Min(${PS_VAR}chars.Length - 1, [int]((${PS_VAR}i / {{MAX_ITER}}) * (${PS_VAR}chars.Length - 1)))",
                "    ${PS_VAR}line += ${PS_VAR}chars[${PS_VAR}idx]",
                "  }",
                "  Write-Host ${PS_VAR}line -ForegroundColor Cyan",
                "}"
            ).joinToString("\n"),
            quickCommand = "1..5 | ForEach-Object { (' ' * (6-${PS_VAR}_)) + ('*' * (${PS_VAR}_*2-1)) }"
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
