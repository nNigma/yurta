package dev.rgb.yurta

import android.content.Context
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** UserService Shizuku: живёт в процессе с правами shell. */
class Shell() : IShell.Stub() {
    @Suppress("unused")
    constructor(context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(args: Array<String>): String {
        return try {
            val p = ProcessBuilder(*args).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                return "-1\ntimeout"
            }
            "${p.exitValue()}\n$out"
        } catch (e: Throwable) {
            "-1\n${e.javaClass.simpleName}: ${e.message}"
        }
    }
}
