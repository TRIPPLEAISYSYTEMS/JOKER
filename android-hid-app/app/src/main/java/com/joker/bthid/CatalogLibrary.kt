package com.joker.bthid

/**
 * 1,000+ clean, real, researched, read-only & non-destructive actions across:
 *   - Excel (250 formulas, audits, cleaning & formatting expressions)
 *   - CMD (250 pure cmd.exe commands — NO # comments, NO PowerShell cmdlets)
 *   - PowerShell (250 valid PowerShell commands — can also be wrapped for CMD)
 *   - Mouse (150 real curved Bezier, scroll, sweep, drift & click patterns)
 *   - Tests (100 keyboard, Caps-Lock, repeat-guard, shell, & Excel QA checks)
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

    // ==================== 1. EXCEL (250 real formulas & audits) ====================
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
            Triple("Lowercase Email", "=LOWER(TRIM(A2))", "Normalizes email addresses"),
            Triple("Join With Comma", "=TEXTJOIN(\", \",TRUE,A2:A10)", "Joins non-empty text cells"),
            Triple("Current Date", "=TODAY()", "Dynamic current date"),
            Triple("Current Timestamp", "=NOW()", "Dynamic date and time"),
            Triple("End of Month", "=EOMONTH(A2,0)", "Last day of the month"),
            Triple("Workdays Between", "=NETWORKDAYS(A2,B2)", "Business days excluding weekends"),
            Triple("Age In Years", "=INT(YEARFRAC(A2,TODAY()))", "Calculates whole years"),
            Triple("Loan Payment", "=PMT(0.06/12,60,-25000)", "Monthly loan payment"),
            Triple("Net Present Value", "=NPV(0.08,B2:B6)+B1", "Discounted cash flow NPV"),
            Triple("Internal Rate Return", "=IRR(B2:B7)", "Project return rate"),
            Triple("Compound Growth", "=(E2/B2)^(1/4)-1", "4-period CAGR formula"),
            Triple("Percent Change", "=IFERROR((C2-B2)/B2,0)", "Period-over-period growth"),
            Triple("Running Total", "=SUM(\$B\$2:B2)", "Cumulative sum down column"),
            Triple("Rank Descending", "=RANK.EQ(B2,\$B\$2:\$B\$20,0)", "Highest value ranked #1"),
            Triple("Duplicate Flag", "=IF(COUNTIF(\$A\$2:\$A\$50,A2)>1,\"DUP\",\"OK\")", "Flags duplicate keys"),
            Triple("Email Check", "=IF(AND(ISNUMBER(FIND(\"@\",A2)),ISNUMBER(FIND(\".\",A2))),\"Valid\",\"Check\")", "Basic email sanity test"),
            Triple("Extract Domain", "=MID(A2,FIND(\"@\",A2)+1,100)", "Gets domain from email"),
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
            Triple("Split First Name", "=LEFT(TRIM(A2),FIND(\" \",TRIM(A2)&\" \")-1)", "Gets first word"),
            Triple("ISO Week Number", "=ISOWEEKNUM(A2)", "Returns ISO week 1-53")
        )
        curated.forEachIndexed { idx, (t, f, n) ->
            list.add(CatalogItem("xl-c-${idx + 1}", "excel", t, f, n, false, true))
        }

        // 200 structured real Excel formulas across realistic ranges and functions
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

    // ==================== 2. CMD (250 pure valid cmd.exe commands) ====================
    private fun buildCmdItems(): List<CatalogItem> {
        val list = ArrayList<CatalogItem>(250)
        val curated = listOf(
            Triple("Windows Version", "ver", "Prints OS build number"),
            Triple("Host & User", "hostname && whoami", "Shows computer name and user"),
            Triple("System Info Summary", "systeminfo | findstr /B /C:\"OS Name\" /C:\"OS Version\" /C:\"Total Physical Memory\"", "Fast OS and RAM readout"),
            Triple("IP Config Brief", "ipconfig", "Shows active network adapters"),
            Triple("IP Config Full", "ipconfig /all", "Detailed DNS, MAC, and DHCP info"),
            Triple("Listening Ports", "netstat -an | findstr LISTENING", "Lists open local ports"),
            Triple("Established Links", "netstat -an | findstr ESTABLISHED", "Shows active TCP connections"),
            Triple("ARP Table", "arp -a", "Shows local LAN neighbors"),
            Triple("Routing Table", "route print -4", "Shows IPv4 routes"),
            Triple("DNS Cache", "ipconfig /displaydns | more", "Views cached DNS records"),
            Triple("Wi-Fi Signal Info", "netsh wlan show interfaces", "Checks Wi-Fi SSID and signal"),
            Triple("Ping Localhost", "ping -n 3 127.0.0.1", "Verifies local TCP/IP stack"),
            Triple("Ping DNS 8.8.8.8", "ping -n 2 8.8.8.8", "Checks internet reachability"),
            Triple("DNS Lookup Google", "nslookup google.com", "Tests DNS resolution"),
            Triple("Process List", "tasklist /FI \"STATUS eq running\"", "Lists running programs"),
            Triple("Tasklist Sorted Mem", "tasklist | sort /+65 | more", "Shows memory-heavy tasks"),
            Triple("Windows Services", "sc query state= all | findstr SERVICE_NAME", "Lists installed services"),
            Triple("Running Services", "net start", "Shows started Windows services"),
            Triple("Disk Volume Info", "vol C:", "Shows C: drive label and serial"),
            Triple("Current Date & Time", "echo %DATE% %TIME%", "Prints local timestamp"),
            Triple("Environment Vars", "set | sort | more", "Lists session environment vars"),
            Triple("PATH Entries", "echo %PATH%", "Prints executable search path"),
            Triple("User Profile Dir", "dir \"%USERPROFILE%\"", "Lists user home directory"),
            Triple("Documents List", "dir \"%USERPROFILE%\\Documents\" /o-d", "Newest files in Documents"),
            Triple("Downloads List", "dir \"%USERPROFILE%\\Downloads\" /o-d", "Newest files in Downloads"),
            Triple("Desktop List", "dir \"%USERPROFILE%\\Desktop\"", "Lists Desktop shortcuts/files"),
            Triple("Scheduled Tasks", "schtasks /query /fo TABLE | more", "Lists scheduled Windows tasks"),
            Triple("Driver Query Brief", "driverquery /fo table | more", "Lists installed drivers"),
            Triple("Battery Report Info", "powercfg /list", "Shows active power schemes"),
            Triple("Whoami Privileges", "whoami /priv", "Lists current token privileges"),
            Triple("Network Shares", "net view", "Shows visible LAN shares"),
            Triple("Local Users", "net user", "Lists local user accounts"),
            Triple("Local Admins", "net localgroup Administrators", "Lists local administrators"),
            Triple("Check Disk Space", "wmic logicaldisk get caption,freespace,size", "Shows free space per drive"),
            Triple("CPU Summary", "wmic cpu get name,numberofcores,loadpercentage", "CPU model and current load"),
            Triple("RAM Summary", "wmic memorychip get capacity,speed,manufacturer", "Installed RAM sticks"),
            Triple("BIOS Info", "wmic bios get manufacturer,smbiosbiosversion", "BIOS vendor and version"),
            Triple("OS Install Info", "wmic os get caption,version,lastbootuptime", "OS version and last boot"),
            Triple("Color Matrix Green", "color 0A", "Switches CMD text to green"),
            Triple("Color Cyan", "color 0B", "Switches CMD text to cyan"),
            Triple("Color Amber", "color 0E", "Switches CMD text to yellow"),
            Triple("Color Default", "color 07", "Restores default gray text"),
            Triple("Clear Screen", "cls", "Clears Command Prompt window"),
            Triple("Open File Explorer", "explorer .", "Opens current folder in Explorer"),
            Triple("Directory Tree", "tree \"%USERPROFILE%\\Documents\" /a", "ASCII folder tree")
        )
        curated.forEachIndexed { idx, (t, cmd, n) ->
            list.add(CatalogItem("cmd-c-${idx + 1}", "cmd", t, cmd, n, false, true))
        }

        // Fill up to 250 with genuine, valid, non-destructive CMD inspection variations
        val folders = listOf(
            "Documents" to "%USERPROFILE%\\Documents",
            "Downloads" to "%USERPROFILE%\\Downloads",
            "Desktop" to "%USERPROFILE%\\Desktop",
            "Pictures" to "%USERPROFILE%\\Pictures",
            "Music" to "%USERPROFILE%\\Music",
            "Videos" to "%USERPROFILE%\\Videos",
            "Temp" to "%TEMP%",
            "Home" to "%USERPROFILE%"
        )
        val dirActions = listOf(
            "List Wide" to { p: String -> "dir \"$p\" /w" },
            "List Newest" to { p: String -> "dir \"$p\" /o-d" },
            "List Largest" to { p: String -> "dir \"$p\" /o-s" },
            "List Folders" to { p: String -> "dir \"$p\" /ad" },
            "List Files" to { p: String -> "dir \"$p\" /a-d" },
            "List Text Files" to { p: String -> "dir \"$p\\*.txt\"" },
            "List Excel Files" to { p: String -> "dir \"$p\\*.xlsx\"" },
            "List CSV Files" to { p: String -> "dir \"$p\\*.csv\"" },
            "List PDF Files" to { p: String -> "dir \"$p\\*.pdf\"" },
            "List Scripts" to { p: String -> "dir \"$p\\*.ps1\"" },
            "Tree Brief" to { p: String -> "tree \"$p\" /a" },
            "Count Items" to { p: String -> "dir \"$p\" /b | find /c /v \"\"" }
        )
        var counter = 1
        for ((fname, fpath) in folders) {
            for ((aname, builder) in dirActions) {
                if (list.size >= 250) break
                list.add(
                    CatalogItem(
                        id = "cmd-d-$counter",
                        category = "cmd",
                        title = "$fname: $aname",
                        payload = builder(fpath),
                        note = "Pure CMD command (no PowerShell needed)"
                    )
                )
                counter++
            }
        }

        val netTargets = listOf("127.0.0.1", "1.1.1.1", "8.8.8.8", "9.9.9.9", "google.com", "microsoft.com", "github.com", "cloudflare.com")
        val netCmds = listOf(
            "Ping 1x" to { h: String -> "ping -n 1 $h" },
            "Ping 3x" to { h: String -> "ping -n 3 $h" },
            "NSLookup" to { h: String -> "nslookup $h" },
            "Tracert Fast" to { h: String -> "tracert -h 5 -w 500 $h" }
        )
        for (h in netTargets) {
            for ((nname, builder) in netCmds) {
                if (list.size >= 250) break
                list.add(CatalogItem("cmd-n-${counter++}", "cmd", "$nname $h", builder(h), "Network check in CMD"))
            }
        }

        val colors = listOf("0A", "0B", "0C", "0D", "0E", "0F", "1F", "2E", "3F", "4F", "5F", "60", "70", "8F", "9F", "07")
        val simpleChecks = listOf("ver", "date /t", "time /t", "whoami", "hostname", "vol C:")
        for (c in colors) {
            for (sc in simpleChecks) {
                if (list.size >= 250) break
                list.add(CatalogItem("cmd-t-${counter++}", "cmd", "Color $c + $sc", "color $c && $sc", "Themes console and runs safe check"))
            }
        }
        return list
    }

    // ==================== 3. POWERSHELL (250 valid PS commands) ====================
    private fun buildPowerShellItems(): List<CatalogItem> {
        val list = ArrayList<CatalogItem>(250)
        val curated = listOf(
            Triple("OS & Uptime", "Get-ComputerInfo | Select-Object WindowsProductName, WindowsVersion, OsUptime", "Run inside PowerShell"),
            Triple("System Drives", "Get-PSDrive -PSProvider FileSystem | Select-Object Name, Used, Free", "Disk usage summary"),
            Triple("Top 10 CPU Processes", "Get-Process | Sort-Object CPU -Descending | Select-Object -First 10 Name, Id, CPU", "Finds heaviest CPU apps"),
            Triple("Top 10 RAM Processes", "Get-Process | Sort-Object WorkingSet64 -Descending | Select-Object -First 10 Name, Id, WorkingSet64", "Finds heaviest RAM apps"),
            Triple("Running Services", "Get-Service | Where-Object { \$_.Status -eq 'Running' } | Select-Object -First 20 Name, DisplayName", "Active Windows services"),
            Triple("Stopped Auto Services", "Get-Service | Where-Object { \$_.StartType -eq 'Automatic' -and \$_.Status -ne 'Running' }", "Checks services that failed to start"),
            Triple("Active Network Adapters", "Get-NetAdapter | Where-Object Status -eq 'Up' | Select-Object Name, InterfaceDescription, LinkSpeed", "Link speeds and status"),
            Triple("IPv4 Addresses", "Get-NetIPAddress -AddressFamily IPv4 | Select-Object InterfaceAlias, IPAddress", "Current IPv4 config"),
            Triple("DNS Cache Preview", "Get-DnsClientCache | Select-Object -First 20 Entry, Data", "Recently resolved hosts"),
            Triple("Listening TCP Ports", "Get-NetTCPConnection -State Listen | Select-Object -First 20 LocalAddress, LocalPort", "Ports listening locally"),
            Triple("Recent HotFixes", "Get-HotFix | Sort-Object InstalledOn -Descending | Select-Object -First 10 HotFixID, Description, InstalledOn", "Windows updates history"),
            Triple("CPU Details", "Get-CimInstance Win32_Processor | Select-Object Name, NumberOfCores, MaxClockSpeed, LoadPercentage", "Processor hardware readout"),
            Triple("BIOS Info", "Get-CimInstance Win32_BIOS | Select-Object Manufacturer, SMBIOSBIOSVersion, ReleaseDate", "Firmware details"),
            Triple("RAM Modules", "Get-CimInstance Win32_PhysicalMemory | Select-Object Manufacturer, Capacity, Speed", "Memory modules"),
            Triple("Time Zone", "Get-TimeZone", "Prints active system timezone"),
            Triple("Current Date ISO", "Get-Date -Format 'yyyy-MM-dd HH:mm:ss'", "Formatted timestamp"),
            Triple("PowerShell Version", "\$PSVersionTable", "Shows PowerShell runtime info"),
            Triple("Battery Status", "Get-CimInstance Win32_Battery | Select-Object Name, EstimatedChargeRemaining, BatteryStatus", "Laptop battery percentage"),
            Triple("Test Internet 443", "Test-NetConnection -ComputerName 1.1.1.1 -Port 443", "Checks HTTPS connectivity"),
            Triple("Startup Items", "Get-CimInstance Win32_StartupCommand | Select-Object Name, Command, Location", "Apps launching on sign-in"),
            Triple("Event Errors (Last 10)", "Get-WinEvent -FilterHashtable @{LogName='Application'; Level=2} -MaxEvents 10 | Select-Object TimeCreated, ProviderName, Message", "Recent app errors"),
            Triple("System Errors (Last 10)", "Get-WinEvent -FilterHashtable @{LogName='System'; Level=2} -MaxEvents 10 | Select-Object TimeCreated, ProviderName, Message", "Recent system errors"),
            Triple("Scheduled Tasks Ready", "Get-ScheduledTask | Where-Object State -eq 'Ready' | Select-Object -First 15 TaskName, TaskPath", "Ready background tasks"),
            Triple("Volumes & Health", "Get-Volume | Select-Object DriveLetter, FileSystemLabel, HealthStatus, SizeRemaining", "Disk health summary"),
            Triple("Clear Host", "Clear-Host", "Clears PowerShell screen")
        )
        curated.forEachIndexed { idx, (t, cmd, n) ->
            list.add(CatalogItem("ps-c-${idx + 1}", "powershell", "[PS] $t", cmd, n, false, true))
        }

        val psFolders = listOf("Documents", "Downloads", "Desktop", "Pictures", "Videos", "Music")
        val psExts = listOf("*.xlsx", "*.csv", "*.pdf", "*.txt", "*.ps1", "*.json", "*.png", "*.docx")
        val sortModes = listOf(
            "Newest" to "LastWriteTime -Descending",
            "Largest" to "Length -Descending",
            "Name" to "Name"
        )
        var counter = 1
        for (f in psFolders) {
            for (ext in psExts) {
                for ((sn, sc) in sortModes) {
                    if (list.size >= 250) break
                    list.add(
                        CatalogItem(
                            id = "ps-f-$counter",
                            category = "powershell",
                            title = "[PS] $f $ext ($sn)",
                            payload = "Get-ChildItem -Path \"\$HOME\\$f\" -Filter '$ext' -ErrorAction SilentlyContinue | Sort-Object $sc | Select-Object -First 15 Name, Length, LastWriteTime",
                            note = "Read-only PowerShell file query"
                        )
                    )
                    counter++
                }
            }
        }

        val metrics = listOf(5, 10, 15, 20, 25, 30, 40, 50)
        val sorts = listOf("CPU", "WorkingSet64", "Handles", "StartTime", "Id", "ProcessName")
        val servicesStates = listOf("Running", "Stopped")
        for (m in metrics) {
            for (s in sorts) {
                if (list.size >= 250) break
                list.add(
                    CatalogItem(
                        id = "ps-p-${counter++}",
                        category = "powershell",
                        title = "[PS] Top $m Processes by $s",
                        payload = "Get-Process | Sort-Object $s -Descending | Select-Object -First $m Name, Id, CPU, WorkingSet64",
                        note = "Process snapshot in PowerShell"
                    )
                )
            }
        }
        for (st in servicesStates) {
            for (m in metrics) {
                if (list.size >= 250) break
                list.add(
                    CatalogItem(
                        id = "ps-s-${counter++}",
                        category = "powershell",
                        title = "[PS] First $m $st Services",
                        payload = "Get-Service | Where-Object Status -eq '$st' | Select-Object -First $m Name, DisplayName, StartType",
                        note = "Service state filter"
                    )
                )
            }
        }
        val hosts = listOf("1.1.1.1", "8.8.8.8", "google.com", "microsoft.com", "github.com", "cloudflare.com")
        for (h in hosts) {
            for (p in listOf(53, 80, 443)) {
                if (list.size >= 250) break
                list.add(
                    CatalogItem(
                        id = "ps-n-${counter++}",
                        category = "powershell",
                        title = "[PS] Test Port $p on $h",
                        payload = "Test-NetConnection -ComputerName '$h' -Port $p | Select-Object ComputerName, RemotePort, TcpTestSucceeded",
                        note = "Safe TCP reachability check"
                    )
                )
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
        val contexts = listOf("Spreadsheet", "Browser", "Document", "Dashboard", "PDF Review")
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

    // ==================== 5. DIAGNOSTIC & QA TESTS (100 real tests) ====================
    private fun buildTestItems(): List<CatalogItem> {
        val list = ArrayList<CatalogItem>(100)
        val curated = listOf(
            Triple("Caps Lock Case Check", "AaBbCcDdEeFfGgHh", "Should show alternating Upper/lower cleanly — if inverted, Caps Lock is ON"),
            Triple("Anti-Repeat Key Test", "11223344556677889900", "Verifies Bluetooth key-up never sticks or outputs CCCC"),
            Triple("Shift Symbols Check", "!@#\$%^&*()_+-={}[]|;:',.<>/?", "Verifies shifted HID mapping on US keyboard"),
            Triple("CMD Shell Probe", "echo CMD_OK && ver && whoami", "Runs cleanly ONLY in Command Prompt"),
            Triple("PowerShell Shell Probe", "Write-Output 'PS_OK'; \$PSVersionTable.PSVersion", "Runs cleanly in PowerShell"),
            Triple("Excel Formula Check", "=2+2*5", "Should evaluate to 12 in an Excel cell"),
            Triple("Mixed Case Cmdlet Test", "Get-Date -Format 'HH:mm:ss'", "Checks exact mixed-case typing in PowerShell"),
            Triple("Quick Alpha Pangram", "The quick brown fox jumps over the lazy dog.", "Tests every letter A-Z cleanly"),
            Triple("Double-Letter Test", "Mississippi committee bookkeeping balloon", "Stresses repeated-character key release"),
            Triple("Path Backslash Test", "C:\\Users\\Public\\Documents", "Checks backslash key mapping")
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
                        note = "Exact-mode typing verification test (zero typos injected)",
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
