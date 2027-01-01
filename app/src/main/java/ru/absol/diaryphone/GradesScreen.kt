package ru.absol.diaryphone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GradesScreen(
    subjects: List<SubjectGrade> = DemoData.grades,
    updates: List<MarkItem> = DemoData.recentMarks,
    allMarks: List<MarkItem> = DemoData.recentMarks,
    isReal: Boolean = false,
    finalSubjects: List<FinalSubject> = emptyList(),
    homeworkDays: List<HomeworkDay> = DemoData.homeworkDays,
    homework: List<HomeworkItem> = DemoData.homework,
    markNotes: Map<String, String> = emptyMap(),
    studentPeriods: List<ElJurApi.StudentPeriod> = emptyList(),
    selectedPeriodId: String = "",
    currentPeriodId: String = "",
    periodsLoading: Boolean = false,
    onSelectPeriod: (ElJurApi.StudentPeriod) -> Unit = {},
    focusSubject: String? = null,
    onFocusHandled: () -> Unit = {},
    onMarkClick: (MarkItem) -> Unit = {},
    wide: Boolean = false
) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val prefs = remember { context.getSharedPreferences("eljur_phone", Context.MODE_PRIVATE) }

    var filter by rememberSaveable { mutableStateOf("all") }
    var showForecast by remember { mutableStateOf(false) }
    var calculatorSubject by remember { mutableStateOf<SubjectGrade?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var homeworkSubject by remember { mutableStateOf<String?>(null) }
    var selectedSubjectName by rememberSaveable { mutableStateOf<String?>(null) }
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
    val subjectHomework = remember(subjects, homeworkDays, homework) {
        subjects.associate { subject ->
            subject.subject to collectSubjectHomework(subject.subject, homeworkDays, homework)
        }
    }

    fun toggleHomeworkDone(dayKey: String, item: HomeworkItem) {
        val key = homeworkDoneKey(dayKey, item)
        doneKeys = if (key in doneKeys) doneKeys - key else doneKeys + key
        prefs.edit().putStringSet(donePrefsKey, doneKeys).apply()
    }

    fun hasNote(mark: MarkItem): Boolean = !markNotes[markKey(mark)].isNullOrBlank()

    val latest = remember(updates, allMarks) {
        if (updates.isNotEmpty()) updates else allMarks
    }
    val groups = remember(latest) { latest.recentGroups(3) }
    val sortedSubjects = remember(subjects) {
        subjects.sortedWith(compareByDescending<SubjectGrade> { it.average }.thenBy { it.subject })
    }
    val grades = remember(subjects) { subjects.flatMap { it.grades } }
    val average = remember(subjects) { averageGrade(subjects) }
    val statsMarks = remember(allMarks, subjects) {
        allMarks.ifEmpty { subjects.flatMap { it.marks } }
    }
    val finalWithMarks = remember(finalSubjects) {
        finalSubjects.mapNotNull { subject ->
            val filled = subject.marks.filter { it.value.isNotBlank() }
            if (filled.isEmpty()) null else subject.copy(marks = filled)
        }
    }
    val periods = remember(finalWithMarks) { periodStats(finalWithMarks) }
    val periodChanges = remember(finalWithMarks) { subjectPeriodChanges(finalWithMarks) }
    val recentCutoff = remember(subjects, statsMarks, updates) {
        val allTimes = (statsMarks + updates + subjects.flatMap { it.marks })
            .map { it.timestamp }
            .filter { it > 0L }
        (allTimes.maxOrNull() ?: System.currentTimeMillis()) - 7L * 86_400_000L
    }
    val filteredSubjects = remember(subjects, filter, recentCutoff) {
        when (filter) {
            "problem" -> subjects
                .filter { (it.average > 0f && it.average < 4f) || it.grades.any { g -> g <= 3 } }
                .sortedBy { it.average }
            "recent" -> subjects
                .filter { subject -> subject.marks.any { it.timestamp >= recentCutoff } }
                .sortedByDescending { subject -> subject.marks.maxOfOrNull { it.timestamp } ?: 0L }
            else -> subjects.sortedWith(
                compareByDescending<SubjectGrade> { it.average }.thenBy { it.subject }
            )
        }
    }

    // Переход к предмету из уведомления о новой оценке.
    LaunchedEffect(focusSubject) {
        if (focusSubject != null && filter != "all") filter = "all"
    }
    LaunchedEffect(focusSubject, filter, filteredSubjects, wide) {
        val target = focusSubject ?: return@LaunchedEffect
        if (filter != "all") return@LaunchedEffect
        if (wide) {
            if (filteredSubjects.any { it.subject == target }) selectedSubjectName = target
            onFocusHandled()
            return@LaunchedEffect
        }
        val index = filteredSubjects.indexOfFirst { it.subject == target }
        if (index >= 0) {
            listState.animateScrollToItem(6 + index)
            delay(2600)
        }
        onFocusHandled()
    }

    fun runExport() {
        if (exporting) return
        exporting = true
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) {
                    saveGradesPdf(context, subjects)
                }
                Toast.makeText(
                    context,
                    "Сохранено в «Загрузки»: $name",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    e.message?.ifBlank { "Не удалось сохранить PDF" } ?: "Не удалось сохранить PDF",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                exporting = false
            }
        }
    }

    val exportPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runExport()
        } else {
            Toast.makeText(context, "Нет доступа к папке «Загрузки»", Toast.LENGTH_SHORT).show()
        }
    }

    fun exportPdf() {
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            exportPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            runExport()
        }
    }

    val activeSubject = filteredSubjects.firstOrNull { it.subject == selectedSubjectName }
        ?: filteredSubjects.firstOrNull()
    val activeSubjectMarks = remember(activeSubject) {
        val subject = activeSubject ?: return@remember emptyList()
        if (subject.marks.isNotEmpty()) {
            subject.marks
        } else {
            subject.grades.map { grade ->
                MarkItem(subject.subject, grade.toString(), "", 0L, "Оценка")
            }
        }
    }

    if (!wide) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            AverageHero(
                average = average,
                grades = grades,
                subjectsCount = subjects.size,
                marks = statsMarks
            )
        }

        item {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (studentPeriods.isNotEmpty()) {
                    PeriodSelectorCard(
                        periods = studentPeriods,
                        selectedPeriodId = selectedPeriodId,
                        currentPeriodId = currentPeriodId,
                        loading = periodsLoading,
                        onSelect = onSelectPeriod
                    )
                }
                SmallButton(
                    label = "Прогноз и цели",
                    icon = R.drawable.ic_star,
                    filled = false,
                    onClick = { showForecast = true },
                    modifier = Modifier.fillMaxWidth()
                )
                SmallButton(
                    label = if (exporting) "Сохраняем PDF…" else "Скачать оценки в PDF-файле",
                    icon = R.drawable.ic_download,
                    filled = true,
                    onClick = { exportPdf() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item { SectionHeader("Последние отметки", trailing = if (latest.isNotEmpty()) "всего ${latest.size}" else null) }
        if (groups.isEmpty()) {
            item { EmptyState(R.drawable.ic_star, "Отметок пока нет", "Как только учитель поставит оценку, она появится здесь") }
        } else {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    groups.forEach { group ->
                        RecentMarkCard(
                            group = group,
                            hasNote = group.marks.firstOrNull()?.let(::hasNote) == true,
                            onClick = {
                                group.marks.firstOrNull()?.let { onMarkClick(it) }
                            }
                        )
                    }
                }
            }
        }

        item { SectionHeader("По предметам", trailing = "${filteredSubjects.size} из ${subjects.size}") }
        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val problemCount = subjects.count {
                    (it.average > 0f && it.average < 4f) || it.grades.any { g -> g <= 3 }
                }
                val recentCount = subjects.count { s -> s.marks.any { it.timestamp >= recentCutoff } }
                GradeFilterChip("Все (${subjects.size})", filter == "all") { filter = "all" }
                GradeFilterChip("Проблемные ($problemCount)", filter == "problem") { filter = "problem" }
                GradeFilterChip("Недавние ($recentCount)", filter == "recent") { filter = "recent" }
            }
        }
        if (filteredSubjects.isEmpty()) {
            item {
                EmptyState(
                    icon = R.drawable.ic_school,
                    title = when (filter) {
                        "problem" -> "Проблемных предметов нет"
                        "recent" -> "Недавних изменений нет"
                        else -> "Нет предметов"
                    },
                    subtitle = when (filter) {
                        "problem" -> "Средний балл по всем предметам не ниже 4"
                        "recent" -> "За последние 7 дней оценки не менялись"
                        else -> "Проверьте, что оценки загрузились"
                    }
                )
            }
        } else {
            items(filteredSubjects, key = { it.subject }) { subject ->
                val focused = focusSubject == subject.subject
                Box(
                    Modifier
                        .fillMaxWidth()
                        .border(
                            2.dp,
                            if (focused) colors.accentLight else Color.Transparent,
                            diaryShape(26)
                        )
                        .padding(if (focused) 1.dp else 0.dp)
                ) {
                    val hwEntries = subjectHomework[subject.subject].orEmpty()
                    SubjectCard(
                        subject = subject,
                        onMarkClick = onMarkClick,
                        onTargetClick = { calculatorSubject = it },
                        homeworkCount = hwEntries.size,
                        hasNote = ::hasNote,
                        onHomeworkClick = if (hwEntries.isNotEmpty()) {
                            { homeworkSubject = subject.subject }
                        } else {
                            null
                        }
                    )
                }
            }
        }

        if (periods.size >= 2 || periodChanges.isNotEmpty()) {
            item { SectionHeader("Сравнение периодов") }
            item { PeriodComparisonCard(periods, periodChanges) }
        }

        item {
            SectionHeader(
                "Итоговые оценки",
                trailing = if (finalWithMarks.isNotEmpty()) "${finalWithMarks.size}" else null
            )
        }
        if (finalWithMarks.isEmpty()) {
            item {
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Text(
                        "Итоговые оценки пока не выставлены",
                        color = colors.textMuted,
                        fontSize = 12.ssp
                    )
                }
            }
        } else {
            items(finalWithMarks, key = { "final_${it.subject}" }) { subject ->
                FinalSubjectCard(subject)
            }
        }

        if (allMarks.isNotEmpty()) {
            item { SectionHeader("Все оценки", trailing = "${allMarks.size}") }
            items(allMarks) { mark ->
                MarkRow(mark, hasNote = hasNote(mark), onClick = { onMarkClick(mark) })
            }
        }
    }
    } else {
        // Широкий экран (планшет, ландшафт): слева предметы, справа оценки выбранного предмета.
        Row(
            Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(0.44f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                item {
                    AverageHero(
                        average = average,
                        grades = grades,
                        subjectsCount = subjects.size,
                        marks = statsMarks
                    )
                }
                item {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (studentPeriods.isNotEmpty()) {
                            PeriodSelectorCard(
                                periods = studentPeriods,
                                selectedPeriodId = selectedPeriodId,
                                currentPeriodId = currentPeriodId,
                                loading = periodsLoading,
                                onSelect = onSelectPeriod
                            )
                        }
                        SmallButton(
                            label = "Прогноз и цели",
                            icon = R.drawable.ic_star,
                            filled = false,
                            onClick = { showForecast = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                        SmallButton(
                            label = if (exporting) "Сохраняем PDF…" else "Скачать оценки в PDF-файле",
                            icon = R.drawable.ic_download,
                            filled = true,
                            onClick = { exportPdf() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                item {
                    SectionHeader(
                        "Предметы",
                        trailing = "${filteredSubjects.size} из ${subjects.size}"
                    )
                }
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val problemCount = subjects.count {
                            (it.average > 0f && it.average < 4f) || it.grades.any { g -> g <= 3 }
                        }
                        val recentCount = subjects.count { s -> s.marks.any { it.timestamp >= recentCutoff } }
                        GradeFilterChip("Все (${subjects.size})", filter == "all") { filter = "all" }
                        GradeFilterChip("Проблемные ($problemCount)", filter == "problem") { filter = "problem" }
                        GradeFilterChip("Недавние ($recentCount)", filter == "recent") { filter = "recent" }
                    }
                }
                if (filteredSubjects.isEmpty()) {
                    item {
                        EmptyState(
                            icon = R.drawable.ic_school,
                            title = when (filter) {
                                "problem" -> "Проблемных предметов нет"
                                "recent" -> "Недавних изменений нет"
                                else -> "Нет предметов"
                            },
                            subtitle = when (filter) {
                                "problem" -> "Средний балл по всем предметам не ниже 4"
                                "recent" -> "За последние 7 дней оценки не менялись"
                                else -> "Проверьте, что оценки загрузились"
                            }
                        )
                    }
                } else {
                    items(filteredSubjects, key = { it.subject }) { subject ->
                        val hwEntries = subjectHomework[subject.subject].orEmpty()
                        WideSubjectRow(
                            subject = subject,
                            selected = activeSubject?.subject == subject.subject,
                            homeworkCount = hwEntries.size,
                            onClick = { selectedSubjectName = subject.subject }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(0.56f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                if (latest.isNotEmpty()) {
                    item {
                        SectionHeader(
                            "Последние отметки",
                            trailing = "всего ${latest.size}"
                        )
                    }
                    if (groups.isEmpty()) {
                        item {
                            EmptyState(
                                R.drawable.ic_star,
                                "Отметок пока нет",
                                "Как только учитель поставит оценку, она появится здесь"
                            )
                        }
                    } else {
                        item {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                groups.forEach { group ->
                                    RecentMarkCard(
                                        group = group,
                                        hasNote = group.marks.firstOrNull()?.let(::hasNote) == true,
                                        onClick = {
                                            group.marks.firstOrNull()?.let { onMarkClick(it) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                val subject = activeSubject
                if (subject != null) {
                    val hwEntries = subjectHomework[subject.subject].orEmpty()
                    item {
                        WideSubjectDetail(
                            subject = subject,
                            homeworkCount = hwEntries.size,
                            onMarkClick = onMarkClick,
                            hasNote = ::hasNote,
                            onTargetClick = { calculatorSubject = subject },
                            onHomeworkClick = if (hwEntries.isNotEmpty()) {
                                { homeworkSubject = subject.subject }
                            } else {
                                null
                            }
                        )
                    }
                    item {
                        SectionHeader(
                            "Оценки по предмету",
                            trailing = "${activeSubjectMarks.size}"
                        )
                    }
                    if (activeSubjectMarks.isEmpty()) {
                        item {
                            EmptyState(
                                icon = R.drawable.ic_school,
                                title = "Оценок пока нет",
                                subtitle = "По этому предмету ещё не выставляли оценки"
                            )
                        }
                    } else {
                        itemsIndexed(activeSubjectMarks) { _, mark ->
                            MarkRow(mark, hasNote = hasNote(mark), onClick = { onMarkClick(mark) })
                        }
                    }
                } else {
                    item {
                        EmptyState(
                            icon = R.drawable.ic_school,
                            title = "Нет предметов",
                            subtitle = "Проверьте, что оценки загрузились"
                        )
                    }
                }

                if (periods.size >= 2 || periodChanges.isNotEmpty()) {
                    item { SectionHeader("Сравнение периодов") }
                    item { PeriodComparisonCard(periods, periodChanges) }
                }
                item {
                    SectionHeader(
                        "Итоговые оценки",
                        trailing = if (finalWithMarks.isNotEmpty()) "${finalWithMarks.size}" else null
                    )
                }
                if (finalWithMarks.isEmpty()) {
                    item {
                        GlassCard(contentPadding = PaddingValues(14.dp)) {
                            Text(
                                "Итоговые оценки пока не выставлены",
                                color = colors.textMuted,
                                fontSize = 12.ssp
                            )
                        }
                    }
                } else {
                    items(finalWithMarks, key = { "final_${it.subject}" }) { finalSubject ->
                        FinalSubjectCard(finalSubject)
                    }
                }
                if (allMarks.isNotEmpty()) {
                    item { SectionHeader("Все оценки", trailing = "${allMarks.size}") }
                    items(allMarks) { mark ->
                        MarkRow(mark, hasNote = hasNote(mark), onClick = { onMarkClick(mark) })
                    }
                }
            }
        }
    }

    if (showForecast) {
        ForecastDialog(
            subjects = subjects,
            onDismiss = { showForecast = false }
        )
    }

    calculatorSubject?.let { subject ->
        TargetCalculatorDialog(
            subject = subject,
            onDismiss = { calculatorSubject = null }
        )
    }

    homeworkSubject?.let { subject ->
        SubjectHomeworkDialog(
            subject = subject,
            entries = subjectHomework[subject].orEmpty(),
            doneKeys = doneKeys,
            onToggle = { dayKey, item -> toggleHomeworkDone(dayKey, item) },
            onDownload = { file -> downloadAttachment(context, file) },
            onDismiss = { homeworkSubject = null }
        )
    }
}

data class SubjectHomeworkEntry(val dayKey: String, val item: HomeworkItem)

fun homeworkDoneKey(dayKey: String, item: HomeworkItem): String =
    "$dayKey|${item.subject}|${item.task}"

/**
 * Ключ prefs для отметок «выполнено»: у каждого аккаунта и ребёнка свой набор.
 * У родительского аккаунта токен общий, поэтому добавляем id ученика.
 */
fun homeworkDonePrefsKey(token: String?, studentId: String?): String =
    if (token.isNullOrBlank()) {
        "hw_done"
    } else {
        "hw_done_" + token.takeLast(12) + if (studentId.isNullOrBlank()) "" else "_" + studentId.takeLast(16)
    }

private fun collectSubjectHomework(
    subjectName: String,
    homeworkDays: List<HomeworkDay>,
    homework: List<HomeworkItem>
): List<SubjectHomeworkEntry> {
    val key = normalizeSubjectName(subjectName)
    if (key.isEmpty()) return emptyList()
    fun matches(item: HomeworkItem): Boolean {
        val hwKey = normalizeSubjectName(item.subject)
        return hwKey.isNotEmpty() && (hwKey == key || hwKey.contains(key) || key.contains(hwKey))
    }
    val result = mutableListOf<SubjectHomeworkEntry>()
    if (homeworkDays.isNotEmpty()) {
        homeworkDays.sortedByDescending { it.key }.forEach { day ->
            day.items.filter(::matches).forEach { item ->
                result.add(SubjectHomeworkEntry(day.key, item))
            }
        }
    } else if (homework.isNotEmpty()) {
        val today = currentTodayKey()
        homework.filter(::matches).forEach { item ->
            result.add(SubjectHomeworkEntry(today, item))
        }
    }
    return result
}

@Composable
private fun SubjectHomeworkDialog(
    subject: String,
    entries: List<SubjectHomeworkEntry>,
    doneKeys: Set<String>,
    onToggle: (String, HomeworkItem) -> Unit,
    onDownload: (HwFile) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shape = diaryShape(26)
    var savingWord by remember { mutableStateOf(false) }
    var previewFile by remember { mutableStateOf<HwFile?>(null) }

    fun exportWord() {
        if (savingWord) return
        savingWord = true
        val snapshotKeys = doneKeys.toSet()
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) {
                    HomeworkWordExport.saveSubjectDocx(context, subject, entries, snapshotKeys)
                }
                Toast.makeText(
                    context,
                    "Сохранено в «Загрузки»: $name",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    e.message?.ifBlank { "Не удалось сохранить документ" }
                        ?: "Не удалось сохранить документ",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                savingWord = false
            }
        }
    }

    val wordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            exportWord()
        } else {
            Toast.makeText(context, "Нет доступа к папке «Загрузки»", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestWordExport() {
        if (savingWord) return
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            wordPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            exportWord()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .clip(shape)
                .background(colors.surface.copy(alpha = 0.96f))
                .glassSurface(shape)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "ДОМАШНЕЕ ЗАДАНИЕ",
                        color = colors.accentLight,
                        fontSize = 9.ssp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        subject,
                        color = colors.text,
                        fontSize = 18.ssp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Заданий за всё время: ${entries.size}",
                        color = colors.textMuted,
                        fontSize = 11.ssp
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Закрыть", color = colors.accentLight, fontSize = 12.ssp)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (entries.isEmpty()) {
                Text(
                    "По этому предмету заданий пока нет",
                    color = colors.textMuted,
                    fontSize = 12.ssp
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        entries,
                        key = { index, entry ->
                            "$index|${entry.dayKey}|${entry.item.subject}|${entry.item.task}"
                        }
                    ) { _, entry ->
                        val done = homeworkDoneKey(entry.dayKey, entry.item) in doneKeys
                        val taskText = remember(entry.item.task, colors.accentLight, done) {
                            linkifyTask(
                                text = entry.item.task,
                                linkColor = colors.accentLight,
                                linkDecoration = if (done) {
                                    TextDecoration.LineThrough
                                } else {
                                    TextDecoration.Underline
                                }
                            )
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(diaryShape(16))
                                .background(
                                    if (done) colors.mint.copy(alpha = 0.08f)
                                    else colors.accent.copy(alpha = 0.07f)
                                )
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    dateTitle(entry.dayKey),
                                    color = colors.accentLight,
                                    fontSize = 11.ssp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Копировать",
                                    color = colors.accentLight,
                                    fontSize = 10.ssp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(diaryShape(9))
                                        .background(colors.accent.copy(alpha = 0.14f))
                                        .clickable {
                                            copyTaskText(context, entry.item, entry.dayKey)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            Row(verticalAlignment = Alignment.Top) {
                                Box(
                                    Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .clickable { onToggle(entry.dayKey, entry.item) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (done) colors.mint
                                                else colors.track.copy(alpha = 0.4f)
                                            )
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
                                                contentDescription = "Выполнено",
                                                tint = colors.onGrade,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                Column(Modifier.weight(1f)) {
                                    SelectionContainer {
                                        Text(
                                            taskText,
                                            color = if (done) colors.textMuted else colors.text,
                                            fontSize = 12.ssp,
                                            fontWeight = FontWeight.Medium,
                                            textDecoration = if (done) {
                                                TextDecoration.LineThrough
                                            } else {
                                                null
                                            }
                                        )
                                    }
                                    entry.item.files.forEach { file ->
                                        Spacer(Modifier.height(6.dp))
                                        AttachmentPreviewRow(
                                            file = file,
                                            onOpen = {
                                                if (isPreviewableAttachment(file)) {
                                                    previewFile = file
                                                } else {
                                                    onDownload(file)
                                                }
                                            },
                                            onDownload = { onDownload(file) },
                                            compact = true
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                SmallButton(
                    label = if (savingWord) "Сохраняю Word…" else "Скачать все ДЗ в Word",
                    icon = R.drawable.ic_download,
                    filled = true,
                    onClick = { requestWordExport() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    previewFile?.let { file ->
        AttachmentPreviewDialog(
            file = file,
            onDismiss = { previewFile = null },
            onDownload = { pending -> onDownload(pending) }
        )
    }
}

@Composable
fun GradePopup(
    mark: MarkItem,
    note: String = "",
    onNoteChange: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val colors = DiaryColors.current
    val shape = diaryShape(28)
    val reason = mark.title.takeIf { it.isNotBlank() && it != "Оценка" }
    val comment = mark.comment.takeIf { it.isNotBlank() && it != mark.title }
    val fullDate = remember(mark.timestamp, mark.date) {
        if (mark.timestamp > 0L) {
            SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date(mark.timestamp))
        } else {
            mark.date
        }
    }
    val markId = remember(mark) { markKey(mark) }
    var noteText by remember(markId) { mutableStateOf(note) }
    val keyboard = LocalSoftwareKeyboardController.current

    fun close() {
        keyboard?.hide()
        onDismiss()
    }

    Column(
        Modifier
            .padding(horizontal = 28.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface.copy(alpha = 0.96f))
            .glassSurface(shape)
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MarkBadge(mark, size = 52.dp, hasNote = noteText.isNotBlank())
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    mark.subject,
                    color = colors.text,
                    fontSize = 17.ssp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    fullDate.ifBlank { "Дата не указана" },
                    color = colors.accentLight,
                    fontSize = 12.ssp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (reason != null || comment != null) {
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(diaryShape(16))
                    .background(colors.accent.copy(alpha = 0.10f))
                    .padding(12.dp)
            ) {
                if (reason != null) {
                    Text(
                        reason,
                        color = colors.text,
                        fontSize = 14.ssp,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (comment != null) {
                    if (reason != null) Spacer(Modifier.height(10.dp))
                    Text(
                        "КОММЕНТАРИЙ",
                        color = colors.textMuted,
                        fontSize = 10.ssp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        comment,
                        color = colors.text,
                        fontSize = 14.ssp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(diaryShape(16))
                    .background(colors.accent.copy(alpha = 0.08f))
                    .padding(12.dp)
            ) {
                Text(
                    "Комментарий не указан",
                    color = colors.textMuted,
                    fontSize = 13.ssp
                )
            }
        }

        if (mark.previous != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Исправлена с ${mark.previous}",
                color = colors.gradeFive,
                fontSize = 12.ssp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(14.dp))
        Text(
            "ЗАМЕТКА",
            color = colors.textMuted,
            fontSize = 10.ssp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Spacer(Modifier.height(5.dp))
        OutlinedTextField(
            value = noteText,
            onValueChange = { value ->
                noteText = value
                onNoteChange(value)
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    "Например: пересдать до пятницы",
                    color = colors.textMuted,
                    fontSize = 12.ssp
                )
            },
            textStyle = TextStyle(color = colors.text, fontSize = 13.ssp),
            minLines = 2,
            maxLines = 5,
            shape = diaryShape(14),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = colors.text,
                unfocusedTextColor = colors.text,
                cursorColor = colors.accentLight,
                focusedBorderColor = colors.accentLight,
                unfocusedBorderColor = colors.strokeSoft,
                focusedContainerColor = colors.accent.copy(alpha = 0.08f),
                unfocusedContainerColor = colors.accent.copy(alpha = 0.05f)
            )
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Заметка видна только вам и сохраняется на этом устройстве",
            color = colors.textMuted,
            fontSize = 9.ssp
        )

        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .clip(diaryShape(14))
                .background(colors.accent)
                .clickable { close() }
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            Text(
                "Готово",
                color = colors.onAccent,
                fontSize = 13.ssp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AverageHero(
    average: String,
    grades: List<Int>,
    subjectsCount: Int,
    marks: List<MarkItem> = emptyList()
) {
    val colors = DiaryColors.current
    val fives = grades.count { it >= 5 }
    val fours = grades.count { it == 4 }
    val threes = grades.count { it == 3 }
    val twos = grades.count { it <= 2 }
    val tardies = marks.count { it.isTardy }
    val absences = marks.count { it.isAbsence }

    Box(
        Modifier
            .fillMaxWidth()
            .clip(diaryShape(28))
            .background(
                Brush.linearGradient(
                    listOf(
                        colors.accent.copy(alpha = 0.30f),
                        colors.heroEnd.copy(alpha = 0.92f),
                        colors.heroStart.copy(alpha = 0.42f)
                    )
                )
            )
            .border(1.dp, colors.accent.copy(alpha = 0.38f), diaryShape(28))
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "СРЕДНИЙ БАЛЛ",
                    color = colors.textMuted,
                    fontSize = 10.ssp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        average,
                        color = colors.text,
                        fontSize = 42.ssp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        " / 5",
                        color = colors.textMuted,
                        fontSize = 13.ssp,
                        modifier = Modifier.padding(bottom = 9.dp)
                    )
                }
                Text(
                    "$subjectsCount предметов · ${grades.size} оценок",
                    color = colors.textMuted,
                    fontSize = 10.ssp,
                    maxLines = 2
                )
            }
            Spacer(Modifier.width(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    HeroStat(fives.toString(), "пятёрок", colors.gradeFive)
                    HeroStat(fours.toString(), "четвёрок", colors.gradeFour)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    HeroStat(threes.toString(), "троек", colors.gradeLow)
                    HeroStat(twos.toString(), "двоек", colors.gradeLow)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    HeroStat(tardies.toString(), "опозданий", colors.textMuted)
                    HeroStat(absences.toString(), "неявок", colors.textMuted)
                }
            }
        }
    }
}

@Composable
private fun HeroStat(value: String, label: String, color: Color) {
    val colors = DiaryColors.current
    Column(
        modifier = Modifier
            .width(70.dp)
            .clip(diaryShape(11))
            .background(colors.accent.copy(alpha = 0.13f))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = color, fontSize = 13.ssp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            label,
            color = colors.textMuted,
            fontSize = 8.ssp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FinalSubjectCard(subject: FinalSubject) {
    val colors = DiaryColors.current
    GlassCard(contentPadding = PaddingValues(14.dp)) {
        Text(
            subject.subject,
            color = colors.text,
            fontSize = 14.ssp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            subject.marks.forEach { mark ->
                Column(
                    Modifier
                        .clip(diaryShape(14))
                        .background(colors.accent.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val numeric = mark.value.trim().toIntOrNull()
                    if (numeric != null) {
                        GradeBadge(numeric, size = 32.dp)
                    } else {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF8A8F98).copy(alpha = 0.40f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                mark.value,
                                color = colors.text,
                                fontSize = (32 * if (mark.value.length > 1) 0.34f else 0.46f).ssp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        mark.period.ifBlank { "Итог" },
                        color = colors.textMuted,
                        fontSize = 9.ssp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                    if (mark.comment.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            mark.comment,
                            color = colors.textMuted,
                            fontSize = 9.ssp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentMarkCard(group: MarkGroup, hasNote: Boolean, onClick: () -> Unit) {
    val colors = DiaryColors.current
    val mark = group.marks.firstOrNull() ?: return
    GlassCard(
        modifier = Modifier.width(196.dp),
        shape = diaryShape(22),
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Text(
            group.subject,
            color = colors.accentLight,
            fontSize = 12.ssp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            MarkBadge(mark, size = 42.dp, hasNote = hasNote)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    mark.date.ifBlank { "—" },
                    color = colors.textMuted,
                    fontSize = 11.ssp
                )
                val detail = mark.title.takeIf { it.isNotBlank() && it != "Оценка" }
                if (detail != null) {
                    Text(
                        detail,
                        color = colors.text,
                        fontSize = 12.ssp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (mark.previous != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "исправлена с ${mark.previous}",
                color = colors.gradeFive,
                fontSize = 10.ssp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectCard(
    subject: SubjectGrade,
    onMarkClick: (MarkItem) -> Unit,
    onTargetClick: (SubjectGrade) -> Unit = {},
    homeworkCount: Int = 0,
    hasNote: (MarkItem) -> Boolean = { false },
    onHomeworkClick: (() -> Unit)? = null
) {
    val colors = DiaryColors.current
    GlassCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    subject.emoji,
                    color = colors.accentLight,
                    fontSize = 14.ssp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    subject.subject,
                    color = colors.text,
                    fontSize = 15.ssp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val extraCount = subject.marks.count { !it.counted }
                Text(
                    "оценок: ${subject.grades.size}" +
                        if (extraCount > 0) " · отметок: $extraCount" else "",
                    color = colors.textMuted,
                    fontSize = 11.ssp
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (subject.average > 0f) String.format(Locale("ru"), "%.1f", subject.average) else "—",
                    color = if (subject.average > 0f) colors.gradeForAverage(subject.average) else colors.textMuted,
                    fontSize = 21.ssp,
                    fontWeight = FontWeight.Bold
                )
                Text("средний", color = colors.textMuted, fontSize = 9.ssp)
                val forecast = if (subject.average > 0f) forecastFinal(subject.average) else null
                if (forecast != null) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.accent.copy(alpha = 0.12f))
                            .clickable { onTargetClick(subject) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "итог ~$forecast",
                            color = colors.grade(forecast),
                            fontSize = 9.ssp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        if (subject.grades.isNotEmpty() || subject.marks.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (subject.marks.isNotEmpty()) {
                    // Каждая плашка соответствует своей оценке или отметке — дата и комментарий точные.
                    subject.marks.forEach { mark ->
                        Box(Modifier.clickable { onMarkClick(mark) }) {
                            MarkBadge(mark, size = 30.dp, hasNote = hasNote(mark))
                        }
                    }
                } else {
                    subject.grades.forEach { grade ->
                        Box(
                            Modifier.clickable {
                                onMarkClick(
                                    MarkItem(subject.subject, grade.toString(), "", 0L, "Оценка")
                                )
                            }
                        ) {
                            GradeBadge(grade, size = 30.dp)
                        }
                    }
                }
            }
        }
        if (homeworkCount > 0 && onHomeworkClick != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .glassSurface(diaryShape(16))
                    .clickable(onClick = onHomeworkClick)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_school),
                    contentDescription = null,
                    tint = colors.accentLight,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Домашнее задание за всё время",
                    color = colors.text,
                    fontSize = 12.ssp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "$homeworkCount",
                    color = colors.accentLight,
                    fontSize = 11.ssp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** Строка предмета в левой колонке широкого режима. */
@Composable
private fun WideSubjectRow(
    subject: SubjectGrade,
    selected: Boolean,
    homeworkCount: Int,
    onClick: () -> Unit
) {
    val colors = DiaryColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .glassSurface(diaryShape(18), selected)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(
                    if (selected) colors.onAccent.copy(alpha = 0.16f)
                    else colors.accent.copy(alpha = 0.14f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                subject.emoji,
                color = if (selected) colors.onAccent else colors.accentLight,
                fontSize = 12.ssp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                subject.subject,
                color = if (selected) colors.onAccent else colors.text,
                fontSize = 13.ssp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "оценок: ${subject.grades.size}" +
                    if (homeworkCount > 0) " · ДЗ: $homeworkCount" else "",
                color = if (selected) colors.onAccent.copy(alpha = 0.82f) else colors.textMuted,
                fontSize = 10.ssp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (subject.average > 0f) String.format(Locale("ru"), "%.1f", subject.average) else "—",
                color = if (selected) {
                    colors.onAccent
                } else if (subject.average > 0f) {
                    colors.gradeForAverage(subject.average)
                } else {
                    colors.textMuted
                },
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            val forecast = if (subject.average > 0f) forecastFinal(subject.average) else null
            if (forecast != null) {
                Text(
                    "итог ~$forecast",
                    color = if (selected) colors.onAccent else colors.grade(forecast),
                    fontSize = 8.ssp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/** Карточка выбранного предмета в правой колонке широкого режима. */
@Composable
private fun WideSubjectDetail(
    subject: SubjectGrade,
    homeworkCount: Int,
    onMarkClick: (MarkItem) -> Unit,
    hasNote: (MarkItem) -> Boolean,
    onTargetClick: () -> Unit,
    onHomeworkClick: (() -> Unit)?
) {
    val colors = DiaryColors.current
    GlassCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    subject.emoji,
                    color = colors.accentLight,
                    fontSize = 14.ssp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    subject.subject,
                    color = colors.text,
                    fontSize = 17.ssp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val extraCount = subject.marks.count { !it.counted }
                Text(
                    "оценок: ${subject.grades.size}" +
                        if (extraCount > 0) " · отметок: $extraCount" else "",
                    color = colors.textMuted,
                    fontSize = 11.ssp
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (subject.average > 0f) String.format(Locale("ru"), "%.1f", subject.average) else "—",
                    color = if (subject.average > 0f) colors.gradeForAverage(subject.average) else colors.textMuted,
                    fontSize = 26.ssp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text("средний", color = colors.textMuted, fontSize = 9.ssp)
                val forecast = if (subject.average > 0f) forecastFinal(subject.average) else null
                if (forecast != null) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.accent.copy(alpha = 0.12f))
                            .clickable { onTargetClick() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "итог ~$forecast",
                            color = colors.grade(forecast),
                            fontSize = 9.ssp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        if (subject.marks.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                subject.marks.forEach { mark ->
                    Box(Modifier.clickable { onMarkClick(mark) }) {
                        MarkBadge(mark, size = 30.dp, hasNote = hasNote(mark))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallButton(
                label = "Цель по баллу",
                icon = R.drawable.ic_star,
                filled = false,
                onClick = onTargetClick,
                modifier = Modifier.weight(1f)
            )
            if (homeworkCount > 0 && onHomeworkClick != null) {
                SmallButton(
                    label = "ДЗ: $homeworkCount",
                    icon = R.drawable.ic_school,
                    filled = true,
                    onClick = onHomeworkClick,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MarkRow(mark: MarkItem, hasNote: Boolean, onClick: () -> Unit) {
    val colors = DiaryColors.current
    GlassCard(
        shape = diaryShape(20),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MarkBadge(mark, size = 38.dp, hasNote = hasNote)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    mark.subject,
                    color = colors.text,
                    fontSize = 14.ssp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val detail = buildString {
                    val title = mark.title.ifBlank { if (mark.counted) "Оценка" else "Отметка" }
                    append(title)
                    if (mark.previous != null) append(" · было ${mark.previous}")
                    if (mark.comment.isNotBlank() && mark.comment != mark.title) append(" · ${mark.comment}")
                }
                Text(
                    detail,
                    color = colors.textMuted,
                    fontSize = 11.ssp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                mark.date.ifBlank { "—" },
                color = colors.accentLight,
                fontSize = 11.ssp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PeriodSelectorCard(
    periods: List<ElJurApi.StudentPeriod>,
    selectedPeriodId: String,
    currentPeriodId: String,
    loading: Boolean,
    onSelect: (ElJurApi.StudentPeriod) -> Unit
) {
    val colors = DiaryColors.current
    val available = remember(periods) { periods.filter { it.days.isNotBlank() } }
    if (available.isEmpty()) return
    val selected = available.firstOrNull { it.id == selectedPeriodId }
    val parseFormat = remember { SimpleDateFormat("yyyyMMdd", Locale.ROOT) }
    val showFormat = remember { SimpleDateFormat("dd.MM.yyyy", Locale.ROOT) }
    val dateRange = remember(selected?.id) {
        val start = selected?.start?.let { raw ->
            runCatching { parseFormat.parse(raw) }.getOrNull()
        }
        val end = selected?.end?.let { raw ->
            runCatching { parseFormat.parse(raw) }.getOrNull()
        }
        if (start != null && end != null) {
            "${showFormat.format(start)} – ${showFormat.format(end)}"
        } else ""
    }
    GlassCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "ПЕРИОД",
                color = colors.accentLight,
                fontSize = 9.ssp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Spacer(Modifier.weight(1f))
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp,
                    color = colors.accentLight
                )
            } else {
                Text(
                    if (selectedPeriodId == currentPeriodId) "текущий" else "прошлый",
                    color = colors.textMuted,
                    fontSize = 10.ssp
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            available.forEach { period ->
                val isSelected = period.id == selectedPeriodId
                GradeFilterChip(
                    label = period.title.ifBlank { period.id },
                    selected = isSelected,
                    onClick = {
                        if (!loading && !isSelected) onSelect(period)
                    }
                )
            }
        }
        if (dateRange.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                dateRange,
                color = colors.textMuted,
                fontSize = 10.ssp
            )
        }
    }
}

@Composable
private fun GradeFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
private fun PeriodComparisonCard(periods: List<PeriodStat>, changes: List<SubjectPeriodChange>) {
    val colors = DiaryColors.current
    GlassCard(contentPadding = PaddingValues(16.dp)) {
        if (periods.isEmpty()) {
            Text(
                "Пока нет итоговых оценок для сравнения",
                color = colors.textMuted,
                fontSize = 12.ssp
            )
            return@GlassCard
        }
        Text(
            "Средний итоговый балл по периодам",
            color = colors.text,
            fontSize = 13.ssp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        periods.forEach { stat ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stat.period,
                    color = colors.text,
                    fontSize = 12.ssp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.width(76.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(colors.accent.copy(alpha = 0.14f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((stat.average / 5f).coerceIn(0.02f, 1f))
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(colors.gradeForAverage(stat.average))
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    String.format(Locale("ru"), "%.2f", stat.average),
                    color = colors.text,
                    fontSize = 12.ssp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(38.dp),
                    maxLines = 1
                )
            }
        }
        if (changes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Изменения по предметам",
                color = colors.text,
                fontSize = 12.ssp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            changes.take(8).forEach { change ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        change.subject,
                        color = colors.textMuted,
                        fontSize = 11.ssp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${change.fromPeriod}: ${change.fromValue} → ${change.toPeriod}: ${change.toValue}",
                        color = colors.text,
                        fontSize = 11.ssp,
                        modifier = Modifier.padding(start = 8.dp),
                        maxLines = 1
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (change.delta > 0) "+${change.delta}" else change.delta.toString(),
                        color = when {
                            change.delta > 0 -> colors.gradeFive
                            change.delta < 0 -> colors.gradeLow
                            else -> colors.textMuted
                        },
                        fontSize = 11.ssp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            if (changes.size > 8) {
                Text(
                    "и ещё ${changes.size - 8}",
                    color = colors.textMuted,
                    fontSize = 10.ssp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun ForecastDialog(subjects: List<SubjectGrade>, onDismiss: () -> Unit) {
    val colors = DiaryColors.current
    val sorted = remember(subjects) {
        subjects.sortedWith(compareByDescending<SubjectGrade> { it.average }.thenBy { it.subject })
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(diaryShape(26))
                .background(colors.surface.copy(alpha = 0.98f))
                .padding(18.dp)
        ) {
            Text(
                "Прогноз итоговой",
                color = colors.text,
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "5 — средний от 4,5 · 4 — от 3,5 · 3 — от 2,5\nЦель — на балл выше прогноза",
                color = colors.textMuted,
                fontSize = 10.ssp
            )
            Spacer(Modifier.height(12.dp))
            if (sorted.isEmpty()) {
                Text("Нет оценок для расчёта", color = colors.textMuted, fontSize = 12.ssp)
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sorted, key = { "forecast_${it.subject}" }) { subject ->
                        val forecast = if (subject.average > 0f) forecastFinal(subject.average) else null
                        val color = if (forecast != null) colors.grade(forecast) else colors.textMuted
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(diaryShape(16))
                                .background(colors.accent.copy(alpha = 0.08f))
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    subject.subject,
                                    color = colors.text,
                                    fontSize = 13.ssp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (forecast != null) "итог ~$forecast" else "нет оценок",
                                    color = if (forecast != null) color else colors.textMuted,
                                    fontSize = 12.ssp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            if (forecast != null && subject.grades.isNotEmpty()) {
                                // Цель — на балл выше текущего прогноза (для пятёрки — как её удержать).
                                val target = (forecast + 1).coerceAtMost(5)
                                val advice = adviceFor(subject, target)
                                if (advice != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "→ $target: ${advice.text}",
                                        color = colors.textMuted,
                                        fontSize = 10.ssp
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            SmallButton(
                label = "Закрыть",
                icon = R.drawable.ic_check,
                filled = true,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetCalculatorDialog(subject: SubjectGrade, onDismiss: () -> Unit) {
    val colors = DiaryColors.current
    val forecast = if (subject.grades.isNotEmpty() && subject.average > 0f) {
        forecastFinal(subject.average)
    } else null
    var target by remember(subject.subject) {
        mutableStateOf(((forecast ?: 4) + 1).coerceAtMost(5).coerceAtLeast(3))
    }
    val advice = remember(subject, target) { adviceFor(subject, target) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(diaryShape(26))
                .background(colors.surface.copy(alpha = 0.98f))
                .padding(18.dp)
        ) {
            Text(
                subject.subject,
                color = colors.text,
                fontSize = 18.ssp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            val avgText = if (subject.average > 0f) {
                String.format(Locale("ru"), "%.2f", subject.average)
            } else "—"
            val forecastText = forecast?.let { " · прогноз ~$it" } ?: ""
            Text(
                "Средний: $avgText$forecastText · оценок: ${subject.grades.size}",
                color = colors.textMuted,
                fontSize = 11.ssp
            )
            Spacer(Modifier.height(12.dp))
            Text("Желаемая итоговая", color = colors.textMuted, fontSize = 11.ssp)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(3, 4, 5).forEach { value ->
                    val selected = value == target
                    Box(
                        Modifier
                            .glassSurface(diaryShape(16), selected)
                            .clickable { target = value }
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(
                            value.toString(),
                            color = if (selected) colors.onAccent else colors.textMuted,
                            fontSize = 13.ssp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(diaryShape(16))
                    .background(colors.accent.copy(alpha = 0.08f))
                    .padding(12.dp)
            ) {
                if (subject.grades.isEmpty()) {
                    Text(
                        "Нет оценок для расчёта",
                        color = colors.textMuted,
                        fontSize = 12.ssp
                    )
                } else if (advice != null) {
                    Text(
                        "Чтобы вышла $target:",
                        color = colors.text,
                        fontSize = 12.ssp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        advice.text,
                        color = colors.accentLight,
                        fontSize = 13.ssp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            SmallButton(
                label = "Закрыть",
                icon = R.drawable.ic_check,
                filled = true,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
