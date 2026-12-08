package com.example.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.example.desktop.data.AppSettings
import com.example.desktop.data.History
import com.example.desktop.theme.LocalReduceMotion
import com.example.desktop.theme.MorphTheme
import com.example.desktop.theme.OmniAccent
import com.example.desktop.theme.OmniAccentSoft
import com.example.desktop.theme.OmniBg
import com.example.desktop.theme.OmniSurface
import com.example.desktop.theme.OmniTextMuted
import com.example.desktop.theme.TintCompress
import com.example.desktop.theme.TintPdf
import com.example.desktop.ui.CompressScreen
import com.example.desktop.ui.CompressState
import com.example.desktop.ui.ConvertImagesScreen
import com.example.desktop.ui.ConvertImagesState
import com.example.desktop.ui.DesktopTool
import com.example.desktop.ui.DropBus
import com.example.desktop.ui.ExtractZipScreen
import com.example.desktop.ui.ExtractZipState
import com.example.desktop.ui.HistoryScreen
import com.example.desktop.ui.HomeScreen
import com.example.desktop.ui.ImagesToPdfScreen
import com.example.desktop.ui.ImagesToPdfState
import com.example.desktop.ui.LocalWindow
import com.example.desktop.ui.MergePdfScreen
import com.example.desktop.ui.MergePdfState
import com.example.desktop.ui.PdfToImagesScreen
import com.example.desktop.ui.PdfToImagesState
import com.example.desktop.ui.SettingsScreen
import kotlinx.coroutines.delay
import java.awt.Dimension
import javax.swing.UIManager

enum class MainTab(val label: String, val icon: ImageVector) {
    TOOLS("Strumenti", Icons.Default.Apps),
    HISTORY("Cronologia", Icons.Default.History),
    SETTINGS("Impostazioni", Icons.Default.Settings)
}

data class Destination(val tab: MainTab, val tool: DesktopTool?)

class NavState {
    var destination by mutableStateOf(Destination(MainTab.TOOLS, null))

    fun back(): Boolean {
        if (destination.tool == null) return false
        destination = destination.copy(tool = null)
        return true
    }
}

/** Every tool keeps its files and options while you move around the app. */
class ToolStates {
    val compress = CompressState()
    val imagesToPdf = ImagesToPdfState()
    val merge = MergePdfState()
    val pdfToImages = PdfToImagesState()
    val convert = ConvertImagesState()
    val extract = ExtractZipState()
}

fun main() {
    // Native Windows look for the file pickers (JFileChooser).
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    History.load()
    application {
        val nav = remember { NavState() }
        val windowState = rememberWindowState(size = DpSize(1240.dp, 820.dp), position = WindowPosition(Alignment.Center))
        Window(
            onCloseRequest = ::exitApplication,
            state = windowState,
            title = "Morph",
            icon = rememberVectorPainter(Icons.Default.Compress),
            onPreviewKeyEvent = { event ->
                event.key == Key.Escape && event.type == KeyEventType.KeyDown && nav.back()
            }
        ) {
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(1000, 680)
                DropBus.install(window)
                // The drawing canvas can be attached after the first frame: cover it too.
                delay(800)
                DropBus.install(window)
            }
            CompositionLocalProvider(LocalWindow provides window) {
                MorphTheme(AppSettings.themeMode, AppSettings.reduceMotion) {
                    App(nav)
                }
            }
        }
    }
}

@Composable
fun App(nav: NavState) {
    val states = remember { ToolStates() }
    val scope = rememberCoroutineScope()
    val reduce = LocalReduceMotion.current
    Row(Modifier.fillMaxSize().background(OmniBg)) {
        NavigationRail(containerColor = OmniSurface, modifier = Modifier.fillMaxHeight()) {
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(TintCompress, TintPdf))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Compress, contentDescription = "Morph", tint = Color.White)
            }
            Spacer(Modifier.height(22.dp))
            MainTab.entries.forEach { tab ->
                NavigationRailItem(
                    selected = nav.destination.tab == tab,
                    onClick = { nav.destination = Destination(tab, null) },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(tab.label) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = OmniAccent,
                        selectedTextColor = OmniAccent,
                        indicatorColor = OmniAccentSoft,
                        unselectedIconColor = OmniTextMuted,
                        unselectedTextColor = OmniTextMuted
                    ),
                    modifier = Modifier.padding(vertical = 4.dp).pointerHoverIcon(PointerIcon.Hand)
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(start = 32.dp, end = 32.dp, top = 28.dp, bottom = 24.dp)) {
            AnimatedContent(
                targetState = nav.destination,
                transitionSpec = { screenTransition(reduce, forward = targetState.tool != null || targetState.tab.ordinal > initialState.tab.ordinal) },
                label = "screen"
            ) { destination ->
                val back = { nav.back(); Unit }
                when (destination.tab) {
                    MainTab.HISTORY -> HistoryScreen()
                    MainTab.SETTINGS -> SettingsScreen()
                    MainTab.TOOLS -> when (destination.tool) {
                        null -> HomeScreen(
                            onOpen = { nav.destination = Destination(MainTab.TOOLS, it) },
                            onDropToCompress = { files ->
                                nav.destination = Destination(MainTab.TOOLS, DesktopTool.COMPRESS)
                                states.compress.add(scope, files)
                            }
                        )
                        DesktopTool.COMPRESS -> CompressScreen(states.compress, back)
                        DesktopTool.IMAGES_TO_PDF -> ImagesToPdfScreen(states.imagesToPdf, back)
                        DesktopTool.MERGE_PDF -> MergePdfScreen(states.merge, back)
                        DesktopTool.PDF_TO_IMAGES -> PdfToImagesScreen(states.pdfToImages, back)
                        DesktopTool.CONVERT_IMAGES -> ConvertImagesScreen(states.convert, back)
                        DesktopTool.EXTRACT_ZIP -> ExtractZipScreen(states.extract, back)
                    }
                }
            }
        }
    }
}

/** Tools slide in from the right, going back slides them out; "Riduci animazioni" cuts it. */
private fun screenTransition(reduce: Boolean, forward: Boolean): ContentTransform {
    if (reduce) return ContentTransform(EnterTransition.None, ExitTransition.None)
    val direction = if (forward) 1 else -1
    return ContentTransform(
        fadeIn(tween(220, delayMillis = 60)) + slideInHorizontally(tween(280)) { it / 14 * direction },
        fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { -it / 18 * direction }
    )
}
