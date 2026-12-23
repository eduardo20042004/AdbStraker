package com.revivelink.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppLogEntry(
    val timestamp: String,
    val tag: String,
    val message: String,
    val isError: Boolean = false
)

object AppLogBuffer {
    private const val MAX_ENTRIES = 120
    private val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val lock = Any()
    private val _entries = MutableStateFlow<List<AppLogEntry>>(emptyList())
    val entries: StateFlow<List<AppLogEntry>> = _entries.asStateFlow()

    fun add(tag: String, message: String, isError: Boolean = false) {
        synchronized(lock) {
            val stamp = formatter.format(Date())
            val next = (_entries.value + AppLogEntry(stamp, tag, message, isError)).takeLast(MAX_ENTRIES)
            _entries.value = next
        }
    }

    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
        }
    }

    fun exportText(): String {
        return _entries.value.joinToString("\n") { entry ->
            val level = if (entry.isError) "ERR" else "INF"
            "[${entry.timestamp}] $level/${entry.tag}: ${entry.message}"
        }
    }
}
