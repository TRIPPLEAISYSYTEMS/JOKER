package com.keyglide.bthid

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private var hidService: KeyGlideHidService? = null
    private var bound = false
    private var workflowJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var dragLocked = false
    private var activeMods = 0
    private var typingWpm = 48
    private var simulateTypos = true
    private var lastPadX = 0f
    private var lastPadY = 0f
    private var padDownTime = 0L
    private var padMoved = 0f

    private lateinit var statusView: TextView
    private lateinit var workflowStatusView: TextView

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        startAndBindHidService()
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            hidService = (service as KeyGlideHidService.LocalBinder).getService()
            bound = true
            hidService?.setStatusListener { msg, _ ->
                runOnUiThread { statusView.text = msg }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            bound = false
            hidService = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        requestBluetoothPermissions()
    }

    override fun onDestroy() {
        workflowJob?.cancel()
        scope.cancel()
        if (bound) {
            unbindService(connection)
            bound = false
        }
        super.onDestroy()
    }

    private fun requestBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val needed = arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_SCAN
            ).filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
            if (needed.isNotEmpty()) {
                permissionLauncher.launch(needed.toTypedArray())
                return
            }
        }
        startAndBindHidService()
    }

    private fun startAndBindHidService() {
        val intent = Intent(this, KeyGlideHidService::class.java)
        ContextCompat.startForegroundService(this, intent)
        bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    @SuppressLint("MissingPermission", "ClickableViewAccessibility")
    private fun buildUi(): View {
        val bgDark = Color.parseColor("#070D17")
        val cardBg = Color.parseColor("#0F172A")
        val padBg = Color.parseColor("#0B1220")
        val teal = Color.parseColor("#0F766E")
        val slateBorder = Color.parseColor("#1E293B")
        val textPrimary = Color.parseColor("#F1F5F9")
        val textMuted = Color.parseColor("#94A3B8")

        fun rounded(color: Int, stroke: Int = Color.TRANSPARENT, radius: Float = 28f): GradientDrawable =
            GradientDrawable().apply {
                setColor(color)
                cornerRadius = radius
                if (stroke != Color.TRANSPARENT) setStroke(2, stroke)
            }

        fun makeBtn(label: String, color: Int = cardBg, textColor: Int = textPrimary, onClick: () -> Unit): Button =
            Button(this).apply {
                text = label
                isAllCaps = false
                setTextColor(textColor)
                background = rounded(color, slateBorder, 22f)
                setPadding(24, 18, 24, 18)
                setOnClickListener { onClick() }
            }

        val root = ScrollView(this).apply {
            setBackgroundColor(bgDark)
            isFillViewport = true
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 64)
        }

        // Header
        col.addView(TextView(this).apply {
            text = "KeyGlide BT"
            textSize = 24f
            setTextColor(textPrimary)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })

        statusView = TextView(this).apply {
            text = "Initializing Bluetooth HID mouse & keyboard..."
            textSize = 13f
            setTextColor(Color.parseColor("#5EEAD4"))
            setPadding(0, 6, 0, 20)
        }
        col.addView(statusView)

        // Pair / Connect Buttons
        val pairRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val discoverBtn = makeBtn("Pair Laptop (Discoverable)", teal) {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180)
            }
            startActivity(intent)
        }
        val connectBtn = makeBtn("Connect", cardBg) {
            val ok = hidService?.connectToBondedLaptop() == true
            statusView.text = if (ok) "Connecting to paired laptop..." else "Pair your laptop in Bluetooth settings first"
        }
        pairRow.addView(discoverBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = 12 })
        pairRow.addView(connectBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f))
        col.addView(pairRow)

        // Touch Trackpad
        val pad = TextView(this).apply {
            text = "Bluetooth Trackpad\nDrag to move · Tap to click"
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(textMuted)
            background = rounded(padBg, slateBorder, 32f)
            minHeight = 520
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
        col.addView(pad, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 520).apply { topMargin = 24 })

        // Mouse Buttons Row
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(
            makeBtn("Left") { scope.launch(Dispatchers.IO) { hidService?.clickMouse(1, false) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8 }
        )
        btnRow.addView(
            makeBtn("Double") { scope.launch(Dispatchers.IO) { hidService?.clickMouse(1, true) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8 }
        )
        btnRow.addView(
            makeBtn("Right") { scope.launch(Dispatchers.IO) { hidService?.clickMouse(2, false) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8 }
        )
        lateinit var dragBtn: Button
        dragBtn = makeBtn("Drag Lock") {
            dragLocked = !dragLocked
            dragBtn.background = rounded(if (dragLocked) teal else cardBg, slateBorder, 22f)
            hidService?.sendMouseReport(if (dragLocked) 1 else 0, 0, 0, 0)
        }
        btnRow.addView(dragBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f))
        col.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 14 })

        // Scroll row
        val scrollRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scrollRow.addView(
            makeBtn("Scroll Up") { hidService?.sendMouseReport(0, 0, 0, 3) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 }
        )
        scrollRow.addView(
            makeBtn("Scroll Down") { hidService?.sendMouseReport(0, 0, 0, -3) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        col.addView(scrollRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 })

        // Live Char-by-Char Typing Section
        col.addView(TextView(this).apply {
            text = "Human char-by-char typing ($typingWpm WPM)"
            textSize = 13f
            setTextColor(textMuted)
            setPadding(0, 28, 0, 8)
        })

        val input = EditText(this).apply {
            hint = "Type text or command to type one by one..."
            setHintTextColor(textMuted)
            setTextColor(textPrimary)
            background = rounded(cardBg, slateBorder, 20f)
            setPadding(28, 24, 28, 24)
        }
        col.addView(input)

        val wpmLabel = TextView(this).apply {
            text = "Speed: $typingWpm WPM"
            textSize = 12f
            setTextColor(textMuted)
            setPadding(0, 12, 0, 4)
        }
        col.addView(wpmLabel)

        val wpmSeek = SeekBar(this).apply {
            max = 88
            progress = typingWpm - 22
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    typingWpm = 22 + p
                    wpmLabel.text = "Speed: $typingWpm WPM"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        col.addView(wpmSeek)

        val typoCheck = CheckBox(this).apply {
            text = "Simulate occasional typos & backspace fixes"
            isChecked = simulateTypos
            setTextColor(textPrimary)
            setOnCheckedChangeListener { _, checked -> simulateTypos = checked }
        }
        col.addView(typoCheck)

        // Modifiers
        val modRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val modDefs = listOf(
            "Ctrl" to HidDescriptors.MOD_LEFT_CTRL.toInt(),
            "Alt" to HidDescriptors.MOD_LEFT_ALT.toInt(),
            "Shift" to HidDescriptors.MOD_LEFT_SHIFT.toInt(),
            "Win" to HidDescriptors.MOD_LEFT_GUI.toInt()
        )
        for ((name, bit) in modDefs) {
            lateinit var mb: Button
            mb = makeBtn(name) {
                activeMods = activeMods xor bit
                val on = (activeMods and bit) != 0
                mb.background = rounded(if (on) teal else cardBg, slateBorder, 18f)
            }
            modRow.addView(mb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 })
        }
        col.addView(modRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 })

        val typeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        typeRow.addView(
            makeBtn("Type One-by-One", teal) {
                val msg = input.text.toString()
                if (msg.isNotEmpty()) {
                    scope.launch(Dispatchers.IO) {
                        hidService?.typeTextHuman(msg, typingWpm, simulateTypos)
                    }
                    input.setText("")
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f).apply { marginEnd = 8 }
        )
        typeRow.addView(
            makeBtn("Enter") { hidService?.sendKey(HidDescriptors.KEY_ENTER, activeMods.toByte()); activeMods = 0 },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f).apply { marginEnd = 8 }
        )
        typeRow.addView(
            makeBtn("Bksp") { hidService?.sendKey(HidDescriptors.KEY_BACKSPACE) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f)
        )
        col.addView(typeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 })

        // Complex Human Workflows over Bluetooth HID
        col.addView(TextView(this).apply {
            text = "Unattended Bluetooth workflows"
            textSize = 14f
            setTextColor(textPrimary)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 32, 0, 8)
        })

        workflowStatusView = TextView(this).apply {
            text = "Idle — pair laptop and open Excel or PowerShell first"
            textSize = 12f
            setTextColor(textMuted)
            setPadding(0, 0, 0, 14)
        }
        col.addView(workflowStatusView)

        fun startWorkflow(label: String, runner: suspend (KeyGlideHidService, (String) -> Unit) -> Unit) {
            val svc = hidService ?: return
            if (!svc.isConnected()) {
                workflowStatusView.text = "Not connected to a laptop over Bluetooth yet."
                return
            }
            workflowJob?.cancel()
            workflowStatusView.text = "Starting $label..."
            workflowJob = scope.launch(Dispatchers.IO) {
                runner(svc) { stepText ->
                    runOnUiThread { workflowStatusView.text = stepText }
                }
            }
        }

        col.addView(
            makeBtn("Run Excel Live Edit & Row Builder", teal) {
                startWorkflow("Excel Edit Workflow") { svc, cb ->
                    HumanWorkflows.runExcelHumanWorkflow(svc, typingWpm, simulateTypos, cb)
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
        )

        col.addView(
            makeBtn("Run PowerShell / CMD Char-by-Char") {
                startWorkflow("PowerShell Workflow") { svc, cb ->
                    HumanWorkflows.runPowerShellHumanWorkflow(svc, typingWpm, simulateTypos, cb)
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
        )

        val ctrlRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        ctrlRow.addView(
            makeBtn("Run Mixed Session") {
                startWorkflow("Mixed Work Session") { svc, cb ->
                    HumanWorkflows.runMixedWorkSession(svc, typingWpm, simulateTypos, cb)
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = 10 }
        )
        ctrlRow.addView(
            makeBtn("Stop", Color.parseColor("#7F1D1D")) {
                workflowJob?.cancel()
                workflowJob = null
                workflowStatusView.text = "Stopped."
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f)
        )
        col.addView(ctrlRow)

        root.addView(col)
        return root
    }
}
