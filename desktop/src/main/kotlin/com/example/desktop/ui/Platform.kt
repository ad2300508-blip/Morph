package com.example.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.awt.Component
import java.awt.Container
import java.awt.Desktop
import java.awt.Window
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

val LocalWindow = staticCompositionLocalOf<Window?> { null }

/**
 * Files dragged from Explorer onto the window. The screen on display registers [handler];
 * [dragging] lights up drop zones while something hovers the window.
 */
object DropBus {
    var handler: ((List<File>) -> Unit)? = null
    var dragging by mutableStateOf(false)

    /**
     * Compose draws into a heavyweight canvas inside the frame, so a drop target only on the
     * content pane can miss drops: every component of the window gets one.
     */
    fun install(root: Component) {
        root.dropTarget = newTarget()
        if (root is Container) root.components.forEach(::install)
    }

    private fun newTarget(): DropTarget =
        object : DropTarget() {
            override fun dragEnter(event: DropTargetDragEvent) {
                if (event.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    event.acceptDrag(DnDConstants.ACTION_COPY)
                    dragging = true
                } else {
                    event.rejectDrag()
                }
            }

            override fun dragExit(event: DropTargetEvent) {
                dragging = false
            }

            @Synchronized
            override fun drop(event: DropTargetDropEvent) {
                dragging = false
                if (!event.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    event.rejectDrop()
                    return
                }
                event.acceptDrop(DnDConstants.ACTION_COPY)
                val files = runCatching {
                    (event.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>()
                }.getOrDefault(emptyList())
                event.dropComplete(files.isNotEmpty())
                if (files.isNotEmpty()) handler?.invoke(files)
            }
        }
}

object Pickers {
    private var lastDir: File? = null

    private fun chooser(title: String): JFileChooser = JFileChooser(lastDir).apply { dialogTitle = title }

    /** Multi-selection of files (and folders when [allowFolders]), filtered by [extensions]. */
    fun pickFiles(
        parent: Window?,
        title: String,
        extensions: List<String> = emptyList(),
        filterName: String = "",
        multiple: Boolean = true,
        allowFolders: Boolean = false
    ): List<File> {
        val chooser = chooser(title).apply {
            isMultiSelectionEnabled = multiple
            fileSelectionMode = if (allowFolders) JFileChooser.FILES_AND_DIRECTORIES else JFileChooser.FILES_ONLY
            if (extensions.isNotEmpty()) {
                fileFilter = FileNameExtensionFilter(filterName.ifBlank { extensions.joinToString(", ") { it.uppercase() } }, *extensions.toTypedArray())
            }
        }
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return emptyList()
        val picked = if (multiple) chooser.selectedFiles.toList() else listOfNotNull(chooser.selectedFile)
        lastDir = picked.firstOrNull()?.let { if (it.isDirectory) it.parentFile else it.parentFile }
        return picked
    }

    fun pickFolder(parent: Window?, title: String, start: File? = null): File? {
        val chooser = JFileChooser(start ?: lastDir).apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return null
        return chooser.selectedFile
    }
}

object Shell {
    private val isWindows = System.getProperty("os.name").lowercase().contains("win")

    /** Opens a folder in Explorer, or a file with its default app. */
    fun open(file: File) {
        runCatching {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(file)
        }
    }

    /** Explorer window on the file's folder with the file selected. */
    fun reveal(file: File) {
        if (file.isDirectory) return open(file)
        val done = isWindows && runCatching {
            ProcessBuilder("explorer.exe", "/select,", file.absolutePath).start()
        }.isSuccess
        if (!done) file.parentFile?.let(::open)
    }
}

/** Makes the screen on display the receiver of files dropped on the window. */
@androidx.compose.runtime.Composable
fun RegisterDrop(onDrop: (List<File>) -> Unit) {
    val current = androidx.compose.runtime.rememberUpdatedState(onDrop)
    androidx.compose.runtime.DisposableEffect(Unit) {
        val handler: (List<File>) -> Unit = { current.value(it) }
        DropBus.handler = handler
        onDispose { if (DropBus.handler === handler) DropBus.handler = null }
    }
}
