package com.joker.bthid

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * HTTPS-only client for fetching APK update manifests and declarative pure-terminal add-on packs
 * from our GitHub Pages site.
 *
 * Safeguards:
 *  - Only HTTPS URLs on *.github.io (or GitHub release hosts for APK downloads) are permitted.
 *  - Rejects loopback/private IP literals, credentials in URLs, and unsafe redirect targets.
 *  - Caps JSON downloads at 256 KB with 8s connect/read timeouts.
 *  - Every downloaded add-on item is validated and sanitized through ScriptGuardrails.
 */
object GitHubPagesClient {

    private const val PREFS_NAME = "joker_bt_prefs"
    private const val KEY_PAGES_URL = "github_pages_base_url_v1"
    const val DEFAULT_BASE_URL = "https://trippleaisysytems.github.io/JOKER"

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_JSON_BYTES = 256 * 1024
    private const val MAX_REDIRECTS = 3
    private const val MAX_ADDON_ITEMS = 50
    private const val MAX_PAYLOAD_CHARS = 16_000

    private val IPV4_LITERAL = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val SHA256_HEX = Regex("""^[a-fA-F0-9]{64}$""")

    data class UpdateResult(
        val ok: Boolean,
        val error: String = "",
        val hasUpdate: Boolean = false,
        val currentVersionName: String = "",
        val latestVersionName: String = "",
        val latestVersionCode: Long = 0L,
        val apkUrl: String = "",
        val sha256: String = "",
        val notes: String = "",
        val publishedAt: String = ""
    )

    data class AddonSummary(
        val id: String,
        val name: String,
        val version: String,
        val category: String,
        val description: String,
        val author: String,
        val packUrl: String,
        val itemCount: Int
    )

    data class CatalogResult(
        val ok: Boolean,
        val error: String = "",
        val addons: List<AddonSummary> = emptyList()
    )

    data class InstallResult(
        val ok: Boolean,
        val error: String = "",
        val addon: AddonStore.InstalledAddon? = null,
        val keptCount: Int = 0,
        val blockedCount: Int = 0
    )

    fun loadBaseUrl(context: Context): String {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PAGES_URL, null)
        return saved?.takeIf { validateHttpsBaseUrl(it) != null } ?: DEFAULT_BASE_URL
    }

    fun saveBaseUrl(context: Context, raw: String): Result<String> {
        val normalized = validateHttpsBaseUrl(raw)
            ?: return Result.failure(
                IllegalArgumentException("Use a valid https://*.github.io URL with no query or password.")
            )
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PAGES_URL, normalized)
            .apply()
        return Result.success(normalized)
    }

    /**
     * Validates a GitHub Pages base URL:
     * must be https://, host must end with .github.io, no userInfo, no query/fragment, no IP literals.
     */
    fun validateHttpsBaseUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.length > 260) return null
        val uri = try {
            URI(trimmed)
        } catch (_: Throwable) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https") return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        if (!uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty()) return null
        val host = uri.host?.lowercase() ?: return null
        if (isDisallowedHost(host)) return null
        if (!host.endsWith(".github.io")) return null
        val port = uri.port
        if (port != -1 && port != 443) return null
        return trimmed
    }

    /**
     * Validates an HTTPS link to a JSON pack or APK release download.
     */
    fun validateDownloadUrl(raw: String, allowedBaseHost: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 512) return null
        val uri = try {
            URI(trimmed)
        } catch (_: Throwable) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https") return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        val host = uri.host?.lowercase() ?: return null
        if (isDisallowedHost(host)) return null
        val port = uri.port
        if (port != -1 && port != 443) return null

        val hostAllowed = host == allowedBaseHost.lowercase() ||
            host.endsWith(".github.io") ||
            host == "github.com" ||
            host.endsWith(".githubusercontent.com")
        return if (hostAllowed) trimmed else null
    }

    private fun isDisallowedHost(host: String): Boolean {
        if (host.isBlank()) return true
        if (host == "localhost" || host.endsWith(".local")) return true
        if (host.contains(":")) return true // reject raw IPv6 literals
        if (IPV4_LITERAL.matches(host)) return true // reject all raw IPv4 literals
        return false
    }

    private fun resolvePackUrl(baseUrl: String, rawPackUrl: String, allowedHost: String): String? {
        val trimmed = rawPackUrl.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            val baseDir = "$baseUrl/apk/addons/"
            try {
                URI(baseDir).resolve(trimmed).toString()
            } catch (_: Throwable) {
                return null
            }
        }
        return validateDownloadUrl(candidate, allowedHost)
    }

    suspend fun checkForUpdate(
        baseUrl: String,
        currentVersionCode: Long,
        currentVersionName: String
    ): UpdateResult = withContext(Dispatchers.IO) {
        val normalized = validateHttpsBaseUrl(baseUrl)
            ?: return@withContext UpdateResult(
                ok = false,
                error = "Invalid GitHub Pages URL. Must use https://*.github.io."
            )
        val baseHost = URI(normalized).host?.lowercase() ?: return@withContext UpdateResult(
            ok = false,
            error = "Could not parse GitHub Pages host."
        )
        val manifestUrl = "$normalized/apk/manifest.json"
        val bodyResult = fetchBoundedJson(manifestUrl, baseHost)
        if (bodyResult.isFailure) {
            return@withContext UpdateResult(
                ok = false,
                error = bodyResult.exceptionOrNull()?.message ?: "Failed to reach GitHub Pages.",
                currentVersionName = currentVersionName
            )
        }
        return@withContext try {
            val json = JSONObject(bodyResult.getOrThrow())
            val latestCode = json.optLong("versionCode", currentVersionCode)
            val latestName = json.optString("versionName", currentVersionName).take(32)
            val rawApkUrl = json.optString("apkUrl", "")
            val safeApkUrl = validateDownloadUrl(rawApkUrl, baseHost) ?: ""
            val rawSha = json.optString("sha256", "").trim().lowercase()
            val sha256 = if (SHA256_HEX.matches(rawSha)) rawSha else ""
            val notes = json.optString("notes", "").take(600)
            val publishedAt = json.optString("publishedAt", "").take(32)
            val hasUpdate = latestCode > currentVersionCode ||
                (latestCode == currentVersionCode && latestName.isNotBlank() && latestName != currentVersionName)
            UpdateResult(
                ok = true,
                hasUpdate = hasUpdate,
                currentVersionName = currentVersionName,
                latestVersionName = latestName,
                latestVersionCode = latestCode,
                apkUrl = safeApkUrl,
                sha256 = sha256,
                notes = notes,
                publishedAt = publishedAt
            )
        } catch (e: Throwable) {
            UpdateResult(
                ok = false,
                error = "Invalid update manifest JSON: ${e.message ?: "parse error"}",
                currentVersionName = currentVersionName
            )
        }
    }

    suspend fun fetchAddonCatalog(baseUrl: String): CatalogResult = withContext(Dispatchers.IO) {
        val normalized = validateHttpsBaseUrl(baseUrl)
            ?: return@withContext CatalogResult(
                ok = false,
                error = "Invalid GitHub Pages URL. Must use https://*.github.io."
            )
        val baseHost = URI(normalized).host?.lowercase() ?: return@withContext CatalogResult(
            ok = false,
            error = "Could not parse GitHub Pages host."
        )
        val indexUrl = "$normalized/apk/addons/index.json"
        val bodyResult = fetchBoundedJson(indexUrl, baseHost)
        if (bodyResult.isFailure) {
            return@withContext CatalogResult(
                ok = false,
                error = bodyResult.exceptionOrNull()?.message ?: "Failed to load add-on catalog."
            )
        }
        return@withContext try {
            val json = JSONObject(bodyResult.getOrThrow())
            val arr = json.optJSONArray("addons") ?: JSONArray()
            val list = ArrayList<AddonSummary>(arr.length())
            for (i in 0 until minOf(arr.length(), 40)) {
                val o = arr.optJSONObject(i) ?: continue
                val packUrl = resolvePackUrl(normalized, o.optString("packUrl", ""), baseHost) ?: continue
                val id = AddonStore.sanitizeId(o.optString("id", "addon-$i"))
                list.add(
                    AddonSummary(
                        id = id,
                        name = o.optString("name", "Add-on Pack").take(80),
                        version = o.optString("version", "1.0.0").take(24),
                        category = o.optString("category", "terminal").take(32),
                        description = o.optString("description", "").take(240),
                        author = o.optString("author", "Joker").take(64),
                        packUrl = packUrl,
                        itemCount = o.optInt("itemCount", 0).coerceIn(0, MAX_ADDON_ITEMS)
                    )
                )
            }
            CatalogResult(ok = true, addons = list)
        } catch (e: Throwable) {
            CatalogResult(ok = false, error = "Invalid add-on index JSON: ${e.message ?: "parse error"}")
        }
    }

    suspend fun installAddon(
        context: Context,
        baseUrl: String,
        summary: AddonSummary
    ): InstallResult = withContext(Dispatchers.IO) {
        val normalized = validateHttpsBaseUrl(baseUrl)
            ?: return@withContext InstallResult(ok = false, error = "Invalid GitHub Pages URL.")
        val baseHost = URI(normalized).host?.lowercase()
            ?: return@withContext InstallResult(ok = false, error = "Invalid host.")
        val safeUrl = validateDownloadUrl(summary.packUrl, baseHost)
            ?: return@withContext InstallResult(ok = false, error = "Blocked non-HTTPS or disallowed add-on URL.")

        val bodyResult = fetchBoundedJson(safeUrl, baseHost)
        if (bodyResult.isFailure) {
            return@withContext InstallResult(
                ok = false,
                error = bodyResult.exceptionOrNull()?.message ?: "Download failed."
            )
        }
        return@withContext try {
            val json = JSONObject(bodyResult.getOrThrow())
            val itemsArr = json.optJSONArray("items") ?: JSONArray()
            val kept = ArrayList<AddonStore.AddonEntry>()
            var blocked = 0
            for (i in 0 until minOf(itemsArr.length(), MAX_ADDON_ITEMS)) {
                val o = itemsArr.optJSONObject(i) ?: continue
                val type = o.optString("type", "script").lowercase()
                if (type !in setOf("script", "catalog", "workflow")) {
                    blocked++
                    continue
                }
                val language = o.optString("language", "powershell").lowercase()
                val rawPayload = o.optString("payload", "").take(MAX_PAYLOAD_CHARS)
                if (rawPayload.isBlank()) continue

                val safePayload = if (type == "script") {
                    val (lines, dropped) = ScriptGuardrails.sanitizeScriptLines(rawPayload)
                    blocked += dropped
                    lines.joinToString("\n")
                } else {
                    val check = ScriptGuardrails.validate(rawPayload)
                    if (!check.allowed) {
                        blocked++
                        continue
                    }
                    rawPayload
                }
                if (safePayload.isBlank()) continue

                kept.add(
                    AddonStore.AddonEntry(
                        id = AddonStore.sanitizeId(o.optString("id", "item-$i")),
                        title = o.optString("title", "Pack Item").take(80),
                        type = type,
                        language = language.take(24),
                        summary = o.optString("summary", "").take(200),
                        payload = safePayload,
                        repeatCount = o.optInt("repeatCount", 1).coerceIn(1, 20),
                        durationMinutes = o.optInt("durationMinutes", 10).coerceIn(1, 120),
                        pressEnter = o.optBoolean("pressEnter", true),
                        isMousePattern = o.optBoolean("isMousePattern", false)
                    )
                )
            }
            if (kept.isEmpty()) {
                return@withContext InstallResult(
                    ok = false,
                    error = "No safe terminal items remained after guardrail checks ($blocked blocked).",
                    blockedCount = blocked
                )
            }
            val addon = AddonStore.InstalledAddon(
                id = AddonStore.sanitizeId(json.optString("id", summary.id)),
                name = json.optString("name", summary.name).take(80),
                version = json.optString("version", summary.version).take(24),
                category = json.optString("category", summary.category).take(32),
                description = json.optString("description", summary.description).take(260),
                author = json.optString("author", summary.author).take(64),
                installedAt = System.currentTimeMillis(),
                items = kept
            )
            AddonStore.upsert(context, addon)
            InstallResult(ok = true, addon = addon, keptCount = kept.size, blockedCount = blocked)
        } catch (e: Throwable) {
            InstallResult(ok = false, error = "Invalid add-on pack JSON: ${e.message ?: "parse error"}")
        }
    }

    private fun fetchBoundedJson(startUrl: String, allowedBaseHost: String): Result<String> {
        var currentUrl = startUrl
        for (redirectCount in 0..MAX_REDIRECTS) {
            val validated = validateDownloadUrl(currentUrl, allowedBaseHost)
                ?: return Result.failure(IllegalArgumentException("Blocked unsafe redirect or URL."))
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(validated).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "JokerBT-Android/1.0")
                }
                val code = conn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location")
                        ?: return Result.failure(IllegalStateException("Redirect missing Location header."))
                    val resolved = URI(validated).resolve(loc).toString()
                    currentUrl = resolved
                    continue
                }
                if (code !in 200..299) {
                    return Result.failure(IllegalStateException("Server returned HTTP $code for $validated"))
                }
                val stream = conn.inputStream
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_JSON_BYTES) {
                        return Result.failure(IllegalStateException("Response exceeded 256 KB safety limit."))
                    }
                    out.write(buf, 0, read)
                }
                return Result.success(out.toString(Charsets.UTF_8.name()))
            } catch (e: Throwable) {
                return Result.failure(e)
            } finally {
                try {
                    conn?.disconnect()
                } catch (_: Throwable) {
                }
            }
        }
        return Result.failure(IllegalStateException("Too many redirects."))
    }

    /**
     * Streams a picked APK URI through SHA-256 without loading the entire file into RAM.
     */
    suspend fun computeSha256(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val stream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Could not open selected APK file."))
            stream.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            Result.success(hex)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Constant-time comparison between expected manifest SHA-256 and computed APK SHA-256.
     */
    fun verifyApkHash(expectedSha256: String, actualSha256: String): Boolean {
        val exp = expectedSha256.trim().lowercase()
        val act = actualSha256.trim().lowercase()
        if (!SHA256_HEX.matches(exp) || !SHA256_HEX.matches(act)) return false
        return MessageDigest.isEqual(exp.toByteArray(Charsets.US_ASCII), act.toByteArray(Charsets.US_ASCII))
    }
}
