package dev.bws.glassesboost

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import java.io.File

/** Every battery report (and every disconnect, stored as -1) so we can graph it and estimate runtime. */
object BatteryHistory {
    data class Point(val t: Long, val level: Int)
    private const val KEEP_MS = 30L * 24 * 3600_000

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "battery_history.csv")

    fun add(ctx: Context, level: Int) {
        val now = System.currentTimeMillis()
        val last = load(ctx).lastOrNull()
        if (last != null && last.level == level && now - last.t < 10 * 60_000) return
        runCatching {
            val f = file(ctx)
            f.appendText("$now,$level\n")
            if (f.length() > 64_000) f.writeText(load(ctx).filter { now - it.t < KEEP_MS }.joinToString("") { "${it.t},${it.level}\n" })
        }
    }

    fun load(ctx: Context): List<Point> = runCatching {
        file(ctx).readLines().mapNotNull { l -> l.split(',').takeIf { it.size == 2 }?.let { Point(it[0].toLong(), it[1].toInt()) } }
    }.getOrDefault(emptyList())

    /** Average % lost per hour while connected, or null until there's enough data (>=10% drop over >=30 min). */
    fun drainPerHour(pts: List<Point>): Double? {
        var drop = 0.0; var hours = 0.0
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            if (a.level < 0 || b.level < 0) continue            // a disconnect breaks the session
            val dt = (b.t - a.t) / 3_600_000.0
            if (dt <= 0 || dt > 4) continue
            if (b.level < a.level) { drop += a.level - b.level; hours += dt } else if (b.level == a.level) hours += dt
        }
        return if (hours >= 0.5 && drop >= 10) drop / hours else null
    }

    fun summary(ctx: Context, current: Int): String {
        val rate = drainPerHour(load(ctx)) ?: return "Runtime estimate appears after a few hours of use (needs at least a 10% drop)."
        val full = 100 / rate
        val left = if (current >= 0) current / rate else -1.0
        return "Uses about ${"%.0f".format(rate)}% per hour, so a full charge lasts about ${"%.1f".format(full)} h" +
            (if (left >= 0) ". At $current%: about ${"%.1f".format(left)} h left." else ".")
    }
}

/** Last 7 days of battery reports: line per connected session, gaps where the glasses were off. */
class HistoryView(ctx: Context) : View(ctx) {
    var points: List<BatteryHistory.Point> = emptyList(); set(v) { field = v; invalidate() }
    private val d = resources.displayMetrics.density
    private val grid = Paint().apply { color = Color.parseColor("#2A313C"); strokeWidth = d }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9AA4B2"); textSize = 10.5f * d }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1F6FEB"); strokeWidth = 2.5f * d; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF") }

    override fun onDraw(c: Canvas) {
        val left = 30 * d; val right = width - 6 * d; val top = 8 * d; val bottom = height - 18 * d
        val now = System.currentTimeMillis(); val from = now - 7L * 24 * 3600_000
        fun x(t: Long) = left + (right - left) * ((t - from).toFloat() / (now - from))
        fun y(l: Int) = bottom - (bottom - top) * (l / 100f)
        for (l in listOf(0, 50, 100)) { c.drawLine(left, y(l), right, y(l), grid); c.drawText("$l%", 0f, y(l) + 4 * d, text) }
        val day = java.text.SimpleDateFormat("EEE", java.util.Locale.US)
        for (i in 0..6) { val t = from + i * 24L * 3600_000 + 12 * 3600_000; c.drawText(day.format(java.util.Date(t)), x(t) - 9 * d, height - 4 * d, text) }
        val pts = points.filter { it.t >= from }
        if (pts.none { it.level >= 0 }) { c.drawText("No battery reports yet", left + 8 * d, (top + bottom) / 2, text); return }
        var path: Path? = null
        for (p in pts) {
            if (p.level < 0) { path?.let { c.drawPath(it, line) }; path = null; continue }
            if (path == null) path = Path().apply { moveTo(x(p.t), y(p.level)) } else path.lineTo(x(p.t), y(p.level))
            c.drawCircle(x(p.t), y(p.level), 2.5f * d, dot)
        }
        path?.let { c.drawPath(it, line) }
    }
}
