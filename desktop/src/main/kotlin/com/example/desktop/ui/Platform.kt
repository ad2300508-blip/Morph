package com.example.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.awt.Component
import java.awt.Container
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.Toolkit
import java.awt.Window
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import org.lwjgl.PointerBuffer
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.jawt.JAWT
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_DrawingSurface_FreeDrawingSurfaceInfo
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_DrawingSurface_GetDrawingSurfaceInfo
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_DrawingSurface_Lock
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_DrawingSurface_Unlock
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_FreeDrawingSurface
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_GetAWT
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_GetDrawingSurface
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_LOCK_ERROR
import org.lwjgl.system.jawt.JAWTFunctions.JAWT_VERSION_1_4
import org.lwjgl.system.jawt.JAWTWin32DrawingSurfaceInfo
import org.lwjgl.util.nfd.NFDFilterItem
import org.lwjgl.util.nfd.NFDOpenDialogArgs
import org.lwjgl.util.nfd.NFDPickFolderArgs
import org.lwjgl.util.nfd.NativeFileDialog
import org.lwjgl.util.nfd.NativeFileDialog.NFD_CANCEL
import org.lwjgl.util.nfd.NativeFileDialog.NFD_OKAY
import org.lwjgl.util.nfd.NativeFileDialog.NFD_WINDOW_HANDLE_TYPE_WINDOWS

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

/**
 * File and folder pickers. On Windows they open the system dialog (IFileOpenDialog, the same as
 * Explorer: preview, search, quick access, OneDrive) through nativefiledialog; elsewhere, or if the
 * native library cannot load, they fall back to Swing's JFileChooser.
 */
object Pickers {
    private var lastDir: File? = null

    fun pickFiles(
        parent: Window?,
        title: String,
        extensions: List<String> = emptyList(),
        filterName: String = "",
        multiple: Boolean = true
    ): List<File> {
        val picked = NativePicker.files(parent, extensions, filterName, multiple, lastDir)
            ?: swingFiles(parent, title, extensions, filterName, multiple)
        picked.firstOrNull()?.parentFile?.let { lastDir = it }
        return picked
    }

    fun pickFolder(parent: Window?, title: String, start: File? = null): File? =
        pickFolders(parent, title, start, multiple = false).firstOrNull()

    /** One or more folders (Ctrl/Shift-click in the Windows dialog). */
    fun pickFolders(parent: Window?, title: String, start: File? = null, multiple: Boolean = true): List<File> {
        val picked = NativePicker.folders(parent, multiple, start ?: lastDir)
            ?: listOfNotNull(swingFolder(parent, title, start ?: lastDir))
        picked.firstOrNull()?.parentFile?.let { lastDir = it }
        return picked
    }

    private fun swingFiles(parent: Window?, title: String, extensions: List<String>, filterName: String, multiple: Boolean): List<File> {
        val chooser = JFileChooser(lastDir).apply {
            dialogTitle = title
            isMultiSelectionEnabled = multiple
            fileSelectionMode = JFileChooser.FILES_ONLY
            if (extensions.isNotEmpty()) {
                fileFilter = FileNameExtensionFilter(filterLabel(extensions, filterName), *extensions.toTypedArray())
            }
        }
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return emptyList()
        return if (multiple) chooser.selectedFiles.toList() else listOfNotNull(chooser.selectedFile)
    }

    private fun swingFolder(parent: Window?, title: String, start: File?): File? {
        val chooser = JFileChooser(start).apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return null
        return chooser.selectedFile
    }

    internal fun filterLabel(extensions: List<String>, filterName: String): String =
        filterName.ifBlank { extensions.joinToString(", ") { it.uppercase() } }
}

/**
 * Windows file dialogs via LWJGL's nativefiledialog-extended. Each call returns null when the native
 * dialog is unavailable (not Windows, library failed to load, dialog error) so the caller falls back.
 *
 * The dialog runs on its own thread (COM needs a single-threaded apartment) while the AWT event
 * thread keeps dispatching through a SecondaryLoop, so the Compose window still repaints behind it.
 */
private object NativePicker {
    private val isWindows = System.getProperty("os.name").lowercase().contains("win")
    @Volatile private var broken = false
    private val busy = AtomicBoolean(false)

    fun files(parent: Window?, extensions: List<String>, filterName: String, multiple: Boolean, start: File?): List<File>? =
        run(parent) { stack, owner ->
            val filters = if (extensions.isEmpty()) null else NFDFilterItem.malloc(1, stack).also {
                it.get(0)
                    .name(stack.UTF8(Pickers.filterLabel(extensions, filterName)))
                    .spec(stack.UTF8(extensions.joinToString(",") { e -> e.lowercase() }))
            }
            val args = NFDOpenDialogArgs.calloc(stack)
                .filterList(filters)
                .defaultPath(start?.takeIf { it.isDirectory }?.let { stack.UTF8(it.absolutePath) })
                .parentWindow { it.type(NFD_WINDOW_HANDLE_TYPE_WINDOWS.toLong()).handle(owner) }
            val out = stack.mallocPointer(1)
            if (multiple) {
                readPathSet(stack, NativeFileDialog.NFD_OpenDialogMultiple_With(out, args), out)
            } else {
                readSingle(NativeFileDialog.NFD_OpenDialog_With(out, args), out)
            }
        }

    fun folders(parent: Window?, multiple: Boolean, start: File?): List<File>? =
        run(parent) { stack, owner ->
            val args = NFDPickFolderArgs.calloc(stack)
                .defaultPath(start?.takeIf { it.isDirectory }?.let { stack.UTF8(it.absolutePath) })
                .parentWindow { it.type(NFD_WINDOW_HANDLE_TYPE_WINDOWS.toLong()).handle(owner) }
            val out = stack.mallocPointer(1)
            if (multiple) {
                readPathSet(stack, NativeFileDialog.NFD_PickFolderMultiple_With(out, args), out)
            } else {
                readSingle(NativeFileDialog.NFD_PickFolder_With(out, args), out)
            }
        }

    private fun readSingle(result: Int, out: PointerBuffer): List<File>? = when (result) {
        NFD_OKAY -> {
            val path = out.getStringUTF8(0)
            NativeFileDialog.NFD_FreePath(out.get(0))
            listOf(File(path))
        }
        NFD_CANCEL -> emptyList()
        else -> null
    }

    private fun readPathSet(stack: MemoryStack, result: Int, out: PointerBuffer): List<File>? = when (result) {
        NFD_OKAY -> {
            val set = out.get(0)
            try {
                val count = stack.mallocInt(1)
                if (NativeFileDialog.NFD_PathSet_GetCount(set, count) != NFD_OKAY) return null
                val item = stack.mallocPointer(1)
                (0 until count.get(0)).mapNotNull { i ->
                    if (NativeFileDialog.NFD_PathSet_GetPath(set, i, item) != NFD_OKAY) return@mapNotNull null
                    val path = item.getStringUTF8(0)
                    NativeFileDialog.NFD_PathSet_FreePath(item.get(0))
                    File(path)
                }
            } finally {
                NativeFileDialog.NFD_PathSet_Free(set)
            }
        }
        NFD_CANCEL -> emptyList()
        else -> null
    }

    private fun run(parent: Window?, dialog: (MemoryStack, Long) -> List<File>?): List<File>? {
        if (!isWindows || broken) return null
        // A second click while a dialog is open must not open another one.
        if (!busy.compareAndSet(false, true)) return emptyList()
        try {
            val owner = parent?.let(::hwndOf) ?: 0L
            var result: Result<List<File>?> = Result.success(null)
            val work = {
                result = runCatching {
                    if (NativeFileDialog.NFD_Init() != NFD_OKAY) return@runCatching null
                    try {
                        MemoryStack.stackPush().use { stack -> dialog(stack, owner) }
                    } finally {
                        NativeFileDialog.NFD_Quit()
                    }
                }
            }
            if (EventQueue.isDispatchThread()) {
                val loop = Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
                val thread = Thread({ try { work() } finally { loop.exit() } }, "morph-file-dialog")
                thread.isDaemon = true
                thread.start()
                // exit() before enter() makes enter() return at once; the join covers that race.
                loop.enter()
                thread.join()
            } else {
                work()
            }
            return result.getOrElse { error ->
                if (error is LinkageError) broken = true
                null
            }
        } finally {
            busy.set(false)
        }
    }

    /** The window's HWND through JAWT, so the dialog is modal to Morph and centred on it; 0 if unknown. */
    private fun hwndOf(window: Window): Long = runCatching {
        MemoryStack.stackPush().use { stack ->
            val awt = JAWT.calloc(stack).version(JAWT_VERSION_1_4)
            if (!JAWT_GetAWT(awt)) return@use 0L
            val surface = JAWT_GetDrawingSurface(window, awt.GetDrawingSurface()) ?: return@use 0L
            try {
                val lock = JAWT_DrawingSurface_Lock(surface, surface.Lock())
                if (lock and JAWT_LOCK_ERROR != 0) return@use 0L
                try {
                    val info = JAWT_DrawingSurface_GetDrawingSurfaceInfo(surface, surface.GetDrawingSurfaceInfo())
                        ?: return@use 0L
                    try {
                        JAWTWin32DrawingSurfaceInfo.create(info.platformInfo()).hwnd()
                    } finally {
                        JAWT_DrawingSurface_FreeDrawingSurfaceInfo(info, surface.FreeDrawingSurfaceInfo())
                    }
                } finally {
                    JAWT_DrawingSurface_Unlock(surface, surface.Unlock())
                }
            } finally {
                JAWT_FreeDrawingSurface(surface, awt.FreeDrawingSurface())
            }
        }
    }.getOrDefault(0L)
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
