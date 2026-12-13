package dev.bws.glassesboost

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/** Live activity log: newest at the bottom, follows new events as they arrive. */
class LogActivity : Activity() {
    private lateinit var text: TextView
    private lateinit var scroll: ScrollView
    private lateinit var note: TextView
    private val bg = Color.parseColor("#0E1116")
    private val dim = Color.parseColor("#9AA4B2")
    private val accent = Color.parseColor("#1F6FEB")
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg; window.navigationBarColor = bg
        EventLog.init(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(24), dp(16), dp(12)); setBackgroundColor(bg) }
        col.addView(TextView(this).apply { text = "Activity log"; textSize = 26f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD })
        note = TextView(this).apply { textSize = 13f; setTextColor(dim); setPadding(0, dp(4), 0, dp(8)) }
        col.addView(note)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(label: String, color: Int, onClick: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(color); cornerRadius = dp(10).toFloat() }
            setOnClickListener { onClick() }
        }
        row.addView(btn("Copy", accent) {
            val all = EventLog.snapshot().joinToString("\n", transform = EventLog::format)
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Glasses Boost log", all))
            note.text = "Copied ${EventLog.snapshot().size} lines."
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        row.addView(btn("Clear", Color.parseColor("#2A313C")) { EventLog.clear() }, LinearLayout.LayoutParams(0, dp(44), 1f))
        col.addView(row)
        text = TextView(this).apply {
            typeface = Typeface.MONOSPACE; textSize = 12.5f; setTextColor(Color.WHITE); setTextIsSelectable(true)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply { setColor(Color.parseColor("#1A1F27")); cornerRadius = dp(12).toFloat() }
        }
        scroll = ScrollView(this).apply { addView(text, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        col.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(10) })
        setContentView(col)
        col.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
            v.setPadding(dp(16), dp(24) + bars.top, dp(16), dp(12) + bars.bottom); insets
        }
    }

    private fun render() {
        val list = EventLog.snapshot()
        text.text = if (list.isEmpty()) "Nothing yet. Connect the glasses or press their button." else list.joinToString("\n", transform = EventLog::format)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    override fun onResume() {
        super.onResume()
        note.text = if (SystemEvents.permitted(this))
            "Live. 🔘 = glasses button events read from the phone's system log (Android may ask once to allow log access)."
        else "Live app events. Button presses (🔘) need one-time log access, granted from the Mac with the phone plugged in."
        EventLog.listener = { render() }
        SystemEvents.start(this)
        render()
    }

    override fun onPause() {
        EventLog.listener = null
        SystemEvents.stop()
        super.onPause()
    }
}
