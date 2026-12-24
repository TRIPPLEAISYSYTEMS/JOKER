package com.keyglide.bthid

import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Complex, humane unattended workflows executed directly over Bluetooth HID.
 * Every digit, formula, note, and console command is typed one character at a time.
 */
object HumanWorkflows {

    private val regions = listOf(
        "Midwest", "Coastal", "Central", "Highland", "Metro",
        "Harbor", "Summit", "Valley", "Mesa", "Delta"
    )

    private val notes = listOf(
        "Verified OK", "Adjusted Q3", "Rechecked sum",
        "Updated forecast", "Audit passed", "Corrected entry"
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

    suspend fun runExcelHumanWorkflow(
        service: KeyGlideHidService,
        wpm: Int,
        typos: Boolean,
        onStep: (String) -> Unit
    ) {
        var addedRows = 0
        while (true) {
            // 1) Gentle curved mouse glide + arrow navigation across cells
            onStep("Excel: gliding & reviewing cells...")
            service.moveMouseSmooth(Random.nextInt(-85, 86), Random.nextInt(-55, 56))
            repeat(Random.nextInt(2, 5)) {
                val arrow = listOf(
                    HidDescriptors.KEY_DOWN,
                    HidDescriptors.KEY_RIGHT,
                    HidDescriptors.KEY_UP,
                    HidDescriptors.KEY_LEFT
                ).random()
                service.sendKeySuspend(arrow)
                delay(Random.nextLong(220, 620))
            }

            // 2) Edit & correct an existing numeric cell via F2 + Backspace + char-by-char retype
            val corrected = Random.nextInt(28000, 74000).toString()
            onStep("Excel: editing cell -> $corrected")
            service.sendKeySuspend(HidDescriptors.KEY_F2)
            delay(Random.nextLong(220, 400))
            repeat(Random.nextInt(5, 8)) {
                service.sendKeySuspend(HidDescriptors.KEY_BACKSPACE)
                delay(Random.nextLong(55, 115))
            }
            service.typeTextHuman(corrected, wpm, typos)
            service.sendKeySuspend(HidDescriptors.KEY_ENTER)
            delay(Random.nextLong(1200, 2800))

            // 3) Append a new row filled with random values & live SUM formula typed char-by-char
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

                onStep("Excel: adding row $rowNum ($region)...")
                service.sendKeySuspend(HidDescriptors.KEY_HOME)
                delay(240)
                val fields = listOf(region, q1, q2, q3, q4, formula, note)
                for (value in fields) {
                    service.typeTextHuman(value, wpm, typos)
                    service.sendKeySuspend(HidDescriptors.KEY_TAB)
                    delay(Random.nextLong(180, 460))
                }
                service.sendKeySuspend(HidDescriptors.KEY_ENTER)
                delay(Random.nextLong(1400, 3200))
            }

            // 4) Realistic reading pause with scroll-down then scroll-back
            onStep("Excel: reading pause & scroll-back...")
            service.sendMouseReport(0, 0, 0, -4)
            delay(Random.nextLong(3500, 6500))
            service.sendMouseReport(0, 0, 0, 4)

            // Occasional save (Ctrl+S)
            if (Random.nextInt(100) < 35) {
                onStep("Excel: saving (Ctrl+S)")
                service.sendKeySuspend(0x16, HidDescriptors.MOD_LEFT_CTRL) // 's'
            }

            delay(Random.nextLong(3500, 8000))
        }
    }

    suspend fun runPowerShellHumanWorkflow(
        service: KeyGlideHidService,
        wpm: Int,
        typos: Boolean,
        onStep: (String) -> Unit
    ) {
        while (true) {
            val cmd = consoleCommands.random()
            onStep("Typing: ${cmd.take(32)}")
            service.moveMouseSmooth(Random.nextInt(-60, 61), Random.nextInt(-40, 41))
            service.typeTextHuman(cmd, wpm, typos)
            delay(Random.nextLong(220, 480))
            service.sendKeySuspend(HidDescriptors.KEY_ENTER)

            // Pause to read output, then scroll slightly
            delay(Random.nextLong(4000, 9000))
            service.sendMouseReport(0, 0, 0, -3)
            delay(Random.nextLong(1800, 3800))
            service.sendMouseReport(0, 0, 0, 3)
            delay(Random.nextLong(2800, 6200))
        }
    }

    suspend fun runMixedWorkSession(
        service: KeyGlideHidService,
        wpm: Int,
        typos: Boolean,
        onStep: (String) -> Unit
    ) {
        while (true) {
            // Alternate subtle mouse drift, single Excel cell correction, reading pause, and silent F15
            onStep("Session: smooth mouse drift...")
            service.moveMouseSmooth(Random.nextInt(-110, 111), Random.nextInt(-75, 76))
            delay(Random.nextLong(1500, 3500))

            if (Random.nextBoolean()) {
                val valNum = Random.nextInt(19000, 68000).toString()
                onStep("Session: cell edit -> $valNum")
                service.sendKeySuspend(HidDescriptors.KEY_F2)
                delay(240)
                repeat(6) {
                    service.sendKeySuspend(HidDescriptors.KEY_BACKSPACE)
                    delay(Random.nextLong(55, 110))
                }
                service.typeTextHuman(valNum, wpm, typos)
                service.sendKeySuspend(HidDescriptors.KEY_ENTER)
            } else {
                onStep("Session: silent F15 & scroll-back")
                service.sendKeySuspend(HidDescriptors.KEY_F15)
                service.sendMouseReport(0, 0, 0, -3)
                delay(Random.nextLong(2400, 4600))
                service.sendMouseReport(0, 0, 0, 3)
            }

            delay(Random.nextLong(4000, 9500))
        }
    }
}
