
package com.nemo.ai

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

/**
 * Nemo animated floating orb.
 *
 * Supported patterns:
 * hex, dots, plain
 *
 * Supported effects:
 * none, rainbow, pulse, aurora
 *
 * Pattern and effect are stored together:
 * "hex:rainbow"
 */

class BallView(ctx: Context) : View(ctx) {

    var tint: Int = 0xFF4F7CFF.toInt()
    var tint2: Int = 0
    var glow: Float = 0.7f

    // Example: hex:rainbow
    var pattern: String = "hex:none"

    var state: Int = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * ctx.resources.displayMetrics.density
        color = 0x70FFFFFF
    }

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x99FFFFFF.toInt()
    }

    private val path = Path()

    private fun mixColor(a: Int, b: Int, amount: Float): Int {
        val f = amount.coerceIn(0f, 1f)

        return Color.rgb(
            (Color.red(a) * (1f - f) + Color.red(b) * f).toInt(),
            (Color.green(a) * (1f - f) + Color.green(b) * f).toInt(),
            (Color.blue(a) * (1f - f) + Color.blue(b) * f).toInt()
        )
    }

    private fun rainbowColor(time: Float, offset: Float = 0f): Int {
        val hsv = floatArrayOf(
            ((time * 65f + offset) % 360f + 360f) % 360f,
            0.85f,
            1f
        )
        return Color.HSVToColor(hsv)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val density = resources.displayMetrics.density
        val time = SystemClock.uptimeMillis() / 1000f

        val parts = pattern.split(":")
        val basePattern = parts.getOrNull(0) ?: "hex"
        val effect = parts.getOrNull(1) ?: "none"

        val w = width.toFloat()
        if (w <= 0f) return

        val cx = w / 2f

        val movement = sin(time * 1.6f) * 4f * density
        val cy = w / 2f + movement

        val pulseSpeed = if (state == 3) 12f else 5f

        val pulse = when (effect) {
            "pulse" -> 1f + 0.10f * sin(time * pulseSpeed)
            else -> if (state == 1 || state == 3) {
                1f + 0.07f * sin(
                    time * if (state == 3) 12f else 6f
                )
            } else {
                1f
            }
        }

        val radius = w / 2f * 0.72f * pulse

        var colour1 = tint
        var colour2 = tint2

        when (effect) {
            "rainbow" -> {
                colour1 = rainbowColor(time)
                colour2 = rainbowColor(time, 130f)
            }

            "aurora" -> {
                val wave = (sin(time * 1.8f) + 1f) / 2f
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
        val glowAmount = when (effect) {
            "pulse" -> {
                (glow * (0.65f + 0.35f * sin(time * pulseSpeed)))
                    .coerceIn(0f, 1f)
            }
            else -> glow.coerceIn(0f, 1f)
        }

        val glowAlpha = (180f * glowAmount).toInt()
            .coerceIn(0, 255)

        if (glowAlpha > 0) {
            paint.shader = RadialGradient(
                cx,
                cy,
                radius * 1.4f,
                intArrayOf(
                    Color.argb(
                        glowAlpha,
                        Color.red(colour1),
                        Color.green(colour1),
                        Color.blue(colour1)
                    ),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )

            canvas.drawCircle(cx, cy, radius * 1.4f, paint)
        }

        // Main glossy sphere
        val dual = colour2 != 0

        val colours = if (dual) {
            intArrayOf(
                mixColor(colour1, Color.WHITE, 0.55f),
                colour1,
                colour2,
                mixColor(colour2, Color.BLACK, 0.5f)
            )
        } else {
            intArrayOf(
                mixColor(colour1, Color.WHITE, 0.55f),
                colour1,
                mixColor(colour1, Color.BLACK, 0.65f)
            )
        }

        val positions = if (dual) {
            floatArrayOf(0f, 0.35f, 0.7f, 1f)
        } else {
            floatArrayOf(0f, 0.45f, 1f)
        }

        paint.shader = RadialGradient(
            cx - radius * 0.35f,
            cy - radius * 0.4f,
            radius * 1.6f,
            colours,
            positions,
            Shader.TileMode.CLAMP
        )

        canvas.drawCircle(cx, cy, radius, paint)

        // Surface pattern
        if (basePattern != "plain") {
            canvas.save()

            val clip = Path().apply {
                addCircle(cx, cy, radius, Path.Direction.CW)
            }
            canvas.clipPath(clip)

            val hexRadius = 0.30f
            val dx = hexRadius * 1.7320508f
            val dy = hexRadius * 1.5f

            val speed = if (state == 2) 0.9f else 0.12f
            val shift = (time * speed) % dx

            for (row in -4..4) {
                for (col in -5..5) {

                    val ox = col * dx +
                        (if ((row and 1) == 1) dx / 2f else 0f) +
                        shift

                    val oy = row * dy

                    if (basePattern == "dots") {
                        if (abs(ox) < 1.45f && abs(oy) < 1.45f) {
                            val x = cx + radius * cos(oy) * sin(ox)
                            val y = cy + radius * sin(oy)

                            canvas.drawCircle(
                                x,
                                y,
                                maxOf(1f, radius * 0.045f),
                                dot
                            )
                        }
                        continue
                    }

                    path.reset()
                    var valid = true

                    for (k in 0..5) {
                        val angle = Math.toRadians(
                            60.0 * k + 30.0
                        ).toFloat()

                        val vx = ox + hexRadius * cos(angle)
                        val vy = oy + hexRadius * sin(angle)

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
                        canvas.drawPath(path, line)
                    }
                }
            }

            canvas.restore()
        }

        // Glossy highlight
        paint.shader = RadialGradient(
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
            paint
        )

        // Keep animated effects running.
        if (effect != "none" || state != 0) {
            postInvalidateOnAnimation()
        }
    }
}
