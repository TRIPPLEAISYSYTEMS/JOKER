package com.joker.bthid

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Optional HTTPS-only read-only client for fetching live PC status (battery, RAM, network link,
 * volume, and active media/browser tab) from a user-supplied companion endpoint.
 *
 * Because pure Bluetooth HID is one-way (Phone -> PC), Joker never invents or mocks PC metrics.
 * When no endpoint is configured, the UI displays an honest "not connected" state and offers a
 * one-tap anonymous on-PC terminal status printout instead.
 */
object PcStatusClient {

    private const val PREFS_NAME = "joker_bt_prefs"
    private const val KEY_STATUS_URL = "pc_status_bridge_url_v1"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000
    private const val MAX_JSON_BYTES = 32 * 1024

    data class Snapshot(
        val ok: Boolean,
        val error: String = "",
        val batteryPct: Int? = null,
        val charging: Boolean? = null,
        val ramUsedPct: Int? = null,
        val ramUsedGb: Double? = null,
        val ramTotalGb: Double? = null,
        val networkUp: Boolean? = null,
        val networkType: String = "",
        val volumePct: Int? = null,
        val muted: Boolean? = null,
        val mediaTitle: String = "",
        val mediaApp: String = "",
        val activeTab: String = "",
        val fetchedAtMs: Long = 0L
    )

    /**
     * Pure, anonymous PowerShell status readout that prints RAM, battery, and active link count
     * directly inside the PC's terminal — zero username, hostname, IP, MAC, or Wi-Fi SSID.
     */
    const val SAFE_LOCAL_STATUS_CMD: String =
        "\$b=Get-CimInstance Win32_Battery -EA 0; " +
            "\$o=Get-CimInstance Win32_OperatingSystem; " +
            "\$u=[math]::Round((\$o.TotalVisibleMemorySize-\$o.FreePhysicalMemory)/1MB,1); " +
            "\$t=[math]::Round(\$o.TotalVisibleMemorySize/1MB,1); " +
            "\$p=[math]::Round((\$u/\$t)*100); " +
            "\$n=([Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces() | Where-Object { \$_.OperationalStatus -eq 'Up' -and \$_.NetworkInterfaceType -ne 'Loopback' }).Count; " +
            "Write-Host (\"RAM: {0}/{1} GB ({2}%) | Bat: {3} | Links Up: {4}\" -f \$u,\$t,\$p,(\$(if(\$b){\"\" + \$b.EstimatedChargeRemaining + \"%\"}else{\"AC/Desktop\"})),\$n)"

    fun loadUrl(context: Context): String {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STATUS_URL, null)
            .orEmpty()
        return validateHttpsUrl(raw).orEmpty()
    }

    fun saveUrl(context: Context, raw: String): Result<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_STATUS_URL)
                .apply()
            return Result.success("")
        }
        val normalized = validateHttpsUrl(trimmed)
            ?: return Result.failure(
                IllegalArgumentException("Use a valid https:// status URL with no password, query, or fragment.")
            )
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATUS_URL, normalized)
            .apply()
        return Result.success(normalized)
    }

    fun validateHttpsUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.length > 260) return null
        val uri = try {
            URI(trimmed)
        } catch (_: Throwable) {
            return null
        }
        if (uri.scheme?.lowercase() != "https") return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        if (!uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty()) return null
        val host = uri.host?.lowercase() ?: return null
        if (host.isBlank()) return null
        return trimmed
    }

    suspend fun fetchStatus(rawUrl: String): Snapshot = withContext(Dispatchers.IO) {
        val safeUrl = validateHttpsUrl(rawUrl)
            ?: return@withContext Snapshot(
                ok = false,
                error = "No HTTPS status bridge URL configured."
            )
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(safeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "JokerBT-Android/1.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Snapshot(
                    ok = false,
                    error = "Status endpoint returned HTTP $code."
                )
            }
            val stream = conn.inputStream
            val out = ByteArrayOutputStream()
            val buf = ByteArray(2048)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_JSON_BYTES) {
                    return@withContext Snapshot(
                        ok = false,
                        error = "Response exceeded 32 KB safety limit."
                    )
                }
                out.write(buf, 0, read)
            }
            val json = JSONObject(out.toString(Charsets.UTF_8.name()))
            Snapshot(
                ok = true,
                batteryPct = if (json.has("batteryPct") && !json.isNull("batteryPct")) {
                    json.optInt("batteryPct").coerceIn(0, 100)
                } else null,
                charging = if (json.has("charging") && !json.isNull("charging")) {
                    json.optBoolean("charging")
                } else null,
                ramUsedPct = if (json.has("ramUsedPct") && !json.isNull("ramUsedPct")) {
                    json.optInt("ramUsedPct").coerceIn(0, 100)
                } else null,
                ramUsedGb = if (json.has("ramUsedGb") && !json.isNull("ramUsedGb")) {
                    json.optDouble("ramUsedGb").takeIf { it.isFinite() && it >= 0.0 }
                } else null,
                ramTotalGb = if (json.has("ramTotalGb") && !json.isNull("ramTotalGb")) {
                    json.optDouble("ramTotalGb").takeIf { it.isFinite() && it >= 0.0 }
                } else null,
                networkUp = if (json.has("networkUp") && !json.isNull("networkUp")) {
                    json.optBoolean("networkUp")
                } else null,
                networkType = json.optString("networkType", "").take(32),
                volumePct = if (json.has("volumePct") && !json.isNull("volumePct")) {
                    json.optInt("volumePct").coerceIn(0, 100)
                } else null,
                muted = if (json.has("muted") && !json.isNull("muted")) {
                    json.optBoolean("muted")
                } else null,
                mediaTitle = json.optString("mediaTitle", "").take(96),
                mediaApp = json.optString("mediaApp", "").take(48),
                activeTab = json.optString("activeTab", "").take(96),
                fetchedAtMs = System.currentTimeMillis()
            )
        } catch (t: Throwable) {
            Snapshot(
                ok = false,
                error = t.message ?: "Could not reach status bridge."
            )
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
