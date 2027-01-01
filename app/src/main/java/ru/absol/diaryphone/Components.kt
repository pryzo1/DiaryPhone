package ru.absol.diaryphone

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class PhoneTab(val label: String, @DrawableRes val icon: Int, val id: Int = 0)

@Composable
fun DiaryBackdrop(backdropId: String = StockBackdrops.DEFAULT) {
    val colors = DiaryColors.current
    val context = LocalContext.current
    val dim = LocalUiStyle.current.backdropDim
    val backdrop = normalizeBackdropId(backdropId)
    // Фото могло замениться под тем же id «photo» — перерисовываем по сигналу.
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        BackdropBus.updated.collect { version++ }
    }
    val photo = remember(backdrop, context, version) {
        if (backdrop == "photo") loadBackdrop(context) else null
    }

    if (photo != null) {
        Box(Modifier.fillMaxSize()) {
            Image(
                bitmap = photo.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().alpha(0.9f),
                contentScale = ContentScale.Crop
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim.coerceIn(0f, 0.85f))))
        }
        return
    }
    if (backdrop == "none") return

    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height * 0.38f)
        when (backdrop) {
            "gradient" -> drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(colors.backdrop1, colors.backdrop2, Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.95f
                )
            )
            "aurora" -> {
                // Мягкое северное сияние: несколько цветных пятен с плавным растворением.
                fun glow(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
                    val c = Offset(cx, cy)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                            center = c,
                            radius = radius
                        ),
                        radius = radius,
                        center = c
                    )
                }
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            colors.accent.copy(alpha = 0.16f),
                            Color.Transparent,
                            colors.pink.copy(alpha = 0.10f)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    )
                )
                val r = size.minDimension
                glow(size.width * 0.20f, size.height * 0.18f, r * 0.82f, colors.accent, 0.42f)
                glow(size.width * 0.84f, size.height * 0.28f, r * 0.76f, colors.pink, 0.34f)
                glow(size.width * 0.52f, size.height * 0.86f, r * 0.88f, colors.mint, 0.26f)
                glow(size.width * 0.08f, size.height * 0.72f, r * 0.62f, colors.accentLight, 0.24f)
            }
            "waves" -> {
                // Плавные цветные волны в нижней части экрана.
                val bands = listOf(
                    Triple(colors.accent, 0.17f, 0.32f),
                    Triple(colors.mint, 0.13f, 0.47f),
                    Triple(colors.pink, 0.11f, 0.62f),
                    Triple(colors.accentLight, 0.13f, 0.78f)
                )
                bands.forEachIndexed { index, (color, alpha, baseFraction) ->
                    val baseY = size.height * baseFraction
                    val amplitude = size.height * (0.055f + index * 0.006f)
                    val phase = index * 1.15f
                    val path = Path()
                    path.moveTo(0f, size.height)
                    val steps = 64
                    for (step in 0..steps) {
                        val x = size.width * step / steps
                        val t = step.toFloat() / steps
                        val y = baseY +
                            sin((t * 2f * PI + phase).toFloat()) * amplitude +
                            sin((t * 5f * PI + phase * 0.7f).toFloat()) * amplitude * 0.32f
                        path.lineTo(x, y)
                    }
                    path.lineTo(size.width, size.height)
                    path.close()
                    drawPath(path, color = color.copy(alpha = alpha))
                }
                // Тонкие светящиеся гребни волн.
                bands.take(3).forEachIndexed { index, (color, _, baseFraction) ->
                    val baseY = size.height * baseFraction
                    val amplitude = size.height * (0.055f + index * 0.006f)
                    val phase = index * 1.15f
                    val path = Path()
                    val steps = 64
                    for (step in 0..steps) {
                        val x = size.width * step / steps
                        val t = step.toFloat() / steps
                        val y = baseY +
                            sin((t * 2f * PI + phase).toFloat()) * amplitude +
                            sin((t * 5f * PI + phase * 0.7f).toFloat()) * amplitude * 0.32f
                        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = color.copy(alpha = 0.20f),
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
            }
            "rays" -> {
                // Мягкие лучи, расходящиеся из правого верхнего угла.
                val origin = Offset(size.width * 0.88f, -size.height * 0.10f)
                val rayColors = listOf(
                    colors.accent,
                    colors.accentLight,
                    colors.mint,
                    colors.pink,
                    colors.yellow
                )
                val len = size.maxDimension * 1.9f
                for (i in 0 until 11) {
                    val startDeg = 98f + i * 7.6f
                    val widthDeg = 2.6f + (i % 3) * 1.1f
                    val a0 = startDeg * PI.toFloat() / 180f
                    val a1 = (startDeg + widthDeg) * PI.toFloat() / 180f
                    val p0 = Offset(origin.x + cos(a0) * len, origin.y + sin(a0) * len)
                    val p1 = Offset(origin.x + cos(a1) * len, origin.y + sin(a1) * len)
                    val ray = Path().apply {
                        moveTo(origin.x, origin.y)
                        lineTo(p0.x, p0.y)
                        lineTo(p1.x, p1.y)
                        close()
                    }
                    val alpha = 0.10f + (i % 2) * 0.055f
                    drawPath(ray, rayColors[i % rayColors.size].copy(alpha = alpha))
                }
                val glowCenter = Offset(size.width * 0.9f, size.height * 0.04f)
                val glowRadius = size.minDimension * 0.95f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.accentLight.copy(alpha = 0.34f), Color.Transparent),
                        center = glowCenter,
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = glowCenter
                )
            }
            else -> drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(colors.backdrop1, colors.backdrop2, Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.95f
                )
            )
        }
    }
    // Для векторных фонов затемнение включается только сверх стандартных 32%,
    // чтобы по умолчанию их вид не менялся.
    val extraDim = ((dim - DiaryUiStyle.DEFAULT_BACKDROP_DIM).coerceAtLeast(0f) * 0.8f)
        .coerceIn(0f, 0.6f)
    if (extraDim > 0f) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = extraDim)))
    }
}

/** Матовое стекло: полупрозрачная подложка, блик по кромке и мягкая тень. */
@Composable
fun Modifier.glassSurface(
    shape: RoundedCornerShape = diaryShape(24),
    selected: Boolean = false
): Modifier {
    val colors = DiaryColors.current
    val glassOpacity = LocalUiStyle.current.glassOpacity
    // Закруглённая стеклянная подложка. Тень (Modifier.shadow) намеренно не
    // используем: на части устройств она рисуется прямоугольником и через
    // полупрозрачное стекло просвечивает как прямой прямоугольник внутри карточки.
    return this
        .clip(shape)
        .background(
            if (selected) {
                Brush.linearGradient(
                    listOf(colors.accent, colors.accent.copy(alpha = 0.90f))
                )
            } else colors.glassBrush(glassOpacity)
        )
        .border(
            1.dp,
            if (selected) {
                Brush.linearGradient(listOf(colors.accentLight, colors.accentLight))
            } else colors.glassBorder(glassOpacity),
            shape
        )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = diaryShape(24),
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    var base = modifier.fillMaxWidth().glassSurface(shape, selected)
    if (onClick != null) base = base.clickable(onClick = onClick)
    Column(base.padding(contentPadding), content = content)
}

@Composable
fun PhoneTopBar(
    title: String,
    subtitle: String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onSearch: (() -> Unit)? = null,
    accountLabel: String? = null,
    onAccountClick: (() -> Unit)? = null,
    compact: Boolean = false
) {
    val colors = DiaryColors.current
    val buttonSize = if (compact) 42.dp else 46.dp
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(
                start = if (compact) 18.dp else 22.dp,
                end = if (compact) 14.dp else 18.dp,
                top = if (compact) 6.dp else 12.dp,
                bottom = if (compact) 4.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            if (!accountLabel.isNullOrBlank() && onAccountClick != null) {
                // Имя ученика в шапке: по нажатию — быстрое переключение аккаунтов.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(diaryShape(10))
                        .clickable(onClick = onAccountClick)
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(17.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            accountLabel.trim().firstOrNull()?.uppercase() ?: "•",
                            color = colors.accentLight,
                            fontSize = 8.5f.ssp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(5.dp))
                    Text(
                        accountLabel,
                        color = colors.accentLight,
                        fontSize = 11.5f.ssp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron),
                        contentDescription = "Сменить аккаунт",
                        tint = colors.accentLight,
                        modifier = Modifier.size(14.dp).rotate(90f)
                    )
                }
            } else {
                Text(
                    "ДНЕВНИК",
                    color = colors.accentLight,
                    fontSize = 11.ssp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
            }
            Text(
                title,
                color = colors.text,
                fontSize = if (compact) 24.ssp else 28.ssp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                color = colors.textMuted,
                fontSize = 13.ssp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onSearch != null) {
            Box(
                Modifier
                    .size(buttonSize)
                    .glassSurface(diaryShape(23))
                    .clickable(onClick = onSearch),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = "Поиск",
                    tint = colors.accentLight,
                    modifier = Modifier.size(if (compact) 20.dp else 22.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        Box(
            Modifier
                .size(buttonSize)
                .glassSurface(diaryShape(23))
                .clickable(onClick = onRefresh),
            contentAlignment = Alignment.Center
        ) {
            RefreshIcon(isRefreshing, tint = colors.accentLight)
        }
    }
}

@Composable
private fun RefreshIcon(spinning: Boolean, tint: Color) {
    val angle = if (spinning) {
        val transition = rememberInfiniteTransition(label = "refresh")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "refresh_angle"
        )
        value
    } else {
        0f
    }
    Icon(
        painter = painterResource(R.drawable.ic_refresh),
        contentDescription = "Обновить",
        tint = tint,
        modifier = Modifier.size(23.dp).rotate(angle)
    )
}

@Composable
fun PhoneBottomBar(
    tabs: List<PhoneTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val colors = DiaryColors.current
    val compact = tabs.size > 4
    val count = tabs.size.coerceAtLeast(1)
    val safeIndex = selectedIndex.coerceIn(0, count - 1)
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 8.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .glassSurface(diaryShape(30))
                .padding(6.dp)
        ) {
            // Плавно переезжающая плашка выбранной вкладки.
            BoxWithConstraints(Modifier.matchParentSize()) {
                val tabWidth = maxWidth / count.toFloat()
                val indicatorX by animateDpAsState(
                    targetValue = tabWidth * safeIndex,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
                    label = "bottom_nav_indicator"
                )
                Box(
                    Modifier
                        .offset(x = indicatorX)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(diaryShape(24))
                        .background(colors.accent)
                )
            }
            Row(Modifier.fillMaxWidth()) {
                tabs.forEachIndexed { index, tab ->
                    val selected = index == safeIndex
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) colors.onAccent else colors.textMuted,
                        animationSpec = tween(220),
                        label = "nav_color"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(diaryShape(24))
                            .clickable { onSelect(index) }
                            .padding(vertical = if (compact) 8.dp else 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            painter = painterResource(tab.icon),
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(if (compact) 20.dp else 22.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tab.label,
                            color = contentColor,
                            fontSize = if (compact) 9.5f.ssp else 10.5f.ssp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier
) {
    val colors = DiaryColors.current
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            color = colors.text,
            fontSize = 18.ssp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                trailing,
                color = colors.textMuted,
                fontSize = 12.ssp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun GradeBadge(grade: Int?, size: Dp = 40.dp) {
    val colors = DiaryColors.current
    if (grade == null) {
        Text("—", color = colors.textMuted, fontSize = 15.ssp)
        return
    }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.grade(grade)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            grade.toString(),
            color = colors.gradeOn,
            fontSize = (size.value * 0.46f).ssp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Плашка отметки: обычная оценка или буквенный код («н», «ОП»).
 * Если к оценке есть личная заметка, справа вверху показывается скрепочка.
 */
@Composable
fun MarkBadge(mark: MarkItem, size: Dp = 40.dp, hasNote: Boolean = false) {
    val colors = DiaryColors.current
    val numeric = mark.numericValue
    Box(Modifier.size(size)) {
        if (numeric != null) {
            GradeBadge(numeric, size)
        } else {
            val label = mark.value.trim().ifBlank { "—" }
            Box(
                Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color(0xFF8A8F98).copy(alpha = 0.40f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = colors.text,
                    fontSize = (size.value * if (label.length > 1) 0.34f else 0.46f).ssp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
        if (hasNote) {
            val clipSize = (size.value * 0.46f).coerceIn(13f, 20f).dp
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(clipSize)
                    .clip(CircleShape)
                    .background(colors.surface.copy(alpha = 0.96f))
                    .border(1.dp, colors.accent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_attach),
                    contentDescription = "Есть заметка",
                    tint = colors.accentLight,
                    modifier = Modifier.size(clipSize * 0.68f)
                )
            }
        }
    }
}

@Composable
fun WeekDaySelector(
    days: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    todayKey: String = currentTodayKey()
) {
    val listState = rememberLazyListState()
    val selectedIndex = days.indexOfFirst { it.first == selectedKey }.coerceAtLeast(0)
    val itemWidth = 52.dp
    val spacing = 6.dp

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val contentWidth = itemWidth * days.size + spacing * (days.size - 1).coerceAtLeast(0)
        if (days.isEmpty()) {
            // Ничего рисовать не нужно.
        } else if (contentWidth <= maxWidth) {
            // Вся полоса дней помещается — держим её по центру экрана.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    spacing,
                    Alignment.CenterHorizontally
                )
            ) {
                days.forEach { (key, label) ->
                    WeekDayPill(
                        dayKey = key,
                        label = label,
                        selected = key == selectedKey,
                        isToday = key == todayKey,
                        width = itemWidth,
                        onClick = { onSelect(key) }
                    )
                }
            }
        } else {
            // Полоса шире экрана — выбранный день стоит по центру, как на часах.
            val edgePadding = ((maxWidth - itemWidth) / 2).coerceAtLeast(0.dp)
            LaunchedEffect(days, selectedIndex) {
                // Без анимации: прокрутка через сотни дней на входе — это и было
                // причиной «пролагивания» при открытии вкладки.
                listState.scrollToItem(selectedIndex)
            }
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(spacing),
                contentPadding = PaddingValues(horizontal = edgePadding),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(days, key = { it.first }) { (key, label) ->
                    WeekDayPill(
                        dayKey = key,
                        label = label,
                        selected = key == selectedKey,
                        isToday = key == todayKey,
                        width = itemWidth,
                        onClick = { onSelect(key) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekDayPill(
    dayKey: String,
    label: String,
    selected: Boolean,
    isToday: Boolean,
    width: Dp,
    onClick: () -> Unit
) {
    val colors = DiaryColors.current
    Column(
        Modifier
            .width(width)
            .height(62.dp)
            .glassSurface(diaryShape(18), selected)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            label,
            color = if (selected) colors.onAccent else colors.textMuted,
            fontSize = 10.ssp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
        Text(
            dayNumber(dayKey),
            color = if (selected) colors.onAccent else colors.text,
            fontSize = 17.ssp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(
                    when {
                        selected -> colors.onAccent
                        isToday -> colors.mint
                        else -> Color.Transparent
                    }
                )
        )
    }
}

@Composable
fun LessonTimelineCard(
    lesson: Lesson,
    number: Int,
    isNow: Boolean = false,
    isNext: Boolean = false,
    showGrade: Boolean = false,
    marks: List<MarkItem> = emptyList(),
    homeworkCount: Int = 0,
    homeworkContent: @Composable ColumnScope.() -> Unit = {}
) {
    val colors = DiaryColors.current
    val shape = diaryShape(22)
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            Modifier.width(54.dp).padding(top = 12.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                lesson.start,
                color = if (isNow) colors.mint else colors.text,
                fontSize = 15.ssp,
                fontWeight = FontWeight.Bold
            )
            Text(lesson.end, color = colors.textMuted, fontSize = 11.ssp)
        }
        Box(
            Modifier
                .padding(horizontal = 9.dp)
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(
                    when {
                        isNow -> colors.mint
                        isNext -> colors.accent
                        else -> colors.strokeSoft
                    }
                )
        )
        Box(
            Modifier
                .weight(1f)
                .heightIn(min = 84.dp)
                .clip(shape)
                .background(
                    if (isNow) {
                        Brush.linearGradient(
                            listOf(
                                colors.nextLessonBg.copy(alpha = 0.9f),
                                colors.nextLessonBg.copy(alpha = 0.9f)
                            )
                        )
                    } else colors.glassBrush()
                )
                .border(
                    1.dp,
                    if (isNow) {
                        val tint = colors.mint.copy(alpha = 0.6f)
                        Brush.linearGradient(listOf(tint, tint))
                    } else colors.glassBorder(),
                    shape
                )
                .padding(14.dp)
        ) {
            Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${number}. ${lesson.subject}",
                            color = colors.text,
                            fontSize = 15.ssp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isNow) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "сейчас",
                                color = colors.mint,
                                fontSize = 10.ssp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.mint.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        } else if (isNext) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "далее",
                                color = colors.accentLight,
                                fontSize = 10.ssp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        buildString {
                            if (lesson.room.isNotBlank() && lesson.room != "—") append("каб. ${lesson.room}")
                            if (lesson.teacher.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(lesson.teacher)
                            }
                        }.ifBlank { "—" },
                        color = colors.textMuted,
                        fontSize = 12.ssp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (marks.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        marks.take(4).chunked(2).forEach { rowMarks ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                rowMarks.forEach { mark ->
                                    MarkBadge(mark, size = 30.dp)
                                }
                            }
                        }
                    }
                } else if (showGrade) {
                    Spacer(Modifier.width(8.dp))
                    GradeBadge(lesson.grade, size = 34.dp)
                }
            }
            if (homeworkCount > 0) {
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.strokeSoft)
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = homeworkContent
                )
            }
            }
        }
    }
}

@Composable
fun ErrorBanner(message: String, onRetry: (() -> Unit)? = null) {
    val colors = DiaryColors.current
    GlassCard(
        modifier = Modifier.padding(horizontal = 16.dp),
        shape = diaryShape(18),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_warning),
                contentDescription = null,
                tint = colors.pink,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                message,
                color = colors.pink,
                fontSize = 12.ssp,
                modifier = Modifier.weight(1f)
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text("Повторить", color = colors.accentLight, fontSize = 12.ssp)
                }
            }
        }
    }
}

@Composable
fun DemoBanner(onExit: () -> Unit) {
    val colors = DiaryColors.current
    GlassCard(
        modifier = Modifier.padding(horizontal = 16.dp),
        shape = diaryShape(18),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_star),
                contentDescription = null,
                tint = colors.accentLight,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "Демо-режим · данные вымышленные",
                color = colors.text,
                fontSize = 12.ssp,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onExit) {
                Text("Выйти", color = colors.accentLight, fontSize = 12.ssp)
            }
        }
    }
}

@Composable
fun LoadingState(text: String = "Загружаем дневник...") {
    val colors = DiaryColors.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = colors.accent, strokeWidth = 3.dp)
        Spacer(Modifier.height(16.dp))
        Text(text, color = colors.textMuted, fontSize = 14.ssp)
    }
}

@Composable
fun EmptyState(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String = ""
) {
    val colors = DiaryColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 22.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(colors.accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = colors.accentLight,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(title, color = colors.text, fontSize = 15.ssp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = colors.textMuted, fontSize = 12.ssp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun TinyStat(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    val colors = DiaryColors.current
    Column(
        modifier
            .clip(diaryShape(14))
            .background(colors.accent.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = color, fontSize = 16.ssp, fontWeight = FontWeight.Bold)
        Text(label, color = colors.textMuted, fontSize = 10.ssp)
    }
}

fun currentTodayKey(): String = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())

fun dayNumber(key: String): String = try {
    SimpleDateFormat("d", Locale.ROOT).format(SimpleDateFormat("yyyyMMdd", Locale.ROOT).parse(key)!!)
} catch (e: Exception) {
    key.takeLast(2).trimStart('0')
}

fun dateTitle(key: String): String = try {
    val date = SimpleDateFormat("yyyyMMdd", Locale.ROOT).parse(key)
    if (date == null) key
    else SimpleDateFormat("EEEE, d MMMM", Locale("ru"))
        .format(date)
        .replaceFirstChar { it.uppercase() }
} catch (e: Exception) {
    key
}

fun isToday(key: String): Boolean = key == currentTodayKey()

fun todayLongTitle(): String {
    val calendar = Calendar.getInstance()
    return SimpleDateFormat("EEEE, d MMMM", Locale("ru"))
        .format(calendar.time)
        .replaceFirstChar { it.uppercase() }
}

/** Вертикальная панель вкладок для широких экранов (планшет, ландшафт). */
@Composable
fun WideNavRail(
    tabs: List<PhoneTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DiaryColors.current
    val count = tabs.size.coerceAtLeast(1)
    val safeIndex = selectedIndex.coerceIn(0, count - 1)
    val gap = 6.dp
    Box(
        modifier
            .fillMaxHeight()
            .width(72.dp)
            .padding(start = 12.dp, top = 4.dp, bottom = 12.dp)
            .glassSurface(diaryShape(28))
            .padding(6.dp)
    ) {
        // Плавно переезжающая плашка активной вкладки.
        BoxWithConstraints(Modifier.matchParentSize()) {
            val itemHeight = ((maxHeight - gap * (count - 1).toFloat()) / count.toFloat())
                .coerceAtLeast(0.dp)
            val indicatorY by animateDpAsState(
                targetValue = (itemHeight + gap) * safeIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
                label = "rail_indicator"
            )
            Box(
                Modifier
                    .offset(y = indicatorY)
                    .height(itemHeight)
                    .fillMaxWidth()
                    .clip(diaryShape(20))
                    .background(colors.accent)
            )
        }
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(gap),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == safeIndex
                val contentColor by animateColorAsState(
                    targetValue = if (selected) colors.onAccent else colors.textMuted,
                    animationSpec = tween(220),
                    label = "rail_color"
                )
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(diaryShape(20))
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        painter = painterResource(tab.icon),
                        contentDescription = tab.label,
                        tint = contentColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        color = contentColor,
                        fontSize = 8.5f.ssp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Быстрое переключение сохранённых аккаунтов из шапки. */
@Composable
fun AccountSwitcherDialog(
    accounts: List<SavedAccount>,
    currentToken: String?,
    currentStudentId: String = "",
    onSelect: (SavedAccount) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DiaryColors.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(diaryShape(26))
                .background(colors.surface.copy(alpha = 0.97f))
                .glassSurface(diaryShape(26))
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "АККАУНТЫ",
                        color = colors.accentLight,
                        fontSize = 9.ssp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        "Переключить дневник",
                        color = colors.text,
                        fontSize = 18.ssp,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Закрыть", color = colors.accentLight, fontSize = 12.ssp)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (accounts.isEmpty()) {
                Text(
                    "Сохранённых аккаунтов пока нет",
                    color = colors.textMuted,
                    fontSize = 12.ssp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    accounts.forEach { account ->
                        val active = account.token == currentToken && account.studentId == currentStudentId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .glassSurface(diaryShape(18), active)
                                .clickable { onSelect(account) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) colors.onAccent.copy(alpha = 0.16f)
                                        else colors.accent.copy(alpha = 0.14f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    account.displayTitle.trim().firstOrNull()?.uppercase() ?: "?",
                                    color = if (active) colors.onAccent else colors.accentLight,
                                    fontSize = 13.ssp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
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
                                if (sub.isNotBlank() && sub != account.displayTitle) {
                                    Text(
                                        sub,
                                        color = if (active) colors.onAccent.copy(alpha = 0.82f) else colors.textMuted,
                                        fontSize = 10.ssp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (active) {
                                    Text(
                                        "активный аккаунт",
                                        color = colors.onAccent.copy(alpha = 0.82f),
                                        fontSize = 9.ssp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            if (active) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = "Активный аккаунт",
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SmallButton(
                label = "Добавить аккаунт",
                icon = R.drawable.ic_add,
                filled = true,
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
