package com.joker.bthid

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import kotlinx.coroutines.delay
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

    private val binder = LocalBinder()
    private val executor = Executors.newSingleThreadExecutor()
    private var hidDevice: BluetoothHidDevice? = null
    private var connectedHost: BluetoothDevice? = null
    private var connectingAddress: String? = null
    private var pendingConnectAddress: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var statusListener: ((String, Boolean) -> Unit)? = null
    private var logListener: ((String) -> Unit)? = null
    private var hidRegistered = false
    private var sawConnectingBeforeDisconnect = false
    private val paused = AtomicBoolean(false)
    private var lastStatusMessage = "Initializing Bluetooth HID..."
    private val recentLogs = ArrayDeque<String>()

    inner class LocalBinder : Binder() {
        fun getService(): JokerHidService = this@JokerHidService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification("Ready — running on phone")
        acquireWakeLock()
        initBluetoothHid(forceReregister = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            hidDevice?.unregisterApp()
        } catch (_: Throwable) {
        }
        releaseWakeLock()
        executor.shutdownNow()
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
            try {
                hid.unregisterApp()
            } catch (_: Throwable) {
            }
            hidRegistered = false
            connectedHost = null
            connectingAddress = null
            registerHidApp(hid)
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
        } catch (_: Throwable) {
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
            return false
        }
        if (!adapter.isEnabled) {
            notifyStatus("Turn on Bluetooth on your phone first", false)
            return false
        }

        val target = adapter.bondedDevices.orEmpty().firstOrNull { it.address.equals(address, ignoreCase = true) }
            ?: run {
                notifyStatus("Device not in paired list — tap Refresh or Pair New", false)
                logEvent("Target $address not found in bondedDevices")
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
            } else {
                logEvent("hid.connect() accepted — waiting for PC handshake...")
            }
            started
        } catch (t: Throwable) {
            connectingAddress = null
            logEvent("connect() error: ${t.message ?: t.javaClass.simpleName}")
            notifyStatus("Bluetooth connect error: ${t.message ?: "unknown"}", false)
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
            }
        }, BluetoothProfile.HID_DEVICE)

        if (!ok) {
            logEvent("Device rejected HID_DEVICE profile (may be unsupported on this phone)")
            notifyStatus("This phone does not support Bluetooth HID Device profile.", false)
        }
    }

    private fun registerHidApp(hid: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Joker Mouse & Keyboard",
            "On-phone Bluetooth HID mouse, keyboard & file replay",
            "Joker",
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
                    logEvent("SDP registered (Joker Mouse & Keyboard visible to PC)")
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
                    logEvent("SDP registration returned FALSE (another HID app may be active)")
                    notifyStatus("HID profile failed to register — tap Reset HID", false)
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
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
            }

            override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
                if (device == null) return
                logEvent("PC SET_PROTOCOL ($protocol) accepted")
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
            }

            override fun onVirtualCableUnplug(device: BluetoothDevice?) {
                logEvent("PC sent VIRTUAL_CABLE_UNPLUG — re-pair needed")
                if (connectedHost?.address == device?.address) {
                    connectedHost = null
                }
                notifyStatus("PC removed virtual HID cable — Forget & re-pair while Joker BT is open", false)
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
                }
            }
        } catch (t: Throwable) {
            logEvent("registerApp() exception: ${t.message ?: t.javaClass.simpleName}")
            notifyStatus("HID registration error: ${t.message ?: "unknown"}", false)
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
        device.sendReport(host, HidDescriptors.REPORT_ID_MOUSE, report)
    }

    fun isPaused(): Boolean = paused.get()

    fun setPaused(shouldPause: Boolean) {
        paused.set(shouldPause)
        val label = if (shouldPause) "Paused" else if (isConnected()) "Connected to ${connectedHost?.name ?: "PC"}" else "Ready"
        updateForegroundText(label)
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
        for (i in 1..steps) {
            waitIfPaused()
            val rawT = i.toFloat() / steps
            // Cubic ease-in-out (smoothstep)
            val t = rawT * rawT * (3f - 2f * rawT)
            val u = 1f - t
            val bx = (3f * u * u * t * c1x) + (3f * u * t * t * c2x) + (t * t * t * overX)
            val by = (3f * u * u * t * c1y) + (3f * u * t * t * c2y) + (t * t * t * overY)
            // Subtle hand micro-jitter in middle of travel
            val jitterX = if (i in 2 until steps - 1 && Random.nextInt(100) < 35) Random.nextInt(-1, 2) else 0
            val jitterY = if (i in 2 until steps - 1 && Random.nextInt(100) < 35) Random.nextInt(-1, 2) else 0
            val targetX = (bx + jitterX).toInt()
            val targetY = (by + jitterY).toInt()
            val stepDx = targetX - sentX
            val stepDy = targetY - sentY
            if (stepDx != 0 || stepDy != 0) {
                sendMouseReport(0, stepDx, stepDy, 0)
                sentX += stepDx
                sentY += stepDy
            }
            val sleepMs = if (rawT < 0.2f || rawT > 0.8f) Random.nextLong(14, 28) else Random.nextLong(7, 17)
            delay(sleepMs)
        }

        // Settle back smoothly if we overshot
        if (willOvershoot) {
            delay(Random.nextLong(40, 100))
            val corrSteps = 5
            val startX = sentX
            val startY = sentY
            for (j in 1..corrSteps) {
                val t = j.toFloat() / corrSteps
                val tx = (startX + (totalDx - startX) * t).toInt()
                val ty = (startY + (totalDy - startY) * t).toInt()
                val dx = tx - sentX
                val dy = ty - sentY
                if (dx != 0 || dy != 0) {
                    sendMouseReport(0, dx, dy, 0)
                    sentX += dx
                    sentY += dy
                }
                delay(Random.nextLong(12, 24))
            }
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

    fun sendKey(keyCode: Byte, modifiers: Byte = 0) {
        val host = connectedHost ?: return
        val device = hidDevice ?: return
        val down = byteArrayOf(modifiers, 0x00, keyCode, 0x00, 0x00, 0x00, 0x00, 0x00)
        val up = ByteArray(8)
        device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, down)
        Thread.sleep(Random.nextLong(18, 42))
        device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, up)
    }

    suspend fun sendKeySuspend(keyCode: Byte, modifiers: Byte = 0) {
        val host = connectedHost ?: return
        val device = hidDevice ?: return
        val down = byteArrayOf(modifiers, 0x00, keyCode, 0x00, 0x00, 0x00, 0x00, 0x00)
        val up = ByteArray(8)
        device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, down)
        delay(Random.nextLong(22, 52))
        device.sendReport(host, HidDescriptors.REPORT_ID_KEYBOARD, up)
    }

    /**
     * Burst typing directly from the phone over Bluetooth HID:
     * tight 80–160ms keystroke bursts scaled by WPM, longer pauses between words/sentences/thoughts,
     * and realistic QWERTY neighboring-key typos with 300–600ms hesitation before Backspace.
     */
    suspend fun typeTextHuman(
        text: String,
        wpm: Int = 48,
        simulateTypos: Boolean = true,
        onCharTyped: ((Int) -> Unit)? = null
    ) {
        val safeWpm = wpm.coerceIn(18, 120)
        val baseMs = 60000L / (safeWpm * 5)
        var typed = 0
        var burstCount = 0
        for (ch in text) {
            waitIfPaused()
            val lower = ch.lowercaseChar()
            val neighbor = HidDescriptors.NEIGHBOR_KEYS[lower]
            if (simulateTypos && neighbor != null && Random.nextInt(100) < 7) {
                HidDescriptors.mapChar(neighbor)?.let { bad ->
                    sendKeySuspend(bad.code, if (bad.shift) HidDescriptors.MOD_LEFT_SHIFT else 0)
                    // Human notices mistake ~300–600 ms later
                    delay(Random.nextLong(300, 600))
                    waitIfPaused()
                    sendKeySuspend(HidDescriptors.KEY_BACKSPACE)
                    delay(Random.nextLong(120, 260))
                }
            }
            val map = HidDescriptors.mapChar(ch) ?: continue
            val mod = if (map.shift) HidDescriptors.MOD_LEFT_SHIFT else 0
            sendKeySuspend(map.code, mod)
            typed++
            burstCount++
            onCharTyped?.invoke(typed)

            // Tight burst pacing inside words, longer pauses after words/sentences/thoughts
            var d = Random.nextLong(max(40L, (baseMs * 0.55).toLong()), max(90L, (baseMs * 1.15).toLong()))
            when (ch) {
                ' ' -> {
                    d += Random.nextLong(80, 240)
                    burstCount = 0
                }
                ',', ';', ':', '=' -> d += Random.nextLong(140, 340)
                '.', '!', '?' -> d += Random.nextLong(320, 680)
                else -> if (burstCount >= Random.nextInt(6, 12) && Random.nextInt(100) < 12) {
                    d += Random.nextLong(350, 820) // brief thinking pause
                    burstCount = 0
                }
            }
            delay(d)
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
        onProgress: (String) -> Unit
    ) {
        paused.set(false)
        val safeCountdown = countdownSec.coerceIn(1, 30)
        for (sec in safeCountdown downTo 1) {
            waitIfPaused()
            onProgress("Click cell A1 in Excel on your laptop — starting in ${sec}s...")
            delay(1000L)
        }

        val totalChars = FileReplayEngine.countChars(rows).coerceAtLeast(1)
        var charsSoFar = 0

        for ((rIdx, row) in rows.withIndex()) {
            waitIfPaused()
            if (columnMode) {
                val line = row.joinToString(" | ")
                val preview = line.take(36)
                onProgress("Row ${rIdx + 1}/${rows.size} · ${(charsSoFar * 100 / totalChars)}% — \"$preview\"")
                if (line.isNotEmpty()) {
                    typeTextHuman(line, wpm, simulateTypos) {
                        charsSoFar++
                        if (charsSoFar % 6 == 0 || charsSoFar == totalChars) {
                            onProgress("Row ${rIdx + 1}/${rows.size} · ${(charsSoFar * 100 / totalChars)}% — \"$preview\"")
                        }
                    }
                }
                sendKeySuspend(HidDescriptors.KEY_ENTER)
                delay(Random.nextLong(160, 360))
            } else {
                for ((cIdx, cellText) in row.withIndex()) {
                    val preview = cellText.take(30)
                    onProgress("Row ${rIdx + 1}/${rows.size}, Col ${cIdx + 1}/${row.size} · ${(charsSoFar * 100 / totalChars)}% — \"$preview\"")
                    if (cellText.isNotEmpty()) {
                        typeTextHuman(cellText, wpm, simulateTypos) {
                            charsSoFar++
                            if (charsSoFar % 6 == 0 || charsSoFar == totalChars) {
                                onProgress("Row ${rIdx + 1}/${rows.size}, Col ${cIdx + 1}/${row.size} · ${(charsSoFar * 100 / totalChars)}% — \"$preview\"")
                            }
                        }
                    }
                    if (cIdx < row.lastIndex) {
                        sendKeySuspend(HidDescriptors.KEY_TAB)
                        delay(Random.nextLong(115, 280))
                    }
                }
                sendKeySuspend(HidDescriptors.KEY_ENTER)
                delay(Random.nextLong(180, 400))
            }
        }
        onProgress("Done! Typed all ${rows.size} row(s) directly from your phone.")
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
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Joker BT Active")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()
    }

    private fun startForegroundWithNotification(text: String) {
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(101, notification)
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
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Joker::HidWakeLock").apply {
            acquire(6 * 60 * 60 * 1000L) // Keep alive up to 6 hours unattended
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
