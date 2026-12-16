package dev.bws.glassesboost

import android.content.Context

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("boost", Context.MODE_PRIVATE)

    /** The background service also runs with the sound boost off, to keep the glasses alerts and announcements working. */
    val needsService get() = serviceOn || leftBehind || announceConnect || lowWarnings || idleReminder || FindWatch.armed

    var serviceOn: Boolean
        get() = p.getBoolean("service_on", false)
        set(v) { p.edit().putBoolean("service_on", v).apply() }
    var mode: Mode
        get() = runCatching { Mode.valueOf(p.getString("mode", "NORMAL")!!) }.getOrDefault(Mode.NORMAL)
        set(v) { p.edit().putString("mode", v.name).apply(); p.edit().putBoolean("auto_switched", false).apply() }
    var onlyGlasses: Boolean
        get() = p.getBoolean("only_glasses", true)
        set(v) { p.edit().putBoolean("only_glasses", v).apply() }
    var glassesName: String
        get() = p.getString("glasses_name", "AIWA") ?: "AIWA"
        set(v) { p.edit().putString("glasses_name", v).apply() }

    var announceConnect: Boolean
        get() = p.getBoolean("announce_connect", true)
        set(v) { p.edit().putBoolean("announce_connect", v).apply() }
    var lowWarnings: Boolean
        get() = p.getBoolean("low_warnings", true)
        set(v) { p.edit().putBoolean("low_warnings", v).apply() }
    var longPressBattery: Boolean
        get() = p.getBoolean("long_press_battery", true)
        set(v) { p.edit().putBoolean("long_press_battery", v).apply() }
    var handoff: String
        get() = p.getString("handoff", "") ?: ""
        set(v) { p.edit().putString("handoff", v).apply() }
    /** Long press during music: OFF, BATTERY, TIME, TIME_BATTERY, NEXT_TRACK, TOGGLE_LOUD. */
    var longPressAction: String
        get() = p.getString("lp_action", null) ?: if (longPressBattery) "BATTERY" else "OFF"
        set(v) { p.edit().putString("lp_action", v).apply() }

    var leftBehind: Boolean
        get() = p.getBoolean("left_behind", true)
        set(v) { p.edit().putBoolean("left_behind", v).apply() }
    var rememberPlace: Boolean
        get() = p.getBoolean("remember_place", false)
        set(v) { p.edit().putBoolean("remember_place", v).apply() }
    var lastSeenTime: Long
        get() = p.getLong("seen_t", 0L)
        set(v) { p.edit().putLong("seen_t", v).apply() }
    var lastSeenLat: Double
        get() = java.lang.Double.longBitsToDouble(p.getLong("seen_lat", java.lang.Double.doubleToRawLongBits(Double.NaN)))
        set(v) { p.edit().putLong("seen_lat", java.lang.Double.doubleToRawLongBits(v)).apply() }
    var lastSeenLon: Double
        get() = java.lang.Double.longBitsToDouble(p.getLong("seen_lon", java.lang.Double.doubleToRawLongBits(Double.NaN)))
        set(v) { p.edit().putLong("seen_lon", java.lang.Double.doubleToRawLongBits(v)).apply() }

    var autoLoud: Boolean
        get() = p.getBoolean("auto_loud", false)
        set(v) { p.edit().putBoolean("auto_loud", v).apply() }
    var autoLoudThreshold: Int
        get() = p.getInt("auto_loud_db", 70)
        set(v) { p.edit().putInt("auto_loud_db", v).apply() }
    var autoSwitched: Boolean
        get() = p.getBoolean("auto_switched", false)
        set(v) { p.edit().putBoolean("auto_switched", v).apply() }

    var chargeReminder: Boolean
        get() = p.getBoolean("charge_reminder", false)
        set(v) { p.edit().putBoolean("charge_reminder", v).apply() }
    var chargeMinutes: Int // minutes after midnight
        get() = p.getInt("charge_minutes", 21 * 60)
        set(v) { p.edit().putInt("charge_minutes", v).apply() }

    var idleReminder: Boolean
        get() = p.getBoolean("idle_reminder", true)
        set(v) { p.edit().putBoolean("idle_reminder", v).apply() }
    var idleMinutes: Int
        get() = p.getInt("idle_minutes", 60)
        set(v) { p.edit().putInt("idle_minutes", v).apply() }

    /** When the last left-behind alert fired (0 = none showing). Cleared when the glasses reconnect or on Dismiss. */
    var leftAlertAt: Long
        get() = p.getLong("left_alert_at", 0L)
        set(v) { p.edit().putLong("left_alert_at", v).apply() }
    var leftAlertText: String
        get() = p.getString("left_alert_text", "") ?: ""
        set(v) { p.edit().putString("left_alert_text", v).apply() }

    var lastBattery: Int
        get() = p.getInt("last_battery", -1)
        set(v) { p.edit().putInt("last_battery", v).apply() }

    var custom: Sound
        get() {
            val d = Sound.LOUD
            return Sound(
                p.getFloat("c_hp", d.hp), p.getFloat("c_bass", d.bass), p.getFloat("c_mid", d.mid),
                p.getFloat("c_pres", d.pres), p.getFloat("c_treble", d.treble),
                p.getFloat("c_boost", d.boost), p.getFloat("c_squeeze", d.squeeze),
            )
        }
        set(s) {
            p.edit().putFloat("c_hp", s.hp).putFloat("c_bass", s.bass).putFloat("c_mid", s.mid)
                .putFloat("c_pres", s.pres).putFloat("c_treble", s.treble)
                .putFloat("c_boost", s.boost).putFloat("c_squeeze", s.squeeze).apply()
        }

    fun sound(m: Mode = mode): Sound? = when (m) {
        Mode.NORMAL -> Sound.NORMAL
        Mode.LOUD -> Sound.LOUD
        Mode.MAX -> Sound.MAX
        Mode.CUSTOM -> custom
        Mode.BYPASS -> null
    }
}
