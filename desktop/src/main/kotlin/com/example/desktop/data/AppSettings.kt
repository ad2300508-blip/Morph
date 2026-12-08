package com.example.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.desktop.theme.ThemeMode
import java.io.File
import java.util.prefs.Preferences

/** User settings, stored in the per-user Java preferences (the registry on Windows). */
object AppSettings {
    private val prefs: Preferences = Preferences.userRoot().node("com/example/morph")

    var themeMode by mutableStateOf(
        runCatching { ThemeMode.valueOf(prefs.get("theme", ThemeMode.SYSTEM.name)) }.getOrDefault(ThemeMode.SYSTEM)
    )
        private set

    var reduceMotion by mutableStateOf(prefs.getBoolean("reduce_motion", false))
        private set

    var openFolderWhenDone by mutableStateOf(prefs.getBoolean("open_folder", false))
        private set

    var outputDir by mutableStateOf(File(prefs.get("output_dir", defaultOutputDir().path)))
        private set

    fun updateTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.put("theme", mode.name)
    }

    fun updateReduceMotion(value: Boolean) {
        reduceMotion = value
        prefs.putBoolean("reduce_motion", value)
    }

    fun updateOpenFolderWhenDone(value: Boolean) {
        openFolderWhenDone = value
        prefs.putBoolean("open_folder", value)
    }

    fun updateOutputDir(dir: File) {
        outputDir = dir
        prefs.put("output_dir", dir.path)
    }

    fun resetOutputDir() = updateOutputDir(defaultOutputDir())

    /** `Download\Morph` in the user's home, like the Android app's `Download/Morph`. */
    fun defaultOutputDir(): File = File(File(System.getProperty("user.home"), "Downloads"), "Morph")

    /** Where the app keeps its own files (history): %APPDATA%\Morph on Windows. */
    fun dataDir(): File {
        val base = System.getenv("APPDATA")?.let(::File) ?: File(System.getProperty("user.home"), ".config")
        return File(base, "Morph").apply { mkdirs() }
    }
}
