package com.joker.bthid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Full-screen hardware-friendly Canvas screensaver rendering a lively 32-card
 * deck with ornate patterned & rune-etched card backs, beaded filigree borders,
 * custom vector suits, illustrated royal court faces (J, Q, K), a gilded Ace of
 * Spades that shuffles naturally through every layer, and two Joker cards
 * featuring the actual Joker app logo.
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

    private enum class Suit(val isRed: Boolean, val label: String) {
        SPADE(false, "SPADE"),
        HEART(true, "HEART"),
        DIAMOND(true, "DIAMOND"),
        CLUB(false, "CLUB")
    }

    private data class CardSpec(
        val id: Int,
        val primaryColor: Int,
        val secondaryColor: Int,
        val accentGold: Int,
        val rank: String,
        val suit: Suit,
        val backStyle: Int, // 0..3 ornate back pattern
        val baseFaceUp: Boolean,
        val phaseOffset: Float,
        val flipPeriodSec: Float,
        val flipPhaseOffset: Float,
        val isHeroAce: Boolean,
        val isJoker: Boolean,
        val jokerDarkStyle: Boolean
    )

    private data class Pose(
        var x: Float = 0f,
        var y: Float = 0f,
        var angleDeg: Float = 0f,
        var scale: Float = 1f,
        var alpha: Float = 1f,
        var zOrder: Float = 0f
    )

    private data class Sparkle(
        val nx: Float,
        val ny: Float,
        val radiusFactor: Float,
        val speed: Float,
        val phase: Float,
        val color: Int
    )

    private val palettePairs = listOf(
        Color.parseColor("#7C3AED") to Color.parseColor("#3B0764"), // Royal Violet
        Color.parseColor("#0891B2") to Color.parseColor("#083344"), // Mystic Teal
        Color.parseColor("#BE123C") to Color.parseColor("#4C0519"), // Velvet Crimson
        Color.parseColor("#047857") to Color.parseColor("#022C22"), // Deep Emerald
        Color.parseColor("#B45309") to Color.parseColor("#451A03"), // Burnished Amber
        Color.parseColor("#1D4ED8") to Color.parseColor("#172554"), // Midnight Sapphire
        Color.parseColor("#A21CAF") to Color.parseColor("#4A044E"), // Arcane Plum
        Color.parseColor("#4338CA") to Color.parseColor("#1E1B4B")  // Astral Indigo
    )

    private val goldColor = Color.parseColor("#FBBF24")
    private val brightGold = Color.parseColor("#FDE68A")
    private val crimsonColor = Color.parseColor("#E11D48")
    private val deepCrimson = Color.parseColor("#9F1239")
    private val cyanGlow = Color.parseColor("#22D3EE")
    private val violetGlow = Color.parseColor("#A855F7")
    private val magentaGlow = Color.parseColor("#EC4899")
    private val emeraldGem = Color.parseColor("#10B981")

    // 32-card show deck: 1 gilded Ace of Spades + 2 App-Logo Jokers + K/Q/J court + Aces + ornate pips
    // None of them are pinned on top — every card shuffles naturally across layers.
    private val cards: List<CardSpec> = List(32) { idx ->
        val colors = palettePairs[idx % palettePairs.size]
        val isHeroAce = idx == 0
        val isJoker = idx == 1 || idx == 2
        val jokerDark = idx == 1
        val rank = when {
            isHeroAce -> "A"
            isJoker -> "JOKER"
            idx in 3..6 -> "K"
            idx in 7..10 -> "Q"
            idx in 11..14 -> "J"
            idx in 15..17 -> "A"
            idx % 4 == 0 -> "10"
            idx % 4 == 1 -> "9"
            idx % 4 == 2 -> "8"
            else -> "7"
        }
        val suit = when {
            isHeroAce -> Suit.SPADE
            idx == 15 -> Suit.HEART
            idx == 16 -> Suit.DIAMOND
            idx == 17 -> Suit.CLUB
            else -> Suit.entries[(idx + (idx / 4)) % Suit.entries.size]
        }
        CardSpec(
            id = idx,
            primaryColor = when {
                isHeroAce -> Color.parseColor("#1E1B4B")
                isJoker && jokerDark -> Color.parseColor("#581C87")
                isJoker -> Color.parseColor("#0E7490")
                else -> colors.first
            },
            secondaryColor = when {
                isHeroAce -> Color.parseColor("#090D16")
                isJoker && jokerDark -> Color.parseColor("#0F172A")
                isJoker -> Color.parseColor("#4C0519")
                else -> colors.second
            },
            accentGold = if (isHeroAce || isJoker) brightGold else goldColor,
            rank = rank,
            suit = suit,
            backStyle = idx % 4,
            baseFaceUp = isHeroAce || isJoker || idx in 3..17 || idx % 3 != 0,
            phaseOffset = idx / 32f,
            flipPeriodSec = if (isHeroAce || isJoker) 9.2f + idx * 0.6f else 6.6f + (idx % 5) * 1.4f,
            flipPhaseOffset = (idx * 0.87f) % 10f,
            isHeroAce = isHeroAce,
            isJoker = isJoker,
            jokerDarkStyle = jokerDark
        )
    }

    private val sparkles: List<Sparkle> = List(30) { i ->
        val col = when (i % 4) {
            0 -> brightGold
            1 -> cyanGlow
            2 -> Color.parseColor("#C4B5FD")
            else -> Color.parseColor("#F9A8D4")
        }
        Sparkle(
            nx = ((i * 37) % 100) / 100f,
            ny = ((i * 53 + 17) % 100) / 100f,
            radiusFactor = 0.0038f + (i % 4) * 0.0022f,
            speed = 0.6f + (i % 5) * 0.25f,
            phase = i * 0.71f,
            color = col
        )
    }

    private var shuffledOrder: IntArray = IntArray(32) { it }
    private val startPoses = Array(32) { Pose() }
    private val targetPoses = Array(32) { Pose() }
    private val renderPoses = Array(32) { Pose() }
    private val sortedIndices = Array(32) { it }

    private var currentPatternIdx = 0
    private var patternElapsedSec = 0f
    private val transitionDurSec = 1.55f
    private val holdDurSec = 2.95f
    private val cycleDurSec = transitionDurSec + holdDurSec
    private var clockSec = 0f
    private var lastFrameNs = 0L

    private var isActive = false
    private var isPaused = false
    private var isDark = true
    private var isFalling = false
    private var fallElapsedSec = 0f
    private val fallDurationSec = 0.85f
    private val fallVelX = FloatArray(32)
    private val fallVelY = FloatArray(32)
    private val fallSpin = FloatArray(32)

    private var jokerLogoBitmap: Bitmap? = null
    private var logoLoadAttempted = false

    /** Fired immediately on tap BEFORE the fall animation finishes so timers cannot resurrect the deck. */
    var onDismissStarted: (() -> Unit)? = null
    /** Fired after the fall animation completes and the overlay hides. */
    var onTapDismiss: (() -> Unit)? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    private val hintBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hintBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val thinStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val indexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val cardRect = RectF()
    private val innerRect = RectF()
    private val innerRect2 = RectF()
    private val logoDestRect = RectF()
    private val workPath = Path()
    private val pipPath = Path()
    private val shimmerPath = Path()
    private val clipPath = Path()
    private val pillRect = RectF()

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
            postDelayed(this, 16L)
        }
    }

    private fun ensureLogoLoaded() {
        if (logoLoadAttempted) return
        logoLoadAttempted = true
        jokerLogoBitmap = try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeResource(resources, R.drawable.ic_launcher_foreground, opts)
        } catch (_: Throwable) {
            null
        }
    }

    fun isShowingOrFalling(): Boolean = visibility == VISIBLE && (isActive || isFalling)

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
        onDismissStarted?.invoke()
        animate().cancel()
        alpha = 1f
        for (i in 0 until 32) {
            fallVelX[i] = Random.nextFloat() * 520f - 260f
            fallVelY[i] = -Random.nextFloat() * 340f - 110f
            fallSpin[i] = (if (Random.nextBoolean()) 1f else -1f) * (200f + Random.nextFloat() * 340f)
        }
        lastFrameNs = System.nanoTime()
        removeCallbacks(frameRunnable)
        post(frameRunnable)
    }

    private fun advanceFall(dt: Float) {
        fallElapsedSec += dt
        val gravity = 2750f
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
        if (isFalling) {
            isDark = dark
            return
        }
        val stateChanged = (isActive != active) || (isPaused != paused) || (isDark != dark)
        isDark = dark
        isActive = active
        isPaused = paused
        if (!active) {
            removeCallbacks(frameRunnable)
            lastFrameNs = 0L
            if (visibility == VISIBLE) {
                animate().cancel()
                animate().alpha(0f).setDuration(220L).withEndAction {
                    if (!isActive && !isFalling) visibility = GONE
                }.start()
            }
            return
        }

        ensureLogoLoaded()

        if (visibility != VISIBLE) {
            animate().cancel()
            alpha = 0f
            visibility = VISIBLE
            if (width > 0 && height > 0) {
                recomputeTargets(Pattern.entries[currentPatternIdx], clockSec)
                for (i in 0 until 32) {
                    startPoses[i] = targetPoses[i].copy()
                    renderPoses[i] = targetPoses[i].copy()
                }
            }
            animate().alpha(1f).setDuration(300L).start()
        } else if (alpha < 1f) {
            animate().cancel()
            animate().alpha(1f).setDuration(180L).start()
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
            ensureLogoLoaded()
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
            shuffledOrder = permuteOrder(shuffledOrder, currentPatternIdx)
        }

        val pattern = Pattern.entries[currentPatternIdx]
        recomputeTargets(pattern, clockSec)

        val baseT = (patternElapsedSec / transitionDurSec).coerceIn(0f, 1f)
        for (i in 0 until 32) {
            val slot = shuffledOrder[i]
            val stagger = (slot / 32f) * 0.26f
            val localT = ((baseT - stagger) / (1f - 0.26f)).coerceIn(0f, 1f)
            val ease = easeInOutCubic(localT)
            val s = startPoses[i]
            val e = targetPoses[i]
            val bob = sin(clockSec * 1.9f + i * 0.65f) * 6f
            val liftArc = sin(localT * PI).toFloat() * (if (i % 2 == 0) -22f else 18f)
            renderPoses[i].x = lerp(s.x, e.x, ease)
            renderPoses[i].y = lerp(s.y, e.y, ease) + liftArc + bob
            renderPoses[i].angleDeg = lerpAngle(s.angleDeg, e.angleDeg, ease)
            renderPoses[i].scale = lerp(s.scale, e.scale, ease) + sin(localT * PI).toFloat() * 0.11f
            renderPoses[i].alpha = lerp(s.alpha, e.alpha, ease)
            renderPoses[i].zOrder = lerp(s.zOrder, e.zOrder, ease)
        }
    }

    private fun permuteOrder(prev: IntArray, step: Int): IntArray {
        val next = IntArray(32)
        when (step % 3) {
            0 -> {
                for (i in 0 until 16) {
                    next[i * 2] = prev[i]
                    next[i * 2 + 1] = prev[16 + i]
                }
            }
            1 -> {
                val cut = 11
                for (i in 0 until 32) {
                    next[i] = prev[(i + cut) % 32]
                }
            }
            else -> {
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

        // Every single card — including Ace of Spades and both Jokers — shuffles naturally
        // through every formation and z-order layer (no card permanently pinned on top).
        for (cardIdx in 0 until 32) {
            val spec = cards[cardIdx]
            val slot = shuffledOrder[cardIdx]
            val norm = slot / 31f
            val pose = targetPoses[cardIdx]
            val subtleEmphasis = if (spec.isHeroAce || spec.isJoker) 1.07f else 1f

            when (pattern) {
                Pattern.FAN_ARC -> {
                    val spreadDeg = 144f
                    val deg = -spreadDeg * 0.5f + norm * spreadDeg + sin(tSec * 1.25f + norm * 4.5f) * 3.5f
                    val rad = Math.toRadians((deg - 90.0))
                    val radius = minDim * 0.45f
                    pose.x = cx + cos(rad).toFloat() * radius * 0.94f
                    pose.y = cy + h * 0.15f + sin(rad).toFloat() * radius * 0.88f
                    pose.angleDeg = deg * 0.74f
                    pose.scale = (0.84f + 0.18f * (1f - abs(norm - 0.5f) * 2f)) * subtleEmphasis
                    pose.alpha = 0.95f
                    pose.zOrder = slot.toFloat()
                }
                Pattern.RIFFLE_WEAVE -> {
                    val isLeft = slot % 2 == 0
                    val rank = slot / 2
                    val laneX = if (isLeft) cx - w * 0.25f else cx + w * 0.25f
                    val weaveProgress = ((sin(tSec * 1.75f - rank * 0.24f) + 1f) * 0.5f)
                    pose.x = lerp(laneX, cx + (if (isLeft) -22f else 22f), weaveProgress)
                    pose.y = h * 0.14f + (rank / 15f) * (h * 0.68f)
                    pose.angleDeg = (if (isLeft) -20f else 20f) * (1f - weaveProgress * 0.65f)
                    pose.scale = (0.81f + weaveProgress * 0.18f) * subtleEmphasis
                    pose.alpha = 0.95f
                    pose.zOrder = (rank * 2 + if (isLeft) 0 else 1).toFloat()
                }
                Pattern.SPIRAL_VORTEX -> {
                    val goldenAngle = 2.3999632f
                    val angle = slot * goldenAngle + tSec * 0.62f
                    val r = (0.14f + 0.86f * sqrt(norm)) * minDim * 0.46f
                    pose.x = cx + cos(angle) * r
                    pose.y = cy + sin(angle) * r * (h / w).coerceIn(0.86f, 1.32f)
                    pose.angleDeg = Math.toDegrees(angle.toDouble()).toFloat() + 90f
                    pose.scale = (0.69f + 0.36f * norm) * subtleEmphasis
                    pose.alpha = 0.88f + 0.12f * norm
                    pose.zOrder = slot.toFloat()
                }
                Pattern.ORBIT_RINGS -> {
                    val outer = slot >= 12
                    val ringIdx = if (outer) slot - 12 else slot
                    val ringCount = if (outer) 20 else 12
                    val baseAngle = (ringIdx.toFloat() / ringCount) * (2f * PI.toFloat())
                    val spin = tSec * (if (outer) 0.48f else -0.74f)
                    val angle = baseAngle + spin
                    val rx = minDim * (if (outer) 0.41f else 0.22f)
                    val ry = h * (if (outer) 0.35f else 0.20f)
                    pose.x = cx + cos(angle) * rx
                    pose.y = cy + sin(angle) * ry
                    pose.angleDeg = Math.toDegrees(angle.toDouble()).toFloat() + 90f
                    pose.scale = (if (outer) 0.79f else 0.92f) * subtleEmphasis
                    pose.alpha = 0.93f
                    pose.zOrder = if (outer) slot.toFloat() else (32f + slot)
                }
                Pattern.CASCADE_GRID -> {
                    val cols = 4
                    val rows = 8
                    val col = slot % cols
                    val row = slot / cols
                    val cellW = (w * 0.82f) / cols
                    val cellH = (h * 0.76f) / rows
                    val sway = sin(tSec * 1.55f + row * 0.55f + col * 0.45f) * 14f
                    pose.x = w * 0.09f + col * cellW + cellW * 0.5f + sway
                    pose.y = h * 0.11f + row * cellH + cellH * 0.5f
                    pose.angleDeg = ((col - 1.5f) * 6.5f) + sin(tSec * 1.1f + slot * 0.35f) * 5.5f
                    pose.scale = 0.77f * subtleEmphasis
                    pose.alpha = 0.91f
                    pose.zOrder = (row * cols + col).toFloat()
                }
                Pattern.DIAMOND_RIBBON -> {
                    val waveT = norm * 2f * PI.toFloat() + tSec * 1.45f
                    val ribbon = slot % 2
                    val diag = (norm - 0.5f) * minDim * 0.90f
                    val perp = sin(waveT) * minDim * 0.20f + (if (ribbon == 0) -minDim * 0.10f else minDim * 0.10f)
                    pose.x = cx + diag * 0.74f - perp * 0.55f
                    pose.y = cy + diag * 0.78f + perp * 0.55f
                    pose.angleDeg = -32f + cos(waveT) * 24f
                    pose.scale = (0.83f + 0.15f * ((sin(waveT) + 1f) * 0.5f)) * subtleEmphasis
                    pose.alpha = 0.95f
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

        // Deep dramatic full-screen radial vignette backdrop
        bgPaint.shader = RadialGradient(
            w * 0.5f,
            h * 0.45f,
            maxOf(w, h) * 0.74f,
            if (isDark) Color.argb(238, 24, 18, 52) else Color.argb(236, 248, 244, 232),
            if (isDark) Color.argb(246, 5, 7, 14) else Color.argb(242, 221, 228, 242),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        val minDim = min(w, h)
        for (sp in sparkles) {
            val pulse = (sin(clockSec * sp.speed + sp.phase) + 1f) * 0.5f
            val sx = sp.nx * w + sin(clockSec * 0.4f + sp.phase) * 18f
            val sy = sp.ny * h + cos(clockSec * 0.35f + sp.phase) * 18f
            val sr = minDim * sp.radiusFactor * (0.65f + pulse * 0.75f)
            sparklePaint.color = withAlpha(sp.color, ((0.18f + pulse * 0.54f) * 255).toInt())
            canvas.drawCircle(sx, sy, sr, sparklePaint)
        }

        sortedIndices.sortWith { a, b ->
            renderPoses[a].zOrder.compareTo(renderPoses[b].zOrder)
        }

        val cardW = (minDim * 0.195f).coerceIn(90f, 166f)
        val cardH = cardW * 1.42f
        val cornerR = cardW * 0.115f

        for (idx in sortedIndices) {
            val spec = cards[idx]
            val pose = renderPoses[idx]
            val drawAlpha = (pose.alpha * 255f).toInt().coerceIn(0, 255)
            if (drawAlpha <= 2) continue

            val flipCycle = (clockSec + spec.flipPhaseOffset) % spec.flipPeriodSec
            val flipScaleX: Float
            val showFace: Boolean
            if (spec.isHeroAce || spec.isJoker) {
                if (flipCycle < 0.78f) {
                    val p = flipCycle / 0.78f
                    val cosA = cos(p * 2.0 * PI).toFloat()
                    flipScaleX = abs(cosA).coerceAtLeast(0.06f)
                    showFace = cosA >= 0f
                } else {
                    flipScaleX = 1f
                    showFace = true
                }
            } else {
                val halfFlip = 0.62f
                if (flipCycle < halfFlip) {
                    val p = flipCycle / halfFlip
                    val cosA = cos(p * PI).toFloat()
                    flipScaleX = abs(cosA).coerceAtLeast(0.06f)
                    showFace = if (cosA >= 0f) spec.baseFaceUp else !spec.baseFaceUp
                } else {
                    flipScaleX = 1f
                    showFace = spec.baseFaceUp
                }
            }

            canvas.save()
            canvas.translate(pose.x, pose.y)
            canvas.rotate(pose.angleDeg)
            canvas.scale(pose.scale, pose.scale)

            // Subtle halo for Ace of Spades and both Jokers whenever they surface in the shuffle
            if ((spec.isHeroAce || spec.isJoker) && !isFalling) {
                val glowPulse = (sin(clockSec * 2.3f + spec.id) + 1f) * 0.5f
                val auraR = cardH * (0.64f + glowPulse * 0.08f)
                val innerGlow = if (spec.isJoker) {
                    if (spec.jokerDarkStyle) magentaGlow else cyanGlow
                } else {
                    brightGold
                }
                val outerGlow = if (spec.isJoker) violetGlow else cyanGlow
                auraPaint.shader = RadialGradient(
                    0f, 0f, auraR,
                    intArrayOf(
                        withAlpha(innerGlow, (82 + glowPulse * 50).toInt()),
                        withAlpha(outerGlow, (44 + glowPulse * 28).toInt()),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.54f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, 0f, auraR, auraPaint)
                auraPaint.shader = null
            }

            canvas.scale(flipScaleX, 1f)
            cardRect.set(-cardW * 0.5f, -cardH * 0.5f, cardW * 0.5f, cardH * 0.5f)

            shadowPaint.color = Color.argb((drawAlpha * 0.46f).toInt(), 0, 0, 0)
            canvas.save()
            canvas.translate(cardW * 0.036f, cardW * 0.066f)
            canvas.drawRoundRect(cardRect, cornerR, cornerR, shadowPaint)
            canvas.restore()

            if (showFace) {
                drawCardFront(canvas, spec, cardW, cardH, cornerR, drawAlpha)
            } else {
                drawCardBack(canvas, spec, cardW, cardH, cornerR, drawAlpha)
            }

            val sweepPos = ((clockSec * 0.45f + spec.phaseOffset * 3.1f) % 2.4f) - 0.7f
            if (sweepPos in -0.5f..1.4f) {
                canvas.save()
                shimmerPath.reset()
                shimmerPath.addRoundRect(cardRect, cornerR, cornerR, Path.Direction.CW)
                canvas.clipPath(shimmerPath)
                val sx = cardRect.left + cardW * sweepPos
                shimmerPaint.shader = LinearGradient(
                    sx - cardW * 0.25f, cardRect.top, sx + cardW * 0.25f, cardRect.bottom,
                    intArrayOf(Color.TRANSPARENT, Color.argb((drawAlpha * 0.17f).toInt(), 255, 255, 255), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(cardRect, shimmerPaint)
                shimmerPaint.shader = null
                canvas.restore()
            }

            canvas.restore()
        }

        if (!isFalling) {
            val hintText = "Tap anywhere to drop deck & return"
            val density = resources.displayMetrics.density
            hintPaint.textSize = 13f * density
            hintPaint.color = if (isDark) Color.parseColor("#FDE68A") else Color.parseColor("#1E1B4B")
            val textW = hintPaint.measureText(hintText)
            val padX = 20f * density
            val pillH = 40f * density
            val cy = h - 42f * density
            pillRect.set(w * 0.5f - textW * 0.5f - padX, cy - pillH * 0.5f, w * 0.5f + textW * 0.5f + padX, cy + pillH * 0.5f)
            hintBgPaint.color = if (isDark) Color.argb(205, 17, 20, 40) else Color.argb(225, 255, 251, 235)
            canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, hintBgPaint)
            hintBorderPaint.strokeWidth = 1.4f * density
            hintBorderPaint.color = withAlpha(goldColor, if (isDark) 170 else 190)
            canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, hintBorderPaint)
            canvas.drawText(hintText, w * 0.5f, cy + 4.5f * density, hintPaint)
        }
    }

    // ============================== ORNATE CARD BACKS & RUNES ==============================
    private fun drawCardBack(
        canvas: Canvas,
        spec: CardSpec,
        cardW: Float,
        cardH: Float,
        cornerR: Float,
        drawAlpha: Int
    ) {
        cardFillPaint.shader = LinearGradient(
            cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
            withAlpha(spec.primaryColor, drawAlpha),
            withAlpha(spec.secondaryColor, drawAlpha),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(cardRect, cornerR, cornerR, cardFillPaint)
        cardFillPaint.shader = null

        // Outer border
        cardBorderPaint.strokeWidth = cardW * 0.028f
        cardBorderPaint.color = withAlpha(if (spec.isHeroAce || spec.isJoker) brightGold else Color.parseColor("#F8FAFC"), (drawAlpha * 0.94f).toInt())
        canvas.drawRoundRect(cardRect, cornerR, cornerR, cardBorderPaint)

        // Inner gilded double frame + beaded border dots
        innerRect.set(cardRect.left + cardW * 0.075f, cardRect.top + cardW * 0.075f, cardRect.right - cardW * 0.075f, cardRect.bottom - cardW * 0.075f)
        innerRect2.set(cardRect.left + cardW * 0.132f, cardRect.top + cardW * 0.132f, cardRect.right - cardW * 0.132f, cardRect.bottom - cardW * 0.132f)
        thinStrokePaint.strokeWidth = cardW * 0.015f
        thinStrokePaint.color = withAlpha(spec.accentGold, (drawAlpha * 0.88f).toInt())
        canvas.drawRoundRect(innerRect, cornerR * 0.65f, cornerR * 0.65f, thinStrokePaint)
        thinStrokePaint.strokeWidth = cardW * 0.009f
        thinStrokePaint.color = withAlpha(brightGold, (drawAlpha * 0.6f).toInt())
        canvas.drawRoundRect(innerRect2, cornerR * 0.45f, cornerR * 0.45f, thinStrokePaint)
        drawFrameBeading(canvas, innerRect, innerRect2, cardW * 0.012f, withAlpha(brightGold, (drawAlpha * 0.72f).toInt()))

        // Diamond cross-hatch lattice clipped inside innerRect2
        canvas.save()
        workPath.reset()
        workPath.addRoundRect(innerRect2, cornerR * 0.45f, cornerR * 0.45f, Path.Direction.CW)
        canvas.clipPath(workPath)
        thinStrokePaint.strokeWidth = cardW * 0.007f
        thinStrokePaint.color = withAlpha(Color.WHITE, (drawAlpha * 0.17f).toInt())
        val step = cardW * 0.14f
        var x = -cardH
        while (x < cardH) {
            canvas.drawLine(x, innerRect2.top, x + cardH * 0.72f, innerRect2.bottom, thinStrokePaint)
            canvas.drawLine(x + cardH * 0.72f, innerRect2.top, x, innerRect2.bottom, thinStrokePaint)
            x += step
        }
        canvas.restore()

        // Soft glowing core behind the emblem
        auraPaint.shader = RadialGradient(
            0f, 0f, cardW * 0.34f,
            withAlpha(if (spec.isJoker) cyanGlow else spec.accentGold, (drawAlpha * 0.25f).toInt()),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, cardW * 0.34f, auraPaint)
        auraPaint.shader = null

        val ringR = cardW * 0.24f
        val runeColor = withAlpha(brightGold, (drawAlpha * 0.92f).toInt())
        when (spec.backStyle) {
            0 -> {
                drawStarburst(canvas, 0f, 0f, ringR * 1.18f, ringR * 0.46f, 8, withAlpha(spec.accentGold, (drawAlpha * 0.86f).toInt()))
                thinStrokePaint.strokeWidth = cardW * 0.015f
                thinStrokePaint.color = runeColor
                canvas.drawCircle(0f, 0f, ringR, thinStrokePaint)
                canvas.drawCircle(0f, 0f, ringR * 0.62f, thinStrokePaint)
                drawRuneRing(canvas, ringR * 0.81f, 8, cardW * 0.068f, spec.id, runeColor)
                fillPaint.color = withAlpha(cyanGlow, (drawAlpha * 0.8f).toInt())
                canvas.drawCircle(0f, 0f, cardW * 0.042f, fillPaint)
            }
            1 -> {
                thinStrokePaint.strokeWidth = cardW * 0.016f
                thinStrokePaint.color = runeColor
                drawDiamond(canvas, 0f, 0f, cardW * 0.31f, cardH * 0.33f, thinStrokePaint)
                drawDiamond(canvas, 0f, 0f, cardW * 0.21f, cardH * 0.23f, thinStrokePaint)
                fillPaint.color = withAlpha(spec.accentGold, (drawAlpha * 0.78f).toInt())
                drawDiamond(canvas, 0f, 0f, cardW * 0.095f, cardH * 0.105f, fillPaint)
                drawRuneGlyph(canvas, -cardW * 0.22f, -cardH * 0.27f, cardW * 0.09f, spec.id, runeColor)
                drawRuneGlyph(canvas, cardW * 0.22f, -cardH * 0.27f, cardW * 0.09f, spec.id + 3, runeColor)
                drawRuneGlyph(canvas, -cardW * 0.22f, cardH * 0.27f, cardW * 0.09f, spec.id + 5, runeColor)
                drawRuneGlyph(canvas, cardW * 0.22f, cardH * 0.27f, cardW * 0.09f, spec.id + 7, runeColor)
            }
            2 -> {
                thinStrokePaint.strokeWidth = cardW * 0.011f
                thinStrokePaint.color = withAlpha(brightGold, (drawAlpha * 0.6f).toInt())
                for (r in 0 until 16) {
                    val a = r * (PI / 8.0)
                    val len = if (r % 2 == 0) cardW * 0.34f else cardW * 0.25f
                    canvas.drawLine(
                        cos(a).toFloat() * ringR * 0.48f, sin(a).toFloat() * ringR * 0.48f,
                        cos(a).toFloat() * len, sin(a).toFloat() * len,
                        thinStrokePaint
                    )
                }
                fillPaint.color = withAlpha(spec.secondaryColor, (drawAlpha * 0.9f).toInt())
                canvas.drawCircle(0f, 0f, ringR * 0.68f, fillPaint)
                thinStrokePaint.strokeWidth = cardW * 0.018f
                thinStrokePaint.color = runeColor
                canvas.drawCircle(0f, 0f, ringR * 0.68f, thinStrokePaint)
                drawRuneGlyph(canvas, 0f, 0f, cardW * 0.145f, spec.id + 1, runeColor)
            }
            else -> {
                thinStrokePaint.strokeWidth = cardW * 0.015f
                thinStrokePaint.color = runeColor
                drawHexagram(canvas, 0f, 0f, cardW * 0.275f, thinStrokePaint)
                canvas.drawCircle(0f, 0f, cardW * 0.295f, thinStrokePaint)
                drawRuneGlyph(canvas, 0f, -cardH * 0.305f, cardW * 0.095f, spec.id + 2, runeColor)
                drawRuneGlyph(canvas, 0f, cardH * 0.305f, cardW * 0.095f, spec.id + 4, runeColor)
                fillPaint.color = withAlpha(brightGold, (drawAlpha * 0.92f).toInt())
                canvas.drawCircle(0f, 0f, cardW * 0.048f, fillPaint)
            }
        }

        // Miniature corner trefoil rosettes
        drawCornerFlourishes(canvas, innerRect2, cardW * 0.055f, withAlpha(brightGold, (drawAlpha * 0.85f).toInt()))
    }

    // ============================== DESIGNED CARD FRONTS ==============================
    private fun drawCardFront(
        canvas: Canvas,
        spec: CardSpec,
        cardW: Float,
        cardH: Float,
        cornerR: Float,
        drawAlpha: Int
    ) {
        if (spec.isJoker) {
            drawJokerCard(canvas, spec, cardW, cardH, cornerR, drawAlpha)
            return
        }

        val topBg = when {
            spec.isHeroAce -> Color.parseColor("#18162E")
            isDark -> Color.parseColor("#FAF6EE")
            else -> Color.parseColor("#FFFFFF")
        }
        val botBg = when {
            spec.isHeroAce -> Color.parseColor("#0A0D18")
            isDark -> Color.parseColor("#EBE0C8")
            else -> Color.parseColor("#F1F5F9")
        }
        cardFillPaint.shader = LinearGradient(
            0f, cardRect.top, 0f, cardRect.bottom,
            withAlpha(topBg, drawAlpha),
            withAlpha(botBg, drawAlpha),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(cardRect, cornerR, cornerR, cardFillPaint)
        cardFillPaint.shader = null

        // Subtle antique parchment grain hairlines on non-dark fronts
        if (!spec.isHeroAce) {
            thinStrokePaint.strokeWidth = cardW * 0.005f
            thinStrokePaint.color = withAlpha(goldColor, (drawAlpha * 0.14f).toInt())
            var gy = -cardH * 0.36f
            while (gy <= cardH * 0.36f) {
                canvas.drawLine(-cardW * 0.42f, gy, cardW * 0.42f, gy, thinStrokePaint)
                gy += cardH * 0.12f
            }
        }

        // Outer metallic/color frame
        cardBorderPaint.strokeWidth = if (spec.isHeroAce) cardW * 0.032f else cardW * 0.022f
        cardBorderPaint.color = withAlpha(
            if (spec.isHeroAce) brightGold else if (spec.suit.isRed) deepCrimson else spec.primaryColor,
            drawAlpha
        )
        canvas.drawRoundRect(cardRect, cornerR, cornerR, cardBorderPaint)

        // Inner gilded hairline frame + corner filigree flourishes + midpoint beads
        innerRect.set(cardRect.left + cardW * 0.072f, cardRect.top + cardW * 0.068f, cardRect.right - cardW * 0.072f, cardRect.bottom - cardW * 0.068f)
        thinStrokePaint.strokeWidth = if (spec.isHeroAce) cardW * 0.015f else cardW * 0.01f
        val frameTone = if (spec.isHeroAce) goldColor else spec.primaryColor
        thinStrokePaint.color = withAlpha(frameTone, (drawAlpha * if (spec.isHeroAce) 0.92f else 0.38f).toInt())
        canvas.drawRoundRect(innerRect, cornerR * 0.65f, cornerR * 0.65f, thinStrokePaint)
        drawCornerFlourishes(canvas, innerRect, cardW * 0.045f, withAlpha(if (spec.isHeroAce) brightGold else goldColor, (drawAlpha * if (spec.isHeroAce) 0.9f else 0.55f).toInt()))

        // Midpoint frame diamonds
        fillPaint.color = withAlpha(goldColor, (drawAlpha * if (spec.isHeroAce) 0.9f else 0.45f).toInt())
        drawDiamond(canvas, 0f, innerRect.top, cardW * 0.026f, cardW * 0.018f, fillPaint)
        drawDiamond(canvas, 0f, innerRect.bottom, cardW * 0.026f, cardW * 0.018f, fillPaint)

        val suitColor = when {
            spec.isHeroAce -> brightGold
            spec.suit.isRed -> crimsonColor
            else -> Color.parseColor("#0F172A")
        }
        val indexInk = withAlpha(suitColor, drawAlpha)

        // Top-left & rotated bottom-right indices
        drawCornerIndex(canvas, spec.rank, spec.suit, -cardW * 0.35f, -cardH * 0.33f, cardW, indexInk)
        canvas.save()
        canvas.rotate(180f)
        drawCornerIndex(canvas, spec.rank, spec.suit, -cardW * 0.35f, -cardH * 0.33f, cardW, indexInk)
        canvas.restore()

        when {
            spec.isHeroAce -> drawHeroAceOfSpades(canvas, cardW, cardH, drawAlpha)
            spec.rank == "K" -> drawCourtCard(canvas, "K", spec, cardW, cardH, drawAlpha, indexInk)
            spec.rank == "Q" -> drawCourtCard(canvas, "Q", spec, cardW, cardH, drawAlpha, indexInk)
            spec.rank == "J" -> drawCourtCard(canvas, "J", spec, cardW, cardH, drawAlpha, indexInk)
            spec.rank == "A" -> drawRegularAce(canvas, spec, cardW, cardH, drawAlpha, indexInk)
            else -> drawPipCard(canvas, spec, cardW, cardH, drawAlpha, indexInk)
        }
    }

    // ============================== CUSTOM APP-LOGO JOKER CARD ==============================
    private fun drawJokerCard(
        canvas: Canvas,
        spec: CardSpec,
        cardW: Float,
        cardH: Float,
        cornerR: Float,
        drawAlpha: Int
    ) {
        val darkStyle = spec.jokerDarkStyle
        cardFillPaint.shader = LinearGradient(
            cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
            withAlpha(if (darkStyle) Color.parseColor("#180E32") else Color.parseColor("#FFFDF7"), drawAlpha),
            withAlpha(if (darkStyle) Color.parseColor("#071525") else Color.parseColor("#EDE9FE"), drawAlpha),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(cardRect, cornerR, cornerR, cardFillPaint)
        cardFillPaint.shader = null

        // Signature Joker gradient border (violet -> cyan -> magenta)
        cardBorderPaint.strokeWidth = cardW * 0.036f
        cardBorderPaint.shader = LinearGradient(
            cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
            intArrayOf(
                withAlpha(magentaGlow, drawAlpha),
                withAlpha(violetGlow, drawAlpha),
                withAlpha(cyanGlow, drawAlpha)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(cardRect, cornerR, cornerR, cardBorderPaint)
        cardBorderPaint.shader = null

        innerRect.set(cardRect.left + cardW * 0.08f, cardRect.top + cardW * 0.075f, cardRect.right - cardW * 0.08f, cardRect.bottom - cardW * 0.075f)
        thinStrokePaint.strokeWidth = cardW * 0.013f
        thinStrokePaint.color = withAlpha(if (darkStyle) brightGold else violetGlow, (drawAlpha * 0.85f).toInt())
        canvas.drawRoundRect(innerRect, cornerR * 0.62f, cornerR * 0.62f, thinStrokePaint)
        drawCornerFlourishes(canvas, innerRect, cardW * 0.052f, withAlpha(if (darkStyle) cyanGlow else magentaGlow, drawAlpha))

        // Radial neon circuit rays behind the logo medallion
        thinStrokePaint.strokeWidth = cardW * 0.008f
        for (i in 0 until 12) {
            val a = i * (PI / 6.0) + clockSec * 0.22f
            val r0 = cardW * 0.20f
            val r1 = if (i % 2 == 0) cardW * 0.39f else cardW * 0.30f
            thinStrokePaint.color = withAlpha(if (i % 2 == 0) cyanGlow else magentaGlow, (drawAlpha * 0.36f).toInt())
            canvas.drawLine(cos(a).toFloat() * r0, sin(a).toFloat() * r0, cos(a).toFloat() * r1, sin(a).toFloat() * r1, thinStrokePaint)
        }

        // Top & bottom JOKER vertical indices
        val cornerInk = withAlpha(if (darkStyle) brightGold else Color.parseColor("#6D28D9"), drawAlpha)
        indexPaint.color = cornerInk
        indexPaint.textSize = cardW * 0.095f
        canvas.drawText("★", -cardW * 0.34f, -cardH * 0.335f, indexPaint)
        canvas.drawText("★", cardW * 0.34f, cardH * 0.375f, indexPaint)

        // Small decorative jester crown above the logo medallion
        drawJesterCrown(canvas, 0f, -cardH * 0.225f, cardW * 0.38f, drawAlpha, darkStyle)

        // Center circular gilded medallion displaying the ACTUAL Joker app icon logo
        val medR = cardW * 0.295f
        val medCy = cardH * 0.005f

        fillPaint.color = withAlpha(if (darkStyle) Color.parseColor("#0B1120") else Color.WHITE, drawAlpha)
        canvas.drawCircle(0f, medCy, medR, fillPaint)

        val logo = jokerLogoBitmap
        if (logo != null && !logo.isRecycled) {
            canvas.save()
            clipPath.reset()
            clipPath.addCircle(0f, medCy, medR * 0.94f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            val pad = medR * 1.18f
            logoDestRect.set(-pad, medCy - pad, pad, medCy + pad)
            bitmapPaint.alpha = drawAlpha
            canvas.drawBitmap(logo, null, logoDestRect, bitmapPaint)
            canvas.restore()
        } else {
            // Fallback stylized diamond emblem if drawable decoding fails
            fillPaint.color = withAlpha(violetGlow, drawAlpha)
            drawStarburst(canvas, 0f, medCy, medR * 0.72f, medR * 0.32f, 6, withAlpha(magentaGlow, drawAlpha))
        }

        // Dual ring border around the medallion
        thinStrokePaint.strokeWidth = cardW * 0.022f
        thinStrokePaint.color = withAlpha(if (darkStyle) brightGold else violetGlow, drawAlpha)
        canvas.drawCircle(0f, medCy, medR, thinStrokePaint)
        thinStrokePaint.strokeWidth = cardW * 0.010f
        thinStrokePaint.color = withAlpha(cyanGlow, (drawAlpha * 0.9f).toInt())
        canvas.drawCircle(0f, medCy, medR + cardW * 0.028f, thinStrokePaint)

        // Side etched rune marks
        val runeCol = withAlpha(if (darkStyle) brightGold else Color.parseColor("#7C3AED"), (drawAlpha * 0.78f).toInt())
        drawRuneGlyph(canvas, -cardW * 0.34f, medCy, cardW * 0.08f, spec.id + 2, runeCol)
        drawRuneGlyph(canvas, cardW * 0.34f, medCy, cardW * 0.08f, spec.id + 5, runeCol)

        // Top & bottom JOKER ribbon banners
        indexPaint.textSize = cardW * 0.125f
        indexPaint.color = withAlpha(if (darkStyle) brightGold else Color.parseColor("#4C1D95"), drawAlpha)
        canvas.drawText("JOKER", 0f, cardH * 0.315f, indexPaint)

        indexPaint.textSize = cardW * 0.072f
        indexPaint.color = withAlpha(if (darkStyle) cyanGlow else magentaGlow, drawAlpha)
        canvas.drawText("WILD CARD", 0f, cardH * 0.388f, indexPaint)
    }

    private fun drawJesterCrown(canvas: Canvas, cx: Float, cy: Float, w: Float, drawAlpha: Int, darkStyle: Boolean) {
        val h = w * 0.42f
        // Left horn (magenta/crimson)
        workPath.reset()
        workPath.moveTo(cx - w * 0.12f, cy + h * 0.42f)
        workPath.quadTo(cx - w * 0.32f, cy - h * 0.48f, cx - w * 0.50f, cy - h * 0.18f)
        workPath.quadTo(cx - w * 0.28f, cy - h * 0.02f, cx - w * 0.08f, cy + h * 0.42f)
        workPath.close()
        fillPaint.color = withAlpha(magentaGlow, drawAlpha)
        canvas.drawPath(workPath, fillPaint)
        // Right horn (cyan/violet)
        workPath.reset()
        workPath.moveTo(cx + w * 0.12f, cy + h * 0.42f)
        workPath.quadTo(cx + w * 0.32f, cy - h * 0.48f, cx + w * 0.50f, cy - h * 0.18f)
        workPath.quadTo(cx + w * 0.28f, cy - h * 0.02f, cx + w * 0.08f, cy + h * 0.42f)
        workPath.close()
        fillPaint.color = withAlpha(cyanGlow, drawAlpha)
        canvas.drawPath(workPath, fillPaint)
        // Center peak (gold)
        workPath.reset()
        workPath.moveTo(cx - w * 0.14f, cy + h * 0.42f)
        workPath.lineTo(cx, cy - h * 0.55f)
        workPath.lineTo(cx + w * 0.14f, cy + h * 0.42f)
        workPath.close()
        fillPaint.color = withAlpha(if (darkStyle) brightGold else violetGlow, drawAlpha)
        canvas.drawPath(workPath, fillPaint)
        // 3 shining jester bells
        fillPaint.color = withAlpha(brightGold, drawAlpha)
        canvas.drawCircle(cx - w * 0.50f, cy - h * 0.18f, w * 0.055f, fillPaint)
        canvas.drawCircle(cx + w * 0.50f, cy - h * 0.18f, w * 0.055f, fillPaint)
        canvas.drawCircle(cx, cy - h * 0.55f, w * 0.062f, fillPaint)
    }

    private fun drawCornerIndex(
        canvas: Canvas,
        rank: String,
        suit: Suit,
        cx: Float,
        baselineY: Float,
        cardW: Float,
        color: Int
    ) {
        indexPaint.color = color
        indexPaint.textSize = if (rank == "10") cardW * 0.145f else cardW * 0.17f
        canvas.drawText(rank, cx, baselineY, indexPaint)
        drawSuitPip(canvas, suit, cx, baselineY + cardW * 0.105f, cardW * 0.058f, color)
    }

    private fun drawHeroAceOfSpades(canvas: Canvas, cardW: Float, cardH: Float, drawAlpha: Int) {
        thinStrokePaint.strokeWidth = cardW * 0.008f
        thinStrokePaint.color = withAlpha(cyanGlow, (drawAlpha * 0.40f).toInt())
        for (i in 0 until 16) {
            val a = i * (PI / 8.0) + clockSec * 0.25f
            val r0 = cardW * 0.14f
            val r1 = if (i % 2 == 0) cardW * 0.39f else cardW * 0.29f
            canvas.drawLine(cos(a).toFloat() * r0, sin(a).toFloat() * r0, cos(a).toFloat() * r1, sin(a).toFloat() * r1, thinStrokePaint)
        }

        val runeCol = withAlpha(brightGold, (drawAlpha * 0.78f).toInt())
        drawRuneGlyph(canvas, 0f, -cardH * 0.34f, cardW * 0.085f, 0, runeCol)
        drawRuneGlyph(canvas, 0f, cardH * 0.34f, cardW * 0.085f, 4, runeCol)
        drawRuneGlyph(canvas, -cardW * 0.33f, 0f, cardW * 0.068f, 1, runeCol)
        drawRuneGlyph(canvas, cardW * 0.33f, 0f, cardW * 0.068f, 6, runeCol)

        drawMiniCrown(canvas, 0f, -cardH * 0.195f, cardW * 0.21f, withAlpha(brightGold, drawAlpha))

        val spadeSize = cardW * 0.275f
        buildSuitPath(pipPath, Suit.SPADE, 0f, cardH * 0.02f, spadeSize)
        fillPaint.shader = LinearGradient(
            -spadeSize, -spadeSize, spadeSize, spadeSize,
            withAlpha(brightGold, drawAlpha),
            withAlpha(Color.parseColor("#B45309"), drawAlpha),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(pipPath, fillPaint)
        fillPaint.shader = null

        buildSuitPath(workPath, Suit.SPADE, 0f, cardH * 0.015f, spadeSize * 0.76f)
        fillPaint.color = withAlpha(Color.parseColor("#0F172A"), drawAlpha)
        canvas.drawPath(workPath, fillPaint)

        thinStrokePaint.strokeWidth = cardW * 0.013f
        thinStrokePaint.color = withAlpha(cyanGlow, (drawAlpha * 0.9f).toInt())
        drawDiamond(canvas, 0f, -cardH * 0.005f, spadeSize * 0.36f, spadeSize * 0.42f, thinStrokePaint)
        thinStrokePaint.strokeWidth = cardW * 0.010f
        thinStrokePaint.color = withAlpha(brightGold, drawAlpha)
        canvas.drawPath(pipPath, thinStrokePaint)
        fillPaint.color = withAlpha(brightGold, drawAlpha)
        canvas.drawCircle(0f, -cardH * 0.005f, cardW * 0.03f, fillPaint)

        indexPaint.textSize = cardW * 0.095f
        indexPaint.color = withAlpha(brightGold, (drawAlpha * 0.94f).toInt())
        canvas.drawText("★ ACE ★", 0f, cardH * 0.265f, indexPaint)
    }

    private fun drawRegularAce(canvas: Canvas, spec: CardSpec, cardW: Float, cardH: Float, drawAlpha: Int, suitInk: Int) {
        // Ornate double wreath ring + compass ticks + carved suit banner
        thinStrokePaint.strokeWidth = cardW * 0.012f
        thinStrokePaint.color = withAlpha(goldColor, (drawAlpha * 0.78f).toInt())
        canvas.drawCircle(0f, 0f, cardW * 0.27f, thinStrokePaint)
        thinStrokePaint.strokeWidth = cardW * 0.008f
        thinStrokePaint.color = withAlpha(spec.primaryColor, (drawAlpha * 0.38f).toInt())
        canvas.drawCircle(0f, 0f, cardW * 0.31f, thinStrokePaint)
        drawRuneRing(canvas, cardW * 0.33f, 6, cardW * 0.05f, spec.id, withAlpha(spec.primaryColor, (drawAlpha * 0.56f).toInt()))
        drawMiniCrown(canvas, 0f, -cardH * 0.21f, cardW * 0.14f, withAlpha(goldColor, (drawAlpha * 0.85f).toInt()))
        drawSuitPip(canvas, spec.suit, 0f, 0f, cardW * 0.19f, suitInk)
        indexPaint.textSize = cardW * 0.072f
        indexPaint.color = withAlpha(if (spec.suit.isRed) deepCrimson else spec.primaryColor, (drawAlpha * 0.82f).toInt())
        canvas.drawText(spec.suit.label, 0f, cardH * 0.275f, indexPaint)
    }

    private fun drawCourtCard(
        canvas: Canvas,
        rank: String,
        spec: CardSpec,
        cardW: Float,
        cardH: Float,
        drawAlpha: Int,
        suitInk: Int
    ) {
        val frameW = cardW * 0.58f
        val frameH = cardH * 0.63f
        innerRect2.set(-frameW * 0.5f, -frameH * 0.5f, frameW * 0.5f, frameH * 0.5f)

        cardFillPaint.shader = LinearGradient(
            0f, innerRect2.top, 0f, innerRect2.bottom,
            withAlpha(spec.primaryColor, (drawAlpha * 0.24f).toInt()),
            withAlpha(spec.accentGold, (drawAlpha * 0.20f).toInt()),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(innerRect2, cardW * 0.04f, cardW * 0.04f, cardFillPaint)
        cardFillPaint.shader = null

        // Embossed diamond tapestry pattern behind court portrait
        canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(innerRect2, cardW * 0.04f, cardW * 0.04f, Path.Direction.CW)
        canvas.clipPath(clipPath)
        thinStrokePaint.strokeWidth = cardW * 0.006f
        thinStrokePaint.color = withAlpha(goldColor, (drawAlpha * 0.26f).toInt())
        var tx = innerRect2.left - frameH
        while (tx < innerRect2.right + frameH) {
            canvas.drawLine(tx, innerRect2.top, tx + frameH * 0.65f, innerRect2.bottom, thinStrokePaint)
            canvas.drawLine(tx + frameH * 0.65f, innerRect2.top, tx, innerRect2.bottom, thinStrokePaint)
            tx += cardW * 0.14f
        }
        drawCourtPortrait(canvas, rank, spec, cardW, cardH, drawAlpha, suitInk)
        canvas.save()
        canvas.rotate(180f)
        canvas.translate(0f, -cardH * 0.02f)
        canvas.scale(0.86f, 0.86f)
        drawCourtPortrait(canvas, rank, spec, cardW, cardH, (drawAlpha * 0.88f).toInt(), suitInk)
        canvas.restore()
        canvas.restore()

        // Double gilded frame + 4 corner jewel dots
        thinStrokePaint.strokeWidth = cardW * 0.015f
        thinStrokePaint.color = withAlpha(goldColor, (drawAlpha * 0.9f).toInt())
        canvas.drawRoundRect(innerRect2, cardW * 0.04f, cardW * 0.04f, thinStrokePaint)
        val gemCol = withAlpha(if (spec.suit.isRed) crimsonColor else emeraldGem, drawAlpha)
        val gr = cardW * 0.021f
        fillPaint.color = gemCol
        canvas.drawCircle(innerRect2.left, innerRect2.top, gr, fillPaint)
        canvas.drawCircle(innerRect2.right, innerRect2.top, gr, fillPaint)
        canvas.drawCircle(innerRect2.left, innerRect2.bottom, gr, fillPaint)
        canvas.drawCircle(innerRect2.right, innerRect2.bottom, gr, fillPaint)
    }

    private fun drawCourtPortrait(
        canvas: Canvas,
        rank: String,
        spec: CardSpec,
        cardW: Float,
        cardH: Float,
        drawAlpha: Int,
        suitInk: Int
    ) {
        val primary = withAlpha(if (spec.suit.isRed) deepCrimson else spec.primaryColor, drawAlpha)
        val gold = withAlpha(goldColor, drawAlpha)
        val skin = withAlpha(Color.parseColor("#F5D0A9"), drawAlpha)
        val hair = withAlpha(if (rank == "Q") Color.parseColor("#78350F") else Color.parseColor("#1E293B"), drawAlpha)
        val ink = withAlpha(Color.parseColor("#0F172A"), drawAlpha)

        val headY = -cardH * 0.14f
        val headR = cardW * 0.11f

        workPath.reset()
        workPath.moveTo(-cardW * 0.25f, 0f)
        workPath.quadTo(-cardW * 0.22f, -cardH * 0.09f, -cardW * 0.07f, -cardH * 0.085f)
        workPath.lineTo(cardW * 0.07f, -cardH * 0.085f)
        workPath.quadTo(cardW * 0.22f, -cardH * 0.09f, cardW * 0.25f, 0f)
        workPath.close()
        fillPaint.color = primary
        canvas.drawPath(workPath, fillPaint)

        // Beaded golden collar
        thinStrokePaint.strokeWidth = cardW * 0.018f
        thinStrokePaint.color = gold
        canvas.drawLine(-cardW * 0.12f, -cardH * 0.08f, 0f, -cardH * 0.025f, thinStrokePaint)
        canvas.drawLine(cardW * 0.12f, -cardH * 0.08f, 0f, -cardH * 0.025f, thinStrokePaint)
        fillPaint.color = withAlpha(brightGold, drawAlpha)
        canvas.drawCircle(-cardW * 0.08f, -cardH * 0.06f, cardW * 0.011f, fillPaint)
        canvas.drawCircle(cardW * 0.08f, -cardH * 0.06f, cardW * 0.011f, fillPaint)

        fillPaint.color = suitInk
        drawDiamond(canvas, 0f, -cardH * 0.042f, cardW * 0.042f, cardH * 0.036f, fillPaint)

        fillPaint.color = skin
        canvas.drawCircle(0f, headY, headR, fillPaint)
        thinStrokePaint.strokeWidth = cardW * 0.008f
        thinStrokePaint.color = ink
        canvas.drawCircle(0f, headY, headR, thinStrokePaint)

        fillPaint.color = ink
        canvas.drawCircle(-headR * 0.36f, headY - headR * 0.08f, headR * 0.11f, fillPaint)
        canvas.drawCircle(headR * 0.36f, headY - headR * 0.08f, headR * 0.11f, fillPaint)

        when (rank) {
            "K" -> {
                workPath.reset()
                workPath.moveTo(-headR * 0.85f, headY + headR * 0.22f)
                workPath.quadTo(0f, headY + headR * 1.45f, headR * 0.85f, headY + headR * 0.22f)
                workPath.quadTo(0f, headY + headR * 0.55f, -headR * 0.85f, headY + headR * 0.22f)
                workPath.close()
                fillPaint.color = hair
                canvas.drawPath(workPath, fillPaint)
                drawMiniCrown(canvas, 0f, headY - headR * 0.92f, cardW * 0.25f, gold)
                fillPaint.color = withAlpha(crimsonColor, drawAlpha)
                canvas.drawCircle(0f, headY - headR * 0.88f, cardW * 0.018f, fillPaint)
                fillPaint.color = withAlpha(cyanGlow, drawAlpha)
                canvas.drawCircle(-cardW * 0.06f, headY - headR * 0.86f, cardW * 0.013f, fillPaint)
                canvas.drawCircle(cardW * 0.06f, headY - headR * 0.86f, cardW * 0.013f, fillPaint)
                thinStrokePaint.strokeWidth = cardW * 0.016f
                thinStrokePaint.color = gold
                canvas.drawLine(cardW * 0.20f, 0f, cardW * 0.23f, -cardH * 0.21f, thinStrokePaint)
                fillPaint.color = withAlpha(cyanGlow, drawAlpha)
                canvas.drawCircle(cardW * 0.23f, -cardH * 0.215f, cardW * 0.024f, fillPaint)
            }
            "Q" -> {
                fillPaint.color = hair
                canvas.drawCircle(-headR * 0.95f, headY + headR * 0.05f, headR * 0.42f, fillPaint)
                canvas.drawCircle(headR * 0.95f, headY + headR * 0.05f, headR * 0.42f, fillPaint)
                thinStrokePaint.strokeWidth = cardW * 0.010f
                thinStrokePaint.color = withAlpha(crimsonColor, drawAlpha)
                canvas.drawLine(-headR * 0.22f, headY + headR * 0.45f, headR * 0.22f, headY + headR * 0.45f, thinStrokePaint)
                workPath.reset()
                workPath.moveTo(-headR * 0.95f, headY - headR * 0.55f)
                workPath.quadTo(0f, headY - headR * 1.95f, headR * 0.95f, headY - headR * 0.55f)
                workPath.close()
                fillPaint.color = gold
                canvas.drawPath(workPath, fillPaint)
                fillPaint.color = withAlpha(cyanGlow, drawAlpha)
                canvas.drawCircle(0f, headY - headR * 1.12f, cardW * 0.024f, fillPaint)
                fillPaint.color = withAlpha(crimsonColor, drawAlpha)
                canvas.drawCircle(-cardW * 0.20f, -cardH * 0.09f, cardW * 0.032f, fillPaint)
                fillPaint.color = withAlpha(brightGold, drawAlpha)
                canvas.drawCircle(-cardW * 0.20f, -cardH * 0.09f, cardW * 0.012f, fillPaint)
            }
            else -> {
                workPath.reset()
                workPath.moveTo(-headR * 1.15f, headY - headR * 0.35f)
                workPath.lineTo(-headR * 0.55f, headY - headR * 1.6f)
                workPath.lineTo(headR * 1.15f, headY - headR * 0.65f)
                workPath.close()
                fillPaint.color = primary
                canvas.drawPath(workPath, fillPaint)
                workPath.reset()
                workPath.moveTo(-headR * 0.55f, headY - headR * 1.2f)
                workPath.quadTo(-cardW * 0.24f, headY - headR * 2.0f, -cardW * 0.14f, headY - headR * 1.95f)
                workPath.quadTo(-cardW * 0.10f, headY - headR * 1.45f, -headR * 0.55f, headY - headR * 1.2f)
                workPath.close()
                fillPaint.color = withAlpha(brightGold, drawAlpha)
                canvas.drawPath(workPath, fillPaint)
                thinStrokePaint.strokeWidth = cardW * 0.015f
                thinStrokePaint.color = withAlpha(Color.parseColor("#CBD5E1"), drawAlpha)
                canvas.drawLine(cardW * 0.19f, 0f, cardW * 0.21f, -cardH * 0.23f, thinStrokePaint)
                thinStrokePaint.strokeWidth = cardW * 0.012f
                thinStrokePaint.color = gold
                canvas.drawLine(cardW * 0.165f, -cardH * 0.14f, cardW * 0.235f, -cardH * 0.14f, thinStrokePaint)
            }
        }
    }

    private fun drawPipCard(
        canvas: Canvas,
        spec: CardSpec,
        cardW: Float,
        cardH: Float,
        drawAlpha: Int,
        color: Int
    ) {
        // Subtle ornate watermark ring behind pip layouts
        thinStrokePaint.strokeWidth = cardW * 0.008f
        thinStrokePaint.color = withAlpha(goldColor, (drawAlpha * 0.24f).toInt())
        canvas.drawCircle(0f, 0f, cardW * 0.22f, thinStrokePaint)
        drawDiamond(canvas, 0f, 0f, cardW * 0.16f, cardH * 0.18f, thinStrokePaint)

        val pipSize = cardW * 0.088f
        val lx = -cardW * 0.18f
        val rx = cardW * 0.18f
        val ty = -cardH * 0.25f
        val my1 = -cardH * 0.085f
        val my2 = cardH * 0.085f
        val by = cardH * 0.25f

        val coords: List<Triple<Float, Float, Boolean>> = when (spec.rank) {
            "7" -> listOf(
                Triple(lx, ty, false), Triple(rx, ty, false),
                Triple(0f, -cardH * 0.12f, false),
                Triple(lx, 0f, false), Triple(rx, 0f, false),
                Triple(lx, by, true), Triple(rx, by, true)
            )
            "8" -> listOf(
                Triple(lx, ty, false), Triple(rx, ty, false),
                Triple(0f, -cardH * 0.12f, false),
                Triple(lx, 0f, false), Triple(rx, 0f, false),
                Triple(0f, cardH * 0.12f, true),
                Triple(lx, by, true), Triple(rx, by, true)
            )
            "9" -> listOf(
                Triple(lx, ty, false), Triple(rx, ty, false),
                Triple(lx, my1, false), Triple(rx, my1, false),
                Triple(0f, 0f, false),
                Triple(lx, my2, true), Triple(rx, my2, true),
                Triple(lx, by, true), Triple(rx, by, true)
            )
            else -> listOf(
                Triple(lx, ty, false), Triple(rx, ty, false),
                Triple(0f, -cardH * 0.165f, false),
                Triple(lx, my1, false), Triple(rx, my1, false),
                Triple(lx, my2, true), Triple(rx, my2, true),
                Triple(0f, cardH * 0.165f, true),
                Triple(lx, by, true), Triple(rx, by, true)
            )
        }
        val rimColor = withAlpha(goldColor, (drawAlpha * 0.52f).toInt())
        for ((px, py, flip) in coords) {
            canvas.save()
            canvas.translate(px, py)
            if (flip) canvas.rotate(180f)
            buildSuitPath(pipPath, spec.suit, 0f, 0f, pipSize)
            fillPaint.color = color
            canvas.drawPath(pipPath, fillPaint)
            thinStrokePaint.strokeWidth = cardW * 0.008f
            thinStrokePaint.color = rimColor
            canvas.drawPath(pipPath, thinStrokePaint)
            canvas.restore()
        }
    }

    // ============================== VECTOR SUITS, FLOURISHES & RUNES ==============================
    private fun drawCornerFlourishes(canvas: Canvas, rect: RectF, size: Float, color: Int) {
        fillPaint.color = color
        val r = size * 0.34f
        val off = size * 0.85f
        canvas.drawCircle(rect.left + off, rect.top + off, r, fillPaint)
        canvas.drawCircle(rect.right - off, rect.top + off, r, fillPaint)
        canvas.drawCircle(rect.left + off, rect.bottom - off, r, fillPaint)
        canvas.drawCircle(rect.right - off, rect.bottom - off, r, fillPaint)
    }

    private fun drawFrameBeading(canvas: Canvas, outer: RectF, inner: RectF, dotR: Float, color: Int) {
        fillPaint.color = color
        val midXTop = (outer.top + inner.top) * 0.5f
        val midXBot = (outer.bottom + inner.bottom) * 0.5f
        val midLeft = (outer.left + inner.left) * 0.5f
        val midRight = (outer.right + inner.right) * 0.5f
        for (i in -2..2) {
            val px = i * (outer.width() * 0.16f)
            canvas.drawCircle(px, midXTop, dotR, fillPaint)
            canvas.drawCircle(px, midXBot, dotR, fillPaint)
        }
        for (i in -3..3) {
            val py = i * (outer.height() * 0.115f)
            canvas.drawCircle(midLeft, py, dotR, fillPaint)
            canvas.drawCircle(midRight, py, dotR, fillPaint)
        }
    }

    private fun drawSuitPip(canvas: Canvas, suit: Suit, cx: Float, cy: Float, r: Float, color: Int) {
        buildSuitPath(pipPath, suit, cx, cy, r)
        fillPaint.color = color
        canvas.drawPath(pipPath, fillPaint)
    }

    private fun buildSuitPath(out: Path, suit: Suit, cx: Float, cy: Float, r: Float) {
        out.reset()
        when (suit) {
            Suit.SPADE -> {
                out.moveTo(cx, cy - r * 1.1f)
                out.cubicTo(cx + r * 1.15f, cy - r * 0.15f, cx + r * 1.05f, cy + r * 0.85f, cx + r * 0.18f, cy + r * 0.55f)
                out.lineTo(cx + r * 0.30f, cy + r * 1.05f)
                out.lineTo(cx - r * 0.30f, cy + r * 1.05f)
                out.lineTo(cx - r * 0.18f, cy + r * 0.55f)
                out.cubicTo(cx - r * 1.05f, cy + r * 0.85f, cx - r * 1.15f, cy - r * 0.15f, cx, cy - r * 1.1f)
                out.close()
            }
            Suit.HEART -> {
                out.moveTo(cx, cy + r * 1.02f)
                out.cubicTo(cx - r * 1.25f, cy + r * 0.15f, cx - r * 1.15f, cy - r * 1.0f, cx, cy - r * 0.32f)
                out.cubicTo(cx + r * 1.15f, cy - r * 1.0f, cx + r * 1.25f, cy + r * 0.15f, cx, cy + r * 1.02f)
                out.close()
            }
            Suit.DIAMOND -> {
                out.moveTo(cx, cy - r * 1.08f)
                out.lineTo(cx + r * 0.82f, cy)
                out.lineTo(cx, cy + r * 1.08f)
                out.lineTo(cx - r * 0.82f, cy)
                out.close()
            }
            Suit.CLUB -> {
                val cr = r * 0.44f
                out.addCircle(cx, cy - r * 0.42f, cr, Path.Direction.CW)
                out.addCircle(cx - r * 0.44f, cy + r * 0.10f, cr, Path.Direction.CW)
                out.addCircle(cx + r * 0.44f, cy + r * 0.10f, cr, Path.Direction.CW)
                out.moveTo(cx, cy + r * 0.05f)
                out.lineTo(cx + r * 0.30f, cy + r * 1.05f)
                out.lineTo(cx - r * 0.30f, cy + r * 1.05f)
                out.close()
            }
        }
    }

    private fun drawMiniCrown(canvas: Canvas, cx: Float, cy: Float, w: Float, color: Int) {
        val h = w * 0.52f
        workPath.reset()
        workPath.moveTo(cx - w * 0.48f, cy + h * 0.45f)
        workPath.lineTo(cx - w * 0.52f, cy - h * 0.25f)
        workPath.lineTo(cx - w * 0.22f, cy + h * 0.05f)
        workPath.lineTo(cx, cy - h * 0.55f)
        workPath.lineTo(cx + w * 0.22f, cy + h * 0.05f)
        workPath.lineTo(cx + w * 0.52f, cy - h * 0.25f)
        workPath.lineTo(cx + w * 0.48f, cy + h * 0.45f)
        workPath.close()
        fillPaint.color = color
        canvas.drawPath(workPath, fillPaint)
    }

    private fun drawDiamond(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, paint: Paint) {
        workPath.reset()
        workPath.moveTo(cx, cy - ry)
        workPath.lineTo(cx + rx, cy)
        workPath.lineTo(cx, cy + ry)
        workPath.lineTo(cx - rx, cy)
        workPath.close()
        canvas.drawPath(workPath, paint)
    }

    private fun drawStarburst(canvas: Canvas, cx: Float, cy: Float, rOuter: Float, rInner: Float, points: Int, color: Int) {
        workPath.reset()
        val total = points * 2
        for (i in 0 until total) {
            val a = (i * PI / points) - PI / 2.0
            val r = if (i % 2 == 0) rOuter else rInner
            val px = cx + cos(a).toFloat() * r
            val py = cy + sin(a).toFloat() * r
            if (i == 0) workPath.moveTo(px, py) else workPath.lineTo(px, py)
        }
        workPath.close()
        fillPaint.color = color
        canvas.drawPath(workPath, fillPaint)
    }

    private fun drawHexagram(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        workPath.reset()
        for (i in 0 until 3) {
            val a = i * (2.0 * PI / 3.0) - PI / 2.0
            val px = cx + cos(a).toFloat() * r
            val py = cy + sin(a).toFloat() * r
            if (i == 0) workPath.moveTo(px, py) else workPath.lineTo(px, py)
        }
        workPath.close()
        canvas.drawPath(workPath, paint)
        workPath.reset()
        for (i in 0 until 3) {
            val a = i * (2.0 * PI / 3.0) + PI / 2.0
            val px = cx + cos(a).toFloat() * r
            val py = cy + sin(a).toFloat() * r
            if (i == 0) workPath.moveTo(px, py) else workPath.lineTo(px, py)
        }
        workPath.close()
        canvas.drawPath(workPath, paint)
    }

    private fun drawRuneRing(canvas: Canvas, radius: Float, count: Int, size: Float, seed: Int, color: Int) {
        for (i in 0 until count) {
            val a = (i * 2.0 * PI / count).toFloat()
            val rx = cos(a) * radius
            val ry = sin(a) * radius
            canvas.save()
            canvas.translate(rx, ry)
            canvas.rotate(Math.toDegrees(a.toDouble()).toFloat() + 90f)
            drawRuneGlyph(canvas, 0f, 0f, size, seed + i, color)
            canvas.restore()
        }
    }

    private fun drawRuneGlyph(canvas: Canvas, cx: Float, cy: Float, s: Float, variant: Int, color: Int) {
        val h = s * 0.52f
        val w = s * 0.34f
        thinStrokePaint.strokeWidth = (s * 0.14f).coerceAtLeast(1.1f)
        thinStrokePaint.color = color
        when (variant % 8) {
            0 -> {
                canvas.drawLine(cx - w * 0.4f, cy - h, cx - w * 0.4f, cy + h, thinStrokePaint)
                canvas.drawLine(cx - w * 0.4f, cy - h * 0.85f, cx + w, cy - h * 0.2f, thinStrokePaint)
                canvas.drawLine(cx - w * 0.4f, cy - h * 0.15f, cx + w * 0.7f, cy + h * 0.35f, thinStrokePaint)
            }
            1 -> {
                canvas.drawLine(cx, cy - h, cx, cy + h, thinStrokePaint)
                canvas.drawLine(cx, cy - h * 0.1f, cx - w, cy - h * 0.85f, thinStrokePaint)
                canvas.drawLine(cx, cy - h * 0.1f, cx + w, cy - h * 0.85f, thinStrokePaint)
            }
            2 -> {
                canvas.drawLine(cx, cy - h, cx, cy + h, thinStrokePaint)
                canvas.drawLine(cx - w, cy - h * 0.3f, cx, cy - h, thinStrokePaint)
                canvas.drawLine(cx + w, cy - h * 0.3f, cx, cy - h, thinStrokePaint)
            }
            3 -> {
                drawDiamond(canvas, cx, cy - h * 0.25f, w * 0.8f, h * 0.65f, thinStrokePaint)
                canvas.drawLine(cx, cy + h * 0.4f, cx - w * 0.8f, cy + h, thinStrokePaint)
                canvas.drawLine(cx, cy + h * 0.4f, cx + w * 0.8f, cy + h, thinStrokePaint)
            }
            4 -> {
                canvas.drawLine(cx - w, cy - h, cx + w, cy + h, thinStrokePaint)
                canvas.drawLine(cx + w, cy - h, cx - w, cy + h, thinStrokePaint)
            }
            5 -> {
                canvas.drawLine(cx + w * 0.7f, cy - h, cx - w * 0.7f, cy - h * 0.05f, thinStrokePaint)
                canvas.drawLine(cx - w * 0.7f, cy - h * 0.05f, cx + w * 0.7f, cy + h * 0.05f, thinStrokePaint)
                canvas.drawLine(cx + w * 0.7f, cy + h * 0.05f, cx - w * 0.7f, cy + h, thinStrokePaint)
            }
            6 -> {
                canvas.drawLine(cx - w * 0.4f, cy - h, cx - w * 0.4f, cy + h, thinStrokePaint)
                canvas.drawLine(cx - w * 0.4f, cy - h, cx + w, cy - h * 0.35f, thinStrokePaint)
                canvas.drawLine(cx - w * 0.4f, cy - h * 0.25f, cx + w, cy + h * 0.4f, thinStrokePaint)
            }
            else -> {
                drawDiamond(canvas, cx, cy, w * 0.8f, h * 0.8f, thinStrokePaint)
            }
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
}
