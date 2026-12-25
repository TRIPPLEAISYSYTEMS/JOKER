package com.joker.bthid

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.random.Random
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Full-screen hardware-friendly Canvas wallpaper that renders a 32-card
 * multi-colored deck shuffling and rearranging through 6 distinct cardistry
 * formations whenever scripts or workflows are actively running.
 */
class DeckShuffleWallpaperView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private enum class Pattern {
        FAN_ARC,
        RIFFLE_WEAVE,
        SPIRAL_VORTEX,
        ORBIT_RINGS,
        CASCADE_GRID,
        DIAMOND_RIBBON
    }

    private data class CardSpec(
        val id: Int,
        val primaryColor: Int,
        val secondaryColor: Int,
        val rank: String,
        val suit: String,
        val faceUp: Boolean,
        val phaseOffset: Float
    )

    private data class Pose(
        var x: Float = 0f,
        var y: Float = 0f,
        var angleDeg: Float = 0f,
        var scale: Float = 1f,
        var alpha: Float = 1f,
        var zOrder: Float = 0f
    )

    private val palettePairs = listOf(
        Color.parseColor("#8B5CF6") to Color.parseColor("#6D28D9"), // Royal Violet
        Color.parseColor("#06B6D4") to Color.parseColor("#0284C7"), // Electric Cyan
        Color.parseColor("#F43F5E") to Color.parseColor("#BE123C"), // Crimson Rose
        Color.parseColor("#10B981") to Color.parseColor("#047857"), // Emerald
        Color.parseColor("#F59E0B") to Color.parseColor("#D97706"), // Warm Amber
        Color.parseColor("#3B82F6") to Color.parseColor("#1D4ED8"), // Cobalt Blue
        Color.parseColor("#EC4899") to Color.parseColor("#9D174D"), // Magenta
        Color.parseColor("#6366F1") to Color.parseColor("#4338CA")  // Indigo
    )

    private val ranks = arrayOf("A", "K", "Q", "J", "10", "9", "8", "7")
    private val suits = arrayOf("♠", "♥", "♦", "♣", "★")

    private val cards: List<CardSpec> = List(32) { idx ->
        val colors = palettePairs[idx % palettePairs.size]
        CardSpec(
            id = idx,
            primaryColor = colors.first,
            secondaryColor = colors.second,
            rank = ranks[idx % ranks.size],
            suit = suits[idx % suits.size],
            faceUp = idx % 3 != 0,
            phaseOffset = (idx / 32f)
        )
    }

    private var shuffledOrder: IntArray = IntArray(32) { it }
    private val startPoses = Array(32) { Pose() }
    private val targetPoses = Array(32) { Pose() }
    private val renderPoses = Array(32) { Pose() }
    private val sortedIndices = Array(32) { it }

    private var currentPatternIdx = 0
    private var patternElapsedSec = 0f
    private val transitionDurSec = 1.65f
    private val holdDurSec = 3.15f
    private val cycleDurSec = transitionDurSec + holdDurSec
    private var clockSec = 0f
    private var lastFrameNs = 0L

    private var isActive = false
    private var isPaused = false
    private var isDark = true
    private var isFalling = false
    private var fallElapsedSec = 0f
    private val fallDurationSec = 0.92f
    private val fallVelX = FloatArray(32)
    private val fallVelY = FloatArray(32)
    private val fallSpin = FloatArray(32)
    var onTapDismiss: (() -> Unit)? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val hintBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val innerFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val centerSuitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val backPatternPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val cardRect = RectF()
    private val innerRect = RectF()
    private val diamondPath = Path()

    private val frameRunnable = object : Runnable {
        override fun run() {
            if ((!isActive && !isFalling) || (isPaused && !isFalling) || visibility != VISIBLE) return
            val now = System.nanoTime()
            val dt = if (lastFrameNs == 0L) 0.016f else ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastFrameNs = now
            if (isFalling) {
                advanceFall(dt)
                invalidate()
                if (fallElapsedSec >= fallDurationSec) {
                    isFalling = false
                    fallElapsedSec = 0f
                    visibility = GONE
                    alpha = 1f
                    onTapDismiss?.invoke()
                    return
                }
            } else {
                advanceSimulation(dt)
                invalidate()
            }
            postDelayed(this, 18L)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (visibility != VISIBLE || (!isActive && !isFalling)) return false
        if (event.action == MotionEvent.ACTION_DOWN) {
            triggerFallAndDismiss()
            return true
        }
        return true
    }

    fun triggerFallAndDismiss() {
        if (isFalling || visibility != VISIBLE) return
        isFalling = true
        fallElapsedSec = 0f
        isActive = false
        for (i in 0 until 32) {
            fallVelX[i] = Random.nextFloat() * 380f - 190f
            fallVelY[i] = -Random.nextFloat() * 240f - 80f
            fallSpin[i] = (if (Random.nextBoolean()) 1f else -1f) * (160f + Random.nextFloat() * 260f)
        }
        lastFrameNs = System.nanoTime()
        removeCallbacks(frameRunnable)
        post(frameRunnable)
    }

    private fun advanceFall(dt: Float) {
        fallElapsedSec += dt
        val gravity = 2400f
        for (i in 0 until 32) {
            fallVelY[i] += gravity * dt
            renderPoses[i].x += fallVelX[i] * dt
            renderPoses[i].y += fallVelY[i] * dt
            renderPoses[i].angleDeg += fallSpin[i] * dt
        }
        alpha = (1f - (fallElapsedSec / fallDurationSec)).coerceIn(0f, 1f)
    }

    fun setThemeDark(dark: Boolean) {
        if (isDark != dark) {
            isDark = dark
            invalidate()
        }
    }

    fun setActiveState(active: Boolean, paused: Boolean, dark: Boolean) {
        if (isFalling && !active) return
        val stateChanged = (isActive != active) || (isPaused != paused) || (isDark != dark)
        isDark = dark
        isActive = active
        isPaused = paused
        if (!active) {
            removeCallbacks(frameRunnable)
            lastFrameNs = 0L
            animate().alpha(0f).setDuration(220L).withEndAction {
                if (!isActive && !isFalling) visibility = GONE
            }.start()
            return
        }

        isFalling = false
        fallElapsedSec = 0f
        if (visibility != VISIBLE) {
            alpha = 0f
            visibility = VISIBLE
            if (width > 0 && height > 0) {
                recomputeTargets(Pattern.entries[currentPatternIdx], clockSec)
                for (i in 0 until 32) {
                    startPoses[i] = targetPoses[i].copy()
                    renderPoses[i] = targetPoses[i].copy()
                }
            }
            animate().alpha(1f).setDuration(260L).start()
        } else if (alpha < 1f) {
            alpha = 1f
        }

        if (!paused) {
            if (stateChanged || lastFrameNs == 0L) {
                lastFrameNs = System.nanoTime()
                removeCallbacks(frameRunnable)
                post(frameRunnable)
            }
        } else {
            removeCallbacks(frameRunnable)
            lastFrameNs = 0L
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            recomputeTargets(Pattern.entries[currentPatternIdx], clockSec)
            for (i in 0 until 32) {
                startPoses[i] = targetPoses[i].copy()
                renderPoses[i] = targetPoses[i].copy()
            }
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frameRunnable)
        super.onDetachedFromWindow()
    }

    private fun advanceSimulation(dt: Float) {
        if (width <= 0 || height <= 0) return
        clockSec += dt
        patternElapsedSec += dt

        if (patternElapsedSec >= cycleDurSec) {
            patternElapsedSec -= cycleDurSec
            for (i in 0 until 32) {
                startPoses[i] = renderPoses[i].copy()
            }
            currentPatternIdx = (currentPatternIdx + 1) % Pattern.entries.size
            // Rearrange deck order smoothly (riffle + cut permutation)
            shuffledOrder = permuteOrder(shuffledOrder, currentPatternIdx)
        }

        val pattern = Pattern.entries[currentPatternIdx]
        recomputeTargets(pattern, clockSec)

        val baseT = (patternElapsedSec / transitionDurSec).coerceIn(0f, 1f)
        for (i in 0 until 32) {
            val slot = shuffledOrder[i]
            val stagger = (slot / 32f) * 0.28f
            val localT = ((baseT - stagger) / (1f - 0.28f)).coerceIn(0f, 1f)
            val ease = easeInOutCubic(localT)
            val s = startPoses[i]
            val e = targetPoses[i]
            // Slight lift arc mid-flight while shuffling
            val liftArc = sin(localT * PI).toFloat() * (if (i % 2 == 0) -16f else 12f)
            renderPoses[i].x = lerp(s.x, e.x, ease)
            renderPoses[i].y = lerp(s.y, e.y, ease) + liftArc
            renderPoses[i].angleDeg = lerpAngle(s.angleDeg, e.angleDeg, ease)
            renderPoses[i].scale = lerp(s.scale, e.scale, ease) + sin(localT * PI).toFloat() * 0.08f
            renderPoses[i].alpha = lerp(s.alpha, e.alpha, ease)
            renderPoses[i].zOrder = lerp(s.zOrder, e.zOrder, ease)
        }
    }

    private fun permuteOrder(prev: IntArray, step: Int): IntArray {
        val next = IntArray(32)
        when (step % 3) {
            0 -> {
                // True riffle interleave: left half (0..15) + right half (16..31)
                for (i in 0 until 16) {
                    next[i * 2] = prev[i]
                    next[i * 2 + 1] = prev[16 + i]
                }
            }
            1 -> {
                // Cut & reverse middle section
                val cut = 11
                for (i in 0 until 32) {
                    next[i] = prev[(i + cut) % 32]
                }
            }
            else -> {
                // Pairwise cascade swap
                for (i in 0 until 32 step 2) {
                    next[i] = prev[31 - i]
                    next[i + 1] = prev[30 - i]
                }
            }
        }
        return next
    }

    private fun recomputeTargets(pattern: Pattern, tSec: Float) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val minDim = min(w, h)

        for (cardIdx in 0 until 32) {
            val slot = shuffledOrder[cardIdx]
            val norm = slot / 31f // 0..1
            val pose = targetPoses[cardIdx]

            when (pattern) {
                Pattern.FAN_ARC -> {
                    val spreadDeg = 132f
                    val deg = -spreadDeg * 0.5f + norm * spreadDeg + sin(tSec * 1.1f + norm * 4f) * 3f
                    val rad = Math.toRadians((deg - 90.0))
                    val radius = minDim * 0.44f
                    pose.x = cx + cos(rad).toFloat() * radius * 0.92f
                    pose.y = cy + h * 0.16f + sin(rad).toFloat() * radius * 0.85f
                    pose.angleDeg = deg * 0.72f
                    pose.scale = 0.86f + 0.18f * (1f - kotlin.math.abs(norm - 0.5f) * 2f)
                    pose.alpha = 0.85f
                    pose.zOrder = slot.toFloat()
                }
                Pattern.RIFFLE_WEAVE -> {
                    val isLeft = slot % 2 == 0
                    val rank = slot / 2 // 0..15
                    val laneX = if (isLeft) cx - w * 0.23f else cx + w * 0.23f
                    val weaveProgress = ((sin(tSec * 1.6f - rank * 0.22f) + 1f) * 0.5f)
                    pose.x = lerp(laneX, cx + (if (isLeft) -16f else 16f), weaveProgress)
                    pose.y = h * 0.18f + (rank / 15f) * (h * 0.64f)
                    pose.angleDeg = (if (isLeft) -18f else 18f) * (1f - weaveProgress * 0.7f)
                    pose.scale = 0.82f + weaveProgress * 0.18f
                    pose.alpha = 0.86f
                    pose.zOrder = (rank * 2 + if (isLeft) 0 else 1).toFloat()
                }
                Pattern.SPIRAL_VORTEX -> {
                    val goldenAngle = 2.3999632f // ~137.5 deg in radians
                    val angle = slot * goldenAngle + tSec * 0.55f
                    val r = (0.14f + 0.86f * kotlin.math.sqrt(norm)) * minDim * 0.45f
                    pose.x = cx + cos(angle) * r
                    pose.y = cy + sin(angle) * r * (h / w).coerceIn(0.85f, 1.35f)
                    pose.angleDeg = Math.toDegrees(angle.toDouble()).toFloat() + 90f
                    pose.scale = 0.66f + 0.40f * norm
                    pose.alpha = 0.78f + 0.18f * norm
                    pose.zOrder = slot.toFloat()
                }
                Pattern.ORBIT_RINGS -> {
                    val outer = slot >= 12
                    val ringIdx = if (outer) slot - 12 else slot
                    val ringCount = if (outer) 20 else 12
                    val baseAngle = (ringIdx.toFloat() / ringCount) * (2f * PI.toFloat())
                    val spin = tSec * (if (outer) 0.42f else -0.65f)
                    val angle = baseAngle + spin
                    val rx = minDim * (if (outer) 0.40f else 0.21f)
                    val ry = h * (if (outer) 0.34f else 0.18f)
                    pose.x = cx + cos(angle) * rx
                    pose.y = cy + sin(angle) * ry
                    pose.angleDeg = Math.toDegrees(angle.toDouble()).toFloat() + 90f
                    pose.scale = if (outer) 0.80f else 0.94f
                    pose.alpha = 0.84f
                    pose.zOrder = if (outer) slot.toFloat() else (32f + slot)
                }
                Pattern.CASCADE_GRID -> {
                    val cols = 4
                    val rows = 8
                    val col = slot % cols
                    val row = slot / cols
                    val cellW = (w * 0.78f) / cols
                    val cellH = (h * 0.74f) / rows
                    val sway = sin(tSec * 1.4f + row * 0.5f + col * 0.4f) * 12f
                    pose.x = w * 0.11f + col * cellW + cellW * 0.5f + sway
                    pose.y = h * 0.13f + row * cellH + cellH * 0.5f
                    pose.angleDeg = ((col - 1.5f) * 6f) + sin(tSec + slot * 0.3f) * 5f
                    pose.scale = 0.80f
                    pose.alpha = 0.82f
                    pose.zOrder = (row * cols + col).toFloat()
                }
                Pattern.DIAMOND_RIBBON -> {
                    val waveT = norm * 2f * PI.toFloat() + tSec * 1.3f
                    val ribbon = slot % 2
                    val diag = (norm - 0.5f) * minDim * 0.88f
                    val perp = sin(waveT) * minDim * 0.18f + (if (ribbon == 0) -minDim * 0.08f else minDim * 0.08f)
                    pose.x = cx + diag * 0.74f - perp * 0.55f
                    pose.y = cy + diag * 0.78f + perp * 0.55f
                    pose.angleDeg = -32f + cos(waveT) * 22f
                    pose.scale = 0.82f + 0.16f * ((sin(waveT) + 1f) * 0.5f)
                    pose.alpha = 0.86f
                    pose.zOrder = slot.toFloat()
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Rich full-screen scrim so the deck sits clearly OVER every UI element while Joker works
        val bgColor = if (isDark) Color.argb(228, 7, 11, 20) else Color.argb(224, 238, 242, 250)
        bgPaint.color = bgColor
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Painter's algorithm sort by zOrder
        sortedIndices.sortWith { a, b ->
            renderPoses[a].zOrder.compareTo(renderPoses[b].zOrder)
        }

        val cardW = (min(w, h) * 0.16f).coerceIn(74f, 140f)
        val cardH = cardW * 1.42f
        val cornerR = cardW * 0.13f
        val deckOpacityScale = if (isDark) 0.94f else 0.90f

        for (idx in sortedIndices) {
            val spec = cards[idx]
            val pose = renderPoses[idx]
            val drawAlpha = (pose.alpha * deckOpacityScale * 255f).toInt().coerceIn(0, 255)
            if (drawAlpha <= 2) continue

            canvas.save()
            canvas.translate(pose.x, pose.y)
            canvas.rotate(pose.angleDeg)
            canvas.scale(pose.scale, pose.scale)

            cardRect.set(-cardW * 0.5f, -cardH * 0.5f, cardW * 0.5f, cardH * 0.5f)

            // Soft drop shadow
            shadowPaint.color = Color.argb((drawAlpha * 0.42f).toInt(), 0, 0, 0)
            canvas.save()
            canvas.translate(3f, 6f)
            canvas.drawRoundRect(cardRect, cornerR, cornerR, shadowPaint)
            canvas.restore()

            if (spec.faceUp) {
                // Multi-colored face card: deep tinted surface + vivid colored frame & emblem
                val baseFill = if (isDark) {
                    mixColors(Color.parseColor("#111827"), spec.primaryColor, 0.24f)
                } else {
                    mixColors(Color.WHITE, spec.primaryColor, 0.14f)
                }
                cardFillPaint.shader = null
                cardFillPaint.color = withAlpha(baseFill, drawAlpha)
                canvas.drawRoundRect(cardRect, cornerR, cornerR, cardFillPaint)

                cardBorderPaint.strokeWidth = 2.4f
                cardBorderPaint.color = withAlpha(spec.primaryColor, (drawAlpha * 1.15f).toInt().coerceAtMost(255))
                canvas.drawRoundRect(cardRect, cornerR, cornerR, cardBorderPaint)

                innerRect.set(
                    cardRect.left + cardW * 0.08f,
                    cardRect.top + cardW * 0.08f,
                    cardRect.right - cardW * 0.08f,
                    cardRect.bottom - cardW * 0.08f
                )
                innerFramePaint.strokeWidth = 1.2f
                innerFramePaint.color = withAlpha(spec.secondaryColor, (drawAlpha * 0.72f).toInt())
                canvas.drawRoundRect(innerRect, cornerR * 0.7f, cornerR * 0.7f, innerFramePaint)

                // Top-left corner rank + suit
                rankPaint.color = withAlpha(if (isDark) Color.WHITE else spec.secondaryColor, (drawAlpha * 1.2f).toInt().coerceAtMost(255))
                rankPaint.textSize = cardW * 0.20f
                rankPaint.textAlign = Paint.Align.LEFT
                canvas.drawText(spec.rank, innerRect.left + cardW * 0.06f, innerRect.top + cardW * 0.21f, rankPaint)

                // Center colored suit emblem
                centerSuitPaint.color = withAlpha(spec.primaryColor, (drawAlpha * 1.25f).toInt().coerceAtMost(255))
                centerSuitPaint.textSize = cardW * 0.44f
                canvas.drawText(spec.suit, 0f, cardW * 0.16f, centerSuitPaint)
            } else {
                // Multi-colored gradient card back with crisp diamond lattice
                cardFillPaint.shader = LinearGradient(
                    cardRect.left,
                    cardRect.top,
                    cardRect.right,
                    cardRect.bottom,
                    withAlpha(spec.primaryColor, drawAlpha),
                    withAlpha(spec.secondaryColor, drawAlpha),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(cardRect, cornerR, cornerR, cardFillPaint)
                cardFillPaint.shader = null

                cardBorderPaint.strokeWidth = 2f
                cardBorderPaint.color = withAlpha(Color.WHITE, (drawAlpha * 0.7f).toInt())
                canvas.drawRoundRect(cardRect, cornerR, cornerR, cardBorderPaint)

                innerRect.set(
                    cardRect.left + cardW * 0.10f,
                    cardRect.top + cardW * 0.10f,
                    cardRect.right - cardW * 0.10f,
                    cardRect.bottom - cardW * 0.10f
                )
                backPatternPaint.strokeWidth = 1.5f
                backPatternPaint.color = withAlpha(Color.WHITE, (drawAlpha * 0.55f).toInt())
                canvas.drawRoundRect(innerRect, cornerR * 0.65f, cornerR * 0.65f, backPatternPaint)

                diamondPath.reset()
                diamondPath.moveTo(0f, -cardH * 0.22f)
                diamondPath.lineTo(cardW * 0.22f, 0f)
                diamondPath.lineTo(0f, cardH * 0.22f)
                diamondPath.lineTo(-cardW * 0.22f, 0f)
                diamondPath.close()
                canvas.drawPath(diamondPath, backPatternPaint)
            }

            canvas.restore()
        }

        if (!isFalling) {
            val hintText = "Tap anywhere to drop deck & return"
            val density = resources.displayMetrics.density
            hintPaint.textSize = 13f * density
            hintPaint.color = if (isDark) Color.parseColor("#E2E8F0") else Color.parseColor("#0F172A")
            val textW = hintPaint.measureText(hintText)
            val padX = 18f * density
            val pillH = 38f * density
            val cy = h - 42f * density
            val pillRect = RectF(w * 0.5f - textW * 0.5f - padX, cy - pillH * 0.5f, w * 0.5f + textW * 0.5f + padX, cy + pillH * 0.5f)
            hintBgPaint.color = if (isDark) Color.argb(185, 19, 26, 45) else Color.argb(205, 255, 255, 255)
            canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, hintBgPaint)
            canvas.drawText(hintText, w * 0.5f, cy + 4.5f * density, hintPaint)
        }
    }

    private fun easeInOutCubic(x: Float): Float =
        if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun lerpAngle(a: Float, b: Float, t: Float): Float {
        var diff = (b - a) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return a + diff * t
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun mixColors(c1: Int, c2: Int, ratio: Float): Int {
        val r = (Color.red(c1) * (1f - ratio) + Color.red(c2) * ratio).toInt()
        val g = (Color.green(c1) * (1f - ratio) + Color.green(c2) * ratio).toInt()
        val b = (Color.blue(c1) * (1f - ratio) + Color.blue(c2) * ratio).toInt()
        return Color.rgb(r, g, b)
    }
}
