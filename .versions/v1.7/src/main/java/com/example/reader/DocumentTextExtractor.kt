package com.example.reader

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.xml.parsers.SAXParserFactory
import java.nio.charset.Charset
import java.util.zip.Inflater
import java.util.zip.ZipInputStream

sealed interface DocumentExtractionResult {
    data class Success(val title: String, val text: String) : DocumentExtractionResult
    data class Error(val message: String) : DocumentExtractionResult
}

object DocumentTextExtractor {

    fun extractFromUri(context: Context, uri: Uri): DocumentExtractionResult {
        val displayName = queryDisplayName(context, uri) ?: "Documento"
        val mime = context.contentResolver.getType(uri)?.lowercase() ?: ""
        val lowerName = displayName.lowercase()

        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return DocumentExtractionResult.Error(
            "No se pudo abrir el archivo seleccionado.",
        )

        val text = when {
            lowerName.endsWith(".docx") || mime.contains("wordprocessingml") ->
                extractDocxText(ByteArrayInputStream(bytes))
            lowerName.endsWith(".pdf") || mime == "application/pdf" ->
                extractPdfText(bytes)
            lowerName.endsWith(".doc") || mime == "application/msword" ->
                extractLegacyDocText(bytes)
            else ->
                extractPlainText(bytes)
        }

        val normalized = normalizeExtractedText(text)
        if (normalized.isBlank()) {
            return if (lowerName.endsWith(".pdf") || mime == "application/pdf") {
                DocumentExtractionResult.Error(
                    "No se pudo extraer texto de este PDF (puede ser una imagen escaneada o estar protegido). Prueba copiar y pegar el texto.",
                )
            } else {
                DocumentExtractionResult.Error(
                    "El archivo no contiene texto legible.",
                )
            }
        }
        return DocumentExtractionResult.Success(title = displayName, text = normalized)
    }

    fun extractDocxText(inputStream: InputStream): String {
        val sb = StringBuilder()
        runCatching {
            ZipInputStream(inputStream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        val xmlBytes = zis.readBytes()
                        sb.append(parseDocxXml(xmlBytes))
                        break
                    }
                    entry = zis.nextEntry
                }
            }
        }
        return sb.toString()
    }

    private fun parseDocxXml(xmlBytes: ByteArray): String {
        val sb = StringBuilder()
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val parser = factory.newSAXParser()
        val handler = object : DefaultHandler() {
            private var insideTextTag = false

            private fun tagName(localName: String?, qName: String?): String {
                val raw = if (!localName.isNullOrEmpty()) localName else (qName ?: "")
                return raw.substringAfter(':')
            }

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes?,
            ) {
                when (tagName(localName, qName)) {
                    "t" -> insideTextTag = true
                    "tab" -> sb.append(' ')
                    "br", "cr" -> sb.append('\n')
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (insideTextTag) {
                    sb.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (tagName(localName, qName)) {
                    "t" -> insideTextTag = false
                    "p" -> {
                        if (sb.isNotEmpty() && !sb.endsWith("\n")) {
                            sb.append('\n')
                        }
                    }
                }
            }
        }
        parser.parse(ByteArrayInputStream(xmlBytes), handler)
        return sb.toString()
    }

    fun extractPdfText(pdfBytes: ByteArray): String {
        val content = String(pdfBytes, Charsets.ISO_8859_1)
        val streamMatches = PDF_STREAM_REGEX.findAll(content).toList()
        if (streamMatches.isEmpty()) return ""

        val allStreams = mutableListOf<String>()
        val toUnicodeMaps = mutableMapOf<Int, String>()

        for (match in streamMatches) {
            val dict = match.groupValues[1]
            val rawStreamStr = match.groupValues[2]
            val rawBytes = rawStreamStr.toByteArray(Charsets.ISO_8859_1)
            val decodedBytes = if (dict.contains("/FlateDecode", ignoreCase = true)) {
                inflateBytes(rawBytes) ?: continue
            } else {
                rawBytes
            }
            val decoded = String(decodedBytes, Charsets.ISO_8859_1)
            if (decoded.contains("beginbfchar") || decoded.contains("beginbfrange")) {
                parseToUnicodeCMap(decoded, toUnicodeMaps)
            }
            if (decoded.contains("BT") && (decoded.contains("Tj") || decoded.contains("TJ"))) {
                allStreams.add(decoded)
            }
        }

        val out = StringBuilder()
        for (stream in allStreams) {
            extractTextOperators(stream, toUnicodeMaps, out)
            if (out.isNotEmpty() && !out.endsWith("\n")) {
                out.append('\n')
            }
        }
        return out.toString()
    }

    private fun inflateBytes(compressed: ByteArray): ByteArray? {
        return runCatching {
            val inflater = Inflater()
            inflater.setInput(compressed)
            val buffer = ByteArray(4096)
            val output = ByteArrayOutputStream()
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    output.write(buffer, 0, count)
                }
            }
            inflater.end()
            output.toByteArray()
        }.getOrNull()
    }

    private fun parseToUnicodeCMap(cmap: String, map: MutableMap<Int, String>) {
        BFCHAR_REGEX.findAll(cmap).forEach { m ->
            val src = m.groupValues[1].toIntOrNull(16) ?: return@forEach
            val dst = decodeHexUtf16(m.groupValues[2])
            if (dst.isNotEmpty()) map[src] = dst
        }
        BFRANGE_REGEX.findAll(cmap).forEach { m ->
            val start = m.groupValues[1].toIntOrNull(16) ?: return@forEach
            val end = m.groupValues[2].toIntOrNull(16) ?: return@forEach
            val dstStart = m.groupValues[3].toIntOrNull(16) ?: return@forEach
            if (end - start in 0..512) {
                for (offset in 0..(end - start)) {
                    map[start + offset] = (dstStart + offset).toChar().toString()
                }
            }
        }
    }

    private fun extractTextOperators(
        stream: String,
        toUnicode: Map<Int, String>,
        out: StringBuilder,
    ) {
        BT_ET_REGEX.findAll(stream).forEach { blockMatch ->
            val block = blockMatch.groupValues[1]
            var i = 0
            while (i < block.length) {
                when (block[i]) {
                    '(' -> {
                        val (literal, nextIdx) = readPdfLiteral(block, i)
                        i = nextIdx
                        val after = block.substring(i).trimStart()
                        if (after.startsWith("Tj") || after.startsWith("'") || after.startsWith("\"")) {
                            out.append(decodePdfString(literal, isHex = false, toUnicode))
                        }
                    }
                    '<' -> {
                        if (i + 1 < block.length && block[i + 1] != '<') {
                            val endHex = block.indexOf('>', i + 1)
                            if (endHex > i) {
                                val hex = block.substring(i + 1, endHex)
                                i = endHex + 1
                                val after = block.substring(i).trimStart()
                                if (after.startsWith("Tj") || after.startsWith("'")) {
                                    out.append(decodePdfString(hex, isHex = true, toUnicode))
                                }
                            } else {
                                i++
                            }
                        } else {
                            i += 2
                        }
                    }
                    '[' -> {
                        val endBracket = findClosingBracket(block, i)
                        if (endBracket > i) {
                            val arrayBody = block.substring(i + 1, endBracket)
                            val after = block.substring(endBracket + 1).trimStart()
                            if (after.startsWith("TJ")) {
                                parseTjArray(arrayBody, toUnicode, out)
                            }
                            i = endBracket + 1
                        } else {
                            i++
                        }
                    }
                    'T' -> {
                        if (i + 1 < block.length && (block[i + 1] == 'd' || block[i + 1] == 'D' || block[i + 1] == '*')) {
                            if (out.isNotEmpty() && !out.endsWith("\n") && !out.endsWith(" ")) {
                                out.append(' ')
                            }
                            i += 2
                        } else {
                            i++
                        }
                    }
                    else -> i++
                }
            }
            if (out.isNotEmpty() && !out.endsWith("\n")) {
                out.append('\n')
            }
        }
    }

    private fun parseTjArray(
        arrayBody: String,
        toUnicode: Map<Int, String>,
        out: StringBuilder,
    ) {
        var i = 0
        while (i < arrayBody.length) {
            when (arrayBody[i]) {
                '(' -> {
                    val (lit, nextIdx) = readPdfLiteral(arrayBody, i)
                    out.append(decodePdfString(lit, isHex = false, toUnicode))
                    i = nextIdx
                }
                '<' -> {
                    val end = arrayBody.indexOf('>', i + 1)
                    if (end > i) {
                        out.append(decodePdfString(arrayBody.substring(i + 1, end), isHex = true, toUnicode))
                        i = end + 1
                    } else {
                        i++
                    }
                }
                '-' -> {
                    val numMatch = NUMBER_REGEX.find(arrayBody, i)
                    if (numMatch != null && numMatch.range.first == i) {
                        val value = numMatch.value.toFloatOrNull() ?: 0f
                        if (value <= -140f && out.isNotEmpty() && !out.endsWith(" ")) {
                            out.append(' ')
                        }
                        i = numMatch.range.last + 1
                    } else {
                        i++
                    }
                }
                else -> i++
            }
        }
    }

    private fun readPdfLiteral(src: String, startIndex: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = startIndex + 1
        var depth = 1
        while (i < src.length && depth > 0) {
            val c = src[i]
            if (c == '\\' && i + 1 < src.length) {
                val next = src[i + 1]
                when (next) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    '(', ')', '\\' -> { sb.append(next); i += 2 }
                    in '0'..'7' -> {
                        var oct = ""
                        var j = i + 1
                        while (j < src.length && j < i + 4 && src[j] in '0'..'7') {
                            oct += src[j]
                            j++
                        }
                        sb.append(oct.toInt(8).toChar())
                        i = j
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else if (c == '(') {
                depth++
                sb.append(c)
                i++
            } else if (c == ')') {
                depth--
                if (depth > 0) sb.append(c)
                i++
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString() to i
    }

    private fun findClosingBracket(src: String, start: Int): Int {
        var i = start + 1
        var inLiteral = false
        while (i < src.length) {
            val c = src[i]
            if (c == '\\' && inLiteral) {
                i += 2
                continue
            }
            if (c == '(') inLiteral = true
            else if (c == ')') inLiteral = false
            else if (c == ']' && !inLiteral) return i
            i++
        }
        return -1
    }

    private fun decodePdfString(
        raw: String,
        isHex: Boolean,
        toUnicode: Map<Int, String>,
    ): String {
        if (isHex) {
            val cleanHex = raw.replace(Regex("""\s+"""), "")
            if (cleanHex.startsWith("FEFF", ignoreCase = true) && cleanHex.length >= 8) {
                return decodeHexUtf16(cleanHex.substring(4))
            }
            if (toUnicode.isNotEmpty() && cleanHex.length >= 4 && cleanHex.length % 4 == 0) {
                val sb = StringBuilder()
                for (idx in cleanHex.indices step 4) {
                    val code = cleanHex.substring(idx, idx + 4).toIntOrNull(16) ?: continue
                    sb.append(toUnicode[code] ?: code.toChar().toString())
                }
                return sb.toString()
            }
            val sb = StringBuilder()
            val padded = if (cleanHex.length % 2 == 1) "${cleanHex}0" else cleanHex
            for (idx in padded.indices step 2) {
                val b = padded.substring(idx, idx + 2).toIntOrNull(16) ?: continue
                sb.append(toUnicode[b] ?: b.toChar().toString())
            }
            return sb.toString()
        }

        if (raw.startsWith("\u00FE\u00FF")) {
            val bytes = raw.substring(2).toByteArray(Charsets.ISO_8859_1)
            return String(bytes, Charsets.UTF_16BE)
        }
        if (toUnicode.isNotEmpty()) {
            val mapped = StringBuilder()
            raw.forEach { ch ->
                mapped.append(toUnicode[ch.code] ?: ch.toString())
            }
            return mapped.toString()
        }
        return raw
    }

    private fun decodeHexUtf16(hex: String): String {
        val clean = hex.replace(Regex("""\s+"""), "")
        val sb = StringBuilder()
        for (i in 0 until clean.length - 3 step 4) {
            val cp = clean.substring(i, i + 4).toIntOrNull(16) ?: continue
            sb.append(cp.toChar())
        }
        return sb.toString()
    }

    private fun extractLegacyDocText(bytes: ByteArray): String {
        val utf16 = String(bytes, Charset.forName("UTF-16LE"))
        val cleanRuns = Regex("""[\p{L}\p{N}\p{P}\p{Zs}]{12,}""")
            .findAll(utf16)
            .map { it.value.trim() }
            .filter { run ->
                val letters = run.count { it.isLetter() || it.isWhitespace() }
                letters > run.length * 0.7
            }
            .toList()
        if (cleanRuns.isNotEmpty()) {
            return cleanRuns.joinToString("\n")
        }
        val ascii = String(bytes, Charsets.ISO_8859_1)
        return Regex("""[A-Za-z0-9áéíóúÁÉÍÓÚñÑ.,;:!?()\s]{20,}""")
            .findAll(ascii)
            .map { it.value.trim() }
            .joinToString("\n")
    }

    private fun extractPlainText(bytes: ByteArray): String {
        return String(bytes, Charsets.UTF_8)
    }

    fun normalizeExtractedText(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    fun splitIntoReadableChunks(text: String, maxChunkChars: Int = 260): List<String> {
        val normalized = normalizeExtractedText(text)
        if (normalized.isBlank()) return emptyList()

        val paragraphs = normalized.split(Regex("""\n+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<String>()
        for (para in paragraphs) {
            if (para.length <= maxChunkChars) {
                chunks.add(para)
                continue
            }
            val sentences = para.split(Regex("""(?<=[.!?])\s+"""))
            val buffer = StringBuilder()
            for (sentence in sentences) {
                if (sentence.length > maxChunkChars) {
                    if (buffer.isNotEmpty()) {
                        chunks.add(buffer.toString().trim())
                        buffer.clear()
                    }
                    sentence.chunked(maxChunkChars).forEach { chunks.add(it.trim()) }
                } else if (buffer.length + sentence.length + 1 > maxChunkChars) {
                    if (buffer.isNotEmpty()) {
                        chunks.add(buffer.toString().trim())
                        buffer.clear()
                    }
                    buffer.append(sentence)
                } else {
                    if (buffer.isNotEmpty()) buffer.append(' ')
                    buffer.append(sentence)
                }
            }
            if (buffer.isNotEmpty()) {
                chunks.add(buffer.toString().trim())
            }
        }
        return chunks
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
            }
        }.getOrNull()
    }

    private val PDF_STREAM_REGEX = Regex("""<<(.*?)>>\s*stream\r?\n(.*?)\r?\nendstream""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val BT_ET_REGEX = Regex("""BT\b(.*?)ET\b""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val BFCHAR_REGEX = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""")
    private val BFRANGE_REGEX = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""")
    private val NUMBER_REGEX = Regex("""-?\d+(?:\.\d+)?""")
}
