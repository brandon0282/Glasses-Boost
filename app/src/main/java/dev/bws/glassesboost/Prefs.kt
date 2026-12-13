package dev.bws.glassesboost

import android.content.Context

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("boost", Context.MODE_PRIVATE)

    var serviceOn: Boolean
        get() = p.getBoolean("service_on", false)
        set(v) { p.edit().putBoolean("service_on", v).apply() }
    var mode: Mode
        get() = runCatching { Mode.valueOf(p.getString("mode", "NORMAL")!!) }.getOrDefault(Mode.NORMAL)
        set(v) { p.edit().putString("mode", v.name).apply() }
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
