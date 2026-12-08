package dev.rgb.yurta

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class YurtaService : Service(), SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var sm: SensorManager
    private lateinit var nm: NotificationManager

    // Якорь стабильности: угол, от которого отклонились меньше чем на 5° с момента anchorAt.
    private var anchor: Float? = null
    private var anchorAt = 0L
    private var lastApply = 0L
    private var lastReset = 0L
    private var lastCheck = 0L
    // override поставила автоматика, значит и снимать при выходе из диапазона её дело
    private var autoApplied = false
    private var lastText = ""
    private var accelOn = false
    private var accel: Sensor? = null
    private var lastPoseLog = 0L

    // Экран погас (в том числе ушёл в AOD): в домике снова показываем свои часы.
    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val s = Prefs.flow.value
            if (s.clock && s.auto && autoApplied && Yurta.state.value.override != null) {
                scope.launch { Yurta.launchClock() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF))
        Prefs.load(this)
        ShizukuBridge.init(this)
        sm = getSystemService(SensorManager::class.java)
        nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Yurta", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(NOTIF_ID, buildNotification("Запуск…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)

        val sensor = sm.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE, true)
            ?: sm.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
        if (sensor == null) {
            Log.e(TAG, "датчик угла шарнира не найден")
        } else {
            sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            // датчик on-change: просим отдать текущее значение, иначе угол неизвестен до движения шарнира
            sm.flush(this)
            accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            Log.i(TAG, "сервис стартовал, датчик: ${sensor.name} wakeup=${sensor.isWakeUpSensor}")
        }
        scope.launch {
            while (true) {
                try {
                    tick()
                } catch (e: Throwable) {
                    Log.w(TAG, "tick: ${e.message}")
                }
                delay(1000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        sm.unregisterListener(this)
        scope.cancel()
        super.onDestroy()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun setAccel(on: Boolean) {
        val a = accel ?: return
        if (on == accelOn) return
        accelOn = on
        if (on) {
            Posture.clear()
            sm.registerListener(this, a, SensorManager.SENSOR_DELAY_UI)
            Log.i(TAG, "акселерометр: подписался")
        } else {
            sm.unregisterListener(this, a)
            Posture.clear()
            Log.i(TAG, "акселерометр: отписался")
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val now = SystemClock.elapsedRealtime()
            Posture.add(now, e.values[0], e.values[1], e.values[2], 15_000)
            return
        }
        val a = e.values[0]
        Yurta.setAngle(a)
        val now = SystemClock.elapsedRealtime()
        val an = anchor
        if (an == null || abs(a - an) > 5f) {
            anchor = a
            anchorAt = now
        }
    }

    private fun pomodoroTick() {
        val set = Prefs.flow.value
        val ended = Pomodoro.checkFinish(set.breakMin) ?: return
        val msg = if (ended == PomoPhase.WORK) "Помидор готов: перерыв ${set.breakMin} мин" else "Перерыв закончился"
        Log.i(TAG, msg)
        getSystemService(android.os.Vibrator::class.java)
            ?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 400), -1))
        nm.createNotificationChannel(NotificationChannel(ALERT_CHANNEL, "Помидор", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(
            NOTIF_ID + 1,
            Notification.Builder(this, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Yurta")
                .setContentText(msg)
                .setAutoCancel(true)
                .build()
        )
    }

    private suspend fun tick() {
        pomodoroTick()
        ShizukuBridge.refresh()
        val now = SystemClock.elapsedRealtime()
        val s = Prefs.flow.value
        val sh = ShizukuBridge.status.value
        var d = Yurta.state.value
        // Если датчик ещё не прислал угол (он on-change), по base-состоянию HALF_OPENED считаем,
        // что телефон полураскрыт: решает проверка по акселерометру.
        val a = d.angle ?: if (d.base == "HALF_OPENED") ASSUMED_ANGLE else null

        val inRangeNow = a != null && a >= s.minAngle && a <= s.maxAngle
        val needPose = s.auto && s.checkPose && inRangeNow && d.override == null
        setAccel(needPose)
        var pose: Posture.Result? = null
        if (needPose) {
            pose = Posture.evaluate(now, s.delaySec * 1000L)
            if (now - lastPoseLog >= 2000) {
                lastPoseLog = now
                Log.d(TAG, "pose ${pose.log()} angle=${a?.roundToInt()} ${pose.text}")
            }
        }
        Yurta.setVerdict(
            when {
                !s.auto -> "автоматика выключена"
                a == null -> "нет данных угла шарнира"
                !inRangeNow -> "не домик: угол ${a.roundToInt()}° вне диапазона от ${s.minAngle}° до ${s.maxAngle}°"
                d.override != null -> "внешний экран включён"
                !s.checkPose -> "проверка положения выключена, смотрю только угол"
                else -> pose?.text
            }
        )

        if (sh == ShizukuStatus.READY && s.auto && a != null) {
            val inRange = inRangeNow
            if (inRange) {
                if (now - lastCheck >= 30_000 || !d.checked) {
                    lastCheck = now
                    Yurta.refresh()
                    d = Yurta.state.value
                }
                val stable = now - anchorAt >= s.delaySec * 1000L
                val poseOk = !s.checkPose || pose?.ok == true
                if (stable && poseOk && d.override == null && now - lastApply >= 5_000) {
                    lastApply = now
                    lastCheck = now
                    Log.i(TAG, "угол ${a.roundToInt()}° стабилен, ${pose?.log() ?: "без проверки положения"}, ставлю override")
                    if (Yurta.apply()) {
                        autoApplied = true
                        if (s.clock) Yurta.launchClock()
                    }
                    d = Yurta.state.value
                }
            } else if (autoApplied && now - lastReset >= 5_000) {
                lastReset = now
                Log.i(TAG, "угол ${a.roundToInt()}° вне диапазона, снимаю override")
                Yurta.reset()
                d = Yurta.state.value
                if (d.override == null) {
                    autoApplied = false
                    // Экран при смене дисплея мог остаться погашенным (часы держали его включённым): будим дважды.
                    Yurta.wake()
                    delay(800)
                    Yurta.wake()
                    // Сложили: AOD остался бы горизонтальным от домика. Гасим экран, чтобы он перерисовался вертикальным.
                    Yurta.refresh()
                    Log.i(TAG, "после сброса base=${Yurta.state.value.base}")
                    if (Yurta.state.value.base == "CLOSED") {
                        Yurta.forbidRotationForClosed()
                        delay(2500)
                        Log.i(TAG, "гашу экран, чтобы AOD стал вертикальным")
                        Yurta.sleep()
                    }
                }
            }
            if (d.override == null && d.checked) {
                autoApplied = false
                // система сама сняла override (например, сложили): отпускаем принудительный поворот
                if (Prefs.flow.value.rotForced) Yurta.releaseLandscape()
            }
        }
        updateNotification(sh, s, d)
    }

    private fun updateNotification(sh: ShizukuStatus, s: Settings, d: YurtaState) {
        val angle = d.angle?.let { "${it.roundToInt()}°" } ?: "угол ?"
        val text = when (sh) {
            ShizukuStatus.NOT_RUNNING -> "Shizuku не запущен · $angle"
            ShizukuStatus.NO_PERMISSION -> "Нет разрешения Shizuku · $angle"
            ShizukuStatus.CONNECTING -> "Подключаюсь к Shizuku · $angle"
            ShizukuStatus.READY -> {
                val ov = if (d.override != null) "внешний экран включён" else "override выкл"
                "${if (s.auto) "Авто" else "Авто выкл"} · $angle · $ov"
            }
        }
        if (text != lastText) {
            lastText = text
            nm.notify(NOTIF_ID, buildNotification(text, sh == ShizukuStatus.NOT_RUNNING))
        }
    }

    private fun buildNotification(text: String, shizukuDown: Boolean = false): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Yurta")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (shizukuDown) {
            packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { li ->
                val sp = PendingIntent.getActivity(this, 1, li, PendingIntent.FLAG_IMMUTABLE)
                b.addAction(Notification.Action.Builder(null, "Открыть Shizuku", sp).build())
            }
        }
        return b.build()
    }

    companion object {
        private const val TAG = "Yurta"
        private const val CHANNEL = "yurta"
        private const val ALERT_CHANNEL = "yurta_alert"
        private const val NOTIF_ID = 1
        private const val ASSUMED_ANGLE = 90f

        fun start(c: Context) {
            c.startForegroundService(Intent(c, YurtaService::class.java))
        }
    }
}
