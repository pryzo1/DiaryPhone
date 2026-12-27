package ru.absol.diaryphone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.util.Xml
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.zip.ZipFile

// ==== Форматы офисных файлов ====

/** Поддерживаемые для встроенного просмотра форматы документов. */
enum class OfficeFormat(val badge: String, val hint: String, val cacheExt: String) {
    DOCX("DOC", "Документ Word · открыть в приложении", "docx"),
    PPTX("PPT", "Презентация · открыть в приложении", "pptx"),
    XLSX("XLS", "Таблица · открыть в приложении", "xlsx"),
    ODT("ODT", "Документ · открыть в приложении", "odt"),
    ODP("ODP", "Презентация · открыть в приложении", "odp"),
    ODS("ODS", "Таблица · открыть в приложении", "ods"),
    RTF("RTF", "Документ · открыть в приложении", "rtf"),
    TEXT("TXT", "Текст · открыть в приложении", "txt")
}

private val OFFICE_EXTENSIONS: Map<OfficeFormat, List<String>> = mapOf(
    OfficeFormat.DOCX to listOf("docx", "docm", "dotx", "dotm"),
    OfficeFormat.PPTX to listOf("pptx", "pptm", "ppsx", "ppsm", "potx", "potm"),
    OfficeFormat.XLSX to listOf("xlsx", "xlsm", "xltx", "xltm"),
    OfficeFormat.ODT to listOf("odt", "ott"),
    OfficeFormat.ODP to listOf("odp", "otp"),
    OfficeFormat.ODS to listOf("ods", "ots"),
    OfficeFormat.RTF to listOf("rtf"),
    OfficeFormat.TEXT to listOf("txt", "csv", "tsv", "md", "markdown", "log", "json", "xml", "ini", "cfg", "yaml", "yml")
)

fun officeFormatFor(file: HwFile): OfficeFormat? {
    val candidates = attachmentNameCandidates(file)
    for ((format, exts) in OFFICE_EXTENSIONS) {
        for (ext in exts) {
            if (candidates.any { it.endsWith(".$ext") }) return format
        }
    }
    return null
}

// ==== Модель содержимого ====

data class DocRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false
)

enum class DocAlign { START, CENTER, END, JUSTIFY }

sealed interface DocBlock {
    data class Paragraph(
        val runs: List<DocRun>,
        val heading: Int = 0,
        val align: DocAlign = DocAlign.START,
        val listLevel: Int = -1,
        val marker: String = ""
    ) : DocBlock

    data class Table(val rows: List<List<String>>) : DocBlock

    data class Image(val file: File) : DocBlock
}

data class OfficeSlide(val blocks: List<DocBlock>)

data class OfficeSheet(
    val name: String,
    val rows: List<List<String>>,
    val truncated: Boolean = false
)

sealed interface OfficeContent {
    data class Document(val blocks: List<DocBlock>) : OfficeContent
    data class Presentation(val slides: List<OfficeSlide>, val totalSlides: Int) : OfficeContent
    data class Spreadsheet(val sheets: List<OfficeSheet>) : OfficeContent
    data class PlainText(val text: String) : OfficeContent
}

private class OfficeParseException(message: String) : Exception(message)

private const val MAX_SLIDES = 150
private const val MAX_SHEET_ROWS = 400
private const val MAX_SHEET_COLS = 40
private const val MAX_TEXT_CHARS = 400_000
private const val MAX_MEDIA_BYTES = 25L * 1024 * 1024

// ==== Мини-дерево XML ====

/**
 * Узел XML: храним локальное имя (без префикса) и атрибуты по полному и локальному имени.
 * Парсер работает без namespace-обработки, поэтому префиксы ("w:t", "r:embed") сохраняются.
 */
private class XmlNode(val rawName: String) {
    val name: String = localName(rawName)
    val attrs = HashMap<String, String>()
    val children = ArrayList<Any>()

    fun attr(name: String): String = attrs[name] ?: attrs[localName(name)] ?: ""

    fun attrAny(vararg names: String): String {
        for (n in names) {
            val v = attrs[n]
            if (!v.isNullOrEmpty()) return v
        }
        for (n in names) {
            val v = attrs[localName(n)]
            if (!v.isNullOrEmpty()) return v
        }
        return ""
    }

    fun child(name: String): XmlNode? =
        children.firstOrNull { it is XmlNode && it.name == name } as? XmlNode

    fun childrenNamed(name: String): List<XmlNode> =
        children.filterIsInstance<XmlNode>().filter { it.name == name }

    fun descendants(name: String): List<XmlNode> {
        val out = ArrayList<XmlNode>()
        fun walk(node: XmlNode) {
            for (c in node.children) {
                if (c is XmlNode) {
                    if (c.name == name) out.add(c)
                    walk(c)
                }
            }
        }
        walk(this)
        return out
    }

    fun text(): String {
        val sb = StringBuilder()
        appendText(sb)
        return sb.toString()
    }

    private fun appendText(sb: StringBuilder) {
        for (c in children) {
            when (c) {
                is String -> sb.append(c)
                is XmlNode -> c.appendText(sb)
            }
        }
    }
}

private fun localName(name: String): String = name.substringAfter(':', name)

private fun parseXml(input: InputStream): XmlNode {
    val parser = Xml.newPullParser()
    try {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    } catch (_: Exception) {
    }
    parser.setInput(input, null)
    val root = XmlNode("#root")
    val stack = ArrayDeque<XmlNode>()
    stack.addLast(root)
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
            XmlPullParser.START_TAG -> {
                val node = XmlNode(parser.name ?: "")
                val count = parser.attributeCount
                for (i in 0 until count) {
                    val raw = parser.getAttributeName(i) ?: continue
                    val value = parser.getAttributeValue(i) ?: ""
                    node.attrs[raw] = value
                    val local = localName(raw)
                    if (!node.attrs.containsKey(local)) node.attrs[local] = value
                }
                stack.last().children.add(node)
                stack.addLast(node)
            }
            XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> {
                val text = parser.text
                if (!text.isNullOrEmpty()) stack.last().children.add(text)
            }
            XmlPullParser.END_TAG -> {
                if (stack.size > 1) stack.removeLast()
            }
        }
        event = parser.next()
    }
    return root.children.filterIsInstance<XmlNode>().firstOrNull() ?: root
}

// ==== ZIP/XML помощники ====

private fun readZipXml(zip: ZipFile, entryName: String): XmlNode? {
    val entry = zip.getEntry(entryName) ?: return null
    return zip.getInputStream(entry).use { parseXml(it) }
}

private fun normalizeZipPath(path: String): String {
    val parts = ArrayList<String>()
    for (part in path.replace('\\', '/').split('/')) {
        when (part) {
            "", "." -> {}
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
            else -> parts.add(part)
        }
    }
    return parts.joinToString("/")
}

private fun resolveZipPath(baseDir: String, target: String): String {
    val cleaned = target.replace('\\', '/')
    if (cleaned.startsWith("/")) return normalizeZipPath(cleaned.trimStart('/'))
    return normalizeZipPath(if (baseDir.isBlank()) cleaned else "$baseDir/$cleaned")
}

/** Карта rId -> путь внутри zip из файла связей (rels). */
private fun parseRelationships(zip: ZipFile, relsPath: String): Map<String, String> {
    val root = readZipXml(zip, relsPath) ?: return emptyMap()
    val baseDir = relsPath.substringBeforeLast("/_rels/", "")
    val map = HashMap<String, String>()
    root.childrenNamed("Relationship").forEach { rel ->
        if (rel.attr("TargetMode").equals("External", ignoreCase = true)) return@forEach
        val id = rel.attr("Id")
        val target = rel.attr("Target")
        if (id.isNotBlank() && target.isNotBlank()) map[id] = resolveZipPath(baseDir, target)
    }
    return map
}

private fun relsPathForPart(partPath: String): String {
    val dir = partPath.substringBeforeLast('/', "")
    val file = partPath.substringAfterLast('/')
    return if (dir.isBlank()) "_rels/$file.rels" else "$dir/_rels/$file.rels"
}

private val PREVIEW_IMAGE_EXTS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")

/** Достаёт картинки из офисного архива во временную папку предпросмотра. */
private class OfficeMediaStore(private val zip: ZipFile, private val dir: File) {
    private val extracted = HashMap<String, File?>()

    fun extract(entryName: String): File? = extracted.getOrPut(entryName) {
        try {
            val ext = entryName.substringAfterLast('.', "").lowercase()
            if (ext !in PREVIEW_IMAGE_EXTS) return@getOrPut null
            val entry = zip.getEntry(entryName) ?: return@getOrPut null
            if (entry.size > MAX_MEDIA_BYTES) return@getOrPut null
            val safe = entryName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
            val target = File(dir, "img_${entryName.hashCode()}_$safe")
            if (!target.exists() || target.length() == 0L) {
                zip.getInputStream(entry).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
            target
        } catch (_: Exception) {
            null
        }
    }
}

// ==== Кэш декодированных картинок для предпросмотра ====

private val officeBitmapCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}

private fun loadOfficeBitmap(file: File): Bitmap? {
    officeBitmapCache.get(file.path)?.let { return it }
    if (!file.exists() || file.length() == 0L) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return null
        officeBitmapCache.put(file.path, bitmap)
        bitmap
    } catch (_: Exception) {
        null
    }
}

// ==== Word (.docx) ====

private class DocxNumbering(
    private val numToAbstract: Map<String, String>,
    private val formats: Map<String, List<String>>
) {
    fun isOrdered(numId: String, level: Int): Boolean {
        val abs = numToAbstract[numId] ?: return false
        val format = formats[abs]?.getOrNull(level) ?: formats[abs]?.firstOrNull() ?: return false
        return format != "bullet" && format != "none"
    }
}

private fun parseDocxNumbering(zip: ZipFile): DocxNumbering {
    val root = readZipXml(zip, "word/numbering.xml")
        ?: return DocxNumbering(emptyMap(), emptyMap())
    val formats = HashMap<String, List<String>>()
    root.childrenNamed("abstractNum").forEach { abs ->
        val id = abs.attr("abstractNumId")
        val lvls = HashMap<Int, String>()
        abs.childrenNamed("lvl").forEach { lvl ->
            val ilvl = lvl.attr("ilvl").toIntOrNull() ?: 0
            lvls[ilvl] = lvl.child("numFmt")?.attr("val") ?: "decimal"
        }
        if (id.isNotEmpty()) formats[id] = (0..8).map { lvls[it] ?: "decimal" }
    }
    val numToAbstract = HashMap<String, String>()
    root.childrenNamed("num").forEach { num ->
        val numId = num.attr("numId")
        val absId = num.child("abstractNumId")?.attr("val") ?: return@forEach
        if (numId.isNotEmpty()) numToAbstract[numId] = absId
    }
    return DocxNumbering(numToAbstract, formats)
}

private fun isDocxOff(node: XmlNode): Boolean {
    val v = node.attr("val").lowercase()
    return v == "0" || v == "false" || v == "off"
}

private fun parseDocx(zip: ZipFile, dir: File): OfficeContent.Document {
    val document = readZipXml(zip, "word/document.xml")
        ?: throw OfficeParseException("В документе нет основного содержимого")
    val body = document.child("body") ?: document
    val rels = parseRelationships(zip, "word/_rels/document.xml.rels")
    val numbering = parseDocxNumbering(zip)
    val media = OfficeMediaStore(zip, dir)
    val blocks = ArrayList<DocBlock>()
    val counters = HashMap<String, Int>()

    fun addBlock(node: XmlNode) {
        when (node.name) {
            "p" -> parseDocxParagraph(node, rels, numbering, media, counters, blocks)
            "tbl" -> {
                val rows = parseDocxTable(node)
                if (rows.isNotEmpty()) blocks.add(DocBlock.Table(rows))
            }
            "sdt" -> node.child("sdtContent")?.children?.forEach { if (it is XmlNode) addBlock(it) }
        }
    }

    body.children.forEach { if (it is XmlNode) addBlock(it) }
    if (blocks.isEmpty()) throw OfficeParseException("Документ пустой")
    return OfficeContent.Document(blocks)
}

private fun parseDocxParagraph(
    p: XmlNode,
    rels: Map<String, String>,
    numbering: DocxNumbering,
    media: OfficeMediaStore,
    counters: MutableMap<String, Int>,
    blocks: MutableList<DocBlock>
) {
    val pPr = p.child("pPr")
    val styleId = pPr?.child("pStyle")?.attr("val").orEmpty()
    val outline = pPr?.child("outlineLvl")?.attr("val")?.toIntOrNull()
    val headingMatch = Regex("^Heading(\\d)$", RegexOption.IGNORE_CASE).find(styleId)
    val headingLevel = when {
        styleId == "Title" -> 1
        headingMatch != null -> headingMatch.groupValues[1].toInt().coerceIn(1, 4)
        outline != null && outline in 0..5 -> (outline + 1).coerceAtMost(4)
        else -> 0
    }
    val align = when (pPr?.child("jc")?.attr("val")?.lowercase()) {
        "center" -> DocAlign.CENTER
        "right", "end" -> DocAlign.END
        "both", "distribute" -> DocAlign.JUSTIFY
        else -> DocAlign.START
    }
    val numPr = pPr?.child("numPr")
    val numId = numPr?.child("numId")?.attr("val").orEmpty()
    val ilvl = numPr?.child("ilvl")?.attr("val")?.toIntOrNull() ?: 0
    val hasList = numPr != null && numId.isNotEmpty() && numId != "0"
    val ordered = hasList && numbering.isOrdered(numId, ilvl)
    var marker = ""
    if (hasList) {
        if (ordered) {
            val key = "$numId:$ilvl"
            val next = (counters[key] ?: 0) + 1
            counters[key] = next
            counters.keys
                .filter { it.startsWith("$numId:") && (it.substringAfterLast(':').toIntOrNull() ?: 0) > ilvl }
                .forEach { counters.remove(it) }
            marker = "$next."
        } else {
            marker = if (ilvl == 0) "•" else "–"
            counters.keys.filter { it.startsWith("$numId:") }.forEach { counters.remove(it) }
        }
    }

    val runs = ArrayList<DocRun>()
    val images = ArrayList<DocBlock>()
    collectDocxRuns(p, rels, media, runs, images)

    if (runs.any { it.text.isNotBlank() }) {
        blocks.add(
            DocBlock.Paragraph(
                runs = runs,
                heading = if (hasList) 0 else headingLevel,
                align = align,
                listLevel = if (hasList) ilvl else -1,
                marker = marker
            )
        )
    } else if (images.isEmpty()) {
        // Пустой абзац в Word — сохраняем как небольшой вертикальный отступ.
        blocks.add(DocBlock.Paragraph(emptyList()))
    }
    blocks.addAll(images)
}

private fun collectDocxRuns(
    node: XmlNode,
    rels: Map<String, String>,
    media: OfficeMediaStore,
    runs: MutableList<DocRun>,
    images: MutableList<DocBlock>
) {
    for (child in node.children) {
        if (child !is XmlNode) continue
        when (child.name) {
            "pPr", "del" -> {}
            "r" -> parseDocxRun(child, rels, media, runs, images)
            "drawing", "pict", "object" -> collectDocxDrawingImages(child, rels, media, images)
            "AlternateContent" -> child.children.filterIsInstance<XmlNode>().firstOrNull()?.let {
                collectDocxRuns(it, rels, media, runs, images)
            }
            else -> collectDocxRuns(child, rels, media, runs, images)
        }
    }
}

private fun parseDocxRun(
    run: XmlNode,
    rels: Map<String, String>,
    media: OfficeMediaStore,
    runs: MutableList<DocRun>,
    images: MutableList<DocBlock>
) {
    var bold = false
    var italic = false
    var underline = false
    var strike = false
    val rPr = run.child("rPr")
    if (rPr != null) {
        bold = rPr.child("b")?.let { !isDocxOff(it) } == true
        italic = rPr.child("i")?.let { !isDocxOff(it) } == true
        val strikeNode = rPr.child("strike") ?: rPr.child("dstrike")
        strike = strikeNode?.let { !isDocxOff(it) } == true
        val u = rPr.child("u")
        if (u != null) {
            val v = u.attr("val").lowercase()
            underline = v != "none" && v != "0" && v != "false"
        }
    }
    val sb = StringBuilder()
    for (child in run.children) {
        if (child !is XmlNode) continue
        when (child.name) {
            "t" -> sb.append(child.text())
            "tab" -> sb.append('\t')
            "br", "cr" -> sb.append('\n')
            "noBreakHyphen" -> sb.append('-')
            "sym" -> {
                val code = child.attr("char").toIntOrNull(16)
                if (code != null) sb.append(code.toChar())
            }
            "drawing", "pict", "object" -> collectDocxDrawingImages(child, rels, media, images)
            "AlternateContent" -> child.children.filterIsInstance<XmlNode>().firstOrNull()?.let {
                collectDocxDrawingImages(it, rels, media, images)
            }
        }
    }
    if (sb.isNotEmpty()) runs.add(DocRun(sb.toString(), bold, italic, underline, strike))
}

private fun collectDocxDrawingImages(
    root: XmlNode,
    rels: Map<String, String>,
    media: OfficeMediaStore,
    images: MutableList<DocBlock>
) {
    val seen = HashSet<String>()
    root.descendants("blip").forEach { blip ->
        val rid = blip.attrAny("r:embed", "embed")
        val target = rels[rid]
        if (target != null && seen.add(target)) {
            media.extract(target)?.let { images.add(DocBlock.Image(it)) }
        }
    }
    root.descendants("imagedata").forEach { img ->
        val rid = img.attrAny("r:id", "id")
        val target = rels[rid]
        if (target != null && seen.add(target)) {
            media.extract(target)?.let { images.add(DocBlock.Image(it)) }
        }
    }
}

private fun parseDocxTable(tbl: XmlNode): List<List<String>> {
    val rows = ArrayList<List<String>>()
    for (tr in tbl.childrenNamed("tr")) {
        val cells = ArrayList<String>()
        for (tc in tr.childrenNamed("tc")) {
            val text = tc.childrenNamed("p")
                .map { paragraphPlainText(it) }
                .filter { it.isNotBlank() }
                .joinToString("\n")
            cells.add(text)
        }
        if (cells.any { it.isNotBlank() }) rows.add(cells)
    }
    return rows
}

/** Текст абзаца без оформления (работает и для Word, и для PowerPoint). */
private fun paragraphPlainText(p: XmlNode): String {
    val sb = StringBuilder()
    fun walk(node: XmlNode) {
        for (c in node.children) {
            if (c !is XmlNode) continue
            when (c.name) {
                "pPr", "rPr", "drawing", "pict", "object", "del", "instrText" -> {}
                "t" -> sb.append(c.text())
                "tab" -> sb.append('\t')
                "br", "cr" -> sb.append('\n')
                "noBreakHyphen" -> sb.append('-')
                else -> walk(c)
            }
        }
    }
    walk(p)
    return sb.toString().trim()
}

// ==== PowerPoint (.pptx) ====

private fun parsePptx(zip: ZipFile, dir: File): OfficeContent.Presentation {
    val rels = parseRelationships(zip, "ppt/_rels/presentation.xml.rels")
    val pres = readZipXml(zip, "ppt/presentation.xml")
    val slideEntries = ArrayList<String>()
    pres?.descendants("sldId")?.forEach { sld ->
        val rid = sld.attrAny("r:id", "id")
        val target = rels[rid]
        if (target != null && zip.getEntry(target) != null) slideEntries.add(target)
    }
    if (slideEntries.isEmpty()) {
        val fallback = Regex("^ppt/slides/slide\\d+\\.xml$")
        zip.entries().asSequence()
            .map { it.name }
            .filter { fallback.matches(it) }
            .sortedBy { Regex("(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
            .forEach { slideEntries.add(it) }
    }
    if (slideEntries.isEmpty()) throw OfficeParseException("В презентации нет слайдов")

    val total = slideEntries.size
    val count = minOf(total, MAX_SLIDES)
    val media = OfficeMediaStore(zip, dir)
    val slides = ArrayList<OfficeSlide>(count)
    for (index in 0 until count) {
        val slidePath = slideEntries[index]
        val slideRels = parseRelationships(zip, relsPathForPart(slidePath))
        val root = readZipXml(zip, slidePath) ?: continue
        val blocks = ArrayList<DocBlock>()
        val spTree = root.descendants("spTree").firstOrNull() ?: root
        parsePptxTree(spTree, slideRels, media, blocks)
        slides.add(OfficeSlide(blocks))
    }
    if (slides.isEmpty()) throw OfficeParseException("Не удалось прочитать слайды презентации")
    return OfficeContent.Presentation(slides, total)
}

private fun parsePptxTree(
    node: XmlNode,
    rels: Map<String, String>,
    media: OfficeMediaStore,
    blocks: MutableList<DocBlock>
) {
    for (child in node.children) {
        if (child !is XmlNode) continue
        when (child.name) {
            "sp" -> parsePptxShape(child, blocks)
            "pic" -> parsePptxPicture(child, rels, media, blocks)
            "grpSp" -> parsePptxTree(child, rels, media, blocks)
            "graphicFrame" -> parsePptxGraphicFrame(child, blocks)
            "AlternateContent" -> child.children.filterIsInstance<XmlNode>().firstOrNull()?.let {
                parsePptxTree(it, rels, media, blocks)
            }
        }
    }
}

private fun parsePptxShape(sp: XmlNode, blocks: MutableList<DocBlock>) {
    val ph = sp.child("nvSpPr")?.child("nvPr")?.child("ph")
    val phType = ph?.attr("type").orEmpty().lowercase()
    val isTitle = phType == "title" || phType == "ctrtitle"
    val isSubtitle = phType == "subtitle"
    val txBody = sp.child("txBody") ?: return
    for (p in txBody.childrenNamed("p")) {
        val pPr = p.child("pPr")
        val level = pPr?.attr("lvl")?.toIntOrNull() ?: 0
        val hasBullet = when {
            pPr?.child("buNone") != null -> false
            pPr?.child("buChar") != null || pPr?.child("buAutoNum") != null || pPr?.child("buBlip") != null -> true
            else -> null
        }
        val runs = ArrayList<DocRun>()
        for (c in p.children) {
            if (c !is XmlNode) continue
            when (c.name) {
                "r", "fld" -> {
                    val rPr = c.child("rPr")
                    val bold = rPr?.attr("b").let { it == "1" || it == "true" }
                    val italic = rPr?.attr("i").let { it == "1" || it == "true" }
                    val u = rPr?.attr("u").orEmpty()
                    val underline = u.isNotEmpty() && u != "none"
                    val st = rPr?.attr("strike").orEmpty()
                    val strike = st.isNotEmpty() && st != "noStrike"
                    val text = c.child("t")?.text().orEmpty()
                    if (text.isNotEmpty()) runs.add(DocRun(text, bold, italic, underline, strike))
                }
                "br" -> runs.add(DocRun("\n"))
            }
        }
        if (runs.none { it.text.isNotBlank() }) continue
        val heading = when {
            isTitle -> 1
            isSubtitle -> 2
            else -> 0
        }
        val useBullet = !isTitle && !isSubtitle && (hasBullet == true || (hasBullet == null && level > 0))
        blocks.add(
            DocBlock.Paragraph(
                runs = runs,
                heading = if (useBullet) 0 else heading,
                listLevel = if (useBullet) level.coerceAtLeast(0) else -1,
                marker = if (useBullet) "•" else ""
            )
        )
    }
}

private fun parsePptxPicture(
    pic: XmlNode,
    rels: Map<String, String>,
    media: OfficeMediaStore,
    blocks: MutableList<DocBlock>
) {
    val blip = pic.descendants("blip").firstOrNull() ?: return
    val rid = blip.attrAny("r:embed", "embed")
    val target = rels[rid] ?: return
    media.extract(target)?.let { blocks.add(DocBlock.Image(it)) }
}

private fun parsePptxGraphicFrame(frame: XmlNode, blocks: MutableList<DocBlock>) {
    val tbl = frame.descendants("tbl").firstOrNull() ?: return
    val rows = ArrayList<List<String>>()
    for (tr in tbl.childrenNamed("tr")) {
        val cells = tr.childrenNamed("tc").map { tc ->
            tc.descendants("p")
                .map { paragraphPlainText(it) }
                .filter { it.isNotBlank() }
                .joinToString("\n")
        }
        if (cells.any { it.isNotBlank() }) rows.add(cells)
    }
    if (rows.isNotEmpty()) blocks.add(DocBlock.Table(rows))
}

// ==== Excel (.xlsx) ====

private fun columnIndexFromRef(ref: String): Int {
    var result = 0
    var any = false
    for (ch in ref) {
        when (ch) {
            in 'A'..'Z' -> {
                result = result * 26 + (ch - 'A' + 1)
                any = true
            }
            in 'a'..'z' -> {
                result = result * 26 + (ch - 'a' + 1)
                any = true
            }
            else -> break
        }
    }
    return if (any) result - 1 else -1
}

private fun formatXlsxNumber(raw: String): String {
    val value = raw.toDoubleOrNull() ?: return raw
    if (!value.isFinite()) return raw
    if (kotlin.math.abs(value) < 1e15 && value == value.toLong().toDouble()) return value.toLong().toString()
    val text = String.format(Locale.ROOT, "%.4f", value).trimEnd('0').trimEnd('.')
    return text.replace('.', ',')
}

private fun xlsxCellText(c: XmlNode, shared: List<String>): String {
    return when (c.attr("t")) {
        "s" -> {
            val index = c.child("v")?.text()?.trim()?.toIntOrNull() ?: -1
            shared.getOrNull(index).orEmpty()
        }
        "inlineStr" -> c.descendants("t").joinToString("") { it.text() }
        "b" -> if (c.child("v")?.text()?.trim() == "1") "ИСТИНА" else "ЛОЖЬ"
        "e", "str" -> c.child("v")?.text().orEmpty()
        else -> {
            val raw = c.child("v")?.text()?.trim().orEmpty()
            if (raw.isEmpty()) "" else formatXlsxNumber(raw)
        }
    }
}

private fun parseXlsx(zip: ZipFile): OfficeContent.Spreadsheet {
    val shared = ArrayList<String>()
    readZipXml(zip, "xl/sharedStrings.xml")?.childrenNamed("si")?.forEach { si ->
        shared.add(si.descendants("t").joinToString("") { it.text() })
    }
    val workbook = readZipXml(zip, "xl/workbook.xml")
    val rels = parseRelationships(zip, "xl/_rels/workbook.xml.rels")
    val sheetList = ArrayList<Pair<String, String>>()
    workbook?.descendants("sheet")?.forEach { sheet ->
        val name = sheet.attr("name").ifBlank { "Лист ${sheetList.size + 1}" }
        val rid = sheet.attrAny("r:id", "id")
        val path = rels[rid]
        if (path != null && zip.getEntry(path) != null) sheetList.add(name to path)
    }
    if (sheetList.isEmpty()) {
        val fallback = Regex("^xl/worksheets/sheet\\d+\\.xml$")
        zip.entries().asSequence()
            .map { it.name }
            .filter { fallback.matches(it) }
            .sortedBy { Regex("(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
            .forEachIndexed { index, path -> sheetList.add("Лист ${index + 1}" to path) }
    }

    val sheets = ArrayList<OfficeSheet>()
    for ((name, path) in sheetList) {
        val root = readZipXml(zip, path) ?: continue
        val sheetData = root.child("sheetData") ?: continue
        val rows = ArrayList<List<String>>()
        var truncated = false
        for (rowNode in sheetData.childrenNamed("row")) {
            if (rows.size >= MAX_SHEET_ROWS) {
                truncated = true
                break
            }
            val cells = HashMap<Int, String>()
            var nextCol = 0
            for (c in rowNode.childrenNamed("c")) {
                val col = columnIndexFromRef(c.attr("r")).let { if (it >= 0) it else nextCol }
                nextCol = col + 1
                if (col >= MAX_SHEET_COLS) {
                    truncated = true
                    continue
                }
                cells[col] = xlsxCellText(c, shared)
            }
            if (cells.isEmpty()) continue
            val maxCol = cells.keys.maxOrNull() ?: continue
            val row = List(maxCol + 1) { cells[it].orEmpty() }.dropLastWhile { it.isBlank() }
            if (row.any { it.isNotBlank() }) rows.add(row)
        }
        sheets.add(OfficeSheet(name, rows, truncated))
    }
    if (sheets.isEmpty()) throw OfficeParseException("В таблице нет данных")
    return OfficeContent.Spreadsheet(sheets)
}

// ==== OpenDocument (.odt, .odp, .ods) ====

private fun parseOdt(zip: ZipFile, dir: File): OfficeContent.Document {
    val content = readZipXml(zip, "content.xml")
        ?: throw OfficeParseException("В документе нет содержимого")
    val textNode = content.child("body")?.child("text")
        ?: throw OfficeParseException("Не удалось прочитать документ OpenDocument")
    val media = OfficeMediaStore(zip, dir)
    val blocks = ArrayList<DocBlock>()
    parseOdtBlocks(textNode, media, blocks)
    if (blocks.isEmpty()) throw OfficeParseException("Документ пустой")
    return OfficeContent.Document(blocks)
}

private fun parseOdtBlocks(container: XmlNode, media: OfficeMediaStore, blocks: MutableList<DocBlock>) {
    for (node in container.children) {
        if (node !is XmlNode) continue
        when (node.name) {
            "h" -> {
                val level = node.attr("outline-level").toIntOrNull()?.coerceIn(1, 4) ?: 1
                val runs = collectOdfRuns(node, media, blocks)
                if (runs.any { it.text.isNotBlank() }) blocks.add(DocBlock.Paragraph(runs, heading = level))
            }
            "p" -> {
                val runs = collectOdfRuns(node, media, blocks)
                if (runs.any { it.text.isNotBlank() }) blocks.add(DocBlock.Paragraph(runs))
            }
            "list" -> {
                for (item in node.children) {
                    if (item !is XmlNode) continue
                    if (item.name != "list-item" && item.name != "list-header") continue
                    val itemBlocks = ArrayList<DocBlock>()
                    parseOdtBlocks(item, media, itemBlocks)
                    itemBlocks.forEach { block ->
                        if (block is DocBlock.Paragraph) {
                            blocks.add(
                                block.copy(
                                    heading = 0,
                                    listLevel = (block.listLevel + 1).coerceAtLeast(0),
                                    marker = block.marker.ifEmpty { "•" }
                                )
                            )
                        } else {
                            blocks.add(block)
                        }
                    }
                }
            }
            "table" -> {
                val rows = parseOdfTable(node)
                if (rows.isNotEmpty()) blocks.add(DocBlock.Table(rows))
            }
            "section", "index-body" -> parseOdtBlocks(node, media, blocks)
        }
    }
}

/** Текст абзаца OpenDocument с простым оформлением (жирный/курсив/подчёркивание). */
private fun collectOdfRuns(node: XmlNode, media: OfficeMediaStore, blocks: MutableList<DocBlock>): List<DocRun> {
    val runs = ArrayList<DocRun>()
    fun walk(n: XmlNode, bold: Boolean, italic: Boolean, underline: Boolean) {
        for (c in n.children) {
            when (c) {
                is String -> if (c.isNotEmpty()) runs.add(DocRun(c, bold, italic, underline))
                is XmlNode -> when (c.name) {
                    "s" -> {
                        val count = (c.attr("c").toIntOrNull() ?: 1).coerceIn(1, 40)
                        runs.add(DocRun(" ".repeat(count), bold, italic, underline))
                    }
                    "tab" -> runs.add(DocRun("\t", bold, italic, underline))
                    "line-break" -> runs.add(DocRun("\n", bold, italic, underline))
                    "span" -> {
                        val style = c.attr("style-name").lowercase()
                        walk(
                            c,
                            bold || style.contains("bold"),
                            italic || style.contains("italic"),
                            underline
                        )
                    }
                    "a" -> walk(c, bold, italic, true)
                    "image" -> {
                        val href = c.attrAny("xlink:href", "href")
                        if (href.isNotBlank()) {
                            media.extract(normalizeZipPath(href))?.let { blocks.add(DocBlock.Image(it)) }
                        }
                    }
                    "note", "annotation" -> {}
                    else -> walk(c, bold, italic, underline)
                }
            }
        }
    }
    walk(node, false, false, false)
    return runs
}

private fun parseOdfTable(table: XmlNode): List<List<String>> {
    val rows = ArrayList<List<String>>()
    for (rowNode in table.children) {
        if (rowNode !is XmlNode) continue
        if (rowNode.name == "table-header-rows" || rowNode.name == "table-row-group") {
            rows.addAll(parseOdfTable(rowNode))
            if (rows.size >= MAX_SHEET_ROWS * 2) break
            continue
        }
        if (rowNode.name != "table-row") continue
        if (rows.size >= MAX_SHEET_ROWS * 2) break
        val repeat = (rowNode.attr("number-rows-repeated").toIntOrNull() ?: 1).coerceIn(1, 50)
        val cells = ArrayList<String>()
        for (cell in rowNode.children) {
            if (cell !is XmlNode) continue
            if (cell.name != "table-cell" && cell.name != "covered-table-cell") continue
            val text = cell.childrenNamed("p")
                .map { it.text().trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")
            val rep = (cell.attr("number-columns-repeated").toIntOrNull() ?: 1).coerceIn(1, MAX_SHEET_COLS)
            repeat(rep) { cells.add(text) }
        }
        val trimmed = cells.dropLastWhile { it.isBlank() }
        if (trimmed.any { it.isNotBlank() }) {
            repeat(repeat) { rows.add(trimmed) }
        }
    }
    return rows
}

private fun parseOdp(zip: ZipFile, dir: File): OfficeContent.Presentation {
    val content = readZipXml(zip, "content.xml")
        ?: throw OfficeParseException("В презентации нет содержимого")
    val pres = content.child("body")?.child("presentation")
        ?: throw OfficeParseException("Не удалось прочитать презентацию OpenDocument")
    val media = OfficeMediaStore(zip, dir)
    val slides = ArrayList<OfficeSlide>()
    for (page in pres.children) {
        if (page !is XmlNode || page.name != "page") continue
        if (slides.size >= MAX_SLIDES) break
        val blocks = ArrayList<DocBlock>()
        parseOdpBlocks(page, media, blocks)
        slides.add(OfficeSlide(blocks))
    }
    if (slides.isEmpty()) throw OfficeParseException("В презентации нет слайдов")
    return OfficeContent.Presentation(slides, slides.size)
}

private fun parseOdpBlocks(container: XmlNode, media: OfficeMediaStore, blocks: MutableList<DocBlock>) {
    for (node in container.children) {
        if (node !is XmlNode) continue
        when (node.name) {
            "h" -> {
                val runs = collectOdfRuns(node, media, blocks)
                if (runs.any { it.text.isNotBlank() }) blocks.add(DocBlock.Paragraph(runs, heading = 2))
            }
            "p" -> {
                val runs = collectOdfRuns(node, media, blocks)
                if (runs.any { it.text.isNotBlank() }) blocks.add(DocBlock.Paragraph(runs))
            }
            "image" -> {
                val href = node.attrAny("xlink:href", "href")
                if (href.isNotBlank()) {
                    media.extract(normalizeZipPath(href))?.let { blocks.add(DocBlock.Image(it)) }
                }
            }
            "table" -> {
                val rows = parseOdfTable(node)
                if (rows.isNotEmpty()) blocks.add(DocBlock.Table(rows))
            }
            "frame", "g", "text-box", "custom-shape" -> parseOdpBlocks(node, media, blocks)
            "notes", "annotation" -> {}
        }
    }
}

private fun parseOds(zip: ZipFile): OfficeContent.Spreadsheet {
    val content = readZipXml(zip, "content.xml")
        ?: throw OfficeParseException("В таблице нет содержимого")
    val spreadsheet = content.child("body")?.child("spreadsheet")
        ?: throw OfficeParseException("Не удалось прочитать таблицу OpenDocument")
    val sheets = ArrayList<OfficeSheet>()
    for (table in spreadsheet.children) {
        if (table !is XmlNode || table.name != "table") continue
        val name = table.attr("name").ifBlank { "Лист ${sheets.size + 1}" }
        val allRows = parseOdfTable(table)
        val truncated = allRows.size > MAX_SHEET_ROWS
        sheets.add(OfficeSheet(name, allRows.take(MAX_SHEET_ROWS), truncated))
    }
    if (sheets.isEmpty()) throw OfficeParseException("В таблице нет данных")
    return OfficeContent.Spreadsheet(sheets)
}

// ==== RTF и обычный текст ====

private val RTF_SKIP_DESTINATIONS = setOf(
    "fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "header", "footer",
    "headerl", "headerr", "headerf", "footerl", "footerr", "footerf", "footnote",
    "listtable", "listoverridetable", "rsidtbl", "generator", "xmlnstbl", "themedata",
    "colorschememapping", "latentstyles", "datastore", "filetbl", "revtbl", "pgdsctbl",
    "bkmkstart", "bkmkend", "fldinst", "shp", "shpinst", "listtext", "pn", "pntext"
)

private fun rtfHex(byte: Byte): Int {
    val c = (byte.toInt() and 0xFF).toChar()
    return when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}

/** Простое извлечение текста из RTF: абзацы, табуляция, юникод и кириллица в cp1251. */
private fun rtfToText(bytes: ByteArray): String {
    val out = StringBuilder()
    val n = bytes.size
    var i = 0
    var depth = 0
    var skipDepth = -1
    val cp1251 = charset("windows-1251")

    fun appendByte(value: Int) {
        when {
            value in 0x20..0x7E -> out.append(value.toChar())
            value >= 0x80 -> out.append(String(byteArrayOf(value.toByte()), cp1251))
        }
    }

    while (i < n) {
        val b = bytes[i].toInt() and 0xFF
        if (skipDepth != -1) {
            if (b == '{'.code) depth++
            else if (b == '}'.code) {
                if (depth == skipDepth) skipDepth = -1
                depth--
            }
            i++
            continue
        }
        when {
            b == '{'.code -> {
                depth++
                var j = i + 1
                while (j < n) {
                    val cj = bytes[j].toInt() and 0xFF
                    if (cj == ' '.code || cj == 0x0D || cj == 0x0A) j++ else break
                }
                var dest = ""
                if (j + 1 < n && (bytes[j].toInt() and 0xFF) == '\\'.code) {
                    val first = (bytes[j + 1].toInt() and 0xFF).toChar()
                    if (first == '*') {
                        dest = "*"
                    } else if (first.isLetter()) {
                        val sb = StringBuilder()
                        var k = j + 1
                        while (k < n && (bytes[k].toInt() and 0xFF).toChar().isLetter()) {
                            sb.append((bytes[k].toInt() and 0xFF).toChar())
                            k++
                        }
                        dest = sb.toString().lowercase()
                    }
                }
                if (dest == "*" || dest in RTF_SKIP_DESTINATIONS) skipDepth = depth
                i++
            }
            b == '}'.code -> {
                depth--
                i++
            }
            b == '\\'.code -> {
                if (i + 1 >= n) break
                val c1 = bytes[i + 1].toInt() and 0xFF
                if (c1 == '\''.code) {
                    if (i + 3 < n) {
                        val h1 = rtfHex(bytes[i + 2])
                        val h2 = rtfHex(bytes[i + 3])
                        if (h1 >= 0 && h2 >= 0) appendByte((h1 shl 4) or h2)
                        i += 4
                    } else {
                        i = n
                    }
                    continue
                }
                val ch1 = c1.toChar()
                if (ch1.isLetter()) {
                    var k = i + 1
                    val word = StringBuilder()
                    while (k < n && (bytes[k].toInt() and 0xFF).toChar().isLetter()) {
                        word.append((bytes[k].toInt() and 0xFF).toChar())
                        k++
                    }
                    val w = word.toString()
                    var param: Int? = null
                    if (k < n) {
                        val ck = bytes[k].toInt() and 0xFF
                        if (ck == '-'.code || (ck.toChar()).isDigit()) {
                            var sign = 1
                            if (ck == '-'.code) {
                                sign = -1
                                k++
                            }
                            var value = 0
                            var any = false
                            while (k < n && (bytes[k].toInt() and 0xFF).toChar().isDigit()) {
                                value = value * 10 + ((bytes[k].toInt() and 0xFF).toChar() - '0')
                                k++
                                any = true
                            }
                            if (any) param = sign * value
                        }
                    }
                    if (k < n && (bytes[k].toInt() and 0xFF) == ' '.code) k++
                    when (w) {
                        "par", "line", "sect" -> out.append('\n')
                        "tab" -> out.append('\t')
                        "emdash" -> out.append('—')
                        "endash" -> out.append('–')
                        "bullet" -> out.append('•')
                        "lquote" -> out.append('«')
                        "rquote" -> out.append('»')
                        "ldblquote" -> out.append('“')
                        "rdblquote" -> out.append('”')
                        "u" -> {
                            out.append(((param ?: 0) and 0xFFFF).toChar())
                            if (k < n && (bytes[k].toInt() and 0xFF) == '?'.code) k++
                        }
                    }
                    i = k
                    continue
                }
                when (ch1) {
                    '\\', '{', '}' -> out.append(ch1)
                    '~' -> out.append('\u00A0')
                    '_' -> out.append('-')
                }
                i += 2
            }
            b == 0x0D -> i++
            b == 0x0A -> {
                out.append('\n')
                i++
            }
            else -> {
                appendByte(b)
                i++
            }
        }
    }
    return out.toString()
        .replace(Regex("[ \\t]+\\n"), "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

private fun decodePlainText(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
        return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
        return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
        return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    }
    return try {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: Exception) {
        String(bytes, charset("windows-1251"))
    }
}

// ==== Загрузка и разбор ====

private fun cleanupOfficeCache(context: Context, url: String, ext: String) {
    try {
        val base = File(context.cacheDir, "attachment_preview")
        val key = previewCacheKey(url)
        File(base, "$key.$ext").delete()
        File(base, "office_$key").deleteRecursively()
    } catch (_: Exception) {
    }
}

private fun loadOfficePreview(context: Context, file: HwFile, format: OfficeFormat): OfficeContent {
    val source = ensureAttachmentCached(context, file.url, format.cacheExt)
    val dir = File(context.cacheDir, "attachment_preview/office_${previewCacheKey(file.url)}").apply { mkdirs() }
    return try {
        when (format) {
            OfficeFormat.TEXT -> {
                val text = decodePlainText(source.readBytes())
                if (text.isBlank()) throw OfficeParseException("Файл пустой")
                OfficeContent.PlainText(text.take(MAX_TEXT_CHARS))
            }
            OfficeFormat.RTF -> {
                val text = rtfToText(source.readBytes())
                if (text.isBlank()) throw OfficeParseException("Не удалось прочитать текст RTF")
                OfficeContent.PlainText(text.take(MAX_TEXT_CHARS))
            }
            else -> {
                val zip = try {
                    ZipFile(source)
                } catch (_: Exception) {
                    throw OfficeParseException(
                        "Не удалось открыть файл: возможно, он повреждён или это старый формат (DOC, PPT, XLS), который не поддерживается для предпросмотра"
                    )
                }
                zip.use { z ->
                    when (format) {
                        OfficeFormat.DOCX -> parseDocx(z, dir)
                        OfficeFormat.PPTX -> parsePptx(z, dir)
                        OfficeFormat.XLSX -> parseXlsx(z)
                        OfficeFormat.ODT -> parseOdt(z, dir)
                        OfficeFormat.ODP -> parseOdp(z, dir)
                        OfficeFormat.ODS -> parseOds(z)
                        else -> throw OfficeParseException("Формат не поддерживается")
                    }
                }
            }
        }
    } catch (e: OfficeParseException) {
        cleanupOfficeCache(context, file.url, format.cacheExt)
        throw e
    } catch (e: Exception) {
        cleanupOfficeCache(context, file.url, format.cacheExt)
        throw OfficeParseException(e.message?.ifBlank { null } ?: "Не удалось открыть файл")
    }
}

// ==== Интерфейс предпросмотра ====

private sealed class OfficePreviewState {
    object Loading : OfficePreviewState()
    data class Ready(val content: OfficeContent) : OfficePreviewState()
    data class Failed(val message: String) : OfficePreviewState()
}

private fun officeLoadingLabel(format: OfficeFormat): String = when (format) {
    OfficeFormat.PPTX, OfficeFormat.ODP -> "Открываем презентацию…"
    OfficeFormat.XLSX, OfficeFormat.ODS -> "Открываем таблицу…"
    OfficeFormat.TEXT, OfficeFormat.RTF -> "Открываем текст…"
    else -> "Открываем документ…"
}

@Composable
fun OfficePreviewContent(context: Context, file: HwFile, format: OfficeFormat) {
    val colors = DiaryColors.current
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<OfficePreviewState>(
        initialValue = OfficePreviewState.Loading,
        key1 = file.url,
        key2 = format,
        key3 = attempt
    ) {
        value = OfficePreviewState.Loading
        value = withContext(Dispatchers.IO) {
            try {
                OfficePreviewState.Ready(loadOfficePreview(context, file, format))
            } catch (e: Exception) {
                OfficePreviewState.Failed(e.message?.ifBlank { null } ?: "Не удалось открыть файл")
            }
        }
    }
    when (val current = state) {
        OfficePreviewState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                Spacer(Modifier.height(10.dp))
                Text(officeLoadingLabel(format), color = colors.textMuted, fontSize = 11.ssp)
            }
        }
        is OfficePreviewState.Failed -> Column(
            Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_attach),
                contentDescription = null,
                tint = colors.accentLight,
                modifier = Modifier.size(34.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text("Не удалось открыть файл", color = colors.text, fontSize = 14.ssp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                current.message,
                color = colors.textMuted,
                fontSize = 11.ssp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            SmallButton(
                label = "Повторить",
                icon = R.drawable.ic_refresh,
                filled = false,
                onClick = { attempt++ }
            )
        }
        is OfficePreviewState.Ready -> when (val content = current.content) {
            is OfficeContent.Document -> DocumentPreview(content.blocks)
            is OfficeContent.Presentation -> PresentationPreview(content)
            is OfficeContent.Spreadsheet -> SpreadsheetPreview(content)
            is OfficeContent.PlainText -> PlainTextPreview(content.text)
        }
    }
}

@Composable
private fun DocumentPreview(blocks: List<DocBlock>) {
    SelectionContainer(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().clip(diaryShape(14)),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            itemsIndexed(blocks) { _, block ->
                DocBlockView(block = block, onWhite = false, maxImageHeight = 420.dp)
            }
        }
    }
}

@Composable
private fun PresentationPreview(content: OfficeContent.Presentation) {
    val colors = DiaryColors.current
    SelectionContainer(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 6.dp)
    ) {
        if (content.totalSlides > content.slides.size) {
            item {
                Text(
                    "Показаны первые ${content.slides.size} из ${content.totalSlides} слайдов — полный файл можно скачать",
                    color = colors.textMuted,
                    fontSize = 9.ssp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
        }
        itemsIndexed(content.slides) { index, slide ->
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "Слайд ${index + 1} из ${content.totalSlides}",
                    color = colors.textMuted,
                    fontSize = 9.ssp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(diaryShape(14))
                        .background(Color.White)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (slide.blocks.isEmpty()) {
                        Text(
                            "Пустой слайд",
                            color = Color(0xFF8A8F9C),
                            fontSize = 11.ssp,
                            fontStyle = FontStyle.Italic
                        )
                    } else {
                        slide.blocks.forEach { block ->
                            DocBlockView(block = block, onWhite = true, maxImageHeight = 300.dp)
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun SpreadsheetPreview(content: OfficeContent.Spreadsheet) {
    val colors = DiaryColors.current
    val scrollStates = remember(content) { List(content.sheets.size) { ScrollState(0) } }
    SelectionContainer(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().clip(diaryShape(14)),
        contentPadding = PaddingValues(bottom = 4.dp)
    ) {
        content.sheets.forEachIndexed { sheetIndex, sheet ->
            item(key = "sheet_${sheetIndex}_${sheet.name}") {
                Column(Modifier.padding(top = if (sheetIndex == 0) 0.dp else 14.dp, bottom = 6.dp)) {
                    Text(
                        sheet.name,
                        color = colors.accentLight,
                        fontSize = 11.ssp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(start = 3.dp)
                    )
                    if (sheet.truncated) {
                        Text(
                            "Показаны первые строки — полный файл можно скачать",
                            color = colors.textMuted,
                            fontSize = 8.ssp,
                            modifier = Modifier.padding(start = 3.dp, top = 2.dp)
                        )
                    }
                }
            }
            if (sheet.rows.isEmpty()) {
                item(key = "sheet_${sheetIndex}_empty") {
                    Text(
                        "Лист пустой",
                        color = colors.textMuted,
                        fontSize = 11.ssp,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            } else {
                itemsIndexed(
                    items = sheet.rows,
                    key = { rowIndex, _ -> "sheet_${sheetIndex}_row_$rowIndex" }
                ) { rowIndex, row ->
                    SpreadsheetRow(index = rowIndex, row = row, scrollState = scrollStates[sheetIndex])
                }
            }
        }
    }
    }
}

@Composable
private fun SpreadsheetRow(index: Int, row: List<String>, scrollState: ScrollState) {
    val rowBg = if (index % 2 == 0) Color.White else Color(0xFFF4F5F8)
    val borderColor = Color(0xFFD9DCE3)
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .background(rowBg)
    ) {
        Box(
            Modifier
                .width(34.dp)
                .background(Color(0xFFE9EBF0))
                .border(0.5.dp, borderColor)
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                (index + 1).toString(),
                color = Color(0xFF7A7F8C),
                fontSize = 9.ssp,
                maxLines = 1
            )
        }
        row.forEach { cell ->
            Box(
                Modifier
                    .width(126.dp)
                    .border(0.5.dp, borderColor)
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                Text(
                    cell,
                    color = Color(0xFF1B1B1F),
                    fontSize = 10.5f.ssp,
                    lineHeight = 14.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlainTextPreview(text: String) {
    val colors = DiaryColors.current
    Box(
        Modifier
            .fillMaxSize()
            .clip(diaryShape(14))
            .background(colors.accent.copy(alpha = 0.06f))
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        SelectionContainer {
            Text(
                text,
                color = colors.text,
                fontSize = 12.ssp,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun DocBlockView(block: DocBlock, onWhite: Boolean, maxImageHeight: Dp) {
    val colors = DiaryColors.current
    val textColor = if (onWhite) Color(0xFF1B1B1F) else colors.text
    when (block) {
        is DocBlock.Paragraph -> {
            if (block.runs.isEmpty()) {
                Spacer(Modifier.height(3.dp))
                return
            }
            val annotated = buildAnnotatedString {
                block.runs.forEach { run ->
                    val decoration = when {
                        run.underline && run.strike -> TextDecoration.combine(
                            listOf(TextDecoration.Underline, TextDecoration.LineThrough)
                        )
                        run.underline -> TextDecoration.Underline
                        run.strike -> TextDecoration.LineThrough
                        else -> null
                    }
                    val style = SpanStyle(
                        fontWeight = if (run.bold) FontWeight.Bold else null,
                        fontStyle = if (run.italic) FontStyle.Italic else null,
                        textDecoration = decoration
                    )
                    withStyle(style) { append(run.text) }
                }
            }
            if (block.listLevel >= 0) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = (block.listLevel.coerceAtMost(6) * 14).dp, top = 1.dp)
                ) {
                    Text(
                        block.marker.ifEmpty { "•" },
                        color = textColor,
                        fontSize = 12.ssp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(18.dp)
                    )
                    Text(
                        annotated,
                        color = textColor,
                        fontSize = 12.ssp,
                        lineHeight = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                val heading = block.heading
                val fontSize = when (heading) {
                    1 -> 19.ssp
                    2 -> 16.ssp
                    3 -> 14.ssp
                    4 -> 13.ssp
                    else -> 12.ssp
                }
                val lineHeight = when (heading) {
                    1 -> 24.sp
                    2 -> 21.sp
                    3 -> 19.sp
                    4 -> 18.sp
                    else -> 18.sp
                }
                val align = when (block.align) {
                    DocAlign.CENTER -> TextAlign.Center
                    DocAlign.END -> TextAlign.End
                    DocAlign.JUSTIFY -> TextAlign.Justify
                    DocAlign.START -> TextAlign.Start
                }
                Text(
                    text = annotated,
                    color = textColor,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    fontWeight = if (heading > 0) FontWeight.Bold else FontWeight.Normal,
                    textAlign = align,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (heading > 0) 4.dp else 0.dp)
                )
            }
        }
        is DocBlock.Table -> DocTableView(block.rows, onWhite)
        is DocBlock.Image -> DocImageView(block.file, onWhite, maxImageHeight)
    }
}

@Composable
private fun DocTableView(rows: List<List<String>>, onWhite: Boolean) {
    if (rows.isEmpty()) return
    val cols = rows.maxOf { it.size }.coerceAtLeast(1)
    val accent = DiaryColors.current.accent
    val fixed = cols > 3
    val borderColor = Color(0xFFD5D8E0)
    val headerBg = if (onWhite) Color(0xFFF0F2F7) else accent.copy(alpha = 0.10f)
    val rowBg = Color.White
    val textColor = Color(0xFF1B1B1F)

    @Composable
    fun TableGrid() {
        val shape = diaryShape(10)
        Column(
            (if (fixed) Modifier.width((cols * 128).dp) else Modifier.fillMaxWidth())
                .clip(shape)
                .border(1.dp, borderColor, shape)
        ) {
            rows.forEachIndexed { rowIndex, row ->
                Row(Modifier.fillMaxWidth()) {
                    for (col in 0 until cols) {
                        val cellModifier = if (fixed) Modifier.width(128.dp) else Modifier.weight(1f)
                        Box(
                            cellModifier
                                .background(if (rowIndex == 0) headerBg else rowBg)
                                .border(0.5.dp, borderColor)
                                .padding(horizontal = 6.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = row.getOrNull(col).orEmpty(),
                                color = textColor,
                                fontSize = 10.5f.ssp,
                                lineHeight = 14.sp,
                                fontWeight = if (rowIndex == 0) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (fixed) {
        Box(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            TableGrid()
        }
    } else {
        TableGrid()
    }
}

@Composable
private fun DocImageView(file: File, onWhite: Boolean, maxImageHeight: Dp) {
    val bitmap by produceState<Bitmap?>(
        initialValue = officeBitmapCache.get(file.path),
        key1 = file.path
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { loadOfficeBitmap(file) }
        }
    }
    val current = bitmap ?: return
    val shape = diaryShape(8)
    Image(
        bitmap = current.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxImageHeight)
            .clip(shape)
            .background(if (onWhite) Color.Transparent else Color.White)
    )
}
