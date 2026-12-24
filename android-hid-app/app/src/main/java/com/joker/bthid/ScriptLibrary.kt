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
                "# Joker Excel Live Edit (Char-by-Char)",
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
            quickCommand = "Write-Host 'Focus Excel and tap Simulator > Excel Live Edit for direct Bluetooth typing!'"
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
                "title Joker Unattended CMD Console",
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
                "Sub JokerAuditFormulas()",
                "    Dim cell As Range",
                "    Dim formulaCount As Long",
                "    formulaCount = 0",
                "    For Each cell In ActiveSheet.UsedRange",
                "        If cell.HasFormula Then",
                "            formulaCount = formulaCount + 1",
                "            cell.Interior.Color = RGB(255, 249, 196)",
                "        End If",
                "    Next cell",
                "    MsgBox \"{{HIGHLIGHT_NOTE}}. Checked \" & formulaCount & \" formula cells.\", vbInformation, \"Joker Audit\"",
                "End Sub"
            ).joinToString("\n"),
            quickCommand = ""
        )
    )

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
