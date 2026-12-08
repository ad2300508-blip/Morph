package com.example.desktop.service

import java.awt.Color
import java.awt.Image
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.AffineTransformOp
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

enum class ImageFormat(val label: String, val extension: String) {
    JPG("JPG", "jpg"),
    PNG("PNG", "png"),
    BMP("BMP", "bmp")
}

/** Re-encodes pictures with ImageIO: EXIF-aware decode, high-quality downscale, JPEG quality. */
object ImageOptimizer {

    class Encoded(val bytes: ByteArray, val extension: String)

    /**
     * Smaller copy of [input]: JPEG/BMP become JPEG at [quality]; PNG stays PNG unless
     * [pngToJpg] is on and it has no transparency. Null when the file can't be decoded.
     */
    fun optimize(input: File, quality: Int, maxSide: Int, pngToJpg: Boolean): Encoded? {
        val image = runCatching { readOriented(input) }.getOrNull() ?: return null
        val scaled = downscale(image, maxSide)
        val ext = input.extension.lowercase()
        val toJpeg = ext != "png" && ext != "gif" || (ext == "png" && pngToJpg && !hasTransparency(scaled))
        return runCatching {
            if (toJpeg) Encoded(encodeJpeg(scaled, quality), "jpg") else Encoded(encodePng(scaled), "png")
        }.getOrNull()
    }

    fun convert(input: File, format: ImageFormat, quality: Int, maxSide: Int): ByteArray {
        val image = readOriented(input) ?: throw IllegalArgumentException("Formato immagine non supportato: ${input.name}")
        val scaled = downscale(image, maxSide)
        return when (format) {
            ImageFormat.JPG -> encodeJpeg(scaled, quality)
            ImageFormat.PNG -> encodePng(scaled)
            ImageFormat.BMP -> encodeWith(toRgb(scaled), "bmp")
        }
    }

    /** Decodes [file] and applies its EXIF orientation, so phone photos aren't sideways. */
    fun readOriented(file: File): BufferedImage? {
        val image = ImageIO.read(file) ?: return null
        val ext = file.extension.lowercase()
        val orientation = if (ext == "jpg" || ext == "jpeg") runCatching { exifOrientation(file) }.getOrDefault(1) else 1
        return applyOrientation(image, orientation)
    }

    fun downscale(image: BufferedImage, maxSide: Int): BufferedImage {
        val longest = maxOf(image.width, image.height)
        if (maxSide <= 0 || longest <= maxSide) return image
        val scale = maxSide.toDouble() / longest
        val w = maxOf(1, Math.round(image.width * scale).toInt())
        val h = maxOf(1, Math.round(image.height * scale).toInt())
        // Area averaging gives clean downscales (no aliasing) where bilinear would shimmer.
        val smooth = image.getScaledInstance(w, h, Image.SCALE_AREA_AVERAGING)
        val type = if (image.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
        val out = BufferedImage(w, h, type)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.drawImage(smooth, 0, 0, null)
        g.dispose()
        return out
    }

    fun encodeJpeg(image: BufferedImage, quality: Int): ByteArray {
        val rgb = toRgb(image)
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val param = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = quality.coerceIn(5, 100) / 100f
        }
        val bytes = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(bytes).use { stream ->
            writer.output = stream
            writer.write(null, IIOImage(rgb, null, null), param)
        }
        writer.dispose()
        return bytes.toByteArray()
    }

    fun encodePng(image: BufferedImage): ByteArray = encodeWith(image, "png")

    private fun encodeWith(image: BufferedImage, format: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        if (!ImageIO.write(image, format, bytes)) throw IllegalStateException("Impossibile scrivere $format")
        return bytes.toByteArray()
    }

    /** JPEG has no alpha: flatten on white so transparent areas don't turn black. */
    fun toRgb(image: BufferedImage): BufferedImage {
        if (image.type == BufferedImage.TYPE_INT_RGB) return image
        val out = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, image.width, image.height)
        g.drawImage(image, 0, 0, null)
        g.dispose()
        return out
    }

    fun hasTransparency(image: BufferedImage): Boolean {
        if (!image.colorModel.hasAlpha()) return false
        val row = IntArray(image.width)
        for (y in 0 until image.height) {
            image.getRGB(0, y, image.width, 1, row, 0, image.width)
            if (row.any { (it ushr 24) != 0xFF }) return true
        }
        return false
    }

    fun applyOrientation(image: BufferedImage, orientation: Int): BufferedImage {
        if (orientation !in 2..8) return image
        val w = image.width.toDouble()
        val h = image.height.toDouble()
        val t = AffineTransform()
        when (orientation) {
            2 -> { t.translate(w, 0.0); t.scale(-1.0, 1.0) }
            3 -> { t.translate(w, h); t.rotate(Math.PI) }
            4 -> { t.translate(0.0, h); t.scale(1.0, -1.0) }
            5 -> { t.rotate(-Math.PI / 2); t.scale(-1.0, 1.0) }
            6 -> { t.translate(h, 0.0); t.rotate(Math.PI / 2) }
            7 -> { t.scale(-1.0, 1.0); t.translate(-h, 0.0); t.translate(0.0, w); t.rotate(3 * Math.PI / 2) }
            8 -> { t.translate(0.0, w); t.rotate(3 * Math.PI / 2) }
        }
        val swap = orientation >= 5
        val outW = if (swap) image.height else image.width
        val outH = if (swap) image.width else image.height
        val type = if (image.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
        val out = BufferedImage(outW, outH, type)
        AffineTransformOp(t, AffineTransformOp.TYPE_NEAREST_NEIGHBOR).filter(toType(image, type), out)
        return out
    }

    private fun toType(image: BufferedImage, type: Int): BufferedImage {
        if (image.type == type) return image
        val out = BufferedImage(image.width, image.height, type)
        val g = out.createGraphics()
        g.drawImage(image, 0, 0, null)
        g.dispose()
        return out
    }

    /** Reads the EXIF Orientation tag (0x0112) from a JPEG's APP1 segment; 1 when absent. */
    fun exifOrientation(file: File): Int {
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readUnsignedShort() != 0xFFD8) return 1
            while (true) {
                val marker = input.readUnsignedShort()
                if (marker and 0xFF00 != 0xFF00 || marker == 0xFFDA || marker == 0xFFD9) return 1
                val length = input.readUnsignedShort() - 2
                if (length < 0) return 1
                if (marker != 0xFFE1) {
                    input.skipNBytes(length.toLong())
                    continue
                }
                val data = ByteArray(length)
                input.readFully(data)
                return orientationFromApp1(data)
            }
        }
    }

    internal fun orientationFromApp1(data: ByteArray): Int {
        if (data.size < 14 || String(data, 0, 4, Charsets.US_ASCII) != "Exif") return 1
        val tiff = 6
        val little = data[tiff] == 'I'.code.toByte()
        fun u16(at: Int): Int {
            if (at + 1 >= data.size) return -1
            val a = data[at].toInt() and 0xFF
            val b = data[at + 1].toInt() and 0xFF
            return if (little) a or (b shl 8) else (a shl 8) or b
        }
        fun u32(at: Int): Long {
            if (at + 3 >= data.size) return -1
            val hi = u16(if (little) at + 2 else at).toLong()
            val lo = u16(if (little) at else at + 2).toLong()
            return (hi shl 16) or lo
        }
        val ifd = tiff + u32(tiff + 4).toInt()
        val count = u16(ifd)
        if (count <= 0) return 1
        for (i in 0 until count) {
            val entry = ifd + 2 + i * 12
            if (u16(entry) == 0x0112) {
                val value = u16(entry + 8)
                return if (value in 1..8) value else 1
            }
        }
        return 1
    }
}
