package dev.rgb.yurta

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class YurtaTile : TileService() {
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        s.launch {
            combine(Yurta.state, ShizukuBridge.status) { d, sh -> d to sh }.collect { (d, sh) -> render(d, sh) }
        }
        s.launch(Dispatchers.Default) { ShizukuBridge.refresh(); Yurta.refresh() }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    private fun render(d: YurtaState, sh: ShizukuStatus) {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_launcher)
        tile.label = "Yurta"
        when {
            sh != ShizukuStatus.READY -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Нет Shizuku"
            }
            d.override != null -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = "Внешний экран"
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Выкл"
            }
        }
        tile.updateTile()
    }

    override fun onClick() {
        val s = scope ?: return
        s.launch(Dispatchers.Default) {
            if (Yurta.state.value.override != null) Yurta.reset() else Yurta.apply()
        }
    }
}
