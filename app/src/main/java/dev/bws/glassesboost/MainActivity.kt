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
    private lateinit var batteryText: TextView
    private lateinit var allowButton: Button
    private lateinit var findButton: Button
    private lateinit var guide: LinearLayout
    private lateinit var handoffText: TextView

    /** The button map, as a small table: state, then press -> result. */
    private fun renderGuide() {
        guide.removeAllViews()
        val other = Handoff.target(this)?.let { Handoff.label(this, it) } ?: "your assistant app"
        val ownsLongPress = packageManager.resolveActivity(android.content.Intent(android.content.Intent.ACTION_VOICE_COMMAND), 0)
            ?.activityInfo?.packageName == packageName
        val lpMusic = if (prefs.longPressAction == "OFF") "Opens $other" else LongPress.label(prefs.longPressAction)
        val rows = listOf(
            "Idle (nothing playing)" to listOf("Single tap" to "Play last app (OnePlus skips the first one after turning on)",
                "Double tap" to "Next track", "Triple tap" to "Previous track", "Long press" to "Opens $other"),
            "Music playing" to listOf("Single tap" to "Pause / play", "Double tap" to "Next track",
                "Triple tap" to "Previous track", "Long press" to lpMusic),
            "On a phone call" to listOf("Single tap" to "Hang up", "Double / triple / long" to "Nothing (handled by the glasses)"),
        )
        for ((state, presses) in rows) {
            guide.addView(TextView(this).apply {
                text = state; textSize = 13f; setTextColor(accent); typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(8), 0, dp(2))
            })
            for ((press, result) in presses) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2), 0, dp(2)) }
                row.addView(TextView(this).apply { text = press; textSize = 13f; setTextColor(Color.WHITE) },
                    LinearLayout.LayoutParams(dp(120), WRAP_CONTENT))
                row.addView(TextView(this).apply { text = result; textSize = 13f; setTextColor(dim) },
                    LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                guide.addView(row)
            }
        }
        handoffText.text = if (ownsLongPress)
            "Long press is handled by Glasses Boost. Other times it's passed to $other."
        else "To use this, the next long press will ask which app to use: pick Glasses Boost and tap Always. Other times it's passed on to $other, so Samantha still works."
    }

    private fun renderFind() {
        val on = Finder.running
        val listening = !on && FindWatch.armed
        findButton.text = when {
            on -> "Stop beeping"
            listening -> FindWatch.secondsLeft().let { "Listening %d:%02d".format(it / 60, it % 60) }
            else -> "Find glasses"
        }
        findButton.background = GradientDrawable().apply {
            setColor(when { on -> Color.parseColor("#D1242F"); listening -> Color.parseColor("#9E6A03"); else -> accent })
            cornerRadius = dp(10).toFloat()
        }
    }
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
        val text = TextView(this@MainActivity).apply { setTextColor(Color.WHITE); textSize = 13.5f }
        val value = TextView(this@MainActivity).apply { setTextColor(dim); textSize = 13.5f; gravity = Gravity.END }
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), dp(8), dp(4), 0)
            addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(value)
        }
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
            text.text = label
            value.text = "${if (unit == "dB" && v > 0) "+" else ""}$n $unit"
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
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }

        // Header: title + status on the left, power switch on the right
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(12))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = "Glasses Boost"; textSize = 24f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                })
                status = TextView(this@MainActivity).apply { textSize = 13.5f; setTextColor(dim); setPadding(0, dp(2), 0, 0) }
                addView(status)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            powerSwitch = Switch(this@MainActivity).apply {
                setOnCheckedChangeListener { _, on ->
                    if (on == prefs.serviceOn && (!on || BoostService.instance != null)) return@setOnCheckedChangeListener
                    prefs.serviceOn = on
                    BoostService.start(this@MainActivity, if (on) BoostService.ACTION_SOUND_ON else BoostService.ACTION_STOP)
                }
            }
            addView(powerSwitch)
        })

        // Left-behind card (only after an alert, until they reconnect or it's dismissed)
        leftCard = card().apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2D1517")); cornerRadius = dp(16).toFloat(); setStroke(dp(1), Color.parseColor("#D1242F"))
            }
            addView(TextView(this@MainActivity).apply {
                text = "Did you leave your glasses behind?"; textSize = 16f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            })
            leftCardText = TextView(this@MainActivity).apply { textSize = 13.5f; setTextColor(Color.parseColor("#F0B7B7")); setPadding(0, dp(4), 0, 0) }
            addView(leftCardText)
            val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
            leftCardMaps = chip("Open in Maps", accent) { runCatching { LeftBehind.mapsIntent(this@MainActivity, prefs).send() } }
            val find = chip("Find glasses", Color.parseColor("#D1242F")) {
                feedback.text = FindWatch.press(this@MainActivity); feedback.visibility = View.VISIBLE; renderFind()
            }
            val dismiss = chip("Dismiss", raised) {
                prefs.leftAlertAt = 0L; Alerts.cancel(this@MainActivity, Alerts.ID_LEFT); renderExtras()
            }
            for ((i, b) in listOf(leftCardMaps, find, dismiss).withIndex())
                row.addView(b, LinearLayout.LayoutParams(0, dp(40), 1f).apply { if (i > 0) marginStart = dp(6) })
            addView(row)
            visibility = View.GONE
        }
        col.addView(leftCard)

        // Sound: presets + collapsible equalizer
        col.addView(card().apply {
            addView(label("Sound preset", top = 0))
            val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            for (m in Mode.entries) {
                val b = Button(this@MainActivity).apply {
                    text = m.label; isAllCaps = false; textSize = 12.5f; setTextColor(Color.WHITE)
                    setPadding(0, 0, 0, 0); minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
                    stateListAnimator = null
                    setOnClickListener { pick(m) }
                }
                modeButtons[m] = b
                row.addView(b, LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
            }
            addView(row)
            presetHint = small("")
            addView(presetHint)
            eqSummary = expandable(this, "Equalizer") {
                sliders += Slider("Boost", "dB", 0f, 18f, 0.5f, { it.boost }) { s, v -> s.copy(boost = v) }
                sliders += Slider("Squeeze", "%", 0f, 100f, 5f, { it.squeeze }) { s, v -> s.copy(squeeze = v) }
                sliders += Slider("Bass cut below", "Hz", 60f, 400f, 10f, { it.hp }) { s, v -> s.copy(hp = v) }
                sliders += Slider("Bass · 250 Hz", "dB", -6f, 6f, 0.5f, { it.bass }) { s, v -> s.copy(bass = v) }
                sliders += Slider("Voice · 1 kHz", "dB", -6f, 10f, 0.5f, { it.mid }) { s, v -> s.copy(mid = v) }
                sliders += Slider("Clarity · 3.2 kHz", "dB", -6f, 10f, 0.5f, { it.pres }) { s, v -> s.copy(pres = v) }
                sliders += Slider("Treble · 7 kHz+", "dB", -6f, 10f, 0.5f, { it.treble }) { s, v -> s.copy(treble = v) }
                for (sl in sliders) { addView(sl.row); addView(sl.bar) }
                addView(small("Moving a slider saves it as Custom. Louder: raise Boost, Squeeze and Bass cut. If it crackles, lower Boost a step."))
            }
        })

        // Glasses: battery + quick actions
        col.addView(card().apply {
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                batteryBig = TextView(this@MainActivity).apply { textSize = 26f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD }
                addView(batteryBig)
                batteryText = TextView(this@MainActivity).apply { textSize = 13f; setTextColor(dim); setPadding(dp(10), 0, 0, 0) }
                addView(batteryText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            })
            val actions = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
            sayButton = chip("Say battery", accent) { sayBattery() }
            findButton = chip("Find glasses", accent) {
                feedback.text = FindWatch.press(this@MainActivity); feedback.visibility = View.VISIBLE; renderFind()
            }
            val logButton = chip("Activity log", raised) {
                startActivity(android.content.Intent(this@MainActivity, LogActivity::class.java))
            }
            for ((i, b) in listOf(sayButton, findButton, logButton).withIndex())
                actions.addView(b, LinearLayout.LayoutParams(0, dp(40), 1f).apply { if (i > 0) marginStart = dp(6) })
            addView(actions)
            feedback = TextView(this@MainActivity).apply {
                textSize = 14f; setTextColor(Color.WHITE); setPadding(dp(2), dp(8), 0, 0); visibility = View.GONE
            }
            addView(feedback)
            allowButton = chip("Allow Nearby devices (to read the glasses' battery)", accent) { askNearby() }
            addView(allowButton, LinearLayout.LayoutParams(MATCH_PARENT, dp(40)).apply { topMargin = dp(8) })
        })

        // Battery & alerts
        col.addView(card().apply {
            expandable(this, "Battery announcements") {
                addView(toggle("Say battery when the glasses turn on", prefs.announceConnect) { prefs.announceConnect = it; if (it) { askNearby(); BoostService.start(this@MainActivity) } })
                addView(toggle("Warn me at 20% and 10%", prefs.lowWarnings) { prefs.lowWarnings = it; if (it) { askNearby(); BoostService.start(this@MainActivity) } })
                addView(small("Keeps working with the sound boost off. The glasses report battery in 10% steps."))
            }
            divider(this)
            historySummary = expandable(this, "Battery history") {
                history = HistoryView(this@MainActivity)
                addView(history, LinearLayout.LayoutParams(MATCH_PARENT, dp(150)).apply { topMargin = dp(4) })
                historyText = small("")
                addView(historyText)
            }
            divider(this)
            chargeSummary = expandable(this, "Charge reminder") {
                addView(toggle("Remind me to charge when under 30%", prefs.chargeReminder) {
                    prefs.chargeReminder = it; if (it) askNotify(); ChargeReminder.schedule(this@MainActivity); renderExtras()
                })
                chargeTime = chip("", raised) {
                    android.app.TimePickerDialog(this@MainActivity, { _, h, m ->
                        prefs.chargeMinutes = h * 60 + m; ChargeReminder.schedule(this@MainActivity); renderExtras()
                    }, prefs.chargeMinutes / 60, prefs.chargeMinutes % 60, false).show()
                }
                addView(chargeTime, LinearLayout.LayoutParams(MATCH_PARENT, dp(40)).apply { topMargin = dp(4) })
                addView(small("Uses the last battery report. Checks once a day, give or take 10 minutes."))
            }
            divider(this)
            idleSummary = expandable(this, "Glasses-still-on reminder") {
                addView(toggle("Remind me when they're connected but unused", prefs.idleReminder) {
                    prefs.idleReminder = it; if (it) { askNotify(); BoostService.start(this@MainActivity) }
                    IdleWatch.settingsChanged(this@MainActivity); renderExtras()
                })
                addView(small("Remind after:"))
                addView(android.widget.RadioGroup(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    for ((i, m) in IdleWatch.OPTIONS.withIndex()) addView(android.widget.RadioButton(this@MainActivity).apply {
                        id = 2000 + i; text = IdleWatch.label(m); textSize = 14f; setTextColor(Color.WHITE)
                        buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                        isChecked = prefs.idleMinutes == m
                    })
                    setOnCheckedChangeListener { _, id ->
                        prefs.idleMinutes = IdleWatch.OPTIONS[id - 2000]; IdleWatch.settingsChanged(this@MainActivity); renderExtras()
                    }
                })
                idleText = small("")
                addView(idleText)
                addView(small("Unused means nothing playing, no call and no button press. Android doesn't let apps switch the glasses off or disconnect them, so the reminder's Disconnect button opens Bluetooth settings. Keep on silences it until they're used again."))
            }
            divider(this)
            leftSummary = expandable(this, "Left-behind alert") {
                addView(toggle("Alert me if the glasses drop off unexpectedly", prefs.leftBehind) {
                    prefs.leftBehind = it; if (it) { askNotify(); LogWatch.ensure(this@MainActivity); BoostService.start(this@MainActivity) } else LogWatch.stop(); renderExtras()
                })
                addView(toggle("Remember where they were last connected", prefs.rememberPlace) {
                    prefs.rememberPlace = it; if (it) askLocation() else BoostService.start(this@MainActivity); renderExtras()
                })
                detectText = TextView(this@MainActivity).apply {
                    textSize = 14.5f; typeface = Typeface.DEFAULT_BOLD; setPadding(dp(12), dp(10), dp(12), dp(10))
                }
                addView(detectText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
                lastSeenText = small("")
                addView(lastSeenText)
                mapsButton = chip("Open last-seen place in Maps", accent) {
                    runCatching { LeftBehind.mapsIntent(this@MainActivity, prefs).send() }
                }
                addView(mapsButton, LinearLayout.LayoutParams(MATCH_PARENT, dp(40)).apply { topMargin = dp(6) })
                addView(small("Waits 20 seconds in case they reconnect. No alert if the battery ran out. After an app update or phone restart, open the app once and allow log access so power-off detection turns back on."))
            }
        })

        // Sound automation + settings
        col.addView(card().apply {
            autoSummary = expandable(this, "Auto Loud") {
                addView(toggle("Switch to Loud in noisy places", prefs.autoLoud) {
                    prefs.autoLoud = it; if (it) askMic() else BoostService.start(this@MainActivity); renderExtras()
                })
                val thText = TextView(this@MainActivity).apply { setTextColor(Color.WHITE); textSize = 13.5f; setPadding(dp(4), dp(8), dp(4), 0) }
                fun showTh() { thText.text = "Switch at about ${prefs.autoLoudThreshold} dB (lower = switches sooner)" }
                showTh()
                addView(thText)
                addView(SeekBar(this@MainActivity).apply {
                    max = 30; progress = prefs.autoLoudThreshold - 55
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) { if (fromUser) { prefs.autoLoudThreshold = 55 + p; showTh() } }
                        override fun onStartTrackingTouch(sb: SeekBar) {}
                        override fun onStopTrackingTouch(sb: SeekBar) {}
                    })
                })
                autoText = small("")
                addView(autoText)
                addView(small("While the glasses are connected, the phone's mic listens for 1.5 seconds every 45 seconds to measure noise (the green mic dot flashes). Nothing is recorded or saved. It only flips Normal ↔ Loud; if you pick another preset it leaves it alone."))
            }
            divider(this)
            lpSummary = expandable(this, "Glasses button") {
                addView(small("Long press while music plays:"))
                addView(android.widget.RadioGroup(this@MainActivity).apply {
                    for ((i, o) in LongPress.OPTIONS.withIndex()) addView(android.widget.RadioButton(this@MainActivity).apply {
                        id = 1000 + i; text = LongPress.label(o); textSize = 14f; setTextColor(Color.WHITE)
                        buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                        isChecked = prefs.longPressAction == o
                    })
                    setOnCheckedChangeListener { _, id ->
                        prefs.longPressAction = LongPress.OPTIONS[id - 1000]; renderGuide(); renderExtras()
                    }
                })
                handoffText = small("")
                addView(handoffText)
                guide = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, 0) }
                addView(guide)
                addView(small("Measured on this phone. Taps go to the music app that played last; during a call only the single tap reaches the phone."))
            }
            divider(this)
            connSummary = expandable(this, "Connection") {
                addView(toggle("Only when my glasses are connected", prefs.onlyGlasses) { prefs.onlyGlasses = it; BoostService.instance?.evaluate() })
                addView(small("Glasses name contains"))
                addView(EditText(this@MainActivity).apply {
                    setText(prefs.glassesName); setTextColor(Color.WHITE); setHintTextColor(dim); textSize = 15f
                    inputType = InputType.TYPE_CLASS_TEXT; isSingleLine = true
                    addTextChangedListener(object : TextWatcher {
                        override fun afterTextChanged(e: Editable?) { prefs.glassesName = e.toString(); BoostService.instance?.evaluate() }
                        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    })
                })
                outputsText = small("")
                addView(outputsText)
            }
            divider(this)
            val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
            expandable(this, "About & updates", "Version $version") {
                addView(chip("Check for updates", accent) {
                    runCatching {
                        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://github.com/brandon0282/Glasses-Boost/releases/latest")))
                    }.onFailure { status.text = "No browser found to open the releases page." }
                }, LinearLayout.LayoutParams(MATCH_PARENT, dp(40)).apply { topMargin = dp(4) })
                addView(small("Opens the releases page. If a newer .apk is listed, install it over this one; settings are kept."))
                addView(small("Widget: long-press your home screen → Widgets → Glasses Boost. Shows battery, with Say battery, Find and preset buttons."))
                addView(small("Quick Settings tile: swipe down twice → pencil → drag in \"Glasses Boost\". Tap it to cycle presets; long-press to open this screen."))
                addView(small("On-Brand Announcer: it reads messages out loud whenever the glasses are connected. The glasses have no sensor that knows if they're being worn, so it can't tell worn from sitting on a table."))
                addView(small("Ears: these are open-ear speakers. People near you hear Max too, and it's loud right by your ears. Use Max in bursts."))
            }
        })

        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(col) })
        // Android 15+ draws edge-to-edge: keep content clear of the status and navigation bars.
        col.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
            v.setPadding(dp(16), dp(20) + bars.top, dp(16), dp(24) + bars.bottom); insets
        }
    }

    // ---------- small UI kit ----------
    private val raised = Color.parseColor("#2A313C")
    private lateinit var presetHint: TextView
    private lateinit var eqSummary: TextView
    private lateinit var connSummary: TextView
    private lateinit var batteryBig: TextView
    private lateinit var sayButton: Button
    private lateinit var feedback: TextView

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = GradientDrawable().apply { setColor(card); cornerRadius = dp(16).toFloat() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(10) }
    }
    private fun label(t: String, top: Int = 10) = TextView(this).apply {
        text = t.uppercase(); textSize = 11.5f; letterSpacing = 0.06f; setTextColor(dim); typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(top), 0, dp(6))
    }
    private fun small(t: String) = TextView(this).apply { text = t; textSize = 12.5f; setTextColor(dim); setPadding(0, dp(6), 0, 0) }
    private fun chip(t: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 13.5f; setTextColor(Color.WHITE)
        setPadding(dp(6), 0, dp(6), 0); minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
        stateListAnimator = null
        background = GradientDrawable().apply { setColor(color); cornerRadius = dp(10).toFloat() }
        setOnClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK); onClick() }
    }
    private fun toggle(t: String, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = t; textSize = 14.5f; setTextColor(Color.WHITE); isChecked = checked
        setPadding(0, dp(6), 0, dp(6))
        setOnCheckedChangeListener { _, on -> onChange(on) }
    }
    private fun divider(parent: LinearLayout) = parent.addView(View(this).apply { setBackgroundColor(raised) },
        LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(4); bottomMargin = dp(4) })

    /** A tappable header row ("Title  summary  ▾") that shows/hides its body. Returns the summary TextView. */
    private fun expandable(parent: LinearLayout, title: String, summaryText: String = "", body: LinearLayout.() -> Unit): TextView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(0, 0, 0, dp(6)); body() }
        val chevron = TextView(this).apply { text = "▾"; textSize = 16f; setTextColor(dim) }
        val summary = TextView(this).apply { text = summaryText; textSize = 12.5f; setTextColor(dim); setPadding(dp(8), 0, dp(8), 0); maxLines = 1 }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10)); isClickable = true
            addView(TextView(this@MainActivity).apply { text = title; textSize = 15.5f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD })
            addView(summary, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
            summary.gravity = Gravity.END
            addView(chevron)
            setOnClickListener {
                val open = content.visibility != View.VISIBLE
                content.visibility = if (open) View.VISIBLE else View.GONE
                chevron.animate().rotation(if (open) 180f else 0f).setDuration(150).start()
                if (open) { content.alpha = 0f; content.animate().alpha(1f).setDuration(180).start() }
            }
        }
        parent.addView(header); parent.addView(content)
        return summary
    }

    private lateinit var history: HistoryView
    private lateinit var historyText: TextView
    private lateinit var historySummary: TextView
    private lateinit var chargeSummary: TextView
    private lateinit var chargeTime: Button
    private lateinit var leftSummary: TextView
    private lateinit var idleSummary: TextView
    private lateinit var idleText: TextView
    private lateinit var lastSeenText: TextView
    private lateinit var detectText: TextView
    private lateinit var leftCard: LinearLayout
    private lateinit var leftCardText: TextView
    private lateinit var leftCardMaps: Button
    private lateinit var mapsButton: Button
    private lateinit var autoSummary: TextView
    private lateinit var autoText: TextView
    private lateinit var lpSummary: TextView

    private fun renderExtras() {
        val pts = BatteryHistory.load(this)
        history.points = pts
        historyText.text = BatteryHistory.summary(this, prefs.lastBattery)
        historySummary.text = BatteryHistory.drainPerHour(pts)?.let { "~${"%.1f".format(100 / it)} h per charge" } ?: ""
        chargeSummary.text = if (prefs.chargeReminder) ChargeReminder.timeLabel(prefs.chargeMinutes) else "Off"
        chargeTime.text = "Remind at ${ChargeReminder.timeLabel(prefs.chargeMinutes)} (tap to change)"
        val notifyOk = Alerts.canNotify(this)
        leftSummary.text = if (!prefs.leftBehind) "Off" else if (notifyOk) "On" else "Needs notifications"
        if (prefs.chargeReminder && !notifyOk) chargeSummary.text = "Needs notifications"
        idleSummary.text = if (!prefs.idleReminder) "Off" else if (notifyOk) IdleWatch.label(prefs.idleMinutes) else "Needs notifications"
        val tf = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US)
        val due = IdleWatch.dueAt(this)
        idleText.text = when {
            !prefs.idleReminder -> ""
            !IdleWatch.connected(this) -> "Glasses not connected."
            IdleWatch.alerted -> "Reminder shown. It stays quiet until the glasses are used again."
            IdleWatch.lastUsed == 0L || due == 0L -> "Watching."
            else -> "Last used ${tf.format(java.util.Date(IdleWatch.lastUsed))}. Reminder at ${tf.format(java.util.Date(due))} if they stay unused."
        }
        val fmt = java.text.SimpleDateFormat("EEE h:mm a", java.util.Locale.US)
        val hasPlace = !prefs.lastSeenLat.isNaN()
        lastSeenText.text = when {
            prefs.lastSeenTime == 0L -> "Last seen: not yet recorded."
            else -> "Last disconnected: ${fmt.format(java.util.Date(prefs.lastSeenTime))}" + if (hasPlace) " (place saved)" else ""
        }
        if (prefs.rememberPlace && !LeftBehind.hasLocation(this)) lastSeenText.append("\nWaiting for the location permission.")
        mapsButton.visibility = if (hasPlace) View.VISIBLE else View.GONE
        val showLeft = prefs.leftAlertAt > 0
        leftCard.visibility = if (showLeft) View.VISIBLE else View.GONE
        if (showLeft) {
            leftCardText.text = prefs.leftAlertText + if (hasPlace) " Maps shows where your phone was when they dropped off." else ""
            leftCardMaps.visibility = if (hasPlace) View.VISIBLE else View.GONE
        }
        val (dText, dColor) = when {
            !prefs.leftBehind -> "" to 0
            LogWatch.readable() -> "●  Power-off detection: ON\nNo alert when you switch the glasses off." to Color.parseColor("#3FB950")
            LogWatch.running -> "●  Power-off detection: checking…\nIf Android asks about log access, tap Allow." to Color.parseColor("#D29922")
            else -> "●  Power-off detection: OFF\nOpen this app and allow log access, or you'll also get an alert when you switch them off." to Color.parseColor("#D29922")
        }
        detectText.visibility = if (dText.isEmpty()) View.GONE else View.VISIBLE
        detectText.text = dText
        detectText.setTextColor(dColor)
        detectText.background = GradientDrawable().apply { setColor((dColor and 0x00FFFFFF) or 0x22000000); cornerRadius = dp(10).toFloat() }
        val micOk = AutoLoud.permitted(this)
        autoSummary.text = if (!prefs.autoLoud) "Off" else if (!micOk) "Needs mic" else "On"
        val ready = BoostService.instance?.micReady == true
        autoText.text = when {
            !prefs.autoLoud -> ""
            !micOk -> "Waiting for the microphone permission."
            !ready -> "Starting… (if this stays, turn Boost off and on)"
            AutoLoud.lastDb >= 0 -> "Last reading: about ${AutoLoud.lastDb} dB" + if (prefs.autoSwitched) " · switched to Loud automatically" else ""
            else -> "First reading comes within a minute while the glasses are connected."
        }
        lpSummary.text = LongPress.label(prefs.longPressAction).substringBefore(" (")
    }

    private var askedNotify = false
    private fun statusLine() = when {
        BoostService.instance == null -> if (prefs.serviceOn) "Starting…" else "Off"
        !prefs.serviceOn -> "Sound boost off · alerts still on"
        else -> BoostService.status
    }

    private fun askNotify() {
        if (!Alerts.canNotify(this)) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 8)
    }
    private fun askMic() {
        if (!AutoLoud.permitted(this)) requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 9)
        else BoostService.start(this)
    }
    private fun askLocation() {
        if (!LeftBehind.hasLocation(this)) requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION), 10)
        else BoostService.start(this)
    }

    private fun sayBattery() {
        val b = BoostService.instance?.battery
        val said = b?.sayNow() ?: "Turn Boost on first. Battery announcements run with it."
        sayButton.isEnabled = false; sayButton.text = if (b != null) "Speaking…" else "Boost is off"; sayButton.alpha = 0.6f
        feedback.text = (if (b != null) "🔊 " else "") + said
        feedback.visibility = View.VISIBLE
        feedback.alpha = 0f; feedback.animate().alpha(1f).setDuration(200).start()
        sayButton.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).withEndAction {
            sayButton.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }.start()
        sayButton.postDelayed({ sayButton.isEnabled = true; sayButton.text = "Say battery"; sayButton.alpha = 1f; renderBattery() }, 3000)
    }

    private fun askNearby() {
        if (!Battery.permitted(this) && android.os.Build.VERSION.SDK_INT >= 31)
            requestPermissions(arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT), 7)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (prefs.needsService) BoostService.start(this) // picks up mic/location for the background service
        renderBattery(); renderExtras()
    }

    private fun renderBattery() {
        val ok = Battery.permitted(this)
        allowButton.visibility = if (ok) View.GONE else View.VISIBLE
        val last = prefs.lastBattery
        val connected = BoostService.outputs(this).any { prefs.glassesName.isBlank() || it.contains(prefs.glassesName, true) }
        batteryBig.text = if (last >= 0) "$last%" else "—"
        batteryText.text = when {
            !ok -> "Glasses battery: needs Nearby devices permission"
            !connected -> "Glasses battery (last report)\nGlasses not connected"
            last >= 0 -> "Glasses battery\nConnected"
            else -> "Glasses battery\nShows after the next report"
        }
            if (connected) LogWatch.rssi(prefs.glassesName)?.let { dbm ->
            val bars = when { dbm >= -65 -> 4; dbm >= -75 -> 3; dbm >= -83 -> 2; else -> 1 }
            val level = when (bars) { 4, 3 -> Color.parseColor("#3FB950"); 2 -> Color.parseColor("#D29922"); else -> Color.parseColor("#F85149") }
            val sb = android.text.SpannableStringBuilder(batteryText.text).append("  ")
            val glyphs = "▂▄▆█"
            for ((k, g) in glyphs.withIndex()) {
                val st = sb.length; sb.append(g)
                sb.setSpan(android.text.style.ForegroundColorSpan(if (k < bars) level else Color.parseColor("#3A414D")),
                    st, sb.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val st = sb.length; sb.append(" $dbm dBm")
            sb.setSpan(android.text.style.ForegroundColorSpan(level), st, sb.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            batteryText.text = sb
        }
    }

    private fun renderOutputs() {
        val outs = BoostService.outputs(this)
        outputsText.text = "Bluetooth outputs now: " + (outs.joinToString().ifEmpty { "none" })
        connSummary.text = outs.firstOrNull { prefs.glassesName.isBlank() || it.contains(prefs.glassesName, true) } ?: "Not connected"
    }

    private fun pick(m: Mode) {
        if (m != prefs.mode) EventLog.add(this, "Preset: ${m.label}")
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

    private fun renderButtons() {
        modeButtons.forEach { (m, b) ->
            b.background = GradientDrawable().apply {
                setColor(if (m == prefs.mode) accent else raised); cornerRadius = dp(9).toFloat()
            }
        }
        presetHint.text = when (prefs.mode) {
            Mode.NORMAL -> "Normal: the curve measured from the glasses' speakers."
            Mode.LOUD -> "Loud: less bass, more voice clarity, for noisy places."
            Mode.MAX -> "Max: as loud as the speakers go before they distort."
            Mode.CUSTOM -> "Custom: your own equalizer settings."
            Mode.BYPASS -> "Bypass: sound untouched."
        }
        val s = prefs.sound()
        eqSummary.text = if (s == null) "Off" else "Boost ${if (s.boost > 0) "+" else ""}${"%.1f".format(s.boost).removeSuffix(".0")} dB · Squeeze ${s.squeeze.roundToInt()}%"
    }

    private fun render() {
        powerSwitch.isChecked = prefs.serviceOn && BoostService.instance != null
        status.text = statusLine()
        renderButtons()
        val s = prefs.sound() ?: prefs.custom
        sliders.forEach { it.load(s) }
        renderOutputs()
        renderBattery()
        renderFind()
        renderGuide()
        renderExtras()
    }

    override fun onResume() {
        super.onResume()
        BoostService.listener = { runOnUiThread { if (!isFinishing) { status.text = statusLine(); powerSwitch.isChecked = prefs.serviceOn && BoostService.instance != null; renderButtons(); renderBattery(); renderOutputs(); renderExtras() } } }
        Finder.listener = { runOnUiThread { if (!isFinishing) renderFind() } }
        ticker.removeCallbacksAndMessages(null); ticker.postDelayed(tick, 2_000)
        if ((prefs.leftBehind || prefs.chargeReminder || prefs.idleReminder) && !Alerts.canNotify(this) && !askedNotify) { askedNotify = true; askNotify() }
        LogWatch.ensure(this) // must start while the app is on screen (power-off detection + signal meter)
        if (prefs.needsService) BoostService.start(this) // re-grants mic/location to the service after a reboot
        render()
    }

    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { if (!isFinishing) { renderExtras(); renderFind(); renderBattery(); ticker.postDelayed(this, 2_000) } } }

    override fun onPause() {
        ticker.removeCallbacksAndMessages(null)
        BoostService.listener = null
        Finder.listener = null
        super.onPause()
    }
}
