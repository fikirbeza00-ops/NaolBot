package com.example.data

import com.example.data.local.StudioDao
import com.example.data.local.StudioLogEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class LogLevel(val label: String) {
    INFO("INFO"),
    WARNING("WARNING"),
    ERROR("ERROR"),
    DEBUG("DEBUG"),
    EXECUTION("EXECUTION")
}

data class StudioLogEntry(
    val id: Long,
    val timestamp: Long,
    val level: LogLevel,
    val category: String,
    val message: String,
    val details: String
)

class LogManager(private val dao: StudioDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    val logsFlow: Flow<List<StudioLogEntry>> = dao.observeLogs().map { list ->
        list.map { entity ->
            StudioLogEntry(
                id = entity.id,
                timestamp = entity.timestamp,
                level = runCatching { LogLevel.valueOf(entity.level) }.getOrDefault(LogLevel.INFO),
                category = entity.category,
                message = entity.message,
                details = entity.details
            )
        }
    }

    fun log(level: LogLevel, category: String, message: String, details: String = "") {
        scope.launch {
            dao.insertLog(
                StudioLogEntity(
                    timestamp = System.currentTimeMillis(),
                    level = level.name,
                    category = category,
                    message = message,
                    details = details
                )
            )
        }
    }

    fun info(category: String, message: String, details: String = "") =
        log(LogLevel.INFO, category, message, details)

    fun warning(category: String, message: String, details: String = "") =
        log(LogLevel.WARNING, category, message, details)

    fun error(category: String, message: String, details: String = "") =
        log(LogLevel.ERROR, category, message, details)

    fun debug(category: String, message: String, details: String = "") =
        log(LogLevel.DEBUG, category, message, details)

    fun execution(category: String, message: String, details: String = "") =
        log(LogLevel.EXECUTION, category, message, details)

    suspend fun clearLogs() {
        dao.clearLogs()
    }

    suspend fun exportLogsAsText(): String {
        val entries = dao.getAllLogsOnce()
        if (entries.isEmpty()) {
            return "# Naol Game Bot Studio Logs\n# No log records recorded yet.\n"
        }
        return buildString {
            appendLine("# Naol Game Bot Studio Diagnostic & Execution Logs")
            appendLine("# Exported: ${dateFormatter.format(Date())}")
            appendLine("# Total Records: ${entries.size}")
            appendLine()
            for (entry in entries) {
                val ts = dateFormatter.format(Date(entry.timestamp))
                appendLine("[$ts] [${entry.level}] [${entry.category}] ${entry.message}")
                if (entry.details.isNotBlank()) {
                    appendLine("    -> ${entry.details}")
                }
            }
        }
    }
}
