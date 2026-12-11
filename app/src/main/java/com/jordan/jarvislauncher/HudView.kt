// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Jordan Raul Brena Bautista
// Part of JORDAN HUD - an open-source holographic Android launcher.
// See LICENSE for terms and TRADEMARK.md for brand/name usage.

package com.jordan.jarvislauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Home screen: a 3D holographic orb (fragmented rings each spinning on its
 * own axis, a particle cloud and a bright core), all in cyan, with the clock,
 * greeting, battery and telemetry around it. Original design.
 *
 * Performance: all of the orb geometry is generated once; each frame only
 * rotates points and groups the strokes by brightness level, so it draws with
 * a few calls (drawLines/drawPoints per group) instead of thousands of
 * separate ones. It runs at ~20 fps and pauses completely when the launcher
 * is not visible.
 */
class HudView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val cyan = Color.parseColor("#4DF2FF")
    private val cyanBright = Color.parseColor("#C4FBFF")
    private val cyanDim = Color.parseColor("#1C6E78")
    private val amber = Color.parseColor("#FFB347")
    private val white = Color.parseColor("#EAFBFF")

    private var angleA = 0f
    private var angleB = 0f
    private var pulsePhase = 0f
    private var orbTime = 0f
    private var batteryPct = 100
    private var charging = false
    private var userName: String = ""

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE d MMM", Locale.US)

    private val frameIntervalMs = 50L
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private val tick = object : Runnable {
        override fun run() {
            angleA = (angleA + 0.3f) % 360f
            angleB = (angleA * 1.6f) % 360f
            pulsePhase = (pulsePhase + 2.2f) % 360f
            orbTime += 0.05f
            invalidate()
            if (running) handler.postDelayed(this, frameIntervalMs)
        }
    }

    fun resume() {
        if (running) return
        running = true
        handler.post(tick)
    }

    fun pause() {
        running = false
        handler.removeCallbacks(tick)
    }

    fun setUserName(name: String) {
        userName = name.trim().uppercase(Locale.getDefault())
        invalidate()
    }

    fun setBattery(pct: Int, isCharging: Boolean) {
        batteryPct = pct.coerceIn(0, 100)
        charging = isCharging
        val c = if (charging) amber else cyan
        batteryFgPaint.color = c
        batteryGlowPaint.color = c
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resume()
    }

    override fun onDetachedFromWindow() {
        pause()
        super.onDetachedFromWindow()
    }

    // =====================================================================
    // Orb geometry (generated once, with a fixed seed so the design is always
    // the same)
    // =====================================================================

    private class OrbRing(
        val radius: Float,      // relative radius (1 = edge of the orb)
        val tiltX: Float,       // inclinacion inicial (radianes)
        val tiltY: Float,
        val spinSpeed: Float,   // spin on its own axis
        val on: BooleanArray,   // which segments of the ring exist (fragmented)
        val packetSpeed: Float  // speed of the "data pulse" travelling along it
    )

    private val ringPoints = 120
    private val orbRings: List<OrbRing>
    private val particleCount = 420
    private val particles = FloatArray(particleCount * 3)
    private val particlePhase = FloatArray(particleCount)
    private val spokeCount = 18
    private val spokeDirs = FloatArray(spokeCount * 3)
    private val spokeRange = FloatArray(spokeCount * 2)

    init {
        val rnd = Random(2077)
        val rings = ArrayList<OrbRing>()
        val ringCount = 20
        for (i in 0 until ringCount) {
            val r = when {
                i < 12 -> 0.84f + rnd.nextFloat() * 0.16f   // outer shell
                i < 17 -> 0.5f + rnd.nextFloat() * 0.2f   // middle layer
                else -> 0.2f + rnd.nextFloat() * 0.1f      // core rings
            }
            val on = BooleanArray(ringPoints)
            var idx = 0
            var state = rnd.nextBoolean()
            while (idx < ringPoints) {
                val run = if (state) 4 + rnd.nextInt(16) else 1 + rnd.nextInt(7)
                for (j in 0 until run) {
                    if (idx + j < ringPoints) on[idx + j] = state
                }
                idx += run
                state = !state
            }
            rings.add(
                OrbRing(
                    radius = r,
                    tiltX = (rnd.nextFloat() * Math.PI).toFloat(),
                    tiltY = (rnd.nextFloat() * Math.PI).toFloat(),
                    spinSpeed = (0.15f + rnd.nextFloat() * 0.5f) * (if (rnd.nextBoolean()) 1f else -1f),
                    on = on,
                    packetSpeed = 0.6f + rnd.nextFloat() * 1.2f
                )
            )
        }
        orbRings = rings

        // Particle cloud: mostly on the outer "shell" and a few floating
        // inside, to give volume.
        for (i in 0 until particleCount) {
            val u = rnd.nextFloat() * 2f - 1f
            val theta = rnd.nextFloat() * 2f * Math.PI.toFloat()
            val s = sqrt(1f - u * u)
            val rad = if (rnd.nextFloat() < 0.75f) 0.82f + rnd.nextFloat() * 0.26f else 0.3f + rnd.nextFloat() * 0.5f
            particles[i * 3] = s * cos(theta) * rad
            particles[i * 3 + 1] = u * rad
            particles[i * 3 + 2] = s * sin(theta) * rad
            particlePhase[i] = rnd.nextFloat() * 6.283f
        }

        // Spokes going from the core out to the shell (radial fragments)
        for (i in 0 until spokeCount) {
            val u = rnd.nextFloat() * 2f - 1f
            val theta = rnd.nextFloat() * 2f * Math.PI.toFloat()
            val s = sqrt(1f - u * u)
            spokeDirs[i * 3] = s * cos(theta)
            spokeDirs[i * 3 + 1] = u
            spokeDirs[i * 3 + 2] = s * sin(theta)
            val start = 0.18f + rnd.nextFloat() * 0.25f
            spokeRange[i * 2] = start
            spokeRange[i * 2 + 1] = start + 0.25f + rnd.nextFloat() * 0.45f
        }
    }

    // ---- Reusable buffers: 4 brightness levels (by depth) ----
    private val levels = 4
    private val maxLines = orbRings.size * ringPoints + spokeCount * 6
    private val lineBuf = Array(levels) { FloatArray(maxLines * 4) }
    private val lineCount = IntArray(levels)
    private val pointBuf = Array(levels) { FloatArray(particleCount * 2) }
    private val pointCount = IntArray(levels)
    private val levelAlpha = intArrayOf(55, 110, 175, 250)

    private val lineCorePaints = Array(levels) { i ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = if (i == levels - 1) cyanBright else cyan
            alpha = levelAlpha[i]
        }
    }
    private val lineGlowPaints = Array(levels) { i ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = cyan
            alpha = (levelAlpha[i] * 0.22f).toInt()
        }
    }
    private val pointPaints = Array(levels) { i ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = if (i >= levels - 2) cyanBright else cyan
            alpha = levelAlpha[i]
        }
    }

    // Working rotation matrix (3x3, row-major)
    private val m = FloatArray(9)
    private val tmp = FloatArray(9)
    private val rotTmp = FloatArray(9)

    private fun setIdentity(a: FloatArray) {
        a.fill(0f); a[0] = 1f; a[4] = 1f; a[8] = 1f
    }

    /** a = R * a, where R is a rotation about the x, y or z axis. */
    private fun rotate(a: FloatArray, axis: Int, ang: Float) {
        val c = cos(ang); val s = sin(ang)
        val r = rotTmp
        r.fill(0f)
        when (axis) {
            0 -> { r[0] = 1f; r[4] = c; r[5] = -s; r[7] = s; r[8] = c }
            1 -> { r[0] = c; r[2] = s; r[4] = 1f; r[6] = -s; r[8] = c }
            else -> { r[0] = c; r[1] = -s; r[3] = s; r[4] = c; r[8] = 1f }
        }
        for (i in 0..2) for (j in 0..2) {
            tmp[i * 3 + j] = r[i * 3] * a[j] + r[i * 3 + 1] * a[3 + j] + r[i * 3 + 2] * a[6 + j]
        }
        System.arraycopy(tmp, 0, a, 0, 9)
    }

    private fun depthLevel(z: Float, boost: Int = 0): Int {
        val d = ((z + 1f) / 2f).coerceIn(0f, 0.999f)
        return (d * levels).toInt().plus(boost).coerceIn(0, levels - 1)
    }

    private fun drawOrb(canvas: Canvas, cx: Float, cy: Float, R: Float, s: Float) {
        // Background halo
        haloPaint.shader = RadialGradient(
            cx, cy, R * 1.45f,
            intArrayOf(colorWithAlpha(cyan, 52), colorWithAlpha(cyan, 18), colorWithAlpha(cyan, 0)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, R * 1.45f, haloPaint)

        lineCount.fill(0)
        pointCount.fill(0)

        val yaw = orbTime * 0.22f
        val pitch = -0.35f + 0.08f * sin(orbTime * 0.3f)
        val persp = 0.16f

        fun px(x: Float, z: Float) = cx + x * R * (1f + z * persp)
        fun py(y: Float, z: Float) = cy + y * R * (1f + z * persp)

        // ---- Fragmented rings ----
        for (ring in orbRings) {
            setIdentity(m)
            rotate(m, 2, orbTime * ring.spinSpeed)
            rotate(m, 0, ring.tiltX)
            rotate(m, 1, ring.tiltY + yaw)
            rotate(m, 0, pitch)
            // Only columns 0 and 1 are needed (the local point has z = 0)
            val ax = m[0]; val ay = m[3]; val az = m[6]
            val bx = m[1]; val by = m[4]; val bz = m[7]
            val packetPos = ((orbTime * ring.packetSpeed * 12f) % ringPoints + ringPoints) % ringPoints

            var prevX = 0f; var prevY = 0f; var prevZ = 0f
            for (i in 0..ringPoints) {
                val idx = i % ringPoints
                val t = idx * (2f * Math.PI.toFloat() / ringPoints)
                val c = cos(t) * ring.radius
                val sn = sin(t) * ring.radius
                val x = ax * c + bx * sn
                val y = ay * c + by * sn
                val z = az * c + bz * sn
                if (i > 0 && ring.on[(i - 1) % ringPoints]) {
                    var dist = abs(idx - packetPos)
                    if (dist > ringPoints / 2) dist = ringPoints - dist
                    val boost = if (dist < 6) 2 else if (dist < 12) 1 else 0
                    val lv = depthLevel((z + prevZ) / 2f, boost)
                    val n = lineCount[lv]
                    val buf = lineBuf[lv]
                    buf[n * 4] = px(prevX, prevZ)
                    buf[n * 4 + 1] = py(prevY, prevZ)
                    buf[n * 4 + 2] = px(x, z)
                    buf[n * 4 + 3] = py(y, z)
                    lineCount[lv] = n + 1
                }
                prevX = x; prevY = y; prevZ = z
            }
        }

        // ---- Core spokes (rotate with the orb) ----
        setIdentity(m)
        rotate(m, 1, yaw * 0.7f)
        rotate(m, 0, pitch)
        for (i in 0 until spokeCount) {
            val dx = spokeDirs[i * 3]; val dy = spokeDirs[i * 3 + 1]; val dz = spokeDirs[i * 3 + 2]
            val x = m[0] * dx + m[1] * dy + m[2] * dz
            val y = m[3] * dx + m[4] * dy + m[5] * dz
            val z = m[6] * dx + m[7] * dy + m[8] * dz
            val r0 = spokeRange[i * 2]; val r1 = spokeRange[i * 2 + 1]
            // each spoke is split into 3 pieces with gaps
            val pieces = 3
            for (p in 0 until pieces) {
                val a = r0 + (r1 - r0) * (p / pieces.toFloat())
                val b = a + (r1 - r0) / pieces * 0.65f
                val lv = depthLevel(z * b, if (p == 0) 1 else 0)
                val n = lineCount[lv]
                if (n >= maxLines) continue
                val buf = lineBuf[lv]
                buf[n * 4] = px(x * a, z * a)
                buf[n * 4 + 1] = py(y * a, z * a)
                buf[n * 4 + 2] = px(x * b, z * b)
                buf[n * 4 + 3] = py(y * b, z * b)
                lineCount[lv] = n + 1
            }
        }

        // ---- Particles (with twinkle) ----
        setIdentity(m)
        rotate(m, 1, yaw * 0.55f)
        rotate(m, 0, pitch)
        for (i in 0 until particleCount) {
            val ox = particles[i * 3]; val oy = particles[i * 3 + 1]; val oz = particles[i * 3 + 2]
            val x = m[0] * ox + m[1] * oy + m[2] * oz
            val y = m[3] * ox + m[4] * oy + m[5] * oz
            val z = m[6] * ox + m[7] * oy + m[8] * oz
            val twinkle = sin(orbTime * 2.4f + particlePhase[i])
            val boost = if (twinkle > 0.85f) 1 else if (twinkle < -0.6f) -1 else 0
            val lv = depthLevel(z, boost)
            val n = pointCount[lv]
            pointBuf[lv][n * 2] = px(x, z)
            pointBuf[lv][n * 2 + 1] = py(y, z)
            pointCount[lv] = n + 1
        }

        // ---- Draw by level: back (dim) to front (bright) ----
        for (lv in 0 until levels) {
            lineGlowPaints[lv].strokeWidth = 7f * s
            lineCorePaints[lv].strokeWidth = (1.4f + lv * 0.45f) * s
            pointPaints[lv].strokeWidth = (2.2f + lv * 0.9f) * s
            if (lineCount[lv] > 0) {
                canvas.drawLines(lineBuf[lv], 0, lineCount[lv] * 4, lineGlowPaints[lv])
                canvas.drawLines(lineBuf[lv], 0, lineCount[lv] * 4, lineCorePaints[lv])
            }
            if (pointCount[lv] > 0) {
                canvas.drawPoints(pointBuf[lv], 0, pointCount[lv] * 2, pointPaints[lv])
            }
        }

        drawCore(canvas, cx, cy, R, s)
    }

    /** Core: an intense glow, a spinning dashed ring and a pulsing central
     * dot. */
    private fun drawCore(canvas: Canvas, cx: Float, cy: Float, R: Float, s: Float) {
        val beat = 0.5f + 0.5f * sin(Math.toRadians(pulsePhase * 1.5).toFloat())
        val coreR = R * (0.3f + 0.03f * beat)
        corePaint.shader = RadialGradient(
            cx, cy, coreR,
            intArrayOf(colorWithAlpha(white, 235), colorWithAlpha(cyan, 150), colorWithAlpha(cyan, 40), colorWithAlpha(cyan, 0)),
            floatArrayOf(0f, 0.18f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreR, corePaint)

        coreRingPaint.strokeWidth = 2.6f * s
        coreRingPaint.pathEffect = DashPathEffect(floatArrayOf(14f * s, 9f * s), 0f)
        canvas.save()
        canvas.rotate(-angleB * 2f, cx, cy)
        canvas.drawCircle(cx, cy, R * 0.12f, coreRingPaint)
        canvas.restore()
        canvas.drawCircle(cx, cy, R * 0.035f * (0.8f + 0.4f * beat), coreDotPaint)
    }

    // =====================================================================
    // Rest of the HUD
    // =====================================================================

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val coreRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = cyanBright
        alpha = 200
    }
    private val coreDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = white
    }
    private val dimRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = cyanDim
    }

    private var hexGridPath: Path? = null
    private val hexGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        color = cyanDim
        alpha = 26
    }
    private val glassFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#0A2A30")
        alpha = 120
    }
    private val glassStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f
        color = cyan
        alpha = 100
    }
    private val miniBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = cyan
    }
    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = cyan
    }
    private val batteryBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = cyanDim
        alpha = 150
    }
    private val batteryFgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        strokeCap = Paint.Cap.ROUND
        color = cyan
    }
    private val batteryGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 11f
        strokeCap = Paint.Cap.ROUND
        color = cyan
        alpha = 50
    }
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = white
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        textSize = 84f
        isFakeBoldText = true
        setShadowLayer(28f, 0f, 0f, cyan)
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cyan
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        textSize = 22f
        letterSpacing = 0.18f
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8FE6F2")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        textSize = 23f
        letterSpacing = 0.1f
        isFakeBoldText = true
    }
    private val greetingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = amber
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        textSize = 26f
        letterSpacing = 0.1f
        isFakeBoldText = true
    }
    private val telemetryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8FE6F2")
        typeface = Typeface.MONOSPACE
        textSize = 20f
        letterSpacing = 0.08f
        isFakeBoldText = true
    }
    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cyan
        typeface = Typeface.MONOSPACE
        textSize = 15f
        letterSpacing = 0.3f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.4f
        color = cyan
        alpha = 215
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) hexGridPath = buildHexGridPath(w.toFloat(), h.toFloat())
    }

    private fun buildHexGridPath(w: Float, h: Float): Path {
        val path = Path()
        val r = 46f
        val hexW = sqrt(3f) * r
        val hexH = 1.5f * r
        var row = 0
        var y = -hexH
        while (y < h + hexH) {
            val xOffset = if (row % 2 == 0) 0f else hexW / 2f
            var x = -hexW + xOffset
            while (x < w + hexW) {
                for (i in 0..5) {
                    val a = Math.toRadians(60.0 * i - 30.0)
                    val hx = x + (r * cos(a)).toFloat()
                    val hy = y + (r * sin(a)).toFloat()
                    if (i == 0) path.moveTo(hx, hy) else path.lineTo(hx, hy)
                }
                path.close()
                x += hexW
            }
            y += hexH
            row++
        }
        return path
    }

    private fun drawGlassPanel(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, cut: Float) {
        val path = Path().apply {
            moveTo(left + cut, top)
            lineTo(right - cut, top)
            lineTo(right, top + cut)
            lineTo(right, bottom - cut)
            lineTo(right - cut, bottom)
            lineTo(left + cut, bottom)
            lineTo(left, bottom - cut)
            lineTo(left, top + cut)
            close()
        }
        canvas.drawPath(path, glassFillPaint)
        canvas.drawPath(path, glassStrokePaint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val s = w / 1080f
        val cx = w / 2f
        val cy = h * 0.37f
        val orbR = min(w * 0.36f, h * 0.2f)

        hexGridPath?.let { canvas.drawPath(it, hexGridPaint) }
        drawCornerBrackets(canvas, w, h)
        drawHeader(canvas, w)

        drawOrb(canvas, cx, cy, orbR, s)

        // Battery arc around the orb
        val battR = orbR * 1.2f
        val battRect = RectF(cx - battR, cy - battR, cx + battR, cy + battR)
        canvas.drawArc(battRect, -90f, 360f, false, batteryBgPaint)
        val sweep = (batteryPct / 100f) * 360f
        canvas.drawArc(battRect, -90f, sweep, false, batteryGlowPaint)
        canvas.drawArc(battRect, -90f, sweep, false, batteryFgPaint)

        val calendar = Calendar.getInstance()
        val now = calendar.time

        if (userName.isNotEmpty()) {
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            val greeting = when (hour) {
                in 5..11 -> "GOOD MORNING, $userName"
                in 12..18 -> "GOOD AFTERNOON, $userName"
                else -> "GOOD EVENING, $userName"
            }
            canvas.drawText("▸ $greeting ◂", cx, cy - battR - 50f, greetingPaint)
        }
        val battLabel = if (charging) "CHARGING · $batteryPct%" else "POWER · $batteryPct%"
        canvas.drawText(battLabel, cx, cy - battR - 18f, smallPaint)

        // Clock and date below the orb
        val clockY = cy + battR + 100f
        canvas.drawText("‹ ${timeFormat.format(now)} ›", cx, clockY, clockPaint)
        canvas.drawLine(cx - orbR * 0.5f, clockY + 20f, cx + orbR * 0.5f, clockY + 20f, dimRingPaint)
        canvas.drawText(dateFormat.format(now).uppercase(Locale.US), cx, clockY + 52f, datePaint)

        val systemTag = if (userName.isNotEmpty()) "$userName'S SYSTEM · ONLINE" else "SYSTEM ONLINE"
        canvas.drawText(systemTag, cx, clockY + 90f, smallPaint)

        drawSideTelemetry(canvas, w, clockY + 150f)
    }

    private fun drawCornerBrackets(canvas: Canvas, w: Float, h: Float) {
        val len = 34f
        val side = 26f
        val top = 70f
        val bottom = 26f
        val pulse = 0.5f + 0.5f * sin(Math.toRadians(pulsePhase.toDouble())).toFloat()
        nodePaint.alpha = (90 + 140 * pulse).toInt().coerceIn(0, 255)

        canvas.drawLine(side, top, side + len, top, cornerPaint)
        canvas.drawLine(side, top, side, top + len, cornerPaint)
        canvas.drawCircle(side, top, 3.2f, nodePaint)
        canvas.drawLine(w - side, top, w - side - len, top, cornerPaint)
        canvas.drawLine(w - side, top, w - side, top + len, cornerPaint)
        canvas.drawCircle(w - side, top, 3.2f, nodePaint)
        canvas.drawLine(side, h - bottom, side + len, h - bottom, cornerPaint)
        canvas.drawLine(side, h - bottom, side, h - bottom - len, cornerPaint)
        canvas.drawCircle(side, h - bottom, 3.2f, nodePaint)
        canvas.drawLine(w - side, h - bottom, w - side - len, h - bottom, cornerPaint)
        canvas.drawLine(w - side, h - bottom, w - side, h - bottom - len, cornerPaint)
        canvas.drawCircle(w - side, h - bottom, 3.2f, nodePaint)
    }

    private fun drawHeader(canvas: Canvas, w: Float) {
        drawGlassPanel(canvas, w / 2f - 118f, 92f, w / 2f + 118f, 138f, 10f)
        canvas.drawText("◢ J.O.R.D.A.N — V4.0 ◣", w / 2f, 120f, headerPaint)
        canvas.drawLine(w / 2f - 70f, 132f, w / 2f + 70f, 132f, dimRingPaint)
    }

    private fun colorWithAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun drawSideTelemetry(canvas: Canvas, w: Float, startY: Float) {
        val leftX = 30f
        val rightX = w - 30f
        val panelW = 158f

        drawGlassPanel(canvas, leftX - 14f, startY - 24f, leftX - 14f + panelW, startY + 76f, 8f)
        drawGlassPanel(canvas, rightX + 14f - panelW, startY - 24f, rightX + 14f, startY + 76f, 8f)

        telemetryPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("ROT ${angleA.toInt()}°", leftX, startY, telemetryPaint)
        canvas.drawText("PWR ${batteryPct}%", leftX, startY + 30f, telemetryPaint)
        canvas.drawText("SYS OK", leftX, startY + 60f, telemetryPaint)
        drawMiniBars(canvas, leftX, startY + 80f, pulsePhase)

        telemetryPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("AX ${angleB.toInt()}°", rightX, startY, telemetryPaint)
        canvas.drawText("CORE", rightX, startY + 30f, telemetryPaint)
        canvas.drawText("v4.0", rightX, startY + 60f, telemetryPaint)
        drawMiniBars(canvas, rightX - 64f, startY + 80f, pulsePhase * 1.4f)
    }

    private fun drawMiniBars(canvas: Canvas, x: Float, y: Float, phase: Float) {
        for (i in 0 until 6) {
            val localPhase = Math.toRadians((phase + i * 55f).toDouble())
            val level = (0.35f + 0.65f * ((sin(localPhase).toFloat() + 1f) / 2f)).coerceIn(0.12f, 1f)
            val barHeight = 20f * level
            val bx = x + i * 10.5f
            miniBarPaint.alpha = (110 + 120 * level).toInt().coerceIn(0, 255)
            canvas.drawRect(bx, y - barHeight, bx + 6f, y, miniBarPaint)
        }
    }
}
