package com.ghost.assistant.memory

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class TaskStatus {
    COMPLETED,
    FAILED,
    CANCELLED
}

@Serializable
data class TaskHistoryEntry(
    val id: String,
    val instruction: String,
    val status: TaskStatus,
    val summary: String,
    val stepCount: Int,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val appsVisited: List<String> = emptyList()
)

/**
 * Persists lightweight task summaries (never raw screenshots or sensitive inputs).
 */
class TaskHistoryStore(context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val historyFile = File(context.filesDir, "ghost_task_history.json")

    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<TaskHistoryEntry>> = _entries.asStateFlow()

    @Synchronized
    private fun load(): List<TaskHistoryEntry> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<TaskHistoryEntry>>(historyFile.readText())
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun addEntry(entry: TaskHistoryEntry) {
        val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        persist(updated)
    }

    @Synchronized
    fun clear() {
        persist(emptyList())
    }

    private fun persist(updated: List<TaskHistoryEntry>) {
        runCatching {
            historyFile.writeText(json.encodeToString(updated))
        }
        _entries.value = updated
    }

    companion object {
        private const val MAX_ENTRIES = 60
    }
}
