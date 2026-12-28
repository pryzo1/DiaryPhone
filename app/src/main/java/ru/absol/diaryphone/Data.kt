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

    /** Базовые списки оценок по предметам: из них собираются и отметки с датами, и средние. */
    val baseGrades = listOf(
        Triple("Математика", "М", listOf(5, 5, 4, 5, 4)),
        Triple("Русский язык", "РУ", listOf(4, 5, 4, 4)),
        Triple("Физика", "Ф", listOf(5, 5, 5, 4)),
        Triple("Информатика", "И", listOf(5, 5, 5, 5)),
        Triple("История", "ИС", listOf(4, 5, 5, 4)),
        Triple("Английский", "АН", listOf(5, 4, 5, 4)),
        Triple("Химия", "Х", listOf(4, 4, 5, 4))
    )

    val weekDays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб")

    /** Демо-расписание: у каждого дня свой набор уроков. */
    val schedule: List<ElJurApi.DaySchedule> by lazy { buildDemoSchedule() }

    /** Демо-ДЗ по дням недели. */
    val homeworkDays: List<HomeworkDay> by lazy { buildDemoHomework() }

    /** Демо-ДЗ общим списком (на случай, если дней нет). */
    val homework: List<HomeworkItem> by lazy { homeworkDays.flatMap { it.items } }

    /** Демо-отметки: все оценки с датами, типами работ и исправлениями (от новых к старым). */
    val recentMarks: List<MarkItem> by lazy { buildDemoMarks() }

    /** Демо-предметы: средний балл считается по тем же отметкам, что видны в окне предмета. */
    val grades: List<SubjectGrade> by lazy {
        val bySubject = recentMarks.groupBy { it.subject }
        baseGrades.map { (subject, emoji, values) ->
            val marks = bySubject[subject].orEmpty().sortedByDescending { it.timestamp }
            val numeric = marks.mapNotNull { it.numericValue }
            SubjectGrade(
                subject = subject,
                emoji = emoji,
                average = if (numeric.isEmpty()) 0f else numeric.average().toFloat(),
                grades = values,
                marks = marks
            )
        }
    }

    /** Демо-лента «последних оценок». */
    val updates: List<MarkItem> by lazy { recentMarks.take(14) }

    /** Демо-итоговые оценки по периодам. */
    val finalSubjects: List<FinalSubject> by lazy {
        listOf(
            FinalSubject("Математика", listOf(FinalMark("I триместр", "5"), FinalMark("II триместр", "5"), FinalMark("Годовая", "5"))),
            FinalSubject("Русский язык", listOf(FinalMark("I триместр", "4"), FinalMark("II триместр", "4"), FinalMark("Годовая", "4"))),
            FinalSubject("Физика", listOf(FinalMark("I триместр", "5"), FinalMark("II триместр", "5"), FinalMark("Годовая", "5"))),
            FinalSubject("Информатика", listOf(FinalMark("I триместр", "5"), FinalMark("II триместр", "5"), FinalMark("Годовая", "5"))),
            FinalSubject("История", listOf(FinalMark("I триместр", "4"), FinalMark("II триместр", "5"), FinalMark("Годовая", "5"))),
            FinalSubject("Английский", listOf(FinalMark("I триместр", "5"), FinalMark("II триместр", "4"), FinalMark("Годовая", "4"))),
            FinalSubject("Химия", listOf(FinalMark("I триместр", "4"), FinalMark("II триместр", "4"), FinalMark("Годовая", "4")))
        )
    }

    private val demoMathTeacher = MessageUser("demo-teacher-1", "Иванова Ирина Сергеевна", "учитель математики")
    private val demoPhysicsTeacher = MessageUser("demo-teacher-2", "Соколов Дмитрий Павлович", "учитель физики")

    /** Демо-письма во «Входящих». */
    val messagesInbox: List<MessageItem> by lazy {
        val now = System.currentTimeMillis()
        listOf(
            MessageItem(
                id = "demo-1",
                subject = "Домашнее задание на пятницу",
                preview = "Не забудьте повторить формулы сокращённого умножения и разобрать задачи 14.1–14.4…",
                dateLabel = "сегодня, 14:20",
                timestamp = now - 3_600_000L,
                from = demoMathTeacher,
                unread = true
            ),
            MessageItem(
                id = "demo-2",
                subject = "Лабораторная работа №7",
                preview = "В среду приносим тетради для лабораторной работы…",
                dateLabel = "вчера, 18:05",
                timestamp = now - 20 * 3_600_000L,
                from = demoPhysicsTeacher,
                unread = false
            ),
            MessageItem(
                id = "demo-3",
                subject = "Родительское собрание",
                preview = "Уважаемые родители! 25 числа в 18:00 в актовом зале…",
                dateLabel = "пн, 09:30",
                timestamp = now - 3 * 86_400_000L,
                from = MessageUser("demo-admin", "Администрация школы", ""),
                unread = false
            )
        )
    }

    /** Демо-письма в «Исходящих». */
    val messagesSent: List<MessageItem> by lazy {
        listOf(
            MessageItem(
                id = "demo-4",
                subject = "Re: Домашнее задание на пятницу",
                preview = "Ирина Сергеевна, спасибо! Подскажите, номер 14.4 нужно оформлять в тетради…",
                dateLabel = "сегодня, 15:02",
                timestamp = System.currentTimeMillis() - 2_400_000L,
                to = listOf(demoMathTeacher)
            )
        )
    }

    fun messages(folder: String): List<MessageItem> = if (folder == "sent") messagesSent else messagesInbox

    /** Полный текст демо-письма. */
    fun messageDetail(id: String): MessageDetail? {
        val item = (messagesInbox + messagesSent).firstOrNull { it.id == id } ?: return null
        val text = when (id) {
            "demo-1" -> "Здравствуйте!\n\nНе забудьте повторить формулы сокращённого умножения и разобрать задачи 14.1–14.4 из учебника. В пятницу будет небольшая самостоятельная работа по этой теме.\n\nС уважением,\nИрина Сергеевна"
            "demo-2" -> "В среду приносим тетради для лабораторной работы №7. Не забудьте повторить технику безопасности при работе с оборудованием.\n\nДмитрий Павлович"
            "demo-3" -> "Уважаемые родители!\n\n25 числа в 18:00 в актовом зале состоится родительское собрание. Будем рады видеть вас!"
            else -> "Ирина Сергеевна, спасибо! Подскажите, номер 14.4 нужно оформлять в тетради или можно на отдельном листе?\n\nС уважением, ученик"
        }
        return MessageDetail(
            id = item.id,
            subject = item.subject,
            text = text,
            dateLabel = item.dateLabel,
            from = item.from,
            to = item.to
        )
    }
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
    val dateFormat = SimpleDateFormat("d MMM", Locale("ru"))
    val titles = listOf("Контрольная", "Опрос", "Домашняя работа", "Самостоятельная работа")
    val today = Calendar.getInstance()
    val marks = mutableListOf<MarkItem>()
    DemoData.baseGrades.forEachIndexed { subjectIndex, (subject, _, values) ->
        values.forEachIndexed { index, value ->
            // Раскидываем оценки по последним неделям, чтобы график и лента выглядели живыми.
            val daysAgo = 1 + subjectIndex + index * 4 + (subjectIndex % 3)
            val calendar = today.clone() as Calendar
            calendar.add(Calendar.DAY_OF_YEAR, -daysAgo)
            calendar.set(Calendar.HOUR_OF_DAY, 9 + (index % 4) * 2)
            calendar.set(Calendar.MINUTE, 10 + subjectIndex * 5)
            marks.add(
                MarkItem(
                    subject = subject,
                    value = value.toString(),
                    date = dateFormat.format(calendar.time),
                    timestamp = calendar.timeInMillis,
                    title = titles[(subjectIndex + index) % titles.size],
                    previous = if (index > 0 && value < values[index - 1]) {
                        values[index - 1]
                    } else {
                        null
                    }
                )
            )
        }
    }
    // Демо-отметки без оценки: неявка и опоздание (в средний балл не идут).
    val passDay = today.clone() as Calendar
    passDay.add(Calendar.DAY_OF_YEAR, -2)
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
    val absentDay = today.clone() as Calendar
    absentDay.add(Calendar.DAY_OF_YEAR, -4)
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
    return marks.sortedByDescending { it.timestamp }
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
