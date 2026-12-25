package com.joker.bthid

/**
 * 1,000+ clean, pure, anonymous, non-hanging actions across:
 *   - Excel (250 pure formulas — no file access, no personal data)
 *   - CMD (250 pure anonymous cmd.exe terminal commands — zero PII, zero disk/settings changes)
 *   - PowerShell (250 pure in-memory PowerShell commands — zero PII, zero file opens, zero hangs)
 *   - Mouse (150 smooth Bezier, scroll, sweep, drift & click patterns)
 *   - Tests (100 safe synthetic keyboard, Caps-Lock, repeat-guard, & shell QA checks)
 */
object CatalogLibrary {

    data class CatalogItem(
        val id: String,
        val category: String, // "excel", "cmd", "powershell", "mouse", "tests"
        val title: String,
        val payload: String,
        val note: String,
        val isMousePattern: Boolean = false,
        val pressEnter: Boolean = true
    )

    val ALL_ITEMS: List<CatalogItem> by lazy {
        val out = ArrayList<CatalogItem>(1000)
        out.addAll(buildExcelItems())
        out.addAll(buildCmdItems())
        out.addAll(buildPowerShellItems())
        out.addAll(buildMouseItems())
        out.addAll(buildTestItems())
        out
    }

    fun countByCategory(category: String): Int =
        if (category == "all") ALL_ITEMS.size else ALL_ITEMS.count { it.category == category }

    fun filter(category: String, query: String, limit: Int = 80): List<CatalogItem> {
        val q = query.trim().lowercase()
        val results = ArrayList<CatalogItem>(limit)
        for (item in ALL_ITEMS) {
            if (category != "all" && item.category != category) continue
            if (q.isNotEmpty() &&
                !item.title.lowercase().contains(q) &&
                !item.payload.lowercase().contains(q) &&
                !item.note.lowercase().contains(q)
            ) {
                continue
            }
            results.add(item)
            if (results.size >= limit) break
        }
        return results
    }

    /** Wraps a PowerShell command so it executes cleanly even from Windows CMD (cmd.exe). */
    fun wrapPowerShellForCmd(cmd: String): String {
        val escaped = cmd.replace("\"", "\\\"")
        return "powershell -NoProfile -Command \"$escaped\""
    }

    // ==================== 1. EXCEL (250 pure formulas — no personal data) ====================
    private fun buildExcelItems(): List<CatalogItem> {
        val list = ArrayList<CatalogItem>(250)
        val curated = listOf(
            Triple("Sum Range", "=SUM(B2:B20)", "Adds numeric values in B2:B20"),
            Triple("Average Range", "=AVERAGE(B2:B20)", "Arithmetic mean of B2:B20"),
            Triple("Median Value", "=MEDIAN(B2:B20)", "Middle value ignoring outliers"),
            Triple("Minimum Value", "=MIN(B2:B20)", "Lowest number in range"),
            Triple("Maximum Value", "=MAX(B2:B20)", "Highest number in range"),
            Triple("Count Numeric", "=COUNT(B2:B20)", "Counts numeric cells only"),
            Triple("Count Non-Empty", "=COUNTA(A2:A20)", "Counts populated cells"),
            Triple("Count Blanks", "=COUNTBLANK(B2:B20)", "Finds missing entries"),
            Triple("Variance Sample", "=VAR.S(B2:B20)", "Sample variance of values"),
            Triple("Std Dev Sample", "=STDEV.S(B2:B20)", "Standard deviation of sample"),
            Triple("90th Percentile", "=PERCENTILE.INC(B2:B20,0.9)", "90th percentile cutoff"),
            Triple("Safe Division", "=IFERROR(B2/C2,0)", "Divides without #DIV/0! error"),
            Triple("XLOOKUP Exact", "=XLOOKUP(A2,E:E,F:F,\"Not Found\")", "Modern exact lookup"),
            Triple("INDEX MATCH", "=INDEX(F2:F50,MATCH(A2,E2:E50,0))", "Classic two-way lookup"),
            Triple("Unique Values", "=UNIQUE(A2:A50)", "Extracts distinct list"),
            Triple("Sort Ascending", "=SORT(A2:C50,2,1)", "Sorts by 2nd column asc"),
            Triple("Sort Descending", "=SORT(A2:C50,2,-1)", "Sorts by 2nd column desc"),
            Triple("Filter Positive", "=FILTER(A2:C50,B2:B50>0,\"None\")", "Filters rows above zero"),
            Triple("Trim & Proper", "=PROPER(TRIM(A2))", "Fixes extra spaces and case"),
            Triple("Clean Non-Print", "=CLEAN(TRIM(A2))", "Strips hidden line breaks"),
            Triple("Uppercase Code", "=UPPER(TRIM(A2))", "Normalizes ID codes"),
            Triple("Lowercase Tag", "=LOWER(TRIM(A2))", "Normalizes text tags"),
            Triple("Join With Comma", "=TEXTJOIN(\", \",TRUE,A2:A10)", "Joins non-empty text cells"),
            Triple("Current Date", "=TODAY()", "Dynamic current date"),
            Triple("Current Timestamp", "=NOW()", "Dynamic date and time"),
            Triple("End of Month", "=EOMONTH(A2,0)", "Last day of the month"),
            Triple("Workdays Between", "=NETWORKDAYS(A2,B2)", "Business days excluding weekends"),
            Triple("Years Elapsed", "=INT(YEARFRAC(A2,TODAY()))", "Calculates whole years"),
            Triple("Loan Payment", "=PMT(0.06/12,60,-25000)", "Monthly loan payment"),
            Triple("Net Present Value", "=NPV(0.08,B2:B6)+B1", "Discounted cash flow NPV"),
            Triple("Internal Rate Return", "=IRR(B2:B7)", "Project return rate"),
            Triple("Compound Growth", "=(E2/B2)^(1/4)-1", "4-period CAGR formula"),
            Triple("Percent Change", "=IFERROR((C2-B2)/B2,0)", "Period-over-period growth"),
            Triple("Running Total", "=SUM(\$B\$2:B2)", "Cumulative sum down column"),
            Triple("Rank Descending", "=RANK.EQ(B2,\$B\$2:\$B\$20,0)", "Highest value ranked #1"),
            Triple("Duplicate Flag", "=IF(COUNTIF(\$A\$2:\$A\$50,A2)>1,\"DUP\",\"OK\")", "Flags duplicate keys"),
            Triple("Format Check", "=IF(AND(ISNUMBER(FIND(\"-\",A2)),LEN(A2)>4),\"Valid\",\"Check\")", "Basic code format test"),
            Triple("Extract Suffix", "=MID(A2,FIND(\"-\",A2)+1,100)", "Gets segment after dash"),
            Triple("Quarter Label", "=\"Q\"&ROUNDUP(MONTH(A2)/3,0)&\" \"&YEAR(A2)", "Converts date to Q1-Q4"),
            Triple("Weekday Name", "=TEXT(A2,\"dddd\")", "Shows Monday-Sunday"),
            Triple("Round To Two", "=ROUND(B2,2)", "Standard currency rounding"),
            Triple("Round Up 5", "=CEILING.MATH(B2,5)", "Rounds up to nearest 5"),
            Triple("Status Bucket", "=IFS(B2>=1000,\"High\",B2>=500,\"Mid\",TRUE,\"Low\")", "Multi-tier label"),
            Triple("Sum If Positive", "=SUMIF(B2:B50,\">0\")", "Adds positive numbers only"),
            Triple("Count High", "=COUNTIF(B2:B50,\">1000\")", "Counts rows over 1000"),
            Triple("Average Active", "=AVERAGEIF(C2:C50,\"Active\",B2:B50)", "Conditional mean"),
            Triple("Random Test Value", "=RANDBETWEEN(1000,9999)", "Generates sample integer"),
            Triple("Len Char Count", "=LEN(TRIM(A2))", "Counts clean characters"),
            Triple("First Word", "=LEFT(TRIM(A2),FIND(\" \",TRIM(A2)&\" \")-1)", "Gets first token"),
            Triple("ISO Week Number", "=ISOWEEKNUM(A2)", "Returns ISO week 1-53")
        )
        curated.forEachIndexed { idx, (t, f, n) ->
            list.add(CatalogItem("xl-c-${idx + 1}", "excel", t, f, n, false, true))
        }

        val funcs = listOf(
            "SUM" to "Total sum",
            "AVERAGE" to "Column mean",
            "MEDIAN" to "Middle value",
            "MIN" to "Minimum value",
            "MAX" to "Maximum value",
            "COUNT" to "Numeric count",
            "COUNTA" to "Non-empty count",
            "STDEV.S" to "Sample std dev",
            "VAR.S" to "Sample variance",
            "GEOMEAN" to "Geometric mean"
        )
        val cols = listOf("B", "C", "D", "E")
        val ranges = listOf(2 to 12, 2 to 24, 2 to 36, 2 to 50, 2 to 100)
        var counter = 1
        outer@ for ((fn, desc) in funcs) {
            for (col in cols) {
                for ((r1, r2) in ranges) {
                    if (list.size >= 250) break@outer
                    val range = "$col$r1:$col$r2"
                    list.add(
                        CatalogItem(
                            id = "xl-g-$counter",
                            category = "excel",
                            title = "$fn ($col$r1:$col$r2)",
                            payload = "=$fn($range)",
                            note = "$desc across rows $r1-$r2 in column $col"
                        )
                    )
                    counter++
                }
            }
        }
        return list
    }

    // ==================== 2. CMD (250 pure, anonymous, non-hanging terminal commands) ====================
    private fun buildCmdItems(): List<CatalogItem> {
        val list = ArrayList<CatalogItem>(250)
        val curated = listOf(
            Triple("Windows Version", "ver", "Prints OS build string only (no PII)"),
            Triple("Current Date", "date /t", "Prints current date"),
            Triple("Current Time", "time /t", "Prints current time"),
            Triple("Date & Time Banner", "echo [%DATE% %TIME%] session ok", "Anonymous console heartbeat"),
            Triple("Loopback Ping 1x", "ping -n 1 127.0.0.1 >nul && echo LOOPBACK_OK", "Zero-PII local stack pulse"),
            Triple("Arithmetic Sample", "set /a r=128*42 && call echo Result=%r%", "Pure CMD math check"),
            Triple("Color Matrix Green", "color 0A", "Sets console text green"),
            Triple("Color Cyan", "color 0B", "Sets console text cyan"),
            Triple("Color Amber", "color 0E", "Sets console text yellow"),
            Triple("Color Default", "color 07", "Restores gray text"),
            Triple("Clear Screen", "cls", "Clears Command Prompt window"),
            Triple("Synthetic Build OK", "echo [BUILD] 0 errors, 0 warnings - %TIME%", "Simulated build line"),
            Triple("Synthetic Test Pass", "echo [TESTS] 48/48 passed in 1.2s", "Simulated test summary"),
            Triple("Synthetic Cache Hit", "echo [CACHE] hit ratio 96.4%%", "Simulated metric readout"),
            Triple("Counter 1..5", "for /L %i in (1,1,5) do @echo step %i/5 OK", "Pure CMD counting loop"),
            Triple("Squares 1..6", "for /L %i in (1,1,6) do @set /a s=%i*%i >nul & call echo %i^2 done", "Synthetic math series"),
            Triple("Progress Bar", "echo [##########----------] 50%% complete", "Terminal progress readout"),
            Triple("Divider Line", "echo ----------------------------------------", "Clean console divider"),
            Triple("Queue Heartbeat", "echo [WORKER] queue healthy - idle", "Simulated worker status"),
            Triple("Latency Stub", "echo [PING] avg 0.4ms | jitter 0.1ms", "Synthetic latency line")
        )
        curated.forEachIndexed { idx, (t, cmd, n) ->
            list.add(CatalogItem("cmd-c-${idx + 1}", "cmd", t, cmd, n, false, true))
        }

        val stages = listOf("init", "compile", "bundle", "verify", "checksum", "stage", "metrics", "health", "flush", "sync")
        val colors = listOf("0A", "0B", "0E", "0F", "07")
        val labels = listOf("worker-a", "worker-b", "pipeline-1", "pipeline-2", "node-01", "node-02")
        var counter = 1
        for (st in stages) {
            for (lb in labels) {
                for (c in colors) {
                    if (list.size >= 250) break
                    val pct = ((counter * 17) % 100).coerceAtLeast(5)
                    val ms = 12 + (counter * 7) % 90
                    val cmd = when (counter % 4) {
                        0 -> "echo [$st] $lb ok (${ms}ms) @ %TIME%"
                        1 -> "for /L %i in (1,1,3) do @echo [$st] $lb chunk %i/3 complete"
                        2 -> "set /a v=${counter * 3}+${ms} && echo [$st] $lb score=${pct}%%"
                        else -> "color $c && echo [$st] $lb status=PASS (${ms}ms)"
                    }
                    list.add(
                        CatalogItem(
                            id = "cmd-g-$counter",
                            category = "cmd",
                            title = "Terminal $st ($lb · $c)",
                            payload = cmd,
                            note = "Pure anonymous CMD terminal output (no PII, no disk writes)"
                        )
                    )
                    counter++
                }
            }
        }
        return list
    }

    // ==================== 3. POWERSHELL (250 pure, anonymous, in-memory commands) ====================
    private fun buildPowerShellItems(): List<CatalogItem> {
        val list = ArrayList<CatalogItem>(250)
        val curated = listOf(
            Triple("ISO Timestamp", "Get-Date -Format 'yyyy-MM-dd HH:mm:ss'", "Clean timestamp only"),
            Triple("Time Zone Name", "(Get-TimeZone).Id", "Prints timezone identifier"),
            Triple("PS Runtime Version", "\$PSVersionTable.PSVersion.ToString()", "PowerShell version only"),
            Triple("Synthetic Stats", "1..20 | Get-Random -Count 8 | Measure-Object -Average -Min -Max", "In-memory statistics"),
            Triple("Sorted Random Sample", "(1..99 | Get-Random -Count 10 | Sort-Object) -join ', '", "In-memory sort"),
            Triple("Math Sine Check", "1..5 | ForEach-Object { [Math]::Round([Math]::Sin(\$_), 4) }", "Pure floating-point math"),
            Triple("Prime Filter", "2..50 | Where-Object { \$n=\$_; -not (2..[Math]::Sqrt(\$n) | Where-Object { \$n % \$_ -eq 0 }) }", "Compact prime list"),
            Triple("JSON Round-Trip", "[PSCustomObject]@{step=1;ok=\$true;ms=14} | ConvertTo-Json -Compress", "In-memory JSON serialize"),
            Triple("Random Hex Token", "-join ((1..16) | ForEach-Object { '{0:X}' -f (Get-Random -Max 16) })", "Random hex string (no disk)"),
            Triple("Synthetic Table", "1..4 | ForEach-Object { [PSCustomObject]@{Node=\"n\$_\";Load=(Get-Random -Min 10 -Max 85)} } | Format-Table -AutoSize", "Formatted dummy table"),
            Triple("SHA256 Demo Text", "[BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes('sample-' + (Get-Random)))).Replace('-','').Substring(0,16)", "In-memory hash only"),
            Triple("Stopwatch Micro", "\$sw=[Diagnostics.Stopwatch]::StartNew(); 1..500 | Out-Null; \$sw.Stop(); \"\$(\$sw.ElapsedMilliseconds)ms\"", "Safe micro-timer"),
            Triple("Fibonacci 10", "\$a=0;\$b=1; 1..10 | ForEach-Object { \$a; \$t=\$a+\$b; \$a=\$b; \$b=\$t }", "Classic sequence"),
            Triple("Fibonacci Sum", "\$a=0;\$b=1;\$s=0; 1..12 | ForEach-Object { \$s+=\$a; \$t=\$a+\$b; \$a=\$b; \$b=\$t }; \"sum=\$s\"", "Pure math loop"),
            Triple("Progress Line", "Write-Host '[PASS] synthetic check ok' -ForegroundColor Green", "Clean colored status"),
            Triple("Guid Sample", "[guid]::NewGuid().ToString().Substring(0,13)", "Random UUID prefix"),
            Triple("Date Math +7d", "(Get-Date).AddDays(7).ToString('yyyy-MM-dd')", "Calendar arithmetic"),
            Triple("ASCII Bar", "'#' * (Get-Random -Min 6 -Max 24)", "Simple visual pulse"),
            Triple("Text Upper/Lower", "'terminal-check-ok'.ToUpper()", "String transform"),
            Triple("Clear Screen", "Clear-Host", "Clears PowerShell buffer")
        )
        curated.forEachIndexed { idx, (t, cmd, n) ->
            list.add(CatalogItem("ps-c-${idx + 1}", "powershell", "[PS] $t", cmd, n, false, true))
        }

        val counts = listOf(5, 8, 12, 16, 20, 25, 30, 40)
        val ops = listOf("Average", "Sum", "Maximum", "Minimum")
        val tags = listOf("metrics", "alpha", "beta", "batch", "stream", "queue", "sample", "bench")
        var counter = 1
        for (tag in tags) {
            for (cnt in counts) {
                for (op in ops) {
                    if (list.size >= 250) break
                    val cmd = when (counter % 5) {
                        0 -> "1..$cnt | ForEach-Object { Get-Random -Min 10 -Max 999 } | Measure-Object -$op | Select-Object Count,$op"
                        1 -> "Write-Host \"[$tag] batch=$cnt op=$op -> \$((1..$cnt | Get-Random -Count 5 | Measure-Object -$op).$op)\" -ForegroundColor Cyan"
                        2 -> "[PSCustomObject]@{tag='$tag';items=$cnt;ok=\$true;ms=(Get-Random -Min 4 -Max 68)} | ConvertTo-Json -Compress"
                        3 -> "(\$vals = 1..$cnt | ForEach-Object { [Math]::Round([Math]::Sqrt(\$_ * 3), 2) }) | Select-Object -Last 5"
                        else -> "-join ((1..$cnt) | ForEach-Object { [char](Get-Random -Min 97 -Max 123) })"
                    }
                    list.add(
                        CatalogItem(
                            id = "ps-g-$counter",
                            category = "powershell",
                            title = "[PS] $tag #$cnt ($op)",
                            payload = cmd,
                            note = "Pure in-memory PowerShell command (zero PII, zero disk I/O)"
                        )
                    )
                    counter++
                }
            }
        }
        return list
    }

    // ==================== 4. MOUSE MOVEMENTS (150 real patterns) ====================
    private fun buildMouseItems(): List<CatalogItem> {
        val list = ArrayList<CatalogItem>(150)
        val basePatterns = listOf(
            Triple("Figure-8 Smooth Glide", "PATTERN:FIGURE8", "Curved human figure-eight across active window"),
            Triple("Diamond Corner Sweep", "PATTERN:DIAMOND", "Visits four quadrants with ease-in/out"),
            Triple("Reading Sweep + Scroll", "PATTERN:READING_SWEEP", "Glides across text line, scrolls down, re-reads"),
            Triple("Scroll Burst Down", "PATTERN:SCROLL_BURST_DOWN", "3-5 scroll ticks down + reading pause + re-read"),
            Triple("Scroll Burst Up", "PATTERN:SCROLL_BURST_UP", "Smooth scroll back up 4 ticks"),
            Triple("Micro Hand Drift", "PATTERN:MICRO_DRIFT", "Subtle 20-30px natural hand nudge"),
            Triple("Gentle Left Click", "PATTERN:LEFT_CLICK", "Single left mouse click"),
            Triple("Double Click", "PATTERN:DOUBLE_CLICK", "Human-timed double click"),
            Triple("Context Right Click", "PATTERN:RIGHT_CLICK", "Opens right-click menu"),
            Triple("Dead-Zone Rest (15s)", "PATTERN:REST_15S", "Cursor stays completely still while reading")
        )
        val speeds = listOf("Slow", "Normal", "Brisk")
        val contexts = listOf("Terminal", "Console", "Logs", "Editor", "Overview")
        var idx = 1
        for ((name, code, note) in basePatterns) {
            for (sp in speeds) {
                for (ctx in contexts) {
                    if (list.size >= 150) break
                    list.add(
                        CatalogItem(
                            id = "ms-${idx++}",
                            category = "mouse",
                            title = "$name ($sp · $ctx)",
                            payload = code,
                            note = note,
                            isMousePattern = true,
                            pressEnter = false
                        )
                    )
                }
            }
        }
        return list
    }

    // ==================== 5. DIAGNOSTIC & QA TESTS (100 safe anonymous tests) ====================
    private fun buildTestItems(): List<CatalogItem> {
        val list = ArrayList<CatalogItem>(100)
        val curated = listOf(
            Triple("Caps Lock Case Check", "AaBbCcDdEeFfGgHh", "Should show alternating Upper/lower cleanly"),
            Triple("Anti-Repeat Key Test", "11223344556677889900", "Verifies Bluetooth key-up never sticks"),
            Triple("Shift Symbols Check", "!@#\$%^&*()_+-={}[]|;:',.<>/?", "Verifies shifted HID mapping on US keyboard"),
            Triple("CMD Shell Probe", "echo CMD_OK && ver", "Pure anonymous CMD check"),
            Triple("PowerShell Shell Probe", "Write-Output 'PS_OK'; \$PSVersionTable.PSVersion.ToString()", "Pure PowerShell probe"),
            Triple("Excel Formula Check", "=2+2*5", "Should evaluate to 12 in an Excel cell"),
            Triple("Mixed Case Cmdlet Test", "Get-Date -Format 'HH:mm:ss'", "Checks mixed-case typing in PowerShell"),
            Triple("Quick Alpha Pangram", "The quick brown fox jumps over the lazy dog.", "Tests every letter A-Z cleanly"),
            Triple("Double-Letter Test", "Mississippi committee bookkeeping balloon", "Stresses repeated-character key release"),
            Triple("Path Backslash Test", "C:\\Temp\\Demo\\Sample", "Checks backslash key mapping without user folders")
        )
        curated.forEachIndexed { i, (t, p, n) ->
            list.add(CatalogItem("tst-c-${i + 1}", "tests", t, p, n, false, false))
        }

        val testPhrases = listOf(
            "Alpha Check" to "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
            "Lower Check" to "abcdefghijklmnopqrstuvwxyz",
            "Digits Check" to "0123456789 9876543210",
            "Bracket Check" to "() [] {} <>",
            "Quote Check" to "'single' \"double\" `backtick`",
            "Excel Ref Check" to "=\$A\$1+B2*C\$3",
            "CMD Echo Check" to "echo TEST_OK %TIME%",
            "PS Output Check" to "Write-Host 'OK' -ForegroundColor Green",
            "Operator Check" to "+ - * / = != <= >= && ||"
        )
        var counter = 1
        for (round in 1..10) {
            for ((t, p) in testPhrases) {
                if (list.size >= 100) break
                list.add(
                    CatalogItem(
                        id = "tst-r-$counter",
                        category = "tests",
                        title = "$t (#$round)",
                        payload = p,
                        note = "Safe synthetic typing check",
                        isMousePattern = false,
                        pressEnter = false
                    )
                )
                counter++
            }
        }
        return list
    }
}
