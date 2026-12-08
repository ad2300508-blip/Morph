package com.example.desktop.service

import java.io.File
import java.text.DecimalFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** A file to process, with the path it should keep inside an archive or output folder. */
data class SourceFile(val file: File, val relativePath: String) {
    val size: Long get() = file.length()
    val extension: String get() = file.extension.lowercase()
}

object Files {
    /** Formats that are already compressed: deflating them again wastes time for ~0 % gain. */
    val ALREADY_COMPRESSED = setOf(
        "zip", "7z", "rar", "gz", "tgz", "bz2", "xz", "zst", "cab",
        "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif",
        "mp3", "aac", "m4a", "ogg", "opus", "flac",
        "mp4", "m4v", "mkv", "mov", "avi", "webm", "wmv",
        "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub", "jar", "apk", "msi"
    )

    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "bmp", "gif", "wbmp")

    /**
     * Expands dropped or picked paths: files stay as they are, folders are walked recursively and
     * keep their structure under the folder's own name. Hidden files and duplicates are skipped.
     */
    fun collect(paths: List<File>): List<SourceFile> {
        val seen = HashSet<String>()
        val result = ArrayList<SourceFile>()
        for (path in paths) {
            if (!path.exists()) continue
            if (path.isDirectory) {
                val root = path.parentFile ?: path
                path.walkTopDown()
                    .onEnter { !it.isHidden || it == path }
                    .filter { it.isFile && !it.isHidden }
                    .sortedBy { it.path.lowercase() }
                    .forEach { file ->
                        if (seen.add(file.canonicalPath)) {
                            result += SourceFile(file, file.relativeTo(root).invariantSeparatorsPath)
                        }
                    }
            } else if (seen.add(path.canonicalPath)) {
                result += SourceFile(path, path.name)
            }
        }
        return result
    }

    /** Makes every path unique ("a.txt", "a (2).txt", …), ignoring case like Windows does. */
    fun dedupe(paths: List<String>): List<String> {
        val used = HashSet<String>()
        return paths.map { uniquePath(it, used) }
    }

    /** [path], or "name (2).ext"… if [used] already holds it; the result is added to [used]. */
    fun uniquePath(path: String, used: MutableSet<String>): String {
        var candidate = path
        var n = 2
        while (!used.add(candidate.lowercase())) {
            val slash = path.lastIndexOf('/')
            val dir = if (slash >= 0) path.substring(0, slash + 1) else ""
            val name = path.substring(slash + 1)
            val dot = name.lastIndexOf('.')
            candidate = if (dot > 0) "$dir${name.substring(0, dot)} ($n)${name.substring(dot)}" else "$dir$name ($n)"
            n++
        }
        return candidate
    }

    /** A name Windows accepts: no reserved characters, no trailing dots or spaces. */
    fun sanitize(name: String, fallback: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimEnd('.', ' ')
        return cleaned.ifBlank { fallback }
    }

    /** `dir/name.ext`, or `dir/name (2).ext` … when something with that name already exists. */
    fun uniqueFile(dir: File, fileName: String): File {
        dir.mkdirs()
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        var n = 2
        while (candidate.exists()) {
            candidate = File(dir, "$base ($n)$ext")
            n++
        }
        return candidate
    }

    fun uniqueDir(parent: File, name: String): File {
        var candidate = File(parent, name)
        var n = 2
        while (candidate.exists()) {
            candidate = File(parent, "$name ($n)")
            n++
        }
        candidate.mkdirs()
        return candidate
    }

    fun stamp(): String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))

    fun replaceExtension(path: String, newExt: String): String {
        val slash = path.lastIndexOf('/')
        val dot = path.lastIndexOf('.')
        return if (dot > slash + 1) path.substring(0, dot + 1) + newExt else "$path.$newExt"
    }

    private val sizeFormat = DecimalFormat("#,##0.#")

    fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes / 1024.0
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return "${sizeFormat.format(value)} ${units[unit]}"
    }

    /** Percentage saved going from [before] to [after] bytes (negative when it grew). */
    fun savedPercent(before: Long, after: Long): Int =
        if (before <= 0) 0 else Math.round((before - after) * 100.0 / before).toInt()
}
