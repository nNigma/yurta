package dev.rgb.yurta

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Проверка положения по акселерометру: телефон стоит «домиком» на столе, а не лежит в руке
 * книжкой и не стоит «ноутбуком». Оси акселерометра: x вдоль короткой кромки, y вдоль длинной.
 */
object Posture {
    // Пороги и знак подобраны по логам с телефона, см. CHAT_LOG.md.
    const val MAX_Y_RATIO = 0.35f   // длинная ось горизонтальна: |gy|/|g| меньше
    const val MIN_X_RATIO = 0.4f    // шарнир сверху: |gx|/|g| больше
    const val TENT_SIGN = -1        // знак gx, когда шарнир сверху (замер: домик gx=-8.98)
    const val MAX_JITTER = 0.12f    // м/с²: средний разброс вектора за окно (стол 0.01-0.03, рука 0.07-0.98)

    private class Sample(val t: Long, val x: Float, val y: Float, val z: Float)

    private val buf = ArrayDeque<Sample>()

    @Synchronized fun clear() = buf.clear()

    @Synchronized fun add(t: Long, x: Float, y: Float, z: Float, keepMs: Long) {
        buf.addLast(Sample(t, x, y, z))
        while (buf.isNotEmpty() && t - buf.first().t > keepMs) buf.removeFirst()
    }

    data class Result(
        val ok: Boolean,
        val text: String,
        val gx: Float = 0f, val gy: Float = 0f, val gz: Float = 0f,
        val jitter: Float = 0f,
    ) {
        fun log() = "g=(%.2f, %.2f, %.2f) jitter=%.2f ok=%s".format(gx, gy, gz, jitter, ok)
    }

    @Synchronized fun evaluate(now: Long, windowMs: Long): Result {
        val w = buf.filter { now - it.t <= windowMs }
        if (w.size < 5 || now - w.first().t < windowMs * 0.8) return Result(false, "собираю данные акселерометра")
        val n = w.size.toFloat()
        val mx = w.sumOf { it.x.toDouble() }.toFloat() / n
        val my = w.sumOf { it.y.toDouble() }.toFloat() / n
        val mz = w.sumOf { it.z.toDouble() }.toFloat() / n
        val g = sqrt(mx * mx + my * my + mz * mz)
        if (g < 1f) return Result(false, "нет данных о гравитации")
        val jitter = w.sumOf {
            val dx = it.x - mx; val dy = it.y - my; val dz = it.z - mz
            sqrt((dx * dx + dy * dy + dz * dz).toDouble())
        }.toFloat() / n
        fun r(ok: Boolean, t: String) = Result(ok, t, mx, my, mz, jitter)
        return when {
            abs(my) / g >= MAX_Y_RATIO -> r(false, "не домик: длинная кромка не лежит горизонтально")
            abs(mx) / g <= MIN_X_RATIO || mx * TENT_SIGN <= 0 -> r(false, "не домик: шарнир не сверху")
            jitter > MAX_JITTER -> r(false, "не домик: телефон двигается, похоже на руку")
            else -> r(true, "стоит домиком")
        }
    }
}
