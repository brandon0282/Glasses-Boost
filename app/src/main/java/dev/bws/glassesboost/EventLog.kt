package dev.bws.glassesboost

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** In-app activity log: the app's own events plus (optionally) glasses button events read from the system log. */
object EventLog {
    data class Entry(val time: Long, val text: String, val system: Boolean = false)

    private const val MAX = 400
    private val entries = ArrayDeque<Entry>()
    private val main = Handler(Looper.getMainLooper())
    private var file: File? = null
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    var listener: (() -> Unit)? = null

    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.applicationContext.filesDir, "activity.log")
        file = f
        runCatching {
            f.readLines().takeLast(MAX).forEach { line ->
                val p = line.split('\t', limit = 3)
                if (p.size == 3) entries.addLast(Entry(p[0].toLong(), p[2], p[1] == "s"))
            }
        }
    }

    fun add(ctx: Context, text: String, system: Boolean = false) {
        init(ctx)
        if (!system) android.util.Log.i("GlassesBoost", text)
        val e = Entry(System.currentTimeMillis(), text, system)
        synchronized(entries) {
            entries.addLast(e)
            while (entries.size > MAX) entries.removeFirst()
        }
        runCatching {
            val f = file!!
            f.appendText("${e.time}\t${if (system) "s" else "a"}\t${text.replace('\n', ' ')}\n")
            if (f.length() > 200_000) f.writeText(snapshot().joinToString("") { "${it.time}\t${if (it.system) "s" else "a"}\t${it.text}\n" })
        }
        main.post { listener?.invoke() }
    }

    fun snapshot(): List<Entry> = synchronized(entries) { entries.toList() }
    fun clear() { synchronized(entries) { entries.clear() }; runCatching { file?.writeText("") }; main.post { listener?.invoke() } }
    fun format(e: Entry) = "${fmt.format(Date(e.time))}  ${if (e.system) "🔘 " else ""}${e.text}"
}
