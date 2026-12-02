package com.example.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

sealed interface ExtractedResumeInput {
    val fileName: String

    data class Pdf(
        val bytes: ByteArray,
        override val fileName: String
    ) : ExtractedResumeInput

    data class Text(
        val text: String,
        override val fileName: String
    ) : ExtractedResumeInput
}

object ResumeFileExtractor {

    private const val MAX_FILE_BYTES = 15 * 1024 * 1024 // 15 MB (under Gemini 20 MB inline limit)

    val SUPPORTED_MIME_TYPES = arrayOf(
        "application/pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/msword",
        "application/vnd.oasis.opendocument.text",
        "application/rtf",
        "text/rtf",
        "text/plain",
        "text/markdown",
        "application/vnd.google-apps.document"
    )

    suspend fun extract(context: Context, uri: Uri): Result<ExtractedResumeInput> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val fileName = queryDisplayName(resolver, uri) ?: "resume"
                val mimeType = resolver.getType(uri).orEmpty().lowercase()
                val ext = fileName.substringAfterLast('.', "").lowercase()

                val (bytes, effectiveMime) = readDocumentBytes(resolver, uri, mimeType)
                if (bytes.isEmpty()) {
                    throw IllegalArgumentException("The selected file appears to be empty.")
                }

                when {
                    isPdf(bytes, effectiveMime, ext) -> {
                        ExtractedResumeInput.Pdf(bytes = bytes, fileName = fileName)
                    }
                    isZipArchive(bytes) -> {
                        val extracted = extractTextFromZipDocument(bytes, fileName, effectiveMime, ext)
                        if (extracted.trim().length < 30) {
                            throw IllegalArgumentException("Could not find readable resume text inside $fileName.")
                        }
                        ExtractedResumeInput.Text(text = extracted, fileName = fileName)
                    }
                    isRtf(bytes, effectiveMime, ext) -> {
                        val plain = stripRtf(String(bytes, StandardCharsets.ISO_8859_1))
                        if (plain.trim().length < 30) {
                            throw IllegalArgumentException("Could not extract readable text from RTF file.")
                        }
                        ExtractedResumeInput.Text(text = plain, fileName = fileName)
                    }
                    isLegacyBinaryDoc(bytes, effectiveMime, ext) -> {
                        val recovered = extractStringsFromLegacyDoc(bytes)
                        if (recovered.trim().length < 40) {
                            throw IllegalArgumentException(
                                "This legacy .doc file could not be decoded. Please save or export it as .pdf or .docx and try again."
                            )
                        }
                        ExtractedResumeInput.Text(text = recovered, fileName = fileName)
                    }
                    else -> {
                        val raw = String(bytes, StandardCharsets.UTF_8)
                        val text = if (raw.contains("<html", ignoreCase = true) || raw.contains("<body", ignoreCase = true)) {
                            stripHtmlTags(raw)
                        } else {
                            raw
                        }
                        if (text.trim().length < 30) {
                            throw IllegalArgumentException("Not enough readable text found in $fileName.")
                        }
                        ExtractedResumeInput.Text(text = text, fileName = fileName)
                    }
                }
            }
        }

    private fun readDocumentBytes(
        resolver: ContentResolver,
        uri: Uri,
        mimeType: String
    ): Pair<ByteArray, String> {
        // Virtual Google Docs / Drive files may require openTypedAssetFileDescriptor
        if (mimeType == "application/vnd.google-apps.document") {
            val preferredExports = listOf(
                "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "text/plain"
            )
            for (exportMime in preferredExports) {
                try {
                    resolver.openTypedAssetFileDescriptor(uri, exportMime, null)?.use { afd ->
                        afd.createInputStream().use { stream ->
                            return readLimitedBytes(stream) to exportMime
                        }
                    }
                } catch (_: Exception) {
                    // Try next export type
                }
            }
        }

        resolver.openInputStream(uri)?.use { stream ->
            return readLimitedBytes(stream) to mimeType
        }

        val streamTypes = resolver.getStreamTypes(uri, "*/*").orEmpty()
        for (candidate in streamTypes) {
            try {
                resolver.openTypedAssetFileDescriptor(uri, candidate, null)?.use { afd ->
                    afd.createInputStream().use { stream ->
                        return readLimitedBytes(stream) to candidate.lowercase()
                    }
                }
            } catch (_: Exception) {
                // Continue trying available stream types
            }
        }

        throw IllegalStateException("Unable to open the selected file.")
    }

    private fun readLimitedBytes(stream: InputStream): ByteArray {
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_FILE_BYTES) {
                throw IllegalArgumentException("File exceeds the 15 MB limit. Please select a smaller resume file.")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isPdf(bytes: ByteArray, mime: String, ext: String): Boolean {
        val hasMagic = bytes.size >= 4 &&
            bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        return hasMagic || mime == "application/pdf" || ext == "pdf"
    }

    private fun isZipArchive(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte())
    }

    private fun isRtf(bytes: ByteArray, mime: String, ext: String): Boolean {
        val prefix = String(bytes, 0, minOf(bytes.size, 8), StandardCharsets.ISO_8859_1)
        return prefix.startsWith("{\\rtf") || mime == "application/rtf" || mime == "text/rtf" || ext == "rtf"
    }

    private fun isLegacyBinaryDoc(bytes: ByteArray, mime: String, ext: String): Boolean {
        val hasOleMagic = bytes.size >= 4 &&
            bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte()
        return hasOleMagic || mime == "application/msword" || ext == "doc"
    }

    private fun extractTextFromZipDocument(
        bytes: ByteArray,
        fileName: String,
        mime: String,
        ext: String
    ): String {
        val xmlEntries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val entryName = entry.name
                val isDocxPart = entryName == "word/document.xml" ||
                    entryName.startsWith("word/header") && entryName.endsWith(".xml") ||
                    entryName.startsWith("word/footer") && entryName.endsWith(".xml") ||
                    entryName == "word/footnotes.xml"
                val isOdtPart = entryName == "content.xml" || entryName == "styles.xml"
                if (!entry.isDirectory && (isDocxPart || isOdtPart)) {
                    xmlEntries[entryName] = zis.readBytes()
                }
                zis.closeEntry()
            }
        }

        if (xmlEntries.isEmpty()) {
            throw IllegalArgumentException(
                "Unsupported archive format for $fileName ($mime / .$ext). Please use PDF, DOCX, ODT, RTF, or TXT."
            )
        }

        val orderedParts = buildList {
            xmlEntries.keys.filter { it.startsWith("word/header") }.sorted().forEach { add(it) }
            if (xmlEntries.containsKey("word/document.xml")) add("word/document.xml")
            xmlEntries.keys.filter { it.startsWith("word/footer") }.sorted().forEach { add(it) }
            if (xmlEntries.containsKey("word/footnotes.xml")) add("word/footnotes.xml")
            if (xmlEntries.containsKey("content.xml")) add("content.xml")
            if (xmlEntries.containsKey("styles.xml")) add("styles.xml")
        }

        val sb = StringBuilder()
        for (partName in orderedParts) {
            val partBytes = xmlEntries[partName] ?: continue
            val text = extractXmlText(partBytes)
            if (text.isNotBlank()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(text)
            }
        }
        return sb.toString()
    }

    private fun extractXmlText(xmlBytes: ByteArray): String {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        val out = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "w:br", "w:cr", "text:line-break" -> out.append('\n')
                        "w:tab", "text:tab" -> out.append('\t')
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text
                    if (!txt.isNullOrEmpty()) out.append(txt)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "w:p", "w:tr", "text:p", "text:h" -> {
                            if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
                        }
                        "w:tc", "table:table-cell" -> {
                            if (out.isNotEmpty() && out.last() != ' ' && out.last() != '\n') out.append("  ")
                        }
                    }
                }
            }
            event = parser.next()
        }
        return out.toString()
    }

    private fun stripRtf(rtf: String): String {
        val out = StringBuilder()
        val skipDestinations = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
            "fldinst", "header", "footer", "listtable", "listoverridetable", "revtbl"
        )
        var groupDepth = 0
        var skipDepth: Int? = null
        var i = 0
        val len = rtf.length
        while (i < len) {
            val ch = rtf[i]
            when (ch) {
                '{' -> {
                    groupDepth++
                    i++
                }
                '}' -> {
                    if (skipDepth == groupDepth) {
                        skipDepth = null
                    }
                    groupDepth = maxOf(0, groupDepth - 1)
                    i++
                }
                '\\' -> {
                    if (i + 1 >= len) break
                    val next = rtf[i + 1]
                    when (next) {
                        '\\', '{', '}' -> {
                            if (skipDepth == null) out.append(next)
                            i += 2
                        }
                        '*' -> {
                            if (skipDepth == null) skipDepth = groupDepth
                            i += 2
                        }
                        '\'' -> {
                            if (i + 3 < len && skipDepth == null) {
                                val hex = rtf.substring(i + 2, i + 4).toIntOrNull(16)
                                if (hex != null) out.append(hex.toChar())
                            }
                            i += 4
                        }
                        '\n', '\r' -> {
                            if (skipDepth == null) out.append('\n')
                            i += 2
                        }
                        else -> {
                            var j = i + 1
                            while (j < len && rtf[j].isLetter()) j++
                            val word = rtf.substring(i + 1, j)
                            var k = j
                            if (k < len && (rtf[k] == '-' || rtf[k].isDigit())) {
                                if (rtf[k] == '-') k++
                                while (k < len && rtf[k].isDigit()) k++
                            }
                            val param = if (k > j) rtf.substring(j, k).toIntOrNull() else null
                            if (k < len && rtf[k] == ' ') k++

                            if (word in skipDestinations && skipDepth == null) {
                                skipDepth = groupDepth
                            } else if (skipDepth == null) {
                                when (word) {
                                    "par", "line" -> out.append('\n')
                                    "tab" -> out.append('\t')
                                    "emdash" -> out.append('—')
                                    "endash" -> out.append('–')
                                    "bullet" -> out.append("• ")
                                    "u" -> {
                                        if (param != null) {
                                            val code = if (param < 0) param + 65536 else param
                                            out.append(code.toChar())
                                            // Skip fallback character if present
                                            if (k < len && rtf[k] != '\\' && rtf[k] != '{' && rtf[k] != '}') {
                                                k++
                                            }
                                        }
                                    }
                                }
                            }
                            i = k
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (skipDepth == null) out.append(ch)
                    i++
                }
            }
        }
        return out.toString().trim()
    }

    private fun extractStringsFromLegacyDoc(bytes: ByteArray): String {
        val segments = mutableListOf<String>()
        val current = StringBuilder()

        fun flush() {
            val s = current.toString().trim()
            if (s.length >= 4 && s.any { it.isLetterOrDigit() }) {
                segments.add(s)
            }
            current.setLength(0)
        }

        // Scan UTF-16LE runs (standard Word Unicode text storage)
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            val ch = ((hi shl 8) or lo).toChar()
            if (ch == '\r' || ch == '\n') {
                if (current.isNotEmpty() && current.last() != '\n') current.append('\n')
            } else if (ch == '\t') {
                current.append(' ')
            } else if (ch.code in 0x20..0x7E || ch == '•' || ch == '–' || ch == '—') {
                current.append(ch)
            } else {
                flush()
            }
            i += 2
        }
        flush()

        // Also scan 8-bit ASCII runs if UTF-16LE yielded very little
        if (segments.sumOf { it.length } < 120) {
            val asciiSegments = mutableListOf<String>()
            val ascii = StringBuilder()
            for (b in bytes) {
                val c = (b.toInt() and 0xFF).toChar()
                if (c == '\r' || c == '\n') {
                    if (ascii.isNotEmpty() && ascii.last() != '\n') ascii.append('\n')
                } else if (c.code in 0x20..0x7E) {
                    ascii.append(c)
                } else {
                    val s = ascii.toString().trim()
                    if (s.length >= 6 && s.count { it.isLetter() } >= 4) asciiSegments.add(s)
                    ascii.setLength(0)
                }
            }
            val joinedAscii = asciiSegments.joinToString("\n")
            val joinedUtf16 = segments.joinToString("\n")
            return if (joinedAscii.length > joinedUtf16.length) joinedAscii else joinedUtf16
        }

        return segments.joinToString("\n")
    }

    private fun stripHtmlTags(html: String): String {
        return html
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<(br|p|div|li|tr|h[1-6])[^>]*>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
