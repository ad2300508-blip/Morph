package com.example.desktop.service

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.cos.COSStream
import org.apache.pdfbox.multipdf.PDFMergerUtility
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDDocumentInformation
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.PDResources
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.image.BufferedImage
import java.io.File
import java.util.IdentityHashMap
import javax.imageio.ImageIO

/** How hard images inside a PDF are squeezed: longest side in pixels and JPEG quality. */
enum class PdfPreset(val label: String, val hint: String, val maxSide: Int, val quality: Float) {
    LIGHT("Leggera", "Qualità quasi identica", 2400, 0.85f),
    BALANCED("Bilanciata", "Ideale per email e scuola", 1600, 0.70f),
    STRONG("Forte", "File minimo, testo sempre nitido", 1100, 0.50f)
}

enum class PageSize(val label: String) { A4("A4"), LETTER("Lettera"), FIT("Come l'immagine") }

object PdfService {

    private fun load(file: File): PDDocument = try {
        Loader.loadPDF(file)
    } catch (e: InvalidPasswordException) {
        throw IllegalStateException("${file.name} è protetto da password")
    }

    /**
     * Re-encodes the big raster images of [input] (text and vector graphics are untouched) and
     * writes the result to [output]. Returns false when there was nothing it could improve
     * (encrypted file, no images, every re-encode bigger than the original).
     */
    suspend fun optimize(input: File, preset: PdfPreset, stripMetadata: Boolean, output: File): Boolean {
        load(input).use { doc ->
            if (doc.isEncrypted) return false
            val replaced = IdentityHashMap<COSStream, PDImageXObject?>()
            val visitedForms = IdentityHashMap<COSStream, Boolean>()
            var changed = false
            for (page in doc.pages) {
                currentCoroutineContext().ensureActive()
                val resources = page.resources ?: continue
                if (shrinkImages(doc, resources, preset, replaced, visitedForms)) changed = true
            }
            if (stripMetadata) {
                doc.documentInformation = PDDocumentInformation()
                doc.documentCatalog.metadata = null
                changed = true
            }
            // Even without image changes, saving with PDFBox 3 packs objects into compressed
            // object streams, which often trims scanned or generated PDFs.
            doc.save(output)
            return changed || output.length() < input.length()
        }
    }

    private fun shrinkImages(
        doc: PDDocument,
        resources: PDResources,
        preset: PdfPreset,
        replaced: IdentityHashMap<COSStream, PDImageXObject?>,
        visitedForms: IdentityHashMap<COSStream, Boolean>
    ): Boolean {
        var changed = false
        for (name in resources.xObjectNames.toList()) {
            val xObject = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
            when (xObject) {
                is PDImageXObject -> {
                    val stream = xObject.cosObject
                    val replacement = if (replaced.containsKey(stream)) replaced[stream] else {
                        runCatching { recompress(doc, xObject, preset) }.getOrNull().also { replaced[stream] = it }
                    }
                    if (replacement != null) {
                        resources.put(name, replacement)
                        changed = true
                    }
                }
                is PDFormXObject -> {
                    val stream = xObject.cosObject
                    if (visitedForms.put(stream, true) == null) {
                        val nested = xObject.resources
                        if (nested != null && shrinkImages(doc, nested, preset, replaced, visitedForms)) changed = true
                    }
                }
            }
        }
        return changed
    }

    /** JPEG copy of [image], or null when it should stay as it is. */
    private fun recompress(doc: PDDocument, image: PDImageXObject, preset: PdfPreset): PDImageXObject? {
        val dict = image.cosObject
        // Masks, stencils, decode arrays and 1-bit scans either need the original encoding to
        // look right or are already tiny (CCITT/JBIG2): leave them alone.
        if (image.isStencil || image.bitsPerComponent == 1) return null
        if (dict.containsKey(COSName.SMASK) || dict.containsKey(COSName.MASK) || dict.containsKey(COSName.DECODE)) return null
        val originalLength = dict.length
        if (originalLength < 20 * 1024) return null

        val decoded = image.image
        val scaled = ImageOptimizer.downscale(decoded, preset.maxSide)
        val gray = image.colorSpace?.numberOfComponents == 1
        val prepared = if (gray) toGray(scaled) else ImageOptimizer.toRgb(scaled)
        val jpeg = JPEGFactory.createFromImage(doc, prepared, preset.quality)
        return if (jpeg.cosObject.length < originalLength * 0.95) jpeg else null
    }

    private fun toGray(image: BufferedImage): BufferedImage {
        if (image.type == BufferedImage.TYPE_BYTE_GRAY) return image
        val out = BufferedImage(image.width, image.height, BufferedImage.TYPE_BYTE_GRAY)
        val g = out.createGraphics()
        g.drawImage(ImageOptimizer.toRgb(image), 0, 0, null)
        g.dispose()
        return out
    }

    /** One page per image, in the given order. */
    suspend fun imagesToPdf(
        images: List<File>,
        pageSize: PageSize,
        marginPt: Float,
        quality: Int,
        output: File,
        onProgress: (Int, Int) -> Unit
    ) {
        PDDocument().use { doc ->
            images.forEachIndexed { index, file ->
                currentCoroutineContext().ensureActive()
                onProgress(index + 1, images.size)
                val picture = ImageOptimizer.readOriented(file)
                    ?: throw IllegalArgumentException("Formato immagine non supportato: ${file.name}")
                // Phone photos are huge: 3000 px on the long side is plenty for print at A4.
                val scaled = ImageOptimizer.downscale(picture, 3000)
                val pdImage = if (file.extension.lowercase() == "png" && ImageOptimizer.hasTransparency(scaled)) {
                    LosslessFactory.createFromImage(doc, scaled)
                } else {
                    JPEGFactory.createFromImage(doc, ImageOptimizer.toRgb(scaled), quality / 100f)
                }
                val box = when (pageSize) {
                    PageSize.A4 -> if (scaled.width > scaled.height) PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width) else PDRectangle.A4
                    PageSize.LETTER -> if (scaled.width > scaled.height) PDRectangle(PDRectangle.LETTER.height, PDRectangle.LETTER.width) else PDRectangle.LETTER
                    PageSize.FIT -> PDRectangle(scaled.width * 0.75f + marginPt * 2, scaled.height * 0.75f + marginPt * 2)
                }
                val page = PDPage(box)
                doc.addPage(page)
                val availW = box.width - marginPt * 2
                val availH = box.height - marginPt * 2
                val scale = minOf(availW / scaled.width, availH / scaled.height)
                val w = scaled.width * scale
                val h = scaled.height * scale
                PDPageContentStream(doc, page).use { content ->
                    content.drawImage(pdImage, (box.width - w) / 2, (box.height - h) / 2, w, h)
                }
            }
            doc.save(output)
        }
    }

    suspend fun merge(inputs: List<File>, output: File, onProgress: (Int, Int) -> Unit) {
        val merger = PDFMergerUtility()
        val opened = ArrayList<PDDocument>()
        try {
            PDDocument().use { target ->
                inputs.forEachIndexed { index, file ->
                    currentCoroutineContext().ensureActive()
                    onProgress(index + 1, inputs.size)
                    val source = load(file)
                    opened += source
                    if (source.isEncrypted) source.isAllSecurityToBeRemoved = true
                    merger.appendDocument(target, source)
                }
                target.save(output)
            }
        } finally {
            opened.forEach { runCatching { it.close() } }
        }
    }

    fun pageCount(file: File): Int = load(file).use { it.numberOfPages }

    /** Renders every page to `<name>-01.png` … inside [outputDir]. */
    suspend fun toImages(
        input: File,
        dpi: Int,
        format: ImageFormat,
        quality: Int,
        outputDir: File,
        onProgress: (Int, Int) -> Unit
    ): List<File> {
        val results = ArrayList<File>()
        load(input).use { doc ->
            val renderer = PDFRenderer(doc)
            val total = doc.numberOfPages
            val digits = total.toString().length.coerceAtLeast(2)
            for (index in 0 until total) {
                currentCoroutineContext().ensureActive()
                onProgress(index + 1, total)
                val image = renderer.renderImageWithDPI(index, dpi.toFloat(), ImageType.RGB)
                val name = "${input.nameWithoutExtension}-${(index + 1).toString().padStart(digits, '0')}.${format.extension}"
                val target = Files.uniqueFile(outputDir, name)
                when (format) {
                    ImageFormat.JPG -> target.writeBytes(ImageOptimizer.encodeJpeg(image, quality))
                    else -> ImageIO.write(image, format.extension, target)
                }
                results += target
            }
        }
        return results
    }
}
