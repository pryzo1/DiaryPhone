package ru.absol.diaryphone

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Клиент неофициального API ЭлЖур (тот же протокол, что использует приложение ru.eljur.nnov).
 */
object ElJurApi {
    private const val BASE = "https://edu.gounn.ru/apiv3/"
    private const val DEVKEY = "d9ca53f1e47e9d2b9493d35e2a5e36"

    /** Vendор текущего аккаунта; приходит после входа через Госуслуги. */
    private var vendor = "edu"

    fun configure(vendorValue: String?) {
        if (!vendorValue.isNullOrBlank()) vendor = vendorValue
    }

    class ApiException(message: String) : Exception(message)

    data class DiaryResult(
        val lessons: List<Lesson>,
        val homework: List<HomeworkItem>,
        val homeworkDays: List<HomeworkDay>,
        /** ФИО ученика из ответа getdiary — показываем в шапке для быстрого переключения аккаунтов. */
        val studentTitle: String = ""
    )

    data class MarksResult(
        val subjects: List<SubjectGrade>,
        val recent: List<MarkItem>
    )

    data class DaySchedule(
        val key: String,
        val title: String,
        val label: String,
        val lessons: List<Lesson>
    )

    data class MessageListResult(
        val total: Int,
        val items: List<MessageItem>
    )

    /** Загруженное на сервер вложение: id для fid[] и имя для filename[]. */
    data class UploadedAttachment(
        val id: String,
        val name: String
    )

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun request(
        method: String,
        endpoint: String,
        params: Map<String, String>,
        token: String? = null,
        form: List<Pair<String, String>> = emptyList()
    ): JSONObject {
        val allParams = LinkedHashMap<String, String>()
        allParams["devkey"] = DEVKEY
        allParams["out_format"] = "json"
        allParams["vendor"] = vendor
        if (!token.isNullOrEmpty()) allParams["auth_token"] = token
        allParams.putAll(params)

        val query = allParams.map { "${encode(it.key)}=${encode(it.value)}" }.joinToString("&")
        val connection = URL(BASE + endpoint + "?" + query).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000

        if (method == "POST") {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            val body = form.joinToString("&") { "${encode(it.first)}=${encode(it.second)}" }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }

        val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val response = JSONObject(text).optJSONObject("response")
            ?: throw ApiException("Сервер вернул некорректный ответ")
        val state = response.opt("state")?.toString()
        val error = response.optString("error")
        if (state != "200" && error.isNotEmpty()) throw ApiException(error)
        return response.optJSONObject("result") ?: JSONObject()
    }

    private fun firstObject(value: Any?): JSONObject? = when (value) {
        is JSONObject -> value
        is JSONArray -> if (value.length() > 0) value.optJSONObject(0) else null
        else -> null
    }

    private fun objects(value: Any?): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        when (value) {
            is JSONObject -> value.keys().forEach { key ->
                value.optJSONObject(key)?.let { result.add(it) }
            }
            is JSONArray -> for (i in 0 until value.length()) {
                value.optJSONObject(i)?.let { result.add(it) }
            }
        }
        return result
    }

    /**
     * Достаёт из ответа (map «id ученика → данные» или массив учеников) объект
     * нужного ученика. Если id не передан или не найден — первый доступный.
     */
    private fun pickStudent(value: Any?, student: String): JSONObject? {
        if (value == null) return null
        return when (value) {
            is JSONObject -> {
                if (student.isNotBlank()) value.optJSONObject(student)?.let { return it }
                objects(value).firstOrNull { student.isNotBlank() && it.optString("name") == student }
                    ?: objects(value).firstOrNull()
            }
            is JSONArray -> {
                if (student.isNotBlank()) {
                    objects(value).firstOrNull { it.optString("name") == student }?.let { return it }
                }
                firstObject(value)
            }
            else -> null
        }
    }

    private fun parseDate(value: String?): Long? = try {
        if (value.isNullOrBlank()) null
        else {
            val datePart = value.trim().substringBefore(' ').substringBefore('T')
            val pattern = when {
                datePart.contains('.') -> "dd.MM.yyyy"
                datePart.contains('-') -> "yyyy-MM-dd"
                else -> "yyyyMMdd"
            }
            SimpleDateFormat(pattern, Locale.ROOT).apply { isLenient = false }.parse(datePart)?.time
        }
    } catch (e: Exception) {
        null
    }

    private fun periodDate(date: Long): String =
        SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date(date))

    private fun normalizeTime(raw: String?): String {
        if (raw.isNullOrBlank()) return "--:--"
        val colon = raw.indexOf(':')
        if (colon >= 2 && colon + 3 <= raw.length) return raw.substring(colon - 2, colon + 3)
        return raw.take(5)
    }

    private fun markValues(array: JSONArray?): List<Int> {
        val result = mutableListOf<Int>()
        if (array == null) return result
        for (i in 0 until array.length()) {
            val value = array.optJSONObject(i)?.optString("value")?.toIntOrNull()
            if (value != null) result.add(value)
        }
        return result
    }

    /** Короткая подпись-иконка для предмета (регулярные символы, а не эмодзи). */
    private fun emojiFor(subject: String): String = when {
        subject.contains("матем", true) || subject.contains("алгебр", true) || subject.contains("геометр", true) -> "М"
        subject.contains("рус", true) || subject.contains("литерат", true) -> "РУ"
        subject.contains("физ", true) && !subject.contains("физкульт", true) -> "Ф"
        subject.contains("физкульт", true) -> "ФК"
        subject.contains("информ", true) -> "И"
        subject.contains("истор", true) -> "ИС"
        subject.contains("англ", true) -> "АН"
        subject.contains("хим", true) -> "Х"
        subject.contains("биолог", true) -> "Б"
        subject.contains("геогр", true) -> "Г"
        subject.contains("вероятн", true) || subject.contains("статист", true) -> "ВС"
        subject.contains("китайск", true) -> "КТ"
        else -> subject.take(2).uppercase(Locale("ru")).ifBlank { "•" }
    }

    data class VendorAccount(val title: String, val credentials: AuthBus.Credentials)

    /** Ученик, доступный аккаунту: у родителя в одном аккаунте их может быть несколько. */
    data class StudentInfo(val id: String, val title: String = "")

    /** Учебный период (четверть, триместр, полугодие) ученика из getperiods. */
    data class StudentPeriod(
        val id: String,
        val title: String,
        val start: String = "",
        val end: String = "",
        /** Диапазон для API: "yyyyMMdd-yyyyMMdd". */
        val days: String = "",
        val disabled: Boolean = false
    )

    data class StudentPeriods(
        val studentId: String,
        val studentTitle: String = "",
        val periods: List<StudentPeriod> = emptyList()
    )

    /**
     * Редирект после ЕСИА даёт v_token. Обмениваем его на список аккаунтов/школ:
     * в каждом уже есть готовый auth-токен, vendor и логин.
     */
    fun resolveVToken(vToken: String): List<VendorAccount> {
        val url = URL(
            "https://edu.gounn.ru/api/getusersvendors?" +
                "devkey=$DEVKEY&out_format=json&v_token=${encode(vToken)}"
        )
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val array = JSONObject(text).optJSONArray("result")
            ?: throw ApiException("Не удалось получить аккаунт по v_token")

        val accounts = mutableListOf<VendorAccount>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val token = item.optString("token")
            val vendor = item.optString("vendor")
            if (token.isBlank() || vendor.isBlank()) continue
            accounts.add(
                VendorAccount(
                    title = item.optString("vendor_title").ifBlank { vendor },
                    credentials = AuthBus.Credentials(
                        token = token,
                        vendor = vendor,
                        login = item.optString("login")
                    )
                )
            )
        }
        if (accounts.isEmpty()) throw ApiException("В аккаунте не найдена школа")
        return accounts
    }

    fun auth(login: String, password: String): String {
        val result = request(
            "POST", "auth",
            params = emptyMap(),
            form = listOf("login" to login, "password" to password)
        )
        val token = result.optString("token")
        if (token.isBlank()) throw ApiException("Сервер не вернул токен")
        return token
    }

    /**
     * Все ученики аккаунта вместе с их периодами (getperiods).
     * Родительский аккаунт ЭлЖур возвращает сразу нескольких детей.
     */
    private fun studentEntries(token: String): List<Pair<StudentInfo, JSONObject>> {
        // Как в официальном приложении: без параметра student сервер отдаёт всех учеников аккаунта.
        val result = request(
            "GET", "getperiods",
            mapOf("weeks" to "false", "show_disabled" to "false"),
            token
        )
        val entries = mutableListOf<Pair<StudentInfo, JSONObject>>()
        fun add(rawId: String, obj: JSONObject) {
            val id = rawId.trim().ifBlank { obj.optString("name").trim() }
            if (id.isBlank()) return
            entries.add(StudentInfo(id, obj.optString("title").trim()) to obj)
        }
        when (val raw = result.opt("students")) {
            is JSONArray -> for (i in 0 until raw.length()) {
                val obj = raw.optJSONObject(i) ?: continue
                add(obj.optString("name"), obj)
            }
            is JSONObject -> raw.keys().forEach { key ->
                val obj = raw.optJSONObject(key) ?: return@forEach
                add(key, obj)
            }
        }
        return entries
    }

    private fun parseStudentPeriods(studentObject: JSONObject): List<StudentPeriod> {
        val array = studentObject.optJSONArray("periods") ?: return emptyList()
        val result = mutableListOf<StudentPeriod>()
        for (i in 0 until array.length()) {
            val period = array.optJSONObject(i) ?: continue
            val rawStart = period.optString("start").trim()
            val rawEnd = period.optString("end").trim()
            // API ждёт days в формате "yyyyMMdd-yyyyMMdd".
            val start = parseDate(rawStart)?.let(::periodDate) ?: rawStart
            val end = parseDate(rawEnd)?.let(::periodDate) ?: rawEnd
            val days = if (start.isNotBlank() && end.isNotBlank()) "$start-$end" else ""
            val id = period.optString("name").trim().ifBlank { days }.ifBlank { "period_$i" }
            val title = period.optString("fullname").trim()
                .ifBlank { period.optString("full_name").trim() }
                .ifBlank { period.optString("title").trim() }
                .ifBlank { id }
            result.add(
                StudentPeriod(
                    id = id,
                    title = title,
                    start = start,
                    end = end,
                    days = days,
                    disabled = period.optBoolean("disabled", false)
                )
            )
        }
        return result.sortedWith(compareBy({ it.start.ifBlank { "99999999" } }, { it.id }))
    }

    /** Список учеников аккаунта: у родителя — все дети, у ученика — он сам. */
    fun students(token: String): List<StudentInfo> {
        val list = studentEntries(token).map { it.first }
        if (list.isEmpty()) throw ApiException("В аккаунте не найден ученик")
        return list
    }

    /** Ученик и все его учебные периоды (четверти/триместры/полугодия). */
    fun periods(token: String, preferredStudent: String = ""): StudentPeriods {
        val entries = studentEntries(token)
        val chosen = entries.firstOrNull { it.first.id == preferredStudent } ?: entries.firstOrNull()
            ?: throw ApiException("В аккаунте не найден ученик")
        return StudentPeriods(
            studentId = chosen.first.id,
            studentTitle = chosen.first.title,
            periods = parseStudentPeriods(chosen.second)
        )
    }

    /**
     * Период, который считается текущим: тот, в чьи даты попадает сейчас,
     * иначе — последний уже начавшийся (на каникулах между четвертями),
     * иначе — первый доступный.
     */
    fun defaultPeriod(
        periods: List<StudentPeriod>,
        now: Long = System.currentTimeMillis()
    ): StudentPeriod? {
        if (periods.isEmpty()) return null
        val usable = periods.filter { !it.disabled && it.days.isNotBlank() }.ifEmpty { periods }
        val sorted = usable.sortedBy { parseDate(it.start) ?: Long.MAX_VALUE }
        val current = sorted.firstOrNull { period ->
            val start = parseDate(period.start) ?: return@firstOrNull false
            val end = parseDate(period.end) ?: return@firstOrNull false
            now >= start && now < end + 86_400_000L
        }
        if (current != null) return current
        return sorted.lastOrNull { (parseDate(it.start) ?: Long.MAX_VALUE) <= now }
            ?: sorted.firstOrNull()
    }

    /** Возвращает пару: id ученика и диапазон дней текущего периода. */
    fun currentPeriod(token: String, preferredStudent: String = ""): Pair<String, String> {
        val data = periods(token, preferredStudent)
        val chosen = defaultPeriod(data.periods) ?: throw ApiException("Не найден учебный период")
        if (chosen.days.isBlank()) throw ApiException("Не найден учебный период")
        return data.studentId to chosen.days
    }

    fun diary(token: String, student: String, days: String): DiaryResult {
        val empty = DiaryResult(emptyList(), emptyList(), emptyList())
        val result = request(
            "GET", "getdiary",
            mapOf("student" to student, "days" to days, "rings" to "true"),
            token
        )
        val studentDays = pickStudent(result.opt("students"), student) ?: return empty
        val daysObject = firstObject(studentDays.opt("days")) ?: studentDays

        val todayKey = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
        val todayDay = daysObject.optJSONObject(todayKey) ?: objects(daysObject).firstOrNull()

        val lessons = mutableListOf<Lesson>()
        val homework = mutableListOf<HomeworkItem>()

        // Уроки и ДЗ на сегодня.
        objects(todayDay?.opt("items")).forEach { item ->
            val subject = item.optString("name").ifBlank { "Урок" }
            val grade = markValues(item.optJSONArray("assessments")).lastOrNull()
            lessons.add(
                Lesson(
                    start = normalizeTime(item.optString("starttime")),
                    end = normalizeTime(item.optString("endtime")),
                    subject = subject,
                    room = item.optString("room").ifBlank { "—" },
                    grade = grade,
                    teacher = item.optString("teacher")
                )
            )
            val itemFiles = parseFiles(item)
            objects(item.opt("homework")).forEach { task ->
                val text = task.optString("value")
                val id = task.optInt("id", 0)
                if (text.isNotBlank()) {
                    homework.add(
                        HomeworkItem(
                            subject, text, "сегодня", false,
                            id = id, files = filesFor(itemFiles, id)
                        )
                    )
                }
            }
        }

        // ДЗ по всем дням периода — экран сам выравнивается на текущую неделю.
        val homeworkDays = mutableListOf<HomeworkDay>()
        daysObject.keys().forEach { key ->
            val day = daysObject.optJSONObject(key) ?: return@forEach
            val label = weekdayShort(key)
            val tasks = mutableListOf<HomeworkItem>()
            objects(day.opt("items")).forEach { item ->
                val subject = item.optString("name").ifBlank { "Урок" }
                val itemFiles = parseFiles(item)
                objects(item.opt("homework")).forEach { task ->
                    val text = task.optString("value")
                    val id = task.optInt("id", 0)
                    if (text.isNotBlank()) {
                        tasks.add(
                            HomeworkItem(
                                subject, text,
                                if (key == todayKey) "сегодня" else label, false,
                                id = id, files = filesFor(itemFiles, id)
                            )
                        )
                    }
                }
            }
            if (tasks.isNotEmpty()) homeworkDays.add(HomeworkDay(key, label, tasks))
        }

        return DiaryResult(
            lessons = lessons.sortedBy { it.start },
            homework = homework,
            homeworkDays = homeworkDays,
            studentTitle = studentDays.optString("title").trim()
        )
    }

    /** Расписание на текущую неделю (понедельник–суббота). */
    fun schedule(token: String, student: String, days: String): List<DaySchedule> {
        val result = request(
            "GET", "getschedule",
            mapOf("student" to student, "days" to days, "class" to "", "rings" to "true"),
            token
        )
        val studentObject = pickStudent(result.opt("students"), student) ?: return emptyList()
        val daysObject = studentObject.optJSONObject("days") ?: return emptyList()

        val weekFormat = SimpleDateFormat("yyyyMMdd", Locale.ROOT)

        // Индекс — Calendar.DAY_OF_WEEK: 1=Вс, 2=Пн, ... 7=Сб.
        val shortNames = arrayOf("", "Вс", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб")
        val resultDays = mutableListOf<DaySchedule>()

        // Возвращаем все дни периода; экран сам выравнивается на текущую неделю.
        daysObject.keys().forEach { key ->
            val day = daysObject.optJSONObject(key) ?: return@forEach
            val lessons = objects(day.opt("items")).mapNotNull { item ->
                val subject = item.optString("name")
                if (subject.isBlank()) return@mapNotNull null
                Lesson(
                    start = normalizeTime(item.optString("starttime")),
                    end = normalizeTime(item.optString("endtime")),
                    subject = subject,
                    room = item.optString("room").ifBlank { "—" },
                    grade = null,
                    teacher = item.optString("teacher")
                )
            }.sortedBy { it.start }

            val date = try {
                weekFormat.parse(key)
            } catch (e: Exception) {
                null
            }
            if (date != null) {
                val c = Calendar.getInstance().apply { time = date }
                if (c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) return@forEach
            }
            val label = if (date != null) {
                val c = Calendar.getInstance().apply { time = date }
                shortNames.getOrElse(c.get(Calendar.DAY_OF_WEEK)) { "" }
            } else {
                day.optString("title").take(2)
            }
            resultDays.add(
                DaySchedule(
                    key = key,
                    title = day.optString("title"),
                    label = label,
                    lessons = lessons
                )
            )
        }
        return resultDays.sortedBy { it.key }
    }

    /** Прикреплённые к уроку файлы (в getdiary — поле files). */
    private fun parseFiles(item: JSONObject): List<HwFile> {
        val result = mutableListOf<HwFile>()
        objects(item.opt("files")).forEach { file ->
            val url = file.optString("link").trim()
            if (url.isBlank()) return@forEach
            val name = cleanField(file.optString("filename")).ifBlank { "Файл" }
            result.add(HwFile(name, url, file.optInt("toid", 0)))
        }
        return result
    }

    /** Файлы конкретного задания; файлы без привязки (toid = 0) показываем у каждого. */
    private fun filesFor(files: List<HwFile>, homeworkId: Int): List<HwFile> =
        files.filter { it.homeworkId == 0 || it.homeworkId == homeworkId }

    /** API для пустых строк возвращает «null» строкой — приводим к пустой строке. */
    private fun cleanField(raw: String?): String {
        val text = raw?.trim().orEmpty()
        return if (text.equals("null", ignoreCase = true)) "" else text
    }

    /** Дата оценки приходит в разных форматах — приводим к timestamp и подписи «9 дек». */
    private fun parseMarkDate(raw: String?): Pair<Long, String>? {
        val text = cleanField(raw)
        if (text.isBlank()) return null
        // Короткая дата «14.11» — подставляем текущий год.
        val shortDate = Regex("""^(\d{1,2})\.(\d{1,2})$""").matchEntire(text)
        val value = if (shortDate != null) {
            "$text.${Calendar.getInstance().get(Calendar.YEAR)}"
        } else text

        val utc = TimeZone.getTimeZone("UTC")
        // Формат + часовой пояс: если API пришлёт время с зоной, не сдвигаем дату.
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX" to null,
            "yyyy-MM-dd'T'HH:mm:ssXXX" to null,
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'" to utc,
            "yyyy-MM-dd'T'HH:mm:ss'Z'" to utc,
            "yyyy-MM-dd'T'HH:mm:ss.SSS" to null,
            "yyyy-MM-dd'T'HH:mm:ss" to null,
            "yyyy-MM-dd HH:mm:ss" to null,
            "yyyy-MM-dd HH:mm" to null,
            "yyyy-MM-dd" to null,
            "dd.MM.yyyy HH:mm:ss" to null,
            "dd.MM.yyyy" to null,
            "yyyyMMdd" to null
        )
        var date: Date? = null
        for ((pattern, zone) in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.ROOT)
                format.isLenient = false
                if (zone != null) format.timeZone = zone
                val position = ParsePosition(0)
                val parsed = format.parse(value, position)
                // Строка должна быть разобрана целиком, иначе хвост (например, зона) потеряется.
                if (parsed != null && position.index == value.length) {
                    date = parsed
                    break
                }
            } catch (e: Exception) {
                // пробуем следующий формат
            }
        }
        if (date == null) {
            val number = value.toLongOrNull() ?: return null
            date = if (number > 1_000_000_000_000L) Date(number) else Date(number * 1000)
        }
        return date.time to SimpleDateFormat("d MMM", Locale("ru")).format(date)
    }

    /** Оценки по предметам + все выставленные оценки с датами (для «Последних оценок»). */
    fun marks(token: String, student: String, days: String): MarksResult {
        val empty = MarksResult(emptyList(), emptyList())
        val result = request(
            "GET", "getmarks",
            mapOf("student" to student, "days" to days),
            token
        )
        // students — объект вида {"<id>": {...}}, берём нужного ученика (или первого).
        val studentObject = pickStudent(result.opt("students"), student) ?: return empty
        val lessons = studentObject.optJSONArray("lessons") ?: JSONArray()

        val subjects = mutableListOf<SubjectGrade>()
        val recent = mutableListOf<MarkItem>()
        for (i in 0 until lessons.length()) {
            val lesson = lessons.optJSONObject(i) ?: continue
            val name = lesson.optString("name")
            if (name.isBlank()) continue

            val values = mutableListOf<Int>()
            val subjectMarks = mutableListOf<MarkItem>()
            val marksArray = lesson.optJSONArray("marks") ?: JSONArray()
            for (j in 0 until marksArray.length()) {
                val mark = marksArray.optJSONObject(j) ?: continue
                val rawValue = cleanField(mark.optString("value"))
                val counted = mark.optBoolean("count", true)
                val numeric = if (counted) {
                    mark.optString("convert").toIntOrNull() ?: rawValue.toIntOrNull()
                } else null
                val valueText: String
                val isCounted: Boolean
                if (counted && numeric != null) {
                    valueText = numeric.toString()
                    isCounted = true
                } else if (!counted) {
                    // Неявка («н»), опоздание («ОП») и другие отметки без оценки.
                    if (rawValue.isBlank()) continue
                    valueText = rawValue
                    isCounted = false
                } else {
                    continue
                }
                val (timestamp, dateLabel) = parseMarkDate(mark.optString("date")) ?: (0L to "")
                val rawComment = cleanField(mark.optString("comment"))
                val rawLessonComment = cleanField(mark.optString("lesson_comment"))
                // «За что»: комментарий к уроку (работа/тема), иначе комментарий к оценке.
                val fallbackTitle = if (isCounted) "Оценка" else markTypeLabel(valueText)
                val title = rawLessonComment.ifBlank { rawComment }.ifBlank { fallbackTitle }
                // Второй комментарий не теряем, если он отличается от заголовка.
                val comment = rawComment.takeIf { it.isNotBlank() && it != title }.orEmpty()
                val item = MarkItem(
                    name, valueText, dateLabel, timestamp, title,
                    comment = comment, counted = isCounted
                )
                if (isCounted && numeric != null) values.add(numeric)
                recent.add(item)
                subjectMarks.add(item)
            }

            val average = lesson.optString("average").toFloatOrNull()
                ?: if (values.isNotEmpty()) values.average().toFloat() else 0f
            subjects.add(SubjectGrade(name, emojiFor(name), average, values, subjectMarks))
        }
        return MarksResult(subjects, recent.sortedByDescending { it.timestamp })
    }

    /** Человекочитаемое название отметки без оценки. */
    private fun markTypeLabel(value: String): String = when (value.trim().lowercase(Locale.ROOT)) {
        "н", "нб", "н/у" -> "Неявка"
        "оп" -> "Опоздание"
        else -> "Отметка"
    }

    /**
     * «Последние оценки» из ленты обновлений ЭлЖур (getupdates → updates.latest).
     * Если endpoint недоступен, вызывающий использует оценки с датами из getmarks.
     */
    fun recentUpdates(token: String, student: String, limit: Int = 50): List<MarkItem> {
        val result = request(
            "GET", "getupdates",
            mapOf("student" to student, "limit" to limit.toString(), "page" to "1"),
            token
        )
        val studentObject = pickStudent(result.opt("students"), student) ?: return emptyList()
        val updates = studentObject.optJSONObject("updates") ?: return emptyList()

        val items = mutableListOf<MarkItem>()
        // На сайте «Последние отметки» — только новые (latest), без архива old.
        objects(updates.opt("latest")).forEach { update ->
            if (update.optString("type") != "mark") return@forEach
            val subject = update.optString("lesson")
            if (subject.isBlank()) return@forEach
            val rawText = cleanField(update.optString("text"))
            val convertValue = cleanField(update.optString("convert")).toIntOrNull()
            val textNumber = rawText.toIntOrNull()
            val valueText: String
            val isCounted: Boolean
            when {
                textNumber != null -> {
                    valueText = textNumber.toString()
                    isCounted = true
                }
                convertValue != null && convertValue > 0 -> {
                    valueText = convertValue.toString()
                    isCounted = true
                }
                rawText.isNotBlank() -> {
                    // Неявка, опоздание и другие отметки без оценки.
                    valueText = rawText
                    isCounted = false
                }
                else -> return@forEach
            }
            val (timestamp, dateLabel) = parseMarkDate(update.optString("date")) ?: (0L to "")
            val controlTitle = cleanField(update.optString("mark_type_comment"))
                .ifBlank { cleanField(update.optString("control_type")) }
                .ifBlank { cleanField(update.optString("control_type_short")) }
            val rawComment = cleanField(update.optString("comment"))
            val rawLessonComment = cleanField(update.optString("lesson_comment"))
            val fallbackTitle = if (isCounted) "Оценка" else markTypeLabel(valueText)
            val title = controlTitle.ifBlank { rawLessonComment }.ifBlank { rawComment }.ifBlank { fallbackTitle }
            val previous = if (isCounted) {
                update.optString("prevmark").toIntOrNull()
                    ?: update.optString("prevconvert").toIntOrNull()
            } else null
            val comment = listOf(rawLessonComment, rawComment)
                .filter { it.isNotBlank() && it != title }
                .distinct()
                .joinToString(" · ")
            items.add(
                MarkItem(
                    subject, valueText, dateLabel, timestamp, title,
                    previous, comment, counted = isCounted
                )
            )
        }
        return items
            .distinctBy { markKey(it) }
            .sortedByDescending { it.timestamp }
            .take(limit)
    }

    // ==== Итоговые оценки ====

    /** Итоговые оценки по предметам за периоды (I, II, Годовая, Итоговая). */
    fun finalAssessments(token: String, student: String): List<FinalSubject> {
        val result = request(
            "GET", "getfinalassessments",
            mapOf("student" to student),
            token
        )
        val studentObject = pickStudent(result.opt("students"), student) ?: return emptyList()
        return objects(studentObject.opt("items")).mapNotNull { item ->
            val name = cleanField(item.optString("name"))
            if (name.isBlank()) return@mapNotNull null
            val marks = objects(item.opt("assessments")).mapNotNull { assessment ->
                val period = cleanField(assessment.optString("period"))
                val value = cleanField(assessment.optString("value"))
                val comment = cleanField(assessment.optString("comment"))
                if (period.isBlank() && value.isBlank()) null
                else FinalMark(period, value, comment)
            }
            FinalSubject(name, marks)
        }
    }

    // ==== Сообщения ====

    private fun parseMessageUser(obj: JSONObject?): MessageUser? {
        if (obj == null) return null
        val id = cleanField(obj.optString("name")).ifBlank { cleanField(obj.optString("id")) }
        val parts = listOf("lastname", "firstname", "middlename")
            .map { cleanField(obj.optString(it)) }
            .filter { it.isNotBlank() && it != "-" && !it.equals("undefined", ignoreCase = true) }
        val display = parts.joinToString(" ").ifBlank {
            cleanField(obj.optString("title")).ifBlank { id }
        }
        val info = cleanField(obj.optString("info"))
            .takeIf { !it.equals("undefined", ignoreCase = true) }
            .orEmpty()
        return MessageUser(id = id, name = display, info = info)
    }

    /** Превращает HTML из писем ЭлЖур в обычный текст с переносами строк. */
    private fun htmlToText(raw: String): String {
        if (raw.isBlank()) return ""
        val withBreaks = raw
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>|</div>|</li>|</tr>"), "\n")
            .replace(Regex("(?i)<li[^>]*>"), "• ")
            .replace(Regex("<[^>]+>"), "")
        val decoded = withBreaks
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
            .replace(Regex("\n{3,}"), "\n\n")
        return decoded.lines().joinToString("\n") { it.trimEnd() }.trim()
    }

    private fun parseMessageDate(raw: String?): Pair<Long, String> {
        val text = cleanField(raw)
        if (text.isBlank()) return 0L to ""
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd",
            "dd.MM.yyyy HH:mm:ss",
            "dd.MM.yyyy HH:mm",
            "dd.MM.yyyy"
        )
        var date: Date? = null
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.ROOT)
                format.isLenient = false
                val position = ParsePosition(0)
                val parsed = format.parse(text, position)
                if (parsed != null && position.index == text.length) {
                    date = parsed
                    break
                }
            } catch (e: Exception) {
                // пробуем следующий формат
            }
        }
        if (date == null) return 0L to text
        val calendar = Calendar.getInstance().apply { time = date }
        val now = Calendar.getInstance()
        val sameYear = calendar.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        val label = SimpleDateFormat(
            if (sameYear) "d MMM, HH:mm" else "d MMM yyyy, HH:mm",
            Locale("ru")
        ).format(date)
        return date.time to label
    }

    /**
     * Список писем. folder = "inbox" — входящие, "sent" — исходящие.
     */
    fun messages(
        token: String,
        folder: String,
        page: Int = 1,
        limit: Int = 30
    ): MessageListResult {
        val result = request(
            "GET", "getmessages",
            mapOf(
                "folder" to folder,
                "unreadonly" to "false",
                "limit" to limit.toString(),
                "page" to page.toString(),
                "filter" to ""
            ),
            token
        )
        val total = result.optInt("total", 0)
        val items = objects(result.opt("messages")).map { message ->
            val preview = htmlToText(cleanField(message.optString("short_text")))
                .replace('\n', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            val (timestamp, dateLabel) = parseMessageDate(message.optString("date"))
            val recipients = (
                objects(message.opt("users_to")) +
                    objects(message.opt("user_to"))
                ).mapNotNull { parseMessageUser(it) }
            MessageItem(
                id = message.optString("id"),
                subject = cleanField(message.optString("subject")),
                preview = preview,
                dateLabel = dateLabel,
                timestamp = timestamp,
                from = parseMessageUser(message.optJSONObject("user_from")),
                to = recipients,
                unread = message.optBoolean("unread", false),
                hasFiles = message.optBoolean("with_files", false)
            )
        }
        return MessageListResult(total, items)
    }

    /** Полный текст письма и вложения. */
    fun messageInfo(token: String, id: String): MessageDetail? {
        val result = request(
            "GET", "getmessageinfo",
            mapOf("id" to id),
            token
        )
        val message = result.optJSONObject("message") ?: return null
        val (_, dateLabel) = parseMessageDate(message.optString("date"))
        return MessageDetail(
            id = message.optString("id").ifBlank { id },
            subject = cleanField(message.optString("subject")),
            text = htmlToText(cleanField(message.optString("text"))),
            dateLabel = dateLabel,
            from = parseMessageUser(message.optJSONObject("user_from")),
            to = objects(message.opt("user_to")).mapNotNull { parseMessageUser(it) },
            files = parseFiles(message)
        )
    }

    /** Справочник получателей, сгруппированный как на сайте. */
    fun messageReceivers(token: String): List<RecipientGroup> {
        val result = request("GET", "getmessagereceivers", emptyMap(), token)
        val out = mutableListOf<RecipientGroup>()
        objects(result.opt("groups")).forEachIndexed { index, group ->
            val title = cleanField(group.optString("name"))
                .ifBlank { cleanField(group.optString("title")) }
                .ifBlank { "Получатели" }
            val key = cleanField(group.optString("key")).ifBlank { "group$index" }
            val users = objects(group.opt("users")).mapNotNull { parseMessageUser(it) }
            if (users.isNotEmpty()) out.add(RecipientGroup(key, title, users))
            objects(group.opt("subgroups")).forEachIndexed { subIndex, subgroup ->
                val subTitle = cleanField(subgroup.optString("name"))
                    .ifBlank { cleanField(subgroup.optString("title")) }
                    .ifBlank { "Подгруппа" }
                val subUsers = objects(subgroup.opt("users")).mapNotNull { parseMessageUser(it) }
                if (subUsers.isNotEmpty()) {
                    out.add(RecipientGroup("$key:$subIndex", "$title · $subTitle", subUsers))
                }
            }
        }
        return out
    }

    /**
     * Загружает файл-вложение на хранилище ЭлЖур.
     * Ссылка загрузки приходит в getrules и содержит короткоживущий токен,
     * поэтому запрашиваем её прямо перед загрузкой.
     */
    fun uploadAttachment(
        token: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): UploadedAttachment {
        val rules = request("GET", "getrules", emptyMap(), token)
        val uploadUrl = rules.optString("uploadFileUrl")
        if (uploadUrl.isBlank()) throw ApiException("Сервер не разрешил загрузку файлов")

        val boundary = "----DiaryBoundary" + java.util.UUID.randomUUID().toString().replace("-", "")
        val safeName = fileName.replace("\"", "_").ifBlank { "file" }
        val contentType = mimeType.ifBlank { "application/octet-stream" }
        val prefix = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"userfile\"; filename=\"")
            append(safeName).append("\"\r\n")
            append("Content-Type: ").append(contentType).append("\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        val suffix = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

        val connection = URL(uploadUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 15_000
        connection.readTimeout = 60_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        connection.setFixedLengthStreamingMode(prefix.size + bytes.size + suffix.size)
        connection.outputStream.use { out ->
            out.write(prefix)
            out.write(bytes)
            out.write(suffix)
        }

        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw ApiException("Сервер загрузки ответил ошибкой $code")

        val json = JSONObject(text)
        if (!json.optBoolean("success", false)) {
            val error = json.optString("error").trim()
            val errorCode = json.optString("error_code")
            throw ApiException(
                when {
                    error.isNotEmpty() -> error
                    errorCode == "file_not_given" -> "Файл не принят сервером"
                    else -> "Не удалось загрузить файл"
                }
            )
        }
        val id = json.optString("file").trim()
        if (id.isBlank()) throw ApiException("Сервер не вернул идентификатор файла")
        val name = json.optString("name").ifBlank { fileName }
        return UploadedAttachment(id = id, name = name)
    }

    /** Отправка нового письма (или ответа): users_to — id получателей через запятую. */
    fun sendMessage(
        token: String,
        subject: String,
        text: String,
        userIds: List<String>,
        attachments: List<UploadedAttachment> = emptyList()
    ): Boolean {
        val form = mutableListOf(
            "subject" to subject,
            "text" to text,
            "users_to" to userIds.joinToString(",")
        )
        attachments.forEach { file ->
            form.add("fid[]" to file.id)
            form.add("filename[]" to file.name)
        }
        val result = request(
            "POST", "sendmessage",
            params = emptyMap(),
            token = token,
            form = form
        )
        return result.optBoolean("is_success", true)
    }
}
