package com.joker.bthid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object WorkflowStore {

    data class PreferredWorkflow(
        val id: String,
        val name: String,
        val mode: String, // excel, research, review, powershell, keepawake, playlist
        val colorHex: String,
        val intervalMinSec: Int = 6,
        val intervalMaxSec: Int = 18,
        val durationMinutes: Int = 0, // 0 = forever, -1 = random 25-45m
        val typingWpm: Int = 48,
        val simulateTypos: Boolean = true,
        val scrollBack: Boolean = true,
        val deadZoneResting: Boolean = true,
        val safeShortcuts: Boolean = true,
        val workHoursEnabled: Boolean = false
    ) {
        fun modeLabel(): String = when (mode) {
            "excel" -> "Excel Live"
            "research" -> "Research"
            "review" -> "Doc Review"
            "powershell" -> "PowerShell"
            "keepawake" -> "Keep-Awake"
            "playlist" -> "Playlist Mix"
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
                scrollBack = scrollBack,
                allowDeadZoneResting = deadZoneResting,
                allowSafeShortcuts = safeShortcuts,
                workHoursEnabled = workHoursEnabled
            )
    }

    val AVAILABLE_MODES: List<Pair<String, String>> = listOf(
        "excel" to "Excel Live",
        "research" to "Research",
        "review" to "Doc Review",
        "powershell" to "PowerShell",
        "keepawake" to "Keep-Awake",
        "playlist" to "Playlist Mix"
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

    private const val PREF_KEY = "preferred_workflows_json_v1"

    fun loadAll(context: Context): List<PreferredWorkflow> {
        val prefs = context.getSharedPreferences("joker_bt_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString(PREF_KEY, null) ?: return DEFAULTS
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<PreferredWorkflow>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    PreferredWorkflow(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        name = o.optString("name", "Workflow").ifBlank { "Workflow" },
                        mode = o.optString("mode", "excel"),
                        colorHex = o.optString("colorHex", "#8B5CF6"),
                        intervalMinSec = o.optInt("intervalMinSec", 6).coerceIn(2, 120),
                        intervalMaxSec = o.optInt("intervalMaxSec", 18).coerceIn(4, 180),
                        durationMinutes = o.optInt("durationMinutes", 0),
                        typingWpm = o.optInt("typingWpm", 48).coerceIn(22, 110),
                        simulateTypos = o.optBoolean("simulateTypos", true),
                        scrollBack = o.optBoolean("scrollBack", true),
                        deadZoneResting = o.optBoolean("deadZoneResting", true),
                        safeShortcuts = o.optBoolean("safeShortcuts", true),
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
            o.put("scrollBack", wf.scrollBack)
            o.put("deadZoneResting", wf.deadZoneResting)
            o.put("safeShortcuts", wf.safeShortcuts)
            o.put("workHoursEnabled", wf.workHoursEnabled)
            arr.put(o)
        }
        context.getSharedPreferences("joker_bt_prefs", Context.MODE_PRIVATE)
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

    fun newId(): String = "wf-" + UUID.randomUUID().toString().take(8)
}
