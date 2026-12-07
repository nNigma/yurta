package dev.rgb.yurta

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class YurtaState(
    val angle: Float? = null,
    val base: String? = null,
    /** Имя состояния, форсированного override, либо null, если override не активен. */
    val override: String? = null,
    val checked: Boolean = false,
    val lastError: String? = null,
    /** Вердикт проверки положения для экрана: «стоит домиком» или причина. */
    val verdict: String? = null,
    )

/** Команды device_state и общее состояние для сервиса, плитки и экрана. */
object Yurta {
    private const val TAG = "Yurta"
    private val _state = MutableStateFlow(YurtaState())
    val state: StateFlow<YurtaState> = _state
    private val mutex = Mutex()
    private var appCtx: android.content.Context? = null

    fun init(c: android.content.Context) { appCtx = c.applicationContext }

    fun setVerdict(v: String?) = _state.update { if (it.verdict == v) it else it.copy(verdict = v) }

    /**
     * Включает поворот экрана блокировки (system lock_screen_allow_rotation=1), иначе AOD во внешнем
     * экране остаётся вертикальным. Прежнее значение запоминаем, restoreRotation его возвращает.
     */
    suspend fun ensureRotation() {
        val c = appCtx ?: return
        val s = Prefs.flow.value
        if (!s.lockRot) return
        val cur = run("settings", "get", "system", "lock_screen_allow_rotation")?.trim() ?: return
        if (cur == "1") return
        if (s.lockPrev.isEmpty() && !zeroedByUs) Prefs.update(c) { it.copy(lockPrev = cur.ifEmpty { "null" }) }
        Log.i(TAG, "lock_screen_allow_rotation было '$cur', ставлю 1")
        run("settings", "put", "system", "lock_screen_allow_rotation", "1")
        zeroedByUs = false
    }

    private var zeroedByUs = false

    /**
     * Сложенный телефон: пока поворот блокировки разрешён, AOD остаётся горизонтальным от домика.
     * Запрещаем поворот (0), следующий ensureRotation перед домиком вернёт 1.
     */
    suspend fun forbidRotationForClosed() {
        if (!Prefs.flow.value.lockRot) return
        if (run("settings", "put", "system", "lock_screen_allow_rotation", "0") != null) zeroedByUs = true
    }

    /**
     * Блокировка, случившаяся в другой позе (например в «книжке»), поднимает AOD на внешнем экране
     * в портрете, и lock_screen_allow_rotation это не лечит. Поэтому после override поворачиваем
     * внешний дисплей (он становится display 0) в альбомный режим принудительно, 270° (замер на Fold 7).
     */
    private suspend fun forceLandscape() {
        val c = appCtx ?: return
        if (!Prefs.flow.value.lockRot) return
        Log.i(TAG, "wm user-rotation -d 0 lock 3")
        if (run("wm", "user-rotation", "-d", "0", "lock", "3") != null) Prefs.update(c) { it.copy(rotForced = true) }
    }

    /** Отпускает поворот на обоих дисплеях; вызывать, пока внешний дисплей ещё display 0 (до reset). */
    suspend fun releaseLandscape() {
        val c = appCtx ?: return
        if (!Prefs.flow.value.rotForced) return
        Log.i(TAG, "wm user-rotation free (display 0 и 1)")
        run("wm", "user-rotation", "-d", "0", "free")
        run("wm", "user-rotation", "-d", "1", "free")
        Prefs.update(c) { it.copy(rotForced = false) }
    }

    /** Возвращает lock_screen_allow_rotation к значению до приложения. */
    suspend fun restoreRotation(): Boolean {
        val c = appCtx ?: return false
        val prev = Prefs.flow.value.lockPrev
        if (prev.isEmpty()) return false
        val ok = if (prev == "null") run("settings", "delete", "system", "lock_screen_allow_rotation") != null
        else run("settings", "put", "system", "lock_screen_allow_rotation", prev) != null
        if (ok) Prefs.update(c) { it.copy(lockPrev = "") }
        return ok
    }

    /** Запускает часы на внешнем экране (из shell, чтобы обойти запрет запуска из фона). */
    suspend fun launchClock() {
        Log.i(TAG, "запускаю свои часы")
        run("am", "start", "-n", "dev.rgb.yurta/.ClockActivity")
    }

    fun setAngle(a: Float) = _state.update { it.copy(angle = a) }

    private suspend fun run(vararg args: String): String? {
        val r = ShizukuBridge.exec(*args)
        if (r == null) {
            _state.update { it.copy(lastError = "Shizuku недоступен") }
            return null
        }
        if (r.first != 0) {
            Log.w(TAG, "${args.joinToString(" ")} → код ${r.first}: ${r.second.trim()}")
            _state.update { it.copy(lastError = "Код ${r.first}: ${r.second.trim().take(80)}") }
            return null
        }
        _state.update { it.copy(lastError = null) }
        return r.second
    }

    /** Выставить override CLOSED (внешний экран активен). */
    suspend fun apply(): Boolean = mutex.withLock {
        ensureRotation()
        Log.i(TAG, "apply: cmd device_state state 1 (TENT)")
        val ok = run("cmd", "device_state", "state", "1") != null
        if (ok) {
            kotlinx.coroutines.delay(1200)
            forceLandscape()
        }
        refreshLocked()
        ok
    }

    /** Будит экран: после смены дисплея на внутренний он иногда остаётся погашенным. */
    suspend fun wake() {
        run("input", "keyevent", "KEYCODE_WAKEUP")
    }

    /** Гасит экран: после складывания из домика AOD перерисовывается в вертикальный. */
    suspend fun sleep() {
        run("input", "keyevent", "KEYCODE_SLEEP")
    }

    suspend fun reset(): Boolean = mutex.withLock {
        Log.i(TAG, "reset: cmd device_state state reset")
        releaseLandscape()
        val ok = run("cmd", "device_state", "state", "reset") != null
        refreshLocked()
        ok
    }

    suspend fun refresh() = mutex.withLock { refreshLocked() }

    private suspend fun refreshLocked() {
        val out = run("cmd", "device_state", "state") ?: return
        val name = Regex("name='([A-Z_]+)'")
        var committed: String? = null
        var base: String? = null
        var ov: String? = null
        for (line in out.lines()) {
            val n = name.find(line)?.groupValues?.get(1)
            when {
                line.startsWith("Override state") -> ov = n ?: "?"
                line.startsWith("Base state") -> base = n
                line.startsWith("Committed state") -> committed = n
            }
        }
        _state.update { it.copy(base = base ?: committed, override = ov, checked = true) }
        Log.i(TAG, "state: base=${base ?: committed} override=$ov")
    }
}
