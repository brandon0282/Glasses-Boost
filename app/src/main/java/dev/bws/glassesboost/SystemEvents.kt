package dev.bws.glassesboost

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Reads the phone's system log (needs READ_LOGS, granted once with adb) and turns the lines that matter
 * for the glasses into readable events: which button arrived and which app received it.
 */
object SystemEvents {
    private var proc: Process? = null
    private var thread: Thread? = null
    private val seen = HashSet<String>()

    fun permitted(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED

    private val KEY_NAMES = mapOf(
        "KEYCODE_MEDIA_PLAY" to "Play", "KEYCODE_MEDIA_PAUSE" to "Pause", "KEYCODE_MEDIA_PLAY_PAUSE" to "Play/Pause",
        "KEYCODE_MEDIA_NEXT" to "Next track (double tap)", "KEYCODE_MEDIA_PREVIOUS" to "Previous track (triple tap)",
        "KEYCODE_MEDIA_STOP" to "Stop", "KEYCODE_HEADSETHOOK" to "Headset hook",
        "KEYCODE_MEDIA_FAST_FORWARD" to "Fast forward", "KEYCODE_MEDIA_REWIND" to "Rewind",
        "KEYCODE_VOLUME_UP" to "Volume up", "KEYCODE_VOLUME_DOWN" to "Volume down",
    )
    private val HFP_NAMES = mapOf(
        "BVRA" to "Long press → voice assistant request", "A" to "Answer call", "CHUP" to "Hang up / reject call",
        "BLDN" to "Redial last number", "CHLD" to "Call hold / switch", "D" to "Dial", "VTS" to "Keypad tone",
        "NREC" to "Noise reduction off request", "BIEV" to "Battery report", "BIA" to "Indicator setup",
    )

    /** Returns a readable event for one log line, or null if the line isn't interesting. Public for tests. */
    fun parse(line: String): String? {
        Regex("""targetPackage:(\S+) reason:action=ACTION_DOWN;code=(KEYCODE_\w+)""").find(line)?.let { m ->
            if (!line.contains("callingPackage:com.android.bluetooth")) return null
            val key = m.groupValues[2]
            return "Button: ${KEY_NAMES[key] ?: key} → sent to ${appName(m.groupValues[1])}"
        }
        if (line.contains("drop auto play for the first key send(press)"))
            return "Button: Play → dropped by OnePlus (first Play after connecting is ignored)"
        Regex("""BTA_AG_AT_(\w+?)_EVT""").find(line)?.let { m ->
            val n = m.groupValues[1]
            if (n == "CLCC" || n == "CBC" || n == "COPS" || n == "CNUM" || n == "BIEV" || n == "BIA" || n == "CMER" || n == "BRSF" || n == "BAC" || n == "BCS" || n == "CIND") return null
            return "Glasses (hands-free): ${HFP_NAMES[n] ?: "AT+$n"}"
        }
        Regex("""act=android\.intent\.action\.VOICE_COMMAND.*?cmp=([\w.]+)/""").find(line)?.let { m ->
            return "Voice button opened ${appName(m.groupValues[1])}"
        }
        return null
    }

    private fun appName(pkg: String) = when {
        pkg.contains("spotify") -> "Spotify"
        pkg.contains("audible") -> "Audible"
        pkg.contains("youtube") -> "YouTube"
        pkg.contains("onbrandauto") -> "onbrandAUTO"
        pkg.contains("macrodroid") -> "MacroDroid"
        pkg.contains("chatgpt") -> "ChatGPT"
        pkg.contains("pocketcasts") -> "Pocket Casts"
        else -> pkg
    }

    /** Start following the system log (backfilling ~10 minutes). Safe to call repeatedly. */
    fun start(ctx: Context) {
        if (thread != null || !permitted(ctx)) return
        val app = ctx.applicationContext
        thread = Thread {
            try {
                val since = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                    .format(Calendar.getInstance().apply { add(Calendar.MINUTE, -10) }.time)
                val p = ProcessBuilder("logcat", "-v", "time", "-T", since,
                    "MediaSessionService:V", "bt_btif_hf:V", "ActivityTaskManager:I", "oplus_btif_rc:V", "*:S")
                    .redirectErrorStream(true).start()
                proc = p
                BufferedReader(InputStreamReader(p.inputStream)).useLines { lines ->
                    for (line in lines) {
                        val ev = parse(line) ?: continue
                        val key = line.take(18) + ev // timestamp + event: avoids duplicates on re-open
                        if (!seen.add(key)) continue
                        EventLog.add(app, ev, system = true)
                    }
                }
            } catch (_: Throwable) {
            } finally { proc = null; thread = null }
        }.apply { isDaemon = true; start() }
    }

    fun stop() { runCatching { proc?.destroy() }; proc = null; thread = null }
}
