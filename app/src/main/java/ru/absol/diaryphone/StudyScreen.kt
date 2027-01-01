package ru.absol.diaryphone

import android.Manifest
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

private data class StudyDay(
    val key: String,
    val label: String,
    val lessons: List<Lesson>,
    val homework: List<HomeworkItem>
)

private data class PendingReminder(
    val dayKey: String,
    val item: HomeworkItem,
    val mode: String
)

/** Объединённый раздел: расписание и домашнее задание на выбранный день. */
@Composable
fun StudyScreen(
    schedule: List<ElJurApi.DaySchedule> = DemoData.schedule,
    lessons: List<Lesson> = DemoData.lessons,
    homeworkDays: List<HomeworkDay> = DemoData.homeworkDays,
    homework: List<HomeworkItem> = DemoData.homework,
    marks: List<MarkItem> = DemoData.recentMarks,
    isReal: Boolean = false,
    focusDay: String? = null,
    onFocusHandled: () -> Unit = {},
    wide: Boolean = false
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("eljur_phone", Context.MODE_PRIVATE) }
    // Отметки «выполнено» храним отдельно для каждого аккаунта.
    val accountToken = prefs.getString("token", null)
    val accountStudentId = prefs.getString(AccountStore.KEY_STUDENT_ID, null)
    val donePrefsKey = remember(accountToken, accountStudentId) {
        homeworkDonePrefsKey(accountToken, accountStudentId)
    }
    var doneKeys by remember(donePrefsKey) {
        mutableStateOf(
            prefs.getStringSet(donePrefsKey, null)?.toSet()
                ?: if (accountStudentId.isNullOrBlank()) {
                    prefs.getStringSet("hw_done", emptySet())?.toSet() ?: emptySet()
                } else {
                    emptySet()
                }
        )
    }

    val todayKey = remember { currentTodayKey() }
    val days = remember(schedule, lessons, homeworkDays, homework, isReal, todayKey) {
        buildStudyDays(schedule, lessons, homeworkDays, homework, isReal, todayKey)
    }
    // Отметки по дням считаем один раз на весь экран, а не при каждом выборе дня.
    val marksByDay = remember(marks) {
        marks
            .asSequence()
            .filter { it.timestamp > 0L }
            .sortedBy { it.timestamp }
            .groupBy { markDayKey(it.timestamp) }
    }
    val selectorDays = remember(days) { days.map { it.key to it.label } }
    val initialKey = remember(days) { pickInitialDay(days, todayKey) }
    var selectedKey by remember(days) { mutableStateOf(initialKey) }

    // Переход к нужному дню из поиска или уведомления-напоминания.
    LaunchedEffect(focusDay, days) {
        val target = focusDay ?: return@LaunchedEffect
        if (days.any { it.key == target }) selectedKey = target
        onFocusHandled()
    }

    val selected = days.firstOrNull { it.key == selectedKey } ?: days.firstOrNull()
    if (selected == null) {
        EmptyState(R.drawable.ic_calendar, "Расписание пустое", "Потяните вниз или нажмите обновить")
        return
    }

    var previewFile by remember { mutableStateOf<HwFile?>(null) }

    fun keyFor(dayKey: String, item: HomeworkItem): String =
        "$dayKey|${item.subject}|${item.task}"

    fun toggle(dayKey: String, item: HomeworkItem) {
        val key = keyFor(dayKey, item)
        doneKeys = if (key in doneKeys) doneKeys - key else doneKeys + key
        prefs.edit().putStringSet(donePrefsKey, doneKeys).apply()
    }

    // На Android 8–9 для записи в «Загрузки» нужно разрешение на хранилище.
    var pendingDownload by remember { mutableStateOf<HwFile?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val file = pendingDownload
        pendingDownload = null
        if (file != null) {
            if (granted) {
                downloadAttachment(context, file)
            } else {
                Toast.makeText(context, "Нет доступа к папке «Загрузки»", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun startDownload(file: HwFile) {
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingDownload = file
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            downloadAttachment(context, file)
        }
    }

    // Умные напоминания о контрольных/тестах/зачётах.
    var reminderKeys by remember { mutableStateOf(HomeworkReminders.keys(context)) }
    var pendingReminder by remember { mutableStateOf<PendingReminder?>(null) }

    fun applyReminderToggle(dayKey: String, item: HomeworkItem, mode: String) {
        val result = HomeworkReminders.toggle(context, dayKey, item, mode)
        reminderKeys = HomeworkReminders.keys(context)
        Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
    }

    val reminderPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingReminder
        pendingReminder = null
        if (granted && pending != null) {
            applyReminderToggle(pending.dayKey, pending.item, pending.mode)
        } else if (!granted) {
            Toast.makeText(
                context,
                "Без разрешения напоминание не покажется",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun startReminderToggle(dayKey: String, item: HomeworkItem, mode: String) {
        val active = HomeworkReminders.key(dayKey, item, mode) in reminderKeys
        val needsPermission = !active &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingReminder = PendingReminder(dayKey, item, mode)
            reminderPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            applyReminderToggle(dayKey, item, mode)
        }
    }

    val dayPage: @Composable (StudyDay) -> Unit = { day ->
        StudyDayList(
            day = day,
            dayMarks = marksByDay[day.key].orEmpty(),
            todayKey = todayKey,
            doneKeys = doneKeys,
            keyFor = { item -> keyFor(day.key, item) },
            onToggle = { item -> toggle(day.key, item) },
            onDownload = { file -> startDownload(file) },
            onPreview = { file -> previewFile = file },
            reminderKeys = reminderKeys,
            onToggleReminder = { item, mode -> startReminderToggle(day.key, item, mode) }
        )
    }

    if (wide) {
        // На широком экране: слева список дней, справа уроки и ДЗ выбранного дня.
        Row(Modifier.fillMaxSize()) {
            StudyDaysSidebar(
                days = days,
                selectedKey = selected.key,
                todayKey = todayKey,
                doneCountFor = { day -> day.homework.count { keyFor(day.key, it) in doneKeys } },
                onSelect = { selectedKey = it },
                modifier = Modifier.width(230.dp).fillMaxHeight()
            )
            StudyDaySwitcher(
                days = days,
                selected = selected,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                dayContent = dayPage
            )
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            WeekDaySelector(
                days = selectorDays,
                selectedKey = selected.key,
                onSelect = { selectedKey = it },
                todayKey = todayKey,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp)
            )
            StudyDaySwitcher(
                days = days,
                selected = selected,
                modifier = Modifier.weight(1f),
                dayContent = dayPage
            )
        }
    }

    previewFile?.let { file ->
        AttachmentPreviewDialog(
            file = file,
            onDismiss = { previewFile = null },
            onDownload = { pending -> startDownload(pending) }
        )
    }
}

/** Плавная смена дня по нажатию на переключатель (без свайпов). */
@Composable
private fun StudyDaySwitcher(
    days: List<StudyDay>,
    selected: StudyDay,
    modifier: Modifier = Modifier,
    dayContent: @Composable (StudyDay) -> Unit
) {
    AnimatedContent(
        targetState = selected.key,
        transitionSpec = {
            val from = days.indexOfFirst { it.key == initialState }
            val to = days.indexOfFirst { it.key == targetState }
            val forward = to >= from
            (fadeIn(tween(180)) + slideInHorizontally(tween(220)) {
                if (forward) it / 6 else -it / 6
            }) togetherWith
                (fadeOut(tween(140)) + slideOutHorizontally(tween(220)) {
                    if (forward) -it / 6 else it / 6
                })
        },
        modifier = modifier,
        label = "study_day"
    ) { key ->
        dayContent(days.firstOrNull { it.key == key } ?: selected)
    }
}

@Composable
private fun StudyDaysSidebar(
    days: List<StudyDay>,
    selectedKey: String,
    todayKey: String,
    doneCountFor: (StudyDay) -> Int,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DiaryColors.current
    val listState = rememberLazyListState()
    val selectedIndex = days.indexOfFirst { it.key == selectedKey }
    // Автопрокрутка списка дат к выбранному (или текущему) дню.
    LaunchedEffect(days, selectedKey) {
        if (selectedIndex >= 0) {
            listState.animateScrollToItem(selectedIndex + 1, scrollOffset = -24)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 8.dp)
    ) {
        item {
            Text(
                "ДНИ",
                color = colors.textMuted,
                fontSize = 10.ssp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
            )
        }
        itemsIndexed(days, key = { _, day -> day.key }) { _, day ->
            val selected = day.key == selectedKey
            val today = day.key == todayKey
            val doneCount = doneCountFor(day)
            Column(
                Modifier
                    .fillMaxWidth()
                    .glassSurface(diaryShape(18), selected)
                    .clickable { onSelect(day.key) }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        day.label,
                        color = if (selected) colors.onAccent else colors.accentLight,
                        fontSize = 11.ssp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                if (selected) colors.onAccent.copy(alpha = 0.16f)
                                else colors.accent.copy(alpha = 0.14f)
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        dateTitle(day.key).substringAfter(", ", day.key),
                        color = if (selected) colors.onAccent else colors.text,
                        fontSize = 13.ssp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        day.homework.isNotEmpty() -> "ДЗ: $doneCount из ${day.homework.size}"
                        day.lessons.isNotEmpty() -> "Уроков: ${day.lessons.size}"
                        else -> "Нет уроков"
                    } + if (today) " · сегодня" else "",
                    color = if (selected) colors.onAccent.copy(alpha = 0.86f) else colors.textMuted,
                    fontSize = 10.ssp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StudyDayList(
    day: StudyDay,
    dayMarks: List<MarkItem>,
    todayKey: String,
    doneKeys: Set<String>,
    keyFor: (HomeworkItem) -> String,
    onToggle: (HomeworkItem) -> Unit,
    onDownload: (HwFile) -> Unit,
    onPreview: (HwFile) -> Unit,
    reminderKeys: Set<String>,
    onToggleReminder: (HomeworkItem, String) -> Unit
) {
    val nowMinutes = remember { currentMinutes() }
    val currentIndex = if (day.key == todayKey) {
        day.lessons.indexOfFirst { parseMinutes(it.end) > nowMinutes }
    } else {
        -1
    }
    val doneCount = day.homework.count { keyFor(it) in doneKeys }
    // Оценки, неявки и опоздания этого дня, сгруппированные по предмету.
    val dayMarksBySubject = remember(dayMarks) {
        dayMarks.groupBy { normalizeSubjectName(it.subject) }
    }
    // ДЗ раскладываем прямо по урокам дня; то, что не совпало с уроком, покажем ниже.
    val homeworkMap = remember(day) { mapHomeworkToLessons(day.lessons, day.homework) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { StudyDayHeader(day, todayKey, doneCount) }
        if (day.lessons.isEmpty()) {
            item {
                EmptyState(
                    icon = R.drawable.ic_calendar,
                    title = "Нет уроков",
                    subtitle = if (day.key == todayKey) "Можно отдохнуть 🎉" else "В этот день уроков нет"
                )
            }
        } else {
            itemsIndexed(day.lessons) { index, lesson ->
                val start = parseMinutes(lesson.start)
                val end = parseMinutes(lesson.end)
                val isNow = index == currentIndex && nowMinutes in start until end
                val isNext = index == currentIndex && nowMinutes < start
                val lessonMarks = marksForSubject(dayMarksBySubject, lesson.subject)
                val lessonHomework = homeworkMap.byLesson[index].orEmpty()
                LessonTimelineCard(
                    lesson = lesson,
                    number = index + 1,
                    isNow = isNow,
                    isNext = isNext,
                    showGrade = day.key == todayKey,
                    marks = lessonMarks,
                    homeworkCount = lessonHomework.size
                ) {
                    lessonHomework.forEach { item ->
                        LessonHomeworkBlock(
                            item = item,
                            dayKey = day.key,
                            done = keyFor(item) in doneKeys,
                            reminderKeys = reminderKeys,
                            onToggle = { onToggle(item) },
                            onToggleReminder = { mode -> onToggleReminder(item, mode) },
                            onDownload = onDownload,
                            onPreview = onPreview
                        )
                    }
                }
            }
        }

        // ДЗ, для которого в этот день не нашлось урока (например, перенос или нет расписания).
        val unattached = homeworkMap.unmatched
        if (unattached.isNotEmpty()) {
            item {
                SectionHeader(
                    "Домашнее задание",
                    trailing = if (day.lessons.isEmpty()) {
                        "$doneCount из ${day.homework.size}"
                    } else {
                        "без урока"
                    }
                )
            }
            itemsIndexed(unattached) { _, item ->
                HomeworkTaskCard(
                    item = item,
                    dayKey = day.key,
                    done = keyFor(item) in doneKeys,
                    reminderKeys = reminderKeys,
                    onToggle = { onToggle(item) },
                    onToggleReminder = { mode -> onToggleReminder(item, mode) },
                    onDownload = onDownload,
                    onPreview = onPreview
                )
            }
        }
    }
}

@Composable
private fun StudyDayHeader(day: StudyDay, todayKey: String, doneCount: Int) {
    val colors = DiaryColors.current
    val isToday = day.key == todayKey
    GlassCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        dateTitle(day.key),
                        color = colors.text,
                        fontSize = 19.ssp,
                        fontWeight = FontWeight.Bold
                    )
                    if (isToday) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "сегодня",
                            color = colors.mint,
                            fontSize = 10.ssp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(colors.mint.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                val lessonsLine = if (day.lessons.isEmpty()) {
                    "Уроков нет"
                } else {
                    "${day.lessons.size} уроков · ${day.lessons.first().start}–${day.lessons.last().end}"
                }
                val homeworkLine = when {
                    day.homework.isEmpty() -> "ДЗ нет"
                    doneCount > 0 -> "ДЗ: $doneCount из ${day.homework.size} готово"
                    else -> "ДЗ: ${day.homework.size}"
                }
                Text(
                    "$lessonsLine · $homeworkLine",
                    color = colors.textMuted,
                    fontSize = 12.ssp
                )
            }
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_calendar),
                    contentDescription = null,
                    tint = colors.accentLight,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/** Копирует задание в буфер обмена; если передан день — добавляет дату и предмет. */
fun copyTaskText(context: Context, item: HomeworkItem, dayKey: String? = null) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val text = buildString {
        if (!dayKey.isNullOrBlank()) {
            val date = dateTitle(dayKey)
            if (date.isNotBlank()) {
                append(date)
                append("\n")
            }
        }
        if (item.subject.isNotBlank()) {
            append(item.subject)
            append("\n")
        }
        append(item.task)
    }
    clipboard.setPrimaryClip(
        ClipData.newPlainText(item.subject.ifBlank { "Домашнее задание" }, text)
    )
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Задание скопировано", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun rememberTaskText(task: String, done: Boolean): AnnotatedString {
    val colors = DiaryColors.current
    return remember(task, colors.accentLight, done) {
        linkifyTask(
            text = task,
            linkColor = colors.accentLight,
            linkDecoration = if (done) TextDecoration.LineThrough else TextDecoration.Underline
        )
    }
}

/** Напоминания и вложения задания — общие для блока в карточке урока и отдельной карточки ДЗ. */
@Composable
private fun HomeworkExtras(
    item: HomeworkItem,
    dayKey: String,
    controlLabel: String?,
    reminderKeys: Set<String>,
    onToggleReminder: (String) -> Unit,
    onDownload: (HwFile) -> Unit,
    onPreview: (HwFile) -> Unit
) {
    val colors = DiaryColors.current
    val beforeKey = remember(dayKey, item.subject, item.task) {
        HomeworkReminders.key(dayKey, item, HomeworkReminders.MODE_DAY_BEFORE)
    }
    val morningKey = remember(dayKey, item.subject, item.task) {
        HomeworkReminders.key(dayKey, item, HomeworkReminders.MODE_MORNING)
    }
    val beforeActive = beforeKey in reminderKeys
    val morningActive = morningKey in reminderKeys
    val beforeAvailable = remember(dayKey) {
        HomeworkReminders.isFuture(dayKey, HomeworkReminders.MODE_DAY_BEFORE)
    }
    val morningAvailable = remember(dayKey) {
        HomeworkReminders.isFuture(dayKey, HomeworkReminders.MODE_MORNING)
    }
    if (controlLabel != null &&
        (beforeActive || morningActive || beforeAvailable || morningAvailable)
    ) {
        Spacer(Modifier.height(9.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (beforeActive || beforeAvailable) {
                ReminderChip(
                    label = "За день · 18:00",
                    active = beforeActive,
                    onClick = { onToggleReminder(HomeworkReminders.MODE_DAY_BEFORE) }
                )
            }
            if (morningActive || morningAvailable) {
                ReminderChip(
                    label = "Утром · 07:30",
                    active = morningActive,
                    onClick = { onToggleReminder(HomeworkReminders.MODE_MORNING) }
                )
            }
        }
    }
    if (item.files.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item.files.forEach { file ->
                AttachmentPreviewRow(
                    file = file,
                    onOpen = {
                        if (isPreviewableAttachment(file)) onPreview(file) else onDownload(file)
                    },
                    onDownload = { onDownload(file) },
                    compact = true
                )
            }
        }
    }
}

/** ДЗ прямо внутри карточки урока: тап — выполнено, долгое нажатие — копировать текст. */
@Composable
private fun LessonHomeworkBlock(
    item: HomeworkItem,
    dayKey: String,
    done: Boolean,
    reminderKeys: Set<String>,
    onToggle: () -> Unit,
    onToggleReminder: (String) -> Unit,
    onDownload: (HwFile) -> Unit,
    onPreview: (HwFile) -> Unit
) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    val controlLabel = remember(item.task) { detectControlWork(item.task) }
    val taskText = rememberTaskText(item.task, done)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(diaryShape(16))
            .background(
                if (done) colors.mint.copy(alpha = 0.08f)
                else colors.accent.copy(alpha = 0.07f)
            )
            .combinedClickable(
                onClick = onToggle,
                onLongClick = { copyTaskText(context, item) }
            )
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (done) colors.mint else colors.track.copy(alpha = 0.4f))
                    .border(
                        1.5.dp,
                        if (done) colors.mint else colors.strokeSoft,
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (done) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = colors.onGrade,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                if (controlLabel != null) {
                    Text(
                        controlLabel,
                        color = colors.yellow,
                        fontSize = 8.ssp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(colors.yellow.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Spacer(Modifier.height(5.dp))
                }
                Text(
                    taskText,
                    color = if (done) colors.textMuted else colors.text,
                    fontSize = 12.ssp,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (done) TextDecoration.LineThrough else null
                )
            }
        }
        HomeworkExtras(
            item = item,
            dayKey = dayKey,
            controlLabel = controlLabel,
            reminderKeys = reminderKeys,
            onToggleReminder = onToggleReminder,
            onDownload = onDownload,
            onPreview = onPreview
        )
    }
}

/** Отдельная карточка задания — для ДЗ, которому не нашлось урока. Тап — выполнено, долгое нажатие — копировать. */
@Composable
private fun HomeworkTaskCard(
    item: HomeworkItem,
    dayKey: String,
    done: Boolean,
    reminderKeys: Set<String>,
    onToggle: () -> Unit,
    onToggleReminder: (String) -> Unit,
    onDownload: (HwFile) -> Unit,
    onPreview: (HwFile) -> Unit
) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    val controlLabel = remember(item.task) { detectControlWork(item.task) }
    val taskText = rememberTaskText(item.task, done)
    Column(
        Modifier
            .fillMaxWidth()
            .glassSurface(diaryShape(22))
            .combinedClickable(
                onClick = onToggle,
                onLongClick = { copyTaskText(context, item) }
            )
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (done) colors.mint else colors.track.copy(alpha = 0.4f))
                    .border(
                        1.5.dp,
                        if (done) colors.mint else colors.strokeSoft,
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (done) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = colors.onGrade,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.subject,
                        color = if (done) colors.textMuted else colors.text,
                        fontSize = 14.ssp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (controlLabel != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            controlLabel,
                            color = colors.yellow,
                            fontSize = 8.ssp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(colors.yellow.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    taskText,
                    color = colors.textMuted,
                    fontSize = 12.ssp,
                    textDecoration = if (done) TextDecoration.LineThrough else null
                )
            }
        }
        HomeworkExtras(
            item = item,
            dayKey = dayKey,
            controlLabel = controlLabel,
            reminderKeys = reminderKeys,
            onToggleReminder = onToggleReminder,
            onDownload = onDownload,
            onPreview = onPreview
        )
    }
}

@Composable
private fun ReminderChip(label: String, active: Boolean, onClick: () -> Unit) {
    val colors = DiaryColors.current
    Row(
        Modifier
            .clip(diaryShape(11))
            .background(
                if (active) colors.mint.copy(alpha = 0.18f)
                else colors.accent.copy(alpha = 0.12f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(if (active) R.drawable.ic_check else R.drawable.ic_bell),
            contentDescription = null,
            tint = if (active) colors.mint else colors.accentLight,
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            label,
            color = if (active) colors.mint else colors.text,
            fontSize = 10.ssp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** Ищет ссылки в тексте задания и делает их кликабельными. */
private val taskUrlRegex = Regex("""(?:https?://|www\.)[^\s<>"«»]+""")

fun linkifyTask(
    text: String,
    linkColor: Color,
    linkDecoration: TextDecoration? = TextDecoration.Underline
): AnnotatedString {
    val matches = taskUrlRegex.findAll(text).toList()
    if (matches.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var last = 0
        matches.forEach { match ->
            val start = match.range.first
            val end = match.range.last + 1
            append(text.substring(last, start))
            val raw = match.value
            val visible = raw.trimEnd('.', ',', ';', ':', '!', '?', ')', '»', '”', '…')
            if (visible.isNotEmpty()) {
                val href = if (visible.startsWith("http://", true) || visible.startsWith("https://", true)) {
                    visible
                } else {
                    "https://$visible"
                }
                withLink(
                    LinkAnnotation.Url(
                        url = href,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = linkDecoration
                            )
                        )
                    )
                ) { append(visible) }
                val trailing = raw.substring(visible.length)
                if (trailing.isNotEmpty()) append(trailing)
            } else {
                append(raw)
            }
            last = end
        }
        append(text.substring(last))
    }
}

/** Скачивает прикреплённый файл в «Загрузки» через системный DownloadManager. */
fun downloadAttachment(context: Context, file: HwFile) {
    val url = file.url.trim()
    if (url.isBlank()) return
    val safeName = file.name
        .replace(Regex("""[\\/:*?"<>|]"""), "_")
        .trim()
        .ifBlank { "file" }
    try {
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(file.name)
            .setDescription("Домашнее задание")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
            // Сервер ElJur отдаёт файлы только с пустым User-Agent.
            .addRequestHeader("User-Agent", "")
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.enqueue(request)
        Toast.makeText(context, "Скачивание: ${file.name}", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        // Если системный загрузчик недоступен — открываем ссылку в браузере.
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e2: Exception) {
            Toast.makeText(context, "Не удалось скачать файл", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun buildStudyDays(
    schedule: List<ElJurApi.DaySchedule>,
    lessons: List<Lesson>,
    homeworkDays: List<HomeworkDay>,
    homework: List<HomeworkItem>,
    isReal: Boolean,
    todayKey: String
): List<StudyDay> {
    if (!isReal) {
        val hwByKey = DemoData.homeworkDays.associateBy { it.key }
        return DemoData.schedule.map { day ->
            StudyDay(
                key = day.key,
                label = day.label,
                lessons = day.lessons,
                homework = hwByKey[day.key]?.items.orEmpty()
            )
        }
    }

    val scheduleByKey = schedule.associateBy { it.key }
    val hwByKey = homeworkDays.associateBy { it.key }
    val keys = (schedule.map { it.key } + homeworkDays.map { it.key } + currentWeekDays().map { it.first }).distinct()
    val start = keys.minOrNull() ?: todayKey
    val end = keys.maxOrNull() ?: todayKey
    return schoolDaysBetween(start, end).map { key ->
        val daySchedule = scheduleByKey[key]
        val dayHomework = hwByKey[key]?.items
            ?: if (homeworkDays.isEmpty() && key == todayKey) homework else emptyList()
        StudyDay(
            key = key,
            label = weekdayShort(key),
            lessons = daySchedule?.lessons
                ?: if (schedule.isEmpty() && key == todayKey) lessons else emptyList(),
            homework = dayHomework
        )
    }
}

private fun pickInitialDay(days: List<StudyDay>, todayKey: String): String {
    days.firstOrNull { it.key == todayKey }?.let { return it.key }
    currentWeekDays().forEach { (key, _) ->
        if (days.any { it.key == key }) return key
    }
    return days.firstOrNull()?.key.orEmpty()
}

private fun parseMinutes(time: String): Int = try {
    val parts = time.split(":")
    parts[0].toInt() * 60 + parts[1].toInt()
} catch (e: Exception) {
    -1
}

private fun markDayKey(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val calendar = Calendar.getInstance()
    calendar.timeInMillis = timestamp
    val year = calendar.get(Calendar.YEAR)
    val month = calendar.get(Calendar.MONTH) + 1
    val day = calendar.get(Calendar.DAY_OF_MONTH)
    return buildString(8) {
        append(year)
        if (month < 10) append('0')
        append(month)
        if (day < 10) append('0')
        append(day)
    }
}

// Кэш нормализованных названий предметов: раньше на каждый вызов компилировался
// Regex, и при открытии вкладок это давало заметную задержку.
private val subjectKeyCache = java.util.concurrent.ConcurrentHashMap<String, String>()
private const val SUBJECT_KEY_CACHE_LIMIT = 1000

fun normalizeSubjectName(name: String): String {
    subjectKeyCache[name]?.let { return it }
    val lowered = name.lowercase(java.util.Locale.ROOT)
    val key = buildString(lowered.length) {
        for (ch in lowered) {
            when (ch) {
                'ё' -> append('е')
                in 'a'..'z', in 'а'..'я', in '0'..'9' -> append(ch)
            }
        }
    }
    if (subjectKeyCache.size >= SUBJECT_KEY_CACHE_LIMIT) subjectKeyCache.clear()
    subjectKeyCache[name] = key
    return key
}

/** Ищет отметки урока: сначала точное совпадение предмета, затем частичное. */
private fun marksForSubject(
    bySubject: Map<String, List<MarkItem>>,
    lessonSubject: String
): List<MarkItem> {
    val key = normalizeSubjectName(lessonSubject)
    if (key.isEmpty()) return emptyList()
    bySubject[key]?.let { return it }
    return bySubject.entries
        .firstOrNull { (subject, _) ->
            subject.isNotEmpty() && (subject.contains(key) || key.contains(subject))
        }
        ?.value
        .orEmpty()
}

private data class DayHomeworkMap(
    val byLesson: Map<Int, List<HomeworkItem>>,
    val unmatched: List<HomeworkItem>
)

/**
 * Раскладывает ДЗ дня по урокам: предмет сравнивается без учёта регистра и знаков,
 * сначала точное совпадение, затем частичное. Каждое задание попадает только к одному уроку.
 */
private fun mapHomeworkToLessons(
    lessons: List<Lesson>,
    homework: List<HomeworkItem>
): DayHomeworkMap {
    val remaining = homework.toMutableList()
    val byLesson = LinkedHashMap<Int, List<HomeworkItem>>()
    lessons.forEachIndexed { index, lesson ->
        val key = normalizeSubjectName(lesson.subject)
        if (key.isEmpty()) return@forEachIndexed
        var matches = remaining.filter { normalizeSubjectName(it.subject) == key }
        if (matches.isEmpty()) {
            matches = remaining.filter { item ->
                val hwKey = normalizeSubjectName(item.subject)
                hwKey.isNotEmpty() && (hwKey.contains(key) || key.contains(hwKey))
            }
        }
        if (matches.isNotEmpty()) {
            byLesson[index] = matches
            remaining.removeAll(matches)
        }
    }
    return DayHomeworkMap(byLesson, remaining)
}

private fun currentMinutes(): Int {
    val calendar = Calendar.getInstance()
    return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
}
