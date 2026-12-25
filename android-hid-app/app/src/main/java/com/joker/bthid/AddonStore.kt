package com.joker.bthid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local persistence for declarative JSON add-on packs downloaded from GitHub Pages.
 * Add-ons contain only pure-terminal commands, formulas, or workflow presets—never executable code.
 * Every payload is re-verified by ScriptGuardrails when stored and before queueing.
 */
object AddonStore {

    private const val PREFS_NAME = "joker_addons_prefs"
    private const val KEY_INSTALLED = "installed_addons_json_v1"
    private const val MAX_ADDONS = 30
    private const val MAX_ITEMS_PER_ADDON = 50
    private const val MAX_PAYLOAD_CHARS = 16_000

    data class AddonEntry(
        val id: String,
        val title: String,
        val type: String,       // "script" | "catalog" | "workflow"
        val language: String,   // "powershell" | "cmd" | "excel" | "mouse"
        val summary: String,
        val payload: String,
        val repeatCount: Int = 1,
        val durationMinutes: Int = 10,
        val pressEnter: Boolean = true,
        val isMousePattern: Boolean = false
    )

    data class InstalledAddon(
        val id: String,
        val name: String,
        val version: String,
        val category: String,
        val description: String,
        val author: String,
        val installedAt: Long,
        val items: List<AddonEntry>
    )

    fun sanitizeId(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return cleaned.take(64).ifBlank { "addon" }
    }

    fun listInstalled(context: Context): List<InstalledAddon> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_INSTALLED, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = ArrayList<InstalledAddon>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val itemsArr = o.optJSONArray("items") ?: JSONArray()
                val entries = ArrayList<AddonEntry>(itemsArr.length())
                for (j in 0 until minOf(itemsArr.length(), MAX_ITEMS_PER_ADDON)) {
                    val eo = itemsArr.optJSONObject(j) ?: continue
                    val payload = eo.optString("payload", "").take(MAX_PAYLOAD_CHARS)
                    if (payload.isBlank()) continue
                    entries.add(
                        AddonEntry(
                            id = sanitizeId(eo.optString("id", "item-$j")),
                            title = eo.optString("title", "Pack Item").take(80),
                            type = eo.optString("type", "script").lowercase(),
                            language = eo.optString("language", "powershell").lowercase(),
                            summary = eo.optString("summary", "").take(200),
                            payload = payload,
                            repeatCount = eo.optInt("repeatCount", 1).coerceIn(1, 20),
                            durationMinutes = eo.optInt("durationMinutes", 10).coerceIn(1, 120),
                            pressEnter = eo.optBoolean("pressEnter", true),
                            isMousePattern = eo.optBoolean("isMousePattern", false)
                        )
                    )
                }
                if (entries.isEmpty()) continue
                result.add(
                    InstalledAddon(
                        id = sanitizeId(o.optString("id", "addon-$i")),
                        name = o.optString("name", "Add-on Pack").take(80),
                        version = o.optString("version", "1.0.0").take(24),
                        category = o.optString("category", "terminal").take(32),
                        description = o.optString("description", "").take(260),
                        author = o.optString("author", "Community").take(64),
                        installedAt = o.optLong("installedAt", System.currentTimeMillis()),
                        items = entries
                    )
                )
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun upsert(context: Context, addon: InstalledAddon): List<InstalledAddon> {
        val current = listInstalled(context).toMutableList()
        val existingIdx = current.indexOfFirst { it.id == addon.id }
        val bounded = addon.copy(
            id = sanitizeId(addon.id),
            name = addon.name.take(80),
            version = addon.version.take(24),
            category = addon.category.take(32),
            description = addon.description.take(260),
            author = addon.author.take(64),
            items = addon.items.take(MAX_ITEMS_PER_ADDON)
        )
        if (existingIdx >= 0) {
            current[existingIdx] = bounded
        } else {
            current.add(0, bounded)
        }
        val finalList = current.take(MAX_ADDONS)
        persist(context, finalList)
        return finalList
    }

    fun remove(context: Context, addonId: String): List<InstalledAddon> {
        val filtered = listInstalled(context).filterNot { it.id == addonId }
        persist(context, filtered)
        return filtered
    }

    fun toQueueItems(addon: InstalledAddon, defaultWpm: Int = 48): Pair<List<WorkflowStore.QueueItem>, Int> {
        val out = ArrayList<WorkflowStore.QueueItem>()
        var blocked = 0
        for (entry in addon.items) {
            val safePayload = if (entry.type == "script") {
                val (kept, dropped) = ScriptGuardrails.sanitizeScriptLines(entry.payload)
                blocked += dropped
                kept.joinToString("\n")
            } else {
                val check = ScriptGuardrails.validate(entry.payload)
                if (!check.allowed) {
                    blocked++
                    continue
                }
                entry.payload
            }
            if (safePayload.isBlank()) continue

            val colorHex = when (entry.language) {
                "excel" -> "#10B981"
                "cmd" -> "#F59E0B"
                "mouse" -> "#EC4899"
                else -> "#06B6D4"
            }

            val qType = when (entry.type) {
                "catalog" -> "catalog"
                "workflow" -> "workflow"
                else -> "script"
            }

            out.add(
                WorkflowStore.QueueItem(
                    queueId = "addon-${addon.id}-${entry.id}-${System.currentTimeMillis() % 100000}",
                    workflowId = "addon:${addon.id}:${entry.id}",
                    name = entry.title,
                    mode = entry.language,
                    colorHex = colorHex,
                    durationMinutes = entry.durationMinutes.coerceIn(1, 120),
                    typingWpm = defaultWpm.coerceIn(22, 110),
                    intervalMinSec = 5,
                    intervalMaxSec = 14,
                    simulateTypos = false,
                    scrollBack = false,
                    deadZoneResting = false,
                    safeShortcuts = false,
                    itemType = qType,
                    payload = safePayload,
                    catalogCategory = entry.language,
                    isMousePattern = entry.isMousePattern,
                    pressEnter = entry.pressEnter,
                    repeatCount = entry.repeatCount.coerceIn(1, 20)
                )
            )
        }
        return out to blocked
    }

    private fun persist(context: Context, list: List<InstalledAddon>) {
        val arr = JSONArray()
        for (addon in list) {
            val o = JSONObject()
            o.put("id", addon.id)
            o.put("name", addon.name)
            o.put("version", addon.version)
            o.put("category", addon.category)
            o.put("description", addon.description)
            o.put("author", addon.author)
            o.put("installedAt", addon.installedAt)
            val itemsArr = JSONArray()
            for (e in addon.items) {
                val eo = JSONObject()
                eo.put("id", e.id)
                eo.put("title", e.title)
                eo.put("type", e.type)
                eo.put("language", e.language)
                eo.put("summary", e.summary)
                eo.put("payload", e.payload)
                eo.put("repeatCount", e.repeatCount)
                eo.put("durationMinutes", e.durationMinutes)
                eo.put("pressEnter", e.pressEnter)
                eo.put("isMousePattern", e.isMousePattern)
                itemsArr.put(eo)
            }
            o.put("items", itemsArr)
            arr.put(o)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_INSTALLED, arr.toString())
            .apply()
    }
}
