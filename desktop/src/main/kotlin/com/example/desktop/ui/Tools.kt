package com.example.desktop.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.desktop.data.AppSettings
import com.example.desktop.data.History
import com.example.desktop.theme.TintCompress
import com.example.desktop.theme.TintImage
import com.example.desktop.theme.TintMerge
import com.example.desktop.theme.TintPdf
import com.example.desktop.theme.TintZip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

enum class ToolGroup(val title: String) {
    COMPRESS("Comprimi"),
    PDF("PDF"),
    IMAGES("Immagini"),
    ARCHIVES("Archivi")
}

enum class DesktopTool(
    val title: String,
    val subtitle: String,
    val description: String,
    val icon: ImageVector,
    val tint: Color,
    val group: ToolGroup
) {
    COMPRESS(
        "Comprimi file", "Qualsiasi formato → più leggero",
        "File e cartelle di ogni tipo, anche tanti insieme: ZIP, foto ricompresse e PDF ottimizzati.",
        Icons.Default.Compress, TintCompress, ToolGroup.COMPRESS
    ),
    IMAGES_TO_PDF(
        "Immagini in PDF", "JPG/PNG → PDF",
        "Una pagina per immagine, nell'ordine che scegli.",
        Icons.Default.PictureAsPdf, TintPdf, ToolGroup.PDF
    ),
    MERGE_PDF(
        "Unisci PDF", "Più PDF → uno",
        "Metti in fila più documenti e salvali come un unico PDF.",
        Icons.Default.MergeType, TintMerge, ToolGroup.PDF
    ),
    PDF_TO_IMAGES(
        "PDF in immagini", "PDF → JPG/PNG",
        "Ogni pagina diventa un'immagine, alla risoluzione che vuoi.",
        Icons.Default.Collections, TintPdf, ToolGroup.PDF
    ),
    CONVERT_IMAGES(
        "Converti immagini", "JPG · PNG · BMP",
        "Cambia formato, qualità e dimensione di tante foto insieme.",
        Icons.Default.PhotoLibrary, TintImage, ToolGroup.IMAGES
    ),
    EXTRACT_ZIP(
        "Estrai ZIP", "ZIP → file",
        "Guarda cosa c'è in un archivio ed estrailo in una cartella.",
        Icons.Default.FolderZip, TintZip, ToolGroup.ARCHIVES
    );

    companion object {
        val IMAGE_EXTENSIONS = listOf("jpg", "jpeg", "png", "bmp", "gif")
    }
}

data class TaskResult(val tool: String, val title: String, val detail: String, val output: File)

/** Running/progress/error/result shared by every tool screen. */
open class TaskState {
    var running by mutableStateOf(false)
        private set
    var progress by mutableStateOf(0f)
        private set
    var progressLabel by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)
    var result by mutableStateOf<TaskResult?>(null)

    private var job: Job? = null

    fun report(done: Int, total: Int, label: String) {
        progress = if (total <= 0) 0f else done.toFloat() / total
        progressLabel = label
    }

    fun launch(scope: CoroutineScope, block: suspend () -> TaskResult) {
        if (running) return
        error = null
        result = null
        progress = 0f
        progressLabel = "Preparazione…"
        running = true
        job = scope.launch {
            try {
                val done = withContext(Dispatchers.IO) { block() }
                result = done
                History.record(done.tool, done.title, done.detail, done.output)
                if (AppSettings.openFolderWhenDone) Shell.reveal(done.output)
            } catch (e: CancellationException) {
                error = "Operazione annullata."
            } catch (e: Throwable) {
                error = userMessage(e)
            } finally {
                running = false
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

/** Ordered list of input files for the multi-file tools. */
class FileListState(private val extensions: List<String>) : TaskState() {
    val files = mutableStateListOf<File>()
    var outputName by mutableStateOf("")

    /** Adds files (folders are scanned) that match the tool, skipping duplicates. Returns how many were ignored. */
    fun add(picked: List<File>): Int {
        val expanded = picked.flatMap { if (it.isDirectory) it.walkTopDown().filter(File::isFile).sortedBy { f -> f.name.lowercase() }.toList() else listOf(it) }
        val accepted = expanded.filter { it.extension.lowercase() in extensions && files.none { f -> f.absolutePath == it.absolutePath } }
        files.addAll(accepted)
        result = null
        return expanded.size - accepted.size
    }

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (index !in files.indices || target !in files.indices) return
        val item = files.removeAt(index)
        files.add(target, item)
    }

    fun remove(file: File) {
        files.remove(file)
    }

    fun clear() {
        files.clear()
        result = null
        error = null
    }
}

fun userMessage(e: Throwable): String = when (e) {
    is OutOfMemoryError -> "Memoria esaurita: prova con meno file alla volta o immagini più piccole."
    is IOException -> "Errore di lettura/scrittura: ${e.message ?: "file non accessibile"}"
    else -> e.message?.takeIf { it.isNotBlank() } ?: "Errore imprevisto (${e::class.simpleName})."
}
