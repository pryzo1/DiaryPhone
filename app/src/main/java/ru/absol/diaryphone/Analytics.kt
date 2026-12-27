package ru.absol.diaryphone

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

/** Средний балл за неделю для графика динамики. */
data class WeekAverage(
    val label: String,
    val average: Float,
    val count: Int
)

/** Сводка по итоговому периоду (четверть/триместр/год). */
data class PeriodStat(
    val period: String,
    val average: Float,
    val count: Int
)

/** Изменение итоговой оценки по предмету между двумя последними заполненными периодами. */
data class SubjectPeriodChange(
    val subject: String,
    val fromPeriod: String,
    val fromValue: Int,
    val toPeriod: String,
    val toValue: Int,
    val delta: Int
)

/** Совет, что нужно получить для выхода на целевую итоговую оценку. */
data class TargetAdvice(
    val target: Int,
    val text: String
)

private fun weekStart(timestamp: Long): Calendar {
    val calendar = Calendar.getInstance().apply {
        timeInMillis = timestamp
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        // Calendar.DAY_OF_WEEK: 1 = воскресенье, 2 = понедельник.
        val diff = (get(Calendar.DAY_OF_WEEK) + 5) % 7
        add(Calendar.DAY_OF_YEAR, -diff)
    }
    return calendar
}

/** Средний балл по неделям (от старых к новым), только недели с оценками. */
fun weeklyAverages(marks: List<MarkItem>, maxWeeks: Int = 8): List<WeekAverage> {
    val grouped = LinkedHashMap<Long, MutableList<Int>>()
    marks.forEach { mark ->
        val value = mark.numericValue ?: return@forEach
        if (mark.timestamp <= 0L) return@forEach
        val start = weekStart(mark.timestamp).timeInMillis
        grouped.getOrPut(start) { mutableListOf() }.add(value)
    }
    if (grouped.isEmpty()) return emptyList()
    val labelFormat = SimpleDateFormat("d MMM", Locale("ru"))
    return grouped.entries
        .sortedBy { it.key }
        .takeLast(maxWeeks)
        .map { (week, values) ->
            WeekAverage(
                label = labelFormat.format(Date(week)),
                average = values.average().toFloat(),
                count = values.size
            )
        }
}

/** Средние итоговых оценок по периодам. */
fun periodStats(finalSubjects: List<FinalSubject>): List<PeriodStat> {
    val valuesByPeriod = LinkedHashMap<String, MutableList<Int>>()
    finalSubjects.forEach { subject ->
        subject.marks.forEach { mark ->
            val value = mark.value.trim().toIntOrNull() ?: return@forEach
            val period = mark.period.ifBlank { "Итог" }
            valuesByPeriod.getOrPut(period) { mutableListOf() }.add(value)
        }
    }
    return valuesByPeriod.map { (period, values) ->
        PeriodStat(period, values.average().toFloat(), values.size)
    }
}

/** Изменения итоговых по предметам между двумя последними заполненными периодами. */
fun subjectPeriodChanges(finalSubjects: List<FinalSubject>): List<SubjectPeriodChange> {
    val changes = mutableListOf<SubjectPeriodChange>()
    finalSubjects.forEach { subject ->
        val filled = subject.marks.mapNotNull { mark ->
            val value = mark.value.trim().toIntOrNull() ?: return@mapNotNull null
            (mark.period.ifBlank { "Итог" }) to value
        }
        if (filled.size >= 2) {
            val from = filled[filled.size - 2]
            val to = filled[filled.size - 1]
            changes.add(
                SubjectPeriodChange(
                    subject = subject.subject,
                    fromPeriod = from.first,
                    fromValue = from.second,
                    toPeriod = to.first,
                    toValue = to.second,
                    delta = to.second - from.second
                )
            )
        }
    }
    return changes
}

/** Прогноз итоговой оценки по текущему среднему баллу. */
fun forecastFinal(average: Float): Int = when {
    average >= 4.5f -> 5
    average >= 3.5f -> 4
    average >= 2.5f -> 3
    else -> 2
}

private fun thresholdFor(target: Int): Float = when (target) {
    5 -> 4.5f
    4 -> 3.5f
    3 -> 2.5f
    else -> 1.5f
}

private fun fivesWord(count: Int): String {
    val mod100 = count % 100
    val mod10 = count % 10
    return when {
        mod100 in 11..14 -> "пятёрок"
        mod10 == 1 -> "пятёрка"
        mod10 in 2..4 -> "пятёрки"
        else -> "пятёрок"
    }
}

/**
 * Сколько и каких оценок нужно, чтобы вышла целевая итоговая оценка.
 * Если цель уже достигнута — возвращает null (подсказка не показывается).
 */
fun adviceFor(subject: SubjectGrade, target: Int): TargetAdvice? {
    if (subject.grades.isEmpty()) return null
    val values = subject.grades
    val count = values.size
    val sum = values.sum()
    val current = sum.toFloat() / count
    val threshold = thresholdFor(target)

    // Цель уже выполнена — подсказываем, какая оценка нужна, чтобы её не испортить.
    if (current >= threshold) {
        val neededToKeep = ceil(threshold * (count + 1) - sum).toInt()
        val text = if (neededToKeep <= 1) {
            "уже выходит $target · следующая — любая"
        } else {
            "уже выходит $target · следующая не ниже $neededToKeep"
        }
        return TargetAdvice(target, text)
    }

    // Хватит ли одной следующей оценки (не выше 5)?
    val neededNext = ceil(threshold * (count + 1) - sum).toInt()
    if (neededNext <= 5) {
        val text = if (neededNext <= 2) {
            "нужна оценка не ниже $neededNext"
        } else {
            "нужна оценка $neededNext"
        }
        return TargetAdvice(target, text)
    }

    // Одной оценки не хватит — считаем, сколько ещё пятёрок нужно.
    val need = ceil((threshold * count - sum) / (5f - threshold)).toInt().coerceAtLeast(1)
    return TargetAdvice(target, "нужно ещё $need ${fivesWord(need)}")
}

private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
    return text.substring(0, end) + "…"
}

/**
 * Формирует PDF со всеми оценками по предметам и средними баллами.
 * Оценки рисуются цветными значками, как в приложении: 5 — зелёный,
 * 4 — жёлтый, 2–3 — красный; список оценок не обрезается.
 * Файл сохраняется в cache/exports и доступен для отправки через FileProvider.
 */
fun exportGradesPdf(
    context: Context,
    subjects: List<SubjectGrade>
): File {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.ROOT).format(Date())
    val file = File(dir, "Dnevnik_ocenki_$stamp.pdf")

    val document = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val margin = 36f

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(26, 26, 26)
        textSize = 22f
        isFakeBoldText = true
    }
    val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(95, 95, 110)
        textSize = 11f
    }
    val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(108, 76, 241)
        textSize = 10f
        isFakeBoldText = true
    }
    val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(30, 30, 38)
        textSize = 10.5f
    }
    val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(120, 120, 132)
        textSize = 10f
    }
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(226, 226, 234)
        strokeWidth = 0.7f
    }
    val badgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    // Цвета оценок как в приложении (светлая основа — тёмные насыщенные оттенки).
    val colorFive = AndroidColor.rgb(18, 138, 90)
    val colorFour = AndroidColor.rgb(178, 106, 0)
    val colorLow = AndroidColor.rgb(201, 49, 78)
    val colorOther = AndroidColor.rgb(138, 143, 152)
    fun gradeColor(value: String): Int? = when (value.trim().toIntOrNull()) {
        null -> null
        in 5..Int.MAX_VALUE -> colorFive
        4 -> colorFour
        else -> colorLow
    }

    val subjectX = margin
    val avgX = 255f
    val marksX = 330f
    val marksMaxX = pageWidth - margin
    val badgeRadius = 7.5f
    val badgeStep = 18f
    val lineStep = 18f

    val columns = listOf(
        "Предмет" to subjectX,
        "Средний" to avgX,
        "Оценки" to marksX
    )

    fun drawTableHeader(canvas: Canvas, y: Float): Float {
        columns.forEach { (title, x) ->
            canvas.drawText(title, x, y, headerPaint)
        }
        canvas.drawLine(margin, y + 6f, pageWidth - margin, y + 6f, linePaint)
        return y + 20f
    }

    var pageNumber = 1
    var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas
    var y = 50f
    canvas.drawText("Оценки", margin, y, titlePaint)
    y += 18f
    val dateLabel = SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date())
    val avg = averageGrade(subjects)
    val subtitle = "$dateLabel · средний балл $avg · предметов: ${subjects.size}"
    canvas.drawText(subtitle, margin, y, subtitlePaint)
    y += 24f
    y = drawTableHeader(canvas, y)

    val sorted = subjects.sortedWith(compareByDescending<SubjectGrade> { it.average }.thenBy { it.subject })
    sorted.forEach { subject ->
        val avgText = if (subject.average > 0f) String.format(Locale("ru"), "%.2f", subject.average) else "—"
        val markValues = (if (subject.marks.isNotEmpty()) {
            subject.marks.map { it.value.trim() }
        } else {
            subject.grades.map { it.toString() }
        }).filter { it.isNotBlank() }

        // Раскладываем все оценки по строкам, чтобы ни одна не потерялась.
        val markLines = mutableListOf<MutableList<String>>()
        if (markValues.isEmpty()) {
            markLines.add(mutableListOf())
        } else {
            var current = mutableListOf<String>()
            var usedWidth = 0f
            val maxLineWidth = marksMaxX - marksX
            markValues.forEach { value ->
                if (current.isNotEmpty() && usedWidth + badgeStep > maxLineWidth) {
                    markLines.add(current)
                    current = mutableListOf()
                    usedWidth = 0f
                }
                current.add(value)
                usedWidth += badgeStep
            }
            if (current.isNotEmpty()) markLines.add(current)
        }
        val lineCount = markLines.size.coerceAtLeast(1)
        val rowAdvance = 28f + (lineCount - 1) * lineStep

        if (y + rowAdvance > pageHeight - 40f) {
            canvas.drawText("Страница $pageNumber", margin, pageHeight - 24f, mutedPaint)
            document.finishPage(page)
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = 50f
            canvas.drawText("Оценки (продолжение)", margin, y, titlePaint)
            y += 22f
            y = drawTableHeader(canvas, y)
        }

        canvas.drawText(ellipsize(subject.subject, cellPaint, 205f), subjectX, y, cellPaint)
        canvas.drawText(avgText, avgX, y, cellPaint)

        if (markValues.isEmpty()) {
            canvas.drawText("—", marksX, y, cellPaint)
        } else {
            markLines.forEachIndexed { lineIndex, line ->
                line.forEachIndexed { markIndex, value ->
                    val cx = marksX + badgeRadius + markIndex * badgeStep
                    val cy = y - 3.5f + lineIndex * lineStep
                    val color = gradeColor(value)
                    badgeFillPaint.color = color ?: colorOther
                    canvas.drawCircle(cx, cy, badgeRadius, badgeFillPaint)
                    badgeTextPaint.textSize = if (value.length > 1) 7f else 10f
                    val baseline = cy - (badgeTextPaint.ascent() + badgeTextPaint.descent()) / 2f
                    canvas.drawText(value, cx, baseline, badgeTextPaint)
                }
            }
        }
        canvas.drawLine(margin, y + rowAdvance - 18f, pageWidth - margin, y + rowAdvance - 18f, linePaint)
        y += rowAdvance
    }

    if (sorted.isEmpty()) {
        canvas.drawText("Оценок пока нет", margin, y, mutedPaint)
    }

    document.finishPage(page)
    file.outputStream().use { out -> document.writeTo(out) }
    document.close()
    return file
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun saveToDownloadsModern(context: Context, source: File, name: String) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("Не удалось создать файл в «Загрузках»")
    try {
        val out = resolver.openOutputStream(uri)
            ?: throw IllegalStateException("Не удалось записать файл")
        out.use { stream -> source.inputStream().use { it.copyTo(stream) } }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}

/**
 * Сохраняет PDF с оценками в общую папку «Загрузки» (без диалога «Поделиться»).
 * Возвращает имя сохранённого файла.
 */
fun saveGradesPdf(
    context: Context,
    subjects: List<SubjectGrade>
): String {
    val cacheFile = exportGradesPdf(context, subjects)
    val name = cacheFile.name
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveToDownloadsModern(context, cacheFile, name)
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, name)
            cacheFile.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
    } finally {
        cacheFile.delete()
    }
    return name
}


