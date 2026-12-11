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
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * "Glass phone" style app selector: a full ring of apps around a central
 * core, over a translucent panel with a soft blue backlight. Original design
 * inspired by general concepts (fluid circular layout, pop-up windows that
 * respond to touch, and prediction of the app you are about to use).
 *
 * - Dragging with a finger rotates the ring, with inertia and a magnetic
 *   "snap" on release so an exact app always ends up at the top.
 * - The top app is the selected one: the central core shows its pop-up
 *   window (large icon + name). Tapping the core, or the selected icon,
 *   opens it.
 * - Tapping another app in the ring spins it to the top.
 * - Long-pressing adds/removes a favorite.
 * - With many apps the ring works as an infinite list: the "seam" where the
 *   apps change sits at the bottom, faded out, and is never seen.
 */
class CircularAppDial @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val cyan = Color.parseColor("#4DF2FF")
    private val cyanDim = Color.parseColor("#1C6E78")
    private val blueLight = Color.parseColor("#2F8CFF")
    private val amber = Color.parseColor("#FFB347")

    private var apps: List<AppInfo> = emptyList()
    private var rotationDeg = 0f
    private var pendingFocus = 0

    var onAppTap: (AppInfo) -> Unit = {}
    var onAppLongPress: (AppInfo) -> Unit = {}

    private val density = context.resources.displayMetrics.density
    private val iconRadiusPx = 27f * density
    private val selectedIconRadiusPx = iconRadiusPx * 1.3f
    private val arcPerIconPx = iconRadiusPx * 2f + 12f * density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    // ---- Estado tactil ----
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var angularVelocity = 0f
    private var lastMoveTime = 0L
    private var longPressFired = false

    // ---- Animaciones ----
    private val handler = Handler(Looper.getMainLooper())
    private var flinging = false
    private var snapping = false
    private var snapTarget = 0f
    private var animPhase = 0f
    private var popProgress = 1f
    private var lastSelectedIndex = -1
    private var ambientRunning = false

    private val flingTick = object : Runnable {
        override fun run() {
            if (!flinging) return
            rotationDeg += angularVelocity
            angularVelocity *= 0.92f
            invalidate()
            if (abs(angularVelocity) > 0.4f) {
                handler.postDelayed(this, 16L)
            } else {
                flinging = false
                startSnap()
            }
        }
    }

    private val snapTick = object : Runnable {
        override fun run() {
            if (!snapping) return
            val diff = snapTarget - rotationDeg
            if (abs(diff) < 0.15f) {
                rotationDeg = snapTarget
                snapping = false
            } else {
                rotationDeg += diff * 0.24f
                handler.postDelayed(this, 16L)
            }
            invalidate()
        }
    }

    // Soft ambient animation of the core (spinning rings and pop-up window).
    // Only runs while the selector is visible on screen.
    private val ambientTick = object : Runnable {
        override fun run() {
            if (!ambientRunning) return
            if (!isShown) {
                ambientRunning = false
                return
            }
            animPhase = (animPhase + 1.6f) % 360f
            if (popProgress < 1f) popProgress = (popProgress + 0.09f).coerceAtMost(1f)
            invalidate()
            handler.postDelayed(this, 33L)
        }
    }

    private val longPressRunnable = Runnable {
        val target = hitTest(downX, downY)
        if (target != null) {
            longPressFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onAppLongPress(target.app)
        }
    }

    // ---- Pinturas ----
    private val backlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        color = cyanDim
        alpha = 150
    }
    private val slotTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.4f * density
        color = cyan
        alpha = 110
    }
    private val iconBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#0C1A24")
    }
    private val iconFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * density
        color = cyanDim
    }
    private val selectedFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        color = cyan
    }
    private val selectedGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = cyan
        alpha = 60
    }
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = cyan
    }
    private val hubFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#081620")
        alpha = 200
    }
    private val hubStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        color = cyan
        alpha = 160
    }
    private val hubDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        color = cyan
        alpha = 120
        pathEffect = DashPathEffect(floatArrayOf(10f * density, 7f * density), 0f)
    }
    private val hubArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
        color = amber
        alpha = 200
    }
    private val nameTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = amber
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        textSize = 16f * density
        isFakeBoldText = true
    }
    private val hintTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cyan
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        textSize = 10.5f * density
        letterSpacing = 0.18f
    }
    private val counterTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cyanDim
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        textSize = 10.5f * density
        letterSpacing = 0.12f
    }
    private val emptyStatePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cyanDim
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        textSize = 15f * density
    }

    /**
     * Sets the app list. focusIndex = the app that should sit at the top when
     * shown (the "predicted" one or the best search result).
     */
    fun setApps(newApps: List<AppInfo>, focusIndex: Int = 0) {
        apps = newApps
        flinging = false
        snapping = false
        pendingFocus = if (apps.isEmpty()) 0 else focusIndex.coerceIn(0, apps.size - 1)
        rotationDeg = -pendingFocus * layoutStepDeg()
        lastSelectedIndex = -1
        popProgress = 0f
        startAmbient()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // When the keyboard shows/hides, the ring size and the spacing between
        // apps change: realign so the same app stays at the top.
        val focus = if (lastSelectedIndex >= 0) lastSelectedIndex else pendingFocus
        flinging = false
        snapping = false
        rotationDeg = -focus * layoutStepDeg()
        invalidate()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (isShown) startAmbient()
    }

    override fun onDetachedFromWindow() {
        ambientRunning = false
        handler.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }

    private fun startAmbient() {
        if (ambientRunning || !isShown) return
        ambientRunning = true
        handler.post(ambientTick)
    }

    // ---------- Geometria ----------

    private fun centerX() = width / 2f
    private fun centerY() = height * 0.5f

    /** Radius of the app ring, fit to the available space (which shrinks when
     * the keyboard appears, thanks to adjustResize). */
    private fun ringRadius(): Float {
        val avail = min(width / 2f, height / 2f) - selectedIconRadiusPx - 10f * density
        return avail.coerceAtLeast(70f * density)
    }

    /** How many positions fit in the ring at full size. */
    private fun slotCount(radius: Float): Int {
        val fit = floor((2.0 * Math.PI * radius) / arcPerIconPx).toInt()
        return fit.coerceIn(6, 18)
    }

    /** Degrees between positions. With few apps they spread across the whole
     * circle; with many, all positions that fit are used. */
    private fun layoutStepDeg(): Float {
        if (width == 0 || height == 0) return 30f
        val slots = slotCount(ringRadius())
        val n = if (apps.size in 1..slots) apps.size else slots
        return 360f / n.coerceAtLeast(1)
    }

    private fun floorMod(a: Int, n: Int): Int {
        val r = a % n
        return if (r < 0) r + n else r
    }

    private class Slot(
        val k: Int,
        val appIndex: Int,
        val app: AppInfo,
        val x: Float,
        val y: Float,
        val angleFromTop: Float,
        val alpha: Float
    )

    /** Computes the visible ring positions, without repeating apps. */
    private fun visibleSlots(): List<Slot> {
        val count = apps.size
        if (count == 0) return emptyList()
        val cx = centerX()
        val cy = centerY()
        val radius = ringRadius()
        val step = layoutStepDeg()
        val slots = Math.round(360f / step).coerceAtLeast(1)
        val kCenter = Math.round(-rotationDeg / step)
        val half = slots / 2
        val infinite = count > slots

        val result = ArrayList<Slot>(slots + 1)
        val used = HashSet<Int>()
        // From the center outward, so the top copy always wins.
        val order = ArrayList<Int>()
        order.add(0)
        for (m in 1..half + 1) {
            order.add(-m)
            order.add(m)
        }
        for (dk in order) {
            val k = kCenter + dk
            val appIndex = floorMod(k, count)
            val angleDeg = -90f + k * step + rotationDeg
            val fromTop = ((angleDeg + 90f) % 360f + 540f) % 360f - 180f
            // Faded near the bottom "seam" (infinite mode only) so the app
            // changeover is never noticeable.
            val alpha = if (infinite) {
                ((180f - abs(fromTop)) / (step * 1.4f)).coerceIn(0f, 1f)
            } else 1f
            if (alpha <= 0.02f) continue
            if (!used.add(appIndex)) continue
            val rad = Math.toRadians(angleDeg.toDouble())
            result.add(
                Slot(
                    k, appIndex, apps[appIndex],
                    cx + radius * cos(rad).toFloat(),
                    cy + radius * sin(rad).toFloat(),
                    fromTop, alpha
                )
            )
        }
        return result
    }

    private fun selectedSlot(slots: List<Slot>): Slot? =
        slots.minByOrNull { abs(it.angleFromTop) }

    private fun hubRadius(): Float =
        (ringRadius() - selectedIconRadiusPx - 16f * density).coerceAtLeast(40f * density)

    private fun isInHub(x: Float, y: Float): Boolean =
        hypot((x - centerX()).toDouble(), (y - centerY()).toDouble()) <= hubRadius()

    private fun hitTest(x: Float, y: Float): Slot? {
        val slots = visibleSlots()
        if (isInHub(x, y)) return selectedSlot(slots)
        return slots
            .filter { it.alpha > 0.4f }
            .firstOrNull { hypot((x - it.x).toDouble(), (y - it.y).toDouble()) <= selectedIconRadiusPx }
    }

    // ---------- Interaccion ----------

    private fun startSnap() {
        if (apps.isEmpty()) return
        val step = layoutStepDeg()
        snapTarget = Math.round(rotationDeg / step) * step
        snapping = true
        handler.removeCallbacks(snapTick)
        handler.post(snapTick)
    }

    /** Spins the ring (shortest way) so position k ends up at the top. */
    private fun rotateToSlot(k: Int) {
        val step = layoutStepDeg()
        snapTarget = -k * step
        snapping = true
        handler.removeCallbacks(snapTick)
        handler.post(snapTick)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val cx = centerX()
        val cy = centerY()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                flinging = false
                snapping = false
                longPressFired = false
                handler.removeCallbacks(flingTick)
                handler.removeCallbacks(snapTick)
                downX = event.x; downY = event.y
                lastX = event.x; lastY = event.y
                dragging = true
                angularVelocity = 0f
                lastMoveTime = System.currentTimeMillis()
                handler.postDelayed(longPressRunnable, 450L)
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val moved = hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()).toFloat()
                if (moved > touchSlop) handler.removeCallbacks(longPressRunnable)
                if (dragging && !longPressFired && moved > touchSlop) {
                    val prevAngle = atan2((lastY - cy).toDouble(), (lastX - cx).toDouble())
                    val curAngle = atan2((event.y - cy).toDouble(), (event.x - cx).toDouble())
                    var deltaDeg = Math.toDegrees(curAngle - prevAngle).toFloat()
                    if (deltaDeg > 180f) deltaDeg -= 360f
                    if (deltaDeg < -180f) deltaDeg += 360f
                    rotationDeg += deltaDeg
                    val now = System.currentTimeMillis()
                    val dt = (now - lastMoveTime).coerceAtLeast(1L)
                    angularVelocity = deltaDeg * (16f / dt)
                    lastMoveTime = now
                    invalidate()
                }
                lastX = event.x; lastY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                val moved = hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()).toFloat()
                if (!longPressFired && event.actionMasked == MotionEvent.ACTION_UP) {
                    if (moved <= touchSlop) {
                        handleTap(event.x, event.y)
                    } else if (abs(angularVelocity) > 0.6f) {
                        flinging = true
                        handler.post(flingTick)
                    } else {
                        startSnap()
                    }
                } else if (!longPressFired) {
                    startSnap()
                }
                dragging = false
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        val slots = visibleSlots()
        val selected = selectedSlot(slots) ?: return
        if (isInHub(x, y)) {
            onAppTap(selected.app)
            return
        }
        val hit = hitTest(x, y) ?: return
        if (hit.k == selected.k) {
            onAppTap(hit.app)
        } else {
            rotateToSlot(hit.k)
        }
    }

    // ---------- Dibujo ----------

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val cx = centerX()
        val cy = centerY()
        val radius = ringRadius()
        val hubR = hubRadius()

        drawBacklight(canvas, cx, cy, radius)

        // Ring track
        canvas.drawCircle(cx, cy, radius, trackPaint)
        canvas.drawCircle(cx, cy, radius + selectedIconRadiusPx + 4f * density, trackPaint)

        if (apps.isEmpty()) {
            drawHub(canvas, cx, cy, hubR, null, 0, 0)
            canvas.drawText("NO RESULTS", cx, cy + 5f * density, emptyStatePaint)
            return
        }

        val slots = visibleSlots()
        val selected = selectedSlot(slots)

        if (selected != null && selected.appIndex != lastSelectedIndex) {
            if (lastSelectedIndex != -1) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            lastSelectedIndex = selected.appIndex
            popProgress = 0f
            startAmbient()
        }

        // Ticks between positions, on the outer edge; they rotate with the ring
        val step = layoutStepDeg()
        val n = Math.round(360f / step)
        val r1 = radius + selectedIconRadiusPx - 2f * density
        val r2 = radius + selectedIconRadiusPx + 4f * density
        for (i in 0 until n) {
            val a = Math.toRadians((-90f + i * step + rotationDeg + step / 2f).toDouble())
            canvas.drawLine(
                cx + r1 * cos(a).toFloat(), cy + r1 * sin(a).toFloat(),
                cx + r2 * cos(a).toFloat(), cy + r2 * sin(a).toFloat(),
                slotTickPaint
            )
        }

        // Light beam linking the core to the selected app
        if (selected != null) {
            val pulse = 0.5f + 0.5f * sin(Math.toRadians(animPhase * 3.0)).toFloat()
            beamPaint.alpha = (90 + 120 * pulse).toInt()
            val dx = selected.x - cx
            val dy = selected.y - cy
            val d = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
            canvas.drawLine(
                cx + dx / d * hubR, cy + dy / d * hubR,
                selected.x - dx / d * selectedIconRadiusPx, selected.y - dy / d * selectedIconRadiusPx,
                beamPaint
            )
        }

        // Icons: others first, the selected one on top
        for (slot in slots) {
            if (slot === selected) continue
            drawIcon(canvas, slot, iconRadiusPx, false)
        }
        if (selected != null) {
            val scale = 1f + 0.12f * overshoot(popProgress)
            drawIcon(canvas, selected, selectedIconRadiusPx * scale, true)
        }

        drawHub(canvas, cx, cy, hubR, selected, selected?.appIndex ?: 0, apps.size)
    }

    /** 0 -> up -> 0: a small "bounce" for the appearance animations. */
    private fun overshoot(t: Float): Float = sin(t * Math.PI).toFloat()

    /** Soft blue backlight behind the ring: keeps the transparent glass look
     * while making the apps stand out. */
    private fun drawBacklight(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val r = radius + selectedIconRadiusPx * 2.2f
        backlightPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                colorWithAlpha(blueLight, 70),
                colorWithAlpha(blueLight, 38),
                colorWithAlpha(cyan, 22),
                colorWithAlpha(blueLight, 0)
            ),
            floatArrayOf(0f, 0.55f, 0.8f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, backlightPaint)
    }

    private fun drawIcon(canvas: Canvas, slot: Slot, iconR: Float, isSelected: Boolean) {
        val a = (slot.alpha * 255).toInt().coerceIn(0, 255)
        if (isSelected) {
            selectedGlowPaint.alpha = (60 * slot.alpha).toInt()
            canvas.drawCircle(slot.x, slot.y, iconR + 10f * density, selectedGlowPaint)
        }
        iconBgPaint.alpha = (220 * slot.alpha).toInt()
        canvas.drawCircle(slot.x, slot.y, iconR - 1.5f * density, iconBgPaint)

        val inset = iconR * 0.26f
        val size = (iconR * 2 - inset * 2).toInt().coerceAtLeast(1)
        val left = (slot.x - iconR + inset).toInt()
        val top = (slot.y - iconR + inset).toInt()
        val icon = slot.app.icon
        icon.setBounds(left, top, left + size, top + size)
        icon.alpha = a
        icon.draw(canvas)
        icon.alpha = 255

        val frame = if (isSelected) selectedFramePaint else iconFramePaint
        frame.alpha = a
        canvas.drawCircle(slot.x, slot.y, iconR, frame)
    }

    /** Central core: pop-up window of the selected app, with a spinning dashed
     * ring and an arc that indicates the position in the list. */
    private fun drawHub(
        canvas: Canvas, cx: Float, cy: Float, hubR: Float,
        selected: Slot?, index: Int, total: Int
    ) {
        canvas.drawCircle(cx, cy, hubR, hubFillPaint)
        canvas.drawCircle(cx, cy, hubR, hubStrokePaint)

        canvas.save()
        canvas.rotate(animPhase, cx, cy)
        canvas.drawCircle(cx, cy, hubR - 8f * density, hubDashPaint)
        canvas.restore()

        // Amber arc: how far along you are in the full list
        if (total > 0) {
            val inner = hubR - 16f * density
            val rect = RectF(cx - inner, cy - inner, cx + inner, cy + inner)
            canvas.drawArc(rect, -90f, 360f * (index + 1) / total, false, hubArcPaint)
        }

        if (selected == null) return

        // Pop-up window: appears with a small "pop" when the app changes
        val t = popProgress
        val scale = 0.82f + 0.18f * t + 0.06f * overshoot(t)
        val alpha = (255 * t).toInt().coerceIn(0, 255)

        canvas.save()
        canvas.scale(scale, scale, cx, cy)

        val bigIcon = (hubR * 0.62f).toInt().coerceAtLeast(1)
        val iconTop = (cy - hubR * 0.58f).toInt()
        val iconLeft = (cx - bigIcon / 2f).toInt()
        val icon = selected.app.icon
        icon.setBounds(iconLeft, iconTop, iconLeft + bigIcon, iconTop + bigIcon)
        icon.alpha = alpha
        icon.draw(canvas)
        icon.alpha = 255

        // Name, shrinking the size so it fits inside the core
        var label = selected.app.label
        nameTextPaint.textSize = 16f * density
        val maxWidth = hubR * 1.55f
        while (nameTextPaint.measureText(label) > maxWidth && nameTextPaint.textSize > 11f * density) {
            nameTextPaint.textSize -= 0.5f * density
        }
        if (nameTextPaint.measureText(label) > maxWidth) {
            while (label.length > 3 && nameTextPaint.measureText("$label…") > maxWidth) {
                label = label.dropLast(1)
            }
            label = "$label…"
        }
        nameTextPaint.alpha = alpha
        val nameY = cy + hubR * 0.26f
        canvas.drawText(label, cx, nameY, nameTextPaint)

        hintTextPaint.alpha = (alpha * 0.85f).toInt()
        canvas.drawText("TAP TO OPEN", cx, nameY + 18f * density, hintTextPaint)

        counterTextPaint.alpha = alpha
        canvas.drawText("%02d / %02d".format(index + 1, total), cx, nameY + 33f * density, counterTextPaint)

        canvas.restore()
    }

    private fun colorWithAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha shl 24)
}
