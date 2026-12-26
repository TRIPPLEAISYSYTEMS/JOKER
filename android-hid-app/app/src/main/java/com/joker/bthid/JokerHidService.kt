package com.joker.bthid

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.random.Random

@SuppressLint("MissingPermission")
class JokerHidService : Service() {

    data class PairedDeviceInfo(
        val address: String,
        val name: String,
        val isComputer: Boolean,
        val isConnected: Boolean,
        val isConnecting: Boolean
    )

    companion object {
        const val ACTION_PAUSE_TOGGLE = "com.joker.bthid.ACTION_PAUSE_TOGGLE"
        const val ACTION_STOP = "com.joker.bthid.ACTION_STOP"
        private const val HID_MIN_GAP_MS = 6L
        private const val HID_FLUSH_INTERVAL_MS = 10 * 60 * 1000L
    }

    data class RunSnapshot(
        val running: Boolean,
        val paused: Boolean,
        val queueRunning: Boolean,
        val activeQueueIndex: Int,
        val activeQueueRound: Int,
        val workflowStartMs: Long,
        val kind: String, // "idle" | "single" | "queue" | "catalog" | "script" | "replay"
        val statusText: String
    )

    private val binder = LocalBinder()
    private val executor = Executors.newSingleThreadExecutor()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var workflowJob: Job? = null
    private var hidDevice: BluetoothHidDevice? = null
    private var connectedHost: BluetoothDevice? = null
    private var connectingAddress: String? = null
    private var pendingConnectAddress: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var statusListener: ((String, Boolean) -> Unit)? = null
    private var logListener: ((String) -> Unit)? = null
    private var runStateListener: ((RunSnapshot) -> Unit)? = null
    private var hidRegistered = false
    private var sawConnectingBeforeDisconnect = false
    private val paused = AtomicBoolean(false)
    private var lastStatusMessage = "Initializing Bluetooth HID..."
    private val recentLogs = ArrayDeque<String>()
    private var lastSendFailLogMs = 0L
    @Volatile private var capsLockOn = false
    @Volatile private var capsLockKnown = false
    @Volatile private var pendingReregister = false
    @Volatile private var lastHidReportMs = 0L
    @Volatile private var lastFlushMs = 0L
    @Volatile private var queueRunning = false
    @Volatile private var activeQueueIndex = -1
    @Volatile private var activeQueueRound = 1
    @Volatile private var workflowStartMs = 0L
    @Volatile private var runKind = "idle"
    @Volatile private var lastRunStatus = "Ready"

    inner class LocalBinder : Binder() {
        fun getService(): JokerHidService = this@JokerHidService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        ErrorLogger.ensureChannel(this)
        startForegroundWithNotification("Ready — running in background")
        acquireWakeLock()
        initBluetoothHid(forceReregister = false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_TOGGLE -> {
                if (isWorkflowRunning()) {
                    val nowPaused = togglePause()
                    lastRunStatus = if (nowPaused) "Paused from notification." else "Resumed from notification."
                    emitRunState()
                }
            }
            ACTION_STOP -> {
                panicStop()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        workflowJob?.cancel()
        workflowJob = null
        sendReleaseAll()
        serviceScope.cancel()
        try {
            hidDevice?.unregisterApp()
        } catch (_: Throwable) {
        }
        releaseWakeLock()
        executor.shutdownNow()
    }

    fun isWorkflowRunning(): Boolean = workflowJob?.isActive == true

    fun getRunSnapshot(): RunSnapshot = RunSnapshot(
        running = isWorkflowRunning(),
        paused = paused.get(),
        queueRunning = queueRunning,
        activeQueueIndex = activeQueueIndex,
        activeQueueRound = activeQueueRound,
        workflowStartMs = workflowStartMs,
        kind = runKind,
        statusText = lastRunStatus
    )

    fun setRunStateListener(listener: ((RunSnapshot) -> Unit)?) {
        runStateListener = listener
        listener?.invoke(getRunSnapshot())
    }

    private fun emitRunState() {
        runStateListener?.invoke(getRunSnapshot())
    }

    private fun updateRunStatus(msg: String, kind: String = runKind) {
        runKind = kind
        lastRunStatus = msg
        emitRunState()
    }

    fun panicStop() {
        workflowJob?.cancel()
        workflowJob = null
        paused.set(false)
        queueRunning = false
        activeQueueIndex = -1
        workflowStartMs = 0L
        runKind = "idle"
        lastRunStatus = "Stopped — all Bluetooth input halted."
        sendReleaseAll()
        updateForegroundText(
            if (isConnected()) "Connected to ${connectedHost?.name ?: "PC"} — Idle"
            else "Ready — Idle"
        )
        emitRunState()
    }

    fun startSingleWorkflow(
        wfName: String,
        cfg: HumanWorkflows.SimulatorConfig,
        completionCfg: WorkflowStore.CompletionConfig
    ) {
        workflowJob?.cancel()
        paused.set(false)
        queueRunning = false
        activeQueueIndex = -1
        workflowStartMs = System.currentTimeMillis()
        lastFlushMs = workflowStartMs
        runKind = "single"
        lastRunStatus = "Running '$wfName' at ${cfg.typingWpm} WPM..."
        HumanWorkflows.clearSkipRequest()
        updateForegroundText("Running: $wfName")
        emitRunState()
        workflowJob = serviceScope.launch {
            try {
                HumanWorkflows.runSimulator(this@JokerHidService, cfg, completionCfg) { step ->
                    updateRunStatus(step, "single")
                }
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    ErrorLogger.report(
                        this@JokerHidService,
                        "WORKFLOW",
                        "Workflow stopped by error",
                        t.message ?: t.javaClass.simpleName,
                        "Check Bluetooth connection and retry."
                    )
                }
            } finally {
                sendReleaseAll()
                val myJob = coroutineContext[Job]
                if (workflowJob === myJob) {
                    workflowStartMs = 0L
                    runKind = "idle"
                    updateForegroundText(
                        if (isConnected()) "Connected to ${connectedHost?.name ?: "PC"} — Idle"
                        else "Ready — Idle"
                    )
                    emitRunState()
                }
            }
        }
    }

    fun startQueue(
        snapshot: List<WorkflowStore.QueueItem>,
        settingsSnap: WorkflowStore.QueueSettings,
        completionCfg: WorkflowStore.CompletionConfig
    ) {
        workflowJob?.cancel()
        paused.set(false)
        queueRunning = true
        activeQueueIndex = 0
        activeQueueRound = 1
        workflowStartMs = System.currentTimeMillis()
        lastFlushMs = workflowStartMs
        runKind = "queue"
        lastRunStatus = "Starting ${snapshot.size} queued items..."
        HumanWorkflows.clearSkipRequest()
        updateForegroundText("Queue running (${snapshot.size} items)")
        emitRunState()
        workflowJob = serviceScope.launch {
            try {
                HumanWorkflows.runWorkflowQueue(this@JokerHidService, snapshot, settingsSnap, completionCfg) { prog ->
                    activeQueueIndex = prog.stepIndex
                    activeQueueRound = prog.round
                    lastRunStatus = prog.statusText
                    emitRunState()
                }
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    ErrorLogger.report(
                        this@JokerHidService,
                        "QUEUE",
                        "Workflow queue stopped by error",
                        t.message ?: t.javaClass.simpleName,
                        "Check Bluetooth connection and restart the queue."
                    )
                }
            } finally {
                sendReleaseAll()
                val myJob = coroutineContext[Job]
                if (workflowJob === myJob) {
                    queueRunning = false
                    activeQueueIndex = -1
                    workflowStartMs = 0L
                    runKind = "idle"
                    updateForegroundText(
                        if (isConnected()) "Connected to ${connectedHost?.name ?: "PC"} — Idle"
                        else "Ready — Idle"
                    )
                    emitRunState()
                }
            }
        }
    }

    fun startCatalogAction(
        title: String,
        payload: String,
        isMousePattern: Boolean,
        pressEnter: Boolean,
        wpm: Int,
        completionCfg: WorkflowStore.CompletionConfig
    ) {
        workflowJob?.cancel()
        paused.set(false)
        queueRunning = false
        activeQueueIndex = -1
        workflowStartMs = System.currentTimeMillis()
        lastFlushMs = workflowStartMs
        runKind = "catalog"
        lastRunStatus = "Running '$title'..."
        HumanWorkflows.clearSkipRequest()
        updateForegroundText("Running: $title")
        emitRunState()
        workflowJob = serviceScope.launch {
            try {
                HumanWorkflows.runCatalogItemOnce(
                    service = this@JokerHidService,
                    title = title,
                    payload = payload,
                    isMousePattern = isMousePattern,
                    pressEnter = pressEnter,
                    wpm = wpm,
                    repeatCount = 1,
                    pauseBetweenSec = 1
                ) { step ->
                    updateRunStatus(step, "catalog")
                }
                if (completionCfg.action != WorkflowStore.CompletionAction.NONE) {
                    HumanWorkflows.performCompletionAction(this@JokerHidService, completionCfg) { step ->
                        updateRunStatus(step, "catalog")
                    }
                } else {
                    updateRunStatus("Done: $title", "catalog")
                }
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    ErrorLogger.report(
                        this@JokerHidService,
                        "CATALOG",
                        "Workflow action failed",
                        t.message ?: t.javaClass.simpleName,
                        "Check Bluetooth connection and retry."
                    )
                }
            } finally {
                sendReleaseAll()
                val myJob = coroutineContext[Job]
                if (workflowJob === myJob) {
                    workflowStartMs = 0L
                    runKind = "idle"
                    updateForegroundText(
                        if (isConnected()) "Connected to ${connectedHost?.name ?: "PC"} — Idle"
                        else "Ready — Idle"
                    )
                    emitRunState()
                }
            }
        }
    }

    fun startScriptReplay(
        title: String,
        resolvedCode: String,
        wpm: Int,
        completionCfg: WorkflowStore.CompletionConfig
    ) {
        val (safeLines, blockedCount) = ScriptGuardrails.sanitizeScriptLines(resolvedCode)
        if (safeLines.isEmpty()) {
            updateRunStatus("Blocked by guardrails: no allowed terminal lines in '$title'.", "script")
            return
        }
        val rows = safeLines.map { listOf(it) }
        workflowJob?.cancel()
        paused.set(false)
        queueRunning = false
        activeQueueIndex = -1
        workflowStartMs = System.currentTimeMillis()
        lastFlushMs = workflowStartMs
        runKind = "script"
        val prefix = if (blockedCount > 0) "($blockedCount unsafe skipped) " else ""
        lastRunStatus = "${prefix}Running script: $title..."
        updateForegroundText("Script: $title")
        emitRunState()
        workflowJob = serviceScope.launch {
            try {
                replayRowsToLaptop(
                    rows = rows,
                    columnMode = true,
                    wpm = wpm,
                    simulateTypos = false,
                    countdownSec = 4,
                    exactMode = true,
                    skipComments = true
                ) { msg ->
                    updateRunStatus(msg, "script")
                }
                if (completionCfg.action != WorkflowStore.CompletionAction.NONE) {
                    HumanWorkflows.performCompletionAction(this@JokerHidService, completionCfg) { step ->
                        updateRunStatus(step, "script")
                    }
                }
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    ErrorLogger.report(
                        this@JokerHidService,
                        "SCRIPT",
                        "Script replay error",
                        t.message ?: t.javaClass.simpleName,
                        "Check Bluetooth connection and retry."
                    )
                }
            } finally {
                sendReleaseAll()
                val myJob = coroutineContext[Job]
                if (workflowJob === myJob) {
                    workflowStartMs = 0L
                    runKind = "idle"
                    updateForegroundText(
                        if (isConnected()) "Connected to ${connectedHost?.name ?: "PC"} — Idle"
                        else "Ready — Idle"
                    )
                    emitRunState()
                }
            }
        }
    }

    fun startFileReplay(
        rows: List<List<String>>,
        columnMode: Boolean,
        wpm: Int,
        simulateTypos: Boolean,
        typoRatioPct: Int,
        caseJumbleEnabled: Boolean,
        caseJumbleRatioPct: Int,
        countdownSec: Int,
        exactMode: Boolean,
        skipComments: Boolean
    ) {
        workflowJob?.cancel()
        paused.set(false)
        queueRunning = false
        activeQueueIndex = -1
        workflowStartMs = System.currentTimeMillis()
        lastFlushMs = workflowStartMs
        runKind = "replay"
        lastRunStatus = "Starting file replay..."
        updateForegroundText("File replay active")
        emitRunState()
        workflowJob = serviceScope.launch {
            try {
                replayRowsToLaptop(
                    rows = rows,
                    columnMode = columnMode,
                    wpm = wpm,
                    simulateTypos = simulateTypos,
                    countdownSec = countdownSec,
                    exactMode = exactMode,
                    skipComments = skipComments,
                    typoRatioPct = typoRatioPct,
                    caseJumbleEnabled = caseJumbleEnabled,
                    caseJumbleRatioPct = caseJumbleRatioPct
                ) { msg ->
                    updateRunStatus(msg, "replay")
                }
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    ErrorLogger.report(
                        this@JokerHidService,
                        "REPLAY",
                        "File replay error",
                        t.message ?: t.javaClass.simpleName,
                        "Check Bluetooth connection and retry."
                    )
                }
            } finally {
                sendReleaseAll()
                val myJob = coroutineContext[Job]
                if (workflowJob === myJob) {
                    workflowStartMs = 0L
                    runKind = "idle"
                    updateForegroundText(
                        if (isConnected()) "Connected to ${connectedHost?.name ?: "PC"} — Idle"
                        else "Ready — Idle"
                    )
                    emitRunState()
                }
            }
        }
    }

    fun setStatusListener(listener: (String, Boolean) -> Unit) {
        statusListener = listener
        syncExistingConnection()
        listener(lastStatusMessage, isConnected())
    }

    fun setLogListener(listener: (String) -> Unit) {
        logListener = listener
        listener(getLogSummary())
    }

    fun getLogSummary(): String {
        return synchronized(recentLogs) {
            if (recentLogs.isEmpty()) "Diagnostics: waiting for Bluetooth HID events..."
            else recentLogs.joinToString("\n")
        }
    }

    private fun logEvent(line: String) {
        synchronized(recentLogs) {
            recentLogs.addLast("• $line")
            while (recentLogs.size > 6) {
                recentLogs.removeFirst()
            }
        }
        logListener?.invoke(getLogSummary())
    }

    fun isConnected(): Boolean = connectedHost != null && hidDevice != null

    fun isHidRegistered(): Boolean = hidRegistered

    fun isCapsLockOn(): Boolean = capsLockOn

    fun isCapsLockKnown(): Boolean = capsLockKnown

    fun connectedAddress(): String? = connectedHost?.address

    fun isBluetoothEnabled(): Boolean {
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        return adapter != null && adapter.isEnabled
    }

    private fun syncExistingConnection() {
        val hid = hidDevice ?: return
        try {
            val active = hid.getDevicesMatchingConnectionStates(intArrayOf(BluetoothProfile.STATE_CONNECTED))
            if (active.isNotEmpty()) {
                connectedHost = active.first()
                connectingAddress = null
                lastStatusMessage = "Connected to ${connectedHost?.name ?: connectedHost?.address}"
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * Re-tries registering the HID profile after permissions are granted or Bluetooth is enabled.
     */
    fun ensureHidInitialized() {
        if (hidDevice == null || !hidRegistered) {
            initBluetoothHid(forceReregister = false)
        } else {
            syncExistingConnection()
        }
    }

    /**
     * Cleanly unregisters and re-registers the Bluetooth HID SDP profile.
     * Useful after removing/re-pairing a Windows PC so Android advertises fresh HID records.
     */
    fun resetAndReregisterHid() {
        logEvent("Resetting Bluetooth HID profile...")
        val hid = hidDevice
        if (hid != null) {
            pendingReregister = true
            hidRegistered = false
            connectedHost = null
            connectingAddress = null
            val unregistered = try {
                hid.unregisterApp()
            } catch (_: Throwable) {
                false
            }
            if (!unregistered) {
                pendingReregister = false
                registerHidApp(hid)
            }
        } else {
            initBluetoothHid(forceReregister = true)
        }
    }

    /**
     * Lists every paired (bonded) Bluetooth device on the phone, sorting connected & computer
     * devices first so the target PC sits right at the top.
     */
    fun getPairedDevices(): List<PairedDeviceInfo> {
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        syncExistingConnection()
        val activeAddr = connectedHost?.address
        val pendingAddr = connectingAddress
        return try {
            adapter.bondedDevices.orEmpty().map { dev ->
                val major = dev.bluetoothClass?.majorDeviceClass
                val isComputer = major == BluetoothClass.Device.Major.COMPUTER
                val safeName = try {
                    dev.name?.takeIf { it.isNotBlank() } ?: "Unknown Device"
                } catch (_: Throwable) {
                    "Unknown Device"
                }
                PairedDeviceInfo(
                    address = dev.address,
                    name = safeName,
                    isComputer = isComputer,
                    isConnected = dev.address == activeAddr,
                    isConnecting = dev.address == pendingAddr && dev.address != activeAddr
                )
            }.sortedWith(
                compareByDescending<PairedDeviceInfo> { it.isConnected }
                    .thenByDescending { it.isConnecting }
                    .thenByDescending { it.isComputer }
                    .thenBy { it.name.lowercase() }
            )
        } catch (t: Throwable) {
            ErrorLogger.report(
                this,
                "BT_LIST",
                "Could not read paired devices",
                t.message ?: "Bluetooth permission denied or system error.",
                "Grant Nearby devices / Bluetooth permission in Android Settings."
            )
            emptyList()
        }
    }

    /**
     * Connects to the exact paired device chosen by the user.
     * Queues the connection automatically if the HID profile is still registering.
     */
    fun connectToDevice(address: String): Boolean {
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: run {
            notifyStatus("Bluetooth adapter not available", false)
            ErrorLogger.report(
                this,
                "BT_ADAPTER",
                "Bluetooth unavailable",
                "This device returned a null Bluetooth adapter.",
                "Verify Bluetooth hardware is enabled and restart the app."
            )
            return false
        }
        if (!adapter.isEnabled) {
            notifyStatus("Turn on Bluetooth on your phone first", false)
            ErrorLogger.report(
                this,
                "BT_OFF",
                "Bluetooth is turned off",
                "Cannot connect to your PC while phone Bluetooth is disabled.",
                "Turn on Bluetooth from Quick Settings and tap Connect again."
            )
            return false
        }

        val target = adapter.bondedDevices.orEmpty().firstOrNull { it.address.equals(address, ignoreCase = true) }
            ?: run {
                notifyStatus("Device not in paired list — tap Refresh or Pair New", false)
                logEvent("Target $address not found in bondedDevices")
                ErrorLogger.report(
                    this,
                    "BT_PAIRING",
                    "Selected PC not paired",
                    "Device ($address) was not found in Android's paired devices list.",
                    "Open Settings -> Bluetooth, tap Refresh, or pair the PC again."
                )
                return false
            }

        val hid = hidDevice
        if (hid == null || !hidRegistered) {
            pendingConnectAddress = target.address
            connectingAddress = target.address
            logEvent("HID not ready yet — queued connect for ${target.name ?: target.address}")
            notifyStatus("Preparing Bluetooth HID — will auto-connect to ${target.name ?: target.address}...", false)
            initBluetoothHid(forceReregister = false)
            return false
        }

        // Check if already connected to this exact PC
        try {
            val state = hid.getConnectionState(target)
            if (state == BluetoothProfile.STATE_CONNECTED) {
                connectedHost = target
                connectingAddress = null
                logEvent("Already connected to ${target.name ?: target.address}")
                notifyStatus("Connected to ${target.name ?: target.address}", true)
                return true
            }
        } catch (_: Throwable) {
        }

        // Disconnect a different host before switching
        val previous = connectedHost
        if (previous != null && !previous.address.equals(target.address, ignoreCase = true)) {
            logEvent("Disconnecting previous host ${previous.name ?: previous.address}")
            try {
                hid.disconnect(previous)
            } catch (_: Throwable) {
            }
        }

        pendingConnectAddress = null
        connectingAddress = target.address
        sawConnectingBeforeDisconnect = false
        logEvent("Calling hid.connect(${target.name ?: target.address})...")
        notifyStatus("Connecting to ${target.name ?: target.address}...", false)

        return try {
            val started = hid.connect(target)
            if (!started) {
                connectingAddress = null
                logEvent("hid.connect() returned FALSE — PC may lack HID pairing record")
                notifyStatus(
                    "Could not start HID link. Forget/Remove this PC on BOTH phone & PC, keep Joker BT open, then tap Pair New and re-pair.",
                    false
                )
                ErrorLogger.report(
                    this,
                    "BT_CONNECT",
                    "PC rejected HID connection",
                    "hid.connect() returned false for ${target.name ?: target.address}. The saved pairing likely lacks the Mouse & Keyboard (HID 0x1124) service record.",
                    "Forget/Remove this PC on BOTH phone & Windows, keep Joker open until HID is ready, tap Pair New, and re-pair."
                )
            } else {
                logEvent("hid.connect() accepted — waiting for PC handshake...")
            }
            started
        } catch (t: Throwable) {
            connectingAddress = null
            val reason = t.message ?: t.javaClass.simpleName
            logEvent("connect() error: $reason")
            notifyStatus("Bluetooth connect error: $reason", false)
            ErrorLogger.report(
                this,
                "BT_CONNECT",
                "Bluetooth connect exception",
                reason,
                "Check Nearby devices permission, tap Reset HID Profile, and retry."
            )
            false
        }
    }

    fun disconnectCurrent(): Boolean {
        pendingConnectAddress = null
        connectingAddress = null
        val host = connectedHost ?: return false
        val hid = hidDevice ?: return false
        logEvent("Disconnecting ${host.name ?: host.address}...")
        return try {
            hid.disconnect(host)
        } catch (_: Throwable) {
            false
        }
    }

    private fun initBluetoothHid(forceReregister: Boolean) {
        val btManager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        val adapter: BluetoothAdapter? = btManager.adapter
        if (adapter == null || !adapter.isEnabled) {
            notifyStatus("Enable Bluetooth on your phone first", false)
            ErrorLogger.report(
                this,
                "BT_OFF",
                "Bluetooth is off",
                "HID service could not start because the Bluetooth adapter is unavailable or turned off.",
                "Enable Bluetooth on your phone, then reopen Joker BT.",
                dedupWindowMs = 15000L
            )
            return
        }

        val existing = hidDevice
        if (existing != null) {
            if (forceReregister || !hidRegistered) {
                registerHidApp(existing)
            }
            return
        }

        logEvent("Requesting Bluetooth HID_DEVICE profile proxy...")
        val ok = adapter.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (profile != BluetoothProfile.HID_DEVICE) return
                val hid = proxy as BluetoothHidDevice
                hidDevice = hid
                logEvent("HID_DEVICE proxy acquired — registering SDP record...")
                registerHidApp(hid)
            }

            override fun onServiceDisconnected(profile: Int) {
                hidDevice = null
                hidRegistered = false
                connectedHost = null
                connectingAddress = null
                logEvent("HID_DEVICE system service disconnected")
                notifyStatus("Bluetooth HID service disconnected", false)
                ErrorLogger.report(
                    this@JokerHidService,
                    "BT_PROFILE",
                    "HID service disconnected",
                    "Android closed or restarted the system Bluetooth HID_DEVICE service.",
                    "Tap Reset HID Profile in Settings -> Bluetooth, or toggle Bluetooth off/on."
                )
            }
        }, BluetoothProfile.HID_DEVICE)

        if (!ok) {
            logEvent("Device rejected HID_DEVICE profile (may be unsupported on this phone)")
            notifyStatus("This phone does not support Bluetooth HID Device profile.", false)
            ErrorLogger.report(
                this,
                "BT_PROFILE",
                "HID profile unsupported",
                "Android refused getProfileProxy(HID_DEVICE). Some phone ROMs disable Bluetooth HID keyboard/mouse emulation.",
                "Check Android version (9+ required) and Nearby devices permission, or test on another phone."
            )
        }
    }

    private fun registerHidApp(hid: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Wireless Keyboard & Mouse",
            "Bluetooth HID Combo Keyboard and Mouse",
            "HID Peripheral",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            HidDescriptors.KEYBOARD_MOUSE_DESCRIPTOR
        )

        val outQos = BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
            800,
            9,
            0,
            11250,
            BluetoothHidDeviceAppQosSettings.MAX
        )

        val callback = object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                hidRegistered = registered
                if (registered) {
                    logEvent("SDP registered (Wireless Keyboard & Mouse HID ready)")
                    if (pluggedDevice != null) {
                        connectedHost = pluggedDevice
                        connectingAddress = null
                        logEvent("Plugged host detected: ${pluggedDevice.name ?: pluggedDevice.address}")
                        notifyStatus("Connected to ${pluggedDevice.name ?: pluggedDevice.address}", true)
                    } else {
                        syncExistingConnection()
                        if (connectedHost != null) {
                            notifyStatus("Connected to ${connectedHost?.name ?: connectedHost?.address}", true)
                        } else {
                            notifyStatus("HID ready — select your PC and tap Connect Selected", false)
                        }
                    }

                    // Execute queued connect right after registration succeeds
                    val queued = pendingConnectAddress
                    if (queued != null && connectedHost == null) {
                        pendingConnectAddress = null
                        executor.execute {
                            Thread.sleep(250L)
                            connectToDevice(queued)
                        }
                    }
                } else {
                    connectedHost = null
                    connectingAddress = null
                    if (pendingReregister) {
                        pendingReregister = false
                        val currentHid = hidDevice
                        if (currentHid != null) {
                            logEvent("HID profile unregistered — re-registering...")
                            registerHidApp(currentHid)
                            return
                        }
                    }
                    logEvent("SDP registration returned FALSE (another HID app may be active)")
                    notifyStatus("HID profile failed to register — tap Reset HID", false)
                    ErrorLogger.report(
                        this@JokerHidService,
                        "BT_SDP",
                        "HID registration failed",
                        "Android reported onAppStatusChanged(registered = false). Another Bluetooth keyboard/remote app may hold the HID slot.",
                        "Close other Bluetooth remote apps and tap Reset HID Profile in Settings."
                    )
                }
            }

            override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
                val label = device?.name ?: device?.address ?: "PC"
                when (state) {
                    BluetoothProfile.STATE_CONNECTING -> {
                        connectingAddress = device?.address
                        sawConnectingBeforeDisconnect = true
                        logEvent("STATE_CONNECTING -> $label")
                        notifyStatus("Handshake with $label...", false)
                    }
                    BluetoothProfile.STATE_CONNECTED -> {
                        connectedHost = device
                        connectingAddress = null
                        sawConnectingBeforeDisconnect = false
                        logEvent("STATE_CONNECTED -> $label (Ready!)")
                        notifyStatus("Connected to $label", true)
                        updateForegroundText("Connected to $label")
                    }
                    BluetoothProfile.STATE_DISCONNECTING -> {
                        logEvent("STATE_DISCONNECTING -> $label")
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        val wasTrying = sawConnectingBeforeDisconnect || connectingAddress == device?.address
                        sawConnectingBeforeDisconnect = false
                        if (connectedHost?.address == device?.address) {
                            connectedHost = null
                        }
                        if (connectingAddress == device?.address) {
                            connectingAddress = null
                        }
                        if (wasTrying) {
                            logEvent("PC dropped link after handshake — old pairing lacks HID service")
                            notifyStatus(
                                "$label refused HID link. Remove/Forget pairing on BOTH PC & phone, keep Joker BT open, then Pair New and re-pair.",
                                false
                            )
                            ErrorLogger.report(
                                this@JokerHidService,
                                "BT_HANDSHAKE",
                                "Pairing handshake refused",
                                "$label disconnected right after STATE_CONNECTING. Usually caused by pairing the PC before Joker BT registered its HID Mouse/Keyboard service.",
                                "Forget/Remove $label on BOTH phone & Windows, keep Joker open, tap Pair New, and re-pair."
                            )
                        } else {
                            logEvent("STATE_DISCONNECTED -> $label")
                            notifyStatus("Disconnected — select a paired device to connect", false)
                        }
                        updateForegroundText("Disconnected — waiting for PC")
                    }
                }
            }

            // CRITICAL FOR WINDOWS 10/11: reply to HID handshake queries so PC doesn't time out & disconnect!
            override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
                if (device == null) return
                logEvent("PC GET_REPORT (type=$type, id=$id)")
                val data = when (id.toInt()) {
                    HidDescriptors.REPORT_ID_KEYBOARD -> ByteArray(8)
                    HidDescriptors.REPORT_ID_MOUSE -> ByteArray(4)
                    HidDescriptors.REPORT_ID_CONSUMER -> ByteArray(2)
                    else -> ByteArray(0)
                }
                if (data.isNotEmpty()) {
                    hid.replyReport(device, type, id, data)
                } else {
                    hid.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                }
            }

            override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
                if (device == null) return
                // Windows sends keyboard LED bitmask in OUTPUT report: bit 0=NumLock, bit 1=CapsLock, bit 2=ScrollLock
                if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && data != null && data.isNotEmpty()) {
                    val leds = data[0].toInt()
                    val caps = (leds and 0x02) != 0
                    if (!capsLockKnown || caps != capsLockOn) {
                        capsLockOn = caps
                        capsLockKnown = true
                        logEvent("PC keyboard LED update: Caps Lock is ${if (caps) "ON" else "OFF"}")
                    }
                }
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
            }

            override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
                if (device == null) return
                logEvent("PC SET_PROTOCOL ($protocol) accepted")
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
            }

            override fun onVirtualCableUnplug(device: BluetoothDevice?) {
                val label = device?.name ?: device?.address ?: "PC"
                logEvent("PC sent VIRTUAL_CABLE_UNPLUG — re-pair needed")
                if (connectedHost?.address == device?.address) {
                    connectedHost = null
                }
                notifyStatus("PC removed virtual HID cable — Forget & re-pair while Joker BT is open", false)
                ErrorLogger.report(
                    this@JokerHidService,
                    "BT_UNPLUG",
                    "PC unplugged virtual HID",
                    "$label sent VIRTUAL_CABLE_UNPLUG and revoked the mouse/keyboard link.",
                    "Remove the phone from Windows Bluetooth settings and re-pair while Joker BT is open."
                )
            }
        }

        try {
            val submitted = hid.registerApp(sdp, null, outQos, executor, callback)
            if (!submitted) {
                logEvent("registerApp() returned false — retrying without QoS...")
                val fallback = hid.registerApp(sdp, null, null, executor, callback)
                if (!fallback) {
                    logEvent("Fallback registerApp() also returned false")
                    notifyStatus("Could not register Bluetooth HID profile", false)
                    ErrorLogger.report(
                        this,
                        "BT_SDP",
                        "registerApp() rejected",
                        "Both QoS and fallback registerApp() calls returned false. Bluetooth HID slot may be busy or restricted by phone firmware.",
                        "Close other HID remote apps, toggle Bluetooth off/on, and tap Reset HID Profile."
                    )
                }
            }
        } catch (t: Throwable) {
            val reason = t.message ?: t.javaClass.simpleName
            logEvent("registerApp() exception: $reason")
            notifyStatus("HID registration error: $reason", false)
            ErrorLogger.report(
                this,
                "BT_SDP",
                "HID registration crashed",
                reason,
                "Grant Nearby devices permission, restart Bluetooth, and tap Reset HID Profile."
            )
        }
    }

    fun sendMouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int = 0) {
        val host = connectedHost ?: return
        val device = hidDevice ?: return
        val report = byteArrayOf(
            (buttons and 0x07).toByte(),
            dx.coerceIn(-127, 127).toByte(),
            dy.coerceIn(-127, 127).toByte(),
            wheel.coerceIn(-127, 127).toByte()
        )
        val ok = try {
            device.sendReport(host, HidDescriptors.REPORT_ID_MOUSE, report)
        } catch (t: Throwable) {
            reportSendFailure("mouse", t.message ?: t.javaClass.simpleName)
            false
        }
        if (!ok) {
            reportSendFailure("mouse", "PC did not accept HID mouse report")
        }
    }

    private fun reportSendFailure(kind: String, detail: String) {
        val now = System.currentTimeMillis()
        if (now - lastSendFailLogMs < 15000L) return
        lastSendFailLogMs = now
        logEvent("HID $kind report failed: $detail")
        ErrorLogger.report(
            this,
            "HID_SEND",
            "Failed sending $kind input",
            detail,
            "PC may have gone to sleep or dropped the Bluetooth link. Reconnect in Settings -> Bluetooth."
        )
    }

    /**
     * Releases all keyboard modifiers/keys and mouse buttons so the laptop's
     * physical keyboard & touchpad always stay responsive and never have stuck inputs.
     */
    fun sendReleaseAll() {
        val host = connectedHost ?: return
        val device = hidDevice ?: return
        try {
            device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, ByteArray(8))
        } catch (_: Throwable) {
        }
        try {
            device.sendReport(host, HidDescriptors.REPORT_ID_MOUSE, ByteArray(4))
        } catch (_: Throwable) {
        }
        try {
            device.sendReport(host, HidDescriptors.REPORT_ID_CONSUMER, ByteArray(2))
        } catch (_: Throwable) {
        }
    }

    /**
     * Sends a 16-bit HID Consumer Control press + release (volume, media, brightness, browser nav).
     */
    fun sendConsumerControl(usage: Int) {
        val host = connectedHost ?: return
        val device = hidDevice ?: return
        val lo = (usage and 0xFF).toByte()
        val hi = ((usage ushr 8) and 0xFF).toByte()
        try {
            val ok = device.sendReport(host, HidDescriptors.REPORT_ID_CONSUMER, byteArrayOf(lo, hi))
            if (!ok) {
                reportSendFailure("consumer", "PC did not accept HID consumer report")
                return
            }
            Thread.sleep(28L)
            device.sendReport(host, HidDescriptors.REPORT_ID_CONSUMER, byteArrayOf(0x00, 0x00))
        } catch (t: Throwable) {
            reportSendFailure("consumer", t.message ?: t.javaClass.simpleName)
        }
    }

    private suspend fun paceHidBreath() {
        val now = System.currentTimeMillis()
        val gap = now - lastHidReportMs
        if (gap in 0 until HID_MIN_GAP_MS) {
            delay(HID_MIN_GAP_MS - gap)
        }
        lastHidReportMs = System.currentTimeMillis()
        if (lastFlushMs > 0L && (lastHidReportMs - lastFlushMs) >= HID_FLUSH_INTERVAL_MS) {
            lastFlushMs = lastHidReportMs
            sendReleaseAll()
            delay(180L)
        }
    }

    fun isPaused(): Boolean = paused.get()

    fun setPaused(shouldPause: Boolean) {
        paused.set(shouldPause)
        if (shouldPause) {
            sendReleaseAll()
        }
        val label = when {
            shouldPause -> "Paused — PC keyboard/touchpad clear"
            isWorkflowRunning() -> "Running — background active"
            isConnected() -> "Connected to ${connectedHost?.name ?: "PC"}"
            else -> "Ready"
        }
        updateForegroundText(label)
        emitRunState()
    }

    fun togglePause(): Boolean {
        val next = !paused.get()
        setPaused(next)
        return next
    }

    suspend fun waitIfPaused() {
        while (paused.get()) {
            delay(200L)
        }
    }

    /**
     * Human curved Bezier cursor motion with ease-in/ease-out acceleration,
     * subtle micro-jitter, and occasional slight overshoot + natural correction.
     */
    suspend fun moveMouseSmooth(totalDx: Int, totalDy: Int, steps: Int = 22) {
        val willOvershoot = Random.nextInt(100) < 42 && (kotlin.math.abs(totalDx) > 20 || kotlin.math.abs(totalDy) > 20)
        val overX = if (willOvershoot) totalDx + (if (totalDx >= 0) Random.nextInt(5, 13) else -Random.nextInt(5, 13)) else totalDx
        val overY = if (willOvershoot) totalDy + (if (totalDy >= 0) Random.nextInt(3, 9) else -Random.nextInt(3, 9)) else totalDy

        val c1x = overX * 0.28f + Random.nextInt(-26, 27)
        val c1y = overY * 0.22f + Random.nextInt(-22, 23)
        val c2x = overX * 0.74f + Random.nextInt(-22, 23)
        val c2y = overY * 0.78f + Random.nextInt(-18, 19)

        var sentX = 0
        var sentY = 0
        try {
            for (i in 1..steps) {
                waitIfPaused()
                paceHidBreath()
                val rawT = i.toFloat() / steps
                val t = rawT * rawT * (3f - 2f * rawT)
                val u = 1f - t
                val bx = (3f * u * u * t * c1x) + (3f * u * t * t * c2x) + (t * t * t * overX)
                val by = (3f * u * u * t * c1y) + (3f * u * t * t * c2y) + (t * t * t * overY)
                val jitterX = if (i in 2 until steps - 1 && Random.nextInt(100) < 35) Random.nextInt(-1, 2) else 0
                val jitterY = if (i in 2 until steps - 1 && Random.nextInt(100) < 35) Random.nextInt(-1, 2) else 0
                val targetX = (bx + jitterX).toInt()
                val targetY = (by + jitterY).toInt()
                val stepDx = (targetX - sentX).coerceIn(-127, 127)
                val stepDy = (targetY - sentY).coerceIn(-127, 127)
                if (stepDx != 0 || stepDy != 0) {
                    sendMouseReport(0, stepDx, stepDy, 0)
                    sentX += stepDx
                    sentY += stepDy
                }
                val sleepMs = if (rawT < 0.2f || rawT > 0.8f) Random.nextLong(16, 30) else Random.nextLong(9, 19)
                delay(sleepMs)
            }

            if (willOvershoot) {
                delay(Random.nextLong(40, 100))
                val corrSteps = 5
                val startX = sentX
                val startY = sentY
                for (j in 1..corrSteps) {
                    val t = j.toFloat() / corrSteps
                    val tx = (startX + (totalDx - startX) * t).toInt()
                    val ty = (startY + (totalDy - startY) * t).toInt()
                    val dx = (tx - sentX).coerceIn(-127, 127)
                    val dy = (ty - sentY).coerceIn(-127, 127)
                    if (dx != 0 || dy != 0) {
                        sendMouseReport(0, dx, dy, 0)
                        sentX += dx
                        sentY += dy
                    }
                    delay(Random.nextLong(14, 26))
                }
            }
        } finally {
            sendMouseReport(0, 0, 0, 0)
        }
    }

    /**
     * Variable human scroll burst: 3–5 discrete ticks down, pause 6–25s to read,
     * then occasionally nudge 1–2 ticks back up to re-read.
     */
    suspend fun scrollBurstHuman(
        pauseMinSec: Int = 6,
        pauseMaxSec: Int = 25,
        onStep: ((String) -> Unit)? = null
    ) {
        val ticksDown = Random.nextInt(3, 6)
        onStep?.invoke("scroll burst ($ticksDown ticks down)...")
        repeat(ticksDown) {
            waitIfPaused()
            sendMouseReport(0, 0, 0, -Random.nextInt(1, 3))
            delay(Random.nextLong(110, 290))
        }

        val lo = pauseMinSec.coerceIn(2, 60)
        val hi = maxOf(lo, pauseMaxSec.coerceIn(2, 90))
        val pauseSec = Random.nextInt(lo, hi + 1)
        onStep?.invoke("reading pause (${pauseSec}s)...")
        var rem = pauseSec
        while (rem > 0) {
            waitIfPaused()
            delay(1000L)
            rem--
        }

        if (Random.nextInt(100) < 62) {
            val backTicks = Random.nextInt(1, 3)
            onStep?.invoke("scrolling back up ($backTicks tick${if (backTicks == 1) "" else "s"} to re-read)...")
            repeat(backTicks) {
                waitIfPaused()
                sendMouseReport(0, 0, 0, 1)
                delay(Random.nextLong(130, 320))
            }
        }
    }

    suspend fun clickMouse(buttonMask: Int = 1, doubleClick: Boolean = false) {
        val taps = if (doubleClick) 2 else 1
        repeat(taps) { i ->
            sendMouseReport(buttonMask, 0, 0, 0)
            delay(Random.nextLong(28, 62))
            sendMouseReport(0, 0, 0, 0)
            if (i == 0 && doubleClick) delay(Random.nextLong(65, 115))
        }
    }

    /**
     * Releases all keys cleanly (retries once if BT drops a packet) to prevent stuck repeating keys like "CCCC".
     */
    private fun sendReleaseReliable(host: BluetoothDevice, device: BluetoothHidDevice) {
        val up = ByteArray(8)
        var released = try {
            device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, up)
        } catch (_: Throwable) {
            false
        }
        if (!released) {
            Thread.sleep(14L)
            released = try {
                device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, up)
            } catch (_: Throwable) {
                false
            }
        }
        if (!released) {
            reportSendFailure("keyboard", "Key-release report failed — key may briefly repeat")
        }
    }

    private suspend fun sendReleaseReliableSuspend(host: BluetoothDevice, device: BluetoothHidDevice) {
        val up = ByteArray(8)
        var released = try {
            device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, up)
        } catch (_: Throwable) {
            false
        }
        if (!released) {
            delay(14L)
            released = try {
                device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, up)
            } catch (_: Throwable) {
                false
            }
        }
        if (!released) {
            reportSendFailure("keyboard", "Key-release report failed — key may briefly repeat")
        }
    }

    /**
     * Ensures Windows Caps Lock is OFF before typing mixed-case commands or Excel text.
     * Prevents "Get-ComputerInfo" from turning into "gET-cOMPUTERiNFO".
     */
    suspend fun ensureCapsLockOff(@Suppress("UNUSED_PARAMETER") forceCheck: Boolean = false) {
        val host = connectedHost ?: return
        val device = hidDevice ?: return
        if (capsLockOn) {
            logEvent("Turning Windows Caps Lock OFF before typing...")
            sendKeySuspend(HidDescriptors.KEY_CAPS_LOCK, 0)
            capsLockOn = false
            delay(140L)
            sendReleaseReliableSuspend(host, device)
            delay(80L)
        }
    }

    fun sendKey(keyCode: Byte, modifiers: Byte = 0) {
        val host = connectedHost ?: return
        val device = hidDevice ?: return
        try {
            if (modifiers != 0.toByte()) {
                // Press modifier first so Windows registers the chord cleanly
                device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, byteArrayOf(modifiers, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
                Thread.sleep(Random.nextLong(14, 24))
            }
            val down = byteArrayOf(modifiers, 0x00, keyCode, 0x00, 0x00, 0x00, 0x00, 0x00)
            val ok = device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, down)
            if (!ok) reportSendFailure("keyboard", "PC did not accept HID keystroke")
            Thread.sleep(Random.nextLong(34, 68))
            if (modifiers != 0.toByte()) {
                // Release key before releasing modifier to prevent Shift bleed onto adjacent characters
                device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, byteArrayOf(modifiers, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
                Thread.sleep(Random.nextLong(12, 20))
            }
            sendReleaseReliable(host, device)
            Thread.sleep(if (modifiers != 0.toByte()) Random.nextLong(38, 52) else Random.nextLong(22, 34))
        } catch (t: Throwable) {
            reportSendFailure("keyboard", t.message ?: t.javaClass.simpleName)
        }
    }

    suspend fun sendKeySuspend(keyCode: Byte, modifiers: Byte = 0) {
        val host = connectedHost ?: return
        val device = hidDevice ?: return
        try {
            paceHidBreath()
            if (modifiers != 0.toByte()) {
                device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, byteArrayOf(modifiers, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
                delay(Random.nextLong(16, 26))
            }
            val down = byteArrayOf(modifiers, 0x00, keyCode, 0x00, 0x00, 0x00, 0x00, 0x00)
            val ok = device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, down)
            if (!ok) reportSendFailure("keyboard", "PC did not accept HID keystroke")
            delay(Random.nextLong(34, 68))
            if (modifiers != 0.toByte()) {
                device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, byteArrayOf(modifiers, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
                delay(Random.nextLong(12, 20))
            }
            sendReleaseReliableSuspend(host, device)
            delay(if (modifiers != 0.toByte()) Random.nextLong(40, 56) else Random.nextLong(24, 38))
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            reportSendFailure("keyboard", t.message ?: t.javaClass.simpleName)
        } finally {
            try {
                device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, ByteArray(8))
            } catch (_: Throwable) {
            }
        }
    }

    private fun nearbyKey(ch: Char): Char {
        val neighbors = mapOf(
            'a' to "sq", 'b' to "vn", 'c' to "xv", 'd' to "sf", 'e' to "wr",
            'f' to "dg", 'g' to "fh", 'h' to "gj", 'i' to "uo", 'j' to "hk",
            'k' to "jl", 'l' to "k;", 'm' to "n,", 'n' to "bm", 'o' to "ip",
            'p' to "o[", 'q' to "wa", 'r' to "et", 's' to "ad", 't' to "ry",
            'u' to "yi", 'v' to "cb", 'w' to "qe", 'x' to "zc", 'y' to "tu",
            'z' to "x"
        )
        val pool = neighbors[ch.lowercaseChar()] ?: return ch
        val pick = pool[Random.nextInt(pool.length)]
        return if (ch.isUpperCase()) pick.uppercaseChar() else pick
    }

    /**
     * Bluetooth HID typing with smooth human burst pacing plus optional:
     * - Jumbled capitals/lowercase at [caseJumbleRatioPct]% (disabled when [exactMode] is true)
     * - Realistic adjacent-key typos + Backspace fix at [typoRatioPct]% (disabled when [exactMode] is true)
     * - Automatic Caps Lock OFF guard via HID LED report and guaranteed key release.
     */
    suspend fun typeTextHuman(
        text: String,
        wpm: Int = 48,
        simulateTypos: Boolean = false,
        exactMode: Boolean = true,
        typoRatioPct: Int = 4,
        caseJumbleEnabled: Boolean = false,
        caseJumbleRatioPct: Int = 8,
        onCharTyped: ((Int) -> Unit)? = null
    ) {
        ensureCapsLockOff()
        val safeWpm = wpm.coerceIn(18, 120)
        val baseMs = 60000L / (safeWpm * 5)
        val effectiveTypoPct = if (simulateTypos && !exactMode) typoRatioPct.coerceIn(0, 30) else 0
        val effectiveJumblePct = if (caseJumbleEnabled && !exactMode) caseJumbleRatioPct.coerceIn(0, 40) else 0
        var typed = 0
        var burstCount = 0
        var prevCode: Byte = 0
        var prevShift = false
        for (ch in text) {
            waitIfPaused()
            val outChar = if (effectiveJumblePct > 0 && ch.isLetter() && Random.nextInt(100) < effectiveJumblePct) {
                if (ch.isUpperCase()) ch.lowercaseChar() else ch.uppercaseChar()
            } else {
                ch
            }

            if (effectiveTypoPct > 0 && ch.isLetter() && Random.nextInt(100) < effectiveTypoPct) {
                val wrongChar = nearbyKey(outChar)
                val wrongMap = HidDescriptors.mapChar(wrongChar)
                if (wrongMap != null && wrongChar != outChar) {
                    sendKeySuspend(wrongMap.code, if (wrongMap.shift) HidDescriptors.MOD_LEFT_SHIFT else 0)
                    delay(Random.nextLong(140, 290))
                    sendKeySuspend(HidDescriptors.KEY_BACKSPACE)
                    delay(Random.nextLong(90, 190))
                }
            }

            val map = HidDescriptors.mapChar(outChar) ?: continue
            if (map.code == prevCode || map.shift != prevShift) {
                delay(38L)
            }
            val mod = if (map.shift) HidDescriptors.MOD_LEFT_SHIFT else 0
            sendKeySuspend(map.code, mod)
            prevCode = map.code
            prevShift = map.shift
            typed++
            burstCount++
            onCharTyped?.invoke(typed)

            var d = Random.nextLong(max(45L, (baseMs * 0.58).toLong()), max(95L, (baseMs * 1.15).toLong()))
            when (ch) {
                ' ' -> {
                    d += Random.nextLong(70, 210)
                    burstCount = 0
                }
                ',', ';', ':', '=' -> d += Random.nextLong(120, 290)
                '.', '!', '?' -> d += Random.nextLong(260, 560)
                else -> if (burstCount >= Random.nextInt(6, 12) && Random.nextInt(100) < 10) {
                    d += Random.nextLong(280, 650)
                    burstCount = 0
                }
            }
            delay(d)
        }
    }

    /**
     * Runs a real Bluetooth mouse movement / scroll / click pattern from the 1,000+ Catalog.
     */
    suspend fun runMousePattern(patternCode: String) {
        when (patternCode) {
            "PATTERN:FIGURE8" -> {
                moveMouseSmooth(90, -45, 18)
                moveMouseSmooth(90, 45, 18)
                moveMouseSmooth(-90, 45, 18)
                moveMouseSmooth(-90, -45, 18)
            }
            "PATTERN:DIAMOND" -> {
                moveMouseSmooth(85, -85, 16)
                moveMouseSmooth(85, 85, 16)
                moveMouseSmooth(-85, 85, 16)
                moveMouseSmooth(-85, -85, 16)
            }
            "PATTERN:READING_SWEEP" -> {
                moveMouseSmooth(140, 0, 20)
                scrollBurstHuman(3, 6, null)
                moveMouseSmooth(-140, 12, 20)
            }
            "PATTERN:SCROLL_BURST_DOWN" -> scrollBurstHuman(2, 5, null)
            "PATTERN:SCROLL_BURST_UP" -> {
                repeat(4) {
                    waitIfPaused()
                    sendMouseReport(0, 0, 0, 2)
                    delay(Random.nextLong(115, 225))
                }
            }
            "PATTERN:MICRO_DRIFT" -> {
                moveMouseSmooth(Random.nextInt(-30, 31), Random.nextInt(-22, 23), 16)
            }
            "PATTERN:DOUBLE_CLICK" -> clickMouse(1, true)
            "PATTERN:LEFT_CLICK" -> clickMouse(1, false)
            "PATTERN:RIGHT_CLICK" -> clickMouse(2, false)
            "PATTERN:REST_15S" -> {
                repeat(15) {
                    waitIfPaused()
                    delay(1000L)
                }
            }
            else -> {
                moveMouseSmooth(Random.nextInt(-120, 121), Random.nextInt(-80, 81), 22)
            }
        }
    }

    /**
     * Replays uploaded spreadsheet/script rows directly from the phone over Bluetooth HID.
     * Click the first cell in Excel during the countdown, and every cell types char-by-char.
     */
    suspend fun replayRowsToLaptop(
        rows: List<List<String>>,
        columnMode: Boolean,
        wpm: Int,
        simulateTypos: Boolean,
        countdownSec: Int,
        exactMode: Boolean = false,
        skipComments: Boolean = false,
        typoRatioPct: Int = 4,
        caseJumbleEnabled: Boolean = false,
        caseJumbleRatioPct: Int = 8,
        onProgress: (String) -> Unit
    ) {
        paused.set(false)
        val safeCountdown = countdownSec.coerceIn(1, 30)
        for (sec in safeCountdown downTo 1) {
            waitIfPaused()
            val targetHint = if (columnMode) "Focus target window (Terminal / Excel)" else "Click cell A1 in Excel"
            onProgress("$targetHint — starting in ${sec}s...")
            delay(1000L)
        }
        ensureCapsLockOff()

        val filteredRows = if (skipComments) {
            rows.filter { r ->
                val t = r.joinToString(" ").trim()
                t.isNotEmpty() && !t.startsWith("#") && !t.startsWith("REM ", ignoreCase = true)
            }
        } else {
            rows
        }

        val totalChars = FileReplayEngine.countChars(filteredRows).coerceAtLeast(1)
        var charsSoFar = 0

        try {
            for ((rIdx, row) in filteredRows.withIndex()) {
                waitIfPaused()
                if (columnMode) {
                    val line = row.joinToString(" | ")
                    val guard = ScriptGuardrails.validate(line)
                    if (!guard.allowed) {
                        onProgress("Skipped line ${rIdx + 1}: ${guard.reason}")
                        continue
                    }
                    val preview = line.take(36)
                    onProgress("Line ${rIdx + 1}/${filteredRows.size} · ${(charsSoFar * 100 / totalChars)}% — \"$preview\"")
                    if (line.isNotEmpty()) {
                        val isFormula = line.trimStart().startsWith("=")
                        typeTextHuman(
                            line,
                            wpm,
                            simulateTypos = !isFormula && simulateTypos,
                            exactMode = exactMode || isFormula,
                            typoRatioPct = typoRatioPct,
                            caseJumbleEnabled = !isFormula && caseJumbleEnabled,
                            caseJumbleRatioPct = caseJumbleRatioPct
                        ) {
                            charsSoFar++
                            if (charsSoFar % 6 == 0 || charsSoFar == totalChars) {
                                onProgress("Line ${rIdx + 1}/${filteredRows.size} · ${(charsSoFar * 100 / totalChars)}% — \"$preview\"")
                            }
                        }
                    }
                    sendKeySuspend(HidDescriptors.KEY_ENTER)
                    delay(Random.nextLong(180, 380))
                } else {
                    for ((cIdx, cellText) in row.withIndex()) {
                        val preview = cellText.take(30)
                        onProgress("Row ${rIdx + 1}/${filteredRows.size}, Col ${cIdx + 1}/${row.size} · ${(charsSoFar * 100 / totalChars)}% — \"$preview\"")
                        if (cellText.isNotEmpty()) {
                            val isFormula = cellText.trimStart().startsWith("=")
                            typeTextHuman(
                                cellText,
                                wpm,
                                simulateTypos = !isFormula && simulateTypos,
                                exactMode = exactMode || isFormula,
                                typoRatioPct = typoRatioPct,
                                caseJumbleEnabled = !isFormula && caseJumbleEnabled,
                                caseJumbleRatioPct = caseJumbleRatioPct
                            ) {
                                charsSoFar++
                                if (charsSoFar % 6 == 0 || charsSoFar == totalChars) {
                                    onProgress("Row ${rIdx + 1}/${filteredRows.size}, Col ${cIdx + 1}/${row.size} · ${(charsSoFar * 100 / totalChars)}% — \"$preview\"")
                                }
                            }
                        }
                        if (cIdx < row.lastIndex) {
                            sendKeySuspend(HidDescriptors.KEY_TAB)
                            delay(Random.nextLong(125, 290))
                        }
                    }
                    sendKeySuspend(HidDescriptors.KEY_ENTER)
                    delay(Random.nextLong(190, 420))
                }
            }
            onProgress("Done! Typed all ${filteredRows.size} line(s) cleanly from your phone.")
        } finally {
            sendReleaseAll()
        }
    }

    private fun notifyStatus(message: String, connected: Boolean) {
        lastStatusMessage = message
        statusListener?.invoke(message, connected)
    }

    private fun buildNotification(text: String): Notification {
        val channelId = "joker_hid_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Joker Bluetooth HID", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(this, 10, openIntent, piFlags)
        val builder = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Joker BT Active")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(openPi)
            .setOngoing(true)

        if (isWorkflowRunning()) {
            val pauseIntent = Intent(this, JokerHidService::class.java).setAction(ACTION_PAUSE_TOGGLE)
            val pausePi = PendingIntent.getService(this, 11, pauseIntent, piFlags)
            val stopIntent = Intent(this, JokerHidService::class.java).setAction(ACTION_STOP)
            val stopPi = PendingIntent.getService(this, 12, stopIntent, piFlags)
            builder.addAction(
                android.R.drawable.ic_media_pause,
                if (paused.get()) "Resume" else "Pause",
                pausePi
            )
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "STOP",
                stopPi
            )
        }
        return builder.build()
    }

    private fun startForegroundWithNotification(text: String) {
        val notification = buildNotification(text)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(101, notification)
            }
        } catch (t: Throwable) {
            ErrorLogger.report(
                this,
                "BT_SERVICE",
                "Foreground service permission missing",
                t.message ?: "Could not start connected-device foreground service.",
                "Grant Nearby devices / Bluetooth permission in Android Settings and reopen Joker BT."
            )
            stopSelf()
        }
    }

    private fun updateForegroundText(text: String) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(101, buildNotification(text))
        } catch (_: Throwable) {
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Joker::HidWakeLock").apply {
                acquire(6 * 60 * 60 * 1000L) // Keep alive up to 6 hours unattended
            }
        } catch (t: Throwable) {
            ErrorLogger.report(
                this,
                "POWER",
                "Wake lock unavailable",
                t.message ?: "Could not acquire CPU wake lock.",
                "Disable battery optimization for Joker BT in Android Settings.",
                notifyUser = false
            )
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Throwable) {
        }
        wakeLock = null
    }
}
