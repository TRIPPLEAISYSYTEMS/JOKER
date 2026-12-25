package com.joker.bthid

import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.random.Random

/**
 * Natural, clean unattended workflows executed directly from the phone over Bluetooth HID.
 * Includes curved Bezier cursor motion, variable scroll bursts, dead-zone reading rests,
 * smooth zero-typo burst typing, safe shortcut variety, and multi-step
 * Session Routines (Research, Spreadsheet/Doc Review, Excel Live Edit, PowerShell, Keep-Awake, Playlist).
 */
object HumanWorkflows {

    @Volatile private var skipRequested = false

    fun requestSkipCurrentStep() {
        skipRequested = true
    }

    fun clearSkipRequest() {
        skipRequested = false
    }

    data class QueueProgress(
        val round: Int,
        val stepIndex: Int,
        val totalSteps: Int,
        val stepName: String,
        val remainingStepSec: Int,
        val inBreakGap: Boolean,
        val statusText: String
    )

    data class SimulatorConfig(
        val mode: String = "excel", // "excel", "research", "review", "powershell", "keepawake", "playlist"
        val intervalMinSec: Int = 6,
        val intervalMaxSec: Int = 18,
        val durationMinutes: Int = 0, // 0 = run until stopped; -1 = randomized 25–45 min session
        val typingWpm: Int = 48,
        val simulateTypos: Boolean = false,
        val typoRatioPct: Int = 4,
        val caseJumbleEnabled: Boolean = false,
        val caseJumbleRatioPct: Int = 8,
        val scrollBack: Boolean = true,
        val allowDeadZoneResting: Boolean = true,
        val allowSafeShortcuts: Boolean = false,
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
        "Good reference - compare latency notes with section 2.",
        "Follow up on timeline dates during afternoon review.",
        "Key takeaway: verify totals after updating row entries.",
        "Re-read pricing assumptions on the previous tab."
    )

    private val harmlessSearchTerms = listOf(
        "summary", "total", "overview", "notes", "date", "review", "update"
    )

    private val consoleCommands = listOf(
        "ver",
        "date /t",
        "time /t",
        "echo [OK] %TIME% :: synthetic tick",
        "ping -n 1 127.0.0.1 >nul && echo LOOPBACK_OK",
        "powershell -NoProfile -Command \"Get-Date -Format 'HH:mm:ss'\"",
        "powershell -NoProfile -Command \"Write-Host '[PASS] synthetic check' -ForegroundColor Green\"",
        "powershell -NoProfile -Command \"1..5 | ForEach-Object { '{0}: {1}' -f \$_, (\$_ * \$_) }\""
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
        while (remaining > 0L && !skipRequested) {
            service.waitIfPaused()
            val slice = minOf(remaining, 1000L)
            delay(slice)
            remaining -= slice
            if (remaining > 0L && remaining % 5000L < 1000L) {
                onStep("$label (${(remaining / 1000L)}s left)")
            }
        }
    }

    suspend fun performCompletionAction(
        service: JokerHidService,
        config: WorkflowStore.CompletionConfig,
        onStep: (String) -> Unit
    ) {
        if (config.action == WorkflowStore.CompletionAction.NONE) return
        val cmd = when (config.action) {
            WorkflowStore.CompletionAction.NONE -> return
            WorkflowStore.CompletionAction.COMMAND -> config.customCommand.trim()
            WorkflowStore.CompletionAction.SLEEP ->
                "powershell -NoProfile -WindowStyle Hidden -Command \"Add-Type -Assembly System.Windows.Forms;[System.Windows.Forms.Application]::SetSuspendState('Suspend',\$false,\$false)\""
            WorkflowStore.CompletionAction.HIBERNATE -> "shutdown /h"
            WorkflowStore.CompletionAction.SHUTDOWN -> "shutdown /s /t 15"
        }
        if (cmd.isBlank()) {
            onStep("Completion action skipped: custom command was blank.")
            return
        }
        if (config.action == WorkflowStore.CompletionAction.COMMAND) {
            val check = ScriptGuardrails.validate(cmd)
            if (!check.allowed) {
                onStep("Completion blocked by guardrails: ${check.reason}")
                return
            }
        }
        service.waitIfPaused()
        onStep("Completion: opening Windows Run (Win+R)...")
        delay(450L)
        service.ensureCapsLockOff()
        service.sendKeySuspend(HidDescriptors.KEY_R, HidDescriptors.MOD_LEFT_GUI)
        delay(850L)
        service.ensureCapsLockOff()
        onStep("Completion: running ${config.action.label}...")
        service.typeTextHuman(cmd, wpm = 62, simulateTypos = false, exactMode = true)
        delay(220L)
        service.sendKeySuspend(HidDescriptors.KEY_ENTER)
        delay(350L)
        onStep("Completion sent: ${cmd.take(42)}")
    }

    suspend fun runCatalogItemOnce(
        service: JokerHidService,
        title: String,
        payload: String,
        isMousePattern: Boolean,
        pressEnter: Boolean,
        wpm: Int,
        repeatCount: Int = 1,
        pauseBetweenSec: Int = 2,
        onStep: (String) -> Unit
    ) {
        val reps = repeatCount.coerceIn(1, 50)
        for (r in 1..reps) {
            if (skipRequested) break
            service.waitIfPaused()
            if (isMousePattern) {
                onStep("Mouse pattern ($r/$reps): $title")
                service.runMousePattern(payload)
            } else {
                val guard = ScriptGuardrails.validate(payload)
                if (!guard.allowed) {
                    onStep("Blocked by guardrails: ${guard.reason}")
                    return
                }
                onStep("Typing ($r/$reps): ${payload.take(36)}")
                service.ensureCapsLockOff()
                service.typeTextHuman(payload, wpm, simulateTypos = false, exactMode = true)
                if (pressEnter) {
                    delay(110L)
                    service.sendKeySuspend(HidDescriptors.KEY_ENTER)
                }
            }
            if (r < reps && !skipRequested) {
                sleepInterruptible(service, pauseBetweenSec.coerceIn(1, 60) * 1000L, "Repeat pause", onStep)
            }
        }
    }

    private suspend fun executeScriptQueueStep(
        service: JokerHidService,
        item: WorkflowStore.QueueItem,
        onStep: (String) -> Unit
    ) {
        val (safeLines, blockedCount) = ScriptGuardrails.sanitizeScriptLines(item.payload)
        if (blockedCount > 0) {
            onStep("Guardrails skipped $blockedCount unsafe line(s) in '${item.name}'.")
        }
        if (safeLines.isEmpty()) {
            onStep("Script '${item.name}' has no allowed terminal lines.")
            return
        }
        val reps = item.repeatCount.coerceIn(1, 20)
        for (r in 1..reps) {
            if (skipRequested) break
            for ((lIdx, line) in safeLines.withIndex()) {
                if (skipRequested) break
                service.waitIfPaused()
                onStep("Script ($r/$reps) line ${lIdx + 1}/${safeLines.size}: ${line.take(30)}")
                service.ensureCapsLockOff()
                service.typeTextHuman(line, item.typingWpm, simulateTypos = false, exactMode = true)
                delay(100L)
                service.sendKeySuspend(HidDescriptors.KEY_ENTER)
                delay(Random.nextLong(190L, 420L))
            }
            if (r < reps && !skipRequested) {
                sleepInterruptible(service, item.intervalMinSec.coerceIn(1, 60) * 1000L, "Script repeat pause", onStep)
            }
        }
    }

    suspend fun runSimulator(
        service: JokerHidService,
        cfg: SimulatorConfig,
        completion: WorkflowStore.CompletionConfig = WorkflowStore.CompletionConfig(),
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

        while (System.currentTimeMillis() < endMs && !skipRequested) {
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

            if (cfg.mode == "idle") {
                val remSec = if (endMs == Long.MAX_VALUE) 60 else ((endMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                onStep("Quiet break — resting cursor (${remSec}s left)")
                sleepInterruptible(service, minOf(5_000L, (endMs - System.currentTimeMillis()).coerceAtLeast(0L)), "Quiet break", onStep)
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

            if (skipRequested) break

            // Occasional harmless navigation shortcut (Ctrl+Tab / Ctrl+Shift+Tab / Alt+Tab / Ctrl+F)
            if (cfg.allowSafeShortcuts && activeMode != "powershell" && Random.nextInt(100) < 28) {
                performSafeShortcut(service, cfg, cycle, onStep)
            }

            val remainingMs = if (endMs == Long.MAX_VALUE) randomIntervalMs(cfg) else (endMs - System.currentTimeMillis()).coerceAtLeast(0L)
            val waitMs = minOf(randomIntervalMs(cfg), remainingMs)
            if (waitMs > 0L && !skipRequested) {
                sleepInterruptible(service, waitMs, "Cycle #$cycle complete — cooling down", onStep)
            }
        }

        if (skipRequested) {
            onStep("Skipped to next workflow...")
        } else {
            onStep("Completed $effectiveDurationMin min session ($cycle cycles).")
            if (effectiveDurationMin > 0 && completion.action != WorkflowStore.CompletionAction.NONE) {
                performCompletionAction(service, completion, onStep)
            }
        }
    }

    /**
     * Runs an ordered list of workflows, 1,000-catalog actions, or full scripts end-to-end.
     * Supports loopCount (1..N or -1 infinite) when targetTotalHours == 0, or looping until targetTotalHours elapses,
     * with randomized transition breaks, Skip support, and optional PC completion action (command/sleep/hibernate/shutdown).
     */
    suspend fun runWorkflowQueue(
        service: JokerHidService,
        queue: List<WorkflowStore.QueueItem>,
        settings: WorkflowStore.QueueSettings,
        completion: WorkflowStore.CompletionConfig = WorkflowStore.CompletionConfig(),
        onProgress: (QueueProgress) -> Unit
    ) {
        if (queue.isEmpty()) return
        val startMs = System.currentTimeMillis()
        val marathonEndMs = if (settings.targetTotalHours > 0) {
            startMs + settings.targetTotalHours * 3_600_000L
        } else {
            Long.MAX_VALUE
        }
        val targetLoops = if (settings.targetTotalHours > 0) Int.MAX_VALUE else settings.loopCount
        val loGap = settings.gapMinSec.coerceIn(1, 300)
        val hiGap = maxOf(loGap, settings.gapMaxSec.coerceIn(1, 600))
        var round = 1

        while (true) {
            for ((idx, item) in queue.withIndex()) {
                if (System.currentTimeMillis() >= marathonEndMs) {
                    onProgress(
                        QueueProgress(
                            round,
                            queue.lastIndex,
                            queue.size,
                            item.name,
                            0,
                            false,
                            "Marathon complete (${settings.targetTotalHours}h target reached)."
                        )
                    )
                    if (completion.action != WorkflowStore.CompletionAction.NONE) {
                        performCompletionAction(service, completion) { step ->
                            onProgress(QueueProgress(round, queue.lastIndex, queue.size, item.name, 0, false, step))
                        }
                    }
                    return
                }

                skipRequested = false
                service.waitIfPaused()
                service.ensureCapsLockOff()

                when (item.itemType) {
                    "catalog" -> {
                        onProgress(
                            QueueProgress(
                                round,
                                idx,
                                queue.size,
                                item.name,
                                0,
                                false,
                                "[Pass $round] ${idx + 1}/${queue.size} ${item.name} (${item.repeatCount}x)"
                            )
                        )
                        runCatalogItemOnce(
                            service = service,
                            title = item.name,
                            payload = item.payload,
                            isMousePattern = item.isMousePattern,
                            pressEnter = item.pressEnter,
                            wpm = item.typingWpm,
                            repeatCount = item.repeatCount,
                            pauseBetweenSec = item.intervalMinSec
                        ) { stepText ->
                            onProgress(
                                QueueProgress(
                                    round,
                                    idx,
                                    queue.size,
                                    item.name,
                                    0,
                                    false,
                                    "[$round] ${idx + 1}/${queue.size} ${item.name} · $stepText"
                                )
                            )
                        }
                    }
                    "script" -> {
                        onProgress(
                            QueueProgress(
                                round,
                                idx,
                                queue.size,
                                item.name,
                                0,
                                false,
                                "[Pass $round] ${idx + 1}/${queue.size} Script: ${item.name}"
                            )
                        )
                        executeScriptQueueStep(service, item) { stepText ->
                            onProgress(
                                QueueProgress(
                                    round,
                                    idx,
                                    queue.size,
                                    item.name,
                                    0,
                                    false,
                                    "[$round] ${idx + 1}/${queue.size} ${item.name} · $stepText"
                                )
                            )
                        }
                    }
                    else -> {
                        val stepDurationMin = item.durationMinutes.coerceIn(1, 240)
                        val stepStartMs = System.currentTimeMillis()
                        val stepEndMs = minOf(stepStartMs + stepDurationMin * 60_000L, marathonEndMs)
                        val effectiveMins = ((stepEndMs - stepStartMs) / 60_000L).toInt().coerceAtLeast(1)
                        val cfg = item.toSimulatorConfig().copy(durationMinutes = effectiveMins)

                        onProgress(
                            QueueProgress(
                                round,
                                idx,
                                queue.size,
                                item.name,
                                ((stepEndMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0),
                                false,
                                "Pass $round · Step ${idx + 1}/${queue.size}: ${item.name} (${effectiveMins}m)"
                            )
                        )

                        runSimulator(service, cfg) { stepText ->
                            val remSec = ((stepEndMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                            onProgress(
                                QueueProgress(
                                    round,
                                    idx,
                                    queue.size,
                                    item.name,
                                    remSec,
                                    false,
                                    "[$round] ${idx + 1}/${queue.size} ${item.name} · $stepText"
                                )
                            )
                        }
                    }
                }

                skipRequested = false
                if (System.currentTimeMillis() >= marathonEndMs) {
                    break
                }

                val isLastStepOfFinalPass = settings.targetTotalHours == 0 &&
                    targetLoops > 0 &&
                    round >= targetLoops &&
                    idx == queue.lastIndex

                if (!isLastStepOfFinalPass) {
                    val gapSec = Random.nextInt(loGap, hiGap + 1)
                    var left = gapSec
                    while (left > 0 && !skipRequested && System.currentTimeMillis() < marathonEndMs) {
                        service.waitIfPaused()
                        val nextName = queue[(idx + 1) % queue.size].name
                        onProgress(
                            QueueProgress(
                                round,
                                idx,
                                queue.size,
                                item.name,
                                left,
                                true,
                                "Break (${left}s) → Next: $nextName"
                            )
                        )
                        delay(1000L)
                        left--
                    }
                    skipRequested = false
                }
            }

            if (settings.targetTotalHours == 0 && targetLoops > 0 && round >= targetLoops) {
                val passMsg = if (targetLoops == 1) "1 pass" else "$round passes"
                onProgress(
                    QueueProgress(
                        round,
                        queue.lastIndex,
                        queue.size,
                        queue.last().name,
                        0,
                        false,
                        "Queue finished! Completed ${queue.size} items × $passMsg."
                    )
                )
                if (completion.action != WorkflowStore.CompletionAction.NONE) {
                    performCompletionAction(service, completion) { step ->
                        onProgress(QueueProgress(round, queue.lastIndex, queue.size, queue.last().name, 0, false, step))
                    }
                }
                return
            }
            round++
        }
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
            service.typeTextHuman(
                note,
                cfg.typingWpm,
                simulateTypos = cfg.simulateTypos,
                exactMode = !cfg.simulateTypos && !cfg.caseJumbleEnabled,
                typoRatioPct = cfg.typoRatioPct,
                caseJumbleEnabled = cfg.caseJumbleEnabled,
                caseJumbleRatioPct = cfg.caseJumbleRatioPct
            )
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
                service.typeTextHuman(
                    term,
                    cfg.typingWpm,
                    simulateTypos = cfg.simulateTypos,
                    exactMode = !cfg.simulateTypos && !cfg.caseJumbleEnabled,
                    typoRatioPct = cfg.typoRatioPct,
                    caseJumbleEnabled = cfg.caseJumbleEnabled,
                    caseJumbleRatioPct = cfg.caseJumbleRatioPct
                )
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
        service.typeTextHuman(corrected, cfg.typingWpm, simulateTypos = false, exactMode = true)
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
                val isFormula = value.startsWith("=")
                service.typeTextHuman(
                    value,
                    cfg.typingWpm,
                    simulateTypos = !isFormula && cfg.simulateTypos,
                    exactMode = isFormula || (!cfg.simulateTypos && !cfg.caseJumbleEnabled),
                    typoRatioPct = cfg.typoRatioPct,
                    caseJumbleEnabled = !isFormula && cfg.caseJumbleEnabled,
                    caseJumbleRatioPct = cfg.caseJumbleRatioPct
                )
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
        val guard = ScriptGuardrails.validate(cmd)
        if (!guard.allowed) {
            onStep("[$cycle] Skipped blocked command: ${guard.reason}")
            return
        }
        onStep("[$cycle] Terminal: ${cmd.take(34)}")
        service.moveMouseSmooth(Random.nextInt(-60, 61), Random.nextInt(-40, 41))
        service.typeTextHuman(cmd, cfg.typingWpm, simulateTypos = false, exactMode = true)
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
        @Suppress("UNUSED_PARAMETER") typos: Boolean = false,
        onStep: (String) -> Unit
    ) = runSimulator(service, SimulatorConfig(mode = "excel", typingWpm = wpm, simulateTypos = false), onStep = onStep)

    suspend fun runPowerShellHumanWorkflow(
        service: JokerHidService,
        wpm: Int,
        @Suppress("UNUSED_PARAMETER") typos: Boolean = false,
        onStep: (String) -> Unit
    ) = runSimulator(service, SimulatorConfig(mode = "powershell", typingWpm = wpm, simulateTypos = false), onStep = onStep)

    suspend fun runMixedWorkSession(
        service: JokerHidService,
        wpm: Int,
        @Suppress("UNUSED_PARAMETER") typos: Boolean = false,
        onStep: (String) -> Unit
    ) = runSimulator(service, SimulatorConfig(mode = "playlist", typingWpm = wpm, simulateTypos = false), onStep = onStep)
}
