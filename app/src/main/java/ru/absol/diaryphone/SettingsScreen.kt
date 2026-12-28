package ru.absol.diaryphone

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    appearance: String,
    onAppearanceChange: (String) -> Unit,
    accentHex: String?,
    onAccentChange: (String) -> Unit,
    uiStyle: DiaryUiStyle,
    onGlassOpacityChange: (Float) -> Unit,
    onCornerScaleChange: (Float) -> Unit,
    onBackdropDimChange: (Float) -> Unit,
    onResetUiStyle: () -> Unit,
    fontScaleId: String,
    onFontScaleChange: (String) -> Unit,
    fontFamilyId: String,
    onFontFamilyChange: (String) -> Unit,
    hasCustomFont: Boolean,
    onUploadFont: () -> Unit,
    onDeleteFont: () -> Unit,
    backdropId: String,
    hasPhoto: Boolean,
    onBackdropChange: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onDeletePhoto: () -> Unit,
    iconId: String,
    onIconChange: (String) -> Unit,
    startTab: Int,
    onStartTabChange: (Int) -> Unit,
    notifyEnabled: Boolean,
    onNotifyEnabledChange: (Boolean) -> Unit,
    notifyInterval: Int,
    onNotifyIntervalChange: (Int) -> Unit,
    notifyGrades: Boolean,
    onNotifyGradesChange: (Boolean) -> Unit,
    notifyHomework: Boolean,
    onNotifyHomeworkChange: (Boolean) -> Unit,
    notifyMessages: Boolean,
    onNotifyMessagesChange: (Boolean) -> Unit,
    onBackupSettings: (Uri) -> Unit,
    onRestoreSettings: (Uri) -> Unit,
    accountLogin: String?,
    savedAccounts: List<SavedAccount>,
    currentToken: String?,
    onSwitchAccount: (SavedAccount) -> Unit,
    onAddAccount: () -> Unit,
    onRemoveAccount: (SavedAccount) -> Unit,
    versionName: String,
    updateChecking: Boolean,
    onCheckUpdates: () -> Unit,
    onLogout: () -> Unit,
    demoMode: Boolean = false,
    onExitDemo: () -> Unit = {}
) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    var confirmLogout by remember { mutableStateOf(false) }
    var showIconBuilder by remember { mutableStateOf(false) }
    var batteryUnrestricted by remember {
        mutableStateOf(BatteryOptimization.isIgnoring(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryUnrestricted = BatteryOptimization.isIgnoring(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val backupCreateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onBackupSettings(uri)
    }
    val backupOpenLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onRestoreSettings(uri)
    }

    val backdrops = remember(hasPhoto) {
        buildList {
            addAll(StockBackdrops.all)
            if (hasPhoto) add(BackdropOption("photo", "Своё фото"))
        }
    }

    val isDefaultStyle = abs(uiStyle.glassOpacity - DiaryUiStyle.DEFAULT_GLASS) < 0.005f &&
        abs(uiStyle.cornerScale - DiaryUiStyle.DEFAULT_CORNER) < 0.005f &&
        abs(uiStyle.backdropDim - DiaryUiStyle.DEFAULT_BACKDROP_DIM) < 0.005f
    val customIcon = remember(iconId) {
        AppIcons.all.firstOrNull { it.id == iconId && AppIcons.isCustom(it.id) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionHeader(
                "Оформление",
                trailing = if (appearance == "light") "светлая" else "тёмная"
            )
        }
        item {
            AppearanceCard(
                appearance = appearance,
                onAppearanceChange = onAppearanceChange
            )
        }

        item {
            SectionHeader(
                "Цветовая палитра",
                trailing = DiaryThemes.accentName(accentHex) ?: accentHex
            )
        }
        item {
            AccentPaletteCard(
                selectedHex = accentHex,
                onSelect = onAccentChange
            )
        }

        item {
            SectionHeader(
                "Конструктор темы",
                trailing = if (isDefaultStyle) "по умолчанию" else "свой стиль"
            )
        }
        item {
            ThemeConstructorCard(
                style = uiStyle,
                onGlassOpacityChange = onGlassOpacityChange,
                onCornerScaleChange = onCornerScaleChange,
                onBackdropDimChange = onBackdropDimChange,
                onReset = onResetUiStyle
            )
        }

        item { SectionHeader("Размер шрифта") }
        item {
            FontSizeChooser(
                fontScaleId = fontScaleId,
                onFontScaleChange = onFontScaleChange
            )
        }

        item { SectionHeader("Стиль шрифта") }
        item {
            GlassCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                AppFonts.all.forEach { font ->
                    FontOptionRow(
                        label = font.name,
                        selected = fontFamilyId == font.id,
                        onClick = { onFontFamilyChange(font.id) }
                    )
                }
                if (hasCustomFont) {
                    FontOptionRow(
                        label = "Свой шрифт",
                        selected = fontFamilyId == "custom",
                        onClick = { onFontFamilyChange("custom") }
                    )
                }
            }
        }

        item { SectionHeader("Свои шрифты") }
        item {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    if (hasCustomFont) "Свой шрифт загружен и доступен в списке выше"
                    else "Загрузите файл .ttf или .otf с телефона — он появится в стилях шрифта",
                    color = colors.textMuted,
                    fontSize = 12.ssp
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton(
                        label = if (hasCustomFont) "Заменить шрифт" else "Загрузить шрифт",
                        icon = R.drawable.ic_font,
                        filled = true,
                        onClick = onUploadFont,
                        modifier = Modifier.weight(1f)
                    )
                    if (hasCustomFont) {
                        SmallButton(
                            label = "Удалить",
                            icon = R.drawable.ic_warning,
                            filled = false,
                            onClick = onDeleteFont,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item { SectionHeader("Фон приложения") }
        backdrops.chunked(2).forEach { pair ->
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { option ->
                        BackdropOptionCard(
                            option = option,
                            selected = backdropId == option.id,
                            onClick = { onBackdropChange(option.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallButton(
                    label = if (hasPhoto) "Заменить фото" else "Выбрать фото",
                    icon = R.drawable.ic_photo,
                    filled = true,
                    onClick = onPickPhoto,
                    modifier = Modifier.weight(1f)
                )
                if (hasPhoto) {
                    SmallButton(
                        label = "Удалить фото",
                        icon = R.drawable.ic_warning,
                        filled = false,
                        onClick = onDeletePhoto,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            SectionHeader(
                "Иконка приложения",
                trailing = if (AppIcons.isCustom(iconId)) "своя" else null
            )
        }
        AppIcons.stock.chunked(2).forEach { pair ->
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { option ->
                        IconOptionCard(
                            option = option,
                            selected = iconId == option.id,
                            onClick = { onIconChange(option.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (customIcon != null) {
            item {
                IconOptionCard(
                    option = customIcon,
                    selected = true,
                    onClick = { showIconBuilder = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_palette),
                            contentDescription = null,
                            tint = colors.accentLight,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Генератор иконок",
                            color = colors.text,
                            fontSize = 13.ssp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Соберите свою: 8 фонов × 8 символов, заставка подстроится под фон",
                            color = colors.textMuted,
                            fontSize = 10.ssp,
                            lineHeight = 14.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                SmallButton(
                    label = if (customIcon != null) "Изменить свою иконку" else "Собрать свою иконку",
                    icon = R.drawable.ic_palette,
                    filled = true,
                    onClick = { showIconBuilder = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item { SectionHeader("Стартовая вкладка") }
        item {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    "Что открывать при запуске приложения",
                    color = colors.text,
                    fontSize = 13.ssp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0 to "Оценки", 1 to "Учёба", 2 to "Сообщения").forEach { (index, label) ->
                        val selected = startTab == index
                        Row(
                            Modifier
                                .glassSurface(diaryShape(16), selected)
                                .clickable { onStartTabChange(index) }
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                            }
                            Text(
                                label,
                                color = if (selected) colors.onAccent else colors.textMuted,
                                fontSize = 12.ssp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // В демо-режиме нет аккаунта, поэтому уведомления и фоновая работа не настраиваются.
        if (!demoMode) {
        item { SectionHeader("Уведомления") }
        item {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Проверять обновления",
                            color = colors.text,
                            fontSize = 14.ssp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Оценки, сообщения и изменения ДЗ в фоне",
                            color = colors.textMuted,
                            fontSize = 11.ssp
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = notifyEnabled,
                        onCheckedChange = onNotifyEnabledChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.textMuted,
                            uncheckedTrackColor = colors.accent.copy(alpha = 0.18f),
                            uncheckedBorderColor = colors.strokeSoft
                        )
                    )
                }
                if (notifyEnabled) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Как часто проверять",
                        color = colors.textMuted,
                        fontSize = 11.ssp
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiaryNotifications.intervals.forEach { (minutes, label) ->
                            val selected = minutes == notifyInterval
                            Box(
                                Modifier
                                    .glassSurface(diaryShape(16), selected)
                                    .clickable { onNotifyIntervalChange(minutes) }
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    label,
                                    color = if (selected) colors.onAccent else colors.textMuted,
                                    fontSize = 12.ssp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Что присылать",
                        color = colors.textMuted,
                        fontSize = 11.ssp
                    )
                    Spacer(Modifier.height(6.dp))
                    val categories = listOf(
                        Triple("Оценки", notifyGrades, onNotifyGradesChange),
                        Triple("Домашнее задание", notifyHomework, onNotifyHomeworkChange),
                        Triple("Сообщения", notifyMessages, onNotifyMessagesChange)
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { (label, selected, onChange) ->
                            Row(
                                Modifier
                                    .glassSurface(diaryShape(16), selected)
                                    .clickable { onChange(!selected) }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = colors.onAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    label,
                                    color = if (selected) colors.onAccent else colors.textMuted,
                                    fontSize = 12.ssp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                    if (!notifyGrades && !notifyHomework && !notifyMessages) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Выберите хотя бы один тип — иначе уведомления приходить не будут",
                            color = colors.pink,
                            fontSize = 10.ssp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Уведомления приходят, даже когда приложение закрыто. На Android 13+ нужно разрешение на уведомления.",
                        color = colors.textMuted,
                        fontSize = 10.ssp
                    )
                }
            }
        }

        item { SectionHeader("Работа в фоне") }
        item {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Не усыплять «Дневник»",
                            color = colors.text,
                            fontSize = 14.ssp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (batteryUnrestricted) {
                                "Разрешена — проверки не засыпают"
                            } else {
                                "Ограничена системой — уведомления могут задерживаться"
                            },
                            color = if (batteryUnrestricted) colors.mint else colors.yellow,
                            fontSize = 11.ssp
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                (if (batteryUnrestricted) colors.mint else colors.yellow)
                                    .copy(alpha = 0.16f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(
                                if (batteryUnrestricted) R.drawable.ic_check else R.drawable.ic_warning
                            ),
                            contentDescription = null,
                            tint = if (batteryUnrestricted) colors.mint else colors.yellow,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (!batteryUnrestricted) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Отключите оптимизацию батареи для «Дневника», чтобы проверки каждые 2–5 минут не задерживались, когда экран выключен.",
                        color = colors.textMuted,
                        fontSize = 10.ssp
                    )
                    Spacer(Modifier.height(10.dp))
                    SmallButton(
                        label = "Разрешить работу в фоне",
                        icon = R.drawable.ic_bell,
                        filled = true,
                        onClick = { BatteryOptimization.requestIgnore(context) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        }

        item { SectionHeader("Резервная копия") }
        item {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    "Сохраните тему, шрифт, иконку, стартовую вкладку и настройки уведомлений в файл — и восстановите на другом телефоне. Аккаунт и пароли в копию не попадают.",
                    color = colors.textMuted,
                    fontSize = 11.ssp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SmallButton(
                        label = "Сохранить",
                        icon = R.drawable.ic_download,
                        filled = true,
                        onClick = { backupCreateLauncher.launch("dnevnik_settings.json") },
                        modifier = Modifier.weight(1f)
                    )
                    SmallButton(
                        label = "Восстановить",
                        icon = R.drawable.ic_refresh,
                        filled = false,
                        onClick = { backupOpenLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (demoMode) {
            item { SectionHeader("Демо-режим") }
            item {
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    Text(
                        "Сейчас открыт демо-режим: ученик, оценки, расписание, ДЗ и письма вымышленные. Вход в Госуслуги не нужен, настоящий аккаунт не затронут.",
                        color = colors.textMuted,
                        fontSize = 11.ssp,
                        lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    SmallButton(
                        label = "Выйти из демо-режима",
                        icon = R.drawable.ic_logout,
                        filled = true,
                        onClick = onExitDemo,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
        item {
            SectionHeader(
                "Аккаунты",
                trailing = if (savedAccounts.size > 1) "${savedAccounts.size}" else null
            )
        }
        item {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                if (savedAccounts.size > 1) {
                    Text(
                        "Нажмите на аккаунт, чтобы переключить дневник",
                        color = colors.textMuted,
                        fontSize = 11.ssp
                    )
                }
                if (savedAccounts.isNotEmpty()) {
                    if (savedAccounts.size > 1) Spacer(Modifier.height(10.dp))
                    savedAccounts.forEach { account ->
                        val active = account.token == currentToken ||
                            (currentToken.isNullOrBlank() && account.login == accountLogin)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .glassSurface(diaryShape(16), active)
                                .clickable(enabled = !active) { onSwitchAccount(account) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) {
                                            colors.onAccent.copy(alpha = 0.16f)
                                        } else {
                                            colors.accent.copy(alpha = 0.14f)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (active) R.drawable.ic_check else R.drawable.ic_school
                                    ),
                                    contentDescription = null,
                                    tint = if (active) colors.onAccent else colors.accentLight,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    account.displayTitle,
                                    color = if (active) colors.onAccent else colors.text,
                                    fontSize = 13.ssp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = account.subtitle
                                Text(
                                    when {
                                        active -> "активный аккаунт"
                                        sub != account.displayTitle -> sub
                                        else -> "нажмите, чтобы открыть"
                                    },
                                    color = if (active) {
                                        colors.onAccent.copy(alpha = 0.75f)
                                    } else {
                                        colors.textMuted
                                    },
                                    fontSize = 10.ssp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!active) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Убрать",
                                    color = colors.textMuted,
                                    fontSize = 10.ssp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(diaryShape(11))
                                        .clickable { onRemoveAccount(account) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                SmallButton(
                    label = "Добавить аккаунт",
                    icon = R.drawable.ic_school,
                    filled = true,
                    onClick = onAddAccount,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                SmallButton(
                    label = "Выйти из аккаунта",
                    icon = R.drawable.ic_logout,
                    filled = false,
                    onClick = { confirmLogout = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        }

        item { SectionHeader("О приложении") }
        item {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = null,
                            tint = colors.accentLight,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Дневник для телефона",
                            color = colors.text,
                            fontSize = 13.ssp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Версия $versionName",
                            color = colors.textMuted,
                            fontSize = 11.ssp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                SmallButton(
                    label = if (updateChecking) "Проверяю обновления…" else "Проверить обновления",
                    icon = R.drawable.ic_refresh,
                    filled = true,
                    onClick = onCheckUpdates,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Обновления приходят с GitHub и ставятся поверх текущей версии — настройки и аккаунт сохраняются.",
                    color = colors.textMuted,
                    fontSize = 10.ssp
                )
            }
        }

    }

    if (showIconBuilder) {
        IconBuilderDialog(
            currentId = iconId,
            onApply = { id ->
                showIconBuilder = false
                onIconChange(id)
            },
            onDismiss = { showIconBuilder = false }
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Выйти из аккаунта?") },
            text = {
                Text(
                    if (savedAccounts.size > 1) {
                        "Текущий аккаунт будет отключён на этом телефоне. Остальные сохранённые аккаунты останутся — к ним можно вернуться на экране входа."
                    } else {
                        "Токен будет удалён с телефона. Для входа снова понадобятся Госуслуги."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    onLogout()
                }) {
                    Text("Выйти", color = colors.pink)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) {
                    Text("Отмена", color = colors.textMuted)
                }
            },
            containerColor = colors.surface,
            titleContentColor = colors.text,
            textContentColor = colors.textMuted
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceCard(
    appearance: String,
    onAppearanceChange: (String) -> Unit
) {
    val colors = DiaryColors.current
    val options = listOf("light" to "Светлая", "dark" to "Тёмная")
    GlassCard(contentPadding = PaddingValues(12.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (id, label) ->
                val selected = id == appearance
                Row(
                    Modifier
                        .glassSurface(diaryShape(16), selected)
                        .clickable { onAppearanceChange(id) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        label,
                        color = if (selected) colors.onAccent else colors.text,
                        fontSize = 12.ssp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeConstructorCard(
    style: DiaryUiStyle,
    onGlassOpacityChange: (Float) -> Unit,
    onCornerScaleChange: (Float) -> Unit,
    onBackdropDimChange: (Float) -> Unit,
    onReset: () -> Unit
) {
    val isDefault = abs(style.glassOpacity - DiaryUiStyle.DEFAULT_GLASS) < 0.005f &&
        abs(style.cornerScale - DiaryUiStyle.DEFAULT_CORNER) < 0.005f &&
        abs(style.backdropDim - DiaryUiStyle.DEFAULT_BACKDROP_DIM) < 0.005f
    GlassCard(contentPadding = PaddingValues(16.dp)) {
        StyleSlider(
            title = "Плотность стекла",
            valueLabel = when {
                style.glassOpacity < 0.85f -> "прозрачнее"
                style.glassOpacity > 1.1f -> "плотнее"
                else -> "как обычно"
            },
            value = style.glassOpacity,
            range = 0.45f..1.35f,
            onChange = onGlassOpacityChange
        )
        Spacer(Modifier.height(8.dp))
        StyleSlider(
            title = "Скругление карточек",
            valueLabel = "${(style.cornerScale * 100).roundToInt()}%",
            value = style.cornerScale,
            range = 0.55f..1.4f,
            onChange = onCornerScaleChange
        )
        Spacer(Modifier.height(8.dp))
        StyleSlider(
            title = "Затемнение фона",
            valueLabel = "${(style.backdropDim * 100).roundToInt()}%",
            value = style.backdropDim,
            range = 0f..0.85f,
            onChange = onBackdropDimChange
        )
        if (!isDefault) {
            Spacer(Modifier.height(10.dp))
            SmallButton(
                label = "Сбросить оформление",
                icon = R.drawable.ic_refresh,
                filled = false,
                onClick = onReset,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun StyleSlider(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val colors = DiaryColors.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = colors.text,
                fontSize = 12.ssp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                valueLabel,
                color = colors.accentLight,
                fontSize = 11.ssp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.track,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentPaletteCard(
    selectedHex: String?,
    onSelect: (String) -> Unit
) {
    val colors = DiaryColors.current
    val selected = DiaryThemes.normalizeAccent(selectedHex)
    GlassCard(contentPadding = PaddingValues(16.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DiaryThemes.paletteColors.forEach { option ->
                val color = DiaryThemes.parseAccent(option.hex) ?: return@forEach
                val isSelected = selected.equals(option.hex, ignoreCase = true)
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            if (isSelected) 2.5.dp else 1.dp,
                            if (isSelected) colors.text else colors.strokeSoft,
                            CircleShape
                        )
                        .clickable { onSelect(option.hex) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = "Выбран",
                            tint = DiaryThemes.onAccentFor(color),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        val paletteMatch = selected != null && DiaryThemes.paletteColors.any {
            it.hex.equals(selected, ignoreCase = true)
        }
        if (selected != null && !paletteMatch) {
            Spacer(Modifier.height(10.dp))
            val customColor = DiaryThemes.parseAccent(selected)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (customColor != null) {
                    Box(
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(customColor)
                            .border(1.dp, colors.strokeSoft, CircleShape)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    "Свой цвет · $selected",
                    color = colors.textMuted,
                    fontSize = 11.ssp
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FontSizeChooser(fontScaleId: String, onFontScaleChange: (String) -> Unit) {
    val options = listOf(
        "small" to "Мелкий",
        "normal" to "Обычный",
        "large" to "Крупный",
        "xlarge" to "Очень крупный"
    )
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (id, label) ->
            val selected = id == fontScaleId
            Box(
                Modifier
                    .glassSurface(diaryShape(16), selected)
                    .clickable { onFontScaleChange(id) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    label,
                    color = if (selected) DiaryColors.current.onAccent else DiaryColors.current.textMuted,
                    fontSize = 12.ssp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun FontOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = DiaryColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (selected) colors.accent.copy(alpha = 0.12f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = if (selected) colors.accentLight else colors.text,
            fontSize = 14.ssp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = colors.mint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun BackdropOptionCard(
    option: BackdropOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DiaryColors.current
    GlassCard(
        modifier = modifier,
        shape = diaryShape(20),
        selected = selected,
        onClick = onClick,
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackdropThumb(option.id)
            Spacer(Modifier.width(9.dp))
            Text(
                option.name,
                color = if (selected) colors.onAccent else colors.text,
                fontSize = 12.ssp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun IconOptionCard(
    option: AppIcons.Option,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DiaryColors.current
    GlassCard(
        modifier = modifier,
        shape = diaryShape(20),
        selected = selected,
        onClick = onClick,
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(option.iconRes),
                contentDescription = null,
                modifier = Modifier
                    .size(42.dp)
                    .clip(diaryShape(11))
            )
            Spacer(Modifier.width(9.dp))
            Text(
                option.title,
                color = if (selected) colors.onAccent else colors.text,
                fontSize = 12.ssp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun BackdropThumb(id: String) {
    val colors = DiaryColors.current
    Box(
        Modifier
            .size(42.dp, 36.dp)
            .clip(diaryShape(11))
            .background(colors.background)
            .border(1.dp, colors.strokeSoft, diaryShape(11)),
        contentAlignment = Alignment.Center
    ) {
        if (id == "photo") {
            Icon(
                painter = painterResource(R.drawable.ic_photo),
                contentDescription = null,
                tint = colors.accentLight,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                when (normalizeBackdropId(id)) {
                    "gradient" -> drawRect(
                        brush = Brush.radialGradient(
                            listOf(colors.accent.copy(alpha = 0.65f), Color.Transparent),
                            center = Offset(w / 2f, h / 2f),
                            radius = size.minDimension
                        )
                    )
                    "aurora" -> {
                        fun blob(cx: Float, cy: Float, radius: Float, color: Color) {
                            val c = Offset(cx, cy)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(color.copy(alpha = 0.8f), color.copy(alpha = 0f)),
                                    center = c,
                                    radius = radius
                                ),
                                radius = radius,
                                center = c
                            )
                        }
                        blob(w * 0.20f, h * 0.22f, w * 0.60f, colors.accent)
                        blob(w * 0.86f, h * 0.34f, w * 0.55f, colors.pink)
                        blob(w * 0.52f, h * 0.98f, w * 0.62f, colors.mint)
                    }
                    "waves" -> {
                        val bands = listOf(
                            Triple(colors.accent, 0.42f, 0.44f),
                            Triple(colors.mint, 0.36f, 0.64f),
                            Triple(colors.pink, 0.30f, 0.84f)
                        )
                        bands.forEachIndexed { index, (color, alpha, base) ->
                            val path = Path()
                            val baseY = h * base
                            val amp = h * 0.10f
                            path.moveTo(0f, h)
                            val steps = 24
                            for (step in 0..steps) {
                                val x = w * step / steps
                                val t = step.toFloat() / steps
                                val y = baseY + sin((t * 2f * PI + index * 1.1f).toFloat()) * amp
                                path.lineTo(x, y)
                            }
                            path.lineTo(w, h)
                            path.close()
                            drawPath(path, color.copy(alpha = alpha))
                        }
                    }
                    "rays" -> {
                        val origin = Offset(w * 0.90f, -h * 0.16f)
                        val rayColors = listOf(colors.accent, colors.accentLight, colors.mint, colors.pink)
                        val len = w * 1.7f
                        for (i in 0 until 7) {
                            val startDeg = 104f + i * 11f
                            val a0 = startDeg * PI.toFloat() / 180f
                            val a1 = (startDeg + 4.5f) * PI.toFloat() / 180f
                            val p0 = Offset(origin.x + cos(a0) * len, origin.y + sin(a0) * len)
                            val p1 = Offset(origin.x + cos(a1) * len, origin.y + sin(a1) * len)
                            val ray = Path().apply {
                                moveTo(origin.x, origin.y)
                                lineTo(p0.x, p0.y)
                                lineTo(p1.x, p1.y)
                                close()
                            }
                            drawPath(ray, rayColors[i % rayColors.size].copy(alpha = 0.40f))
                        }
                    }
                    "none" -> {}
                    else -> {}
                }
            }
        }
    }
}

@Composable
fun SmallButton(
    label: String,
    icon: Int,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DiaryColors.current
    Row(
        modifier
            .glassSurface(diaryShape(16), filled)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (filled) colors.onAccent else colors.accentLight,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            color = if (filled) colors.onAccent else colors.text,
            fontSize = 12.ssp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

