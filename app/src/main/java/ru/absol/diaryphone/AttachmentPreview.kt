package ru.absol.diaryphone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val MAX_PREVIEW_BYTES = 60L * 1024 * 1024
private const val MAX_PDF_PAGES = 80
private const val PDF_PAGE_WIDTH = 1400

private val IMAGE_EXT_REGEX = Regex("""\.(jpe?g|png|webp|gif|bmp|heic|heif)$""")
private val PDF_EXT_REGEX = Regex("""\.pdf$""")

/**
 * Возможные имена файла: отображаемое имя, последний сегмент пути URL и параметр filename=…
 * (ЭлЖур отдаёт ссылки вида /storage/<hash>?filename=5.docx&domain=…).
 */
internal fun attachmentNameCandidates(file: HwFile): List<String> {
    val result = ArrayList<String>(3)
    val name = file.name.trim().lowercase()
    if (name.isNotBlank()) result.add(name)
    val url = file.url
    val path = url.substringBefore('?').substringAfterLast('/').trim().lowercase()
    if (path.isNotBlank() && path != name) result.add(path)
    val query = url.substringAfter('?', "")
    if (query.isNotBlank()) {
        query.split('&').forEach { pair ->
            val key = pair.substringBefore('=').trim().lowercase()
            if (key == "filename" || key == "file" || key == "name") {
                val decoded = try {
                    java.net.URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
                } catch (_: Exception) {
                    pair.substringAfter('=', "")
                }
                val candidate = decoded.substringAfterLast('/').trim().lowercase()
                if (candidate.isNotBlank() && candidate !in result) result.add(candidate)
            }
        }
    }
    return result
}

fun isImageAttachment(file: HwFile): Boolean =
    attachmentNameCandidates(file).any { IMAGE_EXT_REGEX.containsMatchIn(it) }

fun isPdfAttachment(file: HwFile): Boolean =
    attachmentNameCandidates(file).any { PDF_EXT_REGEX.containsMatchIn(it) }

fun isPreviewableAttachment(file: HwFile): Boolean =
    isImageAttachment(file) || isPdfAttachment(file) || officeFormatFor(file) != null

/** Короткий бейдж для значка вложения: PDF, DOC, PPT, XLS, TXT… (null — картинка или неизвестный тип). */
internal fun attachmentBadgeLabel(file: HwFile): String? = when {
    isImageAttachment(file) -> null
    isPdfAttachment(file) -> "PDF"
    else -> officeFormatFor(file)?.badge
}

/** Подпись «открыть в приложении» под названием вложения. */
internal fun attachmentPreviewHint(file: HwFile): String? = when {
    isImageAttachment(file) -> "Изображение · открыть в приложении"
    isPdfAttachment(file) -> "PDF · открыть в приложении"
    else -> officeFormatFor(file)?.hint
}

internal fun readAttachmentBytes(url: String): ByteArray {
    require(url.isNotBlank()) { "Пустая ссылка на файл" }
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        // Сервер ЭлЖур отдаёт вложения только с пустым User-Agent.
        setRequestProperty("User-Agent", "")
    }
    return try {
        connection.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_PREVIEW_BYTES) {
                    throw IllegalStateException("Файл слишком большой для просмотра — скачайте его")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } finally {
        connection.disconnect()
    }
}

// ==== Превью изображений ====

sealed class AttachmentImageState {
    object Loading : AttachmentImageState()
    data class Ready(val bitmap: Bitmap) : AttachmentImageState()
    object Failed : AttachmentImageState()
}

fun loadAttachmentImage(url: String): Bitmap? {
    if (url.isBlank()) return null
    var connection: HttpURLConnection? = null
    return try {
        connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 25_000
            setRequestProperty("User-Agent", "")
        }
        val bytes = connection.inputStream.use { it.readBytes() }
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    } catch (e: Exception) {
        null
    } finally {
        connection?.disconnect()
    }
}

@Composable
fun rememberAttachmentImage(url: String, retryKey: Int = 0): AttachmentImageState {
    val state by produceState<AttachmentImageState>(
        initialValue = AttachmentImageState.Loading,
        key1 = url,
        key2 = retryKey
    ) {
        value = AttachmentImageState.Loading
        val bitmap = withContext(Dispatchers.IO) { loadAttachmentImage(url) }
        value = if (bitmap != null) {
            AttachmentImageState.Ready(bitmap)
        } else {
            AttachmentImageState.Failed
        }
    }
    return state
}

// ==== Превью PDF ====

private sealed class AttachmentPdfState {
    object Loading : AttachmentPdfState()
    data class Ready(val pages: List<File>, val totalPages: Int) : AttachmentPdfState()
    data class Failed(val message: String) : AttachmentPdfState()
}

internal fun previewCacheKey(url: String): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(url.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(24)
}

/**
 * Скачивает вложение в кэш предпросмотра и возвращает локальный файл.
 * Повторное открытие того же файла не требует сети.
 */
internal fun ensureAttachmentCached(context: Context, url: String, ext: String): File {
    require(url.isNotBlank()) { "Пустая ссылка на файл" }
    val dir = File(context.cacheDir, "attachment_preview").apply { mkdirs() }
    val key = previewCacheKey(url)
    val safeExt = ext.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "bin" }
    val target = File(dir, "$key.$safeExt")
    if (target.exists() && target.length() > 0L) return target
    val bytes = readAttachmentBytes(url)
    if (bytes.isEmpty()) throw IllegalStateException("Файл пустой")
    val tmp = File(dir, "$key.tmp")
    tmp.writeBytes(bytes)
    if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
    }
    return target
}

private fun clearPdfCache(dir: File, key: String) {
    try {
        File(dir, "$key.pdf").delete()
        dir.listFiles()?.forEach { file ->
            if (file.name.startsWith("$key-") && file.name.endsWith(".jpg")) file.delete()
        }
    } catch (_: Exception) {
    }
}

private fun loadPdfPreview(context: Context, url: String): AttachmentPdfState {
    if (url.isBlank()) return AttachmentPdfState.Failed("Пустая ссылка на файл")
    val dir = File(context.cacheDir, "attachment_preview").apply { mkdirs() }
    val key = previewCacheKey(url)
    var pdfFile: File? = null
    try {
        val target = File(dir, "$key.pdf")
        pdfFile = target
        if (!target.exists() || target.length() == 0L) {
            val bytes = readAttachmentBytes(url)
            if (bytes.isEmpty()) return AttachmentPdfState.Failed("Файл пустой")
            val tmp = File(dir, "$key.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
        val descriptor = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            val renderer = PdfRenderer(descriptor)
            try {
                val total = renderer.pageCount
                if (total <= 0) return AttachmentPdfState.Failed("В PDF нет страниц")
                val count = minOf(total, MAX_PDF_PAGES)
                val pages = ArrayList<File>(count)
                for (index in 0 until count) {
                    val pageFile = File(dir, "$key-$index.jpg")
                    if (!pageFile.exists() || pageFile.length() == 0L) {
                        val page = renderer.openPage(index)
                        try {
                            val pageWidth = page.width.coerceAtLeast(1)
                            val pageHeight = page.height.coerceAtLeast(1)
                            val scale = PDF_PAGE_WIDTH.toFloat() / pageWidth.toFloat()
                            val width = (pageWidth * scale).toInt().coerceAtLeast(1)
                            val height = (pageHeight * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            try {
                                // PdfRenderer рисует по прозрачному фону — подкладываем белый лист.
                                bitmap.eraseColor(AndroidColor.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                FileOutputStream(pageFile).use { out ->
                                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        } finally {
                            page.close()
                        }
                    }
                    pages.add(pageFile)
                }
                return AttachmentPdfState.Ready(pages, total)
            } finally {
                renderer.close()
            }
        } finally {
            descriptor.close()
        }
    } catch (e: Exception) {
        if (pdfFile != null) clearPdfCache(dir, key)
        return AttachmentPdfState.Failed(e.message?.ifBlank { null } ?: "Не удалось открыть PDF")
    }
}

@Composable
private fun PdfPageImage(file: File) {
    val colors = DiaryColors.current
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = file.path) {
        value = withContext(Dispatchers.IO) {
            try {
                BitmapFactory.decodeFile(file.path)
            } catch (e: Exception) {
                null
            }
        }
    }
    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .clip(diaryShape(8))
                .background(Color.White)
        )
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(diaryShape(8))
                .background(colors.accent.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun PdfPreviewContent(context: Context, file: HwFile) {
    val colors = DiaryColors.current
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<AttachmentPdfState>(
        initialValue = AttachmentPdfState.Loading,
        key1 = file.url,
        key2 = attempt
    ) {
        value = AttachmentPdfState.Loading
        value = withContext(Dispatchers.IO) { loadPdfPreview(context, file.url) }
    }
    when (val current = state) {
        AttachmentPdfState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                Spacer(Modifier.height(10.dp))
                Text("Открываем PDF…", color = colors.textMuted, fontSize = 11.ssp)
            }
        }
        is AttachmentPdfState.Failed -> Column(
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
            Text("Не удалось открыть PDF", color = colors.text, fontSize = 14.ssp, fontWeight = FontWeight.SemiBold)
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
        is AttachmentPdfState.Ready -> Column(Modifier.fillMaxSize()) {
            if (current.totalPages > current.pages.size) {
                Text(
                    "Показаны первые ${current.pages.size} из ${current.totalPages} страниц — полный файл можно скачать",
                    color = colors.textMuted,
                    fontSize = 9.ssp,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    textAlign = TextAlign.Center
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize().clip(diaryShape(14)),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                itemsIndexed(current.pages) { index, page ->
                    Column(Modifier.fillMaxWidth()) {
                        PdfPageImage(page)
                        Text(
                            "Страница ${index + 1} из ${current.totalPages}",
                            color = colors.textMuted,
                            fontSize = 8.ssp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImagePreviewContent(file: HwFile) {
    val colors = DiaryColors.current
    var attempt by remember { mutableIntStateOf(0) }
    val state = rememberAttachmentImage(file.url, attempt)
    Box(
        Modifier
            .fillMaxSize()
            .clip(diaryShape(16))
            .background(colors.accent.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center
    ) {
        when (state) {
            is AttachmentImageState.Ready -> Image(
                bitmap = state.bitmap.asImageBitmap(),
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            AttachmentImageState.Loading -> CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
            AttachmentImageState.Failed -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_photo),
                    contentDescription = null,
                    tint = colors.accentLight,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text("Не удалось загрузить изображение", color = colors.textMuted, fontSize = 12.ssp)
                Spacer(Modifier.height(10.dp))
                SmallButton(
                    label = "Повторить",
                    icon = R.drawable.ic_refresh,
                    filled = false,
                    onClick = { attempt++ }
                )
            }
        }
    }
}

/**
 * Встроенный просмотрщик вложений: изображения, PDF и офисные документы (Word, презентации,
 * таблицы, текст) открываются прямо в приложении, кнопка «Скачать» остаётся в шапке окна.
 */
@Composable
fun AttachmentPreviewDialog(
    file: HwFile,
    onDismiss: () -> Unit,
    onDownload: (HwFile) -> Unit
) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    val image = isImageAttachment(file)
    val pdf = isPdfAttachment(file)
    val badge = attachmentBadgeLabel(file)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.96f)
                    .clip(diaryShape(26))
                    .background(colors.surface.copy(alpha = 0.98f))
                    .glassSurface(diaryShape(26))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (badge != null) {
                            Text(badge, color = colors.accentLight, fontSize = 9.ssp, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_photo),
                                contentDescription = null,
                                tint = colors.accentLight,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        file.name,
                        color = colors.text,
                        fontSize = 13.ssp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Row(
                        Modifier
                            .clip(diaryShape(14))
                            .background(colors.accent.copy(alpha = 0.14f))
                            .clickable { onDownload(file) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download),
                            contentDescription = "Скачать",
                            tint = colors.accentLight,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Скачать", color = colors.accentLight, fontSize = 10.ssp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.14f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Закрыть",
                            tint = colors.accentLight,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when {
                        image -> ImagePreviewContent(file)
                        pdf -> PdfPreviewContent(context, file)
                        else -> {
                            val officeFormat = officeFormatFor(file)
                            if (officeFormat != null) {
                                OfficePreviewContent(context, file, officeFormat)
                            } else {
                                Text(
                                    "Предпросмотр этого файла недоступен — скачайте его",
                                    color = colors.textMuted,
                                    fontSize = 12.ssp,
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Строка вложения: тап по названию открывает превью (если можно), кнопка справа — скачать. */
@Composable
fun AttachmentPreviewRow(
    file: HwFile,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val colors = DiaryColors.current
    val image = isImageAttachment(file)
    val badge = attachmentBadgeLabel(file)
    val hint = attachmentPreviewHint(file)
    Row(
        modifier
            .fillMaxWidth()
            .clip(diaryShape(if (compact) 11 else 14))
            .background(colors.accent.copy(alpha = 0.10f))
            .clickable(onClick = onOpen)
            .padding(
                start = if (compact) 8.dp else 10.dp,
                end = 4.dp,
                top = if (compact) 5.dp else 7.dp,
                bottom = if (compact) 5.dp else 7.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(if (compact) 28.dp else 32.dp)
                .clip(diaryShape(9))
                .background(colors.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            when {
                image -> Icon(
                    painter = painterResource(R.drawable.ic_photo),
                    contentDescription = "Изображение",
                    tint = colors.accentLight,
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
                badge != null -> Text(
                    badge,
                    color = colors.accentLight,
                    fontSize = 8.ssp,
                    fontWeight = FontWeight.Bold
                )
                else -> Icon(
                    painter = painterResource(R.drawable.ic_attach),
                    contentDescription = "Вложение",
                    tint = colors.accentLight,
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                color = colors.text,
                fontSize = if (compact) 11.ssp else 12.ssp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (hint != null) {
                Text(
                    hint,
                    color = colors.textMuted,
                    fontSize = 8.ssp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(if (compact) 30.dp else 34.dp)
                .clip(CircleShape)
                .background(colors.accent.copy(alpha = 0.14f))
                .clickable(onClick = onDownload),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_download),
                contentDescription = "Скачать ${file.name}",
                tint = colors.accentLight,
                modifier = Modifier.size(if (compact) 15.dp else 17.dp)
            )
        }
    }
}
