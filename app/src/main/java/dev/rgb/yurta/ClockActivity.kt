package dev.rgb.yurta

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Свои «AOD»-часы: чёрный фон, минимальная яркость, горизонтально, закрываются вместе с домиком. */
class ClockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overridePendingTransition(0, 0)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.also {
            it.screenBrightness = (Prefs.flow.value.brightness / 100f).coerceIn(0.01f, 1f)
        }
        setContent { Clock(onTap = { finish() }) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Yurta.state.collect { st ->
                    if (st.checked && st.override == null) finish()
                }
            }
        }
    }
}

private val DIM = Color(0xFFC8C8C8)
private val MID = Color(0xFFFFFFFF)

@Composable
private fun Clock(onTap: () -> Unit) {
    val set by Prefs.flow.collectAsState()
    val pomo by Pomodoro.state.collectAsState()
    val notifs by NotifStore.items.collectAsState()
    var now by remember { mutableStateOf(Date()) }
    val running = pomo.phase != PomoPhase.IDLE
    LaunchedEffect(running) {
        while (true) {
            now = Date()
            delay(if (running) 1000 else 15_000)
        }
    }
    // Сдвиг раз в минуту от выгорания OLED.
    val minute = (now.time / 60_000).toInt()
    val dx = ((minute * 37) % 41 - 20).dp
    val dy = ((minute * 53) % 31 - 15).dp
    val noRipple = remember { MutableInteractionSource() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(interactionSource = noRipple, indication = null) { onTap() }
            .padding(32.dp),
    ) {
        Column(
            Modifier.align(Alignment.Center).offset(dx, dy),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(56.dp), verticalAlignment = Alignment.CenterVertically) {
                BigClock(now, TimeZone.getDefault(), SimpleDateFormat("EEEE, d MMMM", Locale("ru")).format(now))
                if (set.secondOn) {
                    BigClock(now, TimeZone.getTimeZone(set.secondTz), cityName(set.secondTz))
                }
            }
            if (set.showNotif && notifs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Уведомления: ${notifs.size}", color = DIM, fontSize = 20.sp)
                    notifs.take(4).forEach {
                        Text(
                            it.app + if (it.title.isNotEmpty()) " · ${it.title}" else "",
                            color = MID, fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        // Помидор: касание запускает, повторное касание сбрасывает. Не закрывает часы.
        if (set.pomoOn) Text(
            when (pomo.phase) {
                PomoPhase.IDLE -> "🍅 ${set.workMin}:00 · старт"
                PomoPhase.WORK -> "🍅 %d:%02d".format(pomo.remainingSec() / 60, pomo.remainingSec() % 60)
                PomoPhase.BREAK -> "☕ %d:%02d".format(pomo.remainingSec() / 60, pomo.remainingSec() % 60)
            } + if (pomo.done > 0) "   ×${pomo.done}" else "",
            color = if (running) MID else DIM,
            fontSize = 30.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    if (running) Pomodoro.stop() else Pomodoro.start(set.workMin)
                },
        )
    }
}

private fun cityName(id: String) = id.substringAfter('/').replace('_', ' ')

@Composable
private fun BigClock(now: Date, tz: TimeZone, caption: String) {
    val f = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = tz }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(f.format(now), color = MID, fontSize = 100.sp, fontWeight = FontWeight.Normal)
        Text(caption, color = DIM, fontSize = 26.sp)
    }
}
