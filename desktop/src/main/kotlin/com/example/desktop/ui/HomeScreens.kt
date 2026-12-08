package com.example.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.desktop.data.AppSettings
import com.example.desktop.data.History
import com.example.desktop.data.HistoryEntry
import com.example.desktop.theme.OmniBorder
import com.example.desktop.theme.OmniSurface
import com.example.desktop.theme.OmniText
import com.example.desktop.theme.OmniTextMuted
import com.example.desktop.theme.RadiusCard
import com.example.desktop.theme.ThemeMode
import com.example.desktop.theme.TintCompress
import com.example.desktop.theme.TintPdf
import com.example.desktop.theme.motionSpec
import com.example.desktop.theme.tweenSpec
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(onOpen: (DesktopTool) -> Unit, onDropToCompress: (List<File>) -> Unit) {
    RegisterDrop(onDropToCompress)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(250.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 4.dp)) {
                Text("Morph", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = OmniText)
                Text("Converti e comprimi i tuoi file, tutto sul computer: niente caricamenti online.", color = OmniTextMuted, fontSize = 15.sp)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            HeroCard { onOpen(DesktopTool.COMPRESS) }
        }
        ToolGroup.entries.filter { it != ToolGroup.COMPRESS }.forEach { group ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(group.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = OmniText, modifier = Modifier.padding(top = 10.dp))
            }
            items(DesktopTool.entries.filter { it.group == group }) { tool ->
                ToolCard(tool) { onOpen(tool) }
            }
        }
        if (History.entries.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Recenti", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = OmniText, modifier = Modifier.padding(top = 10.dp))
            }
            items(History.entries.take(4)) { entry -> HistoryCard(entry) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HeroCard(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.01f else 1f, motionSpec(dampingRatio = 0.6f))
    val elevation by animateFloatAsState(if (hovered) 14f else 4f, tweenSpec())
    val tool = DesktopTool.COMPRESS
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(elevation.dp, RoundedCornerShape(RadiusCard))
            .clip(RoundedCornerShape(RadiusCard))
            .background(Brush.linearGradient(listOf(TintCompress, TintPdf)))
            .hoverClick(source, onClick = onClick)
            .padding(28.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tool.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(tool.description, color = Color.White.copy(alpha = 0.88f), fontSize = 14.sp)
            Text("Trascina file o cartelle in qualsiasi punto di questa finestra per iniziare.", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
        }
        Spacer(Modifier.width(20.dp))
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(tool.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
        }
    }
}

@Composable
private fun ToolCard(tool: DesktopTool, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val lift by animateFloatAsState(if (hovered) -4f else 0f, motionSpec(dampingRatio = 0.6f))
    val border by animateColorAsState(if (hovered) tool.tint else OmniBorder, tweenSpec())
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .graphicsLayer { translationY = lift * density }
            .clip(RoundedCornerShape(RadiusCard))
            .background(OmniSurface)
            .border(1.dp, border, RoundedCornerShape(RadiusCard))
            .hoverClick(source, onClick = onClick)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconTile(tool.icon, tool.tint)
        Text(tool.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = OmniText)
        Text(tool.subtitle, color = OmniTextMuted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", java.util.Locale.ITALIAN)

fun whenLabel(millis: Long): String {
    val time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val today = LocalDate.now()
    return when (time.toLocalDate()) {
        today -> "Oggi, ${time.format(timeFormat)}"
        today.minusDays(1) -> "Ieri, ${time.format(timeFormat)}"
        else -> time.format(dateFormat)
    }
}

@Composable
private fun HistoryCard(entry: HistoryEntry) {
    val source = remember { MutableInteractionSource() }
    val file = remember(entry) { File(entry.path) }
    val exists = remember(entry) { file.exists() }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RadiusCard))
            .background(OmniSurface)
            .border(1.dp, OmniBorder, RoundedCornerShape(RadiusCard))
            .hoverClick(source, enabled = exists) { Shell.reveal(file) }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(entry.tool, color = OmniTextMuted, fontSize = 12.sp)
        Text(entry.title, color = OmniText, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (exists) entry.detail else "File spostato o eliminato", color = OmniTextMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun HistoryScreen() {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Cronologia", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = OmniText)
                Text("Gli ultimi 100 risultati, salvati solo su questo computer.", color = OmniTextMuted)
            }
            if (History.entries.isNotEmpty()) TextButton(onClick = History::clear) { Text("Svuota cronologia") }
        }
        if (History.entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.History, contentDescription = null, tint = OmniTextMuted, modifier = Modifier.size(48.dp))
                    Text("Ancora niente qui", color = OmniText, fontWeight = FontWeight.SemiBold)
                    Text("I file che crei compariranno in questa lista.", color = OmniTextMuted, fontSize = 13.sp)
                }
            }
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(History.entries, key = { "${it.timeMillis}-${it.path}" }) { entry ->
                val file = File(entry.path)
                val exists = file.exists()
                Row(
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(OmniSurface)
                        .border(1.dp, OmniBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(iconFor(entry.path), contentDescription = null, tint = OmniTextMuted)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, color = OmniText, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${entry.tool} · ${whenLabel(entry.timeMillis)} · ${if (exists) entry.detail else "file non più presente"}", color = OmniTextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (exists) {
                        TextButton(onClick = { Shell.reveal(file) }) { Text("Mostra") }
                        TextButton(onClick = { Shell.open(file) }) { Text("Apri") }
                    }
                    IconButton(onClick = { History.remove(entry) }, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Rimuovi dalla cronologia", tint = OmniTextMuted)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val window = LocalWindow.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            Text("Impostazioni", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = OmniText)
            Text("Valgono solo per questo computer.", color = OmniTextMuted)
        }
        Panel(Modifier.width(620.dp), title = "Aspetto") {
            Text("Tema", color = OmniTextMuted, fontSize = 12.sp)
            Segmented(ThemeMode.entries, AppSettings.themeMode, { it.label }) { AppSettings.updateTheme(it) }
            SwitchRow("Riduci animazioni", AppSettings.reduceMotion, hint = "Transizioni istantanee, utile su PC lenti") { AppSettings.updateReduceMotion(it) }
        }
        Panel(Modifier.width(620.dp), title = "File") {
            OutputFolderRow(AppSettings.outputDir) {
                Pickers.pickFolder(window, "Cartella dei risultati", AppSettings.outputDir)?.let(AppSettings::updateOutputDir)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { AppSettings.outputDir.mkdirs(); Shell.open(AppSettings.outputDir) }) { Text("Apri cartella") }
                TextButton(onClick = AppSettings::resetOutputDir) { Text("Ripristina Download\\Morph") }
            }
            SwitchRow("Apri la cartella a fine lavoro", AppSettings.openFolderWhenDone, hint = "Esplora file mostra subito il risultato") {
                AppSettings.updateOpenFolderWhenDone(it)
            }
        }
        Panel(Modifier.width(620.dp), title = "Info") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(DesktopTool.COMPRESS.icon, DesktopTool.COMPRESS.tint, size = 40)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Morph per computer", color = OmniText, fontWeight = FontWeight.Medium)
                    Text("Versione ${appVersion()} · tutto resta sul tuo PC", color = OmniTextMuted, fontSize = 12.sp)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Default.Person, DesktopTool.IMAGES_TO_PDF.tint, size = 40)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Autore", color = OmniText, fontWeight = FontWeight.Medium)
                    Text("Alessio Delfino", color = OmniTextMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

/** Version stamped by jpackage into the installed app; "dev" when run from Gradle. */
fun appVersion(): String = System.getProperty("jpackage.app-version") ?: "dev"
