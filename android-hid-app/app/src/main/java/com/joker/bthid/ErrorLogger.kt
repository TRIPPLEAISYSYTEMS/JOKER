package com.joker.bthid

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

object ErrorLogger {

    data class Entry(
        val timeMs: Long,
        val category: String,
        val title: String,
        val reason: String,
        val fixHint: String
    ) {
        fun formattedTime(): String {
            val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            return fmt.format(Date(timeMs))
        }

        fun toDisplayLine(): String {
            val base = "[${formattedTime()}] [$category] $title\nReason: $reason"
            return if (fixHint.isNotBlank()) "$base\nFix: $fixHint" else base
        }
    }

    const val ERROR_CHANNEL_ID = "joker_error_alerts"
    private const val PREF_KEY = "error_log_history_v1"
    private const val MAX_ENTRIES = 40
    private val nextNotifId = AtomicInteger(2000)

    private val lock = Any()
    private var changeListener: ((List<Entry>) -> Unit)? = null
    private var lastDedupKey: String = ""
    private var lastDedupMs: Long = 0L

    fun setListener(listener: ((List<Entry>) -> Unit)?) {
        changeListener = listener
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(ERROR_CHANNEL_ID)
            if (existing == null) {
                val ch = NotificationChannel(
                    ERROR_CHANNEL_ID,
                    "Joker Error Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Explains Bluetooth, pairing, HID, and file replay errors in Notification Center."
                    enableVibration(true)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Logs an error persistently, writes to Logcat, notifies any open UI listener,
     * and posts a high-priority expandable alert to Android Notification Center.
     */
    fun report(
        context: Context,
        category: String,
        title: String,
        reason: String,
        fixHint: String = "",
        notifyUser: Boolean = true,
        dedupWindowMs: Long = 3500L
    ) {
        val now = System.currentTimeMillis()
        val dedupKey = "$category|$title|$reason"
        synchronized(lock) {
            if (dedupKey == lastDedupKey && (now - lastDedupMs) < dedupWindowMs) {
                return
            }
            lastDedupKey = dedupKey
            lastDedupMs = now
        }

        val entry = Entry(now, category, title, reason, fixHint)
        Log.e("JokerBT", "[${entry.category}] ${entry.title} | Reason: ${entry.reason} | Fix: ${entry.fixHint}")

        val updated = appendToPrefs(context.applicationContext, entry)
        changeListener?.invoke(updated)

        if (notifyUser) {
            postNotification(context.applicationContext, entry)
        }
    }

    private fun postNotification(context: Context, entry: Entry) {
        if (!hasNotificationPermission(context)) {
            Log.w("JokerBT", "POST_NOTIFICATIONS not granted — error logged in-app only: ${entry.title}")
            return
        }
        try {
            ensureChannel(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_tab", "settings")
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val pendingIntent = PendingIntent.getActivity(context, 0, openIntent, pendingFlags)

            val fullText = buildString {
                append("Reason: ")
                append(entry.reason)
                if (entry.fixHint.isNotBlank()) {
                    append("\nFix: ")
                    append(entry.fixHint)
                }
            }

            val notif = NotificationCompat.Builder(context, ERROR_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("Joker Error: ${entry.title}")
                .setContentText(entry.reason)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .setBigContentTitle("[${entry.category}] ${entry.title}")
                        .bigText(fullText)
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val id = 2000 + (nextNotifId.getAndIncrement() % 12)
            nm.notify(id, notif)
        } catch (t: Throwable) {
            Log.e("JokerBT", "Failed to post error notification: ${t.message}")
        }
    }

    fun loadAll(context: Context): List<Entry> {
        synchronized(lock) {
            val prefs = context.getSharedPreferences("joker_bt_prefs", Context.MODE_PRIVATE)
            val raw = prefs.getString(PREF_KEY, null) ?: return emptyList()
            return try {
                val arr = JSONArray(raw)
                val out = ArrayList<Entry>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    out.add(
                        Entry(
                            timeMs = o.optLong("timeMs", 0L),
                            category = o.optString("category", "ERROR"),
                            title = o.optString("title", "Error"),
                            reason = o.optString("reason", ""),
                            fixHint = o.optString("fixHint", "")
                        )
                    )
                }
                out
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    private fun appendToPrefs(context: Context, entry: Entry): List<Entry> {
        synchronized(lock) {
            val current = loadAll(context).toMutableList()
            current.add(0, entry)
            while (current.size > MAX_ENTRIES) {
                current.removeAt(current.lastIndex)
            }
            val arr = JSONArray()
            for (item in current) {
                val o = JSONObject()
                o.put("timeMs", item.timeMs)
                o.put("category", item.category)
                o.put("title", item.title)
                o.put("reason", item.reason)
                o.put("fixHint", item.fixHint)
                arr.put(o)
            }
            context.getSharedPreferences("joker_bt_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_KEY, arr.toString())
                .apply()
            return current
        }
    }

    fun clearAll(context: Context) {
        synchronized(lock) {
            context.getSharedPreferences("joker_bt_prefs", Context.MODE_PRIVATE)
                .edit()
                .remove(PREF_KEY)
                .apply()
        }
        changeListener?.invoke(emptyList())
    }

    fun formatExport(entries: List<Entry>): String {
        if (entries.isEmpty()) return "Joker BT Error Log — no errors recorded."
        return "Joker BT Error Log (${entries.size} entries)\n\n" +
            entries.joinToString("\n\n") { it.toDisplayLine() }
    }
}
