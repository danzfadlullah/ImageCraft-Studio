package com.example.engine.ai

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppLogLine(
    val timeMillis: Long,
    val level: String,
    val tag: String,
    val message: String
)

/**
 * In-memory ring buffer of app log lines, mirrored to Android logcat and
 * shown live in Settings so on-device subsystems (embedded SD server,
 * updates, auth) can be monitored without a computer.
 */
object AppLogger {

    private const val MAX_LINES = 500

    private val _lines = MutableStateFlow<List<AppLogLine>>(emptyList())
    val lines: StateFlow<List<AppLogLine>> = _lines.asStateFlow()

    fun d(tag: String, message: String) = log("D", tag, message)
    fun i(tag: String, message: String) = log("I", tag, message)
    fun w(tag: String, message: String) = log("W", tag, message)
    fun e(tag: String, message: String) = log("E", tag, message)

    @Synchronized
    fun log(level: String, tag: String, message: String) {
        val priority = when (level) {
            "E" -> Log.ERROR
            "W" -> Log.WARN
            "D" -> Log.DEBUG
            else -> Log.INFO
        }
        Log.println(priority, tag, message)
        val line = AppLogLine(System.currentTimeMillis(), level, tag, message)
        _lines.value = (_lines.value + line).takeLast(MAX_LINES)
    }

    @Synchronized
    fun clear() {
        _lines.value = emptyList()
    }

    fun formatTime(timeMillis: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(timeMillis))
}
