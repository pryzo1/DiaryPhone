package ru.absol.diaryphone

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Кэш последних успешно загруженных данных. Позволяет показать дневник
 * сразу при запуске, не дожидаясь ответа сервера, и обновить его в фоне.
 */
object DiaryCache {
    private const val KEY_DATA = "cache_data_v1"
    private const val KEY_TOKEN = "cache_token_v1"

    data class Snapshot(
        val lessons: List<Lesson>,
        val subjects: List<SubjectGrade>,
        val updates: List<MarkItem>,
        val allMarks: List<MarkItem>,
        val homework: List<HomeworkItem>,
        val homeworkDays: List<HomeworkDay>,
        val weekSchedule: List<ElJurApi.DaySchedule>,
        val finalSubjects: List<FinalSubject> = emptyList(),
        val periods: List<ElJurApi.StudentPeriod> = emptyList(),
        val periodId: String = "",
        val currentPeriodId: String = ""
    )

    fun save(prefs: SharedPreferences, token: String, snapshot: Snapshot) {
        try {
            val root = JSONObject()
            root.put("lessons", lessonsJson(snapshot.lessons))
            root.put("subjects", subjectsJson(snapshot.subjects))
            root.put("updates", marksJson(snapshot.updates))
            root.put("allMarks", marksJson(snapshot.allMarks))
            root.put("homework", homeworkJson(snapshot.homework))
            root.put("homeworkDays", homeworkDaysJson(snapshot.homeworkDays))
            root.put("schedule", scheduleJson(snapshot.weekSchedule))
            root.put("finalSubjects", finalSubjectsJson(snapshot.finalSubjects))
            root.put("periods", periodsJson(snapshot.periods))
            root.put("periodId", snapshot.periodId)
            root.put("currentPeriodId", snapshot.currentPeriodId)
            prefs.edit()
                .putString(KEY_DATA, root.toString())
                .putString(KEY_TOKEN, token)
                .apply()
        } catch (e: Exception) {
            // Кэш не критичен: при ошибке просто не сохраняем.
        }
    }

    fun load(prefs: SharedPreferences, token: String): Snapshot? {
        if (prefs.getString(KEY_TOKEN, null) != token) return null
        val raw = prefs.getString(KEY_DATA, null) ?: return null
        return try {
            val root = JSONObject(raw)
            Snapshot(
                lessons = lessonsFrom(root.optJSONArray("lessons")),
                subjects = subjectsFrom(root.optJSONArray("subjects")),
                updates = marksFrom(root.optJSONArray("updates")),
                allMarks = marksFrom(root.optJSONArray("allMarks")),
                homework = homeworkFrom(root.optJSONArray("homework")),
                homeworkDays = homeworkDaysFrom(root.optJSONArray("homeworkDays")),
                weekSchedule = scheduleFrom(root.optJSONArray("schedule")),
                finalSubjects = finalSubjectsFrom(root.optJSONArray("finalSubjects")),
                periods = periodsFrom(root.optJSONArray("periods")),
                periodId = root.optString("periodId"),
                currentPeriodId = root.optString("currentPeriodId")
            )
        } catch (e: Exception) {
            null
        }
    }

    fun clear(prefs: SharedPreferences) {
        prefs.edit().remove(KEY_DATA).remove(KEY_TOKEN).apply()
    }

    private fun lessonsJson(list: List<Lesson>): JSONArray = JSONArray().apply {
        list.forEach { lesson ->
            put(JSONObject().apply {
                put("start", lesson.start)
                put("end", lesson.end)
                put("subject", lesson.subject)
                put("room", lesson.room)
                put("grade", lesson.grade ?: JSONObject.NULL)
                put("teacher", lesson.teacher)
            })
        }
    }

    private fun lessonsFrom(array: JSONArray?): List<Lesson> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            Lesson(
                start = item.optString("start"),
                end = item.optString("end"),
                subject = item.optString("subject"),
                room = item.optString("room"),
                grade = if (item.isNull("grade")) null else item.optInt("grade"),
                teacher = item.optString("teacher")
            )
        }
    }

    private fun subjectsJson(list: List<SubjectGrade>): JSONArray = JSONArray().apply {
        list.forEach { subject ->
            put(JSONObject().apply {
                put("subject", subject.subject)
                put("emoji", subject.emoji)
                put("average", subject.average.toDouble())
                put("grades", JSONArray().apply { subject.grades.forEach { put(it) } })
                put("marks", marksJson(subject.marks))
            })
        }
    }

    private fun subjectsFrom(array: JSONArray?): List<SubjectGrade> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val grades = item.optJSONArray("grades")
            SubjectGrade(
                subject = item.optString("subject"),
                emoji = item.optString("emoji"),
                average = item.optDouble("average", 0.0).toFloat(),
                grades = if (grades == null) emptyList() else {
                    (0 until grades.length()).map { grades.optInt(it) }
                },
                marks = marksFrom(item.optJSONArray("marks"))
            )
        }
    }

    private fun marksJson(list: List<MarkItem>): JSONArray = JSONArray().apply {
        list.forEach { mark ->
            put(JSONObject().apply {
                put("subject", mark.subject)
                put("value", mark.value)
                put("date", mark.date)
                put("timestamp", mark.timestamp)
                put("title", mark.title)
                put("previous", mark.previous ?: JSONObject.NULL)
                put("comment", mark.comment)
                put("counted", mark.counted)
            })
        }
    }

    private fun marksFrom(array: JSONArray?): List<MarkItem> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            MarkItem(
                subject = item.optString("subject"),
                value = item.optString("value"),
                date = item.optString("date"),
                timestamp = item.optLong("timestamp"),
                title = item.optString("title"),
                previous = if (item.isNull("previous")) null else item.optInt("previous"),
                comment = item.optString("comment"),
                counted = item.optBoolean("counted", true)
            )
        }
    }

    private fun homeworkJson(list: List<HomeworkItem>): JSONArray = JSONArray().apply {
        list.forEach { item ->
            put(JSONObject().apply {
                put("subject", item.subject)
                put("task", item.task)
                put("due", item.due)
                put("done", item.done)
                put("id", item.id)
                put("files", JSONArray().apply {
                    item.files.forEach { file ->
                        put(JSONObject().apply {
                            put("name", file.name)
                            put("url", file.url)
                            put("homeworkId", file.homeworkId)
                        })
                    }
                })
            })
        }
    }

    private fun homeworkFrom(array: JSONArray?): List<HomeworkItem> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val filesArray = item.optJSONArray("files")
            val files = if (filesArray == null) emptyList() else {
                (0 until filesArray.length()).mapNotNull { fileIndex ->
                    val file = filesArray.optJSONObject(fileIndex) ?: return@mapNotNull null
                    HwFile(
                        name = file.optString("name"),
                        url = file.optString("url"),
                        homeworkId = file.optInt("homeworkId", 0)
                    )
                }
            }
            HomeworkItem(
                subject = item.optString("subject"),
                task = item.optString("task"),
                due = item.optString("due"),
                done = item.optBoolean("done"),
                id = item.optInt("id", 0),
                files = files
            )
        }
    }

    private fun homeworkDaysJson(list: List<HomeworkDay>): JSONArray = JSONArray().apply {
        list.forEach { day ->
            put(JSONObject().apply {
                put("key", day.key)
                put("label", day.label)
                put("items", homeworkJson(day.items))
            })
        }
    }

    private fun homeworkDaysFrom(array: JSONArray?): List<HomeworkDay> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            HomeworkDay(
                key = item.optString("key"),
                label = item.optString("label"),
                items = homeworkFrom(item.optJSONArray("items"))
            )
        }
    }

    private fun finalSubjectsJson(list: List<FinalSubject>): JSONArray = JSONArray().apply {
        list.forEach { subject ->
            put(JSONObject().apply {
                put("subject", subject.subject)
                put("marks", JSONArray().apply {
                    subject.marks.forEach { mark ->
                        put(JSONObject().apply {
                            put("period", mark.period)
                            put("value", mark.value)
                            put("comment", mark.comment)
                        })
                    }
                })
            })
        }
    }

    private fun finalSubjectsFrom(array: JSONArray?): List<FinalSubject> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val marksArray = item.optJSONArray("marks")
            val marks = if (marksArray == null) emptyList() else {
                (0 until marksArray.length()).mapNotNull { markIndex ->
                    val mark = marksArray.optJSONObject(markIndex) ?: return@mapNotNull null
                    FinalMark(
                        period = mark.optString("period"),
                        value = mark.optString("value"),
                        comment = mark.optString("comment")
                    )
                }
            }
            FinalSubject(
                subject = item.optString("subject"),
                marks = marks
            )
        }
    }

    private fun periodsJson(list: List<ElJurApi.StudentPeriod>): JSONArray = JSONArray().apply {
        list.forEach { period ->
            put(JSONObject().apply {
                put("id", period.id)
                put("title", period.title)
                put("start", period.start)
                put("end", period.end)
                put("days", period.days)
                put("disabled", period.disabled)
            })
        }
    }

    private fun periodsFrom(array: JSONArray?): List<ElJurApi.StudentPeriod> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id")
            if (id.isBlank()) return@mapNotNull null
            ElJurApi.StudentPeriod(
                id = id,
                title = item.optString("title").ifBlank { id },
                start = item.optString("start"),
                end = item.optString("end"),
                days = item.optString("days"),
                disabled = item.optBoolean("disabled", false)
            )
        }
    }

    private fun scheduleJson(list: List<ElJurApi.DaySchedule>): JSONArray = JSONArray().apply {
        list.forEach { day ->
            put(JSONObject().apply {
                put("key", day.key)
                put("title", day.title)
                put("label", day.label)
                put("lessons", lessonsJson(day.lessons))
            })
        }
    }

    private fun scheduleFrom(array: JSONArray?): List<ElJurApi.DaySchedule> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            ElJurApi.DaySchedule(
                key = item.optString("key"),
                title = item.optString("title"),
                label = item.optString("label"),
                lessons = lessonsFrom(item.optJSONArray("lessons"))
            )
        }
    }
}
