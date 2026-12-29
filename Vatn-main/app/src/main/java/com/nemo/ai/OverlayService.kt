
package com.nemo.ai

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.*

class QuickActivity : Activity() {

    private val dp: Float
        get() = resources.displayMetrics.density

    private fun d(v: Int) = (v * dp).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)

        val mode = intent.getStringExtra("mode") ?: "type"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(20), d(18), d(20), d(18))
        }

        setContentView(ScrollView(this).apply {
            addView(root)
        })

        when (mode) {
            "type" -> typeUi(root, false)
            "formula" -> typeUi(root, true)
            "colour" -> colourUi(root)
            else -> settingsUi(root)
        }

        if (mode == "type" || mode == "formula") {
            placeSmall()
        } else {
            window.setLayout(
                (resources.displayMetrics.widthPixels * 0.92f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun placeSmall() {
        val m = resources.displayMetrics
        val w = minOf(d(300), (m.widthPixels * 0.9f).toInt())

        window.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
        window.setDimAmount(0f)

        val bx = intent.getIntExtra("bx", -1)
        val by = intent.getIntExtra("by", -1)
        val bw = intent.getIntExtra("bw", 0)

        if (bx >= 0) {
            val a = window.attributes
            a.gravity = Gravity.TOP or Gravity.START

            a.x = (
                if (bx > m.widthPixels / 2) bx - w - d(8)
                else bx + bw + d(8)
            ).coerceIn(d(4), maxOf(d(4), m.widthPixels - w - d(4)))

            a.y = (by + bw / 2 - d(30))
                .coerceIn(d(4), maxOf(d(4), m.heightPixels - d(120)))

            window.attributes = a
        }
    }

    private fun typeUi(root: LinearLayout, formula: Boolean) {
        root.setPadding(d(10), d(8), d(10), d(8))

        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }

        val e = EditText(this).apply {
            hint = if (formula) "Formula topic..."
            else "Ask Nemo or \"timer 10 min\""

            textSize = 14f
            imeOptions = EditorInfo.IME_ACTION_SEND
            isSingleLine = true
            setPadding(d(6), d(6), d(6), d(6))
        }

        fun send() {
            val t = e.text.toString().trim()
            if (t.isEmpty()) return

            startService(
                Intent(this, OverlayService::class.java)
                    .setAction("ASK")
                    .putExtra(
                        "text",
                        if (formula) "Formula sheet: $t" else t
                    )
            )
            finish()
        }

        e.setOnEditorActionListener { _, _, _ ->
            send()
            true
        }

        row.addView(e, LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f
        ))

        row.addView(
            TextView(this).apply {
                text = "\u27a4"
                textSize = 18f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Cfg.color(this@QuickActivity))
                }
                setOnClickListener { send() }
            },
            LinearLayout.LayoutParams(d(38), d(38)).apply {
                leftMargin = d(6)
            }
        )

        root.addView(row)

        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        )
        e.requestFocus()
    }

    private fun mixColor(a: Int, b: Int, amount: Float): Int {
        val f = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) * (1 - f) + Color.red(b) * f).toInt(),
            (Color.green(a) * (1 - f) + Color.green(b) * f).toInt(),
            (Color.blue(a) * (1 - f) + Color.blue(b) * f).toInt()
        )
    }

    private fun orb2(c1: Int, c2: Int = 0) =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = d(30).toFloat()
            setGradientCenter(.32f, .28f)

            colors = if (c2 != 0) {
                intArrayOf(
                    mixColor(c1, Color.WHITE, .45f),
                    c1,
                    c2
                )
            } else {
                intArrayOf(
                    mixColor(c1, Color.WHITE, .5f),
                    c1,
                    mixColor(c1, Color.BLACK, .6f)
                )
            }
        }

    private fun slider(
        root: LinearLayout,
        label: String,
        max: Int,
        start: Int,
        onChange: (Int) -> Unit
    ) {
        root.addView(TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(0xFF666666.toInt())
            setPadding(0, d(6), 0, d(2))
        })

        root.addView(SeekBar(this).apply {
            this.max = max
            progress = start.coerceIn(0, max)

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        s: SeekBar?,
                        value: Int,
                        fromUser: Boolean
                    ) {
                        if (fromUser) onChange(value)
                    }

                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                }
            )
        })
    }

    private fun colourUi(root: LinearLayout) {
        val p = Cfg.p(this)

        val solids = listOf(
            "Ocean" to 0xFF4F7CFF.toInt(),
            "Sky" to 0xFF38BDF8.toInt(),
            "Cyan" to 0xFF22D3EE.toInt(),
            "Mint" to 0xFF00C2A8.toInt(),
            "Emerald" to 0xFF10B981.toInt(),
            "Lime" to 0xFF84CC16.toInt(),
            "Amber" to 0xFFFFB020.toInt(),
            "Gold" to 0xFFFACC15.toInt(),
            "Ember" to 0xFFFF6B35.toInt(),
            "Crimson" to 0xFFE11D48.toInt(),
            "Rose" to 0xFFFF5C8A.toInt(),
            "Pink" to 0xFFF472B6.toInt(),
            "Violet" to 0xFF9B6BFF.toInt(),
            "Indigo" to 0xFF6366F1.toInt(),
            "Purple" to 0xFFC026D3.toInt(),
            "Slate" to 0xFF64748B.toInt(),
            "Pearl" to 0xFFE5E7EB.toInt(),
            "Onyx" to 0xFF1F2937.toInt(),
            "Ruby" to 0xFFDC2626.toInt(),
            "Ice" to 0xFFBAE6FD.toInt(),
            "Teal" to 0xFF0D9488.toInt(),
            "Lavender" to 0xFFC4B5FD.toInt(),
            "Coral" to 0xFFFB7185.toInt(),
            "Copper" to 0xFFB87333.toInt()
        )

        val duals = listOf(
            Triple("Aurora", 0xFF22D3EE.toInt(), 0xFF9B6BFF.toInt()),
            Triple("Sunset", 0xFFFF6B35.toInt(), 0xFFE11D48.toInt()),
            Triple("Galaxy", 0xFF6366F1.toInt(), 0xFFC026D3.toInt()),
            Triple("Lagoon", 0xFF00C2A8.toInt(), 0xFF4F7CFF.toInt()),
            Triple("Candy", 0xFFFF5C8A.toInt(), 0xFFFFB020.toInt()),
            Triple("Forest", 0xFF84CC16.toInt(), 0xFF0F766E.toInt()),
            Triple("Arctic", 0xFFBAE6FD.toInt(), 0xFF2563EB.toInt()),
            Triple("Royal", 0xFF7C3AED.toInt(), 0xFFF0ABFC.toInt()),
            Triple("Fire", 0xFFF97316.toInt(), 0xFFFACC15.toInt()),
            Triple("Oceanic", 0xFF0E7490.toInt(), 0xFF2DD4BF.toInt())
        )

        root.addView(TextView(this).apply {
            text = "Colour Studio"
            textSize = 21f
            setTextColor(0xFF111111.toInt())
        })

        val nameTv = TextView(this).apply {
            text = "Customise your Nemo orb"
            textSize = 13f
            setTextColor(0xFF666666.toInt())
            setPadding(0, 0, 0, d(8))
        }
        root.addView(nameTv)

        var baseColor = p.getInt(
            "baseColor",
            Cfg.color(this)
        )
        var baseColor2 = p.getInt(
            "baseColor2",
            Cfg.color2(this)
        )

        var brightness = p.getInt("brightness", 100)
            .coerceIn(35, 100)

        var effect = "none"

        fun adjust(color: Int): Int {
            val hsv = FloatArray(3)
            Color.colorToHSV(color, hsv)
            hsv[2] = (hsv[2] * brightness / 100f).coerceIn(0f, 1f)
            return Color.HSVToColor(Color.alpha(color), hsv)
        }

        val preview = BallView(this)

        fun saveColours() {
            val c1 = adjust(baseColor)
            val c2 = if (baseColor2 == 0) 0 else adjust(baseColor2)

            p.edit()
                .putInt("baseColor", baseColor)
                .putInt("baseColor2", baseColor2)
                .putInt("color", c1)
                .putInt("color2", c2)
                .putInt("brightness", brightness)
                .apply()

            refreshPreview()
        }

        fun refreshPreview() {
            preview.tint = Cfg.color(this)
            preview.tint2 = Cfg.color2(this)
            preview.glow = Cfg.glow(this)
            preview.pattern = Cfg.get(this, "pattern")
            preview.invalidate()
        }

        refreshPreview()

        root.addView(
            preview,
            LinearLayout.LayoutParams(d(150), d(150)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )

        fun heading(t: String) {
            root.addView(TextView(this).apply {
                text = t
                textSize = 13f
                setTextColor(0xFF555555.toInt())
                setPadding(0, d(14), 0, d(6))
            })
        }

        fun orbRow(items: List<Triple<String, Int, Int>>) {
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, d(7))
            }

            items.forEach { (name, c1, c2) ->
                row.addView(
                    View(this).apply {
                        background = orb2(c1, c2)
                        setOnClickListener {
                            baseColor = c1
                            baseColor2 = c2
                            saveColours()
                            nameTv.text = "Selected: $name"
                        }
                    },
                    LinearLayout.LayoutParams(d(36), d(36)).apply {
                        setMargins(d(5), d(3), d(5), d(3))
                    }
                )
            }

            root.addView(row)
        }

        heading("Colour presets")

        solids.chunked(6).forEach { chunk ->
            orbRow(chunk.map {
                Triple(it.first, it.second, 0)
            })
        }

        heading("Dual-tone gradients")

        duals.chunked(5).forEach { chunk ->
            orbRow(chunk)
        }

        heading("Custom HEX colour")

        val hex1 = EditText(this).apply {
            hint = "#4F7CFF"
            setSingleLine(true)
            textSize = 14f
            setTextColor(0xFF222222.toInt())
        }
        root.addView(hex1)

        val hex2 = EditText(this).apply {
            hint = "Second colour (optional)"
            setSingleLine(true)
            textSize = 14f
            setTextColor(0xFF222222.toInt())
        }
        root.addView(hex2)

        fun parseHex(value: String): Int? {
            return try {
                val clean = value.trim().removePrefix("#")
                if (clean.length != 6 && clean.length != 8) {
                    null
                } else {
                    val parsed = clean.toLong(16)
                    if (clean.length == 6) {
                        (0xFF000000L or parsed).toInt()
                    } else {
                        parsed.toInt()
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

        root.addView(Button(this).apply {
            text = "Apply HEX colours"
            setOnClickListener {
                val first = parseHex(hex1.text.toString())
                val secondText = hex2.text.toString().trim()
                val second = if (secondText.isEmpty()) 0
                else parseHex(secondText)

                if (first == null || (secondText.isNotEmpty() && second == null)) {
                    Toast.makeText(
                        this@QuickActivity,
                        "Enter valid HEX: #RRGGBB or #AARRGGBB",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }

                baseColor = first
                baseColor2 = second ?: 0
                saveColours()
                nameTv.text = "Custom HEX colours applied"
            }
        })

        heading("Fine-tune colour")

        val hsv = FloatArray(3)
        Color.colorToHSV(baseColor, hsv)
        var hue = hsv[0].toInt()

        slider(root, "Hue", 360, hue) {
            hue = it
            val current = FloatArray(3)
            Color.colorToHSV(baseColor, current)
            current[0] = hue.toFloat()
            baseColor = Color.HSVToColor(Color.alpha(baseColor), current)
            saveColours()
            nameTv.text = "Custom hue"
        }

        slider(root, "Brightness: $brightness%", 100, brightness) {
            brightness = it.coerceIn(35, 100)
            saveColours()
            nameTv.text = "Brightness: $brightness%"
        }

        heading("Glow")

        slider(
            root,
            "Glow strength",
            100,
            (Cfg.glow(this) * 100).toInt().coerceIn(0, 100)
        ) {
            p.edit().putInt("glow", it).apply()
            refreshPreview()
        }

        heading("Surface pattern")

        val patRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        val patterns = listOf(
            "Hex" to "hex",
            "Dots" to "dots",
            "Plain" to "plain"
        )

        fun drawPatterns() {
            patRow.removeAllViews()
            val current = Cfg.get(this, "pattern").substringBefore(":")

            patterns.forEach { (label, value) ->
                val selected = current == value

                patRow.addView(
                    TextView(this).apply {
                        text = label
                        textSize = 13f
                        setPadding(d(13), d(8), d(13), d(8))
                        setTextColor(
                            if (selected) Color.WHITE
                            else 0xFF222222.toInt()
                        )
                        background = GradientDrawable().apply {
                            cornerRadius = d(20).toFloat()
                            setColor(
                                if (selected) Cfg.color(this@QuickActivity)
                                else 0xFFEAEAF0.toInt()
                            )
                        }
                        setOnClickListener {
                            val oldEffect = Cfg.get(
                                this@QuickActivity,
                                "pattern"
                            ).substringAfter(":", "none")

                            p.edit()
                                .putString("pattern", "$value:$oldEffect")
                                .apply()

                            refreshPreview()
                            drawPatterns()
                        }
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        rightMargin = d(5)
                    }
                )
            }
        }

        root.addView(patRow)
        drawPatterns()

        heading("Animated colour effects")

        val effectRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        val effects = listOf(
            "None" to "none",
            "Rainbow" to "rainbow",
            "Pulse" to "pulse",
            "Aurora" to "aurora"
        )

        fun drawEffects() {
            effectRow.removeAllViews()

            val current = Cfg.get(
                this,
                "pattern"
            ).substringAfter(":", "none")

            effects.forEach { (label, value) ->
                val selected = current == value

                effectRow.addView(
                    TextView(this).apply {
                        text = label
                        textSize = 12f
                        setPadding(d(10), d(8), d(10), d(8))
                        setTextColor(
                            if (selected) Color.WHITE
                            else 0xFF222222.toInt()
                        )
                        background = GradientDrawable().apply {
                            cornerRadius = d(20).toFloat()
                            setColor(
                                if (selected) Cfg.color(this@QuickActivity)
                                else 0xFFEAEAF0.toInt()
                            )
                        }
                        setOnClickListener {
                            val base = Cfg.get(
                                this@QuickActivity,
                                "pattern"
                            ).substringBefore(":")

                            p.edit()
                                .putString("pattern", "$base:$value")
                                .apply()

                            refreshPreview()
                            drawEffects()
                        }
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        rightMargin = d(4)
                    }
                )
            }
        }

        root.addView(effectRow)
        drawEffects()

        root.addView(Button(this).apply {
            text = "Reset colour studio"
            setOnClickListener {
                baseColor = 0xFF4F7CFF.toInt()
                baseColor2 = 0
                brightness = 100

                p.edit()
                    .putInt("baseColor", baseColor)
                    .putInt("baseColor2", 0)
                    .putInt("color", baseColor)
                    .putInt("color2", 0)
                    .putInt("brightness", 100)
                    .putInt("glow", 70)
                    .putString("pattern", "hex:none")
                    .apply()

                refreshPreview()
                drawPatterns()
                drawEffects()
                nameTv.text = "Default colour restored"
            }
        })
    }

    private fun settingsUi(root: LinearLayout) {
        root.removeAllViews()

        Cfg.rows.forEach { (title, key, opts) ->
            root.addView(TextView(this).apply {
                text = title
                textSize = 12f
                setTextColor(0xFF666666.toInt())
                setPadding(0, d(10), 0, d(4))
            })

            val hs = HorizontalScrollView(this)
            val row = LinearLayout(this)
            hs.addView(row)
            root.addView(hs)

            opts.forEach { (name, value) ->
                val on = Cfg.get(this, key) == value

                row.addView(
                    TextView(this).apply {
                        text = name
                        textSize = 14f
                        setPadding(d(14), d(7), d(14), d(7))
                        setTextColor(
                            if (on) Color.WHITE
                            else 0xFF222222.toInt()
                        )
                        background = GradientDrawable().apply {
                            cornerRadius = d(20).toFloat()
                            setColor(
                                if (on) Cfg.color(this@QuickActivity)
                                else 0xFFEAEAF0.toInt()
                            )
                        }
                        setOnClickListener {
                            Cfg.p(this@QuickActivity)
                                .edit()
                                .putString(key, value)
                                .apply()
                            settingsUi(root)
                        }
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        rightMargin = d(8)
                    }
                )
            }
        }

        // Voice Studio intentionally removed.
        // Existing OverlayService voice behaviour is preserved.

        val notes = Mem.notes(this)

        root.addView(TextView(this).apply {
            text = if (notes.isEmpty()) {
                "🧠 Saved notes: none yet (say \"Nemo, remember ...\")"
            } else {
                "🧠 Nemo remembers:\n" +
                    notes.joinToString("\n") { "• $it" }
            }
            textSize = 12f
            setTextColor(0xFF444444.toInt())
            setPadding(0, d(12), 0, d(6))
        })

        root.addView(Button(this).apply {
            text = "Clear chat history"
            setOnClickListener {
                Brain.clear(this@QuickActivity)
                Toast.makeText(
                    this@QuickActivity,
                    "Chat history cleared",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })

        root.addView(Button(this).apply {
            text = "Forget my saved notes"
            setOnClickListener {
                Mem.clear(this@QuickActivity)
                settingsUi(root)
            }
        })
    }
}
