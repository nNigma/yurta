package dev.rgb.yurta

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.app.Notification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NotifItem(val key: String, val app: String, val title: String)

object NotifStore {
    private val _items = MutableStateFlow<List<NotifItem>>(emptyList())
    val items: StateFlow<List<NotifItem>> = _items
    var connected = false
    fun set(l: List<NotifItem>) { _items.value = l }
}

/** Читает активные уведомления, чтобы показывать их на экране домика. Включается в «Доступ к уведомлениям». */
class NotifListener : NotificationListenerService() {
    override fun onListenerConnected() {
        NotifStore.connected = true
        refresh()
    }

    override fun onListenerDisconnected() {
        NotifStore.connected = false
        NotifStore.set(emptyList())
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification) = refresh()

    private fun refresh() {
        val list = try {
            activeNotifications.orEmpty()
        } catch (e: Throwable) {
            emptyArray()
        }
        NotifStore.set(
            list.asSequence()
                .filter { it.packageName != packageName && !it.isOngoing }
                .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
                .sortedByDescending { it.postTime }
                .map { sbn ->
                    val app = try {
                        packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
                    } catch (e: Throwable) {
                        sbn.packageName
                    }
                    val title = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                    NotifItem(sbn.key, app, title)
                }
                .toList()
        )
    }
}
