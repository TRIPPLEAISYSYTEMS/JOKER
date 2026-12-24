package com.joker.bthid

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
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
import kotlin.math.max
import kotlin.random.Random

@SuppressLint("MissingPermission")
class JokerHidService : Service() {

    private val binder = LocalBinder()
    private val executor = Executors.newSingleThreadExecutor()
    private var hidDevice: BluetoothHidDevice? = null
    private var connectedHost: BluetoothDevice? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var statusListener: ((String, Boolean) -> Unit)? = null

    inner class LocalBinder : Binder() {
        fun getService(): JokerHidService = this@JokerHidService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification("Ready to pair over Bluetooth")
        acquireWakeLock()
        initBluetoothHid()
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
        val hostName = connectedHost?.name
        if (hostName != null) {
            listener("Connected to $hostName", true)
        }
    }

    fun isConnected(): Boolean = connectedHost != null && hidDevice != null

    fun connectToBondedLaptop(): Boolean {
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return false
        val device = adapter.bondedDevices.firstOrNull() ?: return false
        return hidDevice?.connect(device) ?: false
    }

    private fun initBluetoothHid() {
        val btManager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        val adapter: BluetoothAdapter? = btManager.adapter
        if (adapter == null || !adapter.isEnabled) {
            notifyStatus("Enable Bluetooth on your phone first", false)
            return
        }

        adapter.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (profile != BluetoothProfile.HID_DEVICE) return
                hidDevice = proxy as BluetoothHidDevice
                val sdp = BluetoothHidDeviceAppSdpSettings(
                    "Joker Mouse & Keyboard",
                    "Smart Bluetooth HID mouse, keyboard & human workflow runner",
                    "Joker",
                    BluetoothHidDevice.SUBCLASS1_COMBO,
                    HidDescriptors.KEYBOARD_MOUSE_DESCRIPTOR
                )

                hidDevice?.registerApp(sdp, null, null, executor, object : BluetoothHidDevice.Callback() {
                    override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                        if (registered) {
                            notifyStatus("Ready — pair laptop via Bluetooth settings", false)
                            if (pluggedDevice != null) {
                                connectedHost = pluggedDevice
                                notifyStatus("Connected to ${pluggedDevice.name ?: "Laptop"}", true)
                            }
                        } else {
                            connectedHost = null
                            notifyStatus("HID profile unregistered", false)
                        }
                    }

                    override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
                        when (state) {
                            BluetoothProfile.STATE_CONNECTED -> {
                                connectedHost = device
                                notifyStatus("Connected to ${device?.name ?: "Laptop"}", true)
                            }
                            BluetoothProfile.STATE_DISCONNECTED -> {
                                connectedHost = null
                                notifyStatus("Disconnected — waiting for laptop", false)
                            }
                        }
                    }
                })
            }

            override fun onServiceDisconnected(profile: Int) {
                hidDevice = null
                connectedHost = null
                notifyStatus("Bluetooth HID service disconnected", false)
            }
        }, BluetoothProfile.HID_DEVICE)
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

    suspend fun moveMouseSmooth(totalDx: Int, totalDy: Int, steps: Int = 18) {
        val midOffsetX = Random.nextInt(-30, 31)
        val midOffsetY = Random.nextInt(-24, 25)
        var sentX = 0
        var sentY = 0
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val u = 1f - t
            val cx = totalDx * 0.5f + midOffsetX
            val cy = totalDy * 0.5f + midOffsetY
            val targetX = (2f * u * t * cx + t * t * totalDx).toInt()
            val targetY = (2f * u * t * cy + t * t * totalDy).toInt()
            val stepDx = targetX - sentX
            val stepDy = targetY - sentY
            if (stepDx != 0 || stepDy != 0) {
                sendMouseReport(0, stepDx, stepDy, 0)
                sentX += stepDx
                sentY += stepDy
            }
            delay(Random.nextLong(9, 22))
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
     * Sends text strictly one character at a time over Bluetooth HID
     * with human WPM variance, punctuation pauses, and optional typo + Backspace correction.
     */
    suspend fun typeTextHuman(text: String, wpm: Int = 48, simulateTypos: Boolean = true) {
        val safeWpm = wpm.coerceIn(18, 120)
        val baseMs = 60000L / (safeWpm * 5)
        for (ch in text) {
            val lower = ch.lowercaseChar()
            val neighbor = HidDescriptors.NEIGHBOR_KEYS[lower]
            if (simulateTypos && neighbor != null && Random.nextInt(100) < 7) {
                HidDescriptors.mapChar(neighbor)?.let { bad ->
                    sendKeySuspend(bad.code, if (bad.shift) HidDescriptors.MOD_LEFT_SHIFT else 0)
                    delay(Random.nextLong(150, 320))
                    sendKeySuspend(HidDescriptors.KEY_BACKSPACE)
                    delay(Random.nextLong(95, 210))
                }
            }
            val map = HidDescriptors.mapChar(ch) ?: continue
            val mod = if (map.shift) HidDescriptors.MOD_LEFT_SHIFT else 0
            sendKeySuspend(map.code, mod)
            var d = Random.nextLong(max(28L, (baseMs * 0.58).toLong()), max(50L, (baseMs * 1.48).toLong()))
            if (ch == ' ' || ch == ',' || ch == '.' || ch == '=' || ch == ':') {
                d += Random.nextLong(55, 165)
            }
            delay(d)
        }
    }

    private fun notifyStatus(message: String, connected: Boolean) {
        statusListener?.invoke(message, connected)
    }

    private fun startForegroundWithNotification(text: String) {
        val channelId = "joker_hid_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Joker Bluetooth HID", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Joker BT Active")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(101, notification)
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
