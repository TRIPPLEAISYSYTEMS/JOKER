package com.joker.bthid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object WorkflowStore {

    data class PreferredWorkflow(
        val id: String,
        val name: String,
        val mode: String, // excel, research, review, powershell, keepawake, playlist, idle
        val colorHex: String,
        val intervalMinSec: Int = 6,
        val intervalMaxSec: Int = 18,
        val durationMinutes: Int = 0, // 0 = forever, -1 = random 25-45m
        val typingWpm: Int = 48,
        val simulateTypos: Boolean = false,
        val typoRatioPct: Int = 4,
        val caseJumbleEnabled: Boolean = false,
        val caseJumbleRatioPct: Int = 8,
        val scrollBack: Boolean = true,
        val deadZoneResting: Boolean = true,
        val safeShortcuts: Boolean = false,
        val workHoursEnabled: Boolean = false
    ) {
        fun modeLabel(): String = when (mode) {
            "excel" -> "Excel Live"
            "research" -> "Research"
            "review" -> "Doc Review"
            "powershell" -> "PowerShell"
            "keepawake" -> "Keep-Awake"
            "playlist" -> "Playlist Mix"
            "idle" -> "Quiet Break"
            else -> mode
        }

        fun summary(): String {
            val dur = when (durationMinutes) {
                0 -> "Continuous"
                -1 -> "25-45m rand"
                else -> "${durationMinutes}m"
            }
            return "${modeLabel()} · ${typingWpm} WPM · ${intervalMinSec}-${intervalMaxSec}s · $dur"
        }

        fun toSimulatorConfig(): HumanWorkflows.SimulatorConfig =
            HumanWorkflows.SimulatorConfig(
                mode = mode,
                intervalMinSec = intervalMinSec,
                intervalMaxSec = intervalMaxSec,
                durationMinutes = durationMinutes,
                typingWpm = typingWpm,
                simulateTypos = simulateTypos,
                typoRatioPct = typoRatioPct.coerceIn(0, 30),
                caseJumbleEnabled = caseJumbleEnabled,
                caseJumbleRatioPct = caseJumbleRatioPct.coerceIn(0, 40),
                scrollBack = scrollBack,
                allowDeadZoneResting = deadZoneResting,
                allowSafeShortcuts = safeShortcuts,
                workHoursEnabled = workHoursEnabled
            )
    }

    enum class CompletionAction(val id: String, val label: String) {
        NONE("none", "Do nothing (stop cleanly)"),
        COMMAND("command", "Run custom PC command"),
        SLEEP("sleep", "Put PC to Sleep"),
        HIBERNATE("hibernate", "Hibernate PC"),
        SHUTDOWN("shutdown", "Shut down PC (15s delay)");

        companion object {
            fun fromId(id: String?): CompletionAction = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    data class CompletionConfig(
        val action: CompletionAction = CompletionAction.NONE,
        val customCommand: String = ""
    ) {
        fun summary(): String = when (action) {
            CompletionAction.NONE -> "None"
            CompletionAction.COMMAND -> if (customCommand.isBlank()) "Run command" else "Cmd: ${customCommand.take(26)}"
            CompletionAction.SLEEP -> "PC Sleep"
            CompletionAction.HIBERNATE -> "PC Hibernate"
            CompletionAction.SHUTDOWN -> "PC Shutdown (15s)"
        }
    }

    data class QueueItem(
        val queueId: String,
        val workflowId: String,
        val name: String,
        val mode: String,
        val colorHex: String,
        val durationMinutes: Int = 20,
        val typingWpm: Int = 48,
        val intervalMinSec: Int = 6,
        val intervalMaxSec: Int = 18,
        val simulateTypos: Boolean = false,
        val typoRatioPct: Int = 4,
        val caseJumbleEnabled: Boolean = false,
        val caseJumbleRatioPct: Int = 8,
        val scrollBack: Boolean = true,
        val deadZoneResting: Boolean = true,
        val safeShortcuts: Boolean = false,
        val itemType: String = "workflow", // "workflow" | "catalog" | "script"
        val payload: String = "",
        val catalogCategory: String = "",
        val isMousePattern: Boolean = false,
        val pressEnter: Boolean = true,
        val repeatCount: Int = 1
    ) {
        fun modeLabel(): String = when (itemType) {
            "catalog" -> when (catalogCategory) {
                "excel" -> "Cat · Excel"
                "cmd" -> "Cat · CMD"
                "powershell" -> "Cat · PS"
                "mouse" -> "Cat · Mouse"
                "tests" -> "Cat · Test"
                else -> "Catalog"
            }
            "script" -> "Script · ${catalogCategory.uppercase().ifBlank { "PS" }}"
            else -> when (mode) {
                "excel" -> "Excel"
                "research" -> "Research"
                "review" -> "Doc Review"
                "powershell" -> "PowerShell"
                "keepawake" -> "Keep-Awake"
                "playlist" -> "Mix"
                "idle" -> "Break"
                else -> mode
            }
        }

        fun durationOrRepeatLabel(): String = when (itemType) {
            "catalog", "script" -> "${repeatCount}x"
            else -> "${durationMinutes}m"
        }

        fun toSimulatorConfig(): HumanWorkflows.SimulatorConfig =
            HumanWorkflows.SimulatorConfig(
                mode = mode,
                intervalMinSec = intervalMinSec,
                intervalMaxSec = intervalMaxSec,
                durationMinutes = durationMinutes.coerceAtLeast(1),
                typingWpm = typingWpm,
                simulateTypos = simulateTypos,
                typoRatioPct = typoRatioPct.coerceIn(0, 30),
                caseJumbleEnabled = caseJumbleEnabled,
                caseJumbleRatioPct = caseJumbleRatioPct.coerceIn(0, 40),
                scrollBack = scrollBack,
                allowDeadZoneResting = deadZoneResting,
                allowSafeShortcuts = safeShortcuts,
                workHoursEnabled = false
            )
    }

    data class QueueSettings(
        val targetTotalHours: Int = 0, // 0 = use loopCount; 1..24 = loop for N hours
        val loopCount: Int = 1,        // 1 = single pass, >1 = N loops, -1 = loop forever
        val gapMinSec: Int = 15,
        val gapMaxSec: Int = 45
    )

    val AVAILABLE_MODES: List<Pair<String, String>> = listOf(
        "excel" to "Excel Live",
        "research" to "Research",
        "review" to "Doc Review",
        "powershell" to "PowerShell",
        "keepawake" to "Keep-Awake",
        "playlist" to "Playlist Mix",
        "idle" to "Quiet Break"
    )

    val COLOR_OPTIONS: List<Pair<String, String>> = listOf(
        "Violet" to "#8B5CF6",
        "Cyan" to "#06B6D4",
        "Rose" to "#E11D48",
        "Emerald" to "#10B981",
        "Amber" to "#F59E0B",
        "Blue" to "#3B82F6"
    )

    val DEFAULTS: List<PreferredWorkflow> = listOf(
        PreferredWorkflow(
            id = "wf-excel",
            name = "Excel Live Edit",
            mode = "excel",
            colorHex = "#10B981",
            intervalMinSec = 6,
            intervalMaxSec = 18,
            durationMinutes = 0,
            typingWpm = 48
        ),
        PreferredWorkflow(
            id = "wf-research",
            name = "Web Research",
            mode = "research",
            colorHex = "#06B6D4",
            intervalMinSec = 8,
            intervalMaxSec = 22,
            durationMinutes = -1,
            typingWpm = 52
        ),
        PreferredWorkflow(
            id = "wf-review",
            name = "Doc Review",
            mode = "review",
            colorHex = "#8B5CF6",
            intervalMinSec = 10,
            intervalMaxSec = 26,
            durationMinutes = 60,
            typingWpm = 44
        ),
        PreferredWorkflow(
            id = "wf-ps",
            name = "PowerShell Live",
            mode = "powershell",
            colorHex = "#F59E0B",
            intervalMinSec = 8,
            intervalMaxSec = 20,
            durationMinutes = 0,
            typingWpm = 50
        ),
        PreferredWorkflow(
            id = "wf-mix",
            name = "Full Day Mix",
            mode = "playlist",
            colorHex = "#E11D48",
            intervalMinSec = 6,
            intervalMaxSec = 18,
            durationMinutes = -1,
            typingWpm = 48,
            workHoursEnabled = true
        )
    )

    /** 24 diverse, realistic, ready-to-queue workflow presets for multi-hour end-to-end marathons. */
    val QUEUE_PRESETS: List<PreferredWorkflow> = listOf(
        PreferredWorkflow("qp-01", "Morning Excel Check-In", "excel", "#10B981", 6, 16, 15, 48),
        PreferredWorkflow("qp-02", "Email & Tab Research", "research", "#06B6D4", 8, 22, 20, 52),
        PreferredWorkflow("qp-03", "Doc Proofread & Scroll", "review", "#8B5CF6", 9, 24, 20, 44),
        PreferredWorkflow("qp-04", "PowerShell System Audit", "powershell", "#F59E0B", 8, 18, 15, 50, simulateTypos = false),
        PreferredWorkflow("qp-05", "Excel Budget Variance", "excel", "#10B981", 7, 19, 25, 46),
        PreferredWorkflow("qp-06", "Deep Web Research", "research", "#06B6D4", 10, 26, 30, 50),
        PreferredWorkflow("qp-07", "Quiet Coffee Break", "idle", "#64748B", 15, 30, 10, 40, simulateTypos = false),
        PreferredWorkflow("qp-08", "Spreadsheet Formula Review", "review", "#8B5CF6", 8, 20, 20, 45),
        PreferredWorkflow("qp-09", "Keep-Awake Reading Drift", "keepawake", "#3B82F6", 12, 28, 15, 42, simulateTypos = false),
        PreferredWorkflow("qp-10", "Excel Sales Forecast", "excel", "#10B981", 6, 17, 25, 49),
        PreferredWorkflow("qp-11", "Console Health Monitor", "powershell", "#F59E0B", 9, 21, 15, 48, simulateTypos = false),
        PreferredWorkflow("qp-12", "Mixed Office Flow", "playlist", "#E11D48", 6, 18, 30, 48),
        PreferredWorkflow("qp-13", "Quarterly Report Scroll", "review", "#8B5CF6", 10, 25, 25, 44),
        PreferredWorkflow("qp-14", "Tab Comparison Sprint", "research", "#06B6D4", 7, 18, 20, 54),
        PreferredWorkflow("qp-15", "Lunch / Reading Rest", "idle", "#64748B", 15, 30, 25, 40, simulateTypos = false),
        PreferredWorkflow("qp-16", "Excel Pivot Entry", "excel", "#10B981", 6, 15, 20, 50),
        PreferredWorkflow("qp-17", "Network & Disk Check", "powershell", "#F59E0B", 10, 22, 15, 48, simulateTypos = false),
        PreferredWorkflow("qp-18", "Executive Deck Review", "review", "#8B5CF6", 9, 23, 20, 43),
        PreferredWorkflow("qp-19", "Afternoon Keep-Awake", "keepawake", "#3B82F6", 14, 30, 20, 42, simulateTypos = false),
        PreferredWorkflow("qp-20", "Market Research Sweep", "research", "#06B6D4", 8, 21, 25, 51),
        PreferredWorkflow("qp-21", "EOD Excel Cleanup", "excel", "#10B981", 7, 18, 20, 47),
        PreferredWorkflow("qp-22", "Late Afternoon Doc Edit", "review", "#8B5CF6", 8, 22, 20, 46),
        PreferredWorkflow("qp-23", "Final Log & Drive Check", "powershell", "#F59E0B", 10, 20, 10, 49, simulateTypos = false),
        PreferredWorkflow("qp-24", "Evening Mixed Wrap-Up", "playlist", "#E11D48", 8, 20, 25, 46)
    )

    private const val PREFS_NAME = "joker_bt_prefs"
    private const val PREF_KEY = "preferred_workflows_json_v1"
    private const val QUEUE_KEY = "workflow_queue_json_v1"
    private const val QUEUE_SETTINGS_KEY = "workflow_queue_settings_v1"
    private const val COMPLETION_KEY = "completion_config_v1"

    fun queueItemFromWorkflow(wf: PreferredWorkflow, overrideMinutes: Int? = null): QueueItem {
        val mins = overrideMinutes ?: when {
            wf.durationMinutes > 0 -> wf.durationMinutes
            wf.durationMinutes < 0 -> 25
            else -> 20
        }
        return QueueItem(
            queueId = "q-" + UUID.randomUUID().toString().take(8),
            workflowId = wf.id,
            name = wf.name,
            mode = wf.mode,
            colorHex = wf.colorHex,
            durationMinutes = mins.coerceIn(1, 240),
            typingWpm = wf.typingWpm,
            intervalMinSec = wf.intervalMinSec,
            intervalMaxSec = wf.intervalMaxSec,
            simulateTypos = wf.simulateTypos,
            typoRatioPct = wf.typoRatioPct.coerceIn(0, 30),
            caseJumbleEnabled = wf.caseJumbleEnabled,
            caseJumbleRatioPct = wf.caseJumbleRatioPct.coerceIn(0, 40),
            scrollBack = wf.scrollBack,
            deadZoneResting = wf.deadZoneResting,
            safeShortcuts = wf.safeShortcuts,
            itemType = "workflow"
        )
    }

    fun queueItemFromCatalog(
        item: CatalogLibrary.CatalogItem,
        wrapPsForCmd: Boolean = false,
        repeatCount: Int = 1,
        typingWpm: Int = 48
    ): QueueItem {
        val payload = if (wrapPsForCmd && item.category == "powershell") {
            CatalogLibrary.wrapPowerShellForCmd(item.payload)
        } else {
            item.payload
        }
        val colorHex = when (item.category) {
            "excel" -> "#10B981"
            "cmd" -> "#F59E0B"
            "powershell" -> "#06B6D4"
            "mouse" -> "#EC4899"
            else -> "#8B5CF6"
        }
        return QueueItem(
            queueId = "q-" + UUID.randomUUID().toString().take(8),
            workflowId = item.id,
            name = item.title,
            mode = item.category,
            colorHex = colorHex,
            durationMinutes = 1,
            typingWpm = typingWpm.coerceIn(22, 110),
            intervalMinSec = 3,
            intervalMaxSec = 8,
            simulateTypos = false,
            scrollBack = false,
            deadZoneResting = false,
            safeShortcuts = false,
            itemType = "catalog",
            payload = payload,
            catalogCategory = item.category,
            isMousePattern = item.isMousePattern,
            pressEnter = item.pressEnter,
            repeatCount = repeatCount.coerceIn(1, 50)
        )
    }

    fun queueItemFromScript(
        item: ScriptLibrary.ScriptItem,
        resolvedCode: String,
        repeatCount: Int = 1,
        typingWpm: Int = 48
    ): QueueItem {
        val colorHex = when (item.category) {
            "excel" -> "#10B981"
            "cmd" -> "#F59E0B"
            "maintenance" -> "#3B82F6"
            else -> "#06B6D4"
        }
        return QueueItem(
            queueId = "q-" + UUID.randomUUID().toString().take(8),
            workflowId = item.id,
            name = item.title,
            mode = item.language,
            colorHex = colorHex,
            durationMinutes = 2,
            typingWpm = typingWpm.coerceIn(22, 110),
            intervalMinSec = 4,
            intervalMaxSec = 10,
            simulateTypos = false,
            scrollBack = false,
            deadZoneResting = false,
            safeShortcuts = false,
            itemType = "script",
            payload = resolvedCode,
            catalogCategory = item.language,
            isMousePattern = false,
            pressEnter = true,
            repeatCount = repeatCount.coerceIn(1, 20)
        )
    }

    fun loadAll(context: Context): List<PreferredWorkflow> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(PREF_KEY, null) ?: return DEFAULTS
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<PreferredWorkflow>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val minInterval = o.optInt("intervalMinSec", 6).coerceIn(2, 120)
                val maxInterval = maxOf(minInterval, o.optInt("intervalMaxSec", 18).coerceIn(4, 180))
                list.add(
                    PreferredWorkflow(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        name = o.optString("name", "Workflow").ifBlank { "Workflow" },
                        mode = o.optString("mode", "excel"),
                        colorHex = o.optString("colorHex", "#8B5CF6"),
                        intervalMinSec = minInterval,
                        intervalMaxSec = maxInterval,
                        durationMinutes = o.optInt("durationMinutes", 0),
                        typingWpm = o.optInt("typingWpm", 48).coerceIn(22, 110),
                        simulateTypos = o.optBoolean("simulateTypos", false),
                        typoRatioPct = o.optInt("typoRatioPct", 4).coerceIn(0, 30),
                        caseJumbleEnabled = o.optBoolean("caseJumbleEnabled", false),
                        caseJumbleRatioPct = o.optInt("caseJumbleRatioPct", 8).coerceIn(0, 40),
                        scrollBack = o.optBoolean("scrollBack", true),
                        deadZoneResting = o.optBoolean("deadZoneResting", true),
                        safeShortcuts = o.optBoolean("safeShortcuts", false),
                        workHoursEnabled = o.optBoolean("workHoursEnabled", false)
                    )
                )
            }
            if (list.isEmpty()) DEFAULTS else list
        } catch (_: Throwable) {
            DEFAULTS
        }
    }

    private fun saveAll(context: Context, list: List<PreferredWorkflow>) {
        val arr = JSONArray()
        for (wf in list) {
            val o = JSONObject()
            o.put("id", wf.id)
            o.put("name", wf.name)
            o.put("mode", wf.mode)
            o.put("colorHex", wf.colorHex)
            o.put("intervalMinSec", wf.intervalMinSec)
            o.put("intervalMaxSec", wf.intervalMaxSec)
            o.put("durationMinutes", wf.durationMinutes)
            o.put("typingWpm", wf.typingWpm)
            o.put("simulateTypos", wf.simulateTypos)
            o.put("typoRatioPct", wf.typoRatioPct.coerceIn(0, 30))
            o.put("caseJumbleEnabled", wf.caseJumbleEnabled)
            o.put("caseJumbleRatioPct", wf.caseJumbleRatioPct.coerceIn(0, 40))
            o.put("scrollBack", wf.scrollBack)
            o.put("deadZoneResting", wf.deadZoneResting)
            o.put("safeShortcuts", wf.safeShortcuts)
            o.put("workHoursEnabled", wf.workHoursEnabled)
            arr.put(o)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_KEY, arr.toString())
            .apply()
    }

    fun upsert(context: Context, workflow: PreferredWorkflow): List<PreferredWorkflow> {
        val current = loadAll(context).toMutableList()
        val idx = current.indexOfFirst { it.id == workflow.id }
        if (idx >= 0) {
            current[idx] = workflow
        } else {
            current.add(workflow)
        }
        saveAll(context, current)
        return current
    }

    fun delete(context: Context, id: String): List<PreferredWorkflow> {
        val current = loadAll(context).filterNot { it.id == id }
        val finalList = if (current.isEmpty()) DEFAULTS else current
        saveAll(context, finalList)
        return finalList
    }

    fun resetDefaults(context: Context): List<PreferredWorkflow> {
        saveAll(context, DEFAULTS)
        return DEFAULTS
    }

    fun loadQueue(context: Context): List<QueueItem> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(QUEUE_KEY, null)
            ?: return QUEUE_PRESETS.take(4).map { queueItemFromWorkflow(it) }
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<QueueItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val minInterval = o.optInt("intervalMinSec", 6).coerceIn(2, 120)
                val maxInterval = maxOf(minInterval, o.optInt("intervalMaxSec", 18).coerceIn(4, 180))
                list.add(
                    QueueItem(
                        queueId = o.optString("queueId", "q-" + UUID.randomUUID().toString().take(8)),
                        workflowId = o.optString("workflowId", "qp-01"),
                        name = o.optString("name", "Workflow"),
                        mode = o.optString("mode", "excel"),
                        colorHex = o.optString("colorHex", "#8B5CF6"),
                        durationMinutes = o.optInt("durationMinutes", 20).coerceIn(1, 240),
                        typingWpm = o.optInt("typingWpm", 48).coerceIn(22, 110),
                        intervalMinSec = minInterval,
                        intervalMaxSec = maxInterval,
                        simulateTypos = o.optBoolean("simulateTypos", false),
                        typoRatioPct = o.optInt("typoRatioPct", 4).coerceIn(0, 30),
                        caseJumbleEnabled = o.optBoolean("caseJumbleEnabled", false),
                        caseJumbleRatioPct = o.optInt("caseJumbleRatioPct", 8).coerceIn(0, 40),
                        scrollBack = o.optBoolean("scrollBack", true),
                        deadZoneResting = o.optBoolean("deadZoneResting", true),
                        safeShortcuts = o.optBoolean("safeShortcuts", false),
                        itemType = o.optString("itemType", "workflow"),
                        payload = o.optString("payload", ""),
                        catalogCategory = o.optString("catalogCategory", ""),
                        isMousePattern = o.optBoolean("isMousePattern", false),
                        pressEnter = o.optBoolean("pressEnter", true),
                        repeatCount = o.optInt("repeatCount", 1).coerceIn(1, 50)
                    )
                )
            }
            list
        } catch (_: Throwable) {
            QUEUE_PRESETS.take(4).map { queueItemFromWorkflow(it) }
        }
    }

    fun saveQueue(context: Context, list: List<QueueItem>) {
        val arr = JSONArray()
        for (q in list) {
            val o = JSONObject()
            o.put("queueId", q.queueId)
            o.put("workflowId", q.workflowId)
            o.put("name", q.name)
            o.put("mode", q.mode)
            o.put("colorHex", q.colorHex)
            o.put("durationMinutes", q.durationMinutes)
            o.put("typingWpm", q.typingWpm)
            o.put("intervalMinSec", q.intervalMinSec)
            o.put("intervalMaxSec", q.intervalMaxSec)
            o.put("simulateTypos", q.simulateTypos)
            o.put("typoRatioPct", q.typoRatioPct.coerceIn(0, 30))
            o.put("caseJumbleEnabled", q.caseJumbleEnabled)
            o.put("caseJumbleRatioPct", q.caseJumbleRatioPct.coerceIn(0, 40))
            o.put("scrollBack", q.scrollBack)
            o.put("deadZoneResting", q.deadZoneResting)
            o.put("safeShortcuts", q.safeShortcuts)
            o.put("itemType", q.itemType)
            if (q.payload.isNotEmpty()) o.put("payload", q.payload)
            if (q.catalogCategory.isNotEmpty()) o.put("catalogCategory", q.catalogCategory)
            o.put("isMousePattern", q.isMousePattern)
            o.put("pressEnter", q.pressEnter)
            o.put("repeatCount", q.repeatCount)
            arr.put(o)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(QUEUE_KEY, arr.toString())
            .apply()
    }

    fun loadQueueSettings(context: Context): QueueSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(QUEUE_SETTINGS_KEY, null) ?: return QueueSettings()
        return try {
            val o = JSONObject(raw)
            val gapMin = o.optInt("gapMinSec", 15).coerceIn(1, 300)
            val gapMax = maxOf(gapMin, o.optInt("gapMaxSec", 45).coerceIn(1, 600))
            val rawLoops = o.optInt("loopCount", 1)
            val loopCount = if (rawLoops < 0) -1 else rawLoops.coerceIn(1, 1000)
            QueueSettings(
                targetTotalHours = o.optInt("targetTotalHours", 0).coerceIn(0, 24),
                loopCount = loopCount,
                gapMinSec = gapMin,
                gapMaxSec = gapMax
            )
        } catch (_: Throwable) {
            QueueSettings()
        }
    }

    fun saveQueueSettings(context: Context, settings: QueueSettings) {
        val o = JSONObject()
        o.put("targetTotalHours", settings.targetTotalHours)
        o.put("loopCount", settings.loopCount)
        o.put("gapMinSec", settings.gapMinSec)
        o.put("gapMaxSec", settings.gapMaxSec)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(QUEUE_SETTINGS_KEY, o.toString())
            .apply()
    }

    fun loadCompletionConfig(context: Context): CompletionConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(COMPLETION_KEY, null) ?: return CompletionConfig()
        return try {
            val o = JSONObject(raw)
            CompletionConfig(
                action = CompletionAction.fromId(o.optString("action", "none")),
                customCommand = o.optString("customCommand", "")
            )
        } catch (_: Throwable) {
            CompletionConfig()
        }
    }

    fun saveCompletionConfig(context: Context, cfg: CompletionConfig) {
        val o = JSONObject()
        o.put("action", cfg.action.id)
        o.put("customCommand", cfg.customCommand)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(COMPLETION_KEY, o.toString())
            .apply()
    }

    fun formatTotalMinutes(totalMin: Int): String {
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h == 0 -> "${m}m"
            m == 0 -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }

    fun newId(): String = "wf-" + UUID.randomUUID().toString().take(8)
}
