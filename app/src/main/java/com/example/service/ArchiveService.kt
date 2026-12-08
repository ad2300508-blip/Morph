package com.example.service

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.model.ArchiveConfig
import com.example.model.ArchiveItem
import com.example.util.BitmapLoader
import com.example.util.FileNames
import com.example.util.OutputFolder
import com.example.util.OutputStorage
import com.example.util.resultOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

class ArchiveService(private val context: Context) {

    private val pdfTools by lazy { PdfToolsService(context) }
    private val audio by lazy { AudioConverterService(context) }

    companion object {
        /** Formats that are already compressed: deflating them again wastes time for ~0 % gain. */
        val ALREADY_COMPRESSED = setOf(
            "zip", "7z", "rar", "gz", "tgz", "bz2", "xz",
            "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif",
            "mp3", "aac", "m4a", "ogg", "opus", "flac",
            "mp4", "m4v", "mkv", "mov", "avi", "webm", "3gp",
            "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub", "apk"
        )

        /** Audio re-encoded to AAC/M4A by "Ricomprimi l'audio". */
        val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav")

        /** "Originale" still caps decoding, so a 200 MP panorama can't exhaust memory. */
        private const val ORIGINAL_MAX_SIDE = 8192
    }

    data class ZipResult(val uri: Uri, val zipBytes: Long, val originalBytes: Long, val optimizedFiles: Int)

    private class Prepared(val path: String, val temp: File?, val optimized: Boolean)

    /**
     * Streams every file into the ZIP (no full copy in RAM), keeping folder paths. Photos and PDFs
     * can be re-encoded first and are kept only when smaller; formats that are already compressed
     * are stored instead of deflated, which is much faster for the same size.
     */
    suspend fun createZip(
        items: List<ArchiveItem>,
        config: ArchiveConfig,
        onProgress: (Int, Int) -> Unit
    ): Result<ZipResult> = withContext(Dispatchers.IO) {
        resultOf {
            val fileName = FileNames.stamped(config.zipFileName, "Archivio", "zip")
            var written = 0L
            var optimized = 0
            val buffer = ByteArray(64 * 1024)
            val usedPaths = HashSet<String>()
            val level = config.compressionLevel.coerceIn(0, 9)

            val uri = OutputStorage.save(context, fileName, "application/zip", OutputFolder.ARCHIVES) { out ->
                val counting = CountingOutputStream(out)
                ZipOutputStream(counting).use { zip ->
                    items.forEachIndexed { index, item ->
                        coroutineContext.ensureActive()
                        onProgress(index + 1, items.size)
                        val prepared = prepare(item, config)
                        try {
                            val path = uniquePath(prepared.path, usedPaths)
                            val ext = path.substringAfterLast('.', "").lowercase()
                            val store = config.storeCompressed && (prepared.optimized || ext in ALREADY_COMPRESSED)
                            // The level applies from the next entry on, so it can change per file.
                            zip.setLevel(if (store) 0 else level)
                            val input = prepared.temp?.inputStream() ?: context.contentResolver.openInputStream(item.uri)
                                ?: throw IllegalStateException("Impossibile leggere ${item.name}")
                            input.use { stream ->
                                zip.putNextEntry(ZipEntry(path))
                                while (true) {
                                    val read = stream.read(buffer)
                                    if (read < 0) break
                                    zip.write(buffer, 0, read)
                                }
                                zip.closeEntry()
                            }
                            if (prepared.optimized) optimized++
                        } finally {
                            prepared.temp?.delete()
                        }
                    }
                    zip.finish()
                    written = counting.count
                }
            }
            ZipResult(uri, written, items.sumOf { it.sizeBytes }, optimized)
        }
    }

    /** Optimised temp copy of a photo, PDF or audio file when that is smaller, otherwise the original. */
    private suspend fun prepare(item: ArchiveItem, config: ArchiveConfig): Prepared {
        val path = FileNames.sanitizePath(item.path, item.name)
        val ext = item.name.substringAfterLast('.', "").lowercase()
        val isPng = ext == "png" || item.mimeType == "image/png"
        val isPhoto = ext in setOf("jpg", "jpeg", "bmp") || item.mimeType == "image/jpeg" || item.mimeType == "image/bmp"
        if (config.optimizeImages && (isPhoto || (isPng && config.pngToJpg))) {
            val temp = runCatching { reencodePhoto(item, config, allowAlpha = !isPng) }.getOrNull()
            if (temp != null) {
                if (temp.length() in 1 until item.sizeBytes.coerceAtLeast(1)) {
                    val newPath = if (ext == "jpg" || ext == "jpeg") path else FileNames.withExtension(path, "jpg")
                    return Prepared(newPath, temp, optimized = true)
                }
                temp.delete()
            }
        }
        if (config.optimizePdf && (ext == "pdf" || item.mimeType == "application/pdf")) {
            val temp = File(context.cacheDir, "zip_pdf_${System.nanoTime()}.pdf")
            val replaced = try {
                pdfTools.compressToFile(item.uri, config.pdfLevel, temp)
            } catch (e: kotlinx.coroutines.CancellationException) {
                temp.delete()
                throw e
            } catch (t: Throwable) {
                0
            }
            if (replaced > 0 && temp.length() in 1 until item.sizeBytes.coerceAtLeast(1)) {
                return Prepared(path, temp, optimized = true)
            }
            temp.delete()
        }
        val isAudio = ext in AUDIO_EXTENSIONS || item.mimeType in setOf("audio/mpeg", "audio/mp4", "audio/aac", "audio/x-wav", "audio/wav")
        if (config.compressAudio && isAudio) {
            val temp = File(context.cacheDir, "zip_audio_${System.nanoTime()}.m4a")
            val done = try {
                audio.compressToM4a(item.uri, item.name, config.audioKbps, temp)
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                temp.delete()
                throw e
            } catch (t: Throwable) {
                false
            }
            // Below 95 %: re-encoding an already light file would only lose quality.
            if (done && temp.length() in 1 until item.sizeBytes.coerceAtLeast(1) * 95 / 100) {
                val newPath = if (ext == "m4a") path else FileNames.withExtension(path, "m4a")
                return Prepared(newPath, temp, optimized = true)
            }
            temp.delete()
        }
        return Prepared(path, null, optimized = false)
    }

    /** JPEG copy at the chosen quality and size; null for PNGs with real transparency. */
    private fun reencodePhoto(item: ArchiveItem, config: ArchiveConfig, allowAlpha: Boolean): File? {
        val maxSide = if (config.imageMaxSide > 0) config.imageMaxSide else ORIGINAL_MAX_SIDE
        var bitmap = BitmapLoader.decode(context, item.uri, maxSide) ?: return null
        if (!allowAlpha && bitmap.hasAlpha()) {
            bitmap.recycle()
            return null
        }
        bitmap = BitmapLoader.flattenOnWhite(bitmap)
        val temp = File(context.cacheDir, "zip_img_${System.nanoTime()}.jpg")
        try {
            temp.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.JPEG, config.imageQuality.coerceIn(30, 95), it) }
        } finally {
            bitmap.recycle()
        }
        return temp
    }

    private fun uniquePath(path: String, used: MutableSet<String>): String {
        var candidate = path
        var n = 2
        while (!used.add(candidate.lowercase())) {
            val slash = path.lastIndexOf('/')
            val dir = path.substring(0, slash + 1)
            val name = path.substring(slash + 1)
            val dot = name.lastIndexOf('.')
            candidate = if (dot > 0) "$dir${name.substring(0, dot)} ($n)${name.substring(dot)}" else "$dir$name ($n)"
            n++
        }
        return candidate
    }

    data class ExtractedFile(val name: String, val uri: Uri, val sizeBytes: Long)

    /** Lists the entries of a ZIP without extracting it (name, uncompressed size when known). */
    suspend fun listZip(uri: Uri): Result<List<Pair<String, Long>>> = withContext(Dispatchers.IO) {
        resultOf {
            val entries = mutableListOf<Pair<String, Long>>()
            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (!entry.isDirectory) entries += entry.name to entry.size
                        zip.closeEntry()
                    }
                }
            } ?: throw IllegalStateException("Impossibile aprire l'archivio")
            if (entries.isEmpty()) throw IllegalStateException("L'archivio è vuoto o non è uno ZIP valido")
            entries
        }
    }

    /**
     * Extracts every file of a ZIP into Download/Morph/Archives. Folder structure is flattened
     * into the file name ("cartella_file.txt") and path traversal entries are neutralised.
     */
    suspend fun extractZip(
        uri: Uri,
        onProgress: (Int, String) -> Unit
    ): Result<List<ExtractedFile>> = withContext(Dispatchers.IO) {
        resultOf {
            val results = mutableListOf<ExtractedFile>()
            val usedNames = mutableListOf<String>()
            val buffer = ByteArray(64 * 1024)
            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    var index = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) continue
                        index++
                        val flatName = entry.name.replace('\\', '/').split('/')
                            .filter { it.isNotBlank() && it != "." && it != ".." }
                            .joinToString("_")
                        val safeName = FileNames.dedupe(usedNames + FileNames.sanitize(flatName, "file_$index")).last()
                        usedNames += safeName
                        onProgress(index, safeName)

                        // Copy to a temp file first so a broken entry never leaves a half file in Download.
                        val temp = File(context.cacheDir, "unzip_${System.nanoTime()}")
                        try {
                            temp.outputStream().buffered().use { out ->
                                while (true) {
                                    val read = zip.read(buffer)
                                    if (read < 0) break
                                    out.write(buffer, 0, read)
                                }
                            }
                            val saved = OutputStorage.save(context, safeName, mimeFor(safeName), OutputFolder.ARCHIVES) { out ->
                                temp.inputStream().use { it.copyTo(out) }
                            }
                            results += ExtractedFile(safeName, saved, temp.length())
                        } finally {
                            temp.delete()
                        }
                        zip.closeEntry()
                    }
                }
            } ?: throw IllegalStateException("Impossibile aprire l'archivio")
            if (results.isEmpty()) throw IllegalStateException("L'archivio non contiene file")
            results
        }
    }

    private fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private class CountingOutputStream(private val target: java.io.OutputStream) : java.io.OutputStream() {
        var count = 0L
            private set

        override fun write(b: Int) {
            target.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            target.write(b, off, len)
            count += len
        }

        override fun flush() = target.flush()

        // The underlying stream is closed by OutputStorage.
        override fun close() = target.flush()
    }
}
