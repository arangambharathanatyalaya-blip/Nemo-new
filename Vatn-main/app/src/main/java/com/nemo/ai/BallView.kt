
package com.nemo.ai

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

class BallView(ctx: Context) : View(ctx) {

    private val density = ctx.resources.displayMetrics.density

    var tint: Int = 0xFF4F7CFF.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var tint2: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    var glow: Float = 0.7f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var pattern: String = "hex:none"
        set(value) {
            field = value
            val parts = value.lowercase().split(":", limit = 2)
            basePattern = parts.getOrNull(0) ?: "hex"
            effect = parts.getOrNull(1) ?: "none"
            invalidate()
        }

    var state: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    private var basePattern = "hex"
    private var effect = "none"

    private val spherePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }

    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = 0x70FFFFFF
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x99FFFFFF.toInt()
    }

    private val path = Path()

    private val dualColours = IntArray(4)
    private val singleColours = IntArray(3)

    private val dualPositions = floatArrayOf(0f, 0.35f, 0.7f, 1f)
    private val singlePositions = floatArrayOf(0f, 0.45f, 1f)

    private val hsv = floatArrayOf(0f, 0.85f, 1f)

    private val hexRadius = 0.30f
    private val hexDx = hexRadius * 1.7320508f
    private val hexDy = hexRadius * 1.5f

    private val hexAngles = FloatArray(6) { index ->
        Math.toRadians(60.0 * index + 30.0).toFloat()
    }

    private val hexCos = FloatArray(6) { cos(hexAngles[it]) }
    private val hexSin = FloatArray(6) { sin(hexAngles[it]) }

    private fun mixColor(a: Int, b: Int, amount: Float): Int {
        val f = amount.coerceIn(0f, 1f)
        val inv = 1f - f

        return Color.rgb(
            (Color.red(a) * inv + Color.red(b) * f).toInt(),
            (Color.green(a) * inv + Color.green(b) * f).toInt(),
            (Color.blue(a) * inv + Color.blue(b) * f).toInt()
        )
    }

    private fun rainbowColor(time: Float, offset: Float = 0f): Int {
        hsv[0] = ((time * 65f + offset) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        if (w <= 0f) return

        val time = SystemClock.uptimeMillis() / 1000f

        val cx = w * 0.5f
        val movement = sin(time * 1.6f) * 4f * density
        val cy = w * 0.5f + movement

        val pulseSpeed = if (state == 3) 12f else 5f

        val pulse = when {
            effect == "pulse" ->
                1f + 0.10f * sin(time * pulseSpeed)

            state == 1 || state == 3 ->
                1f + 0.07f * sin(
                    time * if (state == 3) 12f else 6f
                )

            else -> 1f
        }

        val radius = w * 0.36f * pulse

        var colour1 = tint
        var colour2 = tint2

        when (effect) {
            "rainbow" -> {
                colour1 = rainbowColor(time)
                colour2 = rainbowColor(time, 130f)
            }

            "aurora" -> {
                val wave = (sin(time * 1.8f) + 1f) * 0.5f

                colour1 = mixColor(
                    tint,
                    0xFF22D3EE.toInt(),
                    wave
                )

                colour2 = mixColor(
                    if (tint2 != 0) tint2 else 0xFF9B6BFF.toInt(),
                    0xFF10B981.toInt(),
                    1f - wave
                )
            }
        }

        // Outer glow
        val glowAmount = if (effect == "pulse") {
            glow * (0.65f + 0.35f * sin(time * pulseSpeed))
        } else {
            glow
        }.coerceIn(0f, 1f)

        if (glowAmount > 0.01f) {
            val alpha = (180f * glowAmount).toInt()

            glowPaint.shader = RadialGradient(
                cx,
                cy,
                radius * 1.4f,
                intArrayOf(
                    Color.argb(
                        alpha,
                        Color.red(colour1),
                        Color.green(colour1),
                        Color.blue(colour1)
                    ),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )

            canvas.drawCircle(
                cx,
                cy,
                radius * 1.4f,
                glowPaint
            )
        }

        // Main glossy sphere
        val dual = colour2 != 0

        if (dual) {
            dualColours[0] = mixColor(colour1, Color.WHITE, 0.55f)
            dualColours[1] = colour1
            dualColours[2] = colour2
            dualColours[3] = mixColor(colour2, Color.BLACK, 0.5f)

            spherePaint.shader = RadialGradient(
                cx - radius * 0.35f,
                cy - radius * 0.4f,
                radius * 1.6f,
                dualColours,
                dualPositions,
                Shader.TileMode.CLAMP
            )
        } else {
            singleColours[0] = mixColor(colour1, Color.WHITE, 0.55f)
            singleColours[1] = colour1
            singleColours[2] = mixColor(colour1, Color.BLACK, 0.65f)

            spherePaint.shader = RadialGradient(
                cx - radius * 0.35f,
                cy - radius * 0.4f,
                radius * 1.6f,
                singleColours,
                singlePositions,
                Shader.TileMode.CLAMP
            )
        }

        canvas.drawCircle(cx, cy, radius, spherePaint)

        // Surface pattern
        if (basePattern != "plain") {
            canvas.save()
            canvas.clipRect(
                cx - radius,
                cy - radius,
                cx + radius,
                cy + radius
            )

            canvas.clipPath(
                Path().apply {
                    addCircle(cx, cy, radius, Path.Direction.CW)
                }
            )

            val speed = if (state == 2) 0.9f else 0.12f
            val shift = (time * speed) % hexDx

            // Fewer pattern cells = less work per frame.
            for (row in -3..3) {
                for (col in -4..4) {

                    val ox = col * hexDx +
                        (if ((row and 1) == 1) hexDx * 0.5f else 0f) +
                        shift

                    val oy = row * hexDy

                    if (abs(ox) > 1.45f || abs(oy) > 1.45f) {
                        continue
                    }

                    if (basePattern == "dots") {
                        val x = cx + radius * cos(oy) * sin(ox)
                        val y = cy + radius * sin(oy)

                        canvas.drawCircle(
                            x,
                            y,
                            maxOf(1f, radius * 0.045f),
                            dotPaint
                        )

                        continue
                    }

                    path.reset()
                    var valid = true

                    for (k in 0 until 6) {
                        val vx = ox + hexRadius * hexCos[k]
                        val vy = oy + hexRadius * hexSin[k]

                        if (abs(vx) > 1.45f || abs(vy) > 1.45f) {
                            valid = false
                            break
                        }

                        val x = cx + radius * cos(vy) * sin(vx)
                        val y = cy + radius * sin(vy)

                        if (k == 0) {
                            path.moveTo(x, y)
                        } else {
                            path.lineTo(x, y)
                        }
                    }

                    if (valid) {
                        path.close()
                        canvas.drawPath(path, linePaint)
                    }
                }
            }

            canvas.restore()
        }

        // Glossy highlight
        highlightPaint.shader = RadialGradient(
            cx - radius * 0.4f,
            cy - radius * 0.5f,
            radius * 0.5f,
            intArrayOf(
                0xB0FFFFFF.toInt(),
                Color.TRANSPARENT
            ),
            null,
            Shader.TileMode.CLAMP
        )

        canvas.drawCircle(
            cx - radius * 0.4f,
            cy - radius * 0.5f,
            radius * 0.5f,
            highlightPaint
        )

        // Animate only when an effect or active state needs it.
        if (effect != "none" || state != 0) {
            postInvalidateOnAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        spherePaint.shader = null
        glowPaint.shader = null
        highlightPaint.shader = null
        super.onDetachedFromWindow()
    }
}
