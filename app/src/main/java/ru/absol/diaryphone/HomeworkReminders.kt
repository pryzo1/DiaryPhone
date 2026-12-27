package ru.absol.diaryphone

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Распознаёт в тексте домашнего задания контрольную/тест/зачёт и подобные работы,
 * для которых полезно напомнить заранее. Возвращает короткое название или null.
 */
fun detectControlWork(text: String): String? {
    if (text.isBlank()) return null
    val normalized = text.lowercase(Locale.ROOT).replace("ё", "е")
    return when {
        normalized.contains("контрольн") ||
            Regex("(^|[^a-zа-я])к\\s*/\\s*р([^a-zа-я]|$)").containsMatchIn(normalized) -> "Контрольная"
        normalized.contains("проверочн") -> "Проверочная"
        normalized.contains("самостоятельн") -> "Самостоятельная"
        normalized.contains("диктант") -> "Диктант"
        normalized.contains("изложени") -> "Изложение"
        normalized.contains("сочинени") -> "Сочинение"
        normalized.contains("зачет") -> "Зачёт"
        normalized.contains("тест") -> "Тест"
        normalized.contains("экзамен") -> "Экзамен"
        Regex("(^|[^a-zа-я])впр([^a-zа-я]|$)").containsMatchIn(normalized) -> "ВПР"
        normalized.contains("мцко") -> "МЦКО"
        normalized.contains("защит") && normalized.contains("проект") -> "Защита проекта"
        else -> null
    }
}

data class ReminderToggleResult(
    val ok: Boolean,
    val active: Boolean,
    val message: String
)

/**
 * Умные напоминания о контрольных работах: за день (в 18:00) или утром (в 07:30).
 * Хранятся в SharedPreferences, будятся AlarmManager и переживают перезагрузку.
 */
object HomeworkReminders {
    const val PREFS = "eljur_phone"
    private const val KEY_REMINDERS = "smart_reminders_v1"

    const val CHANNEL_ID = "study_reminders"
    const val ACTION_REMIND = "ru.absol.diaryphone.HOMEWORK_REMINDER"
    const val EXTRA_DAY = "day_key"
    const val EXTRA_SUBJECT = "subject"
    const val EXTRA_TASK = "task"
    const val EXTRA_MODE = "mode"

    const val MODE_DAY_BEFORE = "day_before"
    const val MODE_MORNING = "morning"

    private const val DAY_BEFORE_HOUR = 18
    private const val MORNING_HOUR = 7
    private const val MORNING_MINUTE = 30

    private data class Entry(
        val dayKey: String,
        val subject: String,
        val task: String,
        val mode: String,
        val triggerAt: Long
    )

    fun key(dayKey: String, item: HomeworkItem, mode: String): String =
        key(dayKey, item.subject, item.task, mode)

    fun key(dayKey: String, subject: String, task: String, mode: String): String =
        "$dayKey|$mode|$subject|$task"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readEntries(context: Context): MutableList<Entry> {
        val result = mutableListOf<Entry>()
        try {
            val raw = prefs(context).getString(KEY_REMINDERS, null) ?: return result
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val dayKey = obj.optString("dayKey")
                val subject = obj.optString("subject")
                val task = obj.optString("task")
                val mode = obj.optString("mode")
                val triggerAt = obj.optLong("triggerAt", 0L)
                if (dayKey.isNotBlank() && mode.isNotBlank() && triggerAt > 0L) {
                    result.add(Entry(dayKey, subject, task, mode, triggerAt))
                }
            }
        } catch (e: Exception) {
            // Повреждённый список напоминаний просто игнорируем.
        }
        return result
    }

    private fun writeEntries(context: Context, entries: List<Entry>) {
        try {
            val array = JSONArray()
            entries.forEach { entry ->
                array.put(JSONObject().apply {
                    put("dayKey", entry.dayKey)
                    put("subject", entry.subject)
                    put("task", entry.task)
                    put("mode", entry.mode)
                    put("triggerAt", entry.triggerAt)
                })
            }
            prefs(context).edit().putString(KEY_REMINDERS, array.toString()).apply()
        } catch (e: Exception) {
            // ignore
        }
    }

    fun keys(context: Context): Set<String> =
        readEntries(context).map { key(it.dayKey, it.subject, it.task, it.mode) }.toSet()

    fun isActive(context: Context, dayKey: String, item: HomeworkItem, mode: String): Boolean =
        readEntries(context).any { it.matches(dayKey, item.subject, item.task, mode) }

    private fun Entry.matches(dayKey: String, subject: String, task: String, mode: String): Boolean =
        this.dayKey == dayKey && this.subject == subject && this.task == task && this.mode == mode

    /** Можно ли ещё поставить напоминание в выбранный момент (время не прошло). */
    fun isFuture(dayKey: String, mode: String): Boolean {
        val at = targetTime(dayKey, mode) ?: return false
        return at > System.currentTimeMillis()
    }

    /** Время срабатывания: за день в 18:00 или утром в 07:30. */
    private fun targetTime(dayKey: String, mode: String): Long? {
        val parsed = try {
            SimpleDateFormat("yyyyMMdd", Locale.ROOT).apply { isLenient = false }.parse(dayKey)
        } catch (e: Exception) {
            null
        } ?: return null
        val calendar = Calendar.getInstance().apply {
            time = parsed
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (mode == MODE_DAY_BEFORE) {
            calendar.add(Calendar.DAY_OF_YEAR, -1)
            calendar.set(Calendar.HOUR_OF_DAY, DAY_BEFORE_HOUR)
            calendar.set(Calendar.MINUTE, 0)
        } else {
            calendar.set(Calendar.HOUR_OF_DAY, MORNING_HOUR)
            calendar.set(Calendar.MINUTE, MORNING_MINUTE)
        }
        return calendar.timeInMillis
    }

    fun toggle(
        context: Context,
        dayKey: String,
        item: HomeworkItem,
        mode: String
    ): ReminderToggleResult {
        val entries = readEntries(context)
        val existing = entries.firstOrNull { it.matches(dayKey, item.subject, item.task, mode) }
        if (existing != null) {
            cancelAlarm(context, existing)
            entries.remove(existing)
            writeEntries(context, entries)
            return ReminderToggleResult(ok = true, active = false, message = "Напоминание убрано")
        }

        val at = targetTime(dayKey, mode)
            ?: return ReminderToggleResult(false, false, "Не удалось определить дату напоминания")
        if (at <= System.currentTimeMillis()) {
            val message = if (mode == MODE_DAY_BEFORE) {
                "Время напоминания за день уже прошло"
            } else {
                "Утро этого дня уже прошло"
            }
            return ReminderToggleResult(false, false, message)
        }

        val entry = Entry(dayKey, item.subject, item.task, mode, at)
        entries.add(entry)
        writeEntries(context, entries)
        scheduleAlarm(context, entry)
        val whenText = SimpleDateFormat("d MMMM, HH:mm", Locale("ru")).format(Date(at))
        return ReminderToggleResult(ok = true, active = true, message = "Напомним $whenText")
    }

    private fun requestCode(entry: Entry): Int =
        ("rem|${entry.dayKey}|${entry.mode}|${entry.subject}|${entry.task}").hashCode()

    private fun alarmIntent(context: Context, entry: Entry): Intent =
        Intent(context, HomeworkReminderReceiver::class.java).apply {
            action = ACTION_REMIND
            putExtra(EXTRA_DAY, entry.dayKey)
            putExtra(EXTRA_SUBJECT, entry.subject)
            putExtra(EXTRA_TASK, entry.task)
            putExtra(EXTRA_MODE, entry.mode)
        }

    private fun alarmPendingIntent(context: Context, entry: Entry): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(entry),
            alarmIntent(context, entry),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun scheduleAlarm(context: Context, entry: Entry) {
        ensureChannel(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = alarmPendingIntent(context, entry)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAt, pending)
            } else {
                manager.set(AlarmManager.RTC_WAKEUP, entry.triggerAt, pending)
            }
        } catch (e: Exception) {
            // Если системный будильник недоступен, напоминание просто не сработает.
        }
    }

    private fun cancelAlarm(context: Context, entry: Entry) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            manager.cancel(alarmPendingIntent(context, entry))
        } catch (e: Exception) {
            // ignore
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Напоминания о контрольных",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Напоминания о контрольных, тестах и зачётах из домашнего задания"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    /** Перепланирует будущие напоминания (после перезагрузки/обновления приложения). */
    fun reschedule(context: Context) {
        val entries = readEntries(context)
        val now = System.currentTimeMillis()
        val alive = entries.filter { it.triggerAt > now }
        if (alive.size != entries.size) writeEntries(context, alive)
        alive.forEach { scheduleAlarm(context, it) }
    }

    /** Убирает все напоминания и отменяет их будильники (например, при выходе из аккаунта). */
    fun clear(context: Context) {
        val entries = readEntries(context)
        entries.forEach { cancelAlarm(context, it) }
        prefs(context).edit().remove(KEY_REMINDERS).apply()
    }

    /** Вызывается из BroadcastReceiver в момент срабатывания будильника. */
    fun fire(
        context: Context,
        dayKey: String,
        subject: String,
        task: String,
        mode: String
    ) {
        // Показываем, только если напоминание всё ещё активно (пользователь не отменил его).
        val entries = readEntries(context)
        val entry = entries.firstOrNull { it.matches(dayKey, subject, task, mode) } ?: return
        entries.remove(entry)
        writeEntries(context, entries)
        showNotification(context, dayKey, subject, task, mode)
    }

    private fun showNotification(
        context: Context,
        dayKey: String,
        subject: String,
        task: String,
        mode: String
    ) {
        ensureChannel(context)
        val kind = detectControlWork(task) ?: "Проверочная"
        val whenWord = if (mode == MODE_DAY_BEFORE) "Завтра" else "Сегодня"
        val subjectLabel = subject.ifBlank { "Урок" }
        val title = "$whenWord: $kind · $subjectLabel"
        val body = task.take(300)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DiaryNotifications.EXTRA_TAB, 1)
            putExtra(DiaryNotifications.EXTRA_DAY, dayKey)
        }
        val pending = PendingIntent.getActivity(
            context,
            ("rem_notify|" + key(dayKey, subject, task, mode)).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(title)
            .setContentText("$subjectLabel: $body")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$subjectLabel\n$body"))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(("smart:" + key(dayKey, subject, task, mode)).hashCode(), notification)
        } catch (e: SecurityException) {
            // На Android 13+ без разрешения уведомление просто не показывается.
        }
    }
}

class HomeworkReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || intent.action != HomeworkReminders.ACTION_REMIND) return
        val dayKey = intent.getStringExtra(HomeworkReminders.EXTRA_DAY) ?: return
        val subject = intent.getStringExtra(HomeworkReminders.EXTRA_SUBJECT).orEmpty()
        val task = intent.getStringExtra(HomeworkReminders.EXTRA_TASK).orEmpty()
        val mode = intent.getStringExtra(HomeworkReminders.EXTRA_MODE) ?: return
        try {
            HomeworkReminders.fire(context.applicationContext, dayKey, subject, task, mode)
        } catch (e: Exception) {
            // Не роняем ресивер из-за неожиданной ошибки.
        }
    }
}
