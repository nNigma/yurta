package dev.rgb.yurta

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Settings(
    val auto: Boolean = true,
    val minAngle: Int = 5,
    val maxAngle: Int = 110,
    val delaySec: Int = 3,
    val checkPose: Boolean = true,
    val lockRot: Boolean = true,
    /** Прежнее значение lock_screen_allow_rotation ("null" = настройки не было), пусто = не меняли. */
    val lockPrev: String = "",
    /** Мы принудительно повернули внешний дисплей (wm user-rotation), надо отпустить. */
    val rotForced: Boolean = false,
    val clock: Boolean = false,
    val showNotif: Boolean = true,
    val secondOn: Boolean = true,
    val secondTz: String = "Europe/Moscow",
    val pomoOn: Boolean = true,
    val brightness: Int = 2,
    val workMin: Int = 25,
    val breakMin: Int = 5,
)

object Prefs {
    private val _flow = MutableStateFlow(Settings())
    val flow: StateFlow<Settings> = _flow

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("yurta", Context.MODE_PRIVATE)

    fun load(c: Context) {
        val s = sp(c)
        val d = Settings()
        _flow.value = Settings(
            auto = s.getBoolean("auto", d.auto),
            minAngle = s.getInt("min", d.minAngle),
            maxAngle = s.getInt("max", d.maxAngle),
            delaySec = s.getInt("delay", d.delaySec),
            checkPose = s.getBoolean("pose", d.checkPose),
            lockRot = s.getBoolean("lockrot", d.lockRot),
            lockPrev = s.getString("lock_prev", d.lockPrev).orEmpty(),
            rotForced = s.getBoolean("rot_forced", d.rotForced),
            clock = s.getBoolean("clock2", d.clock),
            showNotif = s.getBoolean("notif", d.showNotif),
            secondOn = s.getBoolean("second_on", d.secondOn),
            secondTz = s.getString("tz2", d.secondTz).orEmpty().ifEmpty { d.secondTz },
            pomoOn = s.getBoolean("pomo_on", d.pomoOn),
            brightness = s.getInt("bright2", d.brightness),
            workMin = s.getInt("work", d.workMin),
            breakMin = s.getInt("break", d.breakMin),
        )
    }

    fun update(c: Context, f: (Settings) -> Settings) {
        val n = f(_flow.value)
        _flow.value = n
        sp(c).edit()
            .putBoolean("auto", n.auto)
            .putInt("min", n.minAngle)
            .putInt("max", n.maxAngle)
            .putInt("delay", n.delaySec)
            .putBoolean("pose", n.checkPose)
            .putBoolean("lockrot", n.lockRot)
            .putString("lock_prev", n.lockPrev)
            .putBoolean("rot_forced", n.rotForced)
            .putBoolean("clock2", n.clock)
            .putBoolean("notif", n.showNotif)
            .putBoolean("second_on", n.secondOn)
            .putString("tz2", n.secondTz)
            .putBoolean("pomo_on", n.pomoOn)
            .putInt("bright2", n.brightness)
            .putInt("work", n.workMin)
            .putInt("break", n.breakMin)
            .apply()
    }
}
