package com.joker.bthid

/**
 * Runtime safety guardrails enforcing pure, anonymous, non-destructive terminal work:
 *  - Blocks commands that read/display personal data, usernames, hostnames, IPs, Wi-Fi SSIDs, or user folders.
 *  - Blocks commands that open files, launch GUI apps, or write files to disk.
 *  - Blocks commands that change system/personal settings or install/upgrade software.
 *  - Blocks interactive pagers and heavy recursive/COM commands that can hang a PC.
 */
object ScriptGuardrails {

    data class CheckResult(
        val allowed: Boolean,
        val reason: String = ""
    )

    private data class Rule(val regex: Regex, val reason: String)

    private val blockedRules: List<Rule> = listOf(
        // Personal data & identity exposure
        Rule(Regex("""\bwhoami\b""", RegexOption.IGNORE_CASE), "Blocked: exposes user account name (whoami)."),
        Rule(Regex("""\bhostname\b""", RegexOption.IGNORE_CASE), "Blocked: exposes computer hostname."),
        Rule(Regex("""%(?:USERNAME|COMPUTERNAME|USERPROFILE|USERDOMAIN|HOMEPATH|APPDATA|LOCALAPPDATA)%""", RegexOption.IGNORE_CASE), "Blocked: exposes personal environment variable."),
        Rule(Regex("""\${'$'}env:(?:USERNAME|COMPUTERNAME|USERPROFILE|USERDOMAIN|APPDATA|LOCALAPPDATA)\b""", RegexOption.IGNORE_CASE), "Blocked: exposes personal environment variable."),
        Rule(Regex("""\${'$'}HOME\b""", RegexOption.IGNORE_CASE), "Blocked: accesses user home directory."),
        Rule(Regex("""\\(?:Documents|Downloads|Desktop|Pictures|Music|Videos)\b""", RegexOption.IGNORE_CASE), "Blocked: accesses personal user folders."),
        Rule(Regex("""\b(?:ipconfig\s+/all|ipconfig\s+/displaydns|netsh\s+wlan|arp\s+-a|route\s+print|netstat\b|get-netipaddress|get-netadapter|get-nettcpconnection|get-dnsclientcache)\b""", RegexOption.IGNORE_CASE), "Blocked: exposes network/IP/MAC/Wi-Fi details."),
        Rule(Regex("""\b(?:net\s+user|net\s+view|net\s+localgroup|get-winevent|win32_startupcommand|win32_bios|get-hotfix|systeminfo|schtasks|driverquery|vol\s+[a-z]:)\b""", RegexOption.IGNORE_CASE), "Blocked: exposes personal system inventory or serial details."),
        Rule(Regex("""\b(?:get-childitem|gci|dir\s|tree\s|get-filehash)\b""", RegexOption.IGNORE_CASE), "Blocked: browses or hashes files/folders on disk."),

        // File opening, GUI launching, disk writes
        Rule(Regex("""\b(?:explorer(?:\.exe)?|notepad(?:\.exe)?|start-process|invoke-item|excel\.application|new-object\s+-comobject|workbooks\.add|msgbox)\b""", RegexOption.IGNORE_CASE), "Blocked: opens files, GUI apps, or COM objects (can leak processes and hang PC)."),
        Rule(Regex("""\b(?:set-content|add-content|out-file|export-csv|tee-object|remove-item|del\s|erase\s|rmdir|rd\s|move-item|copy-item|rename-item)\b""", RegexOption.IGNORE_CASE), "Blocked: reads, writes, or modifies files on disk."),

        // System / personal settings changes
        Rule(Regex("""\b(?:winget\s+upgrade|winget\s+install|ipconfig\s+/flushdns|powercfg|setthreadexecutionstate|setsuspendstate|shutdown\b|reg\s+(?:add|delete|import)|set-executionpolicy|dism\b|sfc\b|sc\s+(?:config|stop|start|delete))\b""", RegexOption.IGNORE_CASE), "Blocked: changes system settings, power state, or installed apps."),

        // Commands known to stall/hang terminals or wait forever for input
        Rule(Regex("""\|\s*more\b""", RegexOption.IGNORE_CASE), "Blocked: interactive pager (| more) can stall terminal input."),
        Rule(Regex("""\bget-computerinfo\b|\bwmic\b""", RegexOption.IGNORE_CASE), "Blocked: slow WMI query can stall or hang PC during long runs."),
        Rule(Regex("""-recurse\b""", RegexOption.IGNORE_CASE), "Blocked: recursive scan can stall terminal or exhaust memory."),

        // Unsafe Python system, file, or network modules (pure math/stdlib allowed)
        Rule(Regex("""\b(?:os\.system|subprocess|shutil|socket|urllib|requests|http\.client|pip\s+install)\b""", RegexOption.IGNORE_CASE), "Blocked: Python script accesses OS, network, or package installer."),
        Rule(Regex("""\bopen\s*\(""", RegexOption.IGNORE_CASE), "Blocked: script opens files on disk.")
    )

    fun validate(text: String): CheckResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return CheckResult(true)
        // Skip pure Excel formulas / mouse patterns
        if (trimmed.startsWith("=") || trimmed.startsWith("PATTERN:")) return CheckResult(true)

        for (rule in blockedRules) {
            if (rule.regex.containsMatchIn(trimmed)) {
                return CheckResult(false, rule.reason)
            }
        }
        return CheckResult(true)
    }

    fun sanitizeScriptLines(rawCode: String): Pair<List<String>, Int> {
        val kept = ArrayList<String>()
        var blockedCount = 0
        for (line in rawCode.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("REM ", ignoreCase = true)) continue
            if (validate(t).allowed) {
                kept.add(line.trimEnd())
            } else {
                blockedCount++
            }
        }
        return kept to blockedCount
    }
}
