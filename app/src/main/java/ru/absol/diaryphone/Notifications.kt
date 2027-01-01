package ru.absol.diaryphone

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.json.JSONArray

/**
 * Фоновая проверка дневника и локальные уведомления о новых оценках,
 * письмах и изменениях домашнего задания.
 *
 * Работает через AlarmManager + BroadcastReceiver, без сторонних библиотек.
 */
object DiaryNotifications {
    const val CHANNEL_ID = "diary_updates"
    const val PREFS = "eljur_phone"

    const val KEY_ENABLED = "notify_enabled"
    const val KEY_INTERVAL = "notify_interval_min"
    const val KEY_GRADES = "notify_grades"
    const val KEY_HOMEWORK = "notify_homework"
    const val KEY_MESSAGES = "notify_messages"
    const val KEY_SEEDED = "notify_seeded"
    const val KEY_SEEN_MARKS = "notify_seen_marks"
    const val KEY_SEEN_MESSAGES = "notify_seen_messages"
    const val KEY_SEEN_HOMEWORK = "notify_seen_homework"
    const val KEY_LAST_CHECK = "notify_last_check"

    const val EXTRA_TAB = "diary_open_tab"
    const val EXTRA_SUBJECT = "diary_open_subject"
    const val EXTRA_COMPOSE = "diary_open_compose"
    const val EXTRA_DAY = "diary_open_day"
    const val EXTRA_UPDATE = "diary_open_update"

    val intervals = listOf(
        2 to "2 мин",
        5 to "5 мин",
        15 to "15 мин",
        30 to "30 мин",
        60 to "1 ч",
        180 to "3 ч",
        360 to "6 ч"
    )

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Обновления дневника",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Новые оценки, сообщения и изменения домашнего задания"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    private fun contentIntent(context: Context, tab: Int, subject: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TAB, tab)
            if (!subject.isNullOrBlank()) putExtra(EXTRA_SUBJECT, subject)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notify(
        context: Context,
        id: Int,
        title: String,
        text: String,
        bigText: String = text,
        tab: Int,
        subject: String? = null
    ) {
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_message)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(contentIntent(context, tab, subject, id))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // На Android 13+ без разрешения просто не показываем уведомление.
        }
    }

    /** Уведомление о новой версии приложения (OTA). Нажатие открывает окно обновления. */
    fun notifyUpdate(context: Context, info: Ota.Info) {
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_UPDATE, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            9901,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = "Дневник ${info.versionName} — нажмите, чтобы обновить"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Доступно обновление")
            .setContentText(text)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    if (info.notes.isNotBlank()) "Дневник ${info.versionName}\n${info.notes}" else text
                )
            )
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(9901, notification)
        } catch (e: SecurityException) {
            // Без разрешения на уведомления просто не показываем.
        }
    }

    /**
     * Фоновая проверка OTA-обновлений: не чаще раза в 30 минут.
     * Если вышла новая версия и о ней ещё не сообщали — показываем уведомление.
     */
    private fun checkOtaUpdate(context: Context, prefs: android.content.SharedPreferences) {
        val now = System.currentTimeMillis()
        val last = prefs.getLong(Ota.KEY_LAST_CHECK, 0L)
        if (now - last in 0 until 30 * 60_000L) return
        prefs.edit().putLong(Ota.KEY_LAST_CHECK, now).apply()
        val (currentCode, _) = Ota.currentVersion(context)
        val info = Ota.fetchLatest() ?: return
        if (info.versionCode <= currentCode) return
        val skipped = prefs.getInt(Ota.KEY_SKIPPED, 0)
        val notified = prefs.getInt(Ota.KEY_NOTIFIED, 0)
        if (info.versionCode == skipped || info.versionCode == notified) return
        notifyUpdate(context, info)
        prefs.edit().putInt(Ota.KEY_NOTIFIED, info.versionCode).apply()
    }

    fun notifyGrade(context: Context, mark: MarkItem) {
        val value = mark.value.trim()
        if (value.isBlank()) return
        val subject = mark.subject.ifBlank { "предмету" }
        val detail = listOf(mark.title, mark.comment)
            .filter { it.isNotBlank() && it != "Оценка" }
            .distinct()
            .joinToString(" · ")
        notify(
            context = context,
            id = ("grade:" + markKey(mark)).hashCode(),
            title = "Новая оценка",
            text = "$value по $subject",
            bigText = if (detail.isNotBlank()) "$value по $subject\n$detail" else "$value по $subject",
            tab = 0,
            subject = mark.subject
        )
    }

    fun notifyMessage(context: Context, message: MessageItem) {
        val from = message.from?.name?.takeIf { it.isNotBlank() } ?: "Новое письмо"
        val subject = message.subject.ifBlank { "(без темы)" }
        val preview = message.preview.takeIf { it.isNotBlank() }
        notify(
            context = context,
            id = ("msg:" + message.id).hashCode(),
            title = "Новое сообщение",
            text = "$from: $subject",
            bigText = if (preview != null) "$from: $subject\n$preview" else "$from: $subject",
            tab = 2
        )
    }

    fun notifyHomework(context: Context, item: HomeworkItem) {
        val subject = item.subject.ifBlank { "Урок" }
        notify(
            context = context,
            id = ("hw:" + subject + "|" + item.id + "|" + item.task).hashCode(),
            title = "Домашнее задание",
            text = "$subject: ${item.task.take(80)}",
            bigText = "$subject\n${item.task}",
            tab = 1
        )
    }

    private fun readSet(prefs: android.content.SharedPreferences, key: String): Set<String> =
        prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()

    private fun saveSet(prefs: android.content.SharedPreferences, key: String, values: Set<String>) {
        // Ограничиваем размер, чтобы prefs не росли бесконечно.
        val limited = values.toList().takeLast(600).toSet()
        prefs.edit().putStringSet(key, limited).apply()
    }

    private fun homeworkKey(item: HomeworkItem): String =
        "${item.subject}|${item.id}|${item.task}"

    fun reset(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_SEEDED)
            .remove(KEY_SEEN_MARKS)
            .remove(KEY_SEEN_MESSAGES)
            .remove(KEY_SEEN_HOMEWORK)
            .apply()
    }

    fun schedule(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        cancel(context)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return
        val minutes = prefs.getInt(KEY_INTERVAL, 60).coerceAtLeast(1)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = alarmIntent(context)
        val intervalMs = minutes * 60_000L
        val firstAt = System.currentTimeMillis() + intervalMs
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            firstAt,
            intervalMs,
            pending
        )
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(alarmIntent(context))
    }

    private fun alarmIntent(context: Context): PendingIntent {
        val intent = Intent(context, BackgroundCheckReceiver::class.java).apply {
            action = BackgroundCheckReceiver.ACTION_CHECK
        }
        return PendingIntent.getBroadcast(
            context,
            4201,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Один проход проверки. Возвращает true, если проверка выполнена (не было ошибки сети).
     */
    fun runCheck(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return false
        val token = prefs.getString("token", null)
        if (token.isNullOrBlank()) return false
        val studentId = prefs.getString(AccountStore.KEY_STUDENT_ID, "") ?: ""
        ElJurApi.configure(prefs.getString("vendor", null))

        // Заодно проверяем OTA-обновления (в фоне, с уведомлением при наличии новой версии).
        try {
            checkOtaUpdate(context, prefs)
        } catch (_: Exception) {
        }

        val seeded = prefs.getBoolean(KEY_SEEDED, false)
        val notifyGrades = prefs.getBoolean(KEY_GRADES, true)
        val notifyHomeworkEnabled = prefs.getBoolean(KEY_HOMEWORK, true)
        val notifyMessagesEnabled = prefs.getBoolean(KEY_MESSAGES, true)

        val fetched = runBlocking {
            try {
                val period = ElJurApi.currentPeriod(token, studentId)
                coroutineScope {
                    val marksAsync = async {
                        try { ElJurApi.marks(token, period.first, period.second).recent } catch (e: Exception) { emptyList() }
                    }
                    val updatesAsync = async {
                        try { ElJurApi.recentUpdates(token, period.first) } catch (e: Exception) { emptyList() }
                    }
                    val messagesAsync = async {
                        try { ElJurApi.messages(token, "inbox", 1, 20).items } catch (e: Exception) { emptyList() }
                    }
                    val diaryAsync = async {
                        try { ElJurApi.diary(token, period.first, period.second) } catch (e: Exception) { null }
                    }
                    val marks = marksAsync.await()
                    val updates = updatesAsync.await()
                    val messages = messagesAsync.await()
                    val diary = diaryAsync.await()
                    val merged = mergeMarks(marks, updates)
                    val homework = diary?.homework
                        ?: diary?.homeworkDays?.firstOrNull { it.key == todayKey() }?.items
                        ?: emptyList()
                    Triple(merged, messages, homework)
                }
            } catch (e: Exception) {
                null
            }
        } ?: return false

        val (marks, messages, homework) = fetched
        val markKeys = marks.map { markKey(it) }.toSet()
        val messageIds = messages.map { it.id }.toSet()
        val homeworkKeys = homework.map { homeworkKey(it) }.toSet()

        if (!seeded) {
            prefs.edit()
                .putBoolean(KEY_SEEDED, true)
                .putStringSet(KEY_SEEN_MARKS, markKeys.toList().takeLast(600).toSet())
                .putStringSet(KEY_SEEN_MESSAGES, messageIds.toList().takeLast(600).toSet())
                .putStringSet(KEY_SEEN_HOMEWORK, homeworkKeys.toList().takeLast(600).toSet())
                .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
                .apply()
            return true
        }

        val seenMarks = readSet(prefs, KEY_SEEN_MARKS)
        val seenMessages = readSet(prefs, KEY_SEEN_MESSAGES)
        val seenHomework = readSet(prefs, KEY_SEEN_HOMEWORK)

        // Новые оценки: показываем только числовые оценки.
        val freshMarks = if (notifyGrades) {
            marks
                .filter { markKey(it) !in seenMarks }
                .filter { it.numericValue != null }
                .distinctBy { markKey(it) }
                .take(6)
        } else {
            emptyList()
        }
        freshMarks.forEach { DiaryNotifications.notifyGrade(context, it) }

        // Новые входящие письма.
        val freshMessages = if (notifyMessagesEnabled) {
            messages
                .filter { it.id !in seenMessages }
                .take(4)
        } else {
            emptyList()
        }
        freshMessages.forEach { DiaryNotifications.notifyMessage(context, it) }

        // Новые или изменённые задания на сегодня.
        val freshHomework = if (notifyHomeworkEnabled) {
            homework
                .filter { homeworkKey(it) !in seenHomework }
                .distinctBy { homeworkKey(it) }
                .take(4)
        } else {
            emptyList()
        }
        freshHomework.forEach { DiaryNotifications.notifyHomework(context, it) }

        prefs.edit()
            .putStringSet(KEY_SEEN_MARKS, (seenMarks + markKeys).toList().takeLast(600).toSet())
            .putStringSet(KEY_SEEN_MESSAGES, (seenMessages + messageIds).toList().takeLast(600).toSet())
            .putStringSet(KEY_SEEN_HOMEWORK, (seenHomework + homeworkKeys).toList().takeLast(600).toSet())
            .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
            .apply()
        return true
    }

    private fun todayKey(): String {
        val format = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT)
        return format.format(java.util.Date())
    }
}

class BackgroundCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        Thread {
            try {
                DiaryNotifications.runCheck(context.applicationContext)
            } catch (e: Exception) {
                // Тихо игнорируем сетевые ошибки фоновой проверки.
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_CHECK = "ru.absol.diaryphone.BACKGROUND_CHECK"
    }
}

/** После перезагрузки заново планируем фоновую проверку. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            DiaryNotifications.schedule(context.applicationContext)
            HomeworkReminders.reschedule(context.applicationContext)
        }
    }
}
