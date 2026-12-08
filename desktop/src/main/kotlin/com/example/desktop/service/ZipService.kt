package com.example.desktop.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipException
import java.util.zip.ZipFile

data class ZipEntryInfo(val path: String, val size: Long, val compressedSize: Long)

object ZipService {

    /** ZIPs made by Windows Explorer use the old DOS code page for names, not UTF-8. */
    private fun <T> open(file: File, block: (ZipFile) -> T): T = try {
        ZipFile(file, Charsets.UTF_8).use(block)
    } catch (e: ZipException) {
        ZipFile(file, Charset.forName("IBM437")).use(block)
    } catch (e: IllegalArgumentException) {
        ZipFile(file, Charset.forName("IBM437")).use(block)
    }

    fun list(file: File): List<ZipEntryInfo> = open(file) { zip ->
        zip.entries().asSequence().filter { !it.isDirectory }.map { ZipEntryInfo(it.name, it.size, it.compressedSize) }.toList()
    }

    /** Extracts into [outputDir], refusing entries that would escape it ("zip slip"). */
    suspend fun extract(file: File, outputDir: File, onProgress: (Int, Int) -> Unit): Int {
        val root = outputDir.canonicalFile
        root.mkdirs()
        val entries = open(file) { zip -> zip.entries().asSequence().filter { !it.isDirectory }.map { it.name }.toList() }
        val job = currentCoroutineContext()[Job]
        var done = 0
        open(file) { zip ->
            for (entry in zip.entries().asSequence().filter { !it.isDirectory }) {
                if (job?.isActive == false) throw CancellationException("Annullato")
                val safeName = entry.name.split('/', '\\').filter { it.isNotBlank() && it != "." && it != ".." }
                    .joinToString(File.separator) { Files.sanitize(it, "file") }
                if (safeName.isBlank()) continue
                val target = File(root, safeName).canonicalFile
                if (!target.path.startsWith(root.path + File.separator)) continue
                target.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it, 256 * 1024) } }
                if (entry.time > 0) target.setLastModified(entry.time)
                done++
                onProgress(done, entries.size)
            }
        }
        return done
    }
}
