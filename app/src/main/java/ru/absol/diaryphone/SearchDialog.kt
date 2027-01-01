package ru.absol.diaryphone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class HomeworkSearchEntry(
    val dayKey: String,
    val dayLabel: String,
    val item: HomeworkItem
)

/**
 * Общий поиск по оценкам и домашним заданиям:
 * предмет, тип работы («контрольная», «сочинение»…), дата, комментарий, текст задания.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchDialog(
    subjects: List<SubjectGrade>,
    allMarks: List<MarkItem>,
    homeworkDays: List<HomeworkDay>,
    homework: List<HomeworkItem>,
    markNotes: Map<String, String> = emptyMap(),
    onMarkClick: (MarkItem) -> Unit,
    onHomeworkClick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DiaryColors.current
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf("all") }
    val focusRequester = remember { FocusRequester() }

    val markPool = remember(allMarks, subjects) {
        (allMarks + subjects.flatMap { it.marks })
            .distinctBy { markSearchId(it) }
            .sortedByDescending { it.timestamp }
    }
    val homeworkPool = remember(homeworkDays, homework) {
        val days = if (homeworkDays.isNotEmpty()) {
            homeworkDays
        } else if (homework.isNotEmpty()) {
            listOf(HomeworkDay(currentTodayKey(), "сегодня", homework))
        } else {
            emptyList()
        }
        days.flatMap { day ->
            day.items.map { item -> HomeworkSearchEntry(day.key, day.label, item) }
        }
    }

    val tokens = remember(query) {
        normalizeSearch(query).trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    }
    val markResults = remember(markPool, tokens) {
        if (tokens.isEmpty()) emptyList() else markPool.filter { markMatches(it, tokens) }.take(150)
    }
    val homeworkResults = remember(homeworkPool, tokens) {
        if (tokens.isEmpty()) emptyList() else homeworkPool.filter { homeworkMatches(it, tokens) }.take(150)
    }

    LaunchedEffect(Unit) {
        try {
            kotlinx.coroutines.delay(150)
            focusRequester.requestFocus()
        } catch (e: Exception) {
            // Фокус не критичен.
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(diaryShape(26))
                .background(colors.surface.copy(alpha = 0.98f))
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Поиск",
                    color = colors.text,
                    fontSize = 19.ssp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.14f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "×",
                        color = colors.text,
                        fontSize = 19.ssp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "Оценки и ДЗ: предмет, тип работы, дата, комментарий",
                color = colors.textMuted,
                fontSize = 10.ssp
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                placeholder = {
                    Text(
                        "Например: контрольная или 9 дек",
                        fontSize = 12.ssp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = colors.accentLight,
                        modifier = Modifier.size(19.dp)
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { query = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "×",
                                color = colors.textMuted,
                                fontSize = 17.ssp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else null,
                singleLine = true,
                shape = diaryShape(16)
            )

            if (tokens.isEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Быстрый поиск", color = colors.textMuted, fontSize = 11.ssp)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Контрольная", "Тест", "Зачёт", "Сочинение", "Опрос", "Неявка").forEach { label ->
                        SearchQuickChip(label) { query = label }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Можно вводить несколько слов: «математика 5», «сочинение ноябрь», «контрольная физика».",
                    color = colors.textMuted,
                    fontSize = 10.ssp
                )
            } else {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SearchScopeChip(
                        label = "Всё (${markResults.size + homeworkResults.size})",
                        selected = scope == "all"
                    ) { scope = "all" }
                    SearchScopeChip(
                        label = "Оценки (${markResults.size})",
                        selected = scope == "marks"
                    ) { scope = "marks" }
                    SearchScopeChip(
                        label = "ДЗ (${homeworkResults.size})",
                        selected = scope == "homework"
                    ) { scope = "homework" }
                }
                Spacer(Modifier.height(8.dp))

                val showMarks = scope != "homework" && markResults.isNotEmpty()
                val showHomework = scope != "marks" && homeworkResults.isNotEmpty()
                if (!showMarks && !showHomework) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(diaryShape(16))
                            .background(colors.accent.copy(alpha = 0.08f))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Ничего не найдено",
                            color = colors.text,
                            fontSize = 13.ssp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "Попробуйте другое слово: предмет, «контрольная», дату или комментарий",
                            color = colors.textMuted,
                            fontSize = 10.ssp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 430.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showMarks) {
                            item(key = "section_marks") {
                                Text(
                                    "Оценки · ${markResults.size}",
                                    color = colors.accentLight,
                                    fontSize = 11.ssp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            items(markResults, key = { "mark_" + markSearchId(it) }) { mark ->
                                SearchMarkRow(
                                    mark = mark,
                                    hasNote = !markNotes[markKey(mark)].isNullOrBlank(),
                                    onClick = { onMarkClick(mark) }
                                )
                            }
                        }
                        if (showHomework) {
                            item(key = "section_homework") {
                                Text(
                                    "Домашнее задание · ${homeworkResults.size}",
                                    color = colors.accentLight,
                                    fontSize = 11.ssp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(
                                        start = 4.dp,
                                        end = 4.dp,
                                        top = if (showMarks) 6.dp else 2.dp,
                                        bottom = 2.dp
                                    )
                                )
                            }
                            items(
                                homeworkResults,
                                key = {
                                    "hw_" + it.dayKey + "|" + it.item.subject + "|" +
                                        it.item.id + "|" + it.item.task
                                }
                            ) { entry ->
                                SearchHomeworkRow(entry, onClick = { onHomeworkClick(entry.dayKey) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchQuickChip(label: String, onClick: () -> Unit) {
    val colors = DiaryColors.current
    Box(
        Modifier
            .clip(diaryShape(16))
            .background(colors.accent.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = colors.text,
            fontSize = 11.ssp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun SearchScopeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = DiaryColors.current
    Box(
        Modifier
            .glassSurface(diaryShape(16), selected)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (selected) colors.onAccent else colors.textMuted,
            fontSize = 11.ssp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun SearchMarkRow(mark: MarkItem, hasNote: Boolean, onClick: () -> Unit) {
    val colors = DiaryColors.current
    GlassCard(
        shape = diaryShape(18),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MarkBadge(mark, size = 36.dp, hasNote = hasNote)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    mark.subject,
                    color = colors.text,
                    fontSize = 13.ssp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val detail = buildString {
                    val title = mark.title.ifBlank {
                        if (mark.counted) "Оценка" else if (mark.isTardy) "Опоздание" else "Неявка"
                    }
                    append(title)
                    if (mark.comment.isNotBlank() && mark.comment != mark.title) {
                        append(" · ")
                        append(mark.comment)
                    }
                    if (mark.previous != null) {
                        append(" · было ")
                        append(mark.previous)
                    }
                }
                Text(
                    detail,
                    color = colors.textMuted,
                    fontSize = 10.ssp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                mark.date.ifBlank { "—" },
                color = colors.accentLight,
                fontSize = 10.ssp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SearchHomeworkRow(entry: HomeworkSearchEntry, onClick: () -> Unit) {
    val colors = DiaryColors.current
    val control = remember(entry.item.task) { detectControlWork(entry.item.task) }
    val dateLabel = remember(entry.dayKey, entry.dayLabel) {
        searchDayLong(entry.dayKey).ifBlank { entry.dayLabel }
    }
    GlassCard(
        shape = diaryShape(18),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        if (control != null) R.drawable.ic_bell else R.drawable.ic_homework
                    ),
                    contentDescription = null,
                    tint = if (control != null) colors.yellow else colors.accentLight,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.item.subject,
                        color = colors.text,
                        fontSize = 13.ssp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (control != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            control,
                            color = colors.yellow,
                            fontSize = 8.ssp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    entry.item.task,
                    color = colors.textMuted,
                    fontSize = 11.ssp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                val extra = buildString {
                    if (dateLabel.isNotBlank()) append(dateLabel)
                    if (entry.item.files.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append("файлов: ${entry.item.files.size}")
                    }
                }
                if (extra.isNotBlank()) {
                    Text(
                        extra,
                        color = colors.accentLight,
                        fontSize = 9.ssp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun normalizeSearch(text: String): String =
    text.lowercase(Locale.ROOT).replace("ё", "е")

private fun markSearchId(mark: MarkItem): String =
    "${mark.subject}|${mark.value}|${mark.timestamp}|${mark.date}|${mark.title}|" +
        "${mark.previous}|${mark.comment}|${mark.counted}"

private val monthsNominative = listOf(
    "январь", "февраль", "март", "апрель", "май", "июнь",
    "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"
)

private fun monthNameForDay(dayKey: String): String {
    return try {
        val date = SimpleDateFormat("yyyyMMdd", Locale.ROOT).apply { isLenient = false }.parse(dayKey)
            ?: return ""
        val calendar = Calendar.getInstance().apply { time = date }
        monthsNominative[calendar.get(Calendar.MONTH)]
    } catch (e: Exception) {
        ""
    }
}

private fun searchDayLong(dayKey: String): String {
    if (dayKey.isBlank()) return ""
    return try {
        val format = SimpleDateFormat("yyyyMMdd", Locale.ROOT).apply { isLenient = false }
        val date = format.parse(dayKey) ?: return ""
        val text = SimpleDateFormat("d MMMM yyyy, EEEE", Locale("ru")).format(date)
        text.replaceFirstChar { it.uppercase() }
    } catch (e: Exception) {
        ""
    }
}

private fun markHaystack(mark: MarkItem): String {
    val longDate = if (mark.timestamp > 0L) {
        try {
            val text = SimpleDateFormat("d MMMM yyyy, EEEE", Locale("ru")).format(Date(mark.timestamp))
            val calendar = Calendar.getInstance().apply { timeInMillis = mark.timestamp }
            val month = monthsNominative[calendar.get(Calendar.MONTH)]
            text + " " + month + " " + SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date(mark.timestamp))
        } catch (e: Exception) {
            ""
        }
    } else ""
    val synonyms = buildList {
        when (mark.numericValue) {
            5 -> add("пятёрка пятерка отлично")
            4 -> add("четвёрка четверка хорошо")
            3 -> add("тройка удовлетворительно")
            2 -> add("двойка неудовлетворительно")
        }
        if (!mark.counted) {
            if (mark.isTardy) add("опоздание оп")
            else if (mark.isAbsence) add("неявка пропуск н")
            else add("отметка")
        } else {
            add("оценка")
        }
    }.joinToString(" ")
    return listOf(
        mark.subject,
        mark.value,
        mark.title,
        mark.comment,
        mark.date,
        longDate,
        mark.previous?.toString().orEmpty(),
        synonyms
    ).joinToString(" ")
}

private fun homeworkHaystack(entry: HomeworkSearchEntry): String {
    val item = entry.item
    val longDate = searchDayLong(entry.dayKey)
    val month = monthNameForDay(entry.dayKey)
    val weekday = weekdayShort(entry.dayKey)
    val control = detectControlWork(item.task).orEmpty()
    val files = item.files.joinToString(" ") { it.name }
    return listOf(
        item.subject,
        item.task,
        entry.dayLabel,
        longDate,
        month,
        weekday,
        entry.dayKey,
        control,
        files,
        item.due,
        "дз домашнее задание"
    ).joinToString(" ")
}

private fun tokensMatch(haystack: String, tokens: List<String>): Boolean {
    val normalized = normalizeSearch(haystack)
    return tokens.all { normalized.contains(it) }
}

private fun markMatches(mark: MarkItem, tokens: List<String>): Boolean =
    tokensMatch(markHaystack(mark), tokens)

private fun homeworkMatches(entry: HomeworkSearchEntry, tokens: List<String>): Boolean =
    tokensMatch(homeworkHaystack(entry), tokens)
