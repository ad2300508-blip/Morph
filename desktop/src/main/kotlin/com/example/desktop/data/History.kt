package com.example.desktop.data

import androidx.compose.runtime.mutableStateListOf
import java.io.File

data class HistoryEntry(
    val timeMillis: Long,
    val tool: String,
    val title: String,
    val detail: String,
    val path: String
)

/**
 * Recent results (≤ 100), newest first, saved as one tab-separated line per entry:
 * `time<TAB>tool<TAB>title<TAB>detail<TAB>path`.
 */
object History {
    private const val MAX = 100
    private val file: File by lazy { File(AppSettings.dataDir(), "history.tsv") }

    val entries = mutableStateListOf<HistoryEntry>()

    fun load() {
        val loaded = runCatching {
            if (!file.exists()) emptyList() else file.readLines(Charsets.UTF_8).mapNotNull(::parse)
        }.getOrDefault(emptyList())
        entries.clear()
        entries.addAll(loaded.take(MAX))
    }

    fun record(tool: String, title: String, detail: String, path: File) {
        entries.add(0, HistoryEntry(System.currentTimeMillis(), tool, clean(title), clean(detail), path.path))
        while (entries.size > MAX) entries.removeAt(entries.lastIndex)
        save()
    }

    fun remove(entry: HistoryEntry) {
        entries.remove(entry)
        save()
    }

    fun clear() {
        entries.clear()
        save()
    }

    private fun save() {
        val snapshot = entries.toList()
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(snapshot.joinToString("\n") { listOf(it.timeMillis, it.tool, it.title, it.detail, it.path).joinToString("\t") }, Charsets.UTF_8)
        }
    }

    internal fun parse(line: String): HistoryEntry? {
        val parts = line.split('\t')
        if (parts.size != 5) return null
        val time = parts[0].toLongOrNull() ?: return null
        return HistoryEntry(time, parts[1], parts[2], parts[3], parts[4])
    }

    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ')
}
