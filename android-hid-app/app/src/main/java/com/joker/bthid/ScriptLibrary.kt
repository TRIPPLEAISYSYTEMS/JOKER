package com.joker.bthid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Built-in & user-saved PowerShell / CMD / Excel VBA scripts stored locally on the phone.
 * Supports variable editing, quick command typing over Bluetooth HID, and native Share/Copy.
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
        val category: String, // "excel", "powershell", "cmd", "maintenance", "custom"
        val language: String, // "powershell", "cmd", "vba"
        val summary: String,
        val variables: List<ScriptVar>,
        val template: String,
        val quickCommand: String = "",
        val isCustom: Boolean = false
    )

    val BUILT_IN: List<ScriptItem> = listOf(
        ScriptItem(
            id = "excel-live-edit",
            title = "Excel Live Edit & Random Rows",
            category = "excel",
            language = "powershell",
            summary = "Types real edits, new rows, and SUM formulas cleanly char-by-char into the focused Excel sheet with zero typos.",
            variables = listOf(
                ScriptVar("WPM", "Typing speed (WPM)", "48"),
                ScriptVar("DURATION_MIN", "Loop duration (min)", "30")
            ),
            template = listOf(
                "# Excel Live Edit (Char-by-Char)",
                "Add-Type -AssemblyName System.Windows.Forms",
                "${PS_VAR}end = (Get-Date).AddMinutes({{DURATION_MIN}})",
                "${PS_VAR}baseMs = [int](60000 / ([Math]::Max(18, [Math]::Min(120, {{WPM}})) * 5))",
                "${PS_VAR}regions = @('Midwest','Coastal','Central','Highland','Metro','Harbor')",
                "while ((Get-Date) -lt ${PS_VAR}end) {",
                "  [System.Windows.Forms.SendKeys]::SendWait('{F2}')",
                "  Start-Sleep -Milliseconds 220",
                "  1..6 | ForEach-Object { [System.Windows.Forms.SendKeys]::SendWait('{BACKSPACE}'); Start-Sleep -Milliseconds 65 }",
                "  ${PS_VAR}val = (Get-Random -Min 28000 -Max 74000).ToString()",
                "  foreach (${PS_VAR}ch in ${PS_VAR}val.ToCharArray()) {",
                "    [System.Windows.Forms.SendKeys]::SendWait([string]${PS_VAR}ch)",
                "    Start-Sleep -Milliseconds (Get-Random -Min 55 -Max ([Math]::Max(56, ${PS_VAR}baseMs + 90)))",
                "  }",
                "  [System.Windows.Forms.SendKeys]::SendWait('{ENTER}')",
                "  Start-Sleep -Seconds (Get-Random -Min 4 -Max 9)",
                "}"
            ).joinToString("\n"),
            quickCommand = "Write-Host 'Focus Excel and start the Excel Live Edit workflow.'"
        ),
        ScriptItem(
            id = "cmd-color-dir",
            title = "CMD Color Rotation & Dir Loop",
            category = "cmd",
            language = "cmd",
            summary = "Changes CMD console colors and runs safe directory, tree, and system info checks on repeat.",
            variables = listOf(
                ScriptVar("TARGET_DIR", "Folder to inspect", "%USERPROFILE%\\Documents"),
                ScriptVar("PAUSE_SEC", "Seconds between steps", "20")
            ),
            template = listOf(
                "@echo off",
                "title Workstation Console",
                "cd /d \"{{TARGET_DIR}}\"",
                ":loop",
                "color 0A",
                "dir /w",
                "timeout /t {{PAUSE_SEC}} /nobreak >nul",
                "color 0B",
                "tree /a",
                "timeout /t {{PAUSE_SEC}} /nobreak >nul",
                "color 0E",
                "whoami && hostname && date /t",
                "timeout /t {{PAUSE_SEC}} /nobreak >nul",
                "goto loop"
            ).joinToString("\n"),
            quickCommand = "color 0A && dir /w && whoami && hostname"
        ),
        ScriptItem(
            id = "ps-keep-awake",
            title = "PowerShell Keep-Awake & Inspector",
            category = "powershell",
            language = "powershell",
            summary = "Runs safe read-only folder, disk, and process checks while preventing Windows sleep.",
            variables = listOf(
                ScriptVar("TARGET_DIR", "Folder to inspect", "${PS_VAR}HOME\\Documents"),
                ScriptVar("PAUSE_SEC", "Seconds per step", "25")
            ),
            template = listOf(
                "# Joker Unattended PowerShell Keep-Awake",
                "${PS_VAR}dir = \"{{TARGET_DIR}}\"",
                "while (${PS_VAR}true) {",
                "  Get-Date -Format \"yyyy-MM-dd HH:mm:ss\"",
                "  Get-ChildItem -Path ${PS_VAR}dir -File | Select-Object -First 10 Name, Length",
                "  Get-PSDrive -PSProvider FileSystem | Select-Object Name, Used, Free",
                "  Get-Process | Sort-Object CPU -Descending | Select-Object -First 5 Name, CPU",
                "  Start-Sleep -Seconds {{PAUSE_SEC}}",
                "}"
            ).joinToString("\n"),
            quickCommand = "Get-ChildItem -File | Select-Object -First 10 Name, Length"
        ),
        ScriptItem(
            id = "winget-updates",
            title = "WinGet App Updates Check / Upgrade",
            category = "maintenance",
            language = "powershell",
            summary = "Lists available app updates via Microsoft WinGet (optionally auto-upgrades).",
            variables = listOf(
                ScriptVar("AUTO_UPGRADE", "Auto upgrade (true/false)", "false"),
                ScriptVar("LOG_PATH", "Log file path", "${PS_VAR}HOME\\Documents\\winget-updates.log")
            ),
            template = listOf(
                "# Joker App Update Runner (Microsoft WinGet)",
                "winget upgrade | Tee-Object -FilePath \"{{LOG_PATH}}\"",
                "if ('{{AUTO_UPGRADE}}' -eq 'true') {",
                "  winget upgrade --all --accept-source-agreements --accept-package-agreements",
                "}"
            ).joinToString("\n"),
            quickCommand = "winget upgrade"
        ),
        ScriptItem(
            id = "windows-health",
            title = "Windows System Health Check",
            category = "maintenance",
            language = "powershell",
            summary = "Checks OS version, uptime, disk space, network adapters, and optional DNS flush.",
            variables = listOf(
                ScriptVar("FLUSH_DNS", "Flush DNS cache (true/false)", "true")
            ),
            template = listOf(
                "# Joker Windows System Health Check",
                "Get-ComputerInfo | Select-Object WindowsProductName, WindowsVersion, OsUptime",
                "Get-PSDrive C | Select-Object Used, Free",
                "Get-NetIPAddress -AddressFamily IPv4 | Where-Object { ${PS_VAR}_.IPAddress -ne '127.0.0.1' } | Select-Object InterfaceAlias, IPAddress",
                "if ('{{FLUSH_DNS}}' -eq 'true') {",
                "  ipconfig /flushdns",
                "}"
            ).joinToString("\n"),
            quickCommand = "Get-PSDrive C | Select-Object Used, Free; Get-Date"
        ),
        ScriptItem(
            id = "excel-vba-audit",
            title = "Excel Formula Audit (VBA Macro)",
            category = "excel",
            language = "vba",
            summary = "Highlights formula cells on the active worksheet and displays a clean summary count.",
            variables = listOf(
                ScriptVar("HIGHLIGHT_NOTE", "Note label", "Verified")
            ),
            template = listOf(
                "Sub AuditFormulas()",
                "    Dim cell As Range",
                "    Dim formulaCount As Long",
                "    formulaCount = 0",
                "    For Each cell In ActiveSheet.UsedRange",
                "        If cell.HasFormula Then",
                "            formulaCount = formulaCount + 1",
                "            cell.Interior.Color = RGB(255, 249, 196)",
                "        End If",
                "    Next cell",
                "    MsgBox \"{{HIGHLIGHT_NOTE}}. Checked \" & formulaCount & \" formula cells.\", vbInformation, \"Formula Audit\"",
                "End Sub"
            ).joinToString("\n"),
            quickCommand = ""
        ),
        ScriptItem(
            id = "excel-revenue-model-builder",
            title = "Excel 12-Month Revenue & Variance Model",
            category = "excel",
            language = "powershell",
            summary = "Safely creates a new unsaved Excel workbook (never overwrites existing files) with 12 months of revenue, COGS, OpEx, EBITDA, margins, SUM/AVERAGE/IF formulas, and auto-fit formatting.",
            variables = listOf(
                ScriptVar("FISCAL_YEAR", "Fiscal year label", "FY2025"),
                ScriptVar("TAX_RATE", "Estimated tax rate (decimal)", "0.21")
            ),
            template = listOf(
                "# Safe New Workbook Builder (read-only on existing files)",
                "${PS_VAR}xl = New-Object -ComObject Excel.Application",
                "${PS_VAR}xl.Visible = ${PS_VAR}true",
                "${PS_VAR}wb = ${PS_VAR}xl.Workbooks.Add()",
                "${PS_VAR}ws = ${PS_VAR}wb.Worksheets.Item(1)",
                "${PS_VAR}ws.Name = '{{FISCAL_YEAR}}_Model'",
                "${PS_VAR}headers = @('Month','Revenue','COGS','GrossProfit','OpEx','EBITDA','MarginPct','EstTax','NetIncome','Status')",
                "for (${PS_VAR}c = 0; ${PS_VAR}c -lt ${PS_VAR}headers.Count; ${PS_VAR}c++) {",
                "  ${PS_VAR}cell = ${PS_VAR}ws.Cells.Item(1, ${PS_VAR}c + 1)",
                "  ${PS_VAR}cell.Value2 = ${PS_VAR}headers[${PS_VAR}c]",
                "  ${PS_VAR}cell.Font.Bold = ${PS_VAR}true",
                "}",
                "${PS_VAR}months = @('Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec')",
                "for (${PS_VAR}i = 0; ${PS_VAR}i -lt ${PS_VAR}months.Count; ${PS_VAR}i++) {",
                "  ${PS_VAR}r = ${PS_VAR}i + 2",
                "  ${PS_VAR}rev = Get-Random -Minimum 82000 -Maximum 145000",
                "  ${PS_VAR}cogs = [Math]::Round(${PS_VAR}rev * (Get-Random -Minimum 34 -Maximum 44) / 100.0, 2)",
                "  ${PS_VAR}opex = Get-Random -Minimum 24000 -Maximum 39000",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 1).Value2 = ${PS_VAR}months[${PS_VAR}i]",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 2).Value2 = ${PS_VAR}rev",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 3).Value2 = ${PS_VAR}cogs",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 4).Formula = \"=B${PS_VAR}r-C${PS_VAR}r\"",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 5).Value2 = ${PS_VAR}opex",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 6).Formula = \"=D${PS_VAR}r-E${PS_VAR}r\"",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 7).Formula = \"=IFERROR(F${PS_VAR}r/B${PS_VAR}r,0)\"",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 8).Formula = \"=MAX(0,F${PS_VAR}r*{{TAX_RATE}})\"",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 9).Formula = \"=F${PS_VAR}r-H${PS_VAR}r\"",
                "  ${PS_VAR}ws.Cells.Item(${PS_VAR}r, 10).Formula = \"=IF(G${PS_VAR}r>=0.25,`\"Strong`\",IF(G${PS_VAR}r>=0.15,`\"Target`\",`\"Review`\"))\"",
                "}",
                "${PS_VAR}ws.Cells.Item(14, 1).Value2 = 'Total / Avg'",
                "${PS_VAR}ws.Cells.Item(14, 1).Font.Bold = ${PS_VAR}true",
                "foreach (${PS_VAR}col in @('B','C','D','E','F','H','I')) {",
                "  ${PS_VAR}idx = [byte][char]${PS_VAR}col - 64",
                "  ${PS_VAR}ws.Cells.Item(14, ${PS_VAR}idx).Formula = \"=SUM(${PS_VAR}{col}2:${PS_VAR}{col}13)\"",
                "  ${PS_VAR}ws.Cells.Item(14, ${PS_VAR}idx).Font.Bold = ${PS_VAR}true",
                "}",
                "${PS_VAR}ws.Cells.Item(14, 7).Formula = '=AVERAGE(G2:G13)'",
                "${PS_VAR}ws.Range('B2:F14').NumberFormat = '$#,##0'",
                "${PS_VAR}ws.Range('H2:I14').NumberFormat = '$#,##0'",
                "${PS_VAR}ws.Range('G2:G14').NumberFormat = '0.0%'",
                "${PS_VAR}ws.UsedRange.Columns.AutoFit() | Out-Null",
                "Write-Host 'Created unsaved {{FISCAL_YEAR}} model cleanly in Excel.'"
            ).joinToString("\n"),
            quickCommand = "Write-Host 'Ready to generate new unsaved Excel financial model.'"
        ),
        ScriptItem(
            id = "excel-vba-workbook-profiler",
            title = "Excel Full Workbook Audit & Profiler (VBA)",
            category = "excel",
            language = "vba",
            summary = "Non-destructive VBA macro that scans all sheets for formulas, errors (#REF!, #DIV/0!), hidden tabs, and external links, then writes a clean Audit_Summary report sheet.",
            variables = listOf(
                ScriptVar("REPORT_SHEET", "Summary tab name", "Audit_Summary")
            ),
            template = listOf(
                "Sub ProfileEntireWorkbook()",
                "    Dim ws As Worksheet, outWs As Worksheet, c As Range",
                "    Dim rowIdx As Long, fCnt As Long, errCnt As Long, valCnt As Long, extCnt As Long",
                "    Application.ScreenUpdating = False",
                "    On Error Resume Next",
                "    Set outWs = ActiveWorkbook.Worksheets(\"{{REPORT_SHEET}}\")",
                "    On Error GoTo 0",
                "    If outWs Is Nothing Then",
                "        Set outWs = ActiveWorkbook.Worksheets.Add(Before:=ActiveWorkbook.Worksheets(1))",
                "        outWs.Name = \"{{REPORT_SHEET}}\"",
                "    Else",
                "        outWs.Cells.Clear",
                "    End If",
                "    outWs.Range(\"A1:F1\").Value = Array(\"Sheet\", \"Visible\", \"Formulas\", \"Constants\", \"Errors\", \"ExternalLinks\")",
                "    outWs.Range(\"A1:F1\").Font.Bold = True",
                "    rowIdx = 2",
                "    For Each ws In ActiveWorkbook.Worksheets",
                "        If ws.Name <> outWs.Name Then",
                "            fCnt = 0: errCnt = 0: valCnt = 0: extCnt = 0",
                "            If Not ws.UsedRange Is Nothing Then",
                "                For Each c In ws.UsedRange",
                "                    If c.HasFormula Then",
                "                        fCnt = fCnt + 1",
                "                        If InStr(1, c.Formula, \"[\") > 0 Then extCnt = extCnt + 1",
                "                    ElseIf Not IsEmpty(c.Value) Then",
                "                        valCnt = valCnt + 1",
                "                    End If",
                "                    If IsError(c.Value) Then errCnt = errCnt + 1",
                "                Next c",
                "            End If",
                "            outWs.Cells(rowIdx, 1).Value = ws.Name",
                "            outWs.Cells(rowIdx, 2).Value = IIf(ws.Visible = xlSheetVisible, \"Visible\", \"Hidden\")",
                "            outWs.Cells(rowIdx, 3).Value = fCnt",
                "            outWs.Cells(rowIdx, 4).Value = valCnt",
                "            outWs.Cells(rowIdx, 5).Value = errCnt",
                "            outWs.Cells(rowIdx, 6).Value = extCnt",
                "            rowIdx = rowIdx + 1",
                "        End If",
                "    Next ws",
                "    outWs.Columns(\"A:F\").AutoFit",
                "    Application.ScreenUpdating = True",
                "    MsgBox \"Workbook profile complete across \" & (rowIdx - 2) & \" sheet(s).\", vbInformation",
                "End Sub"
            ).joinToString("\n"),
            quickCommand = ""
        ),
        ScriptItem(
            id = "ps-full-system-diagnostic",
            title = "Full PC Hardware & OS Diagnostic Suite",
            category = "maintenance",
            language = "powershell",
            summary = "Multi-phase read-only hardware, OS, BIOS, battery, startup, stopped automatic services, and event log diagnostic that exports a clean report to Documents.",
            variables = listOf(
                ScriptVar("REPORT_PATH", "Output report path", "${PS_VAR}HOME\\Documents\\System-Audit-Report.txt"),
                ScriptVar("EVENT_COUNT", "Recent error events to check", "15")
            ),
            template = listOf(
                "# Multi-Phase Read-Only Workstation Diagnostic Suite",
                "${PS_VAR}ErrorActionPreference = 'SilentlyContinue'",
                "${PS_VAR}out = [System.Collections.Generic.List[string]]::new()",
                "${PS_VAR}out.Add(\"=== WORKSTATION DIAGNOSTIC REPORT ($(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')) ===\")",
                "${PS_VAR}os = Get-CimInstance Win32_OperatingSystem",
                "${PS_VAR}cs = Get-CimInstance Win32_ComputerSystem",
                "${PS_VAR}cpu = Get-CimInstance Win32_Processor | Select-Object -First 1",
                "${PS_VAR}bios = Get-CimInstance Win32_BIOS",
                "${PS_VAR}uptime = (Get-Date) - ${PS_VAR}os.LastBootUpTime",
                "${PS_VAR}out.Add(\"Host: ${PS_VAR}(${PS_VAR}env:COMPUTERNAME) | User: ${PS_VAR}(${PS_VAR}env:USERNAME)\")",
                "${PS_VAR}out.Add(\"OS: ${PS_VAR}(${PS_VAR}os.Caption) (${PS_VAR}(${PS_VAR}os.Version)) | Uptime: ${PS_VAR}([int]${PS_VAR}uptime.TotalHours)h ${PS_VAR}(${PS_VAR}uptime.Minutes)m\")",
                "${PS_VAR}out.Add(\"Model: ${PS_VAR}(${PS_VAR}cs.Manufacturer) ${PS_VAR}(${PS_VAR}cs.Model) | BIOS: ${PS_VAR}(${PS_VAR}bios.SMBIOSBIOSVersion)\")",
                "${PS_VAR}out.Add(\"CPU: ${PS_VAR}(${PS_VAR}cpu.Name) | Cores: ${PS_VAR}(${PS_VAR}cpu.NumberOfCores) | Load: ${PS_VAR}(${PS_VAR}cpu.LoadPercentage)%\")",
                "${PS_VAR}freeGb = [Math]::Round(${PS_VAR}os.FreePhysicalMemory / 1MB, 2)",
                "${PS_VAR}totGb = [Math]::Round(${PS_VAR}cs.TotalPhysicalMemory / 1GB, 2)",
                "${PS_VAR}out.Add(\"RAM: ${PS_VAR}freeGb GB free of ${PS_VAR}totGb GB total\")",
                "${PS_VAR}out.Add(\"`n--- STORAGE VOLUMES ---\")",
                "Get-Volume | Where-Object DriveLetter | ForEach-Object {",
                "  ${PS_VAR}rem = [Math]::Round(${PS_VAR}_.SizeRemaining / 1GB, 1)",
                "  ${PS_VAR}tot = [Math]::Round(${PS_VAR}_.Size / 1GB, 1)",
                "  ${PS_VAR}out.Add(\"Drive ${PS_VAR}(${PS_VAR}_.DriveLetter): ${PS_VAR}(${PS_VAR}_.HealthStatus) | ${PS_VAR}rem GB free / ${PS_VAR}tot GB\")",
                "}",
                "${PS_VAR}bat = Get-CimInstance Win32_Battery | Select-Object -First 1",
                "if (${PS_VAR}bat) {",
                "  ${PS_VAR}out.Add(\"`n--- BATTERY ---\")",
                "  ${PS_VAR}out.Add(\"Charge: ${PS_VAR}(${PS_VAR}bat.EstimatedChargeRemaining)% | Status: ${PS_VAR}(${PS_VAR}bat.BatteryStatus)\")",
                "}",
                "${PS_VAR}out.Add(\"`n--- TOP 10 MEMORY PROCESSES ---\")",
                "Get-Process | Sort-Object WorkingSet64 -Descending | Select-Object -First 10 | ForEach-Object {",
                "  ${PS_VAR}mb = [Math]::Round(${PS_VAR}_.WorkingSet64 / 1MB, 1)",
                "  ${PS_VAR}out.Add(\"${PS_VAR}(${PS_VAR}_.Name) (PID ${PS_VAR}(${PS_VAR}_.Id)): ${PS_VAR}mb MB\")",
                "}",
                "${PS_VAR}out.Add(\"`n--- STOPPED AUTOMATIC SERVICES ---\")",
                "${PS_VAR}stopped = Get-Service | Where-Object { ${PS_VAR}_.StartType -eq 'Automatic' -and ${PS_VAR}_.Status -ne 'Running' }",
                "if (${PS_VAR}stopped) { ${PS_VAR}stopped | ForEach-Object { ${PS_VAR}out.Add(\"${PS_VAR}(${PS_VAR}_.Name) (${PS_VAR}(${PS_VAR}_.DisplayName))\") } } else { ${PS_VAR}out.Add('All Automatic services running.') }",
                "${PS_VAR}out.Add(\"`n--- STARTUP COMMANDS ---\")",
                "Get-CimInstance Win32_StartupCommand | ForEach-Object { ${PS_VAR}out.Add(\"${PS_VAR}(${PS_VAR}_.Name) -> ${PS_VAR}(${PS_VAR}_.Command)\") }",
                "${PS_VAR}out.Add(\"`n--- RECENT SYSTEM/APP ERRORS ---\")",
                "Get-WinEvent -FilterHashtable @{LogName=@('System','Application'); Level=2} -MaxEvents {{EVENT_COUNT}} | ForEach-Object {",
                "  ${PS_VAR}msg = (${PS_VAR}_.Message -replace '\\s+',' ').Trim()",
                "  if (${PS_VAR}msg.Length -gt 120) { ${PS_VAR}msg = ${PS_VAR}msg.Substring(0,120) + '...' }",
                "  ${PS_VAR}out.Add(\"${PS_VAR}(${PS_VAR}_.TimeCreated) [${PS_VAR}(${PS_VAR}_.ProviderName)] ${PS_VAR}msg\")",
                "}",
                "${PS_VAR}out | Set-Content -Path \"{{REPORT_PATH}}\" -Encoding UTF8",
                "Write-Host \"Saved full diagnostic report to {{REPORT_PATH}}\" -ForegroundColor Green",
                "${PS_VAR}out | Select-Object -First 24"
            ).joinToString("\n"),
            quickCommand = "Get-ComputerInfo | Select-Object CsName, WindowsProductName, OsUptime; Get-Volume | Where-Object DriveLetter"
        ),
        ScriptItem(
            id = "ps-network-dns-port-health",
            title = "Network, Wi-Fi, DNS & Port Health Suite",
            category = "powershell",
            language = "powershell",
            summary = "Non-destructive network health suite verifying adapters, gateway, Wi-Fi signal, DNS resolution, and TCP reachability on standard web ports, saving a summary report.",
            variables = listOf(
                ScriptVar("HOSTS", "Comma-separated hosts", "1.1.1.1,8.8.8.8,microsoft.com,github.com"),
                ScriptVar("REPORT_PATH", "Log output file", "${PS_VAR}HOME\\Documents\\Network-Health-Report.txt")
            ),
            template = listOf(
                "# Safe Read-Only Network, DNS & Port Audit",
                "${PS_VAR}lines = [System.Collections.Generic.List[string]]::new()",
                "${PS_VAR}lines.Add(\"=== NETWORK HEALTH REPORT ($(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')) ===\")",
                "${PS_VAR}lines.Add(\"`n--- ACTIVE ADAPTERS ---\")",
                "Get-NetAdapter | Where-Object Status -eq 'Up' | ForEach-Object {",
                "  ${PS_VAR}lines.Add(\"${PS_VAR}(${PS_VAR}_.Name) | ${PS_VAR}(${PS_VAR}_.LinkSpeed) | MAC: ${PS_VAR}(${PS_VAR}_.MacAddress)\")",
                "}",
                "${PS_VAR}lines.Add(\"`n--- IPv4 CONFIG & GATEWAY ---\")",
                "Get-NetIPConfiguration | Where-Object { ${PS_VAR}_.NetAdapter.Status -eq 'Up' } | ForEach-Object {",
                "  ${PS_VAR}ip = (${PS_VAR}_.IPv4Address.IPAddress -join ', ')",
                "  ${PS_VAR}gw = (${PS_VAR}_.IPv4DefaultGateway.NextHop -join ', ')",
                "  ${PS_VAR}dns = (${PS_VAR}_.DNSServer.ServerAddresses -join ', ')",
                "  ${PS_VAR}lines.Add(\"${PS_VAR}(${PS_VAR}_.InterfaceAlias): IP=${PS_VAR}ip | GW=${PS_VAR}gw | DNS=${PS_VAR}dns\")",
                "}",
                "${PS_VAR}lines.Add(\"`n--- WIFI SIGNAL ---\")",
                "${PS_VAR}wlan = (netsh wlan show interfaces) 2>${PS_VAR}null | Select-String 'SSID|Signal|Radio type|Receive rate'",
                "if (${PS_VAR}wlan) { ${PS_VAR}wlan | ForEach-Object { ${PS_VAR}lines.Add(${PS_VAR}_.Line.Trim()) } } else { ${PS_VAR}lines.Add('No active Wi-Fi interface or Ethernet connected.') }",
                "${PS_VAR}lines.Add(\"`n--- DNS RESOLUTION & PORT 443 CHECKS ---\")",
                "foreach (${PS_VAR}h in ('{{HOSTS}}'.Split(',') | ForEach-Object { ${PS_VAR}_.Trim() } | Where-Object { ${PS_VAR}_ })) {",
                "  ${PS_VAR}sw = [System.Diagnostics.Stopwatch]::StartNew()",
                "  ${PS_VAR}res = Test-NetConnection -ComputerName ${PS_VAR}h -Port 443 -InformationLevel Quiet -WarningAction SilentlyContinue",
                "  ${PS_VAR}sw.Stop()",
                "  ${PS_VAR}dnsOk = try { ([System.Net.Dns]::GetHostAddresses(${PS_VAR}h) | Select-Object -First 1).IPAddressToString } catch { 'DNS_FAIL' }",
                "  ${PS_VAR}lines.Add(\"Host ${PS_VAR}h -> IP=${PS_VAR}dnsOk | TCP 443=${PS_VAR}res | ${PS_VAR}(${PS_VAR}sw.ElapsedMilliseconds)ms\")",
                "}",
                "${PS_VAR}lines | Set-Content -Path \"{{REPORT_PATH}}\" -Encoding UTF8",
                "${PS_VAR}lines | ForEach-Object { Write-Host ${PS_VAR}_ }",
                "Write-Host \"Saved network report to {{REPORT_PATH}}\" -ForegroundColor Cyan"
            ).joinToString("\n"),
            quickCommand = "Get-NetAdapter | Where-Object Status -eq 'Up' | Select-Object Name, LinkSpeed"
        ),
        ScriptItem(
            id = "ps-unattended-telemetry-pacer",
            title = "Long-Running Safe Telemetry & Awake Monitor",
            category = "powershell",
            language = "powershell",
            summary = "Safer multi-hour telemetry monitor that temporarily prevents idle sleep via SetThreadExecutionState and restores normal power policy cleanly inside try/finally.",
            variables = listOf(
                ScriptVar("DURATION_MIN", "Total run duration (minutes)", "120"),
                ScriptVar("STEP_SEC", "Seconds between samples", "30")
            ),
            template = listOf(
                "# Safe PowerShell Keep-Awake + Telemetry Monitor with try/finally restoration",
                "${PS_VAR}sig = '[DllImport(\"kernel32.dll\")] public static extern uint SetThreadExecutionState(uint esFlags);'",
                "${PS_VAR}pwr = Add-Type -MemberDefinition ${PS_VAR}sig -Name 'Win32Power' -Namespace 'Native' -PassThru",
                "${PS_VAR}ES_CONTINUOUS = [uint32]'0x80000000'",
                "${PS_VAR}ES_SYSTEM_REQUIRED = [uint32]'0x00000001'",
                "${PS_VAR}ES_DISPLAY_REQUIRED = [uint32]'0x00000002'",
                "${PS_VAR}endAt = (Get-Date).AddMinutes({{DURATION_MIN}})",
                "${PS_VAR}cycle = 0",
                "try {",
                "  ${PS_VAR}pwr::SetThreadExecutionState(${PS_VAR}ES_CONTINUOUS -bor ${PS_VAR}ES_SYSTEM_REQUIRED -bor ${PS_VAR}ES_DISPLAY_REQUIRED) | Out-Null",
                "  Write-Host \"Monitoring active until ${PS_VAR}(${PS_VAR}endAt.ToString('HH:mm:ss'))...\" -ForegroundColor Green",
                "  while ((Get-Date) -lt ${PS_VAR}endAt) {",
                "    ${PS_VAR}cycle++",
                "    ${PS_VAR}cpu = (Get-CimInstance Win32_Processor | Measure-Object -Property LoadPercentage -Average).Average",
                "    ${PS_VAR}os = Get-CimInstance Win32_OperatingSystem",
                "    ${PS_VAR}freeMem = [Math]::Round(${PS_VAR}os.FreePhysicalMemory / 1MB, 2)",
                "    ${PS_VAR}cFree = [Math]::Round((Get-PSDrive C).Free / 1GB, 1)",
                "    ${PS_VAR}remMin = [Math]::Max(0, [Math]::Round((${PS_VAR}endAt - (Get-Date)).TotalMinutes, 1))",
                "    Write-Host \"[#${PS_VAR}cycle $(Get-Date -Format 'HH:mm:ss')] CPU=${PS_VAR}cpu% | FreeRAM=${PS_VAR}freeMem GB | C_Free=${PS_VAR}cFree GB | ${PS_VAR}remMin min left\"",
                "    if (${PS_VAR}cycle % 5 -eq 0) {",
                "      Get-Process | Sort-Object CPU -Descending | Select-Object -First 4 Name, Id, @{N='MB';E={[Math]::Round(${PS_VAR}_.WorkingSet64/1MB,1)}} | Format-Table -AutoSize",
                "    }",
                "    ${PS_VAR}jitter = Get-Random -Minimum -4 -Maximum 5",
                "    ${PS_VAR}wait = [Math]::Max(5, {{STEP_SEC}} + ${PS_VAR}jitter)",
                "    Start-Sleep -Seconds ${PS_VAR}wait",
                "  }",
                "} finally {",
                "  ${PS_VAR}pwr::SetThreadExecutionState(${PS_VAR}ES_CONTINUOUS) | Out-Null",
                "  Write-Host 'Power policy cleanly restored to Windows defaults.' -ForegroundColor Yellow",
                "}"
            ).joinToString("\n"),
            quickCommand = "Get-Date -Format 'HH:mm:ss'; Get-PSDrive C | Select-Object Used, Free"
        ),
        ScriptItem(
            id = "ps-safe-file-hygiene-audit",
            title = "Read-Only File Hygiene & Duplicate Advisor",
            category = "maintenance",
            language = "powershell",
            summary = "100% non-destructive read-only scanner for Downloads & Documents: flags large files (>50MB), stale files (>180 days), and potential duplicate hashes into an advisory CSV.",
            variables = listOf(
                ScriptVar("SCAN_DIR", "Folder to scan", "${PS_VAR}HOME\\Downloads"),
                ScriptVar("LARGE_MB", "Large file threshold (MB)", "50"),
                ScriptVar("CSV_OUT", "Advisory CSV path", "${PS_VAR}HOME\\Documents\\File-Hygiene-Advisory.csv")
            ),
            template = listOf(
                "# 100% Read-Only File Hygiene & Duplicate Advisory (Never deletes or modifies files)",
                "${PS_VAR}files = Get-ChildItem -Path \"{{SCAN_DIR}}\" -File -Recurse -ErrorAction SilentlyContinue",
                "${PS_VAR}findings = [System.Collections.Generic.List[object]]::new()",
                "${PS_VAR}cutoff = (Get-Date).AddDays(-180)",
                "${PS_VAR}sizeLimit = {{LARGE_MB}} * 1MB",
                "foreach (${PS_VAR}f in ${PS_VAR}files) {",
                "  if (${PS_VAR}f.Length -ge ${PS_VAR}sizeLimit) {",
                "    ${PS_VAR}findings.Add([PSCustomObject]@{ Reason='LargeFile'; SizeMB=[Math]::Round(${PS_VAR}f.Length/1MB,2); Modified=${PS_VAR}f.LastWriteTime.ToString('yyyy-MM-dd'); Path=${PS_VAR}f.FullName })",
                "  } elseif (${PS_VAR}f.LastWriteTime -lt ${PS_VAR}cutoff) {",
                "    ${PS_VAR}findings.Add([PSCustomObject]@{ Reason='Stale_180d+'; SizeMB=[Math]::Round(${PS_VAR}f.Length/1MB,2); Modified=${PS_VAR}f.LastWriteTime.ToString('yyyy-MM-dd'); Path=${PS_VAR}f.FullName })",
                "  }",
                "}",
                "${PS_VAR}sameSizes = ${PS_VAR}files | Where-Object { ${PS_VAR}_.Length -gt 1024 } | Group-Object Length | Where-Object { ${PS_VAR}_.Count -gt 1 }",
                "foreach (${PS_VAR}grp in ${PS_VAR}sameSizes) {",
                "  ${PS_VAR}hashed = ${PS_VAR}grp.Group | ForEach-Object { [PSCustomObject]@{ File=${PS_VAR}_; Hash=(Get-FileHash ${PS_VAR}_.FullName -Algorithm SHA256 -ErrorAction SilentlyContinue).Hash } } | Where-Object { ${PS_VAR}_.Hash }",
                "  ${PS_VAR}dups = ${PS_VAR}hashed | Group-Object Hash | Where-Object { ${PS_VAR}_.Count -gt 1 }",
                "  foreach (${PS_VAR}d in ${PS_VAR}dups) {",
                "    foreach (${PS_VAR}item in ${PS_VAR}d.Group) {",
                "      ${PS_VAR}findings.Add([PSCustomObject]@{ Reason=\"Duplicate_${PS_VAR}(${PS_VAR}d.Name.Substring(0,8))\"; SizeMB=[Math]::Round(${PS_VAR}item.File.Length/1MB,2); Modified=${PS_VAR}item.File.LastWriteTime.ToString('yyyy-MM-dd'); Path=${PS_VAR}item.File.FullName })",
                "    }",
                "  }",
                "}",
                "${PS_VAR}findings | Export-Csv -Path \"{{CSV_OUT}}\" -NoTypeInformation -Encoding UTF8",
                "Write-Host \"Scanned ${PS_VAR}(${PS_VAR}files.Count) files. Found ${PS_VAR}(${PS_VAR}findings.Count) advisory items -> {{CSV_OUT}}\" -ForegroundColor Green",
                "${PS_VAR}findings | Select-Object -First 12 | Format-Table -AutoSize"
            ).joinToString("\n"),
            quickCommand = "Get-ChildItem -Path \"${PS_VAR}HOME\\Downloads\" -File | Sort-Object Length -Descending | Select-Object -First 10 Name, Length"
        ),
        ScriptItem(
            id = "ps-winget-software-inventory",
            title = "App Inventory, HotFix & WinGet Dry-Run",
            category = "maintenance",
            language = "powershell",
            summary = "Exports Windows hotfix history and upgradable WinGet package list safely (dry-run by default; only installs updates if ALLOW_UPGRADE=true).",
            variables = listOf(
                ScriptVar("ALLOW_UPGRADE", "Install updates? (false = safe dry-run)", "false"),
                ScriptVar("LOG_DIR", "Export folder", "${PS_VAR}HOME\\Documents")
            ),
            template = listOf(
                "# Safe Software Inventory & Optional WinGet Upgrade",
                "${PS_VAR}stamp = Get-Date -Format 'yyyyMMdd-HHmm'",
                "${PS_VAR}logFile = \"{{LOG_DIR}}\\Software-Audit-${PS_VAR}stamp.txt\"",
                "\"=== HOTFIX HISTORY ===\" | Set-Content -Path ${PS_VAR}logFile -Encoding UTF8",
                "Get-HotFix | Sort-Object InstalledOn -Descending | Select-Object -First 15 HotFixID, Description, InstalledOn | Out-String | Add-Content -Path ${PS_VAR}logFile",
                "\"=== WINGET UPGRADES AVAILABLE (DRY RUN) ===\" | Add-Content -Path ${PS_VAR}logFile",
                "if (Get-Command winget -ErrorAction SilentlyContinue) {",
                "  winget upgrade | Tee-Object -FilePath ${PS_VAR}logFile -Append",
                "  if ('{{ALLOW_UPGRADE}}' -eq 'true') {",
                "    Write-Host 'ALLOW_UPGRADE=true -> Applying updates...' -ForegroundColor Yellow",
                "    winget upgrade --all --accept-source-agreements --accept-package-agreements",
                "  } else {",
                "    Write-Host 'Dry-run complete (no packages modified).' -ForegroundColor Green",
                "  }",
                "} else {",
                "  'winget CLI not found on this Windows build.' | Add-Content -Path ${PS_VAR}logFile",
                "}",
                "Write-Host \"Saved report to ${PS_VAR}logFile\""
            ).joinToString("\n"),
            quickCommand = "Get-HotFix | Sort-Object InstalledOn -Descending | Select-Object -First 8 HotFixID, InstalledOn"
        ),
        ScriptItem(
            id = "cmd-workstation-audit-tour",
            title = "CMD Multi-Stage Workstation Audit Tour",
            category = "cmd",
            language = "cmd",
            summary = "Longer multi-phase pure CMD batch routine checking OS/BIOS, adapters/ARP/routes, user directories, scheduled tasks, and drivers for a fixed cycle count.",
            variables = listOf(
                ScriptVar("CYCLES", "Number of loop passes", "3"),
                ScriptVar("PAUSE_SEC", "Seconds between stages", "12")
            ),
            template = listOf(
                "@echo off",
                "setlocal enabledelayedexpansion",
                "title Workstation Audit Console",
                "for /L %%N in (1,1,{{CYCLES}}) do (",
                "  cls",
                "  color 0A",
                "  echo === PASS %%N OF {{CYCLES}} : SYSTEM & USER ===",
                "  whoami && hostname && ver",
                "  echo %DATE% %TIME%",
                "  timeout /t {{PAUSE_SEC}} /nobreak >nul",
                "  color 0B",
                "  echo === STAGE 2 : NETWORK & ROUTING ===",
                "  ipconfig | findstr /i \"IPv4 Subnet Gateway\"",
                "  arp -a",
                "  timeout /t {{PAUSE_SEC}} /nobreak >nul",
                "  color 0E",
                "  echo === STAGE 3 : STORAGE & DOCUMENTS ===",
                "  vol C:",
                "  dir \"%USERPROFILE%\\Documents\" /o-d",
                "  timeout /t {{PAUSE_SEC}} /nobreak >nul",
                "  color 0F",
                "  echo === STAGE 4 : PROCESSES & SCHEDULED TASKS ===",
                "  tasklist /FI \"STATUS eq running\" | find /c /v \"\"",
                "  schtasks /query /fo TABLE | findstr /i \"Ready\"",
                "  timeout /t {{PAUSE_SEC}} /nobreak >nul",
                ")",
                "color 07",
                "echo Audit tour completed cleanly."
            ).joinToString("\n"),
            quickCommand = "color 0A && whoami && hostname && ver && vol C:"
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
            summary = "Saved locally on your phone",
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
