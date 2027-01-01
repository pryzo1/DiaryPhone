package ru.absol.diaryphone

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TAB_GRADES = 0
private const val TAB_STUDY = 1
private const val TAB_MESSAGES = 2
private const val TAB_SETTINGS = 3

// id вкладки не зависит от её места в нижней панели: на него завязаны уведомления и ярлыки.
private val tabs = buildList {
    add(PhoneTab("Оценки", R.drawable.ic_star, TAB_GRADES))
    add(PhoneTab("Учёба", R.drawable.ic_school, TAB_STUDY))
    add(PhoneTab("Сообщения", R.drawable.ic_message, TAB_MESSAGES))
    add(PhoneTab("Настройки", R.drawable.ic_settings, TAB_SETTINGS))
}

private data class LoadedData(
    val lessons: List<Lesson>,
    val subjects: List<SubjectGrade>,
    val updates: List<MarkItem>,
    val allMarks: List<MarkItem>,
    val homework: List<HomeworkItem>,
    val homeworkDays: List<HomeworkDay>,
    val weekSchedule: List<ElJurApi.DaySchedule>,
    val finalSubjects: List<FinalSubject>,
    val studentTitle: String = "",
    val periods: List<ElJurApi.StudentPeriod> = emptyList(),
    val periodId: String = "",
    val currentPeriodId: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("eljur_phone", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    // Последние удачные данные: показываем сразу, пока грузим свежие.
    val initialStudentId = prefs.getString(AccountStore.KEY_STUDENT_ID, "") ?: ""
    val cached = remember {
        val savedToken = prefs.getString("token", null)
        if (savedToken.isNullOrBlank()) null
        else DiaryCache.load(prefs, accountKey(savedToken, initialStudentId))
    }

    ElJurApi.configure(prefs.getString("vendor", null))

    var token by remember { mutableStateOf(prefs.getString("token", null)) }
    // id выбранного ребёнка (у родительского аккаунта один токен на нескольких детей).
    var currentStudentId by remember { mutableStateOf(initialStudentId) }
    var accountLogin by remember { mutableStateOf(prefs.getString("esia_login", null)) }
    var studentName by remember {
        mutableStateOf(prefs.getString(AccountStore.KEY_STUDENT_TITLE, "") ?: "")
    }
    // Оформление = светлая/тёмная основа + один цвет из палитры.
    val initialLook = remember {
        val savedAppearance = prefs.getString("appearance", null)
        val legacyTheme = prefs.getString("theme_id", DiaryThemes.Dark.id) ?: DiaryThemes.Dark.id
        val mode = when (savedAppearance) {
            "light", "dark" -> savedAppearance
            else -> DiaryThemes.legacyAppearance(legacyTheme)
        }
        val accent = DiaryThemes.normalizeAccent(prefs.getString("accent_color", null))
            ?: DiaryThemes.legacyAccent(legacyTheme, null)
            ?: DiaryThemes.DEFAULT_ACCENT
        mode to accent
    }
    var appearance by remember { mutableStateOf(initialLook.first) }
    var accentHex by remember { mutableStateOf(initialLook.second) }
    var fontScaleId by remember { mutableStateOf(prefs.getString("font_scale", "normal") ?: "normal") }
    var fontFamilyId by remember { mutableStateOf(prefs.getString("font_family", "normal") ?: "normal") }
    var hasCustomFont by remember { mutableStateOf(FontBus.has(context)) }
    var backdropId by remember {
        mutableStateOf(normalizeBackdropId(prefs.getString("backdrop_id", StockBackdrops.DEFAULT)))
    }
    var iconId by remember { mutableStateOf(prefs.getString("icon_id", "default") ?: "default") }
    var hasPhoto by remember { mutableStateOf(hasBackdropPhoto(context)) }
    var glassOpacity by remember {
        mutableFloatStateOf(prefs.getFloat("glass_opacity", DiaryUiStyle.DEFAULT_GLASS))
    }
    var cornerScale by remember {
        mutableFloatStateOf(prefs.getFloat("corner_scale", DiaryUiStyle.DEFAULT_CORNER))
    }
    var backdropDim by remember {
        mutableFloatStateOf(prefs.getFloat("backdrop_dim", DiaryUiStyle.DEFAULT_BACKDROP_DIM))
    }
    var savedAccounts by remember { mutableStateOf(AccountStore.load(prefs)) }
    var showAccountSwitcher by remember { mutableStateOf(false) }
    var addingAccount by remember { mutableStateOf(false) }
    // Встроенный браузер для входа через Госуслуги (null — браузер закрыт).
    var browserUrl by remember { mutableStateOf<String?>(null) }
    // OTA-обновления: доступная версия и окно обновления.
    val appVersion = remember { Ota.currentVersion(context) }
    var otaInfo by remember { mutableStateOf<Ota.Info?>(null) }
    var otaVisible by remember { mutableStateOf(false) }
    var otaChecking by remember { mutableStateOf(false) }
    // Канал обновлений в настройках: автопроверка при запуске и дата релиза установленной версии.
    var autoCheckUpdates by remember { mutableStateOf(prefs.getBoolean(Ota.KEY_AUTO_CHECK, true)) }
    var releaseDate by remember { mutableStateOf(Ota.releaseDateLabel(prefs, appVersion.first)) }
    var notifyEnabled by remember { mutableStateOf(prefs.getBoolean(DiaryNotifications.KEY_ENABLED, false)) }
    var notifyInterval by remember { mutableIntStateOf(prefs.getInt(DiaryNotifications.KEY_INTERVAL, 60)) }
    var notifyGrades by remember { mutableStateOf(prefs.getBoolean(DiaryNotifications.KEY_GRADES, true)) }
    var notifyHomework by remember { mutableStateOf(prefs.getBoolean(DiaryNotifications.KEY_HOMEWORK, true)) }
    var notifyMessages by remember { mutableStateOf(prefs.getBoolean(DiaryNotifications.KEY_MESSAGES, true)) }
    var startTab by remember { mutableIntStateOf(prefs.getInt("start_tab", 0).coerceIn(0, 2)) }
    var focusSubject by remember { mutableStateOf<String?>(null) }
    var focusStudyDay by remember { mutableStateOf<String?>(null) }
    var composeNew by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    // Демо-режим: посмотреть приложение без входа в Госуслуги на вымышленных данных.
    var demoMode by rememberSaveable { mutableStateOf(false) }
    var lessons by remember { mutableStateOf(if (demoMode) DemoData.lessons else cached?.lessons ?: emptyList()) }
    var subjects by remember { mutableStateOf(if (demoMode) DemoData.grades else cached?.subjects ?: emptyList()) }
    var updates by remember { mutableStateOf(if (demoMode) DemoData.updates else cached?.updates ?: emptyList()) }
    var allMarks by remember { mutableStateOf(if (demoMode) DemoData.recentMarks else cached?.allMarks ?: emptyList()) }
    var homework by remember { mutableStateOf(if (demoMode) DemoData.homework else cached?.homework ?: emptyList()) }
    var homeworkDays by remember { mutableStateOf(if (demoMode) DemoData.homeworkDays else cached?.homeworkDays ?: emptyList()) }
    var weekSchedule by remember { mutableStateOf(if (demoMode) DemoData.schedule else cached?.weekSchedule ?: emptyList()) }
    var finalSubjects by remember { mutableStateOf(if (demoMode) DemoData.finalSubjects else cached?.finalSubjects ?: emptyList()) }
    // Учебные периоды (четверти/полугодия) и выбранный период для экрана оценок.
    var periods by remember { mutableStateOf(if (demoMode) emptyList() else cached?.periods ?: emptyList()) }
    var currentPeriodId by remember { mutableStateOf(if (demoMode) "" else cached?.currentPeriodId ?: "") }
    var selectedPeriodId by remember { mutableStateOf(if (demoMode) "" else cached?.periodId ?: "") }
    // Период, выбранный пользователем вручную; пусто — следуем за текущим.
    var manualPeriodId by remember { mutableStateOf("") }
    var loadingPeriod by remember { mutableStateOf(false) }
    var periodRequestSeq by remember { mutableIntStateOf(0) }
    var isReal by remember { mutableStateOf(cached != null || demoMode) }
    // «Что нового» после обновления приложения.
    var whatsNewVersion by remember { mutableStateOf<String?>(null) }
    var whatsNewNotes by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var crashReport by remember { mutableStateOf(prefs.getString("last_crash", null)) }
    var authLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var accounts by remember { mutableStateOf<List<ElJurApi.VendorAccount>>(emptyList()) }
    var tabIndex by rememberSaveable { mutableIntStateOf(startTab) }
    var popupMark by remember { mutableStateOf<MarkItem?>(null) }
    var popupVisible by remember { mutableStateOf(false) }
    // Личные заметки к оценкам: свой набор у каждого аккаунта и ребёнка.
    val markNotesKey = markNotesPrefsKey(token, currentStudentId)
    var markNotes by remember(markNotesKey) {
        mutableStateOf(loadMarkNotes(prefs, token, currentStudentId))
    }

    fun closePopup() {
        keyboardController?.hide()
        popupVisible = false
    }

    fun updateMarkNote(key: String, text: String) {
        val updated = if (text.isBlank()) markNotes - key else markNotes + (key to text)
        if (updated == markNotes) return
        markNotes = updated
        saveMarkNotes(prefs, token, currentStudentId, updated)
    }

    val basePalette = remember(appearance) {
        if (appearance == "light") DiaryThemes.Light else DiaryThemes.Dark
    }
    val palette = remember(basePalette, accentHex) {
        DiaryThemes.parseAccent(accentHex)?.let { basePalette.withAccent(it) } ?: basePalette
    }

    fun applyAppearance(mode: String) {
        val safe = if (mode == "light") "light" else "dark"
        appearance = safe
        prefs.edit()
            .putString("appearance", safe)
            .putString("theme_id", safe)
            .apply()
    }

    fun applyAccent(hex: String) {
        val normalized = DiaryThemes.normalizeAccent(hex) ?: return
        accentHex = normalized
        prefs.edit()
            .putString("accent_color", normalized)
            .apply()
    }

    // Запоминаем новый формат оформления (при обновлении со старых тем).
    LaunchedEffect(Unit) {
        if (prefs.getString("appearance", null) != appearance ||
            prefs.getString("accent_color", null) != accentHex
        ) {
            prefs.edit()
                .putString("appearance", appearance)
                .putString("accent_color", accentHex)
                .putString("theme_id", appearance)
                .apply()
        }
    }

    suspend fun fetchData(authToken: String) {
        var expectedStudent = prefs.getString(AccountStore.KEY_STUDENT_ID, "") ?: ""
        // Старые сохранённые аккаунты не знали id ребёнка: при первом входе
        // получаем список детей и раскладываем родительский аккаунт на всех.
        if (expectedStudent.isBlank()) {
            val discovered = withContext(Dispatchers.IO) {
                runCatching { ElJurApi.students(authToken) }.getOrNull().orEmpty()
            }
            if (discovered.isNotEmpty()) {
                val vendor = prefs.getString("vendor", "edu")?.ifBlank { "edu" } ?: "edu"
                val login = prefs.getString("esia_login", "") ?: ""
                val title = prefs.getString(AccountStore.KEY_ACCOUNT_TITLE, "") ?: ""
                val fresh = discovered.map { student ->
                    SavedAccount(
                        token = authToken,
                        vendor = vendor,
                        login = login,
                        title = title.ifBlank { login },
                        studentName = student.title,
                        studentId = student.id
                    )
                }
                savedAccounts = AccountStore.upsertAll(prefs, savedAccounts, fresh)
                val first = fresh.first()
                expectedStudent = first.studentId
                prefs.edit()
                    .putString(AccountStore.KEY_STUDENT_ID, first.studentId)
                    .apply {
                        if (first.studentName.isNotBlank()) {
                            putString(AccountStore.KEY_STUDENT_TITLE, first.studentName)
                        }
                    }
                    .apply()
                if (currentStudentId.isBlank()) {
                    currentStudentId = first.studentId
                    if (first.studentName.isNotBlank()) studentName = first.studentName
                }
            }
        }
        val requestedPeriodId = manualPeriodId
        val loaded = withContext(Dispatchers.IO) {
            val periodData = ElJurApi.periods(authToken, expectedStudent)
            val studentId = periodData.studentId.ifBlank { expectedStudent }
            val currentPeriod = ElJurApi.defaultPeriod(periodData.periods)
                ?: throw ElJurApi.ApiException("Не найден учебный период")
            val selectedPeriod = if (requestedPeriodId.isNotBlank()) {
                periodData.periods.firstOrNull { it.id == requestedPeriodId } ?: currentPeriod
            } else currentPeriod
            val viewingCurrent = selectedPeriod.id == currentPeriod.id
            // Все запросы к дневнику идут параллельно: вместо четырёх
            // последовательных обращений к серверу ждём одно самое долгое.
            coroutineScope {
                // Дневник и расписание — всегда за текущий период (сегодняшние уроки и ДЗ).
                val diaryAsync = async { ElJurApi.diary(authToken, studentId, currentPeriod.days) }
                // Оценки — за выбранный период.
                val marksAsync = async { ElJurApi.marks(authToken, studentId, selectedPeriod.days) }
                // Расписание может быть недоступно — не блокируем из-за него оценки и уроки.
                val scheduleAsync = async {
                    try {
                        ElJurApi.schedule(authToken, studentId, currentPeriod.days)
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
                // Лента «последних оценок» с сайта нужна только для текущего периода;
                // для прошлых берём даты из getmarks за этот период.
                val updatesAsync = async {
                    if (!viewingCurrent) return@async emptyList()
                    try {
                        ElJurApi.recentUpdates(authToken, studentId)
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
                // Итоговые оценки; раздел не критичен для остального дневника.
                val finalAsync = async {
                    try {
                        ElJurApi.finalAssessments(authToken, studentId)
                    } catch (e: Exception) {
                        emptyList()
                    }
                }

                val diary = diaryAsync.await()
                val marks = marksAsync.await()
                val schedule = scheduleAsync.await()
                val updatesFromApi = updatesAsync.await()
                val finalFromApi = finalAsync.await()
                val combined = mergeMarks(marks.recent, updatesFromApi)
                LoadedData(
                    lessons = diary.lessons,
                    subjects = marks.subjects,
                    updates = if (updatesFromApi.isNotEmpty()) updatesFromApi else marks.recent,
                    allMarks = combined,
                    homework = diary.homework,
                    homeworkDays = diary.homeworkDays,
                    weekSchedule = schedule,
                    finalSubjects = finalFromApi,
                    studentTitle = diary.studentTitle,
                    periods = periodData.periods,
                    periodId = selectedPeriod.id,
                    currentPeriodId = currentPeriod.id
                )
            }
        }
        // Пока шла загрузка, пользователь мог переключить аккаунт, ребёнка или период — старые данные не применяем.
        if (prefs.getString("token", null) != authToken ||
            (prefs.getString(AccountStore.KEY_STUDENT_ID, "") ?: "") != expectedStudent ||
            manualPeriodId != requestedPeriodId
        ) return
        DiaryCache.save(
            prefs,
            accountKey(authToken, expectedStudent),
            DiaryCache.Snapshot(
                lessons = loaded.lessons,
                subjects = loaded.subjects,
                updates = loaded.updates,
                allMarks = loaded.allMarks,
                homework = loaded.homework,
                homeworkDays = loaded.homeworkDays,
                weekSchedule = loaded.weekSchedule,
                finalSubjects = loaded.finalSubjects,
                periods = loaded.periods,
                periodId = loaded.periodId,
                currentPeriodId = loaded.currentPeriodId
            )
        )
        lessons = loaded.lessons
        subjects = loaded.subjects
        updates = loaded.updates
        allMarks = loaded.allMarks
        homework = loaded.homework
        homeworkDays = loaded.homeworkDays
        weekSchedule = loaded.weekSchedule
        finalSubjects = loaded.finalSubjects
        periods = loaded.periods
        currentPeriodId = loaded.currentPeriodId
        selectedPeriodId = loaded.periodId
        isReal = true
        val resolvedName = loaded.studentTitle.trim()
        if (resolvedName.isNotBlank() && currentStudentId == expectedStudent) {
            studentName = resolvedName
            prefs.edit().putString(AccountStore.KEY_STUDENT_TITLE, resolvedName).apply()
            savedAccounts = AccountStore.setStudentName(
                prefs, savedAccounts, authToken, expectedStudent, resolvedName
            )
        }
    }

    fun refresh(authToken: String) {
        if (demoMode) return
        scope.launch {
            loading = true
            error = null
            try {
                fetchData(authToken)
            } catch (e: Exception) {
                error = e.message?.ifBlank { null } ?: "Не удалось загрузить данные"
            } finally {
                loading = false
            }
        }
    }

    /** Переключает четверть/полугодие: подгружает оценки только за выбранный период. */
    fun selectPeriod(period: ElJurApi.StudentPeriod) {
        if (demoMode || authLoading) return
        val currentToken = token ?: return
        if (period.days.isBlank()) return
        if (period.id == selectedPeriodId && !loadingPeriod) return
        val previousPeriodId = selectedPeriodId
        val previousManual = manualPeriodId
        val requestId = ++periodRequestSeq
        manualPeriodId = period.id
        selectedPeriodId = period.id
        loadingPeriod = true
        scope.launch {
            try {
                val expectedStudent = prefs.getString(AccountStore.KEY_STUDENT_ID, "") ?: ""
                val loaded = withContext(Dispatchers.IO) {
                    val marks = ElJurApi.marks(currentToken, expectedStudent, period.days)
                    // Для текущего периода подмешиваем ленту обновлений (комментарии/типы работ).
                    val updatesFromApi = if (period.id == currentPeriodId) {
                        try {
                            ElJurApi.recentUpdates(currentToken, expectedStudent)
                        } catch (e: Exception) {
                            emptyList()
                        }
                    } else {
                        emptyList()
                    }
                    Triple(
                        marks.subjects,
                        if (updatesFromApi.isNotEmpty()) updatesFromApi else marks.recent,
                        mergeMarks(marks.recent, updatesFromApi)
                    )
                }
                if (prefs.getString("token", null) != currentToken ||
                    (prefs.getString(AccountStore.KEY_STUDENT_ID, "") ?: "") != expectedStudent ||
                    manualPeriodId != period.id
                ) return@launch
                subjects = loaded.first
                updates = loaded.second
                allMarks = loaded.third
                DiaryCache.save(
                    prefs,
                    accountKey(currentToken, expectedStudent),
                    DiaryCache.Snapshot(
                        lessons = lessons,
                        subjects = subjects,
                        updates = updates,
                        allMarks = allMarks,
                        homework = homework,
                        homeworkDays = homeworkDays,
                        weekSchedule = weekSchedule,
                        finalSubjects = finalSubjects,
                        periods = periods,
                        periodId = period.id,
                        currentPeriodId = currentPeriodId
                    )
                )
            } catch (e: Exception) {
                if (manualPeriodId == period.id) {
                    manualPeriodId = previousManual
                    selectedPeriodId = previousPeriodId
                }
                error = e.message?.ifBlank { null } ?: "Не удалось загрузить оценки за период"
            } finally {
                if (requestId == periodRequestSeq) loadingPeriod = false
            }
        }
    }

    fun activateAccount(
        credentials: AuthBus.Credentials,
        title: String,
        studentId: String = "",
        studentNameOverride: String = ""
    ) {
        ElJurApi.configure(credentials.vendor)
        val knownStudent = savedAccounts
            .firstOrNull { it.token == credentials.token && it.studentId == studentId }
            ?.studentName
            .orEmpty()
        val saved = SavedAccount(
            token = credentials.token,
            vendor = credentials.vendor.ifBlank { "edu" },
            login = credentials.login,
            title = title.ifBlank { credentials.login },
            studentName = studentNameOverride.ifBlank { knownStudent },
            studentId = studentId
        )
        savedAccounts = AccountStore.upsert(prefs, savedAccounts, saved)
        prefs.edit()
            .putString("token", saved.token)
            .putString("vendor", saved.vendor)
            .putString("esia_login", saved.login)
            .putString(AccountStore.KEY_ACCOUNT_TITLE, saved.title)
            .putString(AccountStore.KEY_STUDENT_TITLE, saved.studentName)
            .putString(AccountStore.KEY_STUDENT_ID, saved.studentId)
            .apply()
        accountLogin = saved.login
        studentName = saved.studentName
        currentStudentId = saved.studentId
        showAccountSwitcher = false
        accounts = emptyList()
        addingAccount = false
        DiaryCache.clear(prefs)
        MessageCache.clear(context)
        HomeworkReminders.clear(context)
        DiaryNotifications.reset(context)
        if (notifyEnabled) DiaryNotifications.schedule(context)
        authError = null
        error = null
        isReal = false
        lessons = emptyList()
        subjects = emptyList()
        updates = emptyList()
        allMarks = emptyList()
        homework = emptyList()
        homeworkDays = emptyList()
        weekSchedule = emptyList()
        finalSubjects = emptyList()
        periods = emptyList()
        currentPeriodId = ""
        selectedPeriodId = ""
        manualPeriodId = ""
        loadingPeriod = false
        periodRequestSeq++
        popupMark = null
        popupVisible = false
        showSearch = false
        focusSubject = null
        focusStudyDay = null
        if (token == saved.token) {
            refresh(saved.token)
        } else {
            token = saved.token
        }
    }

    /**
     * Подключает аккаунт: узнаёт у ЭлЖура всех учеников (у родителя их может быть
     * несколько), сохраняет каждого как отдельный аккаунт и открывает первого.
     */
    suspend fun connectAccount(credentials: AuthBus.Credentials, title: String = "") {
        ElJurApi.configure(credentials.vendor)
        val students = try {
            withContext(Dispatchers.IO) { ElJurApi.students(credentials.token) }
        } catch (e: Exception) {
            // Список учеников получить не удалось — подключаем как раньше, одним аккаунтом.
            emptyList()
        }
        val schoolTitle = title.ifBlank { credentials.login }
        val vendor = credentials.vendor.ifBlank { "edu" }
        val fresh = if (students.isEmpty()) {
            listOf(
                SavedAccount(
                    token = credentials.token,
                    vendor = vendor,
                    login = credentials.login,
                    title = schoolTitle
                )
            )
        } else {
            students.map { student ->
                SavedAccount(
                    token = credentials.token,
                    vendor = vendor,
                    login = credentials.login,
                    title = schoolTitle,
                    studentName = student.title,
                    studentId = student.id
                )
            }
        }
        savedAccounts = AccountStore.upsertAll(prefs, savedAccounts, fresh)
        val first = fresh.first()
        activateAccount(credentials, title, first.studentId, first.studentName)
    }

    /** Подключение из интерфейса (выбор школы, ручная ссылка): с индикатором и ошибкой. */
    fun addAccount(credentials: AuthBus.Credentials, title: String = "") {
        if (authLoading) return
        scope.launch {
            authLoading = true
            authError = null
            try {
                connectAccount(credentials, title)
            } catch (e: Exception) {
                authError = e.message?.ifBlank { null } ?: "Не удалось подключить аккаунт"
            } finally {
                ElJurApi.configure(prefs.getString("vendor", null))
                authLoading = false
            }
        }
    }

    fun switchAccount(account: SavedAccount) {
        activateAccount(
            AuthBus.Credentials(
                token = account.token,
                vendor = account.vendor,
                login = account.login
            ),
            account.title,
            account.studentId,
            account.studentName
        )
    }

    fun startAddAccount() {
        addingAccount = true
        accounts = emptyList()
        authError = null
    }

    fun cancelAddAccount() {
        addingAccount = false
        accounts = emptyList()
        authError = null
    }

    fun processRedirect(redirect: AuthBus.Redirect?) {
        if (redirect == null) {
            authError = "В ссылке не найден токен входа"
            return
        }
        scope.launch {
            authLoading = true
            authError = null
            try {
                if (!redirect.token.isNullOrBlank()) {
                    connectAccount(
                        AuthBus.Credentials(
                            token = redirect.token,
                            vendor = redirect.vendor?.ifBlank { "edu" } ?: "edu",
                            login = redirect.login ?: ""
                        )
                    )
                } else if (!redirect.vToken.isNullOrBlank()) {
                    val list = withContext(Dispatchers.IO) { ElJurApi.resolveVToken(redirect.vToken) }
                    if (list.size == 1) {
                        connectAccount(list.first().credentials, list.first().title)
                    } else {
                        accounts = list
                    }
                } else {
                    authError = "В ссылке не найден токен входа"
                }
            } catch (e: Exception) {
                authError = e.message?.ifBlank { null } ?: "Не удалось подключить аккаунт"
            } finally {
                ElJurApi.configure(prefs.getString("vendor", null))
                authLoading = false
            }
        }
    }

    fun openBrowser() {
        authError = null
        browserUrl = AuthBus.ESIA_URL
    }

    fun checkUpdates(manual: Boolean) {
        if (otaChecking) return
        otaChecking = true
        scope.launch {
            val info = withContext(Dispatchers.IO) { Ota.fetchLatest() }
            otaChecking = false
            if (info == null) {
                if (manual) {
                    Toast.makeText(
                        context,
                        "Не удалось проверить обновления. Проверьте интернет",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return@launch
            }
            Ota.storeReleaseDate(prefs, info)
            if (info.versionCode == appVersion.first) {
                releaseDate = Ota.formatReleaseDate(info.publishedAt)
            }
            if (info.versionCode > appVersion.first) {
                otaInfo = info
                otaVisible = true
            } else if (manual) {
                Toast.makeText(
                    context,
                    "У вас последняя версия — ${appVersion.second}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun setBackdrop(id: String) {
        val safe = normalizeBackdropId(id)
        prefs.edit().putString("backdrop_id", safe).apply()
        backdropId = safe
    }

    fun deletePhoto() {
        deleteBackdrop(context)
        hasPhoto = false
        setBackdrop(StockBackdrops.DEFAULT)
    }

    fun deleteFont() {
        FontBus.delete(context)
        hasCustomFont = false
        prefs.edit().putString("font_family", "normal").apply()
        fontFamilyId = "normal"
    }

    fun startDemo() {
        tabIndex = startTab
        demoMode = true
        token = null
        isReal = true
        error = null
        authError = null
        loading = false
        lessons = DemoData.lessons
        subjects = DemoData.grades
        updates = DemoData.updates
        allMarks = DemoData.recentMarks
        homework = DemoData.homework
        homeworkDays = DemoData.homeworkDays
        weekSchedule = DemoData.schedule
        finalSubjects = DemoData.finalSubjects
        periods = emptyList()
        currentPeriodId = ""
        selectedPeriodId = ""
        manualPeriodId = ""
        loadingPeriod = false
        periodRequestSeq++
        popupMark = null
        popupVisible = false
        showSearch = false
        showAccountSwitcher = false
        focusSubject = null
        focusStudyDay = null
        composeNew = false
    }

    fun exitDemo() {
        demoMode = false
        isReal = false
        lessons = emptyList()
        subjects = emptyList()
        updates = emptyList()
        allMarks = emptyList()
        homework = emptyList()
        homeworkDays = emptyList()
        weekSchedule = emptyList()
        finalSubjects = emptyList()
        periods = emptyList()
        currentPeriodId = ""
        selectedPeriodId = ""
        manualPeriodId = ""
        loadingPeriod = false
        periodRequestSeq++
        popupMark = null
        popupVisible = false
        showSearch = false
        showAccountSwitcher = false
        focusSubject = null
        focusStudyDay = null
        composeNew = false
        error = null
        tabIndex = startTab
    }

    fun logout() {
        if (demoMode) {
            exitDemo()
            return
        }
        val current = token
        if (!current.isNullOrBlank()) {
            savedAccounts = AccountStore.remove(prefs, savedAccounts, current, currentStudentId)
        }
        prefs.edit()
            .remove("token")
            .remove("vendor")
            .remove("esia_login")
            .remove(AccountStore.KEY_ACCOUNT_TITLE)
            .remove(AccountStore.KEY_STUDENT_TITLE)
            .remove(AccountStore.KEY_STUDENT_ID)
            .remove(DiaryNotifications.KEY_ENABLED)
            .apply()
        DiaryCache.clear(prefs)
        MessageCache.clear(context)
        HomeworkReminders.clear(context)
        DiaryNotifications.reset(context)
        DiaryNotifications.cancel(context)
        notifyEnabled = false
        addingAccount = false
        token = null
        accountLogin = null
        studentName = ""
        currentStudentId = ""
        showAccountSwitcher = false
        isReal = false
        lessons = emptyList()
        subjects = emptyList()
        updates = emptyList()
        allMarks = emptyList()
        homework = emptyList()
        homeworkDays = emptyList()
        weekSchedule = emptyList()
        finalSubjects = emptyList()
        periods = emptyList()
        currentPeriodId = ""
        selectedPeriodId = ""
        manualPeriodId = ""
        loadingPeriod = false
        periodRequestSeq++
        popupMark = null
        popupVisible = false
        accounts = emptyList()
        authError = null
        authLoading = false
        error = null
        focusSubject = null
        focusStudyDay = null
        showSearch = false
        tabIndex = startTab
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { saveBackdropUri(context, uri) }
                if (ok) {
                    hasPhoto = true
                    setBackdrop("photo")
                    Toast.makeText(context, "Фото установлено", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Не удалось прочитать фото", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val bytes = try {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } catch (e: Exception) {
                        null
                    }
                    bytes != null && FontBus.save(context, bytes)
                }
                if (ok) {
                    hasCustomFont = true
                    prefs.edit().putString("font_family", "custom").apply()
                    fontFamilyId = "custom"
                    Toast.makeText(context, "Шрифт загружен", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        context,
                        "Не удалось загрузить шрифт. Нужен .ttf/.otf до 900 КБ",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun applyNotifyEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(DiaryNotifications.KEY_ENABLED, enabled).apply()
        notifyEnabled = enabled
        if (enabled) {
            DiaryNotifications.ensureChannel(context)
            DiaryNotifications.reset(context)
            DiaryNotifications.schedule(context)
            // Сразу запоминаем текущие оценки/письма/ДЗ, чтобы не присылать старые.
            Thread { DiaryNotifications.runCheck(context.applicationContext) }.start()
        } else {
            DiaryNotifications.cancel(context)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            applyNotifyEnabled(true)
        } else {
            Toast.makeText(
                context,
                "Без разрешения уведомления не смогут показываться",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun changeNotifyEnabled(enabled: Boolean) {
        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            applyNotifyEnabled(enabled)
        }
    }

    fun backupSettings(uri: Uri) {
        scope.launch {
            try {
                val root = JSONObject().apply {
                    put("version", 1)
                    put("appearance", appearance)
                    put("theme_id", appearance)
                    put("accent_color", accentHex)
                    put("font_scale", fontScaleId)
                    put("font_family", fontFamilyId)
                    put("backdrop_id", backdropId)
                    put("icon_id", iconId)
                    put("glass_opacity", glassOpacity.toDouble())
                    put("corner_scale", cornerScale.toDouble())
                    put("backdrop_dim", backdropDim.toDouble())
                    put("start_tab", startTab)
                    put("notify_enabled", notifyEnabled)
                    put("notify_interval_min", notifyInterval)
                    put("notify_grades", notifyGrades)
                    put("notify_homework", notifyHomework)
                    put("notify_messages", notifyMessages)
                }
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Не удалось открыть файл")
                    stream.use { it.write(root.toString(2).toByteArray(Charsets.UTF_8)) }
                }
                Toast.makeText(context, "Настройки сохранены", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    e.message?.ifBlank { "Не удалось сохранить настройки" }
                        ?: "Не удалось сохранить настройки",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun restoreSettings(uri: Uri) {
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)
                        ?.use { it.readBytes().toString(Charsets.UTF_8) }
                } ?: throw IllegalStateException("Не удалось открыть файл")
                val root = JSONObject(raw)
                if (!root.has("theme_id") && !root.has("icon_id") && !root.has("notify_enabled")) {
                    throw IllegalStateException("Это не файл настроек Дневника")
                }
                val themeRaw = root.optString("theme_id")
                val appearanceRaw = root.optString("appearance", "")
                val legacyPalette = DiaryThemes.all.firstOrNull { it.id == themeRaw }
                val newAppearance = when (appearanceRaw) {
                    "light", "dark" -> appearanceRaw
                    else -> when {
                        legacyPalette != null -> if (legacyPalette.isLight) "light" else "dark"
                        themeRaw == "dynamic" -> "dark"
                        else -> appearance
                    }
                }
                val legacyAccent = legacyPalette?.let {
                    DiaryThemes.legacyAccent(legacyPalette.id, null)
                }
                val newAccent = if (root.has("accent_color")) {
                    DiaryThemes.normalizeAccent(root.optString("accent_color"))
                        ?: legacyAccent
                        ?: accentHex
                } else {
                    legacyAccent ?: accentHex
                }
                val scaleRaw = root.optString("font_scale", fontScaleId)
                val newScale = if (scaleRaw in setOf("small", "normal", "large", "xlarge")) {
                    scaleRaw
                } else "normal"
                val fontRaw = root.optString("font_family", fontFamilyId)
                val newFont = when {
                    fontRaw == "custom" && FontBus.has(context) -> "custom"
                    AppFonts.all.any { it.id == fontRaw } -> fontRaw
                    else -> "normal"
                }
                val backdropRaw = normalizeBackdropId(root.optString("backdrop_id", backdropId))
                val newBackdrop = if (backdropRaw == "photo" && !hasPhoto) {
                    StockBackdrops.DEFAULT
                } else backdropRaw
                val iconRaw = root.optString("icon_id", iconId)
                val newIcon = AppIcons.all.firstOrNull { it.id == iconRaw }?.id ?: "default"
                val newGlass = root.optDouble("glass_opacity", glassOpacity.toDouble())
                    .toFloat().coerceIn(0.4f, 1.35f)
                val newCorner = root.optDouble("corner_scale", cornerScale.toDouble())
                    .toFloat().coerceIn(0.55f, 1.4f)
                val newDim = root.optDouble("backdrop_dim", backdropDim.toDouble())
                    .toFloat().coerceIn(0f, 0.85f)
                val newStartTab = root.optInt("start_tab", startTab).coerceIn(0, 2)
                val newEnabled = root.optBoolean("notify_enabled", notifyEnabled)
                val intervalRaw = root.optInt("notify_interval_min", notifyInterval)
                val newInterval = DiaryNotifications.intervals
                    .firstOrNull { it.first == intervalRaw }?.first ?: 60
                val newGrades = root.optBoolean("notify_grades", notifyGrades)
                val newHomework = root.optBoolean("notify_homework", notifyHomework)
                val newMessages = root.optBoolean("notify_messages", notifyMessages)

                val editor = prefs.edit()
                    .putString("appearance", newAppearance)
                    .putString("theme_id", newAppearance)
                    .putString("accent_color", newAccent)
                    .putString("font_scale", newScale)
                    .putString("font_family", newFont)
                    .putString("backdrop_id", newBackdrop)
                    .putString("icon_id", newIcon)
                    .putFloat("glass_opacity", newGlass)
                    .putFloat("corner_scale", newCorner)
                    .putFloat("backdrop_dim", newDim)
                    .putInt("start_tab", newStartTab)
                    .putInt(DiaryNotifications.KEY_INTERVAL, newInterval)
                    .putBoolean(DiaryNotifications.KEY_GRADES, newGrades)
                    .putBoolean(DiaryNotifications.KEY_HOMEWORK, newHomework)
                    .putBoolean(DiaryNotifications.KEY_MESSAGES, newMessages)
                editor.apply()

                appearance = newAppearance
                accentHex = newAccent
                fontScaleId = newScale
                fontFamilyId = newFont
                backdropId = newBackdrop
                iconId = newIcon
                glassOpacity = newGlass
                cornerScale = newCorner
                backdropDim = newDim
                startTab = newStartTab
                AppIcons.apply(context, newIcon)
                notifyInterval = newInterval
                notifyGrades = newGrades
                notifyHomework = newHomework
                notifyMessages = newMessages
                applyNotifyEnabled(newEnabled)
                Toast.makeText(context, "Настройки восстановлены", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    e.message?.ifBlank { "Не удалось восстановить настройки" }
                        ?: "Не удалось восстановить настройки",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    LaunchedEffect(token) {
        val current = token
        if (!current.isNullOrBlank()) refresh(current)
    }

    LaunchedEffect(Unit) {
        if (notifyEnabled) {
            DiaryNotifications.ensureChannel(context)
            DiaryNotifications.schedule(context)
        }
        HomeworkReminders.reschedule(context)
    }

    LaunchedEffect(Unit) {
        NavBus.pending.collect { target ->
            val nav = target ?: return@collect
            tabIndex = nav.tab
            if (!nav.subject.isNullOrBlank()) focusSubject = nav.subject
            if (!nav.day.isNullOrBlank()) focusStudyDay = nav.day
            if (nav.compose) composeNew = true
            NavBus.pending.value = null
        }
    }

    // Приводим включённую иконку в соответствие с сохранённым выбором.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            AppIcons.apply(context, iconId)
        }
    }

    val redirect by AuthBus.redirectUri.collectAsState()
    LaunchedEffect(redirect) {
        val current = redirect ?: return@LaunchedEffect
        AuthBus.redirectUri.value = null
        processRedirect(AuthBus.parse(current))
    }

    LaunchedEffect(Unit) {
        BackdropBus.updated.collect {
            hasPhoto = hasBackdropPhoto(context)
            backdropId = normalizeBackdropId(prefs.getString("backdrop_id", StockBackdrops.DEFAULT))
        }
    }

    LaunchedEffect(Unit) {
        FontBus.updated.collect {
            hasCustomFont = FontBus.has(context)
            fontFamilyId = prefs.getString("font_family", "normal") ?: "normal"
        }
    }

    // Тихая автопроверка OTA-обновлений при запуске + «Что нового» после обновления.
    LaunchedEffect(Unit) {
        val (code, name) = Ota.currentVersion(context)
        val previousCode = prefs.getInt(Ota.KEY_LAST_RUN, 0)
        val justUpdated = previousCode in 1 until code
        if (previousCode != code) {
            prefs.edit().putInt(Ota.KEY_LAST_RUN, code).apply()
        }
        if (justUpdated) {
            // Окно показываем сразу, текст «что нового» подставится из update.json.
            whatsNewVersion = name
            whatsNewNotes = ""
        }
        val autoCheck = prefs.getBoolean(Ota.KEY_AUTO_CHECK, true)
        if (!justUpdated && !autoCheck) return@LaunchedEffect
        val info = withContext(Dispatchers.IO) { Ota.fetchLatest() }
        if (info != null) {
            Ota.storeReleaseDate(prefs, info)
            if (info.versionCode == code) {
                releaseDate = Ota.formatReleaseDate(info.publishedAt)
            }
        }
        if (justUpdated) {
            if (info != null && info.versionCode == code) {
                whatsNewNotes = info.notes
            }
        } else if (info != null) {
            val skipped = prefs.getInt(Ota.KEY_SKIPPED, 0)
            if (info.versionCode > code && info.versionCode != skipped) {
                otaInfo = info
                otaVisible = true
            }
        }
    }

    // Нажатие на уведомление «Доступно обновление» сразу открывает окно обновления.
    val updateRequested by UpdateBus.pending.collectAsState()
    LaunchedEffect(updateRequested) {
        if (updateRequested) {
            UpdateBus.pending.value = false
            prefs.edit().putInt(Ota.KEY_SKIPPED, 0).apply()
            checkUpdates(manual = true)
        }
    }

    val fontScale = when (fontScaleId) {
        "small" -> 0.88f
        "large" -> 1.15f
        "xlarge" -> 1.3f
        else -> 1f
    }
    val customFamily = remember(fontFamilyId, hasCustomFont, context) {
        if (fontFamilyId == "custom" && hasCustomFont) FontBus.family(context) else null
    }
    val selectedFontFamily = customFamily ?: AppFonts.fromId(fontFamilyId).family

    val view = LocalView.current
    SideEffect {
        if (!view.isInEditMode) {
            (context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = palette.isLight
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = palette.isLight
            }
        }
    }

    val uiStyle = DiaryUiStyle(
        glassOpacity = glassOpacity,
        cornerScale = cornerScale,
        backdropDim = backdropDim
    )
    CompositionLocalProvider(
        LocalDiaryPalette provides palette,
        LocalFontScale provides fontScale,
        LocalUiStyle provides uiStyle,
        LocalCornerScale provides cornerScale
    ) {
        MaterialTheme(
            colorScheme = palette.colorScheme(),
            typography = remember(selectedFontFamily) { Typography().withFontFamily(selectedFontFamily) }
        ) {
            CompositionLocalProvider(
                LocalTextStyle provides TextStyle(fontFamily = selectedFontFamily)
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().background(palette.background)) {
                    // Широкий режим для планшетов и ландшафта: две колонки и боковая навигация.
                    val wide = maxWidth >= 600.dp
                    DiaryBackdrop(backdropId)

                    if ((token.isNullOrBlank() && !demoMode) || addingAccount) {
                        LoginScreen(
                            loading = authLoading,
                            error = authError,
                            accounts = accounts,
                            onOpenBrowser = { openBrowser() },
                            onSelectAccount = { account ->
                                addAccount(account.credentials, account.title)
                            },
                            onSubmitLink = { text ->
                                val parsed = AuthBus.parseLink(text)
                                if (parsed == null) authError = "Не получилось найти v_token в ссылке"
                                else processRedirect(parsed)
                            },
                            savedAccounts = savedAccounts,
                            onSelectSaved = { account -> switchAccount(account) },
                            addingAccount = addingAccount,
                            onCancelAdd = { cancelAddAccount() },
                            onTryDemo = { startDemo() }
                        )
                    } else if (!isReal) {
                        if (error != null) {
                            StartupError(
                                message = error!!,
                                onRetry = { refresh(token!!) },
                                onLogout = { logout() }
                            )
                        } else {
                            LoadingState()
                        }
                    } else {
                        val tabPosition = tabs.indexOfFirst { it.id == tabIndex }.coerceAtLeast(0)
                        fun selectTab(position: Int) {
                            val selected = tabs.getOrNull(position)?.id ?: return
                            if (selected != tabIndex) {
                                tabIndex = selected
                                if (selected != TAB_GRADES) focusSubject = null
                            }
                        }
                        // Вкладки, которые уже открывали: после первого показа они остаются
                        // в дереве композиции, поэтому переключение мгновенное, а прокрутка,
                        // выбранный день и загруженные письма сохраняются.
                        var visitedTabs by remember { mutableStateOf(setOf(tabIndex)) }
                        val initialTabId = remember { tabIndex }
                        // Позиция вкладки, с которой начался переход (для направления анимации).
                        val previousTabPosition = remember { intArrayOf(tabPosition) }
                        SideEffect { previousTabPosition[0] = tabPosition }
                        LaunchedEffect(tabIndex) {
                            if (tabIndex !in visitedTabs) visitedTabs = visitedTabs + tabIndex
                        }
                        val headerAccountLabel = studentName.ifBlank {
                            savedAccounts
                                .firstOrNull { it.token == token && it.studentId == currentStudentId }
                                ?.displayTitle
                                ?: accountLogin?.takeIf { it.isNotBlank() }
                                ?: "Аккаунт"
                        }
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = Color.Transparent,
                            topBar = {
                                PhoneTopBar(
                                    title = tabs.firstOrNull { it.id == tabIndex }?.label
                                        ?: tabs.first().label,
                                    subtitle = todayLongTitle() + when {
                                        demoMode -> " · демо-режим"
                                        loading -> " · обновление"
                                        else -> ""
                                    },
                                    isRefreshing = loading && !demoMode,
                                    onRefresh = {
                                        if (!demoMode) token?.let { refresh(it) }
                                    },
                                    onSearch = { showSearch = true },
                                    accountLabel = if (demoMode) "Демо" else headerAccountLabel,
                                    onAccountClick = {
                                        if (demoMode) exitDemo() else showAccountSwitcher = true
                                    },
                                    compact = wide
                                )
                            },
                            bottomBar = {
                                if (!wide) {
                                    PhoneBottomBar(
                                        tabs = tabs,
                                        selectedIndex = tabPosition,
                                        onSelect = { position -> selectTab(position) }
                                    )
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                if (wide) {
                                    WideNavRail(
                                        tabs = tabs,
                                        selectedIndex = tabPosition,
                                        onSelect = { position -> selectTab(position) }
                                    )
                                }
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                ) {
                                if (demoMode) {
                                    DemoBanner(onExit = { exitDemo() })
                                    Spacer(Modifier.height(4.dp))
                                }
                                if (error != null) {
                                    ErrorBanner(
                                        message = error!!,
                                        onRetry = { token?.let { refresh(it) } }
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }

                                PullToRefreshBox(
                                    isRefreshing = loading && !demoMode,
                                    onRefresh = { if (!demoMode) token?.let { refresh(it) } },
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    // Вкладки после первого открытия остаются в дереве композиции:
                                    // переключение мгновенное, состояние экранов сохраняется.
                                    Box(Modifier.fillMaxSize()) {
                                        tabs.forEachIndexed { position, tab ->
                                            val id = tab.id
                                            val active = id == tabIndex
                                            if (active || id in visitedTabs) {
                                                key(id) {
                                                    TabPane(
                                                        active = active,
                                                        panePosition = position,
                                                        activePosition = tabPosition,
                                                        fromPosition = previousTabPosition[0],
                                                        animateOnFirstShow = id != initialTabId,
                                                        modifier = Modifier.fillMaxSize()
                                                    ) {
                                                        when (id) {
                                            TAB_GRADES -> GradesScreen(
                                                subjects = subjects,
                                                updates = updates,
                                                allMarks = allMarks,
                                                isReal = isReal,
                                                finalSubjects = finalSubjects,
                                                homeworkDays = homeworkDays,
                                                homework = homework,
                                                markNotes = markNotes,
                                                studentPeriods = periods,
                                                selectedPeriodId = selectedPeriodId,
                                                currentPeriodId = currentPeriodId,
                                                periodsLoading = loadingPeriod,
                                                onSelectPeriod = { period -> selectPeriod(period) },
                                                focusSubject = focusSubject,
                                                onFocusHandled = { focusSubject = null },
                                                onMarkClick = { mark ->
                                                    popupMark = mark
                                                    popupVisible = true
                                                },
                                                wide = wide
                                            )
                                            TAB_STUDY -> StudyScreen(
                                                schedule = weekSchedule,
                                                lessons = lessons,
                                                homeworkDays = homeworkDays,
                                                homework = homework,
                                                marks = allMarks,
                                                isReal = isReal,
                                                focusDay = focusStudyDay,
                                                onFocusHandled = { focusStudyDay = null },
                                                wide = wide
                                            )
                                            TAB_MESSAGES -> MessagesScreen(
                                                token = token.orEmpty(),
                                                isReal = isReal,
                                                openComposeRequest = composeNew,
                                                onComposeRequestHandled = { composeNew = false },
                                                wide = wide,
                                                demo = demoMode
                                            )
                                            else -> Box(
                                                Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.TopCenter
                                            ) {
                                                Box(
                                                    Modifier
                                                        .fillMaxHeight()
                                                        .fillMaxWidth(if (wide) 0.86f else 1f)
                                                ) {
                                                SettingsScreen(
                                                appearance = appearance,
                                                onAppearanceChange = { mode -> applyAppearance(mode) },
                                                accentHex = accentHex,
                                                onAccentChange = { hex -> applyAccent(hex) },
                                                uiStyle = uiStyle,
                                                onGlassOpacityChange = { value ->
                                                    val clamped = value.coerceIn(0.4f, 1.35f)
                                                    prefs.edit().putFloat("glass_opacity", clamped).apply()
                                                    glassOpacity = clamped
                                                },
                                                onCornerScaleChange = { value ->
                                                    val clamped = value.coerceIn(0.55f, 1.4f)
                                                    prefs.edit().putFloat("corner_scale", clamped).apply()
                                                    cornerScale = clamped
                                                },
                                                onBackdropDimChange = { value ->
                                                    val clamped = value.coerceIn(0f, 0.85f)
                                                    prefs.edit().putFloat("backdrop_dim", clamped).apply()
                                                    backdropDim = clamped
                                                },
                                                onResetUiStyle = {
                                                    prefs.edit()
                                                        .putFloat("glass_opacity", DiaryUiStyle.DEFAULT_GLASS)
                                                        .putFloat("corner_scale", DiaryUiStyle.DEFAULT_CORNER)
                                                        .putFloat("backdrop_dim", DiaryUiStyle.DEFAULT_BACKDROP_DIM)
                                                        .apply()
                                                    glassOpacity = DiaryUiStyle.DEFAULT_GLASS
                                                    cornerScale = DiaryUiStyle.DEFAULT_CORNER
                                                    backdropDim = DiaryUiStyle.DEFAULT_BACKDROP_DIM
                                                },
                                                fontScaleId = fontScaleId,
                                                onFontScaleChange = { id ->
                                                    prefs.edit().putString("font_scale", id).apply()
                                                    fontScaleId = id
                                                },
                                                fontFamilyId = fontFamilyId,
                                                onFontFamilyChange = { id ->
                                                    prefs.edit().putString("font_family", id).apply()
                                                    fontFamilyId = id
                                                },
                                                hasCustomFont = hasCustomFont,
                                                onUploadFont = {
                                                    try {
                                                        fontPicker.launch("*/*")
                                                    } catch (e: Exception) {
                                                        Toast.makeText(context, "Не найден выбор файлов", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                onDeleteFont = { deleteFont() },
                                                backdropId = backdropId,
                                                hasPhoto = hasPhoto,
                                                onBackdropChange = { id -> setBackdrop(id) },
                                                onPickPhoto = {
                                                    try {
                                                        photoPicker.launch("image/*")
                                                    } catch (e: Exception) {
                                                        Toast.makeText(context, "Не найден выбор фото", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                onDeletePhoto = { deletePhoto() },
                                                iconId = iconId,
                                                onIconChange = { id ->
                                                    prefs.edit().putString("icon_id", id).apply()
                                                    iconId = id
                                                    scope.launch(Dispatchers.IO) {
                                                        AppIcons.apply(context, id)
                                                    }
                                                },
                                                startTab = startTab,
                                                onStartTabChange = { index ->
                                                    val safe = index.coerceIn(0, 2)
                                                    prefs.edit().putInt("start_tab", safe).apply()
                                                    startTab = safe
                                                },
                                                notifyEnabled = notifyEnabled,
                                                onNotifyEnabledChange = { enabled -> changeNotifyEnabled(enabled) },
                                                notifyInterval = notifyInterval,
                                                onNotifyIntervalChange = { minutes ->
                                                    prefs.edit()
                                                        .putInt(DiaryNotifications.KEY_INTERVAL, minutes)
                                                        .apply()
                                                    notifyInterval = minutes
                                                    if (notifyEnabled) DiaryNotifications.schedule(context)
                                                },
                                                notifyGrades = notifyGrades,
                                                onNotifyGradesChange = { value ->
                                                    prefs.edit()
                                                        .putBoolean(DiaryNotifications.KEY_GRADES, value)
                                                        .apply()
                                                    notifyGrades = value
                                                },
                                                notifyHomework = notifyHomework,
                                                onNotifyHomeworkChange = { value ->
                                                    prefs.edit()
                                                        .putBoolean(DiaryNotifications.KEY_HOMEWORK, value)
                                                        .apply()
                                                    notifyHomework = value
                                                },
                                                notifyMessages = notifyMessages,
                                                onNotifyMessagesChange = { value ->
                                                    prefs.edit()
                                                        .putBoolean(DiaryNotifications.KEY_MESSAGES, value)
                                                        .apply()
                                                    notifyMessages = value
                                                },
                                                onBackupSettings = { uri -> backupSettings(uri) },
                                                onRestoreSettings = { uri -> restoreSettings(uri) },
                                                accountLogin = accountLogin,
                                                savedAccounts = savedAccounts,
                                                currentToken = token,
                                                currentStudentId = currentStudentId,
                                                onSwitchAccount = { account -> switchAccount(account) },
                                                onAddAccount = { startAddAccount() },
                                                onRemoveAccount = { account ->
                                                    if (account.token != token || account.studentId != currentStudentId) {
                                                        savedAccounts = AccountStore.remove(
                                                            prefs,
                                                            savedAccounts,
                                                            account.token,
                                                            account.studentId
                                                        )
                                                    }
                                                },
                                                versionName = appVersion.second,
                                                updateChecking = otaChecking,
                                                onCheckUpdates = { checkUpdates(true) },
                                                onLogout = { logout() },
                                                demoMode = demoMode,
                                                onExitDemo = { exitDemo() },
                                                versionCode = appVersion.first,
                                                releaseDate = releaseDate,
                                                autoCheckUpdates = autoCheckUpdates,
                                                onAutoCheckUpdatesChange = { value ->
                                                    prefs.edit()
                                                        .putBoolean(Ota.KEY_AUTO_CHECK, value)
                                                        .apply()
                                                    autoCheckUpdates = value
                                                }
                                            )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    if (!crashReport.isNullOrBlank() && !token.isNullOrBlank()) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(start = 16.dp, end = 16.dp, bottom = 104.dp)
                        ) {
                            Text(
                                "Ошибка: ${crashReport!!.take(180)}\n(нажмите, чтобы скрыть)",
                                color = palette.pink,
                                fontSize = 10.ssp,
                                modifier = Modifier
                                    .clickable {
                                        prefs.edit().remove("last_crash").apply()
                                        crashReport = null
                                    }
                            )
                        }
                    }
                    // Затемнение под всплывающим окном оценки — на весь экран, включая системные панели.
                    AnimatedVisibility(
                        visible = popupVisible,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(140))
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.55f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { closePopup() }
                        )
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AnimatedVisibility(
                            visible = popupVisible,
                            enter = fadeIn(tween(180)) + scaleIn(
                                initialScale = 0.85f,
                                animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f)
                            ),
                            exit = fadeOut(tween(120)) + scaleOut(
                                targetScale = 0.9f,
                                animationSpec = tween(140)
                            )
                        ) {
                            popupMark?.let { mark ->
                                val noteId = markKey(mark)
                                GradePopup(
                                    mark = mark,
                                    note = markNotes[noteId].orEmpty(),
                                    onNoteChange = { text -> updateMarkNote(noteId, text) },
                                    onDismiss = { closePopup() }
                                )
                            }
                        }
                    }

                    if (showSearch) {
                        SearchDialog(
                            subjects = subjects,
                            allMarks = allMarks,
                            homeworkDays = homeworkDays,
                            homework = homework,
                            markNotes = markNotes,
                            onMarkClick = { mark ->
                                showSearch = false
                                popupMark = mark
                                popupVisible = true
                            },
                            onHomeworkClick = { dayKey ->
                                showSearch = false
                                focusStudyDay = dayKey
                                tabIndex = 1
                            },
                            onDismiss = { showSearch = false }
                        )
                    }

                    if (showAccountSwitcher) {
                        AccountSwitcherDialog(
                            accounts = savedAccounts,
                            currentToken = token,
                            currentStudentId = currentStudentId,
                            onSelect = { account ->
                                showAccountSwitcher = false
                                if (account.token != token || account.studentId != currentStudentId) {
                                    switchAccount(account)
                                }
                            },
                            onAdd = {
                                showAccountSwitcher = false
                                startAddAccount()
                            },
                            onDismiss = { showAccountSwitcher = false }
                        )
                    }

                    // Встроенный браузер: ловим редирект Госуслуг и сразу добавляем аккаунт.
                    browserUrl?.let { url ->
                        InAppBrowser(
                            url = url,
                            onRedirect = { uri ->
                                browserUrl = null
                                processRedirect(AuthBus.parse(uri))
                            },
                            onClose = { browserUrl = null }
                        )
                    }

                    // «Что нового» после обновления приложения.
                    whatsNewVersion?.let { version ->
                        WhatsNewDialog(
                            versionName = version,
                            notes = whatsNewNotes,
                            onDismiss = { whatsNewVersion = null }
                        )
                    }

                    // OTA: окно обновления (поверх приложения, под заставкой).
                    if (otaVisible && otaInfo != null) {
                        UpdateDialog(
                            info = otaInfo!!,
                            currentVersion = appVersion.second,
                            onDismiss = {
                                prefs.edit().putInt(Ota.KEY_SKIPPED, otaInfo!!.versionCode).apply()
                                otaVisible = false
                            }
                        )
                    }

                    AnimatedSplash(iconId = iconId)
                }
            }
        }
    }
}

@Composable
private fun StartupError(message: String, onRetry: () -> Unit, onLogout: () -> Unit) {
    val colors = DiaryColors.current
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EmptyState(
            icon = R.drawable.ic_warning,
            title = "Не удалось загрузить дневник",
            subtitle = message
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            TextButton(onClick = onRetry) {
                Text("Повторить", color = colors.accentLight, fontSize = 14.ssp)
            }
            TextButton(onClick = onLogout) {
                Text("Выйти из аккаунта", color = colors.textMuted, fontSize = 14.ssp)
            }
        }
    }
}

/**
 * Одна вкладка в общем контейнере. При переключении плавно появляется/исчезает
 * (лёгкий сдвиг в сторону вкладки + масштаб), но не уничтожается: состояние экрана
 * сохраняется, а повторное открытие происходит мгновенно.
 *
 * Анимация идёт через graphicsLayer: кадры не вызывают рекомпозицию экрана.
 */
@Composable
private fun TabPane(
    active: Boolean,
    panePosition: Int,
    activePosition: Int,
    fromPosition: Int,
    animateOnFirstShow: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    // progress: 0 — вкладка на месте, 1 — скрыта (сдвинута в сторону и прозрачна).
    val progress = remember {
        Animatable(
            when {
                !active -> 1f
                animateOnFirstShow -> 1f
                else -> 0f
            }
        )
    }
    // Сторона появления/ухода (-1 слева, +1 справа). Пока вкладка активна,
    // сторона не пересчитывается, чтобы сдвиг не менял направление на лету.
    val side = remember {
        floatArrayOf(
            when {
                panePosition < fromPosition -> -1f
                panePosition > fromPosition -> 1f
                else -> 1f
            }
        )
    }
    if (active) {
        if (panePosition != fromPosition) {
            side[0] = if (panePosition < fromPosition) -1f else 1f
        }
    } else {
        side[0] = if (panePosition < activePosition) -1f else 1f
    }
    LaunchedEffect(active) {
        progress.animateTo(
            targetValue = if (active) 0f else 1f,
            animationSpec = tween(
                durationMillis = if (active) 240 else 170,
                easing = FastOutSlowInEasing
            )
        )
    }
    // Скрытые вкладки не перехватывают касания и не читаются TalkBack-ом.
    val hiddenGuard = if (active) {
        Modifier
    } else {
        Modifier
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
            .clearAndSetSemantics { }
    }
    Box(
        modifier
            .fillMaxSize()
            .zIndex(if (active) 1f else 0f)
            .graphicsLayer {
                val p = progress.value
                alpha = 1f - p
                translationX = side[0] * p * 0.055f * size.width
                val scale = 1f - 0.02f * p
                scaleX = scale
                scaleY = scale
            }
            .then(hiddenGuard)
    ) {
        content()
    }
}
