package com.example.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.desktop.data.AppSettings
import com.example.desktop.service.AudioCompressor
import com.example.desktop.service.AudioQuality
import com.example.desktop.service.CompressMode
import com.example.desktop.service.CompressOptions
import com.example.desktop.service.CompressReport
import com.example.desktop.service.CompressionService
import com.example.desktop.service.Files
import com.example.desktop.service.FileOutcome
import com.example.desktop.service.Method
import com.example.desktop.service.PdfPreset
import com.example.desktop.service.SourceFile
import com.example.desktop.service.ZipLevel
import com.example.desktop.theme.OmniSuccess
import com.example.desktop.theme.OmniSuccessSoft
import com.example.desktop.theme.OmniSurface2
import com.example.desktop.theme.OmniText
import com.example.desktop.theme.OmniTextMuted
import com.example.desktop.theme.RadiusCard
import com.example.desktop.theme.motionSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class CompressState : TaskState() {
    val sources = mutableStateListOf<SourceFile>()
    var options by mutableStateOf(CompressOptions())
    var report by mutableStateOf<CompressReport?>(null)
    var scanning by mutableStateOf(false)

    val totalBytes: Long get() = sources.sumOf { it.size }

    /** Folder walks can be long: done off the UI thread. */
    fun add(scope: CoroutineScope, paths: List<File>) {
        if (paths.isEmpty()) return
        scope.launch {
            scanning = true
            val collected = withContext(Dispatchers.IO) { Files.collect(paths) }
            val existing = sources.mapTo(HashSet()) { it.file.absolutePath }
            sources.addAll(collected.filter { it.file.absolutePath !in existing })
            report = null
            result = null
            scanning = false
        }
    }

    fun remove(source: SourceFile) {
        sources.remove(source)
    }

    fun clear() {
        sources.clear()
        report = null
        result = null
        error = null
    }

    fun start(scope: CoroutineScope) {
        val snapshot = sources.toList()
        val opts = options
        launch(scope) {
            val done = CompressionService().compress(snapshot, opts, AppSettings.outputDir) { p ->
                report(p.done, p.total, if (p.current.isEmpty()) "Fatto" else "${p.done + 1} di ${p.total} · ${p.current}")
            }
            report = done
            val saved = Files.savedPercent(done.originalTotal, done.finalTotal)
            TaskResult(
                DesktopTool.COMPRESS.title,
                done.output.name,
                "${snapshot.size} file · ${Files.formatSize(done.originalTotal)} → ${Files.formatSize(done.finalTotal)} (−$saved%)",
                done.output
            )
        }
    }
}

@Composable
fun CompressScreen(state: CompressState, onBack: () -> Unit) {
    val tool = DesktopTool.COMPRESS
    val scope = rememberCoroutineScope()
    val window = LocalWindow.current
    RegisterDrop { state.add(scope, it) }

    Column(Modifier.fillMaxSize()) {
        ToolHeader(tool.title, tool.description, tool.icon, tool.tint, onBack)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val pickFiles = { state.add(scope, Pickers.pickFiles(window, "Scegli i file da comprimere")) }
                val pickFolder = { Pickers.pickFolders(window, "Scegli le cartelle da comprimere").takeIf { it.isNotEmpty() }?.let { state.add(scope, it) }; Unit }
                if (state.sources.isEmpty()) {
                    DropZone(
                        title = if (state.scanning) "Lettura della cartella…" else "Trascina qui file e cartelle",
                        hint = "Qualsiasi formato e quanti file vuoi: documenti, foto, PDF, video, intere cartelle",
                        tint = tool.tint,
                        modifier = Modifier.weight(1f),
                        onPickFiles = pickFiles,
                        onPickFolder = pickFolder
                    )
                } else {
                    DropZone(
                        title = if (state.scanning) "Lettura della cartella…" else "Aggiungi altri file o trascinali qui",
                        hint = "",
                        tint = tool.tint,
                        compact = true,
                        onPickFiles = pickFiles,
                        onPickFolder = pickFolder
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryChip("${state.sources.size} file")
                        SummaryChip(Files.formatSize(state.totalBytes))
                        val folders = state.sources.map { it.relativePath.substringBefore('/', "") }.filter { it.isNotEmpty() }.distinct().size
                        if (folders > 0) SummaryChip(if (folders == 1) "1 cartella" else "$folders cartelle")
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = state::clear, enabled = !state.running) { Text("Svuota") }
                    }
                    ErrorBanner(state.error) { state.error = null }
                    val report = state.report
                    AnimatedVisibility(report != null, enter = expandVertically(motionSpec()) + fadeIn(), exit = shrinkVertically(motionSpec()) + fadeOut()) {
                        if (report != null) CompressReportCard(report)
                    }
                    Panel(Modifier.weight(1f).fillMaxWidth(), title = if (report != null) "Risultato per file" else "File da comprimere") {
                        if (report != null) OutcomeList(report.items) else SourceList(state)
                    }
                }
            }
            Column(
                Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CompressOptionsPanels(state)
                Panel {
                    ProgressPanel(state.running, state.progress, state.progressLabel, tool.tint)
                    ActionButton(
                        text = if (state.sources.isEmpty()) "Aggiungi dei file" else "Comprimi ${state.sources.size} file",
                        running = state.running,
                        enabled = state.sources.isNotEmpty() && !state.scanning,
                        tint = tool.tint,
                        onClick = { state.start(scope) },
                        onCancel = state::cancel
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceList(state: CompressState) {
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 10.dp)) {
            items(state.sources, key = { it.file.absolutePath }) { source ->
                FileRow(
                    name = source.relativePath,
                    detail = Files.formatSize(source.size),
                    modifier = Modifier.animateItem(),
                    onRemove = if (state.running) null else ({ state.remove(source) })
                )
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun OutcomeList(items: List<FileOutcome>) {
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 10.dp)) {
            items(items) { item ->
                val saved = Files.savedPercent(item.originalBytes, item.finalBytes)
                FileRow(
                    name = item.path,
                    detail = "${item.method.label} · ${Files.formatSize(item.originalBytes)} → ${Files.formatSize(item.finalBytes)}",
                    trailing = {
                        Text(
                            if (saved > 0) "−$saved%" else "0%",
                            color = if (saved > 0) OmniSuccess else OmniTextMuted,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                )
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun CompressReportCard(report: CompressReport) {
    val before = report.originalTotal
    val after = report.finalTotal
    val saved = Files.savedPercent(before, after)
    val target = if (before <= 0) 1f else (after.toFloat() / before).coerceIn(0.02f, 1f)
    var started by remember(report) { mutableStateOf(false) }
    LaunchedEffect(report) { started = true }
    val bar by animateFloatAsState(if (started) target else 1f, motionSpec(dampingRatio = 0.8f, stiffness = 120f))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RadiusCard))
            .background(OmniSuccessSoft)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = OmniSuccess, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (saved > 0) "Risparmiati ${Files.formatSize(before - after)} (−$saved%)" else "Compressione completata",
                    fontWeight = FontWeight.Bold, fontSize = 17.sp, color = OmniText
                )
                Text(report.output.name, color = OmniTextMuted, fontSize = 13.sp)
            }
            OutlinedButton(onClick = { Shell.reveal(report.output) }) { Text("Mostra") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { Shell.open(report.output) }) { Text("Apri") }
        }
        SizeBar("Prima", 1f, Files.formatSize(before), OmniTextMuted)
        SizeBar("Dopo", bar, Files.formatSize(after), OmniSuccess)
    }
}

@Composable
private fun SizeBar(label: String, fraction: Float, value: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = OmniTextMuted, fontSize = 12.sp, modifier = Modifier.width(44.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(OmniSurface2)) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(CircleShape).background(color))
        }
        Text(value, color = OmniText, fontSize = 12.sp, modifier = Modifier.width(86.dp).padding(start = 10.dp))
    }
}

private val MAX_SIDES = listOf(0, 3840, 2560, 1920, 1280)

@Composable
private fun CompressOptionsPanels(state: CompressState) {
    val o = state.options
    val tint = DesktopTool.COMPRESS.tint
    fun set(block: CompressOptions.() -> CompressOptions) {
        state.options = state.options.block()
    }
    val window = LocalWindow.current

    Panel(title = "Come vuoi comprimere") {
        CompressMode.entries.forEach { mode ->
            ChoiceCard(mode.label, mode.hint, o.mode == mode, tint) { set { copy(mode = mode) } }
        }
    }
    Panel(title = "Archivio ZIP") {
        val zipping = o.mode != CompressMode.SEPARATE
        Text("Livello di compressione", color = OmniTextMuted, fontSize = 12.sp)
        Segmented(ZipLevel.entries, o.zipLevel, { it.label }, enabled = zipping) { set { copy(zipLevel = it) } }
        SwitchRow(
            "Salta i formati già compressi",
            o.storeCompressed,
            hint = "JPG, MP4, DOCX, ZIP… entrano così come sono: molto più veloce",
            enabled = zipping && o.zipLevel != ZipLevel.STORE
        ) { set { copy(storeCompressed = it) } }
    }
    Panel(title = "Foto (JPG, PNG, BMP)") {
        SwitchRow("Ricomprimi le foto", o.optimizeImages, hint = "Tenute solo se diventano più leggere") { set { copy(optimizeImages = it) } }
        SliderRow("Qualità JPG", o.imageQuality, 30..95, enabled = o.optimizeImages) { set { copy(imageQuality = it) } }
        Text("Lato massimo", color = OmniTextMuted, fontSize = 12.sp)
        Segmented(MAX_SIDES, o.imageMaxSide, { if (it == 0) "Originale" else if (it == 3840) "4K" else "$it" }, enabled = o.optimizeImages) {
            set { copy(imageMaxSide = it) }
        }
        SwitchRow("PNG senza trasparenza in JPG", o.pngToJpg, hint = "Screenshot e scansioni pesano molto meno", enabled = o.optimizeImages) {
            set { copy(pngToJpg = it) }
        }
    }
    Panel(title = "PDF") {
        SwitchRow("Ottimizza i PDF", o.optimizePdf, hint = "Riduce le immagini interne, il testo resta nitido") { set { copy(optimizePdf = it) } }
        Segmented(PdfPreset.entries, o.pdfPreset, { it.label }, enabled = o.optimizePdf) { set { copy(pdfPreset = it) } }
        Text(o.pdfPreset.hint, color = OmniTextMuted, fontSize = 12.sp)
        SwitchRow("Rimuovi autore e metadati", o.stripPdfMetadata, enabled = o.optimizePdf) { set { copy(stripPdfMetadata = it) } }
    }
    Panel(title = "Audio (MP3, M4A, WAV)") {
        // Finding FFmpeg extracts it on first use: never on the UI thread.
        val ffmpegFound by produceState(initialValue = true) {
            value = withContext(Dispatchers.IO) { AudioCompressor.available }
        }
        SwitchRow(
            "Ricomprimi l'audio",
            o.compressAudio,
            hint = if (ffmpegFound) "MP3 resta MP3, M4A resta M4A; WAV diventa M4A. Tenuti solo se più leggeri"
            else "FFmpeg non trovato: l'audio entra nello ZIP così com'è"
        ) { set { copy(compressAudio = it) } }
        Segmented(AudioQuality.entries, o.audioQuality, { it.label }, enabled = o.compressAudio) { set { copy(audioQuality = it) } }
        Text(o.audioQuality.hint, color = OmniTextMuted, fontSize = 12.sp)
    }
    Panel(title = "Destinazione") {
        NameField(o.outputName, if (o.mode == CompressMode.ARCHIVE) "Automatico (.zip)" else "Automatico (cartella)") {
            set { copy(outputName = it) }
        }
        OutputFolderRow(AppSettings.outputDir) {
            Pickers.pickFolder(window, "Dove salvare i risultati", AppSettings.outputDir)?.let(AppSettings::updateOutputDir)
        }
    }
}
