
package com.nemo.ai

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

/**
 * Nemo 4.0 animated orb.
 *
 * Pattern format:
 *   hex
 *   dots
 *   plain
 *   hex|rainbow
 *   dots|aurora
 *   plain|pulse
 *
 * Existing OverlayService can continue assigning:
 * tint, tint2, glow and pattern.
 */
class BallView(ctx: Context) : View(ctx) {

    var tint: Int = 0xFF4F7CFF.toInt()
    var tint2: Int = 0
    var glow: Float = 0.7f
    var pattern: String = "hex"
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
            (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt()
        )
    }

    private fun rainbowColor(time: Float, offset: Float = 0f): Int {
        val hsv = floatArrayOf(
            ((time * 55f + offset) % 360f + 360f) % 360f,
            0.82f,
            1f
        )
        return Color.HSVToColor(hsv)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val density = resources.displayMetrics.density
        val time = SystemClock.uptimeMillis() / 1000f

        val parts = pattern.split("|")
        val basePattern = parts.getOrNull(0)
            ?.lowercase()
            ?.takeIf { it in listOf("hex", "dots", "plain") }
            ?: "hex"

        val effect = parts.getOrNull(1)?.lowercase() ?: "none"

        val widthF = width.toFloat()
        val cx = widthF / 2f
        val cy = widthF / 2f + sin(time * 1.6f) * 4f * density

        val pulse = when (effect) {
            "pulse" -> 1f + 0.09f * sin(time * 3.5f)
            else -> if (state == 1 || state == 3) {
                1f + 0.07f * sin(
                    time * if (state == 3) 12f else 6f
                )
            } else 1f
        }

        val radius = widthF / 2f * 0.72f * pulse

        var primary = tint
        var secondary = tint2

        when (effect) {
            "rainbow" -> {
                primary = rainbowColor(time)
                secondary = rainbowColor(time, 150f)
            }

            "aurora" -> {
                primary = rainbowColor(time * 0.7f, 120f)
                secondary = rainbowColor(time * 0.7f, 230f)
            }
        }

        // Glow
        val glowAmount = when (effect) {
            "pulse" -> glow * (0.65f + 0.35f * abs(sin(time * 3f)))
            "rainbow", "aurora" ->
                glow * (0.8f + 0.2f * abs(sin(time * 2f)))
            else -> glow
        }.coerceIn(0f, 1f)

        val glowAlpha = (170f * glowAmount).toInt()

        if (glowAlpha > 0) {
            paint.shader = RadialGradient(
                cx,
                cy,
                radius * 1.5f,
                intArrayOf(
                    Color.argb(
                        glowAlpha,
                        Color.red(primary),
                        Color.green(primary),
                        Color.blue(primary)
                    ),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius * 1.5f, paint)
        }

        // Main glossy sphere
        val dual = secondary != 0

        val colours = if (dual) {
            intArrayOf(
                mixColor(primary, Color.WHITE, 0.55f),
                primary,
                secondary,
                mixColor(secondary, Color.BLACK, 0.5f)
            )
        } else {
            intArrayOf(
                mixColor(primary, Color.WHITE, 0.55f),
                primary,
                mixColor(primary, Color.BLACK, 0.65f)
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

            line.color = when (effect) {
                "rainbow", "aurora" -> 0xA0FFFFFF.toInt()
                else -> 0x70FFFFFF
            }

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
                                radius * 0.06f * cos(ox) * cos(oy) + 1f,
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

        // Continue animation
        postInvalidateOnAnimation()
    }
}
