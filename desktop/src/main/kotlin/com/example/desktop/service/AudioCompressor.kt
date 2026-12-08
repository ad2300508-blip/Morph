package com.example.desktop.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/** Target bitrates offered for audio re-encoding. */
enum class AudioQuality(val kbps: Int, val label: String, val hint: String) {
    VOICE(64, "64 kbps", "Voce, lezioni, podcast: il file più leggero"),
    BALANCED(96, "96 kbps", "Musica ascoltabile, circa un terzo di un MP3 a 320"),
    MUSIC(128, "128 kbps", "Musica di buona qualità")
}

/**
 * Re-encodes MP3/M4A (and WAV/AAC) at a lower bitrate with the FFmpeg bundled through
 * org.bytedeco:ffmpeg (falls back to an `ffmpeg` on PATH). MP3 stays MP3, M4A stays M4A, WAV and
 * raw AAC become M4A. Tags and cover art are kept when the container allows it.
 */
object AudioCompressor {

    val EXTENSIONS = setOf("mp3", "m4a", "aac", "wav")

    private val executable: String? by lazy { locate() }

    internal fun executablePath(): String? = executable

    /** False when FFmpeg could not be found: audio files are then zipped unchanged. */
    val available: Boolean get() = executable != null

    /** Extension of the compressed copy of a file with extension [ext]. */
    fun outputExtension(ext: String): String = if (ext.lowercase() == "mp3") "mp3" else "m4a"

    /** True when [output] was written; the caller decides whether it is worth keeping. */
    suspend fun compress(input: File, quality: AudioQuality, output: File): Boolean = withContext(Dispatchers.IO) {
        val exe = executable ?: return@withContext false
        val ext = outputExtension(input.extension)
        // Cover art first; some covers can't go into the target container, so retry with audio only.
        run(arguments(exe, input, output, ext, quality.kbps, withCover = true), output) ||
            run(arguments(exe, input, output, ext, quality.kbps, withCover = false), output)
    }

    internal fun arguments(exe: String, input: File, output: File, ext: String, kbps: Int, withCover: Boolean): List<String> {
        val args = mutableListOf(exe, "-hide_banner", "-nostdin", "-loglevel", "error", "-y", "-i", input.absolutePath, "-map", "0:a:0")
        if (withCover) args += listOf("-map", "0:v:0?", "-c:v", "copy", "-disposition:v:0", "attached_pic") else args += "-vn"
        args += listOf("-map_metadata", "0")
        args += if (ext == "mp3") {
            listOf("-c:a", "libmp3lame", "-b:a", "${kbps}k", "-id3v2_version", "3", "-f", "mp3")
        } else {
            listOf("-c:a", "aac", "-b:a", "${kbps}k", "-movflags", "+faststart", "-f", "ipod")
        }
        args += output.absolutePath
        return args
    }

    private suspend fun run(command: List<String>, output: File): Boolean {
        output.delete()
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start()
        try {
            while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
                currentCoroutineContext().ensureActive()
            }
            val ok = process.exitValue() == 0 && output.length() > 0
            if (!ok) output.delete()
            return ok
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    private fun locate(): String? {
        bundled()?.let { return it }
        val onPath = runCatching {
            ProcessBuilder("ffmpeg", "-version")
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start()
                .waitFor(10, TimeUnit.SECONDS)
        }.getOrDefault(false)
        return if (onPath) "ffmpeg" else null
    }

    /** ffmpeg.exe from the GPL build jar (it has the MP3 encoder), extracted by JavaCPP on first use. */
    private fun bundled(): String? = runCatching {
        if (System.getProperty("org.bytedeco.javacpp.platform.extension").isNullOrEmpty()) {
            System.setProperty("org.bytedeco.javacpp.platform.extension", "-gpl")
        }
        org.bytedeco.javacpp.Loader.load(org.bytedeco.ffmpeg.ffmpeg::class.java)
    }.getOrNull()?.takeIf { File(it).isFile }
}
