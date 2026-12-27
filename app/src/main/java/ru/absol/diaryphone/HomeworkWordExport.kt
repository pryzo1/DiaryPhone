package ru.absol.diaryphone

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Сохраняет все домашние задания по предмету в документ Word (.docx)
 * в общую папку «Загрузки». Документ собирается вручную из OOXML-частей,
 * без сторонних библиотек.
 */
object HomeworkWordExport {
    private const val MIME_DOCX =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    private const val ACCENT_HEX = "4F46E5"
    private const val TEXT_HEX = "1F2937"
    private const val MUTED_HEX = "6B7280"
    private const val DONE_HEX = "128A5A"

    fun saveSubjectDocx(
        context: Context,
        subject: String,
        entries: List<SubjectHomeworkEntry>,
        doneKeys: Set<String>
    ): String {
        val name = fileName(subject)
        val bytes = buildDocx(subject, entries, doneKeys)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveModern(context, bytes, name)
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            File(dir, name).writeBytes(bytes)
        }
        return name
    }

    private fun fileName(subject: String): String {
        val safeSubject = subject
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(60)
            .ifBlank { "Предмет" }
        val stamp = SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date())
        return "Домашние задания — $safeSubject — $stamp.docx"
    }

    private fun buildDocx(
        subject: String,
        entries: List<SubjectHomeworkEntry>,
        doneKeys: Set<String>
    ): ByteArray {
        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(now))
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .format(Date(now))

        val body = buildString {
            append(paragraph("Title", "Домашние задания"))
            append(paragraph("Subtitle", subject))
            append(
                paragraph(
                    "Meta",
                    "Заданий за всё время: ${entries.size} · сформировано $stamp"
                )
            )
            var lastDay: String? = null
            entries.forEach { entry ->
                if (entry.dayKey != lastDay) {
                    lastDay = entry.dayKey
                    append(paragraph("DateHeading", dateTitle(entry.dayKey)))
                }
                val done = homeworkDoneKey(entry.dayKey, entry.item) in doneKeys
                val taskLines = entry.item.task
                    .lines()
                    .map { it.trimEnd() }
                    .dropWhile { it.isBlank() }
                    .dropLastWhile { it.isBlank() }
                    .ifEmpty { listOf("(без текста)") }
                taskLines.forEachIndexed { index, line ->
                    val prefix = if (index == 0 && done) {
                        "<w:r><w:rPr><w:b/><w:color w:val=\"$DONE_HEX\"/></w:rPr>" +
                            "<w:t xml:space=\"preserve\">✓ </w:t></w:r>"
                    } else {
                        ""
                    }
                    val text = if (line.isEmpty()) " " else line
                    append(
                        runParagraph(
                            style = "Task",
                            runs = prefix + textRun(text)
                        )
                    )
                }
                if (entry.item.files.isNotEmpty()) {
                    val names = entry.item.files.joinToString("; ") { it.name }
                    append(
                        runParagraph(
                            style = "Files",
                            runs = textRun("Вложения: $names")
                        )
                    )
                }
            }
            append(
                "<w:sectPr>" +
                    "<w:pgSz w:w=\"11906\" w:h=\"16838\"/>" +
                    "<w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" " +
                    "w:left=\"1134\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/>" +
                    "</w:sectPr>"
            )
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault>
      <w:rPr>
        <w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/>
        <w:sz w:val="22"/><w:szCs w:val="22"/>
        <w:lang w:val="ru-RU" w:eastAsia="ru-RU" w:bidi="ar-SA"/>
      </w:rPr>
    </w:rPrDefault>
    <w:pPrDefault>
      <w:pPr><w:spacing w:after="100" w:line="264" w:lineRule="auto"/></w:pPr>
    </w:pPrDefault>
  </w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/><w:qFormat/>
    <w:pPr><w:spacing w:after="100" w:line="264" w:lineRule="auto"/></w:pPr>
    <w:rPr><w:color w:val="$TEXT_HEX"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Title">
    <w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:next w:val="Subtitle"/><w:qFormat/>
    <w:pPr><w:spacing w:before="0" w:after="40"/></w:pPr>
    <w:rPr><w:b/><w:bCs/><w:color w:val="111827"/><w:sz w:val="52"/><w:szCs w:val="52"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Subtitle">
    <w:name w:val="Subtitle"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/>
    <w:pPr><w:spacing w:before="0" w:after="80"/></w:pPr>
    <w:rPr><w:color w:val="$ACCENT_HEX"/><w:sz w:val="34"/><w:szCs w:val="34"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Meta">
    <w:name w:val="Meta"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/>
    <w:pPr><w:spacing w:before="0" w:after="280"/></w:pPr>
    <w:rPr><w:color w:val="$MUTED_HEX"/><w:sz w:val="19"/><w:szCs w:val="19"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="DateHeading">
    <w:name w:val="DateHeading"/><w:basedOn w:val="Normal"/><w:next w:val="Task"/>
    <w:qFormat/>
    <w:pPr><w:keepNext/><w:spacing w:before="280" w:after="90"/></w:pPr>
    <w:rPr><w:b/><w:bCs/><w:color w:val="$ACCENT_HEX"/><w:sz w:val="26"/><w:szCs w:val="26"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Task">
    <w:name w:val="Task"/><w:basedOn w:val="Normal"/><w:next w:val="Task"/>
    <w:pPr><w:ind w:left="240"/><w:spacing w:before="0" w:after="70"/></w:pPr>
    <w:rPr><w:color w:val="$TEXT_HEX"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Files">
    <w:name w:val="Files"/><w:basedOn w:val="Normal"/><w:next w:val="Task"/>
    <w:pPr><w:ind w:left="240"/><w:spacing w:before="20" w:after="140"/></w:pPr>
    <w:rPr><w:i/><w:iCs/><w:color w:val="$MUTED_HEX"/><w:sz w:val="19"/><w:szCs w:val="19"/></w:rPr>
  </w:style>
</w:styles>"""

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
</Relationships>"""

        val documentRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

        val coreXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <dc:title>${escapeXml("Домашние задания — $subject")}</dc:title>
  <dc:creator>Дневник</dc:creator>
  <dcterms:created xsi:type="dcterms:W3CDTF">$iso</dcterms:created>
  <dcterms:modified xsi:type="dcterms:W3CDTF">$iso</dcterms:modified>
</cp:coreProperties>"""

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put("[Content_Types].xml", contentTypes)
            put("_rels/.rels", rootRels)
            put("docProps/core.xml", coreXml)
            put("word/document.xml", documentXml)
            put("word/styles.xml", stylesXml)
            put("word/_rels/document.xml.rels", documentRels)
        }
        return out.toByteArray()
    }

    private fun paragraph(style: String, text: String): String =
        runParagraph(style, textRun(text))

    private fun runParagraph(style: String, runs: String): String =
        "<w:p><w:pPr><w:pStyle w:val=\"$style\"/></w:pPr>$runs</w:p>"

    private fun textRun(text: String): String =
        "<w:r><w:t xml:space=\"preserve\">${escapeXml(text)}</w:t></w:r>"

    private fun escapeXml(text: String): String = buildString(text.length + 16) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                '\t' -> append(" ")
                else -> if (ch.code >= 32 || ch == '\n' || ch == '\r') append(ch) else append(' ')
            }
        }
    }

    private fun saveModern(context: Context, bytes: ByteArray, name: String) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, MIME_DOCX)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Не удалось создать файл в «Загрузках»")
        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Не удалось записать файл")
            out.use { it.write(bytes) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
