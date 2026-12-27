package ru.absol.diaryphone

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class Lesson(
    val start: String,
    val end: String,
    val subject: String,
    val room: String,
    val grade: Int?,
    val teacher: String
)

data class SubjectGrade(
    val subject: String,
    val emoji: String,
    val average: Float,
    val grades: List<Int>,
    /** Те же оценки, но с точной датой и комментарием — для всплывающего окна. */
    val marks: List<MarkItem> = emptyList()
)

/** Прикреплённый к уроку/заданию файл. */
data class HwFile(
    val name: String,
    val url: String,
    /** id задания, к которому относится файл (0 — ко всему уроку). */
    val homeworkId: Int = 0
)

data class HomeworkItem(
    val subject: String,
    val task: String,
    val due: String,
    val done: Boolean,
    val id: Int = 0,
    val files: List<HwFile> = emptyList()
)

/** Домашние задания одного дня недели. */
data class HomeworkDay(
    val key: String,
    val label: String,
    val items: List<HomeworkItem>
)

/** Одна выставленная оценка или отметка (неявка, опоздание и т.п.) с датой. */
data class MarkItem(
    val subject: String,
    /** Числовая оценка строкой («5») или буквенный код отметки («н», «ОП»). */
    val value: String,
    val date: String,
    val timestamp: Long,
    val title: String,
    val previous: Int? = null,
    val comment: String = "",
    /** true — оценка идёт в средний балл; false — неявка/опоздание и т.п. */
    val counted: Boolean = true
)

/** Числовое значение оценки или null для неявки/опоздания. */
val MarkItem.numericValue: Int?
    get() = if (counted) value.trim().toIntOrNull() else null

/** Опоздание (не идёт в средний балл). */
val MarkItem.isTardy: Boolean
    get() = !counted && (
        value.trim().equals("оп", ignoreCase = true) ||
            title.contains("опозд", ignoreCase = true)
        )

/** Неявка/пропуск (не идёт в средний балл). */
val MarkItem.isAbsence: Boolean
    get() = !counted && (
        value.trim().lowercase(Locale.ROOT) in setOf("н", "нб", "н/у", "н/а") ||
            title.contains("неяв", ignoreCase = true) ||
            title.contains("пропуск", ignoreCase = true)
        )

/** Итоговая оценка за период (I, II, Годовая, Итоговая). */
data class FinalMark(
    val period: String,
    val value: String,
    val comment: String = ""
)

data class FinalSubject(
    val subject: String,
    val marks: List<FinalMark>
)

/** Участник переписки (отправитель или получатель). */
data class MessageUser(
    val id: String,
    val name: String,
    val info: String = ""
)

data class MessageItem(
    val id: String,
    val subject: String,
    val preview: String,
    val dateLabel: String,
    val timestamp: Long = 0L,
    val from: MessageUser? = null,
    val to: List<MessageUser> = emptyList(),
    val unread: Boolean = false,
    val hasFiles: Boolean = false
)

data class MessageDetail(
    val id: String,
    val subject: String,
    val text: String,
    val dateLabel: String,
    val from: MessageUser? = null,
    val to: List<MessageUser> = emptyList(),
    val files: List<HwFile> = emptyList()
)

/** Группа получателей для нового сообщения. */
data class RecipientGroup(
    val key: String,
    val title: String,
    val users: List<MessageUser>
)

/** Группа последних отметок по предмету — как на сайте. */
data class MarkGroup(val subject: String, val marks: List<MarkItem>)

/** Ключ для сопоставления одной и той же оценки из getmarks и ленты обновлений. */
fun markKey(mark: MarkItem): String {
    val day = mark.date.ifBlank { (mark.timestamp / 86_400_000L).toString() }
    return "${mark.subject}|${mark.value}|$day"
}

/**
 * Объединяет оценки из getmarks и ленту обновлений: добавляет тип работы,
 * комментарий и признак исправления, но сохраняет точную дату из getmarks.
 */
fun mergeMarks(base: List<MarkItem>, updates: List<MarkItem>): List<MarkItem> {
    val merged = LinkedHashMap<String, MarkItem>()
    base.forEach { mark -> merged[markKey(mark)] = mark }
    updates.forEach { update ->
        val key = markKey(update)
        val existing = merged[key]
        if (existing == null) {
            merged[key] = update
            return@forEach
        }
        val updateTitle = update.title.takeIf { it.isNotBlank() && it != "Оценка" }
        val newTitle = updateTitle?.takeIf { it != existing.title } ?: existing.title
        val parts = listOf(
            existing.title.takeIf { it != "Оценка" },
            existing.comment,
            update.comment,
            updateTitle?.takeIf { it != newTitle }
        ).filterNotNull()
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "null" && it != newTitle }
            .distinct()
        merged[key] = existing.copy(
            date = existing.date.ifBlank { update.date },
            timestamp = if (existing.timestamp > 0L) existing.timestamp else update.timestamp,
            title = newTitle,
            previous = existing.previous ?: update.previous,
            comment = parts.joinToString(" · ")
        )
    }
    return merged.values.sortedByDescending { it.timestamp }
}

/** Последние N предметов, у каждого — одна свежая отметка. */
fun List<MarkItem>.recentGroups(limit: Int = 3): List<MarkGroup> {
    val sorted = sortedByDescending { it.timestamp }
    return sorted
        .groupBy { it.subject }
        .entries
        .take(limit)
        .map { (subject, marks) -> MarkGroup(subject, marks.take(1)) }
}

/** Пн–Сб текущей недели: ключ даты (yyyyMMdd) + короткое название. */
fun currentWeekDays(): List<Pair<String, String>> {
    val format = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
    val monday = Calendar.getInstance().apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
    }
    return (0..5).map { index ->
        val day = monday.clone() as Calendar
        day.add(Calendar.DAY_OF_YEAR, index)
        format.format(day.time) to DemoData.weekDays[index]
    }
}

/** Короткое название дня недели по ключу даты: Пн, Вт, … Сб. */
fun weekdayShort(key: String): String = try {
    val date = SimpleDateFormat("yyyyMMdd", Locale.ROOT).parse(key)!!
    SimpleDateFormat("EE", Locale("ru"))
        .format(date)
        .replaceFirstChar { it.uppercase() }
        .replace(".", "")
} catch (e: Exception) {
    key.takeLast(2)
}

/** Все учебные дни (Пн–Сб) в диапазоне дат включительно. */
fun schoolDaysBetween(startKey: String, endKey: String): List<String> {
    if (startKey.isBlank() || endKey.isBlank()) return emptyList()
    val format = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
    val start = try { format.parse(startKey) } catch (e: Exception) { null } ?: return emptyList()
    val end = try { format.parse(endKey) } catch (e: Exception) { null } ?: return emptyList()
    val calendar = Calendar.getInstance().apply { time = start }
    val result = mutableListOf<String>()
    while (!calendar.time.after(end)) {
        if (calendar.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY) {
            result.add(format.format(calendar.time))
        }
        calendar.add(Calendar.DAY_OF_YEAR, 1)
    }
    return result
}

object DemoData {
    val lessons = listOf(
        Lesson("08:30", "09:15", "Математика", "204", 5, "Иванова И.С."),
        Lesson("09:25", "10:10", "Русский язык", "118", 4, "Петрова А.В."),
        Lesson("10:20", "11:05", "Физика", "305", 5, "Соколов Д.П."),
        Lesson("11:25", "12:10", "Информатика", "210", null, "Кузнецов М.А."),
        Lesson("12:20", "13:05", "История", "102", 5, "Орлова Е.Н.")
    )

    val grades = listOf(
        SubjectGrade("Математика", "М", 4.7f, listOf(5, 5, 4, 5, 4)),
        SubjectGrade("Русский язык", "РУ", 4.3f, listOf(4, 5, 4, 4)),
        SubjectGrade("Физика", "Ф", 4.8f, listOf(5, 5, 5, 4)),
        SubjectGrade("Информатика", "И", 5.0f, listOf(5, 5, 5, 5)),
        SubjectGrade("История", "ИС", 4.5f, listOf(4, 5, 5, 4)),
        SubjectGrade("Английский", "АН", 4.6f, listOf(5, 4, 5, 4)),
        SubjectGrade("Химия", "Х", 4.2f, listOf(4, 4, 5, 4))
    )

    val homework = listOf(
        HomeworkItem("Математика", "Задачи 14.1–14.4", "завтра", true),
        HomeworkItem("Русский язык", "Сочинение по тексту", "завтра", false),
        HomeworkItem("Физика", "Лабораторная №7", "пн", false),
        HomeworkItem("Английский", "Unit 5, упр. 3", "пт", true)
    )

    val weekDays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб")

    /** Демо-расписание: у каждого дня свой набор уроков. */
    val schedule: List<ElJurApi.DaySchedule> by lazy { buildDemoSchedule() }

    /** Демо-ДЗ по дням недели. */
    val homeworkDays: List<HomeworkDay> by lazy { buildDemoHomework() }

    /** Демо «последние оценки». */
    val recentMarks: List<MarkItem> by lazy { buildDemoMarks() }
}

private fun buildDemoSchedule(): List<ElJurApi.DaySchedule> {
    val times = listOf(
        "08:30" to "09:15",
        "09:25" to "10:10",
        "10:20" to "11:05",
        "11:25" to "12:10",
        "12:20" to "13:05"
    )
    val rooms = listOf("204", "118", "305", "210", "102")
    val teachers = listOf(
        "Иванова И.С.", "Петрова А.В.", "Соколов Д.П.",
        "Кузнецов М.А.", "Орлова Е.Н."
    )
    val subjectsByDay = listOf(
        listOf("Математика", "Русский язык", "Физика", "Информатика", "История"),
        listOf("Литература", "Математика", "Химия", "Английский", "Физкультура"),
        listOf("Геометрия", "Русский язык", "Биология", "Информатика"),
        listOf("Математика", "История", "Физика", "Английский", "Обществознание"),
        listOf("Литература", "Химия", "География", "Физкультура"),
        listOf("Математика", "Английский")
    )

    return currentWeekDays().mapIndexed { dayIndex, (key, label) ->
        val subjects = subjectsByDay[dayIndex]
        ElJurApi.DaySchedule(
            key = key,
            title = label,
            label = label,
            lessons = subjects.mapIndexed { lessonIndex, subject ->
                Lesson(
                    start = times[lessonIndex].first,
                    end = times[lessonIndex].second,
                    subject = subject,
                    room = rooms[lessonIndex],
                    grade = null,
                    teacher = teachers[lessonIndex]
                )
            }
        )
    }
}

private fun buildDemoHomework(): List<HomeworkDay> {
    val tasksByDay = listOf(
        listOf("Математика" to "Задачи 14.1–14.4", "Русский язык" to "Сочинение по тексту"),
        listOf("Физика" to "Лабораторная №7"),
        listOf("Информатика" to "Работа с таблицами", "Английский" to "Unit 5, упр. 3"),
        listOf("История" to "Параграф 12, конспект"),
        listOf("Химия" to "Реакции, стр. 88"),
        emptyList()
    )
    return currentWeekDays().mapIndexed { index, (key, label) ->
        HomeworkDay(
            key = key,
            label = label,
            items = tasksByDay[index].mapIndexed { taskIndex, (subject, task) ->
                HomeworkItem(subject, task, label, taskIndex == 0 && index == 2)
            }
        )
    }
}

private fun buildDemoMarks(): List<MarkItem> {
    val samples = listOf(
        "Математика" to "5", "Русский язык" to "4", "Физика" to "5",
        "Информатика" to "5", "История" to "4", "Английский" to "5",
        "Химия" to "4", "Математика" to "5", "Русский язык" to "5",
        "Физика" to "4", "Информатика" to "5", "История" to "5"
    )
    val dateFormat = SimpleDateFormat("d MMM", Locale("ru"))
    val marks = samples.mapIndexed { index, (subject, value) ->
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -index) }
        val title = when (index % 3) {
            0 -> "Контрольная"
            1 -> "Опрос"
            else -> "Домашняя работа"
        }
        MarkItem(
            subject = subject,
            value = value,
            date = dateFormat.format(calendar.time),
            timestamp = calendar.timeInMillis,
            title = title,
            previous = if (index == 1 || index == 4) value.toInt() - 1 else null
        )
    }.toMutableList()
    // Демо-отметки без оценки: неявка и опоздание.
    val passDay = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -2) }
    marks.add(
        MarkItem(
            subject = "Физика",
            value = "ОП",
            date = dateFormat.format(passDay.time),
            timestamp = passDay.timeInMillis,
            title = "Опоздание: 5 мин.",
            counted = false
        )
    )
    val absentDay = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -4) }
    marks.add(
        MarkItem(
            subject = "Английский",
            value = "н",
            date = dateFormat.format(absentDay.time),
            timestamp = absentDay.timeInMillis,
            title = "Неявка",
            counted = false
        )
    )
    return marks
}

fun todayTitle(): String {
    val format = SimpleDateFormat("EEEE, d MMMM", Locale("ru"))
    return format.format(Calendar.getInstance().time).replaceFirstChar { it.uppercase() }
}

fun dayProgress(): Float {
    val calendar = Calendar.getInstance()
    val minutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    return (minutes / 1440f).coerceIn(0.02f, 1f)
}

fun currentLessonIndex(lessons: List<Lesson> = DemoData.lessons): Int {
    val calendar = Calendar.getInstance()
    val now = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    lessons.forEachIndexed { index, lesson ->
        val end = try {
            lesson.end.split(":").let { it[0].toInt() * 60 + it[1].toInt() }
        } catch (e: Exception) {
            return@forEachIndexed
        }
        if (now < end) return index
    }
    return -1
}

fun averageGrade(subjects: List<SubjectGrade> = DemoData.grades): String {
    val all = subjects.flatMap { it.grades }
    return if (all.isEmpty()) "—" else String.format(Locale("ru"), "%.1f", all.average())
}
