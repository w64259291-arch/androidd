package com.example.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentTextExtractorTest {

    @Test
    fun extractDocxText_readsParagraphsAndLineBreaks() {
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:r><w:t>Tema 1: Anatomia</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:t>El corazon bombea sangre</w:t></w:r>
                  <w:r><w:br/><w:t>a todo el cuerpo.</w:t></w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("word/document.xml"))
                zos.write(documentXml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()

        val extracted = DocumentTextExtractor.extractDocxText(ByteArrayInputStream(zipBytes))
        val normalized = DocumentTextExtractor.normalizeExtractedText(extracted)

        assertTrue(normalized.contains("Tema 1: Anatomia"))
        assertTrue(normalized.contains("El corazon bombea sangre\na todo el cuerpo."))
    }

    @Test
    fun extractPdfText_readsUncompressedAndFlateStreams() {
        val plainStream = "BT /F1 12 Tf 72 720 Td (Resumen de historia) Tj ET"
        val compressedBody = compressZlib("BT /F1 12 Tf [(Segunda ) -160 (linea)] TJ ET".toByteArray(Charsets.ISO_8859_1))

        val out = ByteArrayOutputStream()
        out.write("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))
        out.write("1 0 obj << /Length ${plainStream.length} >>\nstream\n$plainStream\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        out.write("2 0 obj << /Filter /FlateDecode /Length ${compressedBody.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
        out.write(compressedBody)
        out.write("\nendstream\nendobj\n%%EOF".toByteArray(Charsets.ISO_8859_1))

        val extracted = DocumentTextExtractor.extractPdfText(out.toByteArray())
        val normalized = DocumentTextExtractor.normalizeExtractedText(extracted)

        assertTrue(normalized.contains("Resumen de historia"))
        assertTrue(normalized.contains("Segunda linea"))
    }

    @Test
    fun splitIntoReadableChunks_respectsMaxChunkSizeAndParagraphs() {
        val text = "Primer parrafo corto.\n\nSegundo parrafo mucho mas largo con varias oraciones. " +
            "Esta es la segunda oracion del estudio para el bus. " +
            "Y esta es la tercera oracion que debe quedar dividida limpiamente sin cortar palabras innecesariamente."

        val chunks = DocumentTextExtractor.splitIntoReadableChunks(text, maxChunkChars = 90)

        assertEquals("Primer parrafo corto.", chunks.first())
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 90 })
    }

    private fun compressZlib(input: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(input)
        deflater.finish()
        val buffer = ByteArray(1024)
        val out = ByteArrayOutputStream()
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            out.write(buffer, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }
}
