package com.example.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.desktop.data.AppSettings
import com.example.desktop.service.Files
import com.example.desktop.service.ImageFormat
import com.example.desktop.service.ImageOptimizer
import com.example.desktop.service.PageSize
import com.example.desktop.service.PdfService
import com.example.desktop.service.ZipEntryInfo
import com.example.desktop.service.ZipService
import com.example.desktop.theme.OmniSuccess
import com.example.desktop.theme.OmniSuccessSoft
import com.example.desktop.theme.OmniText
import com.example.desktop.theme.OmniTextMuted
import com.example.desktop.theme.RadiusCard
import com.example.desktop.theme.motionSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ---------- Shared layout ----------

@Composable
fun ToolLayout(
    tool: DesktopTool,
    onBack: () -> Unit,
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        ToolHeader(tool.title, tool.description, tool.icon, tool.tint, onBack)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp), content = left)
            Column(
                Modifier.width(360.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = right
            )
        }
    }
}

@Composable
fun ResultCard(result: TaskResult?) {
    AnimatedVisibility(result != null, enter = expandVertically(motionSpec()) + fadeIn(), exit = shrinkVertically(motionSpec()) + fadeOut()) {
        if (result != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(RadiusCard)).background(OmniSuccessSoft).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = OmniSuccess, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(result.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = OmniText)
                    Text(result.detail, color = OmniTextMuted, fontSize = 13.sp)
                }
                OutlinedButton(onClick = { Shell.reveal(result.output) }) { Text("Mostra") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { Shell.open(result.output) }) { Text("Apri") }
            }
        }
    }
}

/** Drop zone + ordered list (with ↑/↓ when order matters) for the multi-file tools. */
@Composable
fun ColumnScope.FileListArea(
    state: FileListState,
    tool: DesktopTool,
    emptyTitle: String,
    emptyHint: String,
    extensions: List<String>,
    filterName: String,
    reorder: Boolean,
    detail: (File) -> String = { Files.formatSize(it.length()) }
) {
    val window = LocalWindow.current
    RegisterDrop { state.add(it) }
    val pick = { state.add(Pickers.pickFiles(window, emptyTitle, extensions, filterName)); Unit }
    val pickFolder = { Pickers.pickFolder(window, "Scegli una cartella")?.let { state.add(listOf(it)) }; Unit }
    if (state.files.isEmpty()) {
        DropZone(emptyTitle, emptyHint, tool.tint, Modifier.weight(1f), onPickFiles = pick, onPickFolder = pickFolder)
        ErrorBanner(state.error) { state.error = null }
        return
    }
    DropZone("Aggiungi altri file o trascinali qui", "", tool.tint, compact = true, onPickFiles = pick, onPickFolder = pickFolder)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SummaryChip("${state.files.size} file")
        SummaryChip(Files.formatSize(state.files.sumOf { it.length() }))
        Spacer(Modifier.weight(1f))
        TextButton(onClick = state::clear, enabled = !state.running) { Text("Svuota") }
    }
    ErrorBanner(state.error) { state.error = null }
    ResultCard(state.result)
    Panel(Modifier.weight(1f).fillMaxWidth(), title = if (reorder) "Ordine" else "File") {
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 10.dp)) {
                itemsIndexed(state.files, key = { _, file -> file.absolutePath }) { index, file ->
                    FileRow(
                        name = if (reorder) "${index + 1}. ${file.name}" else file.name,
                        detail = detail(file),
                        modifier = Modifier.animateItem(),
                        trailing = {
                            if (reorder) {
                                IconButton(onClick = { state.move(index, -1) }, enabled = index > 0 && !state.running, modifier = Modifier.size(32.dp).pointerHoverIcon(PointerIcon.Hand)) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Su", tint = OmniTextMuted)
                                }
                                IconButton(onClick = { state.move(index, 1) }, enabled = index < state.files.lastIndex && !state.running, modifier = Modifier.size(32.dp).pointerHoverIcon(PointerIcon.Hand)) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Giù", tint = OmniTextMuted)
                                }
                            }
                        },
                        onRemove = if (state.running) null else ({ state.remove(file) })
                    )
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
private fun ActionPanel(state: TaskState, text: String, enabled: Boolean, tint: Color, onClick: () -> Unit) {
    Panel {
        ProgressPanel(state.running, state.progress, state.progressLabel, tint)
        ActionButton(text, state.running, enabled, tint, onClick, state::cancel)
    }
}

@Composable
private fun DestinationPanel(state: FileListState, placeholder: String) {
    val window = LocalWindow.current
    Panel(title = "Destinazione") {
        NameField(state.outputName, placeholder) { state.outputName = it }
        OutputFolderRow(AppSettings.outputDir) {
            Pickers.pickFolder(window, "Dove salvare i risultati", AppSettings.outputDir)?.let(AppSettings::updateOutputDir)
        }
    }
}

private fun outputName(state: FileListState, fallback: String) = Files.sanitize(state.outputName, "").ifBlank { "$fallback-${Files.stamp()}" }

// ---------- Immagini in PDF ----------

class ImagesToPdfState : FileListStateHolder(DesktopTool.IMAGE_EXTENSIONS) {
    var pageSize by mutableStateOf(PageSize.A4)
    var margin by mutableStateOf(18)
    var quality by mutableStateOf(85)
}

/** Lets tool states add their own options on top of [FileListState]. */
open class FileListStateHolder(extensions: List<String>) {
    val list = FileListState(extensions)
}

@Composable
fun ImagesToPdfScreen(holder: ImagesToPdfState, onBack: () -> Unit) {
    val tool = DesktopTool.IMAGES_TO_PDF
    val state = holder.list
    val scope = rememberCoroutineScope()
    ToolLayout(tool, onBack, left = {
        FileListArea(state, tool, "Trascina qui le immagini", "JPG, PNG, BMP, GIF · una pagina per immagine", DesktopTool.IMAGE_EXTENSIONS, "Immagini", reorder = true)
    }, right = {
        Panel(title = "Pagina") {
            Segmented(PageSize.entries, holder.pageSize, { it.label }) { holder.pageSize = it }
            Text("Margine", color = OmniTextMuted, fontSize = 12.sp)
            Segmented(listOf(0, 18, 36), holder.margin, { when (it) { 0 -> "Nessuno"; 18 -> "Piccolo"; else -> "Grande" } }) { holder.margin = it }
            SliderRow("Qualità immagini", holder.quality, 40..95) { holder.quality = it }
        }
        DestinationPanel(state, "Automatico (.pdf)")
        ActionPanel(state, "Crea PDF", state.files.isNotEmpty(), tool.tint) {
            val files = state.files.toList()
            val name = outputName(state, "Immagini")
            state.launch(scope) {
                val out = Files.uniqueFile(AppSettings.outputDir, "$name.pdf")
                try {
                    PdfService.imagesToPdf(files, holder.pageSize, holder.margin.toFloat(), holder.quality, out) { d, t -> state.report(d, t, "Pagina $d di $t") }
                } catch (e: Throwable) {
                    out.delete()
                    throw e
                }
                TaskResult(tool.title, out.name, "${files.size} pagine · ${Files.formatSize(out.length())}", out)
            }
        }
    })
}

// ---------- Unisci PDF ----------

class MergePdfState : FileListStateHolder(listOf("pdf")) {
    val pages = mutableStateMapOf<String, Int>()

    fun loadPageCounts(scope: CoroutineScope) {
        val missing = list.files.filter { it.absolutePath !in pages }
        if (missing.isEmpty()) return
        scope.launch {
            for (file in missing) {
                val count = withContext(Dispatchers.IO) { runCatching { PdfService.pageCount(file) }.getOrDefault(-1) }
                pages[file.absolutePath] = count
            }
        }
    }
}

@Composable
fun MergePdfScreen(holder: MergePdfState, onBack: () -> Unit) {
    val tool = DesktopTool.MERGE_PDF
    val state = holder.list
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.files.size) { holder.loadPageCounts(this) }
    ToolLayout(tool, onBack, left = {
        FileListArea(state, tool, "Trascina qui i PDF", "Mettili nell'ordine giusto con le frecce", listOf("pdf"), "PDF", reorder = true) { file ->
            val count = holder.pages[file.absolutePath]
            val pagesText = when {
                count == null -> "…"
                count < 0 -> "non leggibile"
                count == 1 -> "1 pagina"
                else -> "$count pagine"
            }
            "$pagesText · ${Files.formatSize(file.length())}"
        }
    }, right = {
        val total = state.files.sumOf { (holder.pages[it.absolutePath] ?: 0).coerceAtLeast(0) }
        Panel(title = "Riepilogo") {
            Text("${state.files.size} documenti · $total pagine", color = OmniText)
            Text("Le password di apertura non sono supportate: sblocca prima il file.", color = OmniTextMuted, fontSize = 12.sp)
        }
        DestinationPanel(state, "Automatico (.pdf)")
        ActionPanel(state, "Unisci PDF", state.files.size >= 2, tool.tint) {
            val files = state.files.toList()
            val name = outputName(state, "Uniti")
            state.launch(scope) {
                val out = Files.uniqueFile(AppSettings.outputDir, "$name.pdf")
                try {
                    PdfService.merge(files, out) { d, t -> state.report(d, t, "Documento $d di $t") }
                } catch (e: Throwable) {
                    out.delete()
                    throw e
                }
                TaskResult(tool.title, out.name, "${files.size} documenti · ${Files.formatSize(out.length())}", out)
            }
        }
    })
}

// ---------- PDF in immagini ----------

class PdfToImagesState : FileListStateHolder(listOf("pdf")) {
    var dpi by mutableStateOf(150)
    var format by mutableStateOf(ImageFormat.JPG)
    var quality by mutableStateOf(88)
}

@Composable
fun PdfToImagesScreen(holder: PdfToImagesState, onBack: () -> Unit) {
    val tool = DesktopTool.PDF_TO_IMAGES
    val state = holder.list
    val scope = rememberCoroutineScope()
    ToolLayout(tool, onBack, left = {
        FileListArea(state, tool, "Trascina qui i PDF", "Anche più documenti insieme: una cartella per ciascuno", listOf("pdf"), "PDF", reorder = false)
    }, right = {
        Panel(title = "Immagini") {
            Text("Risoluzione", color = OmniTextMuted, fontSize = 12.sp)
            Segmented(listOf(72, 150, 300), holder.dpi, { "$it DPI" }) { holder.dpi = it }
            Text("Formato", color = OmniTextMuted, fontSize = 12.sp)
            Segmented(listOf(ImageFormat.JPG, ImageFormat.PNG), holder.format, { it.label }) { holder.format = it }
            SliderRow("Qualità JPG", holder.quality, 50..95, enabled = holder.format == ImageFormat.JPG) { holder.quality = it }
        }
        DestinationPanel(state, "Automatico (cartella)")
        ActionPanel(state, "Converti in immagini", state.files.isNotEmpty(), tool.tint) {
            val files = state.files.toList()
            val name = outputName(state, "Pagine")
            state.launch(scope) {
                val root = Files.uniqueDir(AppSettings.outputDir, name)
                var count = 0
                files.forEachIndexed { i, file ->
                    val dir = if (files.size == 1) root else Files.uniqueDir(root, file.nameWithoutExtension)
                    count += PdfService.toImages(file, holder.dpi, holder.format, holder.quality, dir) { d, t ->
                        state.report(i * 100 + d * 100 / t, files.size * 100, "${file.name} · pagina $d di $t")
                    }.size
                }
                TaskResult(tool.title, root.name, "$count immagini da ${files.size} PDF", root)
            }
        }
    })
}

// ---------- Converti immagini ----------

class ConvertImagesState : FileListStateHolder(DesktopTool.IMAGE_EXTENSIONS) {
    var format by mutableStateOf(ImageFormat.JPG)
    var quality by mutableStateOf(85)
    var maxSide by mutableStateOf(0)
}

@Composable
fun ConvertImagesScreen(holder: ConvertImagesState, onBack: () -> Unit) {
    val tool = DesktopTool.CONVERT_IMAGES
    val state = holder.list
    val scope = rememberCoroutineScope()
    ToolLayout(tool, onBack, left = {
        FileListArea(state, tool, "Trascina qui le immagini", "JPG, PNG, BMP, GIF · anche intere cartelle", DesktopTool.IMAGE_EXTENSIONS, "Immagini", reorder = false)
    }, right = {
        Panel(title = "Conversione") {
            Text("Formato", color = OmniTextMuted, fontSize = 12.sp)
            Segmented(ImageFormat.entries, holder.format, { it.label }) { holder.format = it }
            SliderRow("Qualità JPG", holder.quality, 30..95, enabled = holder.format == ImageFormat.JPG) { holder.quality = it }
            Text("Lato massimo", color = OmniTextMuted, fontSize = 12.sp)
            Segmented(listOf(0, 3840, 2560, 1920, 1280), holder.maxSide, { if (it == 0) "Originale" else if (it == 3840) "4K" else "$it" }) { holder.maxSide = it }
        }
        DestinationPanel(state, "Automatico (cartella)")
        ActionPanel(state, "Converti ${state.files.size} immagini", state.files.isNotEmpty(), tool.tint) {
            val files = state.files.toList()
            val name = outputName(state, "Immagini")
            state.launch(scope) {
                val dir = Files.uniqueDir(AppSettings.outputDir, name)
                var before = 0L
                var after = 0L
                var failed = 0
                files.forEachIndexed { i, file ->
                    state.report(i, files.size, file.name)
                    val bytes = runCatching { ImageOptimizer.convert(file, holder.format, holder.quality, holder.maxSide) }.getOrNull()
                    if (bytes == null) {
                        failed++
                    } else {
                        val out = Files.uniqueFile(dir, "${file.nameWithoutExtension}.${holder.format.extension}")
                        out.writeBytes(bytes)
                        before += file.length()
                        after += bytes.size
                    }
                }
                state.report(files.size, files.size, "Fatto")
                val skipped = if (failed > 0) " · $failed non leggibili" else ""
                TaskResult(tool.title, dir.name, "${files.size - failed} immagini · ${Files.formatSize(before)} → ${Files.formatSize(after)}$skipped", dir)
            }
        }
    })
}

// ---------- Estrai ZIP ----------

class ExtractZipState : TaskState() {
    var archive by mutableStateOf<File?>(null)
    val entries = mutableStateListOf<ZipEntryInfo>()

    fun open(scope: CoroutineScope, file: File) {
        if (!file.isFile || !file.name.lowercase().endsWith(".zip")) {
            error = "Scegli un file .zip"
            return
        }
        archive = file
        entries.clear()
        result = null
        error = null
        scope.launch {
            val listed = withContext(Dispatchers.IO) { runCatching { ZipService.list(file) } }
            listed.onSuccess { entries.addAll(it) }.onFailure { error = "Archivio non valido: ${it.message}" }
        }
    }
}

@Composable
fun ExtractZipScreen(state: ExtractZipState, onBack: () -> Unit) {
    val tool = DesktopTool.EXTRACT_ZIP
    val scope = rememberCoroutineScope()
    val window = LocalWindow.current
    RegisterDrop { files -> files.firstOrNull()?.let { state.open(scope, it) } }
    val pick = { Pickers.pickFiles(window, "Scegli un archivio ZIP", listOf("zip"), "Archivi ZIP", multiple = false).firstOrNull()?.let { state.open(scope, it) }; Unit }
    ToolLayout(tool, onBack, left = {
        val archive = state.archive
        if (archive == null) {
            DropZone("Trascina qui un archivio ZIP", "Vedrai il contenuto prima di estrarlo", tool.tint, Modifier.weight(1f), onPickFiles = pick)
            ErrorBanner(state.error) { state.error = null }
        } else {
            DropZone("Scegli un altro archivio", "", tool.tint, compact = true, onPickFiles = pick)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryChip("${state.entries.size} file")
                SummaryChip(Files.formatSize(state.entries.sumOf { it.size.coerceAtLeast(0) }) + " estratti")
                SummaryChip(Files.formatSize(archive.length()) + " compressi")
            }
            ErrorBanner(state.error) { state.error = null }
            ResultCard(state.result)
            Panel(Modifier.weight(1f).fillMaxWidth(), title = archive.name) {
                val listState = rememberLazyListState()
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 10.dp)) {
                        itemsIndexed(state.entries) { _, entry ->
                            FileRow(entry.path, if (entry.size >= 0) Files.formatSize(entry.size) else "")
                        }
                    }
                    VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                }
            }
        }
    }, right = {
        Panel(title = "Destinazione") {
            Text("I file vanno in una cartella con il nome dell'archivio.", color = OmniTextMuted, fontSize = 12.sp)
            OutputFolderRow(AppSettings.outputDir) {
                Pickers.pickFolder(window, "Dove estrarre", AppSettings.outputDir)?.let(AppSettings::updateOutputDir)
            }
        }
        ActionPanel(state, "Estrai", state.archive != null && state.entries.isNotEmpty(), tool.tint) {
            val archive = state.archive ?: return@ActionPanel
            state.launch(scope) {
                val dir = Files.uniqueDir(AppSettings.outputDir, archive.nameWithoutExtension)
                val count = ZipService.extract(archive, dir) { d, t -> state.report(d, t, "File $d di $t") }
                TaskResult(tool.title, dir.name, "$count file estratti", dir)
            }
        }
    })
}
