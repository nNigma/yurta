package dev.rgb.yurta

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class ShizukuStatus { NOT_RUNNING, NO_PERMISSION, CONNECTING, READY }

/** Доступ к Shizuku: статус, разрешение, UserService с правами shell. */
object ShizukuBridge {
    private const val TAG = "Yurta"
    private const val REQ_CODE = 1

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status

    private val shell = MutableStateFlow<IShell?>(null)
    private var bound = false
    private var inited = false
    private lateinit var userServiceArgs: Shizuku.UserServiceArgs

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            shell.value = IShell.Stub.asInterface(binder)
            Log.i(TAG, "Shizuku UserService подключён")
            refresh()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            shell.value = null
            bound = false
            Log.w(TAG, "Shizuku UserService отключён")
            refresh()
        }
    }

    fun init(context: Context) {
        if (inited) return
        inited = true
        userServiceArgs = Shizuku.UserServiceArgs(ComponentName(context.packageName, Shell::class.java.name))
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(1)
        Shizuku.addBinderReceivedListener { refresh() }
        Shizuku.addBinderDeadListener {
            shell.value = null
            bound = false
            refresh()
        }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        refresh()
    }

    @Synchronized
    fun refresh() {
        try {
            if (!Shizuku.pingBinder()) {
                shell.value = null
                bound = false
                _status.value = ShizukuStatus.NOT_RUNNING
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                _status.value = ShizukuStatus.NO_PERMISSION
                return
            }
            if (!bound) {
                bound = true
                Shizuku.bindUserService(userServiceArgs, conn)
            }
            _status.value = if (shell.value != null) ShizukuStatus.READY else ShizukuStatus.CONNECTING
        } catch (e: Throwable) {
            Log.w(TAG, "refresh: ${e.message}")
            _status.value = ShizukuStatus.NOT_RUNNING
        }
    }

    fun requestPermission() {
        try {
            if (Shizuku.pingBinder() && !Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(REQ_CODE)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "requestPermission: ${e.message}")
        }
    }

    /** Возвращает (код, вывод) или null, если Shizuku недоступен. */
    suspend fun exec(vararg args: String): Pair<Int, String>? {
        refresh()
        val s = withTimeoutOrNull(5000) { shell.filterNotNull().first() } ?: return null
        return try {
            val raw = s.exec(arrayOf(*args))
            val nl = raw.indexOf('\n')
            val code = raw.substring(0, if (nl < 0) raw.length else nl).trim().toIntOrNull() ?: -1
            code to (if (nl < 0) "" else raw.substring(nl + 1))
        } catch (e: Throwable) {
            Log.w(TAG, "exec: ${e.message}")
            null
        }
    }
}
