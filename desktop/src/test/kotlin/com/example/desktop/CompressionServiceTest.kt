package com.example.desktop

import com.example.desktop.data.History
import com.example.desktop.service.CompressMode
import com.example.desktop.service.CompressOptions
import com.example.desktop.service.CompressionService
import com.example.desktop.service.Files
import com.example.desktop.service.ImageOptimizer
import com.example.desktop.service.Method
import com.example.desktop.service.PdfPreset
import com.example.desktop.service.PdfService
import com.example.desktop.service.ZipLevel
import com.example.desktop.service.ZipService
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import java.util.Random
import java.util.zip.ZipFile
import javax.imageio.ImageIO

class CompressionServiceTest {

    private lateinit var root: File
    private lateinit var out: File

    @Before
    fun setUp() {
        root = kotlin.io.path.createTempDirectory("morph-test").toFile()
        out = File(root, "out").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun textFile(name: String, lines: Int = 2000): File =
        File(root, name).apply {
            parentFile.mkdirs()
            writeText((1..lines).joinToString("\n") { "Riga $it: Morph comprime qualsiasi file" })
        }

    /** Noisy gradient: realistic for a photo, big as PNG/BMP and very compressible as JPEG. */
    private fun photo(width: Int = 900, height: Int = 600): BufferedImage {
        val random = Random(42)
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) for (x in 0 until width) {
            val n = random.nextInt(24)
            image.setRGB(x, y, ((x * 255 / width + n).coerceIn(0, 255) shl 16) or ((y * 255 / height + n).coerceIn(0, 255) shl 8) or 120)
        }
        return image
    }

    @Test
    fun archiveKeepsFolderStructureAndShrinksText() = runBlocking {
        val folder = File(root, "Appunti").apply { mkdirs() }
        File(folder, "fisica.txt").writeText("F = m·a\n".repeat(3000))
        File(folder, "sub").mkdirs()
        File(folder, "sub/storia.txt").writeText("1861 Unità d'Italia\n".repeat(3000))
        val single = textFile("lettera.txt")

        val sources = Files.collect(listOf(folder, single))
        val report = CompressionService(File(root, "tmp")).compress(sources, CompressOptions(outputName = "prova"), out) {}

        assertEquals("prova.zip", report.output.name)
        ZipFile(report.output).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toSet()
            assertEquals(setOf("Appunti/fisica.txt", "Appunti/sub/storia.txt", "lettera.txt"), names)
        }
        assertTrue(report.finalTotal < report.originalTotal / 5)
        assertTrue(report.items.all { it.method == Method.DEFLATE })
    }

    @Test
    fun alreadyCompressedFormatsAreStored() = runBlocking {
        val fake = File(root, "video.mp4").apply { writeBytes(ByteArray(50_000) { (it % 7).toByte() }) }
        val report = CompressionService(File(root, "tmp")).compress(
            Files.collect(listOf(fake)), CompressOptions(zipLevel = ZipLevel.MAX, storeCompressed = true), out
        ) {}
        assertEquals(Method.STORED, report.items.single().method)
    }

    @Test
    fun bmpBecomesSmallerJpegAndNamesStayUnique() = runBlocking {
        val bmp = File(root, "foto.bmp").apply { ImageIO.write(photo(), "bmp", this) }
        val jpg = File(root, "foto.jpg").apply { ImageIO.write(photo(400, 300), "jpg", this) }
        val report = CompressionService(File(root, "tmp")).compress(
            Files.collect(listOf(bmp, jpg)), CompressOptions(imageQuality = 70), out
        ) {}
        val bmpOutcome = report.items.first()
        assertEquals(Method.IMAGE, bmpOutcome.method)
        assertTrue(bmpOutcome.path.endsWith(".jpg"))
        ZipFile(report.output).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            assertEquals(names.size, names.toSet().size)
            assertEquals(2, names.size)
        }
    }

    @Test
    fun separateModeWritesOptimisedFilesIntoAFolder() = runBlocking {
        val png = File(root, "schermata.png").apply { ImageIO.write(photo(), "png", this) }
        val doc = textFile("note.txt", 50)
        val report = CompressionService(File(root, "tmp")).compress(
            Files.collect(listOf(png, doc)),
            CompressOptions(mode = CompressMode.SEPARATE, pngToJpg = true, imageMaxSide = 600, outputName = "lotto"),
            out
        ) {}
        assertTrue(report.output.isDirectory)
        assertTrue(File(report.output, "schermata.jpg").isFile)
        assertTrue(File(report.output, "note.txt").isFile)
        val resized = ImageIO.read(File(report.output, "schermata.jpg"))
        assertEquals(600, maxOf(resized.width, resized.height))
    }

    @Test
    fun zipEachModeMakesOneArchivePerFile() = runBlocking {
        val a = textFile("a.txt")
        val b = textFile("b.txt")
        val report = CompressionService(File(root, "tmp")).compress(
            Files.collect(listOf(a, b)), CompressOptions(mode = CompressMode.ZIP_EACH, outputName = "singoli"), out
        ) {}
        assertTrue(File(report.output, "a.txt.zip").isFile)
        assertTrue(File(report.output, "b.txt.zip").isFile)
        assertEquals(listOf("b.txt"), ZipService.list(File(report.output, "b.txt.zip")).map { it.path })
    }

    @Test
    fun pdfImagesAreRecompressed() = runBlocking {
        val pdf = File(root, "scansione.pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val image = LosslessFactory.createFromImage(doc, photo(1800, 1200))
            PDPageContentStream(doc, page).use { it.drawImage(image, 20f, 20f, 560f, 373f) }
            doc.save(pdf)
        }
        val optimised = File(root, "ottimizzato.pdf")
        assertTrue(PdfService.optimize(pdf, PdfPreset.BALANCED, stripMetadata = true, output = optimised))
        assertTrue(optimised.length() < pdf.length() / 2)
        Loader.loadPDF(optimised).use { assertEquals(1, it.numberOfPages) }
    }

    @Test
    fun extractRefusesPathsOutsideTheTarget() = runBlocking {
        val zipFile = File(root, "evil.zip")
        java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("../../fuori.txt"))
            zip.write("x".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(java.util.zip.ZipEntry("dentro/ok.txt"))
            zip.write("ok".toByteArray())
            zip.closeEntry()
        }
        val target = File(root, "estratti")
        ZipService.extract(zipFile, target) { _, _ -> }
        assertTrue(File(target, "dentro/ok.txt").isFile)
        assertTrue(File(target, "fuori.txt").isFile)
        assertTrue(!File(root, "fuori.txt").exists())
    }

    @Test
    fun dedupeIgnoresCase() {
        assertEquals(listOf("a.txt", "A (2).txt", "dir/b", "dir/b (2)"), Files.dedupe(listOf("a.txt", "A.txt", "dir/b", "dir/b")))
    }

    @Test
    fun sizesAndPercentages() {
        assertEquals("512 B", Files.formatSize(512))
        assertEquals(50, Files.savedPercent(200, 100))
        assertEquals(0, Files.savedPercent(0, 10))
        assertEquals("cartella_nome", Files.sanitize("cartella:nome. ", "x"))
    }

    @Test
    fun exifOrientationIsRead() {
        // "Exif\0\0" + big-endian TIFF header + IFD0 with one entry: Orientation (0x0112) = 6.
        val app1 = byteArrayOf(
            'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
            'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8,
            0, 1,
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0,
            0, 0, 0, 0
        )
        assertEquals(6, ImageOptimizer.orientationFromApp1(app1))
        val rotated = ImageOptimizer.applyOrientation(BufferedImage(40, 10, BufferedImage.TYPE_INT_RGB), 6)
        assertEquals(10, rotated.width)
        assertEquals(40, rotated.height)
    }

    @Test
    fun historyLinesRoundTrip() {
        val entry = History.parse("1700000000000\tComprimi file\tprova.zip\t3 file\tC:\\Morph\\prova.zip")
        assertNotNull(entry)
        assertEquals("prova.zip", entry!!.title)
        assertNull(History.parse("rotto"))
    }
}
