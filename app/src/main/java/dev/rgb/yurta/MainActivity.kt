package dev.rgb.yurta

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        YurtaService.start(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Scaffold { pad -> Screen(Modifier.padding(pad)) }
            }
        }
    }
}

@Composable
private fun Screen(modifier: Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by Yurta.state.collectAsState()
    val sh by ShizukuBridge.status.collectAsState()
    val set by Prefs.flow.collectAsState()

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        while (true) {
            ShizukuBridge.refresh()
            if (ShizukuBridge.status.value == ShizukuStatus.READY) Yurta.refresh()
            delay(2000)
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Yurta", style = MaterialTheme.typography.headlineMedium)

        Block("Shizuku") {
            Text(
                when (sh) {
                    ShizukuStatus.NOT_RUNNING -> "Не запущен. Запусти Shizuku (по adb после перезагрузки)."
                    ShizukuStatus.NO_PERMISSION -> "Запущен, но разрешения нет."
                    ShizukuStatus.CONNECTING -> "Разрешение есть, подключаюсь…"
                    ShizukuStatus.READY -> "Готов, разрешение выдано."
                }
            )
            if (sh == ShizukuStatus.NO_PERMISSION) {
                Button({ ShizukuBridge.requestPermission() }) { Text("Выдать разрешение") }
            }
        }

        Block("Автоматика") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Авто", Modifier.weight(1f))
                Switch(set.auto, { v -> Prefs.update(ctx) { it.copy(auto = v) } })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Проверять положение (акселерометр)", Modifier.weight(1f))
                Switch(set.checkPose, { v -> Prefs.update(ctx) { it.copy(checkPose = v) } })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Горизонтальный экран блокировки", Modifier.weight(1f))
                Switch(set.lockRot, { v -> Prefs.update(ctx) { it.copy(lockRot = v) } })
            }
            if (set.lockPrev.isNotEmpty()) {
                OutlinedButton(
                    { scope.launch(Dispatchers.Default) { Yurta.restoreRotation() } },
                    Modifier.fillMaxWidth(),
                    enabled = sh == ShizukuStatus.READY,
                ) { Text("Вернуть поворот блокировки как было (было: ${set.lockPrev})") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Свои часы вместо AOD (запасной вариант)", Modifier.weight(1f))
                Switch(set.clock, { v -> Prefs.update(ctx) { it.copy(clock = v) } })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Уведомления на часах", Modifier.weight(1f))
                Switch(set.showNotif, { v -> Prefs.update(ctx) { it.copy(showNotif = v) } })
            }
            OutlinedButton(
                { ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) },
                Modifier.fillMaxWidth(),
            ) { Text("Доступ к уведомлениям (нужен для списка)") }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Вторые часы", Modifier.weight(1f))
                Switch(set.secondOn, { v -> Prefs.update(ctx) { it.copy(secondOn = v) } })
            }
            if (set.secondOn) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Asia/Almaty" to "Алматы", "Europe/Moscow" to "Москва", "UTC" to "UTC",
                        "Europe/London" to "Лондон", "America/New_York" to "Нью-Йорк", "Asia/Dubai" to "Дубай", "Asia/Tokyo" to "Токио")
                        .forEach { (id, name) ->
                            FilterChip(set.secondTz == id, { Prefs.update(ctx) { it.copy(secondTz = id) } }, { Text(name) })
                        }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Помидор", Modifier.weight(1f))
                Switch(set.pomoOn, { v -> Prefs.update(ctx) { it.copy(pomoOn = v) } })
            }
            Labeled("Яркость часов: ${set.brightness}%", set.brightness.toFloat(), 1f..100f) { v ->
                Prefs.update(ctx) { it.copy(brightness = v.roundToInt()) }
            }
            Labeled("Помидор: работа ${set.workMin} мин", set.workMin.toFloat(), 5f..60f) { v ->
                Prefs.update(ctx) { it.copy(workMin = v.roundToInt()) }
            }
            Labeled("Перерыв ${set.breakMin} мин", set.breakMin.toFloat(), 1f..30f) { v ->
                Prefs.update(ctx) { it.copy(breakMin = v.roundToInt()) }
            }
            Labeled("Минимальный угол: ${set.minAngle}°", set.minAngle.toFloat(), 0f..170f) { v ->
                Prefs.update(ctx) { it.copy(minAngle = v.roundToInt().coerceAtMost(it.maxAngle - 5)) }
            }
            Labeled("Максимальный угол: ${set.maxAngle}°", set.maxAngle.toFloat(), 10f..180f) { v ->
                Prefs.update(ctx) { it.copy(maxAngle = v.roundToInt().coerceAtLeast(it.minAngle + 5)) }
            }
            Labeled("Задержка стабилизации: ${set.delaySec} с", set.delaySec.toFloat(), 1f..10f) { v ->
                Prefs.update(ctx) { it.copy(delaySec = v.roundToInt()) }
            }
        }

        Block("Состояние") {
            Text("Положение: ${st.verdict ?: "…"}", style = MaterialTheme.typography.titleSmall)
            Text("Угол шарнира: ${st.angle?.let { "${it.roundToInt()}°" } ?: "нет данных"}")
            Text("Base-состояние: ${st.base ?: "?"}")
            Text(
                "Override: " + when {
                    !st.checked -> "не проверен"
                    st.override != null -> "активен (${st.override})"
                    else -> "не активен"
                }
            )
            st.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                { scope.launch(Dispatchers.Default) { Yurta.apply() } },
                Modifier.weight(1f),
                enabled = sh == ShizukuStatus.READY,
            ) { Text("Включить сейчас") }
            OutlinedButton(
                { scope.launch(Dispatchers.Default) { Yurta.reset() } },
                Modifier.weight(1f),
                enabled = sh == ShizukuStatus.READY,
            ) { Text("Сбросить") }
        }
        OutlinedButton(
            {
                ctx.startActivity(
                    Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName)
                )
            },
            Modifier.fillMaxWidth(),
        ) { Text("Настройки уведомлений") }
    }
}

@Composable
private fun Block(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Labeled(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label)
        Slider(value, onChange, valueRange = range)
    }
}
