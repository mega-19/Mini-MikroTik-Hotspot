package com.minimikrotik.portal

import android.util.Log
import java.util.concurrent.TimeUnit

object RootShell {
    /** يحوّل أي نص لـ argument آمن داخل su -c. */
    fun q(value: Any?): String {
        val s = value?.toString() ?: ""
        return "'" + s.replace("'", "'\\''") + "'"
    }

    fun command(vararg parts: Any?): String = parts.joinToString(" ") { q(it) }

    fun isRoot(): Boolean = run("id").second.contains("uid=0")

    fun run(script: String, timeoutMs: Long = 20_000): Pair<Int, String> {
        return try {
            val process = ProcessBuilder("su", "-c", script)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            val result = if (!finished) {
                process.destroyForcibly()
                -1 to output.trim()
            } else {
                process.exitValue() to output.trim()
            }
            Log.d("RootShell", "$script -> ${result.first}: ${result.second.take(160)}")
            result
        } catch (e: Exception) {
            Log.e("RootShell", "$script -> ${e.message}")
            -1 to (e.message ?: "su failed")
        }
    }

    fun runOk(script: String): Boolean = run(script).first == 0
}
