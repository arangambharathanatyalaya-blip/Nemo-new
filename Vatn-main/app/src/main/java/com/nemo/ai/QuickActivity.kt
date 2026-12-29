
package com.nemo.ai

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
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
                if (bx > m.widthPixels / 2) {
                    bx - w - d(8)
                } else {
                    bx + bw + d(8)
                }
            ).coerceIn(
                d(4),
                maxOf(d(4), m.widthPixels - w - d(4))
            )

            a.y = (by + bw / 2 - d(30)).coerceIn(
                d(4),
                maxOf(d(4), m.heightPixels - d(120))
            )

            window.attributes = a
        }
    }

    private fun typeUi(root: LinearLayout, formula: Boolean) {
        root.setPadding(d(10), d(8), d(10), d(8))

        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }

        val e = EditText(this).apply {
            hint = if (formula) {
                "Formula topic..."
            } else {
                "Ask Nemo or \"timer 10 min\""
            }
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

        row.addView(
            e,
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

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
            (Color.red(a) * (1f - f) + Color.red(b) * f).toInt(),
            (Color.green(a) * (1f - f) + Color.green(b) * f).toInt(),
            (Color.blue(a) * (1f - f) + Color.blue(b) * f).toInt()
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

    private fun addHeading(root: LinearLayout, text: String) {
        root.addView(
            TextView(this).apply {
                this.text = text
                textSize = 13f
                setTextColor(0xFF666666.toInt())
                setPadding(0, d(14), 0, d(6))
            }
        )
    }

    private fun slider(
        root: LinearLayout,
        label: String,
        max: Int,
        start: Int,
        onChange: (Int) -> Unit
    ) {
        root.addView(
            TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(0xFF666666.toInt())
                setPadding(0, d(6), 0, d(2))
            }
        )

        root.addView(
            SeekBar(this).apply {
                this.max = max
                progress = start.coerceIn(0, max)

                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            s: SeekBar?,
                            p: Int,
                            fromUser: Boolean
                        ) {
                            if (fromUser) onChange(p)
                        }

                        override fun onStartTrackingTouch(s: SeekBar?) {}
                        override fun onStopTrackingTouch(s: SeekBar?) {}
                    }
                )
            }
        )
    }

    private fun colourUi(root: LinearLayout) {
        val prefs = Cfg.p(this)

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
            "Ruby" to 0xFFBE123C.toInt(),
            "Teal" to 0xFF0D9488.toInt(),
            "Ice" to 0xFFBAE6FD.toInt(),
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
            Triple("Icefire", 0xFF38BDF8.toInt(), 0xFFFF6B35.toInt()),
            Triple("Dream", 0xFFC4B5FD.toInt(), 0xFFF472B6.toInt()),
            Triple("Oceanic", 0xFF0E7490.toInt(), 0xFF22D3EE.toInt()),
            Triple("Royal", 0xFF7C3AED.toInt(), 0xFFFACC15.toInt())
        )

        root.addView(
            TextView(this).apply {
                text = "Nemo Colour Studio"
                textSize = 21f
                setTextColor(0xFF111111.toInt())
            }
        )

        val nameTv = TextView(this).apply {
            text = "Choose your orb appearance"
            textSize = 13f
            setTextColor(0xFF666666.toInt())
            setPadding(0, 0, 0, d(8))
        }
        root.addView(nameTv)

        val preview = BallView(this)

        fun currentBasePattern(): String {
            return Cfg.get(this, "pattern")
                .substringBefore("|")
                .ifBlank { "hex" }
        }

        fun currentEffect(): String {
            return Cfg.get(this, "pattern")
                .substringAfter("|", "none")
                .ifBlank { "none" }
        }

        fun refresh() {
            preview.tint = Cfg.color(this)
            preview.tint2 = Cfg.color2(this)
            preview.glow = Cfg.glow(this)
            preview.pattern = Cfg.get(this, "pattern")
            preview.invalidate()
        }

        refresh()

        root.addView(
            preview,
            LinearLayout.LayoutParams(d(160), d(160)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = d(4)
                bottomMargin = d(6)
            }
        )

        fun savePattern(
            base: String = currentBasePattern(),
            effect: String = currentEffect()
        ) {
            val value = if (effect == "none") {
                base
            } else {
                "$base|$effect"
            }

            prefs.edit().putString("pattern", value).apply()
            refresh()
        }

        fun saveColours(c1: Int, c2: Int, label: String) {
            prefs.edit()
                .putInt("color", c1)
                .putInt("color2", c2)
                .apply()

            nameTv.text = "Selected: $label"
            refresh()
        }

        fun orbRow(items: List<Triple<String, Int, Int>>) {
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, d(7))
            }

            items.forEach { (name, c1, c2) ->
                val orb = View(this@QuickActivity).apply {
                    background = orb2(c1, c2)
                    contentDescription = name
                    setOnClickListener {
                        saveColours(c1, c2, name)
                    }
                }

                row.addView(
                    orb,
                    LinearLayout.LayoutParams(d(37), d(37)).apply {
                        setMargins(d(5), d(3), d(5), d(3))
                    }
                )
            }

            root.addView(row)
        }

        addHeading(root, "Solid colours")
        solids.chunked(6).forEach { chunk ->
            orbRow(chunk.map {
                Triple(it.first, it.second, 0)
            })
        }

        addHeading(root, "Gradient themes")
        duals.chunked(5).forEach { chunk ->
            orbRow(chunk)
        }

        addHeading(root, "Custom HEX colour")

        val hexInput = EditText(this).apply {
            hint = "#4F7CFF"
            textSize = 14f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(0xFF222222.toInt())
            setPadding(d(12), d(10), d(12), d(10))
            background = GradientDrawable().apply {
                cornerRadius = d(10).toFloat()
                setColor(0xFFF0F0F0.toInt())
                setStroke(d(1), 0xFFCCCCCC.toInt())
            }
        }

        hexInput.setText(
            String.format("#%06X", 0xFFFFFF and Cfg.color(this))
        )

        root.addView(
            hexInput,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            Button(this).apply {
                text = "Apply HEX colour"
                setOnClickListener {
                    try {
                        val raw = hexInput.text.toString().trim()
                        val parsed = Color.parseColor(
                            if (raw.startsWith("#")) raw else "#$raw"
                        )

                        saveColours(parsed, 0, "Custom HEX")
                        Toast.makeText(
                            this@QuickActivity,
                            "Custom colour applied",
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (_: IllegalArgumentException) {
                        hexInput.error =
                            "Enter a valid HEX colour, e.g. #4F7CFF"
                    }
                }
            }
        )

        addHeading(root, "Custom colour mixer")

        val hsv = FloatArray(3)
        Color.colorToHSV(Cfg.color(this), hsv)

        var hue = hsv[0].toInt()
        var brightness =
            (hsv[2] * 100).toInt().coerceIn(10, 100)

        fun applyMixer() {
            val colour = Color.HSVToColor(
                floatArrayOf(
                    hue.toFloat(),
                    .88f,
                    brightness / 100f
                )
            )

            saveColours(colour, 0, "Custom colour")
            hexInput.setText(
                String.format("#%06X", 0xFFFFFF and colour)
            )
        }

        slider(root, "Hue", 360, hue) {
            hue = it
            applyMixer()
        }

        slider(root, "Brightness", 100, brightness) {
            brightness = it.coerceIn(10, 100)
            applyMixer()
        }

        addHeading(root, "Glow intensity")

        slider(
            root,
            "Glow strength",
            100,
            (Cfg.glow(this) * 100).toInt().coerceIn(0, 100)
        ) {
            prefs.edit().putInt("glow", it).apply()
            refresh()
        }

        addHeading(root, "Orb pattern")

        val patternRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        fun drawPatterns() {
            patternRow.removeAllViews()

            listOf(
                "Hexagons" to "hex",
                "Dots" to "dots",
                "Plain" to "plain"
            ).forEach { (label, value) ->

                val selected = currentBasePattern() == value

                patternRow.addView(
                    TextView(this).apply {
                        text = label
                        textSize = 13f
                        gravity = Gravity.CENTER
                        setPadding(d(12), d(9), d(12), d(9))
                        setTextColor(
                            if (selected) Color.WHITE
                            else 0xFF222222.toInt()
                        )
                        background = GradientDrawable().apply {
                            cornerRadius = d(18).toFloat()
                            setColor(
                                if (selected) Cfg.color(this@QuickActivity)
                                else 0xFFEAEAF0.toInt()
                            )
                        }
                        setOnClickListener {
                            savePattern(base = value)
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

        root.addView(patternRow)
        drawPatterns()

        addHeading(root, "Animated colour effects")

        val effectRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun drawEffects() {
            effectRow.removeAllViews()

            val effects = listOf(
                "Normal" to "none",
                "Rainbow" to "rainbow",
                "Aurora" to "aurora",
                "Pulse" to "pulse"
            )

            effects.chunked(2).forEach { chunk ->
                val row = LinearLayout(this).apply {
                    gravity = Gravity.CENTER
                }

                chunk.forEach { (label, value) ->
                    val selected = currentEffect() == value

                    row.addView(
                        TextView(this).apply {
                            text = label
                            gravity = Gravity.CENTER
                            textSize = 13f
                            setPadding(d(16), d(9), d(16), d(9))
                            setTextColor(
                                if (selected) Color.WHITE
                                else 0xFF222222.toInt()
                            )
                            background = GradientDrawable().apply {
                                cornerRadius = d(18).toFloat()
                                setColor(
                                    if (selected) Cfg.color(this@QuickActivity)
                                    else 0xFFEAEAF0.toInt()
                                )
                            }
                            setOnClickListener {
                                savePattern(effect = value)
                                drawEffects()
                            }
                        },
                        LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f
                        ).apply {
                            setMargins(d(4), d(4), d(4), d(4))
                        }
                    )
                }

                row.addView(
                    View(this@QuickActivity),
                    LinearLayout.LayoutParams(0, d(1), 1f)
                )

                effectRow.addView(row)
            }
        }

        root.addView(effectRow)
        drawEffects()

        root.addView(
            TextView(this).apply {
                text =
                    "Your selections are saved automatically and should update the floating orb while Nemo is running."
                textSize = 11f
                setTextColor(0xFF777777.toInt())
                setPadding(0, d(14), 0, d(8))
            }
        )
    }

    private fun settingsUi(root: LinearLayout) {
        root.removeAllViews()

        Cfg.rows.forEach { (title, key, opts) ->

            root.addView(
                TextView(this).apply {
                    text = title
                    textSize = 12f
                    setTextColor(0xFF666666.toInt())
                    setPadding(0, d(10), 0, d(4))
                }
            )

            val horizontal = HorizontalScrollView(this)
            val row = LinearLayout(this)
            horizontal.addView(row)
            root.addView(horizontal)

            opts.forEach { (name, value) ->
                val selected = Cfg.get(this, key) == value

                row.addView(
                    TextView(this).apply {
                        text = name
                        textSize = 14f
                        setPadding(d(14), d(7), d(14), d(7))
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

        val notes = Mem.notes(this)

        root.addView(
            TextView(this).apply {
                text = if (notes.isEmpty()) {
                    "🧠 Saved notes: none yet (say \"Nemo, remember ...\")"
                } else {
                    "🧠 Nemo remembers:\n" +
                        notes.joinToString("\n") { "• $it" }
                }
                textSize = 12f
                setTextColor(0xFF444444.toInt())
                setPadding(0, d(12), 0, d(6))
            }
        )

        root.addView(
            Button(this).apply {
                text = "Clear chat history"
                setOnClickListener {
                    Brain.clear(this@QuickActivity)
                    Toast.makeText(
                        this@QuickActivity,
                        "Chat history cleared",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )

        root.addView(
            Button(this).apply {
                text = "Forget my saved notes"
                setOnClickListener {
                    Mem.clear(this@QuickActivity)
                    settingsUi(root)
                }
            }
        )
    }
}
