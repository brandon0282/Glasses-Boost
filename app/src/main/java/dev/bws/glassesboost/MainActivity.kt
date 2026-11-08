package dev.bws.glassesboost

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var powerSwitch: Switch
    private lateinit var outputsText: TextView
    private val modeButtons = mutableMapOf<Mode, Button>()
    private val sliders = mutableListOf<Slider>()

    private val bg = Color.parseColor("#0E1116")
    private val card = Color.parseColor("#1A1F27")
    private val accent = Color.parseColor("#1F6FEB")
    private val dim = Color.parseColor("#9AA4B2")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    /** A labelled slider bound to one Sound field. */
    private inner class Slider(
        val label: String, val unit: String, val min: Float, val max: Float, val step: Float,
        val get: (Sound) -> Float, val set: (Sound, Float) -> Sound,
    ) {
        val text = TextView(this@MainActivity).apply { setTextColor(Color.WHITE); textSize = 15f }
        val bar = SeekBar(this@MainActivity).apply {
            this.max = ((this@Slider.max - min) / step).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    val v = min + p * step
                    show(v)
                    if (fromUser) userChanged { set(it, v) }
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }
        fun show(v: Float) {
            val n = if (step < 1f) "%.1f".format(v) else v.roundToInt().toString()
            text.text = "$label   ${if (unit == "dB" && v > 0) "+" else ""}$n $unit"
        }
        fun load(s: Sound) { val v = get(s); bar.progress = ((v - min) / step).roundToInt(); show(v) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(28), dp(18), dp(28))
        }
        col.addView(TextView(this).apply {
            text = "Glasses Boost"; textSize = 28f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        })
        status = TextView(this).apply { textSize = 15f; setTextColor(dim); setPadding(0, dp(4), 0, dp(12)) }
        col.addView(status)

        // Power + presets
        col.addView(section().apply {
            powerSwitch = Switch(this@MainActivity).apply {
                text = "Boost on"; textSize = 18f; setTextColor(Color.WHITE)
                setOnCheckedChangeListener { _, on ->
                    if (on == prefs.serviceOn && (on == (BoostService.instance != null))) return@setOnCheckedChangeListener
                    prefs.serviceOn = on
                    if (on) BoostService.start(this@MainActivity) else BoostService.start(this@MainActivity, BoostService.ACTION_STOP)
                }
            }
            addView(powerSwitch)
            addView(label("Preset"))
            val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            for (m in Mode.entries) {
                val b = Button(this@MainActivity).apply {
                    text = m.label; isAllCaps = false; textSize = 13f; setTextColor(Color.WHITE)
                    setPadding(0, 0, 0, 0); minWidth = 0; minimumWidth = 0
                    setOnClickListener { pick(m) }
                }
                modeButtons[m] = b
                row.addView(b, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
            }
            addView(row)
            addView(hint("Normal = the curve we measured on the Mac. Loud = noisy places. Max = as loud as the speakers go before they distort. Bypass = sound untouched."))
        })

        // Fine tune
        col.addView(section().apply {
            addView(label("Fine-tune (moving a slider switches to Custom)"))
            sliders += Slider("Boost", "dB", 0f, 18f, 0.5f, { it.boost }) { s, v -> s.copy(boost = v) }
            sliders += Slider("Squeeze (compression)", "%", 0f, 100f, 5f, { it.squeeze }) { s, v -> s.copy(squeeze = v) }
            sliders += Slider("Bass cut below", "Hz", 60f, 400f, 10f, { it.hp }) { s, v -> s.copy(hp = v) }
            sliders += Slider("Bass (250 Hz)", "dB", -6f, 6f, 0.5f, { it.bass }) { s, v -> s.copy(bass = v) }
            sliders += Slider("Voice (1 kHz)", "dB", -6f, 10f, 0.5f, { it.mid }) { s, v -> s.copy(mid = v) }
            sliders += Slider("Clarity (3.2 kHz)", "dB", -6f, 10f, 0.5f, { it.pres }) { s, v -> s.copy(pres = v) }
            sliders += Slider("Treble (7 kHz+)", "dB", -6f, 10f, 0.5f, { it.treble }) { s, v -> s.copy(treble = v) }
            for (s in sliders) { addView(s.text); addView(s.bar) }
            addView(hint("For more loudness: raise Boost and Squeeze, and raise Bass cut — these tiny speakers can't play deep bass, so cutting it frees up room for voices. If it crackles, back Boost off a step."))
        })

        // Glasses
        col.addView(section().apply {
            addView(Switch(this@MainActivity).apply {
                text = "Only when my glasses are connected"; textSize = 16f; setTextColor(Color.WHITE)
                isChecked = prefs.onlyGlasses
                setOnCheckedChangeListener { _, on -> prefs.onlyGlasses = on; BoostService.instance?.evaluate() }
            })
            addView(label("Glasses name contains"))
            addView(EditText(this@MainActivity).apply {
                setText(prefs.glassesName); setTextColor(Color.WHITE); setHintTextColor(dim)
                inputType = InputType.TYPE_CLASS_TEXT; isSingleLine = true
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(e: Editable?) { prefs.glassesName = e.toString(); BoostService.instance?.evaluate() }
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                })
            })
            outputsText = hint("")
            addView(outputsText)
        })

        col.addView(section().apply {
            addView(label("Quick Settings tile"))
            addView(hint("Swipe down twice → pencil (edit) → drag \"Glasses Boost\" into your tiles. Tap it to cycle Normal → Loud → Max → Custom → Bypass. Long-press it to open this screen."))
            addView(label("Ears"))
            addView(hint("Open-ear speakers: people near you hear Max too, and it's still loud right by your ears — use Max in bursts, not all day."))
        })

        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(col) })
    }

    private fun section() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(14))
        background = GradientDrawable().apply { setColor(card); cornerRadius = dp(16).toFloat() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) }
    }
    private fun label(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(dim); typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(10), 0, dp(4))
    }
    private fun hint(t: String) = TextView(this).apply { text = t; textSize = 13f; setTextColor(dim); setPadding(0, dp(6), 0, 0) }

    private fun pick(m: Mode) {
        prefs.mode = m
        if (prefs.serviceOn && BoostService.instance == null) BoostService.start(this) else BoostService.instance?.evaluate()
        render()
    }

    /** A slider moved: start from what's playing now, change one knob, save as Custom. */
    private fun userChanged(change: (Sound) -> Sound) {
        val base = prefs.sound() ?: prefs.custom
        prefs.custom = change(base)
        if (prefs.mode != Mode.CUSTOM) { prefs.mode = Mode.CUSTOM; renderButtons() }
        BoostService.instance?.evaluate()
    }

    private fun renderButtons() = modeButtons.forEach { (m, b) ->
        b.background = GradientDrawable().apply {
            setColor(if (m == prefs.mode) accent else Color.parseColor("#2A313C")); cornerRadius = dp(10).toFloat()
        }
    }

    private fun render() {
        powerSwitch.isChecked = prefs.serviceOn && BoostService.instance != null
        status.text = if (prefs.serviceOn) BoostService.status else "Off"
        renderButtons()
        val s = prefs.sound() ?: prefs.custom
        sliders.forEach { it.load(s) }
        val outs = BoostService.outputs(this)
        outputsText.text = "Bluetooth outputs now: " + (outs.joinToString().ifEmpty { "none" })
    }

    override fun onResume() {
        super.onResume()
        BoostService.listener = { runOnUiThread { if (!isFinishing) { status.text = if (prefs.serviceOn) BoostService.status else "Off"; powerSwitch.isChecked = prefs.serviceOn && BoostService.instance != null; renderButtons(); outputsText.text = "Bluetooth outputs now: " + (BoostService.outputs(this).joinToString().ifEmpty { "none" }) } } }
        render()
    }

    override fun onPause() {
        BoostService.listener = null
        super.onPause()
    }
}
