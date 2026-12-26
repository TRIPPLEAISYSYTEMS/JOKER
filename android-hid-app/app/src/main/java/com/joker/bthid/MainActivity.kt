package com.joker.bthid

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

    enum class AppTab(val glyph: String, val label: String) {
        HOME("▶", "Home"),
        REPLAY("⤒", "Replay"),
        SCRIPTS("≡", "Scripts"),
        REMOTE("⊞", "Remote"),
        SETTINGS("⚙", "Settings")
    }

    enum class AccentTheme(
        val id: String,
        val label: String,
        val primaryHex: String,
        val secondaryHex: String,
        val highlightHex: String
    ) {
        JOKER("joker", "Joker", "#8B5CF6", "#06B6D4", "#EC4899"),
        CYAN("cyan", "Cyan", "#06B6D4", "#6366F1", "#10B981"),
        CRIMSON("crimson", "Crimson", "#E11D48", "#F59E0B", "#8B5CF6"),
        EMERALD("emerald", "Emerald", "#10B981", "#14B8A6", "#06B6D4");

        companion object {
            fun fromId(id: String?): AccentTheme = entries.firstOrNull { it.id == id } ?: JOKER
        }
    }

    private data class Palette(
        val bg: Int,
        val card: Int,
        val surface: Int,
        val border: Int,
        val text: Int,
        val muted: Int,
        val accent: Int,
        val secondary: Int,
        val highlight: Int,
        val accentText: Int,
        val codeBg: Int,
        val danger: Int,
        val dangerBorder: Int,
        val ok: Int,
        val warn: Int
    )

    private var hidService: JokerHidService? = null
    private var bound = false
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // App chrome & theme state
    private var activeTab: AppTab = AppTab.HOME
    private var isDarkMode: Boolean = true
    private var accentTheme: AccentTheme = AccentTheme.JOKER
    private var deckWallpaperEnabled: Boolean = true
    private var deckWallpaperPreview: Boolean = false
    private var deckDismissedForRun: Boolean = false
    private var deckIdleTimeoutSec: Int = 10
    private var deckIdleActive: Boolean = false
    private var isActivityResumed: Boolean = false
    private var lastUserInteractionMs: Long = System.currentTimeMillis()
    private val deckIdleHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val deckIdleRunnable = Runnable {
        if (isActivityResumed && deckWallpaperEnabled && !deckIdleActive &&
            deckWallpaperView?.isShowingOrFalling() != true
        ) {
            deckIdleActive = true
            deckDismissedForRun = false
            syncDeckWallpaperState()
        }
    }
    private var keepScreenAwake: Boolean = true
    private var askSafeTargetCheck: Boolean = true
    private var lastStatusMessage: String = "Initializing Bluetooth..."
    private var lastDiagnosticsText: String = "Waiting for Bluetooth HID events..."
    private var scrollToBtOnSettings: Boolean = false

    // Workflows & simulator state
    private var homeSubTab: String = "single" // "single" | "queue"
    private var workflows: List<WorkflowStore.PreferredWorkflow> = WorkflowStore.DEFAULTS
    private var workflowQueue: MutableList<WorkflowStore.QueueItem> = ArrayList()
    private var queueSettings: WorkflowStore.QueueSettings = WorkflowStore.QueueSettings()
    private var completionConfig: WorkflowStore.CompletionConfig = WorkflowStore.CompletionConfig()
    private var queueRunning: Boolean = false
    private var activeQueueIndex: Int = -1
    private var activeQueueRound: Int = 1
    private var queueDisplayLimit: Int = 30
    private var queuePickerSource: String = "catalog" // "catalog" | "presets" | "scripts"
    private var queueCatalogCategory: String = "all"
    private var queueCatalogQuery: String = ""
    private var queueCatalogLimit: Int = 25
    private var homeCatalogCategory: String = "all"
    private var homeCatalogQuery: String = ""
    private var homeCatalogLimit: Int = 20
    private var lastQueueStatus: String = "Load any presets, 1,000 catalog items, or complex scripts and hit Start Queue."
    private var queueStatusView: TextView? = null
    private var activeWorkflowId: String = "wf-excel"
    private var simMode: String = "excel"
    private var simIntervalMin: Int = 6
    private var simIntervalMax: Int = 18
    private var simDurationMin: Int = 0
    private var simScrollBack: Boolean = true
    private var simDeadZoneResting: Boolean = true
    private var simSafeShortcuts: Boolean = false
    private var simWorkHours: Boolean = false
    private var typingWpm: Int = 48
    private var simulateTypos: Boolean = false
    private var typoRatioPct: Int = 4
    private var caseJumbleEnabled: Boolean = false
    private var caseJumbleRatioPct: Int = 8
    private var lastSimStatus: String = "Ready — tap a workflow and hit Start."

    // Timer & battery
    private var workflowStartMs: Long = 0L
    private var timerJob: Job? = null
    private var batteryPct: Int = 100
    private var batteryCharging: Boolean = false
    private var batteryReceiverRegistered: Boolean = false
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            if (level >= 0 && scale > 0) {
                batteryPct = (level * 100) / scale
            }
            batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            updateTopTelemetry()
        }
    }

    // Replay state
    private var parsedFile: FileReplayEngine.ParsedFile? = FileReplayEngine.SAMPLE_EXCEL
    private var selectedSheetName: String = "Orders"
    private var replayColumnMode: Boolean = false
    private var replayCountdownSec: Int = 5
    private var replayProgressPct: Int = 0
    private var lastReplayStatus: String = "Ready — place cursor on A1 in Excel during countdown."

    // Scripts state
    private var scriptsSubTab: String = "catalog" // "catalog" | "templates"
    private var catalogCategory: String = "all"
    private var catalogQuery: String = ""
    private var catalogLimit: Int = 25
    private var wrapPsForCmd: Boolean = false
    private var scriptCategoryFilter: String = "all"
    private var selectedScriptId: String = "excel-live-edit"
    private val scriptVarOverrides: MutableMap<String, MutableMap<String, String>> = HashMap()
    private var lastScriptStatus: String = "Choose any command, formula, mouse move, or test."

    // Remote state
    private var dragLocked: Boolean = false
    private var activeMods: Int = 0
    private var liveTypingMode: Boolean = false
    private var lastPadX = 0f
    private var lastPadY = 0f
    private var padDownTime = 0L
    private var padMoved = 0f

    // Bluetooth state
    private var selectedDeviceAddress: String? = null

    // Dynamic view refs
    private var btBadgeView: TextView? = null
    private var telemetryView: TextView? = null
    private var headerPanicBtn: Button? = null
    private var simStatusView: TextView? = null
    private var pauseBtnRef: Button? = null
    private var replayStatusView: TextView? = null
    private var replayProgressBar: ProgressBar? = null
    private var scriptStatusView: TextView? = null
    private var diagnosticsView: TextView? = null
    private var deviceListContainer: LinearLayout? = null
    private var selectedTargetView: TextView? = null
    private var btSectionAnchor: View? = null
    private var errorLogView: TextView? = null
    private var contentContainer: LinearLayout? = null
    private var navGlyphs: MutableMap<AppTab, TextView> = HashMap()
    private var navLabels: MutableMap<AppTab, TextView> = HashMap()
    private var navIndicators: MutableMap<AppTab, View> = HashMap()
    private var rootScroll: ScrollView? = null
    private var lastRenderedViewKey: String = ""
    private var deckWallpaperView: DeckShuffleWallpaperView? = null

    // Online GitHub Pages updates & add-ons state
    private var updateCheckBusy: Boolean = false
    private var lastUpdateResult: GitHubPagesClient.UpdateResult? = null
    private var lastUpdateStatusText: String = "Tap Check Updates to connect to GitHub Pages over HTTPS."
    private var addonCatalogBusy: Boolean = false
    private var remoteAddons: List<GitHubPagesClient.AddonSummary> = emptyList()
    private var lastAddonStatusText: String = "Browse pure-terminal add-on packs hosted on GitHub Pages."
    private var apkVerifyBusy: Boolean = false
    private var lastApkVerifyText: String = ""
    private var lastApkVerifyOk: Boolean? = null

    // Optional HTTPS read-only PC status bridge state (never mocked)
    private var pcStatusBusy: Boolean = false
    private var lastPcStatus: PcStatusClient.Snapshot? = null
    private var lastPcStatusNote: String = "Bluetooth HID is one-way. Tap Run Safe Readout on PC or add an optional HTTPS status bridge."

    private val prefs by lazy { getSharedPreferences("joker_bt_prefs", Context.MODE_PRIVATE) }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val deniedBt = results.entries.filter {
            it.key.startsWith("android.permission.BLUETOOTH_") && !it.value
        }.map { it.key.substringAfterLast('.') }
        if (deniedBt.isNotEmpty()) {
            ErrorLogger.report(
                this,
                "PERMISSION",
                "Bluetooth permission denied",
                "Missing permission(s): ${deniedBt.joinToString(", ")}. Paired PCs and HID cannot connect.",
                "Open Android App Info -> Permissions -> Nearby devices -> Allow."
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            results[Manifest.permission.POST_NOTIFICATIONS] == false
        ) {
            Toast.makeText(
                this,
                "Enable Notifications to see BT error alerts in Notification Center",
                Toast.LENGTH_LONG
            ).show()
        }
        if (hasBluetoothConnectPermission()) {
            startAndBindHidService()
        }
        refreshPairedDevicesUi()
    }

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            loadUploadedFileOnPhone(uri)
        }
    }

    private val apkVerifyLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            verifyDownloadedApk(uri)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            hidService = (service as JokerHidService.LocalBinder).getService()
            bound = true
            hidService?.setStatusListener { msg, _ ->
                runOnUiThread {
                    lastStatusMessage = msg
                    updateHeaderBtBadge()
                    if (activeTab == AppTab.SETTINGS) refreshPairedDevicesUi()
                }
            }
            hidService?.setLogListener { logText ->
                runOnUiThread {
                    lastDiagnosticsText = logText
                    diagnosticsView?.text = logText
                }
            }
            hidService?.setRunStateListener { snap ->
                runOnUiThread {
                    val idxChanged = snap.activeQueueIndex != activeQueueIndex || snap.activeQueueRound != activeQueueRound
                    val runChanged = snap.queueRunning != queueRunning
                    queueRunning = snap.queueRunning
                    activeQueueIndex = snap.activeQueueIndex
                    activeQueueRound = snap.activeQueueRound
                    workflowStartMs = snap.workflowStartMs
                    when (snap.kind) {
                        "single" -> {
                            lastSimStatus = snap.statusText
                            simStatusView?.text = snap.statusText
                        }
                        "queue" -> {
                            lastQueueStatus = snap.statusText
                            queueStatusView?.text = snap.statusText
                        }
                        "catalog" -> {
                            lastSimStatus = snap.statusText
                            lastScriptStatus = snap.statusText
                            simStatusView?.text = snap.statusText
                            scriptStatusView?.text = snap.statusText
                        }
                        "script" -> {
                            lastSimStatus = snap.statusText
                            lastScriptStatus = snap.statusText
                            simStatusView?.text = snap.statusText
                            scriptStatusView?.text = snap.statusText
                        }
                        "replay" -> {
                            lastReplayStatus = snap.statusText
                            replayStatusView?.text = snap.statusText
                            Regex("(\\d+)%").find(snap.statusText)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { pct ->
                                replayProgressPct = pct
                                replayProgressBar?.progress = pct
                            }
                            if (snap.statusText.startsWith("Done!")) {
                                replayProgressPct = 100
                                replayProgressBar?.progress = 100
                            }
                        }
                    }
                    pauseBtnRef?.text = if (snap.paused) "Resume" else "Pause"
                    if (snap.running && timerJob?.isActive != true) {
                        startWorkflowTimer()
                    }
                    if ((idxChanged || runChanged) && activeTab == AppTab.HOME && homeSubTab == "queue") {
                        renderActiveTab()
                    }
                    updateTopTelemetry()
                }
            }
            hidService?.ensureHidInitialized()
            updateHeaderBtBadge()
            updateTopTelemetry()
            if (activeTab == AppTab.SETTINGS) refreshPairedDevicesUi()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            bound = false
            hidService = null
            updateHeaderBtBadge()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ErrorLogger.ensureChannel(this)
        ErrorLogger.setListener { entries ->
            runOnUiThread {
                errorLogView?.text = ErrorLogger.formatExport(entries)
            }
        }
        if (intent?.getStringExtra("open_tab") == "settings") {
            activeTab = AppTab.SETTINGS
            scrollToBtOnSettings = true
        }
        loadPreferences()
        applyScreenWakeLock()
        rebuildShell()
        requestBluetoothPermissions()
        maybeShowOnboarding()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getStringExtra("open_tab") == "settings") {
            activeTab = AppTab.SETTINGS
            scrollToBtOnSettings = true
            renderActiveTab()
        }
    }

    private fun loadPreferences() {
        selectedDeviceAddress = prefs.getString("selected_bt_address", null)
        isDarkMode = prefs.getBoolean("dark_mode", true)
        accentTheme = AccentTheme.fromId(prefs.getString("accent_theme", AccentTheme.JOKER.id))
        deckWallpaperEnabled = prefs.getBoolean("deck_wallpaper_enabled", true)
        deckIdleTimeoutSec = prefs.getInt("deck_idle_timeout_sec", 10).coerceIn(5, 600)
        keepScreenAwake = prefs.getBoolean("keep_screen_awake", true)
        askSafeTargetCheck = prefs.getBoolean("ask_safe_target", true)
        typingWpm = prefs.getInt("default_wpm", 48).coerceIn(22, 110)
        simIntervalMin = prefs.getInt("default_int_min", 6)
        simIntervalMax = prefs.getInt("default_int_max", 18)
        simDurationMin = prefs.getInt("default_duration", 0)
        simulateTypos = prefs.getBoolean("default_typos", false)
        typoRatioPct = prefs.getInt("default_typo_ratio", 4).coerceIn(0, 30)
        caseJumbleEnabled = prefs.getBoolean("default_case_jumble", false)
        caseJumbleRatioPct = prefs.getInt("default_case_jumble_ratio", 8).coerceIn(0, 40)
        simScrollBack = prefs.getBoolean("default_scroll", true)
        simDeadZoneResting = prefs.getBoolean("default_deadzone", true)
        simSafeShortcuts = prefs.getBoolean("default_shortcuts", false)
        simWorkHours = prefs.getBoolean("default_workhours", false)
        workflows = WorkflowStore.loadAll(this)
        workflowQueue = WorkflowStore.loadQueue(this).toMutableList()
        queueSettings = WorkflowStore.loadQueueSettings(this)
        completionConfig = WorkflowStore.loadCompletionConfig(this)
        val savedWfId = prefs.getString("active_workflow_id", null)
        val chosen = workflows.firstOrNull { it.id == savedWfId } ?: workflows.first()
        activeWorkflowId = chosen.id
        applyWorkflowFields(chosen, save = false)
    }

    private fun saveDefaultSimPrefs() {
        prefs.edit()
            .putInt("default_wpm", typingWpm)
            .putInt("default_int_min", simIntervalMin)
            .putInt("default_int_max", simIntervalMax)
            .putInt("default_duration", simDurationMin)
            .putBoolean("default_typos", simulateTypos)
            .putInt("default_typo_ratio", typoRatioPct.coerceIn(0, 30))
            .putBoolean("default_case_jumble", caseJumbleEnabled)
            .putInt("default_case_jumble_ratio", caseJumbleRatioPct.coerceIn(0, 40))
            .putBoolean("default_scroll", simScrollBack)
            .putBoolean("default_deadzone", simDeadZoneResting)
            .putBoolean("default_shortcuts", simSafeShortcuts)
            .putBoolean("default_workhours", simWorkHours)
            .apply()
    }

    private fun applyWorkflowFields(wf: WorkflowStore.PreferredWorkflow, save: Boolean = true) {
        activeWorkflowId = wf.id
        simMode = wf.mode
        simIntervalMin = wf.intervalMinSec
        simIntervalMax = wf.intervalMaxSec
        simDurationMin = wf.durationMinutes
        typingWpm = wf.typingWpm
        simulateTypos = wf.simulateTypos
        typoRatioPct = wf.typoRatioPct.coerceIn(0, 30)
        caseJumbleEnabled = wf.caseJumbleEnabled
        caseJumbleRatioPct = wf.caseJumbleRatioPct.coerceIn(0, 40)
        simScrollBack = wf.scrollBack
        simDeadZoneResting = wf.deadZoneResting
        simSafeShortcuts = wf.safeShortcuts
        simWorkHours = wf.workHoursEnabled
        if (save) {
            prefs.edit().putString("active_workflow_id", wf.id).apply()
            saveDefaultSimPrefs()
        }
    }

    private fun activeWorkflow(): WorkflowStore.PreferredWorkflow =
        workflows.firstOrNull { it.id == activeWorkflowId } ?: workflows.first()

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        if (!batteryReceiverRegistered) {
            try {
                registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                batteryReceiverRegistered = true
            } catch (_: Throwable) {
            }
        }
        hidService?.ensureHidInitialized()
        if (hidService?.isWorkflowRunning() == true && timerJob?.isActive != true) {
            startWorkflowTimer()
        }
        updateTopTelemetry()
        updateHeaderBtBadge()
        if (activeTab == AppTab.SETTINGS) refreshPairedDevicesUi()
        resetDeckIdleTimer()
    }

    override fun onPause() {
        isActivityResumed = false
        cancelDeckIdleTimer()
        deckIdleActive = false
        if (batteryReceiverRegistered) {
            try {
                unregisterReceiver(batteryReceiver)
            } catch (_: Throwable) {
            }
            batteryReceiverRegistered = false
        }
        deckWallpaperView?.setActiveState(active = false, paused = true, dark = isDarkMode)
        super.onPause()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev != null) {
            lastUserInteractionMs = System.currentTimeMillis()
            val action = ev.actionMasked
            if (deckWallpaperView?.isShowingOrFalling() != true &&
                (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)
            ) {
                resetDeckIdleTimer()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun resetDeckIdleTimer() {
        deckIdleHandler.removeCallbacks(deckIdleRunnable)
        lastUserInteractionMs = System.currentTimeMillis()
        if (isActivityResumed && deckWallpaperEnabled && !deckWallpaperPreview &&
            deckWallpaperView?.isShowingOrFalling() != true
        ) {
            deckIdleHandler.postDelayed(deckIdleRunnable, deckIdleTimeoutSec.coerceIn(5, 600) * 1000L)
        }
    }

    private fun cancelDeckIdleTimer() {
        deckIdleHandler.removeCallbacks(deckIdleRunnable)
    }

    override fun onDestroy() {
        cancelDeckIdleTimer()
        ErrorLogger.setListener(null)
        // Do NOT cancel JokerHidService's running workflow — let Joker keep running in the background!
        hidService?.setRunStateListener(null)
        timerJob?.cancel()
        scope.cancel()
        if (bound) {
            unbindService(connection)
            bound = false
        }
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun safeColor(hex: String, fallback: Int): Int = try {
        Color.parseColor(hex)
    } catch (_: Throwable) {
        fallback
    }

    private fun palette(): Palette {
        val pri = Color.parseColor(accentTheme.primaryHex)
        val sec = Color.parseColor(accentTheme.secondaryHex)
        val hi = Color.parseColor(accentTheme.highlightHex)
        return if (isDarkMode) {
            Palette(
                bg = Color.parseColor("#0A0E1A"),
                card = Color.parseColor("#131A2D"),
                surface = Color.parseColor("#1B243B"),
                border = Color.parseColor("#2A3552"),
                text = Color.parseColor("#F8FAFC"),
                muted = Color.parseColor("#94A3B8"),
                accent = pri,
                secondary = sec,
                highlight = hi,
                accentText = sec,
                codeBg = Color.parseColor("#070B14"),
                danger = Color.parseColor("#BE123C"),
                dangerBorder = Color.parseColor("#FB7185"),
                ok = Color.parseColor("#10B981"),
                warn = Color.parseColor("#F59E0B")
            )
        } else {
            Palette(
                bg = Color.parseColor("#F3F5FB"),
                card = Color.parseColor("#FFFFFF"),
                surface = Color.parseColor("#E9EEF8"),
                border = Color.parseColor("#D1D9EA"),
                text = Color.parseColor("#0F172A"),
                muted = Color.parseColor("#475569"),
                accent = pri,
                secondary = sec,
                highlight = hi,
                accentText = pri,
                codeBg = Color.parseColor("#0F172A"),
                danger = Color.parseColor("#BE123C"),
                dangerBorder = Color.parseColor("#E11D48"),
                ok = Color.parseColor("#059669"),
                warn = Color.parseColor("#D97706")
            )
        }
    }

    private fun rounded(color: Int, stroke: Int = Color.TRANSPARENT, radius: Float = 28f, strokeWidth: Int = 2): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (stroke != Color.TRANSPARENT) setStroke(strokeWidth, stroke)
        }

    private fun gradientCard(startColor: Int, endColor: Int, radius: Float = 36f): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(startColor, endColor)).apply {
            cornerRadius = radius
        }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun makeBtn(
        label: String,
        bgColor: Int,
        textColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        radius: Float = 24f,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 12.5f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(textColor)
        background = rounded(bgColor, strokeColor, radius)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        minHeight = dp(44)
        minimumHeight = dp(44)
        setOnClickListener { onClick() }
    }

    private fun makeCard(p: Palette): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(withAlpha(p.card, 232), p.border, 32f, 2)
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun cardMargin(bottomDp: Int = 14): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(bottomDp)
        }

    private fun sectionHeader(title: String, subtitle: String, color: Int, p: Palette): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(10))
            val titleRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val dot = View(this@MainActivity).apply {
                background = rounded(color, Color.TRANSPARENT, 99f)
            }
            titleRow.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) })
            titleRow.addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.text)
            })
            addView(titleRow)
            if (subtitle.isNotBlank()) {
                addView(TextView(this@MainActivity).apply {
                    text = subtitle
                    textSize = 12f
                    setTextColor(p.muted)
                    setPadding(dp(18), dp(2), 0, 0)
                })
            }
        }

    private fun startWorkflowTimer() {
        if (workflowStartMs <= 0L) {
            workflowStartMs = hidService?.getRunSnapshot()?.workflowStartMs?.takeIf { it > 0L }
                ?: System.currentTimeMillis()
        }
        timerJob?.cancel()
        timerJob = scope.launch {
            while (hidService?.isWorkflowRunning() == true) {
                updateTopTelemetry()
                delay(1000L)
            }
            updateTopTelemetry()
        }
        updateTopTelemetry()
    }

    private fun panicStopAll() {
        timerJob?.cancel()
        timerJob = null
        hidService?.panicStop()
        if (dragLocked) {
            dragLocked = false
            hidService?.sendMouseReport(0, 0, 0, 0)
        }
        workflowStartMs = 0L
        queueRunning = false
        activeQueueIndex = -1
        deckDismissedForRun = false
        deckWallpaperPreview = false
        deckIdleActive = false
        resetDeckIdleTimer()
        lastSimStatus = "Stopped — all Bluetooth input halted."
        lastQueueStatus = "Queue stopped."
        lastReplayStatus = "Stopped."
        lastScriptStatus = "Stopped."
        simStatusView?.text = lastSimStatus
        queueStatusView?.text = lastQueueStatus
        replayStatusView?.text = lastReplayStatus
        scriptStatusView?.text = lastScriptStatus
        pauseBtnRef?.text = "Pause"
        updateTopTelemetry()
    }

    private fun updateHeaderBtBadge() {
        val tv = btBadgeView ?: return
        val p = palette()
        val connected = hidService?.isConnected() == true
        tv.text = when {
            connected -> "PC Connected"
            lastStatusMessage.contains("Connecting", true) -> "Connecting..."
            else -> "BT: Tap to setup"
        }
        tv.setTextColor(if (connected) p.ok else p.warn)
    }

    private fun updateTopTelemetry() {
        val tv = telemetryView ?: return
        val p = palette()
        val running = hidService?.isWorkflowRunning() == true
        val paused = hidService?.isPaused() == true
        val startMs = if (workflowStartMs > 0L) workflowStartMs else hidService?.getRunSnapshot()?.workflowStartMs ?: 0L
        val elapsedStr = if (running && startMs > 0L) {
            val sec = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
            String.format(" · %02d:%02d%s", sec / 60L, sec % 60L, if (paused) " PAUSED" else "")
        } else {
            ""
        }
        val lowBat = batteryPct < 25 && !batteryCharging
        val chg = if (batteryCharging) "+" else ""
        tv.text = "${batteryPct}%$chg${if (lowBat) " LOW" else ""}$elapsedStr"
        tv.setTextColor(if (lowBat) p.warn else p.muted)
        headerPanicBtn?.visibility = if (running) View.VISIBLE else View.GONE
        syncDeckWallpaperState()
    }

    private fun syncDeckWallpaperState() {
        val paused = hidService?.isPaused() == true
        val running = hidService?.isWorkflowRunning() == true
        val shouldShow = deckWallpaperEnabled && (deckWallpaperPreview || (deckIdleActive && !deckDismissedForRun))
        deckWallpaperView?.setActiveState(
            active = shouldShow,
            paused = paused && running && !deckWallpaperPreview && !deckIdleActive,
            dark = isDarkMode
        )
    }

    private fun confirmSafeTargetAndRun(
        routineName: String,
        isContinuousSingleRun: Boolean = false,
        onConfirmed: (WorkflowStore.CompletionConfig, Int?) -> Unit
    ) {
        val p = palette()
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        scroll.addView(layout)

        val check1 = CheckBox(this).apply {
            text = "Safe PC window is focused (not a delete dialog)"
            textSize = 13f
            isChecked = !askSafeTargetCheck
        }
        val check2 = CheckBox(this).apply {
            text = "Ready to run (I can tap STOP in the top bar anytime)"
            textSize = 13f
            isChecked = !askSafeTargetCheck
        }
        if (askSafeTargetCheck) {
            layout.addView(check1)
            layout.addView(check2)
        }

        // Post-completion option picker (always available when starting a workflow)
        layout.addView(TextView(this).apply {
            text = "After everything finishes (optional)"
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.accentText)
            setPadding(0, if (askSafeTargetCheck) dp(12) else dp(2), 0, dp(4))
        })
        layout.addView(TextView(this).apply {
            text = "Tick one if you want your PC to run a command, sleep, hibernate, or shut down automatically once all workflows finish."
            textSize = 11.5f
            setTextColor(p.muted)
            setPadding(0, 0, 0, dp(6))
        })

        var chosenAction = completionConfig.action
        val cbCmd = CheckBox(this).apply {
            text = "Run a custom PC command (Win+R)"
            textSize = 12.5f
            isChecked = chosenAction == WorkflowStore.CompletionAction.COMMAND
        }
        val cmdInput = EditText(this).apply {
            hint = "e.g. notepad  or  powershell -File C:\\report.ps1"
            setText(completionConfig.customCommand)
            textSize = 12f
            isSingleLine = true
            background = rounded(p.surface, p.border, 14f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = if (cbCmd.isChecked) View.VISIBLE else View.GONE
        }
        val cbSleep = CheckBox(this).apply {
            text = "Put PC to Sleep"
            textSize = 12.5f
            isChecked = chosenAction == WorkflowStore.CompletionAction.SLEEP
        }
        val cbHibernate = CheckBox(this).apply {
            text = "Hibernate PC"
            textSize = 12.5f
            isChecked = chosenAction == WorkflowStore.CompletionAction.HIBERNATE
        }
        val cbShutdown = CheckBox(this).apply {
            text = "Shut down PC (15s safety delay)"
            textSize = 12.5f
            isChecked = chosenAction == WorkflowStore.CompletionAction.SHUTDOWN
        }

        val continuousHintTv = TextView(this).apply {
            text = "Continuous workflow runs until stopped — pick a finish timer below if you want the post-run action to trigger."
            textSize = 11f
            setTextColor(p.warn)
            setPadding(0, dp(6), 0, dp(4))
            visibility = if (isContinuousSingleRun && chosenAction != WorkflowStore.CompletionAction.NONE) View.VISIBLE else View.GONE
        }
        val cbAuto30m = CheckBox(this).apply {
            text = "Auto-stop after 30 min so finish action runs"
            textSize = 12f
            isChecked = true
            visibility = if (isContinuousSingleRun && chosenAction != WorkflowStore.CompletionAction.NONE) View.VISIBLE else View.GONE
        }

        var syncingChecks = false
        fun selectAction(target: WorkflowStore.CompletionAction, checked: Boolean) {
            if (syncingChecks) return
            syncingChecks = true
            chosenAction = if (checked) target else WorkflowStore.CompletionAction.NONE
            cbCmd.isChecked = chosenAction == WorkflowStore.CompletionAction.COMMAND
            cbSleep.isChecked = chosenAction == WorkflowStore.CompletionAction.SLEEP
            cbHibernate.isChecked = chosenAction == WorkflowStore.CompletionAction.HIBERNATE
            cbShutdown.isChecked = chosenAction == WorkflowStore.CompletionAction.SHUTDOWN
            cmdInput.visibility = if (chosenAction == WorkflowStore.CompletionAction.COMMAND) View.VISIBLE else View.GONE
            val showContWarn = isContinuousSingleRun && chosenAction != WorkflowStore.CompletionAction.NONE
            continuousHintTv.visibility = if (showContWarn) View.VISIBLE else View.GONE
            cbAuto30m.visibility = if (showContWarn) View.VISIBLE else View.GONE
            syncingChecks = false
        }

        cbCmd.setOnCheckedChangeListener { _, b -> selectAction(WorkflowStore.CompletionAction.COMMAND, b) }
        cbSleep.setOnCheckedChangeListener { _, b -> selectAction(WorkflowStore.CompletionAction.SLEEP, b) }
        cbHibernate.setOnCheckedChangeListener { _, b -> selectAction(WorkflowStore.CompletionAction.HIBERNATE, b) }
        cbShutdown.setOnCheckedChangeListener { _, b -> selectAction(WorkflowStore.CompletionAction.SHUTDOWN, b) }

        layout.addView(cbCmd)
        layout.addView(cmdInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(4)
        })
        layout.addView(cbSleep)
        layout.addView(cbHibernate)
        layout.addView(cbShutdown)
        layout.addView(continuousHintTv)
        layout.addView(cbAuto30m)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Start Workflow — $routineName")
            .setView(scroll)
            .setPositiveButton("Start Now", null)
            .setNegativeButton("Cancel", null)
            .create()

        dialog.setOnShowListener {
            val startBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            startBtn.isEnabled = !askSafeTargetCheck || (check1.isChecked && check2.isChecked)
            val listener = { _: View, _: Boolean ->
                startBtn.isEnabled = !askSafeTargetCheck || (check1.isChecked && check2.isChecked)
            }
            check1.setOnCheckedChangeListener { v, b -> listener(v, b) }
            check2.setOnCheckedChangeListener { v, b -> listener(v, b) }
            startBtn.setOnClickListener {
                val cmdText = cmdInput.text?.toString()?.trim().orEmpty()
                if (chosenAction == WorkflowStore.CompletionAction.COMMAND) {
                    if (cmdText.isBlank()) {
                        Toast.makeText(this, "Enter the PC command to run when finished", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    val check = ScriptGuardrails.validate(cmdText)
                    if (!check.allowed) {
                        Toast.makeText(this, "Blocked by guardrails: ${check.reason}", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                }
                val cfg = WorkflowStore.CompletionConfig(chosenAction, cmdText)
                completionConfig = cfg
                WorkflowStore.saveCompletionConfig(this, cfg)
                val overrideMins = if (isContinuousSingleRun && chosenAction != WorkflowStore.CompletionAction.NONE && cbAuto30m.isChecked) {
                    30
                } else {
                    null
                }
                dialog.dismiss()
                onConfirmed(cfg, overrideMins)
            }
        }
        dialog.show()
    }

    private fun applyScreenWakeLock() {
        if (keepScreenAwake) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun requestBluetoothPermissions() {
        val requested = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requested.add(Manifest.permission.BLUETOOTH_CONNECT)
            requested.add(Manifest.permission.BLUETOOTH_ADVERTISE)
            requested.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requested.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val needed = requested.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
            return
        }
        startAndBindHidService()
    }

    private fun startAndBindHidService() {
        val intent = Intent(this, JokerHidService::class.java)
        ContextCompat.startForegroundService(this, intent)
        bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    private fun copyText(label: String, value: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(this, "Copied $label", Toast.LENGTH_SHORT).show()
    }

    private fun shareText(title: String, body: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        startActivity(Intent.createChooser(send, "Share $title"))
    }

    private fun openBluetoothSettingsSection() {
        scrollToBtOnSettings = true
        activeTab = AppTab.SETTINGS
        renderActiveTab()
    }

    // ============================== SHELL: COMPACT TOP BAR + BOTTOM NAV ==============================
    private fun rebuildShell() {
        val p = palette()
        navGlyphs.clear()
        navLabels.clear()
        navIndicators.clear()

        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = !isDarkMode
            isAppearanceLightNavigationBars = !isDarkMode
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Card color fills the safe-area behind status bar & bottom navigation bar seamlessly
            setBackgroundColor(p.card)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }

        // Accent rainbow hairline across top edge for vibrant Joker identity
        val stripe = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(p.accent, p.secondary, p.highlight)
            )
        }
        root.addView(stripe, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))

        // Compact 1-row Top Bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(p.card)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            background = rounded(Color.parseColor("#070D17"), withAlpha(p.accent, 140), 22f, 2)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(2), dp(2), dp(2), dp(2))
            setOnClickListener {
                activeTab = AppTab.HOME
                renderActiveTab(resetScroll = true)
            }
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(10) })

        val brandCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { openBluetoothSettingsSection() }
        }
        brandCol.addView(TextView(this).apply {
            text = "Joker"
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        })
        val subRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        btBadgeView = TextView(this).apply {
            text = "BT: Tap to setup"
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.warn)
        }
        subRow.addView(btBadgeView)
        telemetryView = TextView(this).apply {
            text = " · ${batteryPct}%"
            textSize = 11f
            setTextColor(p.muted)
            setPadding(dp(6), 0, 0, 0)
        }
        subRow.addView(telemetryView)
        brandCol.addView(subRow)
        header.addView(brandCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val helpBtn = makeBtn("?", p.surface, p.accentText, p.border, 20f) {
            showOnboardingTutorial()
        }.apply {
            gravity = Gravity.CENTER
            minHeight = dp(36)
            minimumHeight = dp(36)
            minWidth = dp(36)
            minimumWidth = dp(36)
            setPadding(0, 0, 0, 0)
            contentDescription = "Open feature tutorial"
        }
        header.addView(helpBtn, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(8) })

        headerPanicBtn = makeBtn("STOP", p.danger, Color.WHITE, p.dangerBorder, 20f) {
            panicStopAll()
        }.apply {
            minHeight = dp(36)
            minimumHeight = dp(36)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            visibility = if (hidService?.isWorkflowRunning() == true) View.VISIBLE else View.GONE
        }
        header.addView(headerPanicBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(header)
        root.addView(View(this).apply { setBackgroundColor(p.border) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))

        updateHeaderBtBadge()
        updateTopTelemetry()

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(p.bg)
        }
        rootScroll = scroll

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(14), dp(14), dp(14), dp(24))
        }
        contentContainer = body
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Native Fixed Bottom Navigation Bar
        root.addView(View(this).apply { setBackgroundColor(p.border) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(p.card)
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        for (tab in AppTab.entries) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = dp(52)
                setPadding(dp(2), dp(4), dp(2), dp(2))
                setOnClickListener {
                    activeTab = tab
                    renderActiveTab()
                }
            }
            val indicator = View(this).apply {
                background = rounded(Color.TRANSPARENT, Color.TRANSPARENT, 99f)
            }
            item.addView(indicator, LinearLayout.LayoutParams(dp(28), dp(3)).apply { bottomMargin = dp(4) })
            val glyph = TextView(this).apply {
                text = tab.glyph
                textSize = 18f
                gravity = Gravity.CENTER
            }
            val label = TextView(this).apply {
                text = tab.label
                textSize = 10.5f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
            }
            item.addView(glyph)
            item.addView(label)
            navIndicators[tab] = indicator
            navGlyphs[tab] = glyph
            navLabels[tab] = label
            navBar.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(navBar)

        // Outermost FrameLayout so the shuffling card-deck wallpaper sits OVER EVERY ELEMENT
        // (top bar, content, and bottom nav). Tapping anywhere drops the deck and returns cleanly.
        val outerFrame = FrameLayout(this)
        outerFrame.addView(
            root,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        val wallpaper = DeckShuffleWallpaperView(this).apply {
            visibility = View.GONE
            alpha = 0f
            isClickable = true
            isFocusable = true
            onDismissStarted = {
                deckDismissedForRun = true
                deckWallpaperPreview = false
                deckIdleActive = false
                resetDeckIdleTimer()
            }
            onTapDismiss = {
                deckDismissedForRun = true
                deckWallpaperPreview = false
                deckIdleActive = false
                resetDeckIdleTimer()
                syncDeckWallpaperState()
            }
        }
        deckWallpaperView = wallpaper
        outerFrame.addView(
            wallpaper,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        setContentView(outerFrame)
        ViewCompat.requestApplyInsets(root)
        syncDeckWallpaperState()
        renderActiveTab()
    }

    private fun renderActiveTab(resetScroll: Boolean = false) {
        val p = palette()
        val container = contentContainer ?: return
        val scroll = rootScroll
        val viewKey = "${activeTab.name}:$homeSubTab:$scriptsSubTab"
        val shouldResetScroll = resetScroll || viewKey != lastRenderedViewKey
        val savedScrollY = if (shouldResetScroll) 0 else (scroll?.scrollY ?: 0)
        lastRenderedViewKey = viewKey

        container.removeAllViews()

        simStatusView = null
        queueStatusView = null
        pauseBtnRef = null
        replayStatusView = null
        replayProgressBar = null
        scriptStatusView = null
        diagnosticsView = null
        deviceListContainer = null
        selectedTargetView = null
        btSectionAnchor = null
        errorLogView = null

        for (tab in AppTab.entries) {
            val active = tab == activeTab
            val color = if (active) p.accent else p.muted
            navGlyphs[tab]?.setTextColor(color)
            navLabels[tab]?.setTextColor(color)
            navIndicators[tab]?.background = rounded(
                if (active) p.accent else Color.TRANSPARENT,
                Color.TRANSPARENT,
                99f
            )
        }

        when (activeTab) {
            AppTab.HOME -> buildHomeTab(container, p)
            AppTab.REPLAY -> buildReplayTab(container, p)
            AppTab.SCRIPTS -> buildScriptsTab(container, p)
            AppTab.REMOTE -> buildRemoteTab(container, p)
            AppTab.SETTINGS -> buildSettingsTab(container, p)
        }

        if (scrollToBtOnSettings && activeTab == AppTab.SETTINGS) {
            scrollToBtOnSettings = false
            rootScroll?.post {
                val anchor = btSectionAnchor
                if (anchor != null) {
                    rootScroll?.smoothScrollTo(0, anchor.top)
                }
            }
        } else if (shouldResetScroll) {
            rootScroll?.post { rootScroll?.scrollTo(0, 0) }
        } else {
            rootScroll?.post { rootScroll?.scrollTo(0, savedScrollY) }
        }
    }

    // ============================== 1. HOME (SINGLE + 1,000 WORKFLOWS + UNLIMITED QUEUE) ==============================
    private fun buildHomeTab(parent: LinearLayout, p: Palette) {
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val isQueue = homeSubTab == "queue"
        modeRow.addView(
            makeBtn(
                "Single Run",
                if (!isQueue) p.accent else p.card,
                if (!isQueue) Color.WHITE else p.text,
                if (!isQueue) p.accent else p.border,
                22f
            ) {
                if (homeSubTab != "single") {
                    homeSubTab = "single"
                    renderActiveTab()
                }
            }.apply { minHeight = dp(40); minimumHeight = dp(40) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        )
        modeRow.addView(
            makeBtn(
                "Queue (${workflowQueue.size})",
                if (isQueue) p.accent else p.card,
                if (isQueue) Color.WHITE else p.text,
                if (isQueue) p.accent else p.border,
                22f
            ) {
                if (homeSubTab != "queue") {
                    homeSubTab = "queue"
                    renderActiveTab()
                }
            }.apply { minHeight = dp(40); minimumHeight = dp(40) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f)
        )
        parent.addView(modeRow, cardMargin(12))

        if (isQueue) {
            buildQueueSection(parent, p)
            return
        }

        val wf = activeWorkflow()
        val wfColor = safeColor(wf.colorHex, p.accent)
        val running = hidService?.isWorkflowRunning() == true && !queueRunning

        // Vibrant Hero Action Card
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradientCard(wfColor, Color.parseColor(if (isDarkMode) "#1E1B4B" else "#312E81"), 36f)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        hero.addView(TextView(this).apply {
            text = if (running) "ACTIVE SESSION" else "READY TO RUN"
            textSize = 10.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#E2E8F0"))
            letterSpacing = 0.08f
        })
        hero.addView(TextView(this).apply {
            text = wf.name
            textSize = 23f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(2), 0, dp(4))
        })
        val finishNote = if (completionConfig.action != WorkflowStore.CompletionAction.NONE) {
            " · After: ${completionConfig.summary()}"
        } else {
            ""
        }
        hero.addView(TextView(this).apply {
            text = wf.summary() + finishNote
            textSize = 12f
            setTextColor(Color.parseColor("#E2E8F0"))
        })

        val statusTv = TextView(this).apply {
            text = lastSimStatus
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CCFBF1"))
            background = rounded(Color.parseColor("#55000000"), Color.TRANSPARENT, 18f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        simStatusView = statusTv
        hero.addView(statusTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow.addView(
            makeBtn("Start", Color.WHITE, Color.parseColor("#0F172A"), Color.TRANSPARENT, 22f) {
                startActiveWorkflow()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(8) }
        )
        val pauseBtn = makeBtn(
            if (hidService?.isPaused() == true) "Resume" else "Pause",
            Color.parseColor("#44FFFFFF"),
            Color.WHITE,
            Color.parseColor("#66FFFFFF"),
            22f
        ) {
            val svc = hidService ?: return@makeBtn
            val nowPaused = svc.togglePause()
            pauseBtnRef?.text = if (nowPaused) "Resume" else "Pause"
            lastSimStatus = if (nowPaused) "Paused — tap Resume anytime." else "Resumed."
            simStatusView?.text = lastSimStatus
            updateTopTelemetry()
        }
        pauseBtnRef = pauseBtn
        actionRow.addView(
            pauseBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f).apply { marginEnd = dp(8) }
        )
        actionRow.addView(
            makeBtn("Stop", p.danger, Color.WHITE, p.dangerBorder, 22f) {
                panicStopAll()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f)
        )
        hero.addView(actionRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        parent.addView(hero, cardMargin(14))

        // Quick Bluetooth banner when not connected
        if (hidService?.isConnected() != true) {
            val btBanner = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(withAlpha(p.warn, 28), withAlpha(p.warn, 110), 26f, 2)
                setPadding(dp(14), dp(10), dp(12), dp(10))
                setOnClickListener { openBluetoothSettingsSection() }
            }
            val txt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            txt.addView(TextView(this).apply {
                text = "Laptop not connected yet"
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.text)
            })
            txt.addView(TextView(this).apply {
                text = "Tap Connect to pick your paired PC"
                textSize = 11.5f
                setTextColor(p.muted)
            })
            btBanner.addView(txt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            btBanner.addView(makeBtn("Connect", p.warn, Color.parseColor("#0F172A"), Color.TRANSPARENT, 18f) {
                openBluetoothSettingsSection()
            }.apply {
                minHeight = dp(36)
                minimumHeight = dp(36)
                setPadding(dp(12), dp(6), dp(12), dp(6))
            })
            parent.addView(btBanner, cardMargin(14))
        }

        // Preferred Workflows 2-Column Picker
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(8))
        }
        headerRow.addView(TextView(this).apply {
            text = "Preferred Workflows"
            textSize = 15.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(TextView(this).apply {
            text = "+ Edit / Add"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.accent)
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener {
                activeTab = AppTab.SETTINGS
                renderActiveTab()
            }
        })
        parent.addView(headerRow)

        for (chunk in workflows.chunked(2)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { idx, item ->
                val isSelected = item.id == activeWorkflowId
                val itemColor = safeColor(item.colorHex, p.accent)
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = rounded(
                        if (isSelected) withAlpha(itemColor, 36) else p.card,
                        if (isSelected) itemColor else p.border,
                        28f,
                        if (isSelected) 4 else 2
                    )
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                    minimumHeight = dp(86)
                    setOnClickListener {
                        applyWorkflowFields(item, save = true)
                        lastSimStatus = "Selected '${item.name}' — tap Start when ready."
                        renderActiveTab()
                    }
                }
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val dot = View(this).apply {
                    background = rounded(itemColor, Color.TRANSPARENT, 99f)
                }
                top.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) })
                top.addView(TextView(this).apply {
                    text = item.modeLabel()
                    textSize = 10.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(itemColor)
                })
                tile.addView(top)
                tile.addView(TextView(this).apply {
                    text = item.name
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(p.text)
                    setPadding(0, dp(6), 0, dp(2))
                })
                tile.addView(TextView(this).apply {
                    text = "${item.typingWpm} WPM · ${item.intervalMinSec}-${item.intervalMaxSec}s"
                    textSize = 11f
                    setTextColor(p.muted)
                })
                row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (idx == 0 && chunk.size == 2) marginEnd = dp(10)
                })
            }
            if (chunk.size == 1) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            }
            parent.addView(row, cardMargin(10))
        }

        // 1,000 Catalog Workflows + Longer Complex Scripts right inside Workflows
        val allCatalogHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(6))
        }
        allCatalogHdr.addView(TextView(this).apply {
            text = "1,000 Workflows & Complex Scripts"
            textSize = 15.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        allCatalogHdr.addView(TextView(this).apply {
            text = "Open Queue →"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.secondary)
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener {
                homeSubTab = "queue"
                renderActiveTab()
            }
        })
        parent.addView(allCatalogHdr)

        val catCard = makeCard(p)
        val catScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val catRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(8))
        }
        val homeCats = listOf(
            "all" to "All (${CatalogLibrary.countByCategory("all")})",
            "excel" to "Excel (${CatalogLibrary.countByCategory("excel")})",
            "cmd" to "CMD (${CatalogLibrary.countByCategory("cmd")})",
            "powershell" to "PS (${CatalogLibrary.countByCategory("powershell")})",
            "mouse" to "Mouse (${CatalogLibrary.countByCategory("mouse")})",
            "tests" to "Tests (${CatalogLibrary.countByCategory("tests")})",
            "scripts" to "Complex Scripts (${ScriptLibrary.BUILT_IN.size + ScriptLibrary.loadCustomScripts(this).size})"
        )
        for ((key, label) in homeCats) {
            val active = homeCatalogCategory == key
            catRow.addView(
                makeBtn(
                    label,
                    if (active) p.accent else p.surface,
                    if (active) Color.WHITE else p.text,
                    if (active) p.accent else p.border,
                    18f
                ) {
                    homeCatalogCategory = key
                    homeCatalogLimit = 20
                    renderActiveTab()
                }.apply {
                    minHeight = dp(36)
                    minimumHeight = dp(36)
                    setPadding(dp(11), dp(4), dp(11), dp(4))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
            )
        }
        catScroll.addView(catRow)
        catCard.addView(catScroll)

        val searchBox = EditText(this).apply {
            hint = "Search 1,000 workflows & multi-step scripts..."
            setText(homeCatalogQuery)
            setHintTextColor(p.muted)
            setTextColor(p.text)
            textSize = 13f
            isSingleLine = true
            background = rounded(p.surface, p.border, 18f)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        catCard.addView(searchBox)

        val batchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(6))
        }
        val matchCountTv = TextView(this).apply {
            textSize = 11.5f
            setTextColor(p.muted)
        }
        val queueAllBtn = makeBtn("+ Queue Matching", withAlpha(p.secondary, 36), p.text, p.secondary, 16f) {}.apply {
            minHeight = dp(34)
            minimumHeight = dp(34)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        batchRow.addView(matchCountTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            gravity = Gravity.CENTER_VERTICAL
        })
        batchRow.addView(queueAllBtn)
        catCard.addView(batchRow)

        val resultsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        catCard.addView(resultsBox)

        fun rebuildHomeCatalogResults() {
            resultsBox.removeAllViews()
            if (homeCatalogCategory == "scripts") {
                val allScripts = (ScriptLibrary.loadCustomScripts(this) + ScriptLibrary.BUILT_IN).filter { s ->
                    val q = homeCatalogQuery.trim().lowercase()
                    q.isEmpty() || s.title.lowercase().contains(q) || s.summary.lowercase().contains(q) || s.language.lowercase().contains(q)
                }
                matchCountTv.text = "${allScripts.size} multi-step scripts"
                queueAllBtn.text = "+ Queue All (${allScripts.size})"
                queueAllBtn.setOnClickListener {
                    if (allScripts.isEmpty()) return@setOnClickListener
                    val added = allScripts.map { s ->
                        val overrides = scriptVarOverrides[s.id] ?: emptyMap()
                        WorkflowStore.queueItemFromScript(s, ScriptLibrary.resolveCode(s, overrides), 1, typingWpm)
                    }
                    workflowQueue.addAll(added)
                    WorkflowStore.saveQueue(this, workflowQueue)
                    Toast.makeText(this, "Queued ${added.size} complex scripts (${workflowQueue.size} total)", Toast.LENGTH_SHORT).show()
                    homeSubTab = "queue"
                    renderActiveTab()
                }
                val shown = allScripts.take(homeCatalogLimit)
                for (sc in shown) {
                    val resolved = ScriptLibrary.resolveCode(sc, scriptVarOverrides[sc.id] ?: emptyMap())
                    val lines = ScriptLibrary.lineCount(resolved)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = rounded(p.surface, p.border, 18f, 1)
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                    }
                    row.addView(TextView(this).apply {
                        text = "${sc.title} · ${sc.language.uppercase()} (~$lines lines)"
                        textSize = 13f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(p.text)
                    })
                    row.addView(TextView(this).apply {
                        text = sc.summary
                        textSize = 11f
                        setTextColor(p.muted)
                        setPadding(0, dp(2), 0, dp(8))
                    })
                    val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    btns.addView(
                        makeBtn("Run Script", p.accent, Color.WHITE, Color.TRANSPARENT, 16f) {
                            runScriptWithDialog(sc.title, resolved)
                        }.apply { minHeight = dp(34); minimumHeight = dp(34) },
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f).apply { marginEnd = dp(6) }
                    )
                    btns.addView(
                        makeBtn("+ Queue", p.card, p.text, p.border, 16f) {
                            workflowQueue.add(WorkflowStore.queueItemFromScript(sc, resolved, 1, typingWpm))
                            WorkflowStore.saveQueue(this, workflowQueue)
                            Toast.makeText(this, "Added '${sc.title}' (#${workflowQueue.size})", Toast.LENGTH_SHORT).show()
                            renderActiveTab()
                        }.apply { minHeight = dp(34); minimumHeight = dp(34) },
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
                    )
                    row.addView(btns)
                    resultsBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
                }
                if (allScripts.size > shown.size) {
                    resultsBox.addView(
                        makeBtn("Show 20 More (${allScripts.size - shown.size} left)", p.surface, p.text, p.border, 18f) {
                            homeCatalogLimit += 20
                            rebuildHomeCatalogResults()
                        }
                    )
                }
                return
            }

            val allMatches = CatalogLibrary.filter(homeCatalogCategory, homeCatalogQuery, limit = 1000)
            val shown = allMatches.take(homeCatalogLimit)
            matchCountTv.text = "Showing ${shown.size} of ${allMatches.size} workflows"
            queueAllBtn.text = "+ Queue All (${allMatches.size})"
            queueAllBtn.setOnClickListener {
                if (allMatches.isEmpty()) return@setOnClickListener
                val items = allMatches.map { WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm) }
                workflowQueue.addAll(items)
                WorkflowStore.saveQueue(this, workflowQueue)
                Toast.makeText(this, "Queued ${items.size} workflows (${workflowQueue.size} total)", Toast.LENGTH_SHORT).show()
                homeSubTab = "queue"
                renderActiveTab()
            }

            for (item in shown) {
                val badgeColor = when (item.category) {
                    "excel" -> Color.parseColor("#10B981")
                    "cmd" -> Color.parseColor("#F59E0B")
                    "powershell" -> Color.parseColor("#06B6D4")
                    "mouse" -> Color.parseColor("#EC4899")
                    else -> p.accent
                }
                val effectivePayload = if (wrapPsForCmd && item.category == "powershell") {
                    CatalogLibrary.wrapPowerShellForCmd(item.payload)
                } else {
                    item.payload
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = rounded(p.surface, p.border, 18f, 1)
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                }
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(TextView(this).apply {
                    text = item.title
                    textSize = 13f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(p.text)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
                top.addView(TextView(this).apply {
                    text = item.category.uppercase()
                    textSize = 10f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(badgeColor)
                })
                row.addView(top)
                row.addView(TextView(this).apply {
                    text = effectivePayload.take(96)
                    textSize = 10.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(p.muted)
                    setPadding(0, dp(3), 0, dp(7))
                })
                val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                btns.addView(
                    makeBtn("Run Now", p.accent, Color.WHITE, Color.TRANSPARENT, 16f) {
                        runCatalogItemWithDialog(item, effectivePayload)
                    }.apply { minHeight = dp(34); minimumHeight = dp(34) },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f).apply { marginEnd = dp(6) }
                )
                btns.addView(
                    makeBtn("+ Queue", p.card, p.text, p.border, 16f) {
                        workflowQueue.add(WorkflowStore.queueItemFromCatalog(item, wrapPsForCmd, 1, typingWpm))
                        WorkflowStore.saveQueue(this, workflowQueue)
                        Toast.makeText(this, "Queued '${item.title}' (#${workflowQueue.size})", Toast.LENGTH_SHORT).show()
                        renderActiveTab()
                    }.apply { minHeight = dp(34); minimumHeight = dp(34) },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
                )
                row.addView(btns)
                resultsBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            }
            if (allMatches.size > shown.size) {
                resultsBox.addView(
                    makeBtn("Show 20 More (${allMatches.size - shown.size} remaining)", p.surface, p.text, p.border, 18f) {
                        homeCatalogLimit += 20
                        rebuildHomeCatalogResults()
                    }
                )
            }
        }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                homeCatalogQuery = s?.toString().orEmpty()
                homeCatalogLimit = 20
                rebuildHomeCatalogResults()
            }
        })
        rebuildHomeCatalogResults()
        parent.addView(catCard, cardMargin(14))

        // Quick shortcuts row to Replay & Remote
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        quickRow.addView(
            makeBtn("Upload Excel / .ps1", withAlpha(p.secondary, 36), p.text, withAlpha(p.secondary, 120), 22f) {
                activeTab = AppTab.REPLAY
                renderActiveTab()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        )
        quickRow.addView(
            makeBtn("Open Trackpad", withAlpha(p.highlight, 36), p.text, withAlpha(p.highlight, 120), 22f) {
                activeTab = AppTab.REMOTE
                renderActiveTab()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        parent.addView(quickRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
    }

    private fun runCatalogItemWithDialog(item: CatalogLibrary.CatalogItem, effectivePayload: String) {
        val svc = hidService ?: return
        if (!svc.isConnected()) {
            lastSimStatus = "Connect your PC in Settings -> Bluetooth first."
            simStatusView?.text = lastSimStatus
            scriptStatusView?.text = lastSimStatus
            Toast.makeText(this, lastSimStatus, Toast.LENGTH_SHORT).show()
            return
        }
        confirmSafeTargetAndRun(item.title, isContinuousSingleRun = false) { completionCfg, _ ->
            deckDismissedForRun = false
            deckIdleActive = false
            resetDeckIdleTimer()
            svc.startCatalogAction(
                title = item.title,
                payload = effectivePayload,
                isMousePattern = item.isMousePattern,
                pressEnter = item.pressEnter,
                wpm = typingWpm,
                completionCfg = completionCfg
            )
            startWorkflowTimer()
        }
    }

    private fun runScriptWithDialog(title: String, resolvedCode: String) {
        val svc = hidService ?: return
        if (!svc.isConnected()) {
            lastSimStatus = "Connect your PC in Settings -> Bluetooth first."
            lastScriptStatus = lastSimStatus
            simStatusView?.text = lastSimStatus
            scriptStatusView?.text = lastScriptStatus
            Toast.makeText(this, lastSimStatus, Toast.LENGTH_SHORT).show()
            return
        }
        confirmSafeTargetAndRun(title, isContinuousSingleRun = false) { completionCfg, _ ->
            deckDismissedForRun = false
            deckIdleActive = false
            resetDeckIdleTimer()
            svc.startScriptReplay(
                title = title,
                resolvedCode = resolvedCode,
                wpm = typingWpm,
                completionCfg = completionCfg
            )
            startWorkflowTimer()
        }
    }

    private fun startActiveWorkflow() {
        val svc = hidService ?: return
        if (!svc.isConnected()) {
            lastSimStatus = "Connect your PC in Settings -> Bluetooth first."
            simStatusView?.text = lastSimStatus
            ErrorLogger.report(
                this,
                "BT_DISCONNECTED",
                "Cannot start workflow",
                "No PC is currently connected over Bluetooth HID.",
                "Open Settings -> Bluetooth, pick your paired laptop, and tap Connect."
            )
            return
        }
        val wf = activeWorkflow()
        confirmSafeTargetAndRun(wf.name, isContinuousSingleRun = (simDurationMin == 0)) { completionCfg, overrideMins ->
            val effectiveDur = overrideMins ?: simDurationMin
            val cfg = HumanWorkflows.SimulatorConfig(
                mode = simMode,
                intervalMinSec = simIntervalMin,
                intervalMaxSec = simIntervalMax,
                durationMinutes = effectiveDur,
                typingWpm = typingWpm,
                simulateTypos = simulateTypos,
                typoRatioPct = typoRatioPct,
                caseJumbleEnabled = caseJumbleEnabled,
                caseJumbleRatioPct = caseJumbleRatioPct,
                scrollBack = simScrollBack,
                allowDeadZoneResting = simDeadZoneResting,
                allowSafeShortcuts = simSafeShortcuts,
                workHoursEnabled = simWorkHours
            )
            deckDismissedForRun = false
            deckIdleActive = false
            resetDeckIdleTimer()
            pauseBtnRef?.text = "Pause"
            svc.startSingleWorkflow(wf.name, cfg, completionCfg)
            startWorkflowTimer()
        }
    }

    // ============================== 1B. UNLIMITED WORKFLOW QUEUE & 1,000-CATALOG MARATHON ==============================
    private fun showCustomLoopsDialog() {
        val p = palette()
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = "Enter number of loops (e.g. 25, 100, 500)"
            setText(if (queueSettings.loopCount > 0) queueSettings.loopCount.toString() else "10")
            setTextColor(p.text)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Custom Loop Count")
            .setMessage("Loop the entire queue N times (1–1,000) before stopping or running your post-completion action:")
            .setView(input)
            .setPositiveButton("Apply") { _, _ ->
                val count = (input.text?.toString()?.toIntOrNull() ?: 1).coerceIn(1, 1000)
                queueSettings = queueSettings.copy(targetTotalHours = 0, loopCount = count)
                WorkflowStore.saveQueueSettings(this, queueSettings)
                renderActiveTab()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCustomCountLoadDialog() {
        val p = palette()
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = "How many workflows? (e.g. 50, 200, 1000)"
            setText("100")
            setTextColor(p.text)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Load Custom Script Count")
            .setMessage("Enter how many workflows to add from the 1,000 Catalog (no 20-item limit; >1,000 repeats cleanly):")
            .setView(input)
            .setPositiveButton("Replace Queue") { _, _ ->
                val n = (input.text?.toString()?.toIntOrNull() ?: 100).coerceIn(1, 5000)
                val pool = CatalogLibrary.ALL_ITEMS.shuffled()
                val loaded = ArrayList<WorkflowStore.QueueItem>(n)
                for (i in 0 until n) {
                    loaded.add(WorkflowStore.queueItemFromCatalog(pool[i % pool.size], wrapPsForCmd, 1, typingWpm))
                }
                workflowQueue = loaded
                queueDisplayLimit = 30
                WorkflowStore.saveQueue(this, workflowQueue)
                Toast.makeText(this, "Loaded $n workflows into queue!", Toast.LENGTH_SHORT).show()
                renderActiveTab()
            }
            .setNeutralButton("Append") { _, _ ->
                val n = (input.text?.toString()?.toIntOrNull() ?: 100).coerceIn(1, 5000)
                val pool = CatalogLibrary.ALL_ITEMS.shuffled()
                for (i in 0 until n) {
                    workflowQueue.add(WorkflowStore.queueItemFromCatalog(pool[i % pool.size], wrapPsForCmd, 1, typingWpm))
                }
                WorkflowStore.saveQueue(this, workflowQueue)
                Toast.makeText(this, "Appended $n workflows (${workflowQueue.size} total)", Toast.LENGTH_SHORT).show()
                renderActiveTab()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBatchLoadQueueDialog() {
        val options = arrayOf(
            "Load All 1,000 Catalog Workflows (Ordered)",
            "Load All 1,000 Catalog Workflows (Shuffled)",
            "Load Custom Count (Any Number, e.g. 50 / 250 / 2000)...",
            "Load All 250 Excel Formulas",
            "Load All 250 CMD Commands",
            "Load All 250 PowerShell Commands",
            "Load All 150 Mouse Patterns",
            "Load All 100 QA Tests",
            "Load All ${ScriptLibrary.BUILT_IN.size + ScriptLibrary.loadCustomScripts(this).size} Complex Scripts",
            "Load All 24 Behavior Marathon Presets"
        )
        AlertDialog.Builder(this)
            .setTitle("Batch Load Workflows (Unlimited)")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        workflowQueue = CatalogLibrary.ALL_ITEMS.map {
                            WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm)
                        }.toMutableList()
                    }
                    1 -> {
                        workflowQueue = CatalogLibrary.ALL_ITEMS.shuffled().map {
                            WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm)
                        }.toMutableList()
                    }
                    2 -> {
                        showCustomCountLoadDialog()
                        return@setItems
                    }
                    3 -> {
                        workflowQueue = CatalogLibrary.filter("excel", "", 1000).map {
                            WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm)
                        }.toMutableList()
                    }
                    4 -> {
                        workflowQueue = CatalogLibrary.filter("cmd", "", 1000).map {
                            WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm)
                        }.toMutableList()
                    }
                    5 -> {
                        workflowQueue = CatalogLibrary.filter("powershell", "", 1000).map {
                            WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm)
                        }.toMutableList()
                    }
                    6 -> {
                        workflowQueue = CatalogLibrary.filter("mouse", "", 1000).map {
                            WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm)
                        }.toMutableList()
                    }
                    7 -> {
                        workflowQueue = CatalogLibrary.filter("tests", "", 1000).map {
                            WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm)
                        }.toMutableList()
                    }
                    8 -> {
                        val allScripts = ScriptLibrary.loadCustomScripts(this) + ScriptLibrary.BUILT_IN
                        workflowQueue = allScripts.map { s ->
                            val code = ScriptLibrary.resolveCode(s, scriptVarOverrides[s.id] ?: emptyMap())
                            WorkflowStore.queueItemFromScript(s, code, 1, typingWpm)
                        }.toMutableList()
                    }
                    9 -> {
                        workflowQueue = WorkflowStore.QUEUE_PRESETS.map {
                            WorkflowStore.queueItemFromWorkflow(it)
                        }.toMutableList()
                    }
                }
                queueDisplayLimit = 30
                WorkflowStore.saveQueue(this, workflowQueue)
                Toast.makeText(this, "Loaded ${workflowQueue.size} items into queue!", Toast.LENGTH_SHORT).show()
                renderActiveTab()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun buildQueueSection(parent: LinearLayout, p: Palette) {
        val workflowMin = workflowQueue.filter { it.itemType == "workflow" }.sumOf { it.durationMinutes }
        val catalogCount = workflowQueue.count { it.itemType == "catalog" }
        val scriptCount = workflowQueue.count { it.itemType == "script" }
        val estMin = workflowMin + ((catalogCount + scriptCount) / 4).coerceAtLeast(if (catalogCount + scriptCount > 0) 1 else 0)
        val totalLabel = WorkflowStore.formatTotalMinutes(estMin)

        val loopDesc = when {
            queueSettings.targetTotalHours > 0 -> "Loop for ${queueSettings.targetTotalHours}h"
            queueSettings.loopCount < 0 -> "Loop ∞ until stopped"
            queueSettings.loopCount == 1 -> "1 pass (${workflowQueue.size} steps)"
            else -> "Loop ${queueSettings.loopCount}× passes"
        }

        // Hero Marathon Card
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradientCard(p.accent, Color.parseColor(if (isDarkMode) "#0F172A" else "#1E293B"), 36f)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        hero.addView(TextView(this).apply {
            text = if (queueRunning) "QUEUE RUNNING · PASS $activeQueueRound" else "UNLIMITED WORKFLOW QUEUE"
            textSize = 10.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#E2E8F0"))
            letterSpacing = 0.08f
        })
        hero.addView(TextView(this).apply {
            text = "${workflowQueue.size} Queued · ~$totalLabel"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(2), 0, dp(2))
        })
        val afterDesc = if (completionConfig.action != WorkflowStore.CompletionAction.NONE) " · After: ${completionConfig.summary()}" else ""
        hero.addView(TextView(this).apply {
            text = "$loopDesc · Gap: ${queueSettings.gapMinSec}-${queueSettings.gapMaxSec}s$afterDesc"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
        })

        val statusTv = TextView(this).apply {
            text = lastQueueStatus
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CCFBF1"))
            background = rounded(Color.parseColor("#55000000"), Color.TRANSPARENT, 18f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        queueStatusView = statusTv
        hero.addView(statusTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow.addView(
            makeBtn("Start Queue", Color.WHITE, Color.parseColor("#0F172A"), Color.TRANSPARENT, 20f) {
                startWorkflowQueue()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(6) }
        )
        val pauseBtn = makeBtn(
            if (hidService?.isPaused() == true) "Resume" else "Pause",
            Color.parseColor("#44FFFFFF"),
            Color.WHITE,
            Color.parseColor("#66FFFFFF"),
            20f
        ) {
            val svc = hidService ?: return@makeBtn
            val nowPaused = svc.togglePause()
            pauseBtnRef?.text = if (nowPaused) "Resume" else "Pause"
            lastQueueStatus = if (nowPaused) "Queue paused." else "Queue resumed."
            queueStatusView?.text = lastQueueStatus
            updateTopTelemetry()
        }
        pauseBtnRef = pauseBtn
        actionRow.addView(pauseBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f).apply { marginEnd = dp(6) })
        actionRow.addView(
            makeBtn("Skip", Color.parseColor("#44FFFFFF"), Color.WHITE, Color.parseColor("#66FFFFFF"), 20f) {
                if (queueRunning) {
                    HumanWorkflows.requestSkipCurrentStep()
                    lastQueueStatus = "Skipping to next item..."
                    queueStatusView?.text = lastQueueStatus
                } else {
                    Toast.makeText(this, "Queue isn't running", Toast.LENGTH_SHORT).show()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.72f).apply { marginEnd = dp(6) }
        )
        actionRow.addView(
            makeBtn("Stop", p.danger, Color.WHITE, p.dangerBorder, 20f) {
                panicStopAll()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.75f)
        )
        hero.addView(actionRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        parent.addView(hero, cardMargin(12))

        // Loop Count, Hours Target & Break Gap Controls
        val cfgCard = makeCard(p)
        cfgCard.addView(TextView(this).apply {
            text = "Loop Passes / Duration Target"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
            setPadding(0, 0, 0, dp(6))
        })
        val loopScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val loopRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(1 to "1x Pass", 2 to "2x", 5 to "5x", 10 to "10x", -1 to "Forever ∞").forEach { (cnt, label) ->
            val on = queueSettings.targetTotalHours == 0 && queueSettings.loopCount == cnt
            loopRow.addView(
                makeBtn(
                    label,
                    if (on) p.accent else p.surface,
                    if (on) Color.WHITE else p.text,
                    if (on) p.accent else p.border,
                    18f
                ) {
                    queueSettings = queueSettings.copy(targetTotalHours = 0, loopCount = cnt)
                    WorkflowStore.saveQueueSettings(this, queueSettings)
                    renderActiveTab()
                }.apply { minHeight = dp(36); minimumHeight = dp(36); setPadding(dp(12), dp(4), dp(12), dp(4)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
            )
        }
        val customLoopOn = queueSettings.targetTotalHours == 0 && queueSettings.loopCount !in listOf(-1, 1, 2, 5, 10)
        loopRow.addView(
            makeBtn(
                if (customLoopOn) "${queueSettings.loopCount}x Loops" else "Custom N...",
                if (customLoopOn) p.accent else p.surface,
                if (customLoopOn) Color.WHITE else p.text,
                if (customLoopOn) p.accent else p.border,
                18f
            ) {
                showCustomLoopsDialog()
            }.apply { minHeight = dp(36); minimumHeight = dp(36); setPadding(dp(12), dp(4), dp(12), dp(4)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
        )
        listOf(2 to "2h", 4 to "4h", 8 to "8h", 12 to "12h").forEach { (h, label) ->
            val on = queueSettings.targetTotalHours == h
            loopRow.addView(
                makeBtn(
                    label,
                    if (on) p.highlight else p.surface,
                    if (on) Color.WHITE else p.text,
                    if (on) p.highlight else p.border,
                    18f
                ) {
                    queueSettings = queueSettings.copy(targetTotalHours = h)
                    WorkflowStore.saveQueueSettings(this, queueSettings)
                    renderActiveTab()
                }.apply { minHeight = dp(36); minimumHeight = dp(36); setPadding(dp(12), dp(4), dp(12), dp(4)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
            )
        }
        loopScroll.addView(loopRow)
        cfgCard.addView(loopScroll)

        cfgCard.addView(TextView(this).apply {
            text = "Pause Gap Between Queued Items"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
            setPadding(0, dp(10), 0, dp(6))
        })
        val gapScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val gapRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "2-6s" to (2 to 6),
            "5-15s" to (5 to 15),
            "15-45s" to (15 to 45),
            "30-90s" to (30 to 90),
            "1-3m" to (60 to 180)
        ).forEach { (label, pair) ->
            val on = queueSettings.gapMinSec == pair.first && queueSettings.gapMaxSec == pair.second
            gapRow.addView(
                makeBtn(
                    label,
                    if (on) p.secondary else p.surface,
                    if (on) Color.WHITE else p.text,
                    if (on) p.secondary else p.border,
                    18f
                ) {
                    queueSettings = queueSettings.copy(gapMinSec = pair.first, gapMaxSec = pair.second)
                    WorkflowStore.saveQueueSettings(this, queueSettings)
                    renderActiveTab()
                }.apply { minHeight = dp(36); minimumHeight = dp(36); setPadding(dp(12), dp(4), dp(12), dp(4)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
            )
        }
        gapScroll.addView(gapRow)
        cfgCard.addView(gapScroll)
        parent.addView(cfgCard, cardMargin(12))

        // Ordered Queue Card (windowed for instant 1,000+ item rendering)
        val queueCard = makeCard(p)
        val qHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        qHeader.addView(TextView(this).apply {
            text = "Queued Order (${workflowQueue.size} items)"
            textSize = 14.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (workflowQueue.isNotEmpty()) {
            qHeader.addView(TextView(this).apply {
                text = "Clear"
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.dangerBorder)
                setPadding(dp(8), dp(4), dp(4), dp(4))
                setOnClickListener {
                    workflowQueue.clear()
                    queueDisplayLimit = 30
                    WorkflowStore.saveQueue(this@MainActivity, workflowQueue)
                    renderActiveTab()
                }
            })
        }
        queueCard.addView(qHeader)

        val quickFillRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(10))
        }
        quickFillRow.addView(
            makeBtn("+ Batch Load (Up to 1,000+)", withAlpha(p.accent, 38), p.text, p.accent, 18f) {
                showBatchLoadQueueDialog()
            }.apply { minHeight = dp(38); minimumHeight = dp(38) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f).apply { marginEnd = dp(8) }
        )
        quickFillRow.addView(
            makeBtn("Shuffle", withAlpha(p.highlight, 38), p.text, p.highlight, 18f) {
                if (workflowQueue.isEmpty()) {
                    workflowQueue = CatalogLibrary.ALL_ITEMS.shuffled().take(100).map {
                        WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, Random.nextInt(26, 86))
                    }.toMutableList()
                    Toast.makeText(this, "Loaded 100 shuffled workflows with mixed WPM!", Toast.LENGTH_SHORT).show()
                } else {
                    workflowQueue.shuffle()
                    for (i in workflowQueue.indices) {
                        val cur = workflowQueue[i]
                        val mixedWpm = Random.nextInt(26, 86).coerceIn(22, 110)
                        workflowQueue[i] = cur.copy(typingWpm = mixedWpm)
                    }
                    Toast.makeText(this, "Shuffled order & typing speeds for ${workflowQueue.size} items!", Toast.LENGTH_SHORT).show()
                }
                WorkflowStore.saveQueue(this, workflowQueue)
                renderActiveTab()
            }.apply { minHeight = dp(38); minimumHeight = dp(38) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f)
        )
        queueCard.addView(quickFillRow)

        if (workflowQueue.isEmpty()) {
            queueCard.addView(TextView(this).apply {
                text = "Your queue is empty. Tap + Batch Load above to load 1,000 workflows, any category, or pick items below."
                textSize = 12f
                setTextColor(p.muted)
                setPadding(0, dp(4), 0, dp(4))
            })
        } else {
            val totalSize = workflowQueue.size
            val windowStart = if (queueRunning && activeQueueIndex >= 0 && totalSize > queueDisplayLimit) {
                (activeQueueIndex - 5).coerceIn(0, (totalSize - queueDisplayLimit).coerceAtLeast(0))
            } else {
                0
            }
            val windowEnd = minOf(totalSize, windowStart + queueDisplayLimit)

            if (totalSize > queueDisplayLimit || windowStart > 0) {
                queueCard.addView(TextView(this).apply {
                    text = "Showing items ${windowStart + 1}–$windowEnd of $totalSize"
                    textSize = 11f
                    setTextColor(p.muted)
                    setPadding(0, 0, 0, dp(6))
                })
            }

            for (idx in windowStart until windowEnd) {
                val item = workflowQueue[idx]
                val c = safeColor(item.colorHex, p.accent)
                val isCurrent = queueRunning && activeQueueIndex == idx
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = rounded(
                        if (isCurrent) withAlpha(c, 42) else p.surface,
                        if (isCurrent) c else p.border,
                        20f,
                        if (isCurrent) 3 else 1
                    )
                    setPadding(dp(12), dp(9), dp(10), dp(9))
                }
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(TextView(this).apply {
                    text = "${idx + 1}."
                    textSize = 12f
                    typeface = Typeface.MONOSPACE
                    setTextColor(p.muted)
                }, LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT))
                top.addView(View(this).apply {
                    background = rounded(c, Color.TRANSPARENT, 99f)
                }, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) })
                top.addView(TextView(this).apply {
                    text = item.name + if (isCurrent) " · NOW" else ""
                    textSize = 12.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(if (isCurrent) c else p.text)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                top.addView(TextView(this).apply {
                    text = item.durationOrRepeatLabel()
                    textSize = 11.5f
                    typeface = Typeface.MONOSPACE
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(c)
                })
                row.addView(top)

                val controls = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(34), dp(6), 0, 0)
                }
                controls.addView(TextView(this).apply {
                    text = "${item.modeLabel()} · ${item.typingWpm} WPM"
                    textSize = 10.5f
                    setTextColor(p.muted)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                fun miniBtn(txt: String, onTap: () -> Unit): TextView = TextView(this).apply {
                    text = txt
                    textSize = 11.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(p.text)
                    gravity = Gravity.CENTER
                    background = rounded(p.card, p.border, 12f, 1)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    setOnClickListener { onTap() }
                }
                if (item.itemType == "workflow") {
                    controls.addView(miniBtn("-5m") {
                        workflowQueue[idx] = item.copy(durationMinutes = (item.durationMinutes - 5).coerceAtLeast(1))
                        WorkflowStore.saveQueue(this, workflowQueue)
                        renderActiveTab()
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4) })
                    controls.addView(miniBtn("+5m") {
                        workflowQueue[idx] = item.copy(durationMinutes = (item.durationMinutes + 5).coerceAtMost(240))
                        WorkflowStore.saveQueue(this, workflowQueue)
                        renderActiveTab()
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
                } else {
                    controls.addView(miniBtn("-1x") {
                        workflowQueue[idx] = item.copy(repeatCount = (item.repeatCount - 1).coerceAtLeast(1))
                        WorkflowStore.saveQueue(this, workflowQueue)
                        renderActiveTab()
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4) })
                    controls.addView(miniBtn("+1x") {
                        workflowQueue[idx] = item.copy(repeatCount = (item.repeatCount + 1).coerceAtMost(50))
                        WorkflowStore.saveQueue(this, workflowQueue)
                        renderActiveTab()
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
                }
                controls.addView(miniBtn("↑") {
                    if (idx > 0) {
                        val tmp = workflowQueue[idx - 1]
                        workflowQueue[idx - 1] = workflowQueue[idx]
                        workflowQueue[idx] = tmp
                        WorkflowStore.saveQueue(this, workflowQueue)
                        renderActiveTab()
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4) })
                controls.addView(miniBtn("↓") {
                    if (idx < workflowQueue.lastIndex) {
                        val tmp = workflowQueue[idx + 1]
                        workflowQueue[idx + 1] = workflowQueue[idx]
                        workflowQueue[idx] = tmp
                        WorkflowStore.saveQueue(this, workflowQueue)
                        renderActiveTab()
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4) })
                controls.addView(miniBtn("×") {
                    workflowQueue.removeAt(idx)
                    WorkflowStore.saveQueue(this, workflowQueue)
                    renderActiveTab()
                }.apply { setTextColor(p.dangerBorder) })

                row.addView(controls)
                queueCard.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
            }

            if (windowEnd < totalSize) {
                val moreRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                moreRow.addView(
                    makeBtn("Show 40 More (${totalSize - windowEnd} hidden)", p.surface, p.text, p.border, 18f) {
                        queueDisplayLimit += 40
                        renderActiveTab()
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(6) }
                )
                moreRow.addView(
                    makeBtn("Show All", p.surface, p.accentText, p.border, 18f) {
                        queueDisplayLimit = totalSize
                        renderActiveTab()
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f)
                )
                queueCard.addView(moreRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            }
        }
        parent.addView(queueCard, cardMargin(12))

        // Add to Queue Picker (1,000 Catalog Workflows | Behavior Presets | Complex Scripts)
        val pickerCard = makeCard(p)
        pickerCard.addView(TextView(this).apply {
            text = "Add Workflows & Scripts to Queue"
            textSize = 14.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        })
        pickerCard.addView(TextView(this).apply {
            text = "Append unlimited scripts, catalog workflows, or behavior routines (no 20-step cap)."
            textSize = 11.5f
            setTextColor(p.muted)
            setPadding(0, dp(2), 0, dp(8))
        })

        val srcRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        listOf(
            "catalog" to "1,000 Catalog",
            "scripts" to "Complex Scripts",
            "presets" to "Behavior (${workflows.size + WorkflowStore.QUEUE_PRESETS.size})"
        ).forEachIndexed { idx, (srcKey, srcLabel) ->
            val active = queuePickerSource == srcKey
            srcRow.addView(
                makeBtn(
                    srcLabel,
                    if (active) p.accent else p.surface,
                    if (active) Color.WHITE else p.text,
                    if (active) p.accent else p.border,
                    18f
                ) {
                    queuePickerSource = srcKey
                    renderActiveTab()
                }.apply { minHeight = dp(36); minimumHeight = dp(36); textSize = 11.5f },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 2) marginEnd = dp(6) }
            )
        }
        pickerCard.addView(srcRow)

        when (queuePickerSource) {
            "catalog" -> {
                val catScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
                val catRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, dp(8))
                }
                listOf(
                    "all" to "All (${CatalogLibrary.countByCategory("all")})",
                    "excel" to "Excel (${CatalogLibrary.countByCategory("excel")})",
                    "cmd" to "CMD (${CatalogLibrary.countByCategory("cmd")})",
                    "powershell" to "PS (${CatalogLibrary.countByCategory("powershell")})",
                    "mouse" to "Mouse (${CatalogLibrary.countByCategory("mouse")})",
                    "tests" to "Tests (${CatalogLibrary.countByCategory("tests")})"
                ).forEach { (ck, cl) ->
                    val on = queueCatalogCategory == ck
                    catRow.addView(
                        makeBtn(cl, if (on) p.secondary else p.surface, if (on) Color.WHITE else p.text, if (on) p.secondary else p.border, 16f) {
                            queueCatalogCategory = ck
                            queueCatalogLimit = 25
                            renderActiveTab()
                        }.apply { minHeight = dp(34); minimumHeight = dp(34); setPadding(dp(10), dp(4), dp(10), dp(4)) },
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
                    )
                }
                catScroll.addView(catRow)
                pickerCard.addView(catScroll)

                val qSearch = EditText(this).apply {
                    hint = "Filter 1,000 catalog workflows..."
                    setText(queueCatalogQuery)
                    setHintTextColor(p.muted)
                    setTextColor(p.text)
                    textSize = 12.5f
                    isSingleLine = true
                    background = rounded(p.surface, p.border, 16f)
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
                pickerCard.addView(qSearch)

                val qActionRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(8), 0, dp(8))
                }
                val qCountTv = TextView(this).apply {
                    textSize = 11f
                    setTextColor(p.muted)
                }
                val qAddAllBtn = makeBtn("+ Add All Matching", withAlpha(p.accent, 36), p.text, p.accent, 16f) {}.apply {
                    minHeight = dp(34)
                    minimumHeight = dp(34)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                }
                qActionRow.addView(qCountTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    gravity = Gravity.CENTER_VERTICAL
                })
                qActionRow.addView(qAddAllBtn)
                pickerCard.addView(qActionRow)

                val qResultsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                pickerCard.addView(qResultsBox)

                fun rebuildQueueCatalogResults() {
                    qResultsBox.removeAllViews()
                    val matches = CatalogLibrary.filter(queueCatalogCategory, queueCatalogQuery, limit = 1000)
                    val shown = matches.take(queueCatalogLimit)
                    qCountTv.text = "Showing ${shown.size} of ${matches.size}"
                    qAddAllBtn.text = "+ Add All (${matches.size})"
                    qAddAllBtn.setOnClickListener {
                        if (matches.isEmpty()) return@setOnClickListener
                        workflowQueue.addAll(matches.map { WorkflowStore.queueItemFromCatalog(it, wrapPsForCmd, 1, typingWpm) })
                        WorkflowStore.saveQueue(this, workflowQueue)
                        Toast.makeText(this, "Added ${matches.size} items (${workflowQueue.size} total)", Toast.LENGTH_SHORT).show()
                        renderActiveTab()
                    }
                    for (item in shown) {
                        val c = when (item.category) {
                            "excel" -> Color.parseColor("#10B981")
                            "cmd" -> Color.parseColor("#F59E0B")
                            "powershell" -> Color.parseColor("#06B6D4")
                            "mouse" -> Color.parseColor("#EC4899")
                            else -> p.accent
                        }
                        val row = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            background = rounded(p.surface, p.border, 16f, 1)
                            setPadding(dp(10), dp(8), dp(10), dp(8))
                        }
                        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                        info.addView(TextView(this).apply {
                            text = "${item.title} · ${item.category.uppercase()}"
                            textSize = 12.5f
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(p.text)
                        })
                        info.addView(TextView(this).apply {
                            text = item.payload.take(72)
                            textSize = 10.5f
                            typeface = Typeface.MONOSPACE
                            setTextColor(p.muted)
                        })
                        row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
                        row.addView(
                            makeBtn("+ Add", withAlpha(c, 34), p.text, c, 14f) {
                                workflowQueue.add(WorkflowStore.queueItemFromCatalog(item, wrapPsForCmd, 1, typingWpm))
                                WorkflowStore.saveQueue(this, workflowQueue)
                                Toast.makeText(this, "Added '${item.title}' (#${workflowQueue.size})", Toast.LENGTH_SHORT).show()
                                renderActiveTab()
                            }.apply { minHeight = dp(34); minimumHeight = dp(34); setPadding(dp(10), dp(4), dp(10), dp(4)) }
                        )
                        qResultsBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
                    }
                    if (matches.size > shown.size) {
                        qResultsBox.addView(
                            makeBtn("Show 25 More (${matches.size - shown.size} left)", p.surface, p.text, p.border, 18f) {
                                queueCatalogLimit += 25
                                rebuildQueueCatalogResults()
                            }
                        )
                    }
                }

                qSearch.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        queueCatalogQuery = s?.toString().orEmpty()
                        queueCatalogLimit = 25
                        rebuildQueueCatalogResults()
                    }
                })
                rebuildQueueCatalogResults()
            }
            "scripts" -> {
                val allScripts = ScriptLibrary.loadCustomScripts(this) + ScriptLibrary.BUILT_IN
                pickerCard.addView(
                    makeBtn("+ Add All ${allScripts.size} Complex Scripts", withAlpha(p.secondary, 36), p.text, p.secondary, 18f) {
                        val added = allScripts.map { s ->
                            val resolved = ScriptLibrary.resolveCode(s, scriptVarOverrides[s.id] ?: emptyMap())
                            WorkflowStore.queueItemFromScript(s, resolved, 1, typingWpm)
                        }
                        workflowQueue.addAll(added)
                        WorkflowStore.saveQueue(this, workflowQueue)
                        Toast.makeText(this, "Added ${added.size} complex scripts (#${workflowQueue.size})", Toast.LENGTH_SHORT).show()
                        renderActiveTab()
                    }.apply { minHeight = dp(38); minimumHeight = dp(38) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
                )
                for (sc in allScripts) {
                    val resolved = ScriptLibrary.resolveCode(sc, scriptVarOverrides[sc.id] ?: emptyMap())
                    val lines = ScriptLibrary.lineCount(resolved)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = rounded(p.surface, p.border, 16f, 1)
                        setPadding(dp(10), dp(8), dp(10), dp(8))
                    }
                    val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    info.addView(TextView(this).apply {
                        text = "${sc.title} · ${sc.language.uppercase()} (~$lines lines)"
                        textSize = 12.5f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(p.text)
                    })
                    info.addView(TextView(this).apply {
                        text = sc.summary
                        textSize = 10.5f
                        setTextColor(p.muted)
                    })
                    row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
                    row.addView(
                        makeBtn("+ Add", withAlpha(p.accent, 34), p.text, p.accent, 14f) {
                            workflowQueue.add(WorkflowStore.queueItemFromScript(sc, resolved, 1, typingWpm))
                            WorkflowStore.saveQueue(this, workflowQueue)
                            Toast.makeText(this, "Added '${sc.title}' (#${workflowQueue.size})", Toast.LENGTH_SHORT).show()
                            renderActiveTab()
                        }.apply { minHeight = dp(34); minimumHeight = dp(34); setPadding(dp(10), dp(4), dp(10), dp(4)) }
                    )
                    pickerCard.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
                }
            }
            else -> {
                val allPresets = workflows + WorkflowStore.QUEUE_PRESETS
                for (preset in allPresets) {
                    val c = safeColor(preset.colorHex, p.accent)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = rounded(p.surface, p.border, 18f, 1)
                        setPadding(dp(12), dp(8), dp(10), dp(8))
                    }
                    row.addView(View(this).apply {
                        background = rounded(c, Color.TRANSPARENT, 99f)
                    }, LinearLayout.LayoutParams(dp(9), dp(9)).apply { marginEnd = dp(10) })
                    val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    info.addView(TextView(this).apply {
                        text = preset.name
                        textSize = 13f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(p.text)
                    })
                    val durText = when {
                        preset.durationMinutes > 0 -> "${preset.durationMinutes}m"
                        preset.durationMinutes < 0 -> "25m"
                        else -> "20m"
                    }
                    info.addView(TextView(this).apply {
                        text = "${preset.modeLabel()} · ${preset.typingWpm} WPM · $durText"
                        textSize = 11f
                        setTextColor(p.muted)
                    })
                    row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
                    row.addView(
                        makeBtn("+ Add", withAlpha(c, 36), p.text, c, 16f) {
                            workflowQueue.add(WorkflowStore.queueItemFromWorkflow(preset))
                            WorkflowStore.saveQueue(this, workflowQueue)
                            Toast.makeText(this, "Added '${preset.name}' (#${workflowQueue.size})", Toast.LENGTH_SHORT).show()
                            renderActiveTab()
                        }.apply {
                            minHeight = dp(34)
                            minimumHeight = dp(34)
                            setPadding(dp(12), dp(4), dp(12), dp(4))
                        }
                    )
                    pickerCard.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
                }
            }
        }
        parent.addView(pickerCard, cardMargin(14))
    }

    private fun startWorkflowQueue() {
        val svc = hidService ?: return
        if (workflowQueue.isEmpty()) {
            Toast.makeText(this, "Add at least 1 workflow or script first", Toast.LENGTH_SHORT).show()
            return
        }
        if (!svc.isConnected()) {
            lastQueueStatus = "Connect your PC in Settings -> Bluetooth first."
            queueStatusView?.text = lastQueueStatus
            ErrorLogger.report(
                this,
                "BT_DISCONNECTED",
                "Cannot start workflow queue",
                "No PC is currently connected over Bluetooth HID.",
                "Open Settings -> Bluetooth, pick your paired laptop, and tap Connect."
            )
            return
        }
        val snapshot = workflowQueue.toList()
        val settingsSnap = queueSettings
        val label = when {
            settingsSnap.targetTotalHours > 0 -> "${settingsSnap.targetTotalHours}h Marathon (${snapshot.size} items)"
            settingsSnap.loopCount < 0 -> "Infinite Loop (${snapshot.size} items)"
            settingsSnap.loopCount > 1 -> "${settingsSnap.loopCount}× Passes (${snapshot.size} items)"
            else -> "${snapshot.size}-Item Queue"
        }
        confirmSafeTargetAndRun(label, isContinuousSingleRun = false) { completionCfg, _ ->
            deckDismissedForRun = false
            deckIdleActive = false
            resetDeckIdleTimer()
            queueRunning = true
            activeQueueIndex = 0
            activeQueueRound = 1
            pauseBtnRef?.text = "Pause"
            svc.startQueue(snapshot, settingsSnap, completionCfg)
            startWorkflowTimer()
        }
    }

    // ============================== 2. FILE REPLAY ==============================
    private fun buildReplayTab(parent: LinearLayout, p: Palette) {
        parent.addView(sectionHeader("File Replay", "Upload .xlsx, .csv, .ps1, .bat, or .txt to type cell-by-cell on your PC.", p.secondary, p))

        val card = makeCard(p)
        val uploadRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        uploadRow.addView(
            makeBtn("Upload File", p.accent, Color.WHITE, Color.TRANSPARENT, 22f) {
                filePickerLauncher.launch(arrayOf("*/*"))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f).apply { marginEnd = dp(6) }
        )
        uploadRow.addView(
            makeBtn("Sample Excel", p.surface, p.text, p.border, 22f) {
                parsedFile = FileReplayEngine.SAMPLE_EXCEL
                selectedSheetName = FileReplayEngine.SAMPLE_EXCEL.firstSheetName()
                replayColumnMode = false
                replayProgressPct = 0
                lastReplayStatus = "Loaded sample Excel workbook."
                renderActiveTab()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        uploadRow.addView(
            makeBtn("Sample .ps1", p.surface, p.text, p.border, 22f) {
                parsedFile = FileReplayEngine.SAMPLE_PS
                selectedSheetName = FileReplayEngine.SAMPLE_PS.firstSheetName()
                replayColumnMode = true
                replayProgressPct = 0
                lastReplayStatus = "Loaded sample PowerShell script."
                renderActiveTab()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f)
        )
        card.addView(uploadRow)

        val pf = parsedFile
        if (pf != null) {
            val rows = pf.rowsFor(selectedSheetName)
            val cols = if (replayColumnMode) 1 else (rows.maxOfOrNull { it.size } ?: 1)
            val chars = FileReplayEngine.countChars(rows)
            val estSec = FileReplayEngine.estimateSeconds(rows, typingWpm, false)
            val estStr = if (estSec < 60) "${estSec}s" else "${estSec / 60}m ${estSec % 60}s"

            card.addView(TextView(this).apply {
                text = "${pf.fileName} · $selectedSheetName\n${rows.size} rows · $cols col${if (cols == 1) "" else "s"} · $chars chars · ~$estStr"
                textSize = 12f
                setTextColor(p.text)
                background = rounded(p.surface, p.border, 20f)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

            if (pf.sheetOrder.size > 1) {
                val spinner = Spinner(this).apply {
                    background = rounded(p.surface, p.border, 16f)
                    adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, pf.sheetOrder)
                    setSelection(pf.sheetOrder.indexOf(selectedSheetName).coerceAtLeast(0))
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parentView: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                            val chosen = pf.sheetOrder.getOrNull(pos) ?: return
                            if (chosen != selectedSheetName) {
                                selectedSheetName = chosen
                                renderActiveTab()
                            }
                        }
                        override fun onNothingSelected(parentView: AdapterView<*>?) {}
                    }
                }
                card.addView(spinner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            }

            val previewText = rows.take(6).mapIndexed { i, r ->
                "${i + 1}: ${r.joinToString(" | ").take(64)}"
            }.joinToString("\n")
            card.addView(TextView(this).apply {
                text = previewText
                textSize = 10.5f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#E2E8F0"))
                background = rounded(p.codeBg, p.border, 20f)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        }

        val optRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        optRow.addView(
            makeBtn(if (replayColumnMode) "Column (Enter)" else "Grid (Tab+Enter)", p.surface, p.text, p.border, 20f) {
                replayColumnMode = !replayColumnMode
                renderActiveTab()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f).apply { marginEnd = dp(8) }
        )
        optRow.addView(
            makeBtn("Wait: ${replayCountdownSec}s", p.surface, p.text, p.border, 20f) {
                replayCountdownSec = when (replayCountdownSec) {
                    3 -> 5
                    5 -> 8
                    8 -> 10
                    else -> 3
                }
                renderActiveTab()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
        )
        card.addView(optRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = replayProgressPct
        }
        replayProgressBar = pb
        card.addView(pb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        val rStatus = TextView(this).apply {
            text = lastReplayStatus
            textSize = 11.5f
            setTextColor(p.accentText)
            setPadding(0, dp(4), 0, dp(10))
        }
        replayStatusView = rStatus
        card.addView(rStatus)

        val runRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        runRow.addView(
            makeBtn("Start Typing", p.accent, Color.WHITE, Color.TRANSPARENT, 22f) {
                val svc = hidService ?: return@makeBtn
                val file = parsedFile ?: return@makeBtn
                if (!svc.isConnected()) {
                    lastReplayStatus = "Connect your PC in Settings -> Bluetooth first."
                    replayStatusView?.text = lastReplayStatus
                    return@makeBtn
                }
                val rows = file.rowsFor(selectedSheetName)
                replayProgressPct = 0
                replayProgressBar?.progress = 0
                val isScriptFile = file.sourceType == "script"
                deckDismissedForRun = false
                deckIdleActive = false
                resetDeckIdleTimer()
                svc.startFileReplay(
                    rows = rows,
                    columnMode = replayColumnMode,
                    wpm = typingWpm,
                    simulateTypos = if (isScriptFile) false else simulateTypos,
                    typoRatioPct = typoRatioPct,
                    caseJumbleEnabled = if (isScriptFile) false else caseJumbleEnabled,
                    caseJumbleRatioPct = caseJumbleRatioPct,
                    countdownSec = replayCountdownSec,
                    exactMode = isScriptFile || (!simulateTypos && !caseJumbleEnabled),
                    skipComments = isScriptFile
                )
                startWorkflowTimer()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f).apply { marginEnd = dp(8) }
        )
        runRow.addView(
            makeBtn("Stop", p.danger, Color.WHITE, p.dangerBorder, 22f) {
                panicStopAll()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f)
        )
        card.addView(runRow)
        parent.addView(card, cardMargin())
    }

    // ============================== 3. SCRIPTS & 1,000-OPTION LIBRARY ==============================
    private fun buildScriptsTab(parent: LinearLayout, p: Palette) {
        parent.addView(
            sectionHeader(
                "Scripts & Library",
                "1,000 clean Excel, CMD, PowerShell, Mouse & Test actions + editable templates.",
                p.warn,
                p
            )
        )

        // Sub-view switcher: 1,000 Library vs Templates
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val isCatalog = scriptsSubTab == "catalog"
        modeRow.addView(
            makeBtn(
                "1,000 Library",
                if (isCatalog) p.accent else p.card,
                if (isCatalog) Color.WHITE else p.text,
                if (isCatalog) p.accent else p.border,
                22f
            ) {
                if (scriptsSubTab != "catalog") {
                    scriptsSubTab = "catalog"
                    renderActiveTab()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f).apply { marginEnd = dp(8) }
        )
        modeRow.addView(
            makeBtn(
                "Templates & Custom",
                if (!isCatalog) p.accent else p.card,
                if (!isCatalog) Color.WHITE else p.text,
                if (!isCatalog) p.accent else p.border,
                22f
            ) {
                if (scriptsSubTab != "templates") {
                    scriptsSubTab = "templates"
                    renderActiveTab()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        parent.addView(modeRow, cardMargin(12))

        if (isCatalog) {
            buildCatalogSection(parent, p)
        } else {
            buildScriptTemplatesSection(parent, p)
        }
    }

    private fun buildCatalogSection(parent: LinearLayout, p: Palette) {
        val guardCard = makeCard(p)
        val capsOn = hidService?.isCapsLockOn() == true
        val capsKnown = hidService?.isCapsLockKnown() == true
        val capsLabel = when {
            capsOn -> "Caps Lock: ON (Fix)"
            capsKnown -> "Caps Lock: OFF"
            else -> "Caps Lock: Auto-Off"
        }
        val guardRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val guardText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        guardText.addView(TextView(this).apply {
            text = "Clean Exact Typing Active"
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        })
        guardText.addView(TextView(this).apply {
            text = "0 simulated typos · clean Shift sequencing · # comments skipped"
            textSize = 11f
            setTextColor(p.muted)
        })
        guardRow.addView(guardText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        guardRow.addView(
            makeBtn(
                capsLabel,
                if (capsOn) p.warn else p.surface,
                if (capsOn) Color.parseColor("#0F172A") else p.text,
                if (capsOn) p.warn else p.border,
                18f
            ) {
                val svc = hidService
                if (svc == null || !svc.isConnected()) {
                    Toast.makeText(this, "Connect your PC first", Toast.LENGTH_SHORT).show()
                    return@makeBtn
                }
                scope.launch(Dispatchers.IO) {
                    if (svc.isCapsLockOn()) {
                        svc.ensureCapsLockOff(forceCheck = true)
                    } else {
                        svc.sendKeySuspend(HidDescriptors.KEY_CAPS_LOCK, 0)
                    }
                    delay(120L)
                    if (!isFinishing && !isDestroyed) {
                        runOnUiThread { renderActiveTab() }
                    }
                }
            }.apply {
                minHeight = dp(36)
                minimumHeight = dp(36)
                textSize = 11f
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }
        )
        guardCard.addView(guardRow)

        val statusTv = TextView(this).apply {
            text = lastScriptStatus
            textSize = 11f
            setTextColor(p.accentText)
            setPadding(0, dp(8), 0, 0)
        }
        scriptStatusView = statusTv
        guardCard.addView(statusTv)
        parent.addView(guardCard, cardMargin(12))

        val filterCard = makeCard(p)
        val catScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val catRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        val categories = listOf(
            "all" to "All (${CatalogLibrary.countByCategory("all")})",
            "excel" to "Excel (${CatalogLibrary.countByCategory("excel")})",
            "cmd" to "CMD (${CatalogLibrary.countByCategory("cmd")})",
            "powershell" to "PS (${CatalogLibrary.countByCategory("powershell")})",
            "mouse" to "Mouse (${CatalogLibrary.countByCategory("mouse")})",
            "tests" to "Tests (${CatalogLibrary.countByCategory("tests")})"
        )
        for ((key, label) in categories) {
            val active = catalogCategory == key
            catRow.addView(
                makeBtn(
                    label,
                    if (active) p.accent else p.surface,
                    if (active) Color.WHITE else p.text,
                    if (active) p.accent else p.border,
                    20f
                ) {
                    catalogCategory = key
                    catalogLimit = 25
                    renderActiveTab()
                }.apply {
                    minHeight = dp(38)
                    minimumHeight = dp(38)
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                }
            )
        }
        catScroll.addView(catRow)
        filterCard.addView(catScroll)

        val searchBox = EditText(this).apply {
            hint = "Search 1,000 formulas, CMD, PS, mouse, tests..."
            setText(catalogQuery)
            setHintTextColor(p.muted)
            setTextColor(p.text)
            textSize = 13f
            isSingleLine = true
            background = rounded(p.surface, p.border, 18f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        filterCard.addView(searchBox)

        val wrapCheck = CheckBox(this).apply {
            text = "Wrap PowerShell items for CMD (powershell -Command \"...\")"
            textSize = 11.5f
            isChecked = wrapPsForCmd
            setTextColor(p.text)
        }
        filterCard.addView(wrapCheck, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

        val countTv = TextView(this).apply {
            textSize = 11.5f
            setTextColor(p.muted)
            setPadding(dp(2), dp(6), 0, 0)
        }
        filterCard.addView(countTv)
        parent.addView(filterCard, cardMargin(12))

        val resultsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(resultsBox)

        fun rebuildResults() {
            resultsBox.removeAllViews()
            val allMatches = CatalogLibrary.filter(catalogCategory, catalogQuery, limit = 1000)
            val shown = allMatches.take(catalogLimit)
            countTv.text = "Showing ${shown.size} of ${allMatches.size} clean options"

            if (shown.isEmpty()) {
                val emptyCard = makeCard(p)
                emptyCard.addView(TextView(this).apply {
                    text = "No matches for \"$catalogQuery\". Try another keyword or switch category to All."
                    textSize = 12.5f
                    setTextColor(p.muted)
                })
                resultsBox.addView(emptyCard, cardMargin(10))
                return
            }

            for (item in shown) {
                val effectivePayload = if (wrapPsForCmd && item.category == "powershell") {
                    CatalogLibrary.wrapPowerShellForCmd(item.payload)
                } else {
                    item.payload
                }
                val badgeColor = when (item.category) {
                    "excel" -> Color.parseColor("#10B981")
                    "cmd" -> Color.parseColor("#F59E0B")
                    "powershell" -> Color.parseColor("#06B6D4")
                    "mouse" -> Color.parseColor("#EC4899")
                    else -> p.accent
                }
                val badgeLabel = when (item.category) {
                    "excel" -> "EXCEL"
                    "cmd" -> "CMD"
                    "powershell" -> if (wrapPsForCmd) "PS→CMD" else "PS"
                    "mouse" -> "MOUSE"
                    else -> "TEST"
                }

                val card = makeCard(p)
                val topRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                topRow.addView(TextView(this).apply {
                    text = item.title
                    textSize = 13.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(p.text)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
                topRow.addView(TextView(this).apply {
                    text = badgeLabel
                    textSize = 10f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(badgeColor)
                    background = rounded(withAlpha(badgeColor, 34), withAlpha(badgeColor, 120), 14f, 1)
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                })
                card.addView(topRow)

                card.addView(TextView(this).apply {
                    text = effectivePayload
                    textSize = 11f
                    typeface = Typeface.MONOSPACE
                    setTextColor(Color.parseColor("#E2E8F0"))
                    background = rounded(p.codeBg, p.border, 16f)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

                card.addView(TextView(this).apply {
                    text = item.note
                    textSize = 11f
                    setTextColor(p.muted)
                    setPadding(0, dp(5), 0, dp(8))
                })

                val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                btnRow.addView(
                    makeBtn(
                        if (item.isMousePattern) "Run" else "Type (BT)",
                        p.accent,
                        Color.WHITE,
                        Color.TRANSPARENT,
                        18f
                    ) {
                        runCatalogItemWithDialog(item, effectivePayload)
                    }.apply {
                        minHeight = dp(38)
                        minimumHeight = dp(38)
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f).apply { marginEnd = dp(5) }
                )
                btnRow.addView(
                    makeBtn("+ Queue", p.card, p.text, p.border, 18f) {
                        workflowQueue.add(WorkflowStore.queueItemFromCatalog(item, wrapPsForCmd, 1, typingWpm))
                        WorkflowStore.saveQueue(this, workflowQueue)
                        Toast.makeText(this, "Queued '${item.title}' (#${workflowQueue.size})", Toast.LENGTH_SHORT).show()
                    }.apply {
                        minHeight = dp(38)
                        minimumHeight = dp(38)
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f).apply { marginEnd = dp(5) }
                )
                btnRow.addView(
                    makeBtn("Copy", p.surface, p.text, p.border, 18f) {
                        copyText(item.title, effectivePayload)
                    }.apply {
                        minHeight = dp(38)
                        minimumHeight = dp(38)
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f).apply { marginEnd = dp(5) }
                )
                btnRow.addView(
                    makeBtn("Share", p.surface, p.text, p.border, 18f) {
                        shareText(item.title, effectivePayload)
                    }.apply {
                        minHeight = dp(38)
                        minimumHeight = dp(38)
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.75f)
                )
                card.addView(btnRow)
                resultsBox.addView(card, cardMargin(10))
            }

            if (allMatches.size > shown.size) {
                resultsBox.addView(
                    makeBtn("Show 25 More (${allMatches.size - shown.size} remaining)", p.surface, p.text, p.border, 20f) {
                        catalogLimit += 25
                        rebuildResults()
                    },
                    cardMargin(12)
                )
            }
        }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                catalogQuery = s?.toString().orEmpty()
                catalogLimit = 25
                rebuildResults()
            }
        })
        wrapCheck.setOnCheckedChangeListener { _, checked ->
            wrapPsForCmd = checked
            rebuildResults()
        }

        rebuildResults()
    }

    private fun buildScriptTemplatesSection(parent: LinearLayout, p: Palette) {
        val allScripts = ScriptLibrary.loadCustomScripts(this) + ScriptLibrary.BUILT_IN
        val filtered = if (scriptCategoryFilter == "all") allScripts else allScripts.filter { it.category == scriptCategoryFilter }
        val selected = allScripts.firstOrNull { it.id == selectedScriptId } ?: filtered.firstOrNull() ?: ScriptLibrary.BUILT_IN.first()

        val listCard = makeCard(p)
        val filterScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        listOf("all" to "All", "excel" to "Excel", "powershell" to "PS", "cmd" to "CMD", "python" to "Python", "maintenance" to "System", "custom" to "Custom")
            .forEach { (key, label) ->
                val active = scriptCategoryFilter == key
                filterRow.addView(
                    makeBtn(label, if (active) p.accent else p.surface, if (active) Color.WHITE else p.text, if (active) p.accent else p.border, 20f) {
                        scriptCategoryFilter = key
                        renderActiveTab()
                    }.apply {
                        minHeight = dp(38)
                        minimumHeight = dp(38)
                        setPadding(dp(12), dp(6), dp(12), dp(6))
                    },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = dp(6)
                    }
                )
            }
        filterScroll.addView(filterRow)
        listCard.addView(filterScroll)

        if (filtered.isEmpty()) {
            listCard.addView(TextView(this).apply {
                text = "No scripts here yet. Add a custom script below."
                textSize = 12f
                setTextColor(p.muted)
            })
        } else {
            for (item in filtered) {
                val isSel = item.id == selected.id
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = rounded(
                        if (isSel) withAlpha(p.accent, 38) else p.surface,
                        if (isSel) p.accent else p.border,
                        20f,
                        if (isSel) 3 else 1
                    )
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    setOnClickListener {
                        selectedScriptId = item.id
                        renderActiveTab()
                    }
                }
                val lineCt = ScriptLibrary.lineCount(item.template)
                row.addView(TextView(this).apply {
                    text = "${item.title} · ${item.language.uppercase()} (~$lineCt lines)"
                    textSize = 13f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(p.text)
                })
                row.addView(TextView(this).apply {
                    text = item.summary
                    textSize = 11f
                    setTextColor(p.muted)
                })
                listCard.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            }
        }
        parent.addView(listCard, cardMargin())

        val detailCard = makeCard(p)
        val selectedLines = ScriptLibrary.lineCount(selected.template)
        detailCard.addView(TextView(this).apply {
            text = "${selected.title} (~$selectedLines lines)"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        })
        val targetHintText = when (selected.language) {
            "cmd" -> "Target: Command Prompt (cmd.exe) · # comments skipped"
            "python" -> "Target: Python 3 console (python3 / py) · exact zero-typo typing"
            "vba" -> "Target: Excel VBA Editor (Alt+F11)"
            else -> "Target: PowerShell (NOT cmd.exe) · exact zero-typo typing"
        }
        detailCard.addView(TextView(this).apply {
            text = targetHintText
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(when (selected.language) {
                "cmd" -> p.ok
                "python" -> p.secondary
                else -> p.warn
            })
            setPadding(0, dp(2), 0, dp(4))
        })

        val overrides = scriptVarOverrides.getOrPut(selected.id) { HashMap() }
        val codeView = TextView(this).apply {
            text = ScriptLibrary.resolveCode(selected, overrides)
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E2E8F0"))
            background = rounded(p.codeBg, p.border, 20f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        for (v in selected.variables) {
            detailCard.addView(TextView(this).apply {
                text = v.label
                textSize = 11f
                setTextColor(p.muted)
                setPadding(0, dp(8), 0, dp(4))
            })
            detailCard.addView(EditText(this).apply {
                setText(overrides[v.key] ?: v.defaultValue)
                setTextColor(p.text)
                textSize = 12f
                background = rounded(p.surface, p.border, 16f)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        overrides[v.key] = s?.toString().orEmpty()
                        codeView.text = ScriptLibrary.resolveCode(selected, overrides)
                    }
                })
            })
        }

        detailCard.addView(codeView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        val sStatus = TextView(this).apply {
            text = lastScriptStatus
            textSize = 11f
            setTextColor(p.accentText)
            setPadding(0, dp(8), 0, dp(8))
        }
        scriptStatusView = sStatus
        detailCard.addView(sStatus)

        val runBtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        runBtns.addView(
            makeBtn("Type Script (BT)", p.accent, Color.WHITE, Color.TRANSPARENT, 22f) {
                val resolved = ScriptLibrary.resolveCode(selected, overrides)
                runScriptWithDialog(selected.title, resolved)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(6) }
        )
        if (selected.quickCommand.isNotBlank()) {
            runBtns.addView(
                makeBtn("Quick Cmd", p.surface, p.text, p.border, 22f) {
                    val svc = hidService ?: return@makeBtn
                    if (!svc.isConnected()) {
                        lastScriptStatus = "Connect your PC in Settings -> Bluetooth first."
                        scriptStatusView?.text = lastScriptStatus
                        return@makeBtn
                    }
                    lastScriptStatus = "Typing quick command (exact mode)..."
                    scriptStatusView?.text = lastScriptStatus
                    scope.launch(Dispatchers.IO) {
                        svc.ensureCapsLockOff()
                        svc.typeTextHuman(selected.quickCommand, typingWpm, simulateTypos = false, exactMode = true)
                        delay(80L)
                        svc.sendKeySuspend(HidDescriptors.KEY_ENTER)
                        if (!isFinishing && !isDestroyed) {
                            runOnUiThread {
                                lastScriptStatus = "Command sent cleanly + Enter."
                                scriptStatusView?.text = lastScriptStatus
                            }
                        }
                    }
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
            )
        }
        detailCard.addView(runBtns)

        val utilRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        utilRow.addView(
            makeBtn("+ Queue", withAlpha(p.secondary, 36), p.text, p.secondary, 18f) {
                val resolved = ScriptLibrary.resolveCode(selected, overrides)
                workflowQueue.add(WorkflowStore.queueItemFromScript(selected, resolved, 1, typingWpm))
                WorkflowStore.saveQueue(this, workflowQueue)
                Toast.makeText(this, "Queued '${selected.title}' (#${workflowQueue.size})", Toast.LENGTH_SHORT).show()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f).apply { marginEnd = dp(6) }
        )
        utilRow.addView(
            makeBtn("Copy", p.surface, p.text, p.border, 18f) {
                copyText(selected.title, ScriptLibrary.resolveCode(selected, overrides))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f).apply { marginEnd = dp(6) }
        )
        utilRow.addView(
            makeBtn("Share", p.surface, p.text, p.border, 18f) {
                shareText(selected.title, ScriptLibrary.resolveCode(selected, overrides))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f).apply { marginEnd = dp(6) }
        )
        if (selected.isCustom) {
            utilRow.addView(
                makeBtn("Delete", p.danger, Color.WHITE, p.dangerBorder, 18f) {
                    ScriptLibrary.deleteCustomScript(this, selected.id)
                    selectedScriptId = ScriptLibrary.BUILT_IN.first().id
                    renderActiveTab()
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
            )
        }
        detailCard.addView(utilRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        parent.addView(detailCard, cardMargin())

        val addCard = makeCard(p)
        addCard.addView(TextView(this).apply {
            text = "Add Custom Script"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
            setPadding(0, 0, 0, dp(8))
        })
        val titleInput = EditText(this).apply {
            hint = "Title (e.g. Morning Health Check)"
            setHintTextColor(p.muted)
            setTextColor(p.text)
            background = rounded(p.surface, p.border, 16f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val bodyInput = EditText(this).apply {
            hint = "Paste PowerShell, CMD, or text lines..."
            setHintTextColor(p.muted)
            setTextColor(p.text)
            minLines = 3
            gravity = Gravity.TOP
            background = rounded(p.surface, p.border, 16f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        addCard.addView(titleInput)
        addCard.addView(bodyInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        addCard.addView(
            makeBtn("Save Script", p.accent, Color.WHITE, Color.TRANSPARENT, 22f) {
                val b = bodyInput.text.toString()
                if (b.isBlank()) {
                    Toast.makeText(this, "Enter script text first", Toast.LENGTH_SHORT).show()
                    return@makeBtn
                }
                val saved = ScriptLibrary.saveCustomScript(this, titleInput.text.toString(), "powershell", b)
                selectedScriptId = saved.id
                scriptCategoryFilter = "custom"
                lastScriptStatus = "Saved '${saved.title}'."
                renderActiveTab()
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }
        )
        parent.addView(addCard, cardMargin())
    }

    // ============================== 4. REMOTE ==============================
    @SuppressLint("ClickableViewAccessibility")
    private fun buildRemoteTab(parent: LinearLayout, p: Palette) {
        parent.addView(sectionHeader("Remote", "Direct Bluetooth touchpad, shortcuts, and live typing.", p.highlight, p))

        val padCard = makeCard(p)
        val pad = TextView(this).apply {
            text = "Touchpad\nDrag to move · Tap to click"
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(p.muted)
            background = rounded(p.surface, withAlpha(p.accent, 110), 28f, 2)
        }
        pad.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastPadX = ev.x
                    lastPadY = ev.y
                    padDownTime = System.currentTimeMillis()
                    padMoved = 0f
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ((ev.x - lastPadX) * 1.45f).toInt()
                    val dy = ((ev.y - lastPadY) * 1.45f).toInt()
                    lastPadX = ev.x
                    lastPadY = ev.y
                    padMoved += kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    if (dx != 0 || dy != 0) {
                        hidService?.sendMouseReport(if (dragLocked) 1 else 0, dx, dy, 0)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (System.currentTimeMillis() - padDownTime < 220 && padMoved < 10f && !dragLocked) {
                        scope.launch(Dispatchers.IO) { hidService?.clickMouse(1, false) }
                    }
                }
            }
            true
        }
        padCard.addView(pad, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(230)))

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(
            makeBtn("Left", p.surface, p.text, p.border, 18f) { scope.launch(Dispatchers.IO) { hidService?.clickMouse(1, false) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        btnRow.addView(
            makeBtn("Double", p.surface, p.text, p.border, 18f) { scope.launch(Dispatchers.IO) { hidService?.clickMouse(1, true) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        btnRow.addView(
            makeBtn("Right", p.surface, p.text, p.border, 18f) { scope.launch(Dispatchers.IO) { hidService?.clickMouse(2, false) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        btnRow.addView(
            makeBtn(
                if (dragLocked) "Drag ON" else "Drag",
                if (dragLocked) p.accent else p.surface,
                if (dragLocked) Color.WHITE else p.text,
                if (dragLocked) p.accent else p.border,
                18f
            ) {
                dragLocked = !dragLocked
                hidService?.sendMouseReport(if (dragLocked) 1 else 0, 0, 0, 0)
                renderActiveTab()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        padCard.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        val scrollRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scrollRow.addView(
            makeBtn("Scroll Up", p.surface, p.text, p.border, 18f) { hidService?.sendMouseReport(0, 0, 0, 3) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        )
        scrollRow.addView(
            makeBtn("Scroll Down", p.surface, p.text, p.border, 18f) { hidService?.sendMouseReport(0, 0, 0, -3) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        padCard.addView(scrollRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        parent.addView(padCard, cardMargin())

        val kbCard = makeCard(p)
        val input = EditText(this).apply {
            hint = if (liveTypingMode) "Live typing ON — sends straight to PC" else "Type text to send char-by-char..."
            setHintTextColor(p.muted)
            setTextColor(p.text)
            background = rounded(p.surface, p.border, 18f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        var lastLen = 0
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!liveTypingMode) return
                val cur = s?.toString().orEmpty()
                if (cur.length > lastLen) {
                    val ch = cur.last()
                    HidDescriptors.mapChar(ch)?.let { m ->
                        val mod = if (m.shift) HidDescriptors.MOD_LEFT_SHIFT else 0
                        scope.launch(Dispatchers.IO) { hidService?.sendKeySuspend(m.code, mod) }
                    }
                } else if (cur.length < lastLen) {
                    scope.launch(Dispatchers.IO) { hidService?.sendKeySuspend(HidDescriptors.KEY_BACKSPACE) }
                }
                lastLen = cur.length
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        kbCard.addView(input)

        kbCard.addView(CheckBox(this).apply {
            text = "Instant live typing"
            isChecked = liveTypingMode
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                liveTypingMode = checked
                lastLen = input.text?.length ?: 0
                input.hint = if (checked) "Live typing ON — sends straight to PC" else "Type text to send char-by-char..."
            }
        })

        val modRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "Ctrl" to HidDescriptors.MOD_LEFT_CTRL.toInt(),
            "Alt" to HidDescriptors.MOD_LEFT_ALT.toInt(),
            "Shift" to HidDescriptors.MOD_LEFT_SHIFT.toInt(),
            "Win" to HidDescriptors.MOD_LEFT_GUI.toInt()
        ).forEachIndexed { idx, (name, bit) ->
            val on = (activeMods and bit) != 0
            modRow.addView(
                makeBtn(name, if (on) p.accent else p.surface, if (on) Color.WHITE else p.text, if (on) p.accent else p.border, 18f) {
                    activeMods = activeMods xor bit
                    renderActiveTab()
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) marginEnd = dp(6)
                }
            )
        }
        kbCard.addView(modRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

        val typeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        typeRow.addView(
            makeBtn("Type Text", p.accent, Color.WHITE, Color.TRANSPARENT, 18f) {
                val msg = input.text.toString()
                if (msg.isNotEmpty()) {
                    scope.launch(Dispatchers.IO) { hidService?.typeTextHuman(msg, typingWpm, simulateTypos = false, exactMode = true) }
                    lastLen = 0
                    input.setText("")
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(6) }
        )
        typeRow.addView(
            makeBtn("Enter", p.surface, p.text, p.border, 18f) {
                val mods = activeMods.toByte()
                activeMods = 0
                scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_ENTER, mods) }
                renderActiveTab()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f).apply { marginEnd = dp(6) }
        )
        typeRow.addView(
            makeBtn("Bksp", p.surface, p.text, p.border, 18f) {
                scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_BACKSPACE) }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f)
        )
        kbCard.addView(typeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "Tab" to {
                val mods = activeMods.toByte()
                scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_TAB, mods) }
                Unit
            },
            "Esc" to {
                scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_ESC) }
                Unit
            },
            "Ctrl+S" to {
                scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_S, HidDescriptors.MOD_LEFT_CTRL) }
                Unit
            },
            "Alt+Tab" to {
                scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_TAB, HidDescriptors.MOD_LEFT_ALT) }
                Unit
            }
        ).forEachIndexed { idx, (label, action) ->
            quickRow.addView(
                makeBtn(label, p.surface, p.text, p.border, 18f) { action() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 3) marginEnd = dp(6) }
            )
        }
        kbCard.addView(quickRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        val capsOnRemote = hidService?.isCapsLockOn() == true
        val capsKnownRemote = hidService?.isCapsLockKnown() == true
        val capsBtnText = when {
            capsOnRemote -> "Caps Lock is ON — Tap to Turn OFF"
            capsKnownRemote -> "Caps Lock is OFF (Tap to Toggle)"
            else -> "Toggle PC Caps Lock"
        }
        kbCard.addView(
            makeBtn(
                capsBtnText,
                if (capsOnRemote) p.warn else p.surface,
                if (capsOnRemote) Color.parseColor("#0F172A") else p.text,
                if (capsOnRemote) p.warn else p.border,
                18f
            ) {
                scope.launch(Dispatchers.IO) {
                    hidService?.sendKeySuspend(HidDescriptors.KEY_CAPS_LOCK, 0)
                    delay(120L)
                    if (!isFinishing && !isDestroyed) {
                        runOnUiThread { renderActiveTab() }
                    }
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        )
        parent.addView(kbCard, cardMargin())

        // --- Media Playback, Volume & Browser Tab Controls (Pure Bluetooth HID) ---
        val mediaCard = makeCard(p)
        mediaCard.addView(TextView(this).apply {
            text = "Media, Volume & Browser Tabs"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        })
        mediaCard.addView(TextView(this).apply {
            text = "Works directly over Bluetooth HID Consumer Control & shortcuts. If buttons don't respond on Windows after updating, Forget & re-pair once."
            textSize = 11f
            setTextColor(p.muted)
            setPadding(0, dp(2), 0, dp(8))
        })

        fun addControlRow(items: List<Pair<String, () -> Unit>>, topGapDp: Int = 6, accentIdx: Int = -1) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEachIndexed { idx, (label, act) ->
                val isAcc = idx == accentIdx
                row.addView(
                    makeBtn(
                        label,
                        if (isAcc) p.accent else p.surface,
                        if (isAcc) Color.WHITE else p.text,
                        if (isAcc) p.accent else p.border,
                        16f
                    ) { act() },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx < items.size - 1) marginEnd = dp(6)
                    }
                )
            }
            mediaCard.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(topGapDp)
                }
            )
        }

        // Volume controls (HID Consumer Control)
        addControlRow(
            listOf(
                "Vol -" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_VOL_DOWN) } },
                "Mute" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_MUTE) } },
                "Vol +" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_VOL_UP) } }
            ),
            topGapDp = 0,
            accentIdx = 1
        )
        // Media transport (HID Consumer Control)
        addControlRow(
            listOf(
                "Prev" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_PREV_TRACK) } },
                "Play/Pause" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_PLAY_PAUSE) } },
                "Next" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_NEXT_TRACK) } },
                "Stop" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_STOP) } }
            ),
            accentIdx = 1
        )
        // Seek & display brightness
        addControlRow(
            listOf(
                "Rew" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_REWIND) } },
                "Fwd" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_FAST_FORWARD) } },
                "Bright -" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_BRIGHT_DOWN) } },
                "Bright +" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_BRIGHT_UP) } }
            )
        )
        // Browser tab switching
        val ctrlShift = (HidDescriptors.MOD_LEFT_CTRL.toInt() or HidDescriptors.MOD_LEFT_SHIFT.toInt()).toByte()
        addControlRow(
            listOf(
                "Prev Tab" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_TAB, ctrlShift) } },
                "Next Tab" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_TAB, HidDescriptors.MOD_LEFT_CTRL) } },
                "New Tab" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_T, HidDescriptors.MOD_LEFT_CTRL) } },
                "Close Tab" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_W, HidDescriptors.MOD_LEFT_CTRL) } }
            )
        )
        // Browser navigation
        addControlRow(
            listOf(
                "Reopen" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_T, ctrlShift) } },
                "Back" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_AC_BACK) } },
                "Fwd Page" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_AC_FORWARD) } },
                "Refresh" to { scope.launch(Dispatchers.IO) { hidService?.sendConsumerControl(HidDescriptors.CC_AC_REFRESH) } }
            )
        )
        // Browser video & tab jump controls (YouTube / HTML5 players)
        addControlRow(
            listOf(
                "-10s (J)" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_J) } },
                "Play (K)" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_K) } },
                "+10s (L)" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_L) } },
                "Mute (M)" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_M) } }
            )
        )
        addControlRow(
            listOf(
                "Tab 1" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_1, HidDescriptors.MOD_LEFT_CTRL) } },
                "Tab 2" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_2, HidDescriptors.MOD_LEFT_CTRL) } },
                "Address" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_L, HidDescriptors.MOD_LEFT_CTRL) } },
                "Full (F)" to { scope.launch(Dispatchers.IO) { hidService?.sendKey(HidDescriptors.KEY_F) } }
            )
        )
        parent.addView(mediaCard, cardMargin())

        // --- PC Status Readout (Battery · RAM · Network · Active Media / Tab) ---
        val statusCard = makeCard(p)
        statusCard.addView(TextView(this).apply {
            text = "PC Status (Battery · RAM · Network · Media)"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        })
        statusCard.addView(TextView(this).apply {
            text = lastPcStatusNote
            textSize = 11f
            setTextColor(p.muted)
            setPadding(0, dp(2), 0, dp(8))
        })

        val snap = lastPcStatus
        val metricBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(p.surface, p.border, 16f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        fun addMetricLine(label: String, value: String, valueColor: Int = p.text) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(TextView(this).apply {
                text = label
                textSize = 11.5f
                setTextColor(p.muted)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply {
                text = value
                textSize = 11.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(valueColor)
                gravity = Gravity.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
            metricBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
                bottomMargin = dp(2)
            })
        }
        val batText = when {
            snap == null || !snap.ok || snap.batteryPct == null -> "—"
            snap.charging == true -> "${snap.batteryPct}% (Charging)"
            else -> "${snap.batteryPct}%"
        }
        val ramText = when {
            snap == null || !snap.ok -> "—"
            snap.ramUsedGb != null && snap.ramTotalGb != null && snap.ramUsedPct != null ->
                "${"%.1f".format(snap.ramUsedGb)}/${"%.1f".format(snap.ramTotalGb)} GB (${snap.ramUsedPct}%)"
            snap.ramUsedPct != null -> "${snap.ramUsedPct}%"
            else -> "—"
        }
        val netText = when {
            snap == null || !snap.ok || snap.networkUp == null -> "—"
            snap.networkUp && snap.networkType.isNotBlank() -> "Online (${snap.networkType})"
            snap.networkUp -> "Online"
            else -> "Offline"
        }
        val volText = when {
            snap == null || !snap.ok || snap.volumePct == null -> "—"
            snap.muted == true -> "${snap.volumePct}% (Muted)"
            else -> "${snap.volumePct}%"
        }
        val mediaText = if (snap != null && snap.ok && snap.mediaTitle.isNotBlank()) {
            if (snap.mediaApp.isNotBlank()) "${snap.mediaTitle} · ${snap.mediaApp}" else snap.mediaTitle
        } else "—"
        val tabText = if (snap != null && snap.ok && snap.activeTab.isNotBlank()) snap.activeTab else "—"

        addMetricLine("Battery", batText)
        addMetricLine("RAM / Memory", ramText)
        addMetricLine("Network", netText)
        addMetricLine("Volume", volText)
        addMetricLine("Playing Media", mediaText)
        addMetricLine("Active Tab", tabText)
        statusCard.addView(metricBox)

        statusCard.addView(
            makeBtn("Run Safe Status Readout on PC", p.surface, p.text, p.border, 16f) {
                val check = ScriptGuardrails.validate(PcStatusClient.SAFE_LOCAL_STATUS_CMD)
                if (!check.allowed) {
                    Toast.makeText(this, check.reason, Toast.LENGTH_LONG).show()
                    return@makeBtn
                }
                scope.launch(Dispatchers.IO) {
                    hidService?.typeTextHuman(PcStatusClient.SAFE_LOCAL_STATUS_CMD, typingWpm, simulateTypos = false, exactMode = true)
                    delay(80L)
                    hidService?.sendKeySuspend(HidDescriptors.KEY_ENTER)
                }
                Toast.makeText(this, "Sent anonymous RAM/Battery/Link printout to active PowerShell window.", Toast.LENGTH_SHORT).show()
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        )

        val statusUrlInput = EditText(this).apply {
            setText(PcStatusClient.loadUrl(this@MainActivity))
            hint = "Optional https:// PC status bridge URL"
            setTextColor(p.text)
            setHintTextColor(p.muted)
            textSize = 11.5f
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            background = rounded(p.surface, p.border, 14f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        statusCard.addView(statusUrlInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        val statusBtnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        statusBtnRow.addView(
            makeBtn("Save URL", p.surface, p.text, p.border, 16f) {
                val saved = PcStatusClient.saveUrl(this, statusUrlInput.text.toString())
                if (saved.isSuccess) {
                    lastPcStatusNote = if (saved.getOrThrow().isBlank()) {
                        "Status bridge cleared. Pure Bluetooth HID mode active."
                    } else {
                        "HTTPS status bridge saved. Tap Refresh Status to fetch live PC metrics."
                    }
                    renderActiveTab()
                } else {
                    Toast.makeText(this, saved.exceptionOrNull()?.message ?: "Invalid HTTPS URL", Toast.LENGTH_LONG).show()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        statusBtnRow.addView(
            makeBtn(if (pcStatusBusy) "Reading..." else "Refresh Status", p.accent, Color.WHITE, Color.TRANSPARENT, 16f) {
                if (pcStatusBusy) return@makeBtn
                val saved = PcStatusClient.saveUrl(this, statusUrlInput.text.toString())
                if (saved.isFailure) {
                    lastPcStatusNote = saved.exceptionOrNull()?.message ?: "Invalid HTTPS status URL."
                    renderActiveTab()
                    return@makeBtn
                }
                val url = saved.getOrThrow()
                if (url.isBlank()) {
                    lastPcStatus = null
                    lastPcStatusNote = "Enter an optional HTTPS status endpoint, or use Run Safe Status Readout on PC."
                    renderActiveTab()
                    return@makeBtn
                }
                pcStatusBusy = true
                lastPcStatusNote = "Fetching read-only PC status over HTTPS..."
                renderActiveTab()
                scope.launch {
                    val result = PcStatusClient.fetchStatus(url)
                    pcStatusBusy = false
                    lastPcStatus = result
                    lastPcStatusNote = if (result.ok) {
                        "Live PC status updated."
                    } else {
                        "Status bridge unavailable: ${result.error}"
                    }
                    if (!isFinishing && !isDestroyed) renderActiveTab()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f)
        )
        statusCard.addView(statusBtnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        parent.addView(statusCard, cardMargin())
    }

    // ============================== 5. SETTINGS (THEME + WORKFLOWS + GENERAL + BT) ==============================
    @SuppressLint("MissingPermission")
    private fun buildSettingsTab(parent: LinearLayout, p: Palette) {
        parent.addView(sectionHeader("Settings", "Customize colors, edit preferred workflows, tune defaults & Bluetooth.", p.accent, p))

        // --- A. Theme & Appearance ---
        val themeCard = makeCard(p)
        val themeTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        themeTop.addView(TextView(this).apply {
            text = "Theme & Colors"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        themeTop.addView(
            makeBtn(if (isDarkMode) "Switch to Light" else "Switch to Dark", p.surface, p.text, p.border, 18f) {
                isDarkMode = !isDarkMode
                prefs.edit().putBoolean("dark_mode", isDarkMode).apply()
                rebuildShell()
            }.apply {
                minHeight = dp(38)
                minimumHeight = dp(38)
                setPadding(dp(12), dp(6), dp(12), dp(6))
            }
        )
        themeCard.addView(themeTop)

        val swatchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        AccentTheme.entries.forEachIndexed { idx, theme ->
            val selected = theme == accentTheme
            val c = Color.parseColor(theme.primaryHex)
            swatchRow.addView(
                makeBtn(theme.label, if (selected) c else withAlpha(c, 36), if (selected) Color.WHITE else p.text, if (selected) c else withAlpha(c, 120), 20f) {
                    accentTheme = theme
                    prefs.edit().putString("accent_theme", theme.id).apply()
                    rebuildShell()
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < AccentTheme.entries.size - 1) marginEnd = dp(6)
                }
            )
        }
        themeCard.addView(swatchRow)

        val wpRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        val wpCb = CheckBox(this).apply {
            text = "Shuffling card-deck screensaver"
            textSize = 12f
            isChecked = deckWallpaperEnabled
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                deckWallpaperEnabled = checked
                if (!checked) {
                    deckWallpaperPreview = false
                    deckIdleActive = false
                    cancelDeckIdleTimer()
                } else {
                    resetDeckIdleTimer()
                }
                prefs.edit().putBoolean("deck_wallpaper_enabled", checked).apply()
                syncDeckWallpaperState()
            }
        }
        wpRow.addView(wpCb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        wpRow.addView(
            makeBtn(
                if (deckWallpaperPreview) "Hide Deck" else "Preview",
                if (deckWallpaperPreview) p.accent else p.surface,
                if (deckWallpaperPreview) Color.WHITE else p.text,
                if (deckWallpaperPreview) p.accent else p.border,
                16f
            ) {
                if (!deckWallpaperEnabled) {
                    deckWallpaperEnabled = true
                    prefs.edit().putBoolean("deck_wallpaper_enabled", true).apply()
                }
                deckDismissedForRun = false
                deckWallpaperPreview = !deckWallpaperPreview
                if (deckWallpaperPreview) {
                    cancelDeckIdleTimer()
                } else {
                    deckIdleActive = false
                    resetDeckIdleTimer()
                }
                syncDeckWallpaperState()
                renderActiveTab()
            }.apply {
                minHeight = dp(36)
                minimumHeight = dp(36)
                textSize = 11.5f
                setPadding(dp(12), dp(4), dp(12), dp(4))
            }
        )
        themeCard.addView(wpRow)

        val idleLabel = TextView(this).apply {
            val formatted = if (deckIdleTimeoutSec >= 60) "${deckIdleTimeoutSec / 60}m" else "${deckIdleTimeoutSec}s"
            text = "Idle time before screensaver appears: $formatted (tap screen to drop & reset)"
            textSize = 11f
            setTextColor(p.muted)
            setPadding(dp(2), dp(8), dp(2), dp(4))
        }
        themeCard.addView(idleLabel)

        val idleScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val idleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val idleOptions = listOf(5 to "5s", 10 to "10s", 20 to "20s", 30 to "30s", 60 to "60s", 120 to "2m", 300 to "5m")
        for ((sec, label) in idleOptions) {
            val selected = deckIdleTimeoutSec == sec
            idleRow.addView(
                makeBtn(
                    label,
                    if (selected) p.accent else p.surface,
                    if (selected) Color.WHITE else p.text,
                    if (selected) p.accent else p.border,
                    14f
                ) {
                    deckIdleTimeoutSec = sec
                    prefs.edit().putInt("deck_idle_timeout_sec", sec).apply()
                    deckIdleActive = false
                    resetDeckIdleTimer()
                    syncDeckWallpaperState()
                    renderActiveTab()
                }.apply {
                    minHeight = dp(34)
                    minimumHeight = dp(34)
                    textSize = 11.5f
                    setPadding(dp(12), dp(4), dp(12), dp(4))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                }
            )
        }
        idleScroll.addView(idleRow)
        themeCard.addView(idleScroll)
        parent.addView(themeCard, cardMargin())

        // --- B. Preferred Workflows Editor ---
        val wfCard = makeCard(p)
        val wfHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        wfHeader.addView(TextView(this).apply {
            text = "Preferred Workflows (${workflows.size})"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wfHeader.addView(
            makeBtn("+ Add", p.accent, Color.WHITE, Color.TRANSPARENT, 18f) {
                showWorkflowEditorDialog(null)
            }.apply {
                minHeight = dp(38)
                minimumHeight = dp(38)
                setPadding(dp(14), dp(6), dp(14), dp(6))
            }
        )
        wfCard.addView(wfHeader)
        wfCard.addView(TextView(this).apply {
            text = "Tap Edit to tweak timing, WPM, color, or mode. Use sets it as your active Home workflow."
            textSize = 11.5f
            setTextColor(p.muted)
            setPadding(0, dp(4), 0, dp(10))
        })

        for (item in workflows) {
            val itemColor = safeColor(item.colorHex, p.accent)
            val isAct = item.id == activeWorkflowId
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(
                    if (isAct) withAlpha(itemColor, 30) else p.surface,
                    if (isAct) itemColor else p.border,
                    22f,
                    if (isAct) 3 else 1
                )
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }
            val topLine = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topLine.addView(View(this).apply {
                background = rounded(itemColor, Color.TRANSPARENT, 99f)
            }, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) })
            topLine.addView(TextView(this).apply {
                text = item.name + if (isAct) " (Active)" else ""
                textSize = 13.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.text)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(topLine)
            row.addView(TextView(this).apply {
                text = item.summary()
                textSize = 11f
                setTextColor(p.muted)
                setPadding(dp(18), dp(2), 0, dp(8))
            })

            val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            btns.addView(
                makeBtn("Use", if (isAct) itemColor else p.card, if (isAct) Color.WHITE else p.text, itemColor, 16f) {
                    applyWorkflowFields(item, save = true)
                    lastSimStatus = "Loaded '${item.name}'."
                    activeTab = AppTab.HOME
                    renderActiveTab()
                }.apply {
                    minHeight = dp(36)
                    minimumHeight = dp(36)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            )
            btns.addView(
                makeBtn("Edit", p.card, p.text, p.border, 16f) {
                    showWorkflowEditorDialog(item)
                }.apply {
                    minHeight = dp(36)
                    minimumHeight = dp(36)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            )
            btns.addView(
                makeBtn("Delete", p.danger, Color.WHITE, Color.TRANSPARENT, 16f) {
                    workflows = WorkflowStore.delete(this, item.id)
                    if (activeWorkflowId == item.id) {
                        workflows.firstOrNull()?.let { applyWorkflowFields(it, save = true) }
                    }
                    renderActiveTab()
                }.apply {
                    minHeight = dp(36)
                    minimumHeight = dp(36)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
            )
            row.addView(btns)
            wfCard.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }

        wfCard.addView(
            makeBtn("Reset Default Workflows", p.surface, p.muted, p.border, 18f) {
                workflows = WorkflowStore.resetDefaults(this)
                applyWorkflowFields(workflows.first(), save = true)
                Toast.makeText(this, "Workflows reset to defaults", Toast.LENGTH_SHORT).show()
                renderActiveTab()
            }.apply {
                minHeight = dp(38)
                minimumHeight = dp(38)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) }
        )
        parent.addView(wfCard, cardMargin())

        // --- C. General Settings ---
        val genCard = makeCard(p)
        genCard.addView(TextView(this).apply {
            text = "General Settings"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
            setPadding(0, 0, 0, dp(8))
        })

        val wpmLabel = TextView(this).apply {
            text = "Default typing speed: $typingWpm WPM"
            textSize = 12.5f
            setTextColor(p.muted)
        }
        genCard.addView(wpmLabel)
        genCard.addView(SeekBar(this).apply {
            max = 88
            progress = (typingWpm - 22).coerceIn(0, 88)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    typingWpm = (22 + value).coerceIn(22, 110)
                    wpmLabel.text = "Default typing speed: $typingWpm WPM"
                    saveDefaultSimPrefs()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        genCard.addView(TextView(this).apply {
            text = "Default cooldown: ${simIntervalMin}s - ${simIntervalMax}s"
            textSize = 12f
            setTextColor(p.muted)
            setPadding(0, dp(10), 0, dp(6))
        })
        val intRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Fast" to (4 to 10), "Normal" to (6 to 18), "Relaxed" to (15 to 40)).forEachIndexed { idx, (label, pair) ->
            val on = simIntervalMin == pair.first
            intRow.addView(
                makeBtn(label, if (on) p.accent else p.surface, if (on) Color.WHITE else p.text, if (on) p.accent else p.border, 18f) {
                    simIntervalMin = pair.first
                    simIntervalMax = pair.second
                    saveDefaultSimPrefs()
                    renderActiveTab()
                }.apply { minHeight = dp(38); minimumHeight = dp(38) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 2) marginEnd = dp(6) }
            )
        }
        genCard.addView(intRow)

        genCard.addView(TextView(this).apply {
            text = "Default session duration"
            textSize = 12f
            setTextColor(p.muted)
            setPadding(0, dp(10), 0, dp(6))
        })
        val durRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(0 to "Forever", -1 to "25-45m*", 60 to "1h", 240 to "4h").forEachIndexed { idx, (mins, label) ->
            val on = simDurationMin == mins
            durRow.addView(
                makeBtn(label, if (on) p.accent else p.surface, if (on) Color.WHITE else p.text, if (on) p.accent else p.border, 18f) {
                    simDurationMin = mins
                    saveDefaultSimPrefs()
                    renderActiveTab()
                }.apply { minHeight = dp(38); minimumHeight = dp(38) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 3) marginEnd = dp(6) }
            )
        }
        genCard.addView(durRow)

        genCard.addView(CheckBox(this).apply {
            text = "Ask Safe Target Check before starting"
            isChecked = askSafeTargetCheck
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                askSafeTargetCheck = checked
                prefs.edit().putBoolean("ask_safe_target", checked).apply()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        genCard.addView(CheckBox(this).apply {
            text = "Keep phone screen awake"
            isChecked = keepScreenAwake
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                keepScreenAwake = checked
                prefs.edit().putBoolean("keep_screen_awake", checked).apply()
                applyScreenWakeLock()
            }
        })

        genCard.addView(CheckBox(this).apply {
            text = "Variable scroll bursts & re-read scroll-back"
            isChecked = simScrollBack
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                simScrollBack = checked
                saveDefaultSimPrefs()
            }
        })

        genCard.addView(CheckBox(this).apply {
            text = "Dead-zone reading rests (15-90s still)"
            isChecked = simDeadZoneResting
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                simDeadZoneResting = checked
                saveDefaultSimPrefs()
            }
        })

        genCard.addView(CheckBox(this).apply {
            text = "Safe shortcuts (off = Laptop Keyboard Priority)"
            isChecked = simSafeShortcuts
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                simSafeShortcuts = checked
                saveDefaultSimPrefs()
            }
        })

        // Typo simulation + ratio slider (0–30%)
        val typoLabel = TextView(this).apply {
            text = "Typo ratio: $typoRatioPct% (text/notes only, formulas stay exact)"
            textSize = 11.5f
            setTextColor(p.muted)
            setPadding(dp(28), 0, 0, dp(2))
        }
        val typoBar = SeekBar(this).apply {
            max = 30
            progress = typoRatioPct.coerceIn(0, 30)
            isEnabled = simulateTypos
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    typoRatioPct = value.coerceIn(0, 30)
                    typoLabel.text = "Typo ratio: $typoRatioPct% (text/notes only, formulas stay exact)"
                    if (fromUser) saveDefaultSimPrefs()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        genCard.addView(CheckBox(this).apply {
            text = "Simulate occasional typos + Backspace fix"
            isChecked = simulateTypos
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                simulateTypos = checked
                typoBar.isEnabled = checked
                saveDefaultSimPrefs()
            }
        })
        genCard.addView(typoLabel)
        genCard.addView(typoBar)

        // Mixed capital/lowercase jumble + ratio slider (0–40%)
        val jumbleLabel = TextView(this).apply {
            text = "Mixed case ratio: $caseJumbleRatioPct% (text/notes only)"
            textSize = 11.5f
            setTextColor(p.muted)
            setPadding(dp(28), 0, 0, dp(2))
        }
        val jumbleBar = SeekBar(this).apply {
            max = 40
            progress = caseJumbleRatioPct.coerceIn(0, 40)
            isEnabled = caseJumbleEnabled
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    caseJumbleRatioPct = value.coerceIn(0, 40)
                    jumbleLabel.text = "Mixed case ratio: $caseJumbleRatioPct% (text/notes only)"
                    if (fromUser) saveDefaultSimPrefs()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        genCard.addView(CheckBox(this).apply {
            text = "Jumble mixed capital & small letters"
            isChecked = caseJumbleEnabled
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                caseJumbleEnabled = checked
                jumbleBar.isEnabled = checked
                saveDefaultSimPrefs()
            }
        })
        genCard.addView(jumbleLabel)
        genCard.addView(jumbleBar)

        genCard.addView(CheckBox(this).apply {
            text = "Work-hours schedule (9:00-17:00 + 5m breaks)"
            isChecked = simWorkHours
            setTextColor(p.text)
            setOnCheckedChangeListener { _, checked ->
                simWorkHours = checked
                saveDefaultSimPrefs()
            }
        })
        parent.addView(genCard, cardMargin())

        // --- D. Bluetooth & Paired PC ---
        val btCard = makeCard(p)
        btSectionAnchor = btCard

        val btHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        btHeader.addView(TextView(this).apply {
            text = "Bluetooth & Paired PC"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        btHeader.addView(makeBtn("Refresh", p.surface, p.text, p.border, 18f) {
            hidService?.ensureHidInitialized()
            refreshPairedDevicesUi()
        }.apply {
            minHeight = dp(38)
            minimumHeight = dp(38)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        })
        btCard.addView(btHeader)

        val targetTv = TextView(this).apply {
            text = "Selected: none"
            textSize = 11.5f
            setTextColor(p.accentText)
            setPadding(0, dp(6), 0, dp(10))
        }
        selectedTargetView = targetTv
        btCard.addView(targetTv)

        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        deviceListContainer = listBox
        btCard.addView(listBox)

        val btActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btActions.addView(
            makeBtn("Connect", p.accent, Color.WHITE, Color.TRANSPARENT, 18f) {
                val addr = selectedDeviceAddress
                if (addr.isNullOrBlank()) {
                    Toast.makeText(this, "Tap a paired device first", Toast.LENGTH_SHORT).show()
                } else {
                    hidService?.connectToDevice(addr)
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f).apply { marginEnd = dp(6) }
        )
        btActions.addView(
            makeBtn("Pair New", p.surface, p.text, p.border, 18f) {
                try {
                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180)
                    }
                    startActivity(intent)
                } catch (e: SecurityException) {
                    ErrorLogger.report(
                        this,
                        "PERMISSION",
                        "Bluetooth discoverable blocked",
                        e.message ?: "Missing Bluetooth permission to become discoverable.",
                        "Grant Nearby devices / Bluetooth permission in Android Settings."
                    )
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        btActions.addView(
            makeBtn("Disconnect", p.surface, p.text, p.border, 18f) {
                hidService?.disconnectCurrent()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        btCard.addView(btActions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        val helpRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        helpRow.addView(
            makeBtn("Reset HID Profile", p.surface, p.text, p.border, 18f) {
                hidService?.resetAndReregisterHid()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        )
        helpRow.addView(
            makeBtn("BT Settings", p.surface, p.text, p.border, 18f) {
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        btCard.addView(helpRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        val diagTv = TextView(this).apply {
            text = lastDiagnosticsText
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#94A3B8"))
            background = rounded(p.codeBg, p.border, 18f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        diagnosticsView = diagTv
        btCard.addView(diagTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        btCard.addView(TextView(this).apply {
            text = "PC sees a standard 'Wireless Keyboard & Mouse' HID combo peripheral. Pre-paired before installing? Forget the PC on BOTH phone & Windows, keep this app open until HID is ready, tap Pair New, and re-pair."
            textSize = 11f
            setTextColor(p.warn)
            setPadding(dp(2), dp(8), dp(2), 0)
        })

        parent.addView(btCard, cardMargin())

        // --- E. Error Log & Notification Center Alerts ---
        val errCard = makeCard(p)
        val errHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        errHeader.addView(TextView(this).apply {
            text = "Error Log & Alerts"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        errHeader.addView(makeBtn("Test Alert", p.danger, Color.WHITE, p.dangerBorder, 18f) {
            ErrorLogger.report(
                this,
                "TEST",
                "Notification Center check",
                "Bluetooth error alerts are working on this phone.",
                "If BT fails to pair or connect, the exact reason will pop up here.",
                dedupWindowMs = 0L
            )
        }.apply {
            minHeight = dp(36)
            minimumHeight = dp(36)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        })
        errCard.addView(errHeader)

        errCard.addView(TextView(this).apply {
            val notifOk = ErrorLogger.hasNotificationPermission(this@MainActivity)
            text = if (notifOk) {
                "Errors automatically post to your phone's Notification Center with the reason and fix."
            } else {
                "Notifications blocked! Enable Notifications for Joker BT in Android Settings to see popup error reasons."
            }
            textSize = 11.5f
            setTextColor(if (notifOk) p.muted else p.warn)
            setPadding(0, dp(6), 0, dp(8))
        })

        val errTv = TextView(this).apply {
            text = ErrorLogger.formatExport(ErrorLogger.loadAll(this@MainActivity))
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E2E8F0"))
            background = rounded(p.codeBg, p.border, 18f)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        errorLogView = errTv
        errCard.addView(errTv)

        val errBtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        errBtns.addView(
            makeBtn("Copy", p.surface, p.text, p.border, 18f) {
                copyText("Error Log", ErrorLogger.formatExport(ErrorLogger.loadAll(this)))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        errBtns.addView(
            makeBtn("Share", p.surface, p.text, p.border, 18f) {
                shareText("Joker BT Error Log", ErrorLogger.formatExport(ErrorLogger.loadAll(this)))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        errBtns.addView(
            makeBtn("Clear", p.surface, p.muted, p.border, 18f) {
                ErrorLogger.clearAll(this)
                Toast.makeText(this, "Error log cleared", Toast.LENGTH_SHORT).show()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
        )
        errCard.addView(errBtns, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        parent.addView(errCard, cardMargin())

        // --- E2. Online Updates & Add-ons (GitHub Pages) ---
        val (curVerCode, curVerName) = getAppVersionInfo()
        val pagesCard = makeCard(p)
        pagesCard.addView(TextView(this).apply {
            text = "Updates & Add-ons (GitHub Pages)"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        })
        pagesCard.addView(TextView(this).apply {
            text = "Installed APK: v$curVerName (build $curVerCode) · HTTPS-only · Guardrail-filtered JSON packs"
            textSize = 11.5f
            setTextColor(p.muted)
            setPadding(0, dp(3), 0, dp(8))
        })

        val pagesUrlInput = EditText(this).apply {
            setText(GitHubPagesClient.loadBaseUrl(this@MainActivity))
            hint = "https://<owner>.github.io/<repo>"
            setTextColor(p.text)
            setHintTextColor(p.muted)
            textSize = 12f
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            background = rounded(p.surface, p.border, 16f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        pagesCard.addView(pagesUrlInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val urlRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        urlRow.addView(
            makeBtn("Save URL", p.surface, p.text, p.border, 16f) {
                val res = GitHubPagesClient.saveBaseUrl(this, pagesUrlInput.text.toString())
                if (res.isSuccess) {
                    Toast.makeText(this, "GitHub Pages URL saved", Toast.LENGTH_SHORT).show()
                    renderActiveTab()
                } else {
                    Toast.makeText(this, res.exceptionOrNull()?.message ?: "Invalid URL", Toast.LENGTH_LONG).show()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        urlRow.addView(
            makeBtn(if (updateCheckBusy) "Checking..." else "Check Updates", p.accent, Color.WHITE, Color.TRANSPARENT, 16f) {
                if (updateCheckBusy) return@makeBtn
                val saveAttempt = GitHubPagesClient.saveBaseUrl(this, pagesUrlInput.text.toString())
                if (saveAttempt.isFailure) {
                    lastUpdateStatusText = saveAttempt.exceptionOrNull()?.message ?: "Invalid HTTPS GitHub Pages URL."
                    renderActiveTab()
                    return@makeBtn
                }
                val base = saveAttempt.getOrThrow()
                updateCheckBusy = true
                lastUpdateStatusText = "Checking $base/apk/manifest.json ..."
                renderActiveTab()
                scope.launch {
                    val result = GitHubPagesClient.checkForUpdate(base, curVerCode, curVerName)
                    updateCheckBusy = false
                    lastUpdateResult = result
                    lastUpdateStatusText = when {
                        !result.ok -> "Update check failed: ${result.error}"
                        result.hasUpdate -> "Update available: v${result.latestVersionName} (build ${result.latestVersionCode})"
                        else -> "Up to date: v$curVerName (build $curVerCode)"
                    }
                    if (!isFinishing && !isDestroyed) renderActiveTab()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f)
        )
        pagesCard.addView(urlRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        val updRes = lastUpdateResult
        pagesCard.addView(TextView(this).apply {
            text = buildString {
                append(lastUpdateStatusText)
                if (updRes != null && updRes.ok) {
                    if (updRes.publishedAt.isNotBlank()) append("\nPublished: ${updRes.publishedAt}")
                    if (updRes.notes.isNotBlank()) append("\nNotes: ${updRes.notes}")
                    if (updRes.sha256.isNotBlank()) {
                        append("\nSHA-256: ${updRes.sha256.take(16)}...${updRes.sha256.takeLast(12)}")
                    } else {
                        append("\nSHA-256: Not published yet (run GitHub Actions APK build)")
                    }
                }
            }
            textSize = 11f
            setTextColor(
                when {
                    updRes != null && !updRes.ok -> p.warn
                    updRes != null && updRes.hasUpdate -> p.ok
                    else -> p.muted
                }
            )
            background = rounded(p.surface, p.border, 14f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        if (updRes != null && updRes.ok && updRes.hasUpdate && updRes.apkUrl.isNotBlank()) {
            pagesCard.addView(
                makeBtn("Download APK v${updRes.latestVersionName}", p.ok, Color.WHITE, Color.TRANSPARENT, 16f) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updRes.apkUrl))
                        startActivity(intent)
                    } catch (_: Throwable) {
                        Toast.makeText(this, "Could not open browser for APK download.", Toast.LENGTH_LONG).show()
                    }
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
            )
        }

        pagesCard.addView(
            makeBtn(
                if (apkVerifyBusy) "Computing SHA-256..." else "Verify Downloaded APK (SHA-256)",
                p.surface,
                p.text,
                p.border,
                16f
            ) {
                if (apkVerifyBusy) return@makeBtn
                try {
                    apkVerifyLauncher.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
                } catch (_: Throwable) {
                    Toast.makeText(this, "Could not open file picker for APK verification.", Toast.LENGTH_LONG).show()
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
        )

        if (lastApkVerifyText.isNotBlank()) {
            pagesCard.addView(TextView(this).apply {
                text = lastApkVerifyText
                textSize = 11f
                setTextColor(
                    when (lastApkVerifyOk) {
                        true -> p.ok
                        false -> p.warn
                        null -> p.muted
                    }
                )
                background = rounded(p.surface, p.border, 12f)
                setPadding(dp(10), dp(7), dp(10), dp(7))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        }

        val addonHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }
        addonHeader.addView(TextView(this).apply {
            text = "Online Add-ons (Pure Terminal)"
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addonHeader.addView(
            makeBtn(if (addonCatalogBusy) "Loading..." else "Browse Add-ons", p.surface, p.text, p.border, 16f) {
                if (addonCatalogBusy) return@makeBtn
                val saveAttempt = GitHubPagesClient.saveBaseUrl(this, pagesUrlInput.text.toString())
                if (saveAttempt.isFailure) {
                    lastAddonStatusText = saveAttempt.exceptionOrNull()?.message ?: "Invalid HTTPS GitHub Pages URL."
                    renderActiveTab()
                    return@makeBtn
                }
                val base = saveAttempt.getOrThrow()
                addonCatalogBusy = true
                lastAddonStatusText = "Loading add-on index from GitHub Pages..."
                renderActiveTab()
                scope.launch {
                    val cat = GitHubPagesClient.fetchAddonCatalog(base)
                    addonCatalogBusy = false
                    if (cat.ok) {
                        remoteAddons = cat.addons
                        lastAddonStatusText = if (cat.addons.isEmpty()) {
                            "No add-ons published yet on GitHub Pages."
                        } else {
                            "Found ${cat.addons.size} add-on pack(s). All scripts are checked by Guardrails."
                        }
                    } else {
                        lastAddonStatusText = "Could not load add-ons: ${cat.error}"
                    }
                    if (!isFinishing && !isDestroyed) renderActiveTab()
                }
            }.apply {
                minHeight = dp(36)
                minimumHeight = dp(36)
                setPadding(dp(12), dp(6), dp(12), dp(6))
            }
        )
        pagesCard.addView(addonHeader)

        pagesCard.addView(TextView(this).apply {
            text = lastAddonStatusText
            textSize = 11f
            setTextColor(p.muted)
            setPadding(0, dp(2), 0, dp(6))
        })

        val installedAddons = AddonStore.listInstalled(this)
        val installedById = installedAddons.associateBy { it.id }

        for (summary in remoteAddons) {
            val existing = installedById[summary.id]
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(p.surface, p.border, 14f)
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }
            val metaCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            metaCol.addView(TextView(this).apply {
                text = "${summary.name} · v${summary.version}"
                textSize = 12.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.text)
            })
            metaCol.addView(TextView(this).apply {
                text = summary.description.ifBlank { "${summary.category} pack (${summary.itemCount} items)" }
                textSize = 10.5f
                setTextColor(p.muted)
                setPadding(0, dp(2), dp(6), 0)
            })
            row.addView(metaCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(
                makeBtn(
                    if (existing != null) "Update" else "Install",
                    if (existing != null) p.surface else p.accent,
                    if (existing != null) p.text else Color.WHITE,
                    if (existing != null) p.border else Color.TRANSPARENT,
                    14f
                ) {
                    val base = GitHubPagesClient.loadBaseUrl(this)
                    lastAddonStatusText = "Installing ${summary.name}..."
                    renderActiveTab()
                    scope.launch {
                        val res = GitHubPagesClient.installAddon(this@MainActivity, base, summary)
                        lastAddonStatusText = if (res.ok) {
                            "Installed ${summary.name}: ${res.keptCount} safe item(s)" +
                                if (res.blockedCount > 0) " (${res.blockedCount} blocked by guardrails)." else "."
                        } else {
                            "Install failed: ${res.error}"
                        }
                        if (!isFinishing && !isDestroyed) renderActiveTab()
                    }
                }.apply {
                    minHeight = dp(36)
                    minimumHeight = dp(36)
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                }
            )
            pagesCard.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        }

        if (installedAddons.isNotEmpty()) {
            pagesCard.addView(TextView(this).apply {
                text = "Installed Packs (${installedAddons.size})"
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.accentText)
                setPadding(0, dp(10), 0, dp(4))
            })
            for (addon in installedAddons) {
                val iRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(p.surface, p.border, 14f)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                }
                val iCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                iCol.addView(TextView(this).apply {
                    text = "${addon.name} (v${addon.version})"
                    textSize = 12f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(p.text)
                })
                iCol.addView(TextView(this).apply {
                    text = "${addon.items.size} safe item(s) · ${addon.category}"
                    textSize = 10.5f
                    setTextColor(p.muted)
                })
                iRow.addView(iCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                iRow.addView(
                    makeBtn("+ Queue", p.accent, Color.WHITE, Color.TRANSPARENT, 14f) {
                        val (items, blocked) = AddonStore.toQueueItems(addon, typingWpm)
                        if (items.isNotEmpty()) {
                            workflowQueue.addAll(items)
                            WorkflowStore.saveQueue(this, workflowQueue)
                            val msg = "Added ${items.size} item(s) from ${addon.name} to Queue" +
                                if (blocked > 0) " ($blocked blocked)." else "."
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, "No safe items available to queue.", Toast.LENGTH_SHORT).show()
                        }
                    }.apply {
                        minHeight = dp(34)
                        minimumHeight = dp(34)
                        setPadding(dp(10), dp(4), dp(10), dp(4))
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
                    }
                )
                iRow.addView(
                    makeBtn("Remove", p.surface, p.muted, p.border, 14f) {
                        AddonStore.remove(this, addon.id)
                        Toast.makeText(this, "Removed ${addon.name}", Toast.LENGTH_SHORT).show()
                        renderActiveTab()
                    }.apply {
                        minHeight = dp(34)
                        minimumHeight = dp(34)
                        setPadding(dp(10), dp(4), dp(10), dp(4))
                    }
                )
                pagesCard.addView(iRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
            }
        }
        parent.addView(pagesCard, cardMargin())

        // --- F. Help & Onboarding Tutorial ---
        val guideCard = makeCard(p)
        val guideRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val guideCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        guideCol.addView(TextView(this).apply {
            text = "Help & Feature Tutorial"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
        })
        guideCol.addView(TextView(this).apply {
            text = "Replay the 7-step tour covering Bluetooth setup, Queue Marathon, 1,000 scripts, Replay, Remote, and Safety alerts."
            textSize = 11.5f
            setTextColor(p.muted)
            setPadding(0, dp(3), dp(8), 0)
        })
        guideRow.addView(guideCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        guideRow.addView(makeBtn("Start Tour", p.accent, Color.WHITE, Color.TRANSPARENT, 18f) {
            showOnboardingTutorial()
        }.apply {
            minHeight = dp(40)
            minimumHeight = dp(40)
            setPadding(dp(14), dp(6), dp(14), dp(6))
        })
        guideCard.addView(guideRow)
        parent.addView(guideCard, cardMargin())

        refreshPairedDevicesUi()
    }

    private fun getAppVersionInfo(): Pair<Long, String> {
        return try {
            val info = packageManager.getPackageInfo(packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            code to (info.versionName ?: "1.0.0")
        } catch (_: Throwable) {
            1L to "1.0.0"
        }
    }

    private fun maybeShowOnboarding() {
        if (!prefs.getBoolean("onboarding_completed_v1", false)) {
            rootScroll?.post {
                if (!isFinishing && !isDestroyed) {
                    showOnboardingTutorial()
                }
            }
        }
    }

    private data class OnboardingStep(
        val badge: String,
        val title: String,
        val subtitle: String,
        val colorHex: String,
        val bullets: List<String>
    )

    private fun showOnboardingTutorial() {
        val p = palette()
        val steps = listOf(
            OnboardingStep(
                badge = "WELCOME",
                title = "Welcome to Joker BT",
                subtitle = "100% on-phone Bluetooth HID keyboard & mouse simulation.",
                colorHex = "#8B5CF6",
                bullets = listOf(
                    "Runs directly on your Android phone with no PC driver, relay server, or cables needed.",
                    "Foreground service keeps Bluetooth alive during long sessions with live battery and status info.",
                    "Tap the ? button in the top bar anytime to reopen this quick guide."
                )
            ),
            OnboardingStep(
                badge = "BLUETOOTH",
                title = "Pair & Connect Your PC",
                subtitle = "Registers as a standard Wireless Keyboard & Mouse HID combo.",
                colorHex = "#06B6D4",
                bullets = listOf(
                    "To Windows or macOS, your phone presents as a standard Bluetooth 'Wireless Keyboard & Mouse' peripheral.",
                    "Go to Settings → Bluetooth & Paired PC, pick your PC from the paired list, and tap Connect.",
                    "Use Pair New to become discoverable or Reset HID Profile if your PC was paired before installing."
                )
            ),
            OnboardingStep(
                badge = "HOME TAB",
                title = "1,000 Workflows & Unlimited Queue",
                subtitle = "Run any workflow, complex script, or unlimited loop marathon.",
                colorHex = "#10B981",
                bullets = listOf(
                    "Browse, search, run, or queue all 1,000 Catalog workflows and multi-step Complex Scripts right inside Workflows.",
                    "Queue any number of items (no 20-step cap) and loop 1×–1,000×, Forever, or for 2h–12h with automatic gaps.",
                    "Tick an optional post-completion action on start to Run a Command, Sleep, Hibernate, or Shut down your PC when done."
                )
            ),
            OnboardingStep(
                badge = "SCRIPTS TAB",
                title = "1,000 Options + Complex Scripts",
                subtitle = "Longer multi-phase Excel, PowerShell, CMD, Mouse & Test suites.",
                colorHex = "#F59E0B",
                bullets = listOf(
                    "Includes 1,000 quick actions plus longer, safe, non-destructive multi-phase scripts (50–100+ lines).",
                    "Caps Lock LED detection keeps uppercase/lowercase accurate so commands and formulas never get mangled.",
                    "Clean exact typing delivers zero simulated typos and authentic physical keyboard/mouse HID timing."
                )
            ),
            OnboardingStep(
                badge = "REPLAY TAB",
                title = "File Replay (.xlsx, .csv, .ps1, .bat)",
                subtitle = "Stream local files straight from your phone.",
                colorHex = "#EC4899",
                bullets = listOf(
                    "Pick any spreadsheet or script saved on your phone to replay rows or commands step-by-step.",
                    "Skips comment lines automatically, shows a live progress bar, and paces typing smoothly.",
                    "Always focus a safe target window before starting blind Bluetooth typing."
                )
            ),
            OnboardingStep(
                badge = "REMOTE TAB",
                title = "Remote Trackpad & Live Typing",
                subtitle = "Turn your phone into a wireless desk controller.",
                colorHex = "#3B82F6",
                bullets = listOf(
                    "Touchpad supports smooth movement, tap-to-click, right-click, double-click, drag lock, and scrolling.",
                    "Send modifier combos (Ctrl, Alt, Win, Shift), quick shortcuts, or type text char-by-char.",
                    "Great for focusing the right PC window right before starting a script or marathon."
                )
            ),
            OnboardingStep(
                badge = "SETTINGS TAB",
                title = "Themes, Workflows & Alerts",
                subtitle = "Personalize Joker and monitor connection health.",
                colorHex = "#E11D48",
                bullets = listOf(
                    "Switch Dark or Light mode and choose Joker, Cyan, Crimson, or Emerald accent palettes.",
                    "Create, edit, or delete preferred workflows and toggle safe-target checks and default speeds.",
                    "Inspect, copy, share, or test popup alerts inside Error Log & Alerts."
                )
            )
        )

        var stepIdx = 0
        val dialog = AlertDialog.Builder(this).create()
        val markDone = {
            prefs.edit().putBoolean("onboarding_completed_v1", true).apply()
        }

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(p.card, p.border, 24f, 1)
            setPadding(dp(18), dp(18), dp(18), dp(16))
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badgeView = TextView(this).apply {
            textSize = 10.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        topRow.addView(badgeView)
        topRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val counterView = TextView(this).apply {
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.muted)
        }
        topRow.addView(counterView)
        wrapper.addView(topRow)

        val titleView = TextView(this).apply {
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.text)
            setPadding(0, dp(12), 0, dp(2))
        }
        wrapper.addView(titleView)

        val subtitleView = TextView(this).apply {
            textSize = 12.5f
            setTextColor(p.muted)
            setPadding(0, 0, 0, dp(12))
        }
        wrapper.addView(subtitleView)

        val bulletsScroll = ScrollView(this)
        val bulletsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(p.surface, p.border, 16f, 1)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        bulletsScroll.addView(bulletsBox)
        wrapper.addView(
            bulletsScroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val dotsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(14))
        }
        wrapper.addView(dotsRow)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        lateinit var renderStep: () -> Unit

        val skipBtn = makeBtn("Skip", p.surface, p.muted, p.border, 16f) {
            markDone()
            dialog.dismiss()
        }.apply {
            minHeight = dp(42)
            minimumHeight = dp(42)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        val backBtn = makeBtn("Back", p.surface, p.text, p.border, 16f) {
            if (stepIdx > 0) {
                stepIdx--
                renderStep()
            }
        }.apply {
            minHeight = dp(42)
            minimumHeight = dp(42)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        val nextBtn = makeBtn("Next", p.accent, Color.WHITE, Color.TRANSPARENT, 16f) {
            if (stepIdx < steps.lastIndex) {
                stepIdx++
                renderStep()
            } else {
                markDone()
                dialog.dismiss()
            }
        }.apply {
            minHeight = dp(42)
            minimumHeight = dp(42)
            setPadding(dp(16), dp(6), dp(16), dp(6))
        }

        btnRow.addView(skipBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        btnRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        btnRow.addView(backBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        btnRow.addView(nextBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        wrapper.addView(btnRow)

        renderStep = {
            val s = steps[stepIdx]
            val accentCol = Color.parseColor(s.colorHex)
            badgeView.text = s.badge
            badgeView.background = rounded(accentCol, Color.TRANSPARENT, 99f)
            counterView.text = "${stepIdx + 1} / ${steps.size}"
            titleView.text = s.title
            subtitleView.text = s.subtitle

            bulletsBox.removeAllViews()
            s.bullets.forEachIndexed { idx, line ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.TOP
                    setPadding(0, if (idx == 0) 0 else dp(9), 0, 0)
                }
                val dot = View(this).apply {
                    background = rounded(accentCol, Color.TRANSPARENT, 99f)
                }
                row.addView(dot, LinearLayout.LayoutParams(dp(7), dp(7)).apply {
                    topMargin = dp(6)
                    marginEnd = dp(10)
                })
                row.addView(TextView(this).apply {
                    text = line
                    textSize = 13f
                    setLineSpacing(dp(2).toFloat(), 1f)
                    setTextColor(p.text)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                bulletsBox.addView(row)
            }

            dotsRow.removeAllViews()
            steps.forEachIndexed { i, _ ->
                val active = i == stepIdx
                val pill = View(this).apply {
                    background = rounded(
                        if (active) accentCol else p.border,
                        Color.TRANSPARENT,
                        99f
                    )
                    setOnClickListener {
                        stepIdx = i
                        renderStep()
                    }
                }
                dotsRow.addView(pill, LinearLayout.LayoutParams(dp(if (active) 22 else 8), dp(8)).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                })
            }

            backBtn.visibility = if (stepIdx == 0) View.GONE else View.VISIBLE
            skipBtn.visibility = if (stepIdx == steps.lastIndex) View.GONE else View.VISIBLE
            nextBtn.text = if (stepIdx == steps.lastIndex) "Get Started" else "Next"
            nextBtn.background = rounded(accentCol, Color.TRANSPARENT, 16f)
        }

        renderStep()
        dialog.setView(wrapper)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.setOnCancelListener { markDone() }
        dialog.show()
    }

    private fun showWorkflowEditorDialog(existing: WorkflowStore.PreferredWorkflow?) {
        val p = palette()
        val scroll = ScrollView(this)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        scroll.addView(form)

        var chosenMode = existing?.mode ?: "excel"
        var chosenColor = existing?.colorHex ?: accentTheme.primaryHex
        var chosenDur = existing?.durationMinutes ?: 0

        form.addView(TextView(this).apply { text = "Workflow Name"; textSize = 12f; setTextColor(p.muted) })
        val nameInput = EditText(this).apply {
            setText(existing?.name ?: "")
            hint = "e.g. Afternoon Excel + Research"
        }
        form.addView(nameInput)

        form.addView(TextView(this).apply { text = "Base Routine"; textSize = 12f; setTextColor(p.muted); setPadding(0, dp(10), 0, dp(4)) })
        val modeSpinner = Spinner(this).apply {
            val labels = WorkflowStore.AVAILABLE_MODES.map { it.second }
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, labels)
            val startIdx = WorkflowStore.AVAILABLE_MODES.indexOfFirst { it.first == chosenMode }.coerceAtLeast(0)
            setSelection(startIdx)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(av: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    chosenMode = WorkflowStore.AVAILABLE_MODES.getOrNull(pos)?.first ?: "excel"
                }
                override fun onNothingSelected(av: AdapterView<*>?) {}
            }
        }
        form.addView(modeSpinner)

        form.addView(TextView(this).apply { text = "Accent Color"; textSize = 12f; setTextColor(p.muted); setPadding(0, dp(10), 0, dp(4)) })
        val colorSpinner = Spinner(this).apply {
            val labels = WorkflowStore.COLOR_OPTIONS.map { it.first }
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, labels)
            val startIdx = WorkflowStore.COLOR_OPTIONS.indexOfFirst { it.second.equals(chosenColor, true) }.coerceAtLeast(0)
            setSelection(startIdx)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(av: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    chosenColor = WorkflowStore.COLOR_OPTIONS.getOrNull(pos)?.second ?: "#8B5CF6"
                }
                override fun onNothingSelected(av: AdapterView<*>?) {}
            }
        }
        form.addView(colorSpinner)

        form.addView(TextView(this).apply { text = "Typing Speed (WPM, 22-110)"; textSize = 12f; setTextColor(p.muted); setPadding(0, dp(10), 0, 0) })
        val wpmInput = EditText(this).apply {
            setText((existing?.typingWpm ?: typingWpm).toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        form.addView(wpmInput)

        val rangeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val minCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        minCol.addView(TextView(this).apply { text = "Min pause (s)"; textSize = 11.5f; setTextColor(p.muted) })
        val minInput = EditText(this).apply {
            setText((existing?.intervalMinSec ?: simIntervalMin).toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        minCol.addView(minInput)
        val maxCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        maxCol.addView(TextView(this).apply { text = "Max pause (s)"; textSize = 11.5f; setTextColor(p.muted) })
        val maxInput = EditText(this).apply {
            setText((existing?.intervalMaxSec ?: simIntervalMax).toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        maxCol.addView(maxInput)
        rangeRow.addView(minCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        rangeRow.addView(maxCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        form.addView(rangeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        val durOptions = listOf(0 to "Continuous", -1 to "Random 25-45 min", 30 to "30 min", 60 to "1 hour", 240 to "4 hours")
        form.addView(TextView(this).apply { text = "Duration"; textSize = 12f; setTextColor(p.muted); setPadding(0, dp(8), 0, dp(4)) })
        val durSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, durOptions.map { it.second })
            setSelection(durOptions.indexOfFirst { it.first == chosenDur }.coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(av: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    chosenDur = durOptions.getOrNull(pos)?.first ?: 0
                }
                override fun onNothingSelected(av: AdapterView<*>?) {}
            }
        }
        form.addView(durSpinner)

        val cbScroll = CheckBox(this).apply { text = "Variable scroll bursts"; isChecked = existing?.scrollBack ?: true }
        val cbRest = CheckBox(this).apply { text = "Dead-zone reading rests (15-90s)"; isChecked = existing?.deadZoneResting ?: true }
        val cbShort = CheckBox(this).apply { text = "Safe shortcuts (Ctrl+Tab, Alt+Tab, Ctrl+F)"; isChecked = existing?.safeShortcuts ?: true }
        val cbWork = CheckBox(this).apply { text = "Work-hours schedule (9:00-17:00)"; isChecked = existing?.workHoursEnabled ?: false }
        form.addView(cbScroll)
        form.addView(cbRest)
        form.addView(cbShort)
        form.addView(cbWork)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Add Preferred Workflow" else "Edit Workflow")
            .setView(scroll)
            .setPositiveButton("Save") { _, _ ->
                val name = nameInput.text.toString().trim().ifBlank { "My Workflow" }
                val minS = (minInput.text.toString().toIntOrNull() ?: 6).coerceIn(2, 120)
                val maxS = (maxInput.text.toString().toIntOrNull() ?: 18).coerceIn(minS, 180)
                val wpm = (wpmInput.text.toString().toIntOrNull() ?: 48).coerceIn(22, 110)
                val updated = WorkflowStore.PreferredWorkflow(
                    id = existing?.id ?: WorkflowStore.newId(),
                    name = name,
                    mode = chosenMode,
                    colorHex = chosenColor,
                    intervalMinSec = minS,
                    intervalMaxSec = maxS,
                    durationMinutes = chosenDur,
                    typingWpm = wpm,
                    simulateTypos = false,
                    scrollBack = cbScroll.isChecked,
                    deadZoneResting = cbRest.isChecked,
                    safeShortcuts = cbShort.isChecked,
                    workHoursEnabled = cbWork.isChecked
                )
                workflows = WorkflowStore.upsert(this, updated)
                if (existing == null || activeWorkflowId == updated.id) {
                    applyWorkflowFields(updated, save = true)
                }
                Toast.makeText(this, "Saved '$name'", Toast.LENGTH_SHORT).show()
                renderActiveTab()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun refreshPairedDevicesUi() {
        val listBox = deviceListContainer ?: return
        val targetTv = selectedTargetView ?: return
        val p = palette()
        val svc = hidService
        listBox.removeAllViews()

        if (!hasBluetoothConnectPermission()) {
            listBox.addView(TextView(this).apply {
                text = "Bluetooth permission needed to list paired devices."
                textSize = 12f
                setTextColor(p.muted)
                setPadding(dp(4), dp(8), dp(4), dp(8))
            })
            return
        }

        if (svc == null || !svc.isBluetoothEnabled()) {
            listBox.addView(TextView(this).apply {
                text = "Bluetooth is off. Turn it on to select your PC."
                textSize = 12f
                setTextColor(p.warn)
                setPadding(dp(4), dp(8), dp(4), dp(8))
            })
            listBox.addView(makeBtn("Turn On Bluetooth", p.accent, Color.WHITE, Color.TRANSPARENT, 18f) {
                try {
                    startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                } catch (e: SecurityException) {
                    ErrorLogger.report(
                        this,
                        "PERMISSION",
                        "Bluetooth enable blocked",
                        e.message ?: "Missing Bluetooth permission to enable Bluetooth.",
                        "Grant Nearby devices / Bluetooth permission in Android Settings."
                    )
                }
            })
            targetTv.text = "Selected: none (Bluetooth off)"
            return
        }

        val devices = svc.getPairedDevices()
        if (devices.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "No paired devices yet. Tap Pair New to pair from Windows."
                textSize = 12f
                setTextColor(p.muted)
                setPadding(dp(4), dp(8), dp(4), dp(8))
            })
            targetTv.text = "Selected: none"
            return
        }

        if (selectedDeviceAddress == null || devices.none { it.address == selectedDeviceAddress }) {
            selectedDeviceAddress = devices.firstOrNull { it.isConnected }?.address
                ?: devices.firstOrNull { it.isComputer }?.address
                ?: devices.first().address
            prefs.edit().putString("selected_bt_address", selectedDeviceAddress).apply()
        }

        val sel = devices.firstOrNull { it.address == selectedDeviceAddress }
        targetTv.text = if (sel != null) {
            "Selected: ${sel.name}${if (sel.isConnected) " — CONNECTED" else ""}"
        } else {
            "Selected: none"
        }

        for (dev in devices) {
            val isSel = dev.address == selectedDeviceAddress
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(
                    if (isSel) withAlpha(p.accent, 38) else p.surface,
                    if (dev.isConnected) p.ok else if (isSel) p.accent else p.border,
                    20f,
                    if (dev.isConnected || isSel) 3 else 1
                )
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener {
                    selectedDeviceAddress = dev.address
                    prefs.edit().putString("selected_bt_address", dev.address).apply()
                    refreshPairedDevicesUi()
                }
            }
            val tCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            tCol.addView(TextView(this).apply {
                text = "${dev.name}${if (dev.isComputer) " · PC" else ""}"
                textSize = 13.5f
                setTypeface(typeface, if (isSel || dev.isConnected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(p.text)
            })
            tCol.addView(TextView(this).apply {
                text = dev.address
                textSize = 10.5f
                setTextColor(p.muted)
            })
            val badge = TextView(this).apply {
                text = when {
                    dev.isConnected -> "Connected"
                    dev.isConnecting -> "Connecting..."
                    isSel -> "Selected"
                    else -> "Select"
                }
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(
                    when {
                        dev.isConnected -> p.ok
                        dev.isConnecting -> p.warn
                        isSel -> p.accent
                        else -> p.muted
                    }
                )
            }
            row.addView(tCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(badge)
            listBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }
    }

    private fun verifyDownloadedApk(uri: Uri) {
        if (apkVerifyBusy) return
        apkVerifyBusy = true
        lastApkVerifyOk = null
        lastApkVerifyText = "Computing SHA-256 checksum of selected APK..."
        renderActiveTab()
        scope.launch {
            val res = GitHubPagesClient.computeSha256(this@MainActivity, uri)
            apkVerifyBusy = false
            if (res.isFailure) {
                lastApkVerifyOk = false
                lastApkVerifyText = "Could not hash APK: ${res.exceptionOrNull()?.message ?: "read error"}"
            } else {
                val actual = res.getOrThrow()
                val expected = lastUpdateResult?.sha256.orEmpty()
                if (expected.isBlank()) {
                    lastApkVerifyOk = null
                    lastApkVerifyText = "Computed APK SHA-256 (tap Check Updates once CI publishes a manifest hash to compare):\n$actual"
                } else if (GitHubPagesClient.verifyApkHash(expected, actual)) {
                    lastApkVerifyOk = true
                    lastApkVerifyText = "SHA-256 VERIFIED — APK matches GitHub Pages manifest exactly.\n${actual.take(24)}...${actual.takeLast(12)}"
                } else {
                    lastApkVerifyOk = false
                    lastApkVerifyText = "SHA-256 MISMATCH — do NOT install this file!\nExpected: ${expected.take(18)}...\nActual:   ${actual.take(18)}..."
                }
            }
            if (!isFinishing && !isDestroyed) renderActiveTab()
        }
    }

    private fun loadUploadedFileOnPhone(uri: Uri) {
        lastReplayStatus = "Reading file locally on phone..."
        replayStatusView?.text = lastReplayStatus
        scope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    FileReplayEngine.parseUri(contentResolver, uri)
                }
                parsedFile = parsed
                selectedSheetName = parsed.firstSheetName()
                replayColumnMode = parsed.sourceType == "script"
                replayProgressPct = 0
                lastReplayStatus = "Loaded '${parsed.fileName}' — ready to type over BT."
                activeTab = AppTab.REPLAY
                renderActiveTab()
            } catch (err: Throwable) {
                val msg = err.message ?: "unsupported format"
                lastReplayStatus = "Could not read file: $msg"
                replayStatusView?.text = lastReplayStatus
                ErrorLogger.report(
                    this@MainActivity,
                    "FILE_REPLAY",
                    "Failed to open file",
                    msg,
                    "Use a valid .xlsx, .csv, .ps1, .bat, or .txt file stored on the phone."
                )
            }
        }
    }
}
