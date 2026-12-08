package com.example.desktop.service

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class CompressMode(val label: String, val hint: String) {
    ARCHIVE("Un unico ZIP", "Tutti i file e le cartelle in un archivio"),
    ZIP_EACH("Uno ZIP per file", "Ogni file nel suo archivio, stessa struttura"),
    SEPARATE("File ottimizzati", "Foto, PDF e audio più leggeri, senza archivio")
}

enum class ZipLevel(val label: String, val level: Int) {
    STORE("Nessuna", Deflater.NO_COMPRESSION),
    FAST("Veloce", Deflater.BEST_SPEED),
    NORMAL("Normale", Deflater.DEFAULT_COMPRESSION),
    MAX("Massima", Deflater.BEST_COMPRESSION)
}

data class CompressOptions(
    val mode: CompressMode = CompressMode.ARCHIVE,
    val zipLevel: ZipLevel = ZipLevel.MAX,
    /** Store formats that are already compressed (JPG, MP4, DOCX…) instead of deflating them. */
    val storeCompressed: Boolean = true,
    val optimizeImages: Boolean = true,
    val imageQuality: Int = 80,
    /** Longest side in pixels; 0 keeps the original size. */
    val imageMaxSide: Int = 0,
    val pngToJpg: Boolean = false,
    val optimizePdf: Boolean = true,
    val pdfPreset: PdfPreset = PdfPreset.BALANCED,
    val stripPdfMetadata: Boolean = false,
    /** Re-encode MP3/M4A/WAV at [audioQuality]; kept only when clearly smaller. */
    val compressAudio: Boolean = true,
    val audioQuality: AudioQuality = AudioQuality.BALANCED,
    val outputName: String = ""
)

enum class Method(val label: String) {
    IMAGE("Foto ricompressa"),
    PDF("PDF ottimizzato"),
    AUDIO("Audio ricompresso"),
    DEFLATE("Compresso"),
    STORED("Già compresso"),
    COPIED("Invariato")
}

data class FileOutcome(val path: String, val originalBytes: Long, val finalBytes: Long, val method: Method)

data class CompressReport(
    /** The ZIP, or the folder holding the results. */
    val output: File,
    val items: List<FileOutcome>
) {
    val originalTotal: Long get() = items.sumOf { it.originalBytes }
    val finalTotal: Long get() = if (output.isFile) output.length() else items.sumOf { it.finalBytes }
}

data class Progress(val done: Int, val total: Int, val current: String)

/**
 * Compresses any mix of files and folders. Photos and PDFs can be re-encoded first (kept only when
 * that actually makes them smaller); everything then goes through ZIP deflate, except formats that
 * are already compressed, which are stored to save time.
 */
class CompressionService(private val tempDir: File = File(System.getProperty("java.io.tmpdir"), "morph")) {

    private class Prepared(val source: SourceFile, val path: String, val file: File, val method: Method, val temp: Boolean)

    suspend fun compress(
        sources: List<SourceFile>,
        options: CompressOptions,
        outputDir: File,
        onProgress: (Progress) -> Unit
    ): CompressReport {
        require(sources.isNotEmpty()) { "Nessun file da comprimere" }
        tempDir.mkdirs()
        val baseName = Files.sanitize(options.outputName, "").ifBlank { defaultName(sources) }
        val total = sources.size
        val prepared = ArrayList<Prepared>()
        try {
            return when (options.mode) {
                CompressMode.ARCHIVE -> {
                    val zipFile = Files.uniqueFile(outputDir, "$baseName.zip")
                    val outcomes = ArrayList<FileOutcome>()
                    try {
                        ZipOutputStream(zipFile.outputStream().buffered(256 * 1024)).use { zip ->
                            val used = HashSet<String>()
                            sources.forEachIndexed { index, source ->
                                currentCoroutineContext().ensureActive()
                                onProgress(Progress(index, total, source.relativePath))
                                val item = prepare(source, options, used).also { prepared += it }
                                outcomes += writeEntry(zip, item, options)
                                if (item.temp) item.file.delete()
                            }
                        }
                    } catch (e: Throwable) {
                        zipFile.delete()
                        throw e
                    }
                    onProgress(Progress(total, total, ""))
                    CompressReport(zipFile, outcomes)
                }

                CompressMode.ZIP_EACH, CompressMode.SEPARATE -> {
                    val folder = Files.uniqueDir(outputDir, baseName)
                    val outcomes = ArrayList<FileOutcome>()
                    try {
                        val used = HashSet<String>()
                        sources.forEachIndexed { index, source ->
                            currentCoroutineContext().ensureActive()
                            onProgress(Progress(index, total, source.relativePath))
                            val item = prepare(source, options, used).also { prepared += it }
                            outcomes += if (options.mode == CompressMode.ZIP_EACH) {
                                val target = File(folder, "${item.path}.zip").apply { parentFile.mkdirs() }
                                ZipOutputStream(target.outputStream().buffered(256 * 1024)).use { zip ->
                                    writeEntry(zip, item.copyWithPath(item.path.substringAfterLast('/')), options)
                                }.copy(path = item.path, finalBytes = target.length())
                            } else {
                                val target = File(folder, item.path).apply { parentFile.mkdirs() }
                                item.file.copyTo(target, overwrite = true)
                                target.setLastModified(source.file.lastModified())
                                FileOutcome(item.path, source.size, target.length(), item.method)
                            }
                            if (item.temp) item.file.delete()
                        }
                    } catch (e: Throwable) {
                        folder.deleteRecursively()
                        throw e
                    }
                    onProgress(Progress(total, total, ""))
                    CompressReport(folder, outcomes)
                }
            }
        } finally {
            prepared.filter { it.temp }.forEach { it.file.delete() }
        }
    }

    private fun Prepared.copyWithPath(newPath: String) = Prepared(source, newPath, file, method, temp)

    private fun writeEntry(zip: ZipOutputStream, item: Prepared, options: CompressOptions): FileOutcome {
        val ext = item.path.substringAfterLast('.', "").lowercase()
        val store = options.zipLevel == ZipLevel.STORE ||
            (options.storeCompressed && (ext in Files.ALREADY_COMPRESSED || item.method == Method.IMAGE || item.method == Method.AUDIO))
        // The level can change between entries: it applies from the next putNextEntry on.
        zip.setLevel(if (store) Deflater.NO_COMPRESSION else options.zipLevel.level)
        val entry = ZipEntry(item.path).apply { time = item.source.file.lastModified() }
        zip.putNextEntry(entry)
        item.file.inputStream().use { it.copyToCancellable(zip) }
        zip.closeEntry()
        val method = when {
            item.method == Method.IMAGE || item.method == Method.PDF || item.method == Method.AUDIO -> item.method
            store -> Method.STORED
            else -> Method.DEFLATE
        }
        return FileOutcome(item.path, item.source.size, entry.compressedSize.takeIf { it >= 0 } ?: item.file.length(), method)
    }

    private fun InputStream.copyToCancellable(out: java.io.OutputStream) {
        val buffer = ByteArray(256 * 1024)
        while (true) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            val read = read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
        }
    }

    /** Optimised temp copy when that is smaller, otherwise the original file. */
    private suspend fun prepare(source: SourceFile, options: CompressOptions, used: MutableSet<String>): Prepared {
        val item = optimized(source, options)
        return item.copyWithPath(Files.uniquePath(item.path, used))
    }

    private suspend fun optimized(source: SourceFile, options: CompressOptions): Prepared {
        val path = source.relativePath
        val ext = source.extension
        if (options.optimizeImages && ext in setOf("jpg", "jpeg", "png", "bmp")) {
            val encoded = ImageOptimizer.optimize(source.file, options.imageQuality, options.imageMaxSide, options.pngToJpg)
            if (encoded != null && encoded.bytes.size < source.size) {
                val temp = File.createTempFile("img", ".${encoded.extension}", tempDir)
                temp.writeBytes(encoded.bytes)
                val newPath = if (encoded.extension == ext || (ext == "jpeg" && encoded.extension == "jpg")) path
                else Files.replaceExtension(path, encoded.extension)
                return Prepared(source, newPath, temp, Method.IMAGE, temp = true)
            }
        }
        if (options.optimizePdf && ext == "pdf") {
            val temp = File.createTempFile("pdf", ".pdf", tempDir)
            val improved = runCatching {
                PdfService.optimize(source.file, options.pdfPreset, options.stripPdfMetadata, temp)
            }.getOrElse { e ->
                temp.delete()
                if (e is kotlinx.coroutines.CancellationException) throw e
                false
            }
            if (improved && temp.length() in 1 until source.size) {
                return Prepared(source, path, temp, Method.PDF, temp = true)
            }
            temp.delete()
        }
        if (options.compressAudio && ext in AudioCompressor.EXTENSIONS) {
            val outExt = AudioCompressor.outputExtension(ext)
            val temp = File.createTempFile("audio", ".$outExt", tempDir)
            val done = try {
                AudioCompressor.compress(source.file, options.audioQuality, temp)
            } catch (e: kotlinx.coroutines.CancellationException) {
                temp.delete()
                throw e
            } catch (e: Exception) {
                false
            }
            // Below 95 %: re-encoding an already small file only loses quality.
            if (done && temp.length() in 1 until source.size * 95 / 100) {
                val newPath = if (outExt == ext) path else Files.replaceExtension(path, outExt)
                return Prepared(source, newPath, temp, Method.AUDIO, temp = true)
            }
            temp.delete()
        }
        return Prepared(source, path, source.file, Method.COPIED, temp = false)
    }

    private fun defaultName(sources: List<SourceFile>): String {
        val first = sources.first().relativePath.substringBefore('/')
        val single = sources.all { it.relativePath.substringBefore('/') == first }
        val base = if (single) first.substringBeforeLast('.').ifBlank { first } else "Morph-compressi"
        return "$base-${Files.stamp()}"
    }
}
