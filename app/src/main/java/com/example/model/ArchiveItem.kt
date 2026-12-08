package com.example.model

import android.net.Uri
import com.example.service.PdfCompressionLevel

data class ArchiveItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val uri: Uri,
    val name: String,
    val sizeBytes: Long = 0,
    val mimeType: String = "",
    /** Path inside the archive: the name, or "Cartella/sub/name" for files added with a folder. */
    val path: String = name
)

data class ArchiveConfig(
    val zipFileName: String = "OmniArchive",
    val compressionLevel: Int = 6, // 0 (Store) to 9 (Maximum Deflate)
    /** JPG, MP4, DOCX, ZIP… are stored as they are: deflating them again only costs time. */
    val storeCompressed: Boolean = true,
    /** Re-encode JPG/BMP (and PNG when [pngToJpg]) as JPEG; kept only when smaller. */
    val optimizeImages: Boolean = true,
    val imageQuality: Int = 80,
    /** Longest side in pixels, 0 = original size. */
    val imageMaxSide: Int = 0,
    val pngToJpg: Boolean = false,
    /** Shrink the images inside PDFs; kept only when smaller. */
    val optimizePdf: Boolean = true,
    val pdfLevel: PdfCompressionLevel = PdfCompressionLevel.MEDIUM,
    /** Re-encode MP3/M4A/AAC/WAV as AAC (.m4a) at [audioKbps]; kept only when clearly smaller. */
    val compressAudio: Boolean = true,
    val audioKbps: Int = 96
)
