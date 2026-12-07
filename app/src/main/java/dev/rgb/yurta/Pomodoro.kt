package dev.rgb.yurta

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class PomoPhase { IDLE, WORK, BREAK }

data class PomoState(val phase: PomoPhase = PomoPhase.IDLE, val endAt: Long = 0L, val done: Int = 0) {
    fun remainingSec(now: Long = SystemClock.elapsedRealtime()): Int =
        if (phase == PomoPhase.IDLE) 0 else ((endAt - now + 999) / 1000).toInt().coerceAtLeast(0)
}

/** Помидор: работа → перерыв → стоп. Завершение фаз отслеживает сервис (checkFinish раз в секунду). */
object Pomodoro {
    private val _state = MutableStateFlow(PomoState())
    val state: StateFlow<PomoState> = _state

    fun start(workMin: Int) {
        _state.value = PomoState(PomoPhase.WORK, SystemClock.elapsedRealtime() + workMin * 60_000L, _state.value.done)
    }

    fun stop() {
        _state.value = PomoState(PomoPhase.IDLE, 0, _state.value.done)
    }

    /** Возвращает завершённую фазу или null. Перерыв стартует сам, после него стоп. */
    fun checkFinish(breakMin: Int): PomoPhase? {
        val s = _state.value
        if (s.phase == PomoPhase.IDLE || SystemClock.elapsedRealtime() < s.endAt) return null
        return when (s.phase) {
            PomoPhase.WORK -> {
                _state.value = PomoState(PomoPhase.BREAK, SystemClock.elapsedRealtime() + breakMin * 60_000L, s.done + 1)
                PomoPhase.WORK
            }
            else -> {
                _state.value = PomoState(PomoPhase.IDLE, 0, s.done)
                PomoPhase.BREAK
            }
        }
    }
}
