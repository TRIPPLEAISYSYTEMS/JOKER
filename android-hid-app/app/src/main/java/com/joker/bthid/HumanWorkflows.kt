package com.joker.bthid

import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.random.Random

/**
 * Natural, humane unattended workflows executed directly from the phone over Bluetooth HID.
 * Includes curved Bezier cursor motion, variable scroll bursts, dead-zone reading rests,
 * burst typing with QWERTY typos + Backspace fixes, safe shortcut variety, and multi-step
 * Session Routines (Research, Spreadsheet/Doc Review, Excel Live Edit, PowerShell, Keep-Awake, Playlist).
 */
object HumanWorkflows {

    data class SimulatorConfig(
        val mode: String = "excel", // "excel", "research", "review", "powershell", "keepawake", "playlist"
        val intervalMinSec: Int = 6,
        val intervalMaxSec: Int = 18,
        val durationMinutes: Int = 0, // 0 = run until stopped; -1 = randomized 25–45 min session
        val typingWpm: Int = 48,
        val simulateTypos: Boolean = true,
        val scrollBack: Boolean = true,
        val allowDeadZoneResting: Boolean = true,
        val allowSafeShortcuts: Boolean = true,
        val workHoursEnabled: Boolean = false,
        val startHour: Int = 9,
        val endHour: Int = 17,
        val breakPauseMin: Int = 5
    )

    private val regions = listOf(
        "Midwest", "Coastal", "Central", "Highland", "Metro",
        "Harbor", "Summit", "Valley", "Mesa", "Delta"
    )

    private val notes = listOf(
        "Verified OK", "Adjusted Q3", "Rechecked sum",
        "Updated forecast", "Audit passed", "Corrected entry"
    )

    private val researchNotes = listOf(
        "Double-check Q3 summary figures before finalizing.",
        "Good reference — compare latency notes with section 2.",
        "Follow up on timeline dates during afternoon review.",
        "Key takeaway: verify totals after updating row entries.",
        "Re-read pricing assumptions on the previous tab."
    )

    private val harmlessSearchTerms = listOf(
        "summary", "total", "overview", "notes", "date", "review", "update"
    )

    private val consoleCommands = listOf(
        "color 0A && dir /w",
        "color 0B && tree /a",
        "color 0E && whoami && hostname",
        "color 0F && ver && date /t",
        "color 07 && tasklist /fi \"status eq running\" | more",
        "powershell -NoProfile -Command \"Get-ChildItem -File | Select -First 8 Name, Length\"",
        "powershell -NoProfile -Command \"Get-PSDrive C | Select Used, Free\"",
        "winget upgrade"
    )

    private fun isInsideWorkHours(cfg: SimulatorConfig): Boolean {
        if (!cfg.workHoursEnabled) return true
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (cfg.startHour <= cfg.endHour) {
            hour in cfg.startHour until cfg.endHour
        } else {
            hour >= cfg.startHour || hour < cfg.endHour
        }
    }

    private fun randomIntervalMs(cfg: SimulatorConfig): Long {
        val lo = cfg.intervalMinSec.coerceIn(2, 180)
        val hi = maxOf(lo, cfg.intervalMaxSec.coerceIn(2, 300))
        return Random.nextLong(lo * 1000L, hi * 1000L + 500L)
    }

    private suspend fun sleepInterruptible(service: JokerHidService, totalMs: Long, label: String, onStep: (String) -> Unit) {
        var remaining = totalMs
        while (remaining > 0L) {
            service.waitIfPaused()
            val slice = minOf(remaining, 1000L)
            delay(slice)
            remaining -= slice
            if (remaining > 0L && remaining % 5000L < 1000L) {
                onStep("$label (${(remaining / 1000L)}s left)")
            }
        }
    }

    suspend fun runSimulator(
        service: JokerHidService,
        cfg: SimulatorConfig,
        onStep: (String) -> Unit
    ) {
        val startMs = System.currentTimeMillis()
        val effectiveDurationMin = when {
            cfg.durationMinutes < 0 -> Random.nextInt(25, 46) // Randomized 25–45 min session
            else -> cfg.durationMinutes
        }
        val endMs = if (effectiveDurationMin > 0) startMs + effectiveDurationMin * 60_000L else Long.MAX_VALUE
        var cycle = 0
        var addedRows = 0
        var nextBreakAtMs = if (cfg.breakPauseMin > 0) startMs + 45 * 60_000L else Long.MAX_VALUE

        if (cfg.durationMinutes < 0) {
            onStep("Randomized session scheduled for $effectiveDurationMin min...")
            delay(600L)
        }

        while (System.currentTimeMillis() < endMs) {
            service.waitIfPaused()

            if (!isInsideWorkHours(cfg)) {
                onStep("Outside work hours (${cfg.startHour}:00–${cfg.endHour}:00) — waiting...")
                sleepInterruptible(service, 30_000L, "Outside work hours", onStep)
                continue
            }

            if (cfg.workHoursEnabled && cfg.breakPauseMin > 0 && System.currentTimeMillis() >= nextBreakAtMs) {
                onStep("Automatic break pause (${cfg.breakPauseMin} min)...")
                sleepInterruptible(service, cfg.breakPauseMin * 60_000L, "Scheduled break", onStep)
                nextBreakAtMs = System.currentTimeMillis() + 45 * 60_000L
                continue
            }

            // Occasional dead-zone resting (15–90s completely still while "reading")
            if (cfg.allowDeadZoneResting && cycle > 0 && Random.nextInt(100) < 22) {
                val restSec = Random.nextInt(15, 91)
                onStep("Dead-zone reading rest (${restSec}s completely still)...")
                sleepInterruptible(service, restSec * 1000L, "Reading — cursor resting", onStep)
                continue
            }

            cycle++
            val activeMode = when (cfg.mode) {
                "playlist" -> when (cycle % 5) {
                    1 -> "excel"
                    2 -> "research"
                    3 -> "review"
                    4 -> "powershell"
                    else -> "keepawake"
                }
                else -> cfg.mode
            }

            when (activeMode) {
                "excel" -> {
                    addedRows = performExcelStep(service, cfg, addedRows, cycle, onStep)
                }
                "research" -> {
                    performResearchRoutine(service, cfg, cycle, onStep)
                }
                "review" -> {
                    performSpreadsheetReviewRoutine(service, cfg, cycle, onStep)
                }
                "powershell" -> {
                    performPowerShellStep(service, cfg, cycle, onStep)
                }
                else -> {
                    performKeepAwakeStep(service, cfg, cycle, onStep)
                }
            }

            // Occasional harmless navigation shortcut (Ctrl+Tab / Ctrl+Shift+Tab / Alt+Tab / Ctrl+F)
            if (cfg.allowSafeShortcuts && activeMode != "powershell" && Random.nextInt(100) < 28) {
                performSafeShortcut(service, cfg, cycle, onStep)
            }

            val waitMs = randomIntervalMs(cfg)
            sleepInterruptible(service, waitMs, "Cycle #$cycle complete — cooling down", onStep)
        }

        onStep("Completed $effectiveDurationMin min session ($cycle cycles).")
    }

    /**
     * Research Workflow Routine:
     * Switch browser tabs -> variable scroll burst -> reading pause -> highlight phrase ->
     * Alt+Tab to notepad/doc -> burst-type a short harmless note -> Alt+Tab back.
     */
    private suspend fun performResearchRoutine(
        service: JokerHidService,
        cfg: SimulatorConfig,
        cycle: Int,
        onStep: (String) -> Unit
    ) {
        onStep("[$cycle] Research: curved glide & tab switch...")
        service.moveMouseSmooth(Random.nextInt(-130, 131), Random.nextInt(-85, 86))
        if (cfg.allowSafeShortcuts) {
            val back = Random.nextInt(100) < 35
            val mods = if (back) (HidDescriptors.MOD_LEFT_CTRL.toInt() or HidDescriptors.MOD_LEFT_SHIFT.toInt()).toByte()
            else HidDescriptors.MOD_LEFT_CTRL
            service.sendKeySuspend(HidDescriptors.KEY_TAB, mods)
            delay(Random.nextLong(600, 1500))
        }

        if (cfg.scrollBack) {
            service.scrollBurstHuman(6, 18) { msg -> onStep("[$cycle] Research: $msg") }
        }

        // Briefly highlight a short phrase then release
        onStep("[$cycle] Research: highlighting phrase...")
        service.clickMouse(1, false)
        delay(Random.nextLong(220, 480))
        repeat(Random.nextInt(4, 9)) {
            service.waitIfPaused()
            service.sendKeySuspend(HidDescriptors.KEY_RIGHT, HidDescriptors.MOD_LEFT_SHIFT)
            delay(Random.nextLong(70, 150))
        }
        delay(Random.nextLong(800, 1800))

        // Switch to notepad/doc, burst-type a short note, and return
        if (cfg.allowSafeShortcuts && Random.nextInt(100) < 60) {
            val note = researchNotes.random()
            onStep("[$cycle] Research: Alt+Tab -> typing short note...")
            service.sendKeySuspend(HidDescriptors.KEY_TAB, HidDescriptors.MOD_LEFT_ALT)
            delay(Random.nextLong(650, 1250))
            service.typeTextHuman(note, cfg.typingWpm, cfg.simulateTypos)
            service.sendKeySuspend(HidDescriptors.KEY_ENTER)
            delay(Random.nextLong(900, 2100))
            onStep("[$cycle] Research: Alt+Tab back to browser...")
            service.sendKeySuspend(HidDescriptors.KEY_TAB, HidDescriptors.MOD_LEFT_ALT)
        } else {
            // Deselect cleanly
            service.sendKeySuspend(HidDescriptors.KEY_RIGHT)
        }
    }

    /**
     * Spreadsheet / Doc Review Routine:
     * Bezier cursor glide -> arrow-key browsing -> variable scroll burst -> reading pause ->
     * harmless copy/paste check -> save (Ctrl+S).
     */
    private suspend fun performSpreadsheetReviewRoutine(
        service: JokerHidService,
        cfg: SimulatorConfig,
        cycle: Int,
        onStep: (String) -> Unit
    ) {
        onStep("[$cycle] Review: Bezier glide & arrow-key browsing...")
        service.moveMouseSmooth(Random.nextInt(-105, 106), Random.nextInt(-70, 71))
        repeat(Random.nextInt(3, 7)) {
            service.waitIfPaused()
            val arrow = listOf(
                HidDescriptors.KEY_DOWN,
                HidDescriptors.KEY_RIGHT,
                HidDescriptors.KEY_UP,
                HidDescriptors.KEY_LEFT
            ).random()
            service.sendKeySuspend(arrow)
            delay(Random.nextLong(260, 720))
        }

        if (cfg.scrollBack) {
            service.scrollBurstHuman(6, 16) { msg -> onStep("[$cycle] Review: $msg") }
        }

        if (cfg.allowSafeShortcuts && Random.nextInt(100) < 40) {
            onStep("[$cycle] Review: copying note & moving to next cell...")
            service.sendKeySuspend(HidDescriptors.KEY_C, HidDescriptors.MOD_LEFT_CTRL)
            delay(Random.nextLong(350, 750))
            service.sendKeySuspend(HidDescriptors.KEY_DOWN)
            delay(Random.nextLong(250, 520))
            service.sendKeySuspend(HidDescriptors.KEY_V, HidDescriptors.MOD_LEFT_CTRL)
            delay(Random.nextLong(500, 1200))
        }

        onStep("[$cycle] Review: saving (Ctrl+S)...")
        service.sendKeySuspend(HidDescriptors.KEY_S, HidDescriptors.MOD_LEFT_CTRL)
        delay(Random.nextLong(400, 1100))
    }

    private suspend fun performSafeShortcut(
        service: JokerHidService,
        cfg: SimulatorConfig,
        cycle: Int,
        onStep: (String) -> Unit
    ) {
        when (Random.nextInt(4)) {
            0 -> {
                onStep("[$cycle] Safe shortcut: Ctrl+Tab (next tab)")
                service.sendKeySuspend(HidDescriptors.KEY_TAB, HidDescriptors.MOD_LEFT_CTRL)
                delay(Random.nextLong(1200, 2600))
            }
            1 -> {
                onStep("[$cycle] Safe shortcut: Ctrl+Shift+Tab (previous tab)")
                val mods = (HidDescriptors.MOD_LEFT_CTRL.toInt() or HidDescriptors.MOD_LEFT_SHIFT.toInt()).toByte()
                service.sendKeySuspend(HidDescriptors.KEY_TAB, mods)
                delay(Random.nextLong(1200, 2600))
            }
            2 -> {
                val term = harmlessSearchTerms.random()
                onStep("[$cycle] Safe shortcut: Ctrl+F -> \"$term\" -> Esc")
                service.sendKeySuspend(HidDescriptors.KEY_F, HidDescriptors.MOD_LEFT_CTRL)
                delay(Random.nextLong(320, 620))
                service.typeTextHuman(term, cfg.typingWpm, cfg.simulateTypos)
                delay(Random.nextLong(1500, 3200))
                service.sendKeySuspend(HidDescriptors.KEY_ESC)
            }
            else -> {
                onStep("[$cycle] Safe shortcut: Alt+Tab peek & return")
                service.sendKeySuspend(HidDescriptors.KEY_TAB, HidDescriptors.MOD_LEFT_ALT)
                delay(Random.nextLong(2200, 4800))
                service.sendKeySuspend(HidDescriptors.KEY_TAB, HidDescriptors.MOD_LEFT_ALT)
            }
        }
    }

    private suspend fun performExcelStep(
        service: JokerHidService,
        cfg: SimulatorConfig,
        currentAddedRows: Int,
        cycle: Int,
        onStep: (String) -> Unit
    ): Int {
        var addedRows = currentAddedRows
        onStep("[$cycle] Excel: Bezier glide & reviewing cells...")
        service.moveMouseSmooth(Random.nextInt(-95, 96), Random.nextInt(-60, 61))
        repeat(Random.nextInt(2, 6)) {
            service.waitIfPaused()
            val arrow = listOf(
                HidDescriptors.KEY_DOWN,
                HidDescriptors.KEY_RIGHT,
                HidDescriptors.KEY_UP,
                HidDescriptors.KEY_LEFT
            ).random()
            service.sendKeySuspend(arrow)
            delay(Random.nextLong(240, 620))
        }

        val corrected = Random.nextInt(28000, 74000).toString()
        onStep("[$cycle] Excel: editing cell -> $corrected")
        service.sendKeySuspend(HidDescriptors.KEY_F2)
        delay(Random.nextLong(220, 400))
        repeat(Random.nextInt(5, 8)) {
            service.waitIfPaused()
            service.sendKeySuspend(HidDescriptors.KEY_BACKSPACE)
            delay(Random.nextLong(55, 115))
        }
        service.typeTextHuman(corrected, cfg.typingWpm, cfg.simulateTypos)
        service.sendKeySuspend(HidDescriptors.KEY_ENTER)
        delay(Random.nextLong(900, 2200))

        if (addedRows < 10 && Random.nextInt(100) < 55) {
            addedRows++
            val region = regions.random()
            val q1 = Random.nextInt(31000, 69000).toString()
            val q2 = Random.nextInt(32000, 72000).toString()
            val q3 = Random.nextInt(30000, 75000).toString()
            val q4 = Random.nextInt(35000, 79000).toString()
            val rowNum = 6 + addedRows
            val formula = "=SUM(B$rowNum:E$rowNum)"
            val note = notes.random()

            onStep("[$cycle] Excel: adding row $rowNum ($region)...")
            service.sendKeySuspend(HidDescriptors.KEY_HOME)
            delay(220)
            for (value in listOf(region, q1, q2, q3, q4, formula, note)) {
                service.waitIfPaused()
                service.typeTextHuman(value, cfg.typingWpm, cfg.simulateTypos)
                service.sendKeySuspend(HidDescriptors.KEY_TAB)
                delay(Random.nextLong(160, 440))
            }
            service.sendKeySuspend(HidDescriptors.KEY_ENTER)
        }

        if (cfg.scrollBack) {
            service.scrollBurstHuman(6, 15) { msg -> onStep("[$cycle] Excel: $msg") }
        }

        if (Random.nextInt(100) < 38) {
            onStep("[$cycle] Excel: saving (Ctrl+S)")
            service.sendKeySuspend(HidDescriptors.KEY_S, HidDescriptors.MOD_LEFT_CTRL)
        }
        return addedRows
    }

    private suspend fun performPowerShellStep(
        service: JokerHidService,
        cfg: SimulatorConfig,
        cycle: Int,
        onStep: (String) -> Unit
    ) {
        val cmd = consoleCommands.random()
        onStep("[$cycle] Typing: ${cmd.take(34)}")
        service.moveMouseSmooth(Random.nextInt(-60, 61), Random.nextInt(-40, 41))
        service.typeTextHuman(cmd, cfg.typingWpm, cfg.simulateTypos)
        delay(Random.nextLong(220, 480))
        service.sendKeySuspend(HidDescriptors.KEY_ENTER)

        if (cfg.scrollBack) {
            service.scrollBurstHuman(6, 14) { msg -> onStep("[$cycle] Console: $msg") }
        }
    }

    private suspend fun performKeepAwakeStep(
        service: JokerHidService,
        cfg: SimulatorConfig,
        cycle: Int,
        onStep: (String) -> Unit
    ) {
        onStep("[$cycle] Keep-awake: Bezier cursor glide & silent F15")
        service.moveMouseSmooth(Random.nextInt(-115, 116), Random.nextInt(-80, 81))
        delay(Random.nextLong(1100, 2600))
        service.sendKeySuspend(HidDescriptors.KEY_F15)
        if (cfg.scrollBack) {
            service.scrollBurstHuman(6, 14) { msg -> onStep("[$cycle] Keep-awake: $msg") }
        }
    }

    suspend fun runExcelHumanWorkflow(
        service: JokerHidService,
        wpm: Int,
        typos: Boolean,
        onStep: (String) -> Unit
    ) = runSimulator(service, SimulatorConfig(mode = "excel", typingWpm = wpm, simulateTypos = typos), onStep)

    suspend fun runPowerShellHumanWorkflow(
        service: JokerHidService,
        wpm: Int,
        typos: Boolean,
        onStep: (String) -> Unit
    ) = runSimulator(service, SimulatorConfig(mode = "powershell", typingWpm = wpm, simulateTypos = typos), onStep)

    suspend fun runMixedWorkSession(
        service: JokerHidService,
        wpm: Int,
        typos: Boolean,
        onStep: (String) -> Unit
    ) = runSimulator(service, SimulatorConfig(mode = "playlist", typingWpm = wpm, simulateTypos = typos), onStep)
}
