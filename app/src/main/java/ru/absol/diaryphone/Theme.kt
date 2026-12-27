package ru.absol.diaryphone

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * Палитра приложения. Все экраны берут цвета отсюда, поэтому смена темы
 * применяется сразу ко всему интерфейсу.
 */
data class DiaryPalette(
    val id: String,
    val name: String,
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val accent: Color,
    val accentLight: Color,
    val mint: Color,
    val yellow: Color,
    val pink: Color,
    val text: Color,
    val textMuted: Color,
    val stroke: Color,
    val onAccent: Color,
    val onGrade: Color,
    val strokeSoft: Color,
    val strokeSofter: Color,
    val track: Color,
    val note: Color,
    val nextLessonBg: Color,
    val nextLessonBorder: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val backdrop1: Color,
    val backdrop2: Color,
    val backdropStroke: Color
) {
    /**
     * Цвета оценок фиксированы и не зависят от темы, акцента и обоев:
     * меняется только яркость для светлой/тёмной основы.
     */
    val gradeFive: Color
        get() = if (isLight) Color(0xFF128A5A) else Color(0xFF3DDC97)

    val gradeFour: Color
        get() = if (isLight) Color(0xFFB26A00) else Color(0xFFFFC857)

    val gradeLow: Color
        get() = if (isLight) Color(0xFFC9314E) else Color(0xFFFF6B81)

    /** Цвет цифры поверх плашки оценки. */
    val gradeOn: Color
        get() = if (isLight) Color.White else Color(0xFF0A0D18)

    fun grade(grade: Int): Color = when {
        grade >= 5 -> gradeFive
        grade == 4 -> gradeFour
        else -> gradeLow
    }

    fun gradeForAverage(average: Float): Color = when {
        average >= 4.5f -> gradeFive
        average >= 3.5f -> gradeFour
        else -> gradeLow
    }

    private fun Color.scaleAlpha(factor: Float): Color =
        copy(alpha = (alpha * factor).coerceIn(0f, 1f))

    /** Полупрозрачная «стеклянная» подложка карточек. opacity — плотность стекла из конструктора темы. */
    fun glassBrush(opacity: Float = 1f): Brush = Brush.verticalGradient(
        if (isLight) {
            listOf(
                Color(0xE6FFFFFF).scaleAlpha(opacity),
                Color(0xB3E8ECF7).scaleAlpha(opacity)
            )
        } else {
            listOf(
                Color(0x2EFFFFFF).scaleAlpha(opacity),
                accent.copy(alpha = 0.10f).scaleAlpha(opacity)
            )
        }
    )

    /** Блик по кромке стекла. */
    fun glassBorder(opacity: Float = 1f): Brush = Brush.linearGradient(
        if (isLight) {
            listOf(
                Color(0xE6FFFFFF).scaleAlpha(opacity),
                accent.copy(alpha = 0.28f).scaleAlpha(opacity),
                Color(0xAAFFFFFF).scaleAlpha(opacity)
            )
        } else {
            listOf(
                Color(0x73FFFFFF).scaleAlpha(opacity),
                Color(0x1AFFFFFF).scaleAlpha(opacity),
                Color(0x4DFFFFFF).scaleAlpha(opacity)
            )
        }
    )

    val glassHighlight: Color
        get() = if (isLight) Color(0x14000000) else Color(0x33FFFFFF)

    val glassShadow: Color
        get() = if (isLight) Color(0x306B7280) else Color(0x73000000)

    /** Тот же стиль, но с акцентом, выбранным пользователем вручную. */
    fun withAccent(color: Color): DiaryPalette {
        val accentLight = if (isLight) {
            lerp(color, Color.Black, 0.30f)
        } else {
            lerp(color, Color.White, 0.42f)
        }
        val onAccent = DiaryThemes.onAccentFor(color)
        return copy(
            accent = color,
            accentLight = accentLight,
            onAccent = onAccent,
            stroke = color.copy(alpha = 0.22f),
            strokeSoft = if (isLight) {
                color.copy(alpha = 0.14f)
            } else {
                Color.White.copy(alpha = 0.13f)
            },
            strokeSofter = if (isLight) {
                color.copy(alpha = 0.09f)
            } else {
                Color.White.copy(alpha = 0.08f)
            },
            heroStart = if (isLight) {
                lerp(color, Color.White, 0.78f)
            } else {
                lerp(color, background, 0.68f)
            },
            heroEnd = lerp(background, color, 0.06f),
            backdrop1 = color.copy(alpha = 0.08f),
            backdrop2 = accentLight.copy(alpha = 0.05f),
            backdropStroke = color.copy(alpha = 0.09f)
        )
    }

    /** Material 3-цвета для кнопок, полей ввода, диалогов и т.п. */
    fun colorScheme(): ColorScheme = if (isLight) {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = surfaceAlt,
            onPrimaryContainer = text,
            secondary = mint,
            onSecondary = onGrade,
            secondaryContainer = surfaceAlt,
            onSecondaryContainer = text,
            tertiary = pink,
            onTertiary = onAccent,
            background = background,
            onBackground = text,
            surface = surface,
            onSurface = text,
            surfaceVariant = surfaceAlt,
            onSurfaceVariant = textMuted,
            outline = stroke,
            outlineVariant = strokeSoft,
            error = pink,
            onError = onAccent
        )
    } else {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = surfaceAlt,
            onPrimaryContainer = text,
            secondary = mint,
            onSecondary = onGrade,
            secondaryContainer = surfaceAlt,
            onSecondaryContainer = text,
            tertiary = pink,
            onTertiary = onAccent,
            background = background,
            onBackground = text,
            surface = surface,
            onSurface = text,
            surfaceVariant = surfaceAlt,
            onSurfaceVariant = textMuted,
            outline = stroke,
            outlineVariant = strokeSoft,
            error = pink,
            onError = onAccent
        )
    }
}

val LocalDiaryPalette = staticCompositionLocalOf { DiaryThemes.Dark }

/** Настройки конструктора темы: плотность стекла, скругление карточек и затемнение фона. */
data class DiaryUiStyle(
    val glassOpacity: Float = DEFAULT_GLASS,
    val cornerScale: Float = DEFAULT_CORNER,
    val backdropDim: Float = DEFAULT_BACKDROP_DIM
) {
    companion object {
        const val DEFAULT_GLASS = 1f
        const val DEFAULT_CORNER = 1f
        const val DEFAULT_BACKDROP_DIM = 0.32f
    }
}

val LocalUiStyle = compositionLocalOf { DiaryUiStyle() }

/** Масштаб скругления карточек (1 = как в теме). */
val LocalCornerScale = compositionLocalOf { 1f }

/** Скруглённая форма карточки с учётом конструктора темы. */
@Composable
fun diaryShape(base: Int): RoundedCornerShape =
    RoundedCornerShape((base * LocalCornerScale.current).dp)

/** Масштаб шрифта, выбираемый в настройках. */
val LocalFontScale = compositionLocalOf { 1f }

/** sp с учётом выбранного пользователем размера шрифта. */
val Float.ssp: TextUnit
    @Composable get() = (this * LocalFontScale.current).sp

val Int.ssp: TextUnit
    @Composable get() = (this.toFloat() * LocalFontScale.current).sp

/** Удобный доступ к текущей палитре из любого composable. */
object DiaryColors {
    val current: DiaryPalette
        @Composable get() = LocalDiaryPalette.current
}

/** Применяет выбранный пользователем шрифт ко всем стилям Material 3. */
fun Typography.withFontFamily(family: FontFamily): Typography = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family)
)

object DiaryThemes {
    val Dark = DiaryPalette(
        id = "dark",
        name = "Тёмная",
        isLight = false,
        background = Color(0xFF080B14),
        surface = Color(0xFF151B2E),
        surfaceAlt = Color(0xFF202946),
        accent = Color(0xFF7C5CFF),
        accentLight = Color(0xFFB39DFF),
        mint = Color(0xFF37E6B0),
        yellow = Color(0xFFFFC857),
        pink = Color(0xFFFF6B9D),
        text = Color(0xFFF2F4FF),
        textMuted = Color(0xFF9BA3C0),
        stroke = Color(0x33B39DFF),
        onAccent = Color.White,
        onGrade = Color(0xFF0A0D18),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF889BA3C0),
        nextLessonBg = Color(0xFF18283C),
        nextLessonBorder = Color(0x6637E6B0),
        heroStart = Color(0xFF2A1E60),
        heroEnd = Color(0xFF101731),
        backdrop1 = Color(0x127C5CFF),
        backdrop2 = Color(0x0A37E6B0),
        backdropStroke = Color(0x12B39DFF)
    )

    val Light = DiaryPalette(
        id = "light",
        name = "Светлая",
        isLight = true,
        background = Color(0xFFF4F5FA),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFE8EBF4),
        accent = Color(0xFF5B43D6),
        accentLight = Color(0xFF3F2BA8),
        mint = Color(0xFF0F9E77),
        yellow = Color(0xFFB47700),
        pink = Color(0xFFD6336C),
        text = Color(0xFF171A2B),
        textMuted = Color(0xFF616A85),
        stroke = Color(0x335B43D6),
        onAccent = Color.White,
        onGrade = Color.White,
        strokeSoft = Color(0x225B43D6),
        strokeSofter = Color(0x185B43D6),
        track = Color(0x1A171A2B),
        note = Color(0xFF7A8399),
        nextLessonBg = Color(0xFFE3F6EF),
        nextLessonBorder = Color(0x660F9E77),
        heroStart = Color(0xFFE6E0FF),
        heroEnd = Color(0xFFF7F5FF),
        backdrop1 = Color(0x125B43D6),
        backdrop2 = Color(0x0A0F9E77),
        backdropStroke = Color(0x125B43D6)
    )

    val Amoled = DiaryPalette(
        id = "amoled",
        name = "Чёрная",
        isLight = false,
        background = Color.Black,
        surface = Color(0xFF0D0D12),
        surfaceAlt = Color(0xFF1B1B24),
        accent = Color(0xFF9A7CFF),
        accentLight = Color(0xFFC9B8FF),
        mint = Color(0xFF4AE3B5),
        yellow = Color(0xFFFFD36E),
        pink = Color(0xFFFF82AE),
        text = Color(0xFFF7F7FB),
        textMuted = Color(0xFF9B9BAC),
        stroke = Color(0x33C9B8FF),
        onAccent = Color.White,
        onGrade = Color.Black,
        strokeSoft = Color(0x2AFFFFFF),
        strokeSofter = Color(0x18FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF7E7E8C),
        nextLessonBg = Color(0xFF10201C),
        nextLessonBorder = Color(0x664AE3B5),
        heroStart = Color(0xFF15102A),
        heroEnd = Color(0xFF050509),
        backdrop1 = Color(0x129A7CFF),
        backdrop2 = Color(0x0A4AE3B5),
        backdropStroke = Color(0x12C9B8FF)
    )

    val Sepia = DiaryPalette(
        id = "sepia",
        name = "Сепия",
        isLight = true,
        background = Color(0xFFF6EFE2),
        surface = Color(0xFFFFFAF1),
        surfaceAlt = Color(0xFFEDE0CC),
        accent = Color(0xFF8A5A2B),
        accentLight = Color(0xFF6B4420),
        mint = Color(0xFF3F8064),
        yellow = Color(0xFFA86A00),
        pink = Color(0xFFB3475F),
        text = Color(0xFF3D2F23),
        textMuted = Color(0xFF7B6A5A),
        stroke = Color(0x338A5A2B),
        onAccent = Color.White,
        onGrade = Color.White,
        strokeSoft = Color(0x228A5A2B),
        strokeSofter = Color(0x188A5A2B),
        track = Color(0x1A3D2F23),
        note = Color(0xFF8C7A66),
        nextLessonBg = Color(0xFFE7EFE1),
        nextLessonBorder = Color(0x663F8064),
        heroStart = Color(0xFFF0DFC4),
        heroEnd = Color(0xFFFFF6E8),
        backdrop1 = Color(0x128A5A2B),
        backdrop2 = Color(0x0A3F8064),
        backdropStroke = Color(0x128A5A2B)
    )

    val Blue = DiaryPalette(
        id = "blue",
        name = "Синяя",
        isLight = false,
        background = Color(0xFF071026),
        surface = Color(0xFF101C3A),
        surfaceAlt = Color(0xFF1A2B50),
        accent = Color(0xFF4C8DFF),
        accentLight = Color(0xFF9CC2FF),
        mint = Color(0xFF45DEC0),
        yellow = Color(0xFFFFD166),
        pink = Color(0xFFFF7BA9),
        text = Color(0xFFEAF2FF),
        textMuted = Color(0xFFA0B4D4),
        stroke = Color(0x334C8DFF),
        onAccent = Color(0xFF061024),
        onGrade = Color(0xFF0A0D18),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF889BC0),
        nextLessonBg = Color(0xFF10283F),
        nextLessonBorder = Color(0x6645DEC0),
        heroStart = Color(0xFF122B5C),
        heroEnd = Color(0xFF08142E),
        backdrop1 = Color(0x124C8DFF),
        backdrop2 = Color(0x0A45DEC0),
        backdropStroke = Color(0x129CC2FF)
    )

    val GrayBlack = DiaryPalette(
        id = "grayblack",
        name = "Серо-чёрная",
        isLight = false,
        background = Color(0xFF3C3C42),
        surface = Color(0xFF242428),
        surfaceAlt = Color(0xFF55555E),
        accent = Color(0xFF101014),
        accentLight = Color(0xFFD8D8E0),
        mint = Color(0xFFA8B8B0),
        yellow = Color(0xFFC7BCA6),
        pink = Color(0xFFC6A9B5),
        text = Color(0xFFF2F2F5),
        textMuted = Color(0xFFB9B9C2),
        stroke = Color(0x33FFFFFF),
        onAccent = Color(0xFFF2F2F5),
        onGrade = Color(0xFF101014),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF9B9BA4),
        nextLessonBg = Color(0xFF2C2C31),
        nextLessonBorder = Color(0x66A8B8B0),
        heroStart = Color(0xFF2E2E33),
        heroEnd = Color(0xFF1A1A1E),
        backdrop1 = Color(0x12101014),
        backdrop2 = Color(0x0A55555E),
        backdropStroke = Color(0x12FFFFFF)
    )

    val BlackGray = DiaryPalette(
        id = "blackgray",
        name = "Чёрно-серая",
        isLight = false,
        background = Color(0xFF0A0A0A),
        surface = Color(0xFF181818),
        surfaceAlt = Color(0xFF2A2A2A),
        accent = Color(0xFF9E9E9E),
        accentLight = Color(0xFFC8C8C8),
        mint = Color(0xFFA8A8A8),
        yellow = Color(0xFFC4C4C4),
        pink = Color(0xFFE0E0E0),
        text = Color(0xFFEDEDED),
        textMuted = Color(0xFFA0A0A0),
        stroke = Color(0x33C8C8C8),
        onAccent = Color(0xFF0A0A0A),
        onGrade = Color(0xFF101010),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF808080),
        nextLessonBg = Color(0xFF202020),
        nextLessonBorder = Color(0x66B0B0B0),
        heroStart = Color(0xFF1E1E1E),
        heroEnd = Color(0xFF0A0A0A),
        backdrop1 = Color(0x129E9E9E),
        backdrop2 = Color(0x0A707070),
        backdropStroke = Color(0x12C8C8C8)
    )

    val Coffee = DiaryPalette(
        id = "coffee",
        name = "Кофе",
        isLight = true,
        background = Color(0xFFF3EBE1),
        surface = Color(0xFFFFFBF6),
        surfaceAlt = Color(0xFFE8D9C7),
        accent = Color(0xFF7A4B2A),
        accentLight = Color(0xFF5C361D),
        mint = Color(0xFF5C8A63),
        yellow = Color(0xFFC08A2E),
        pink = Color(0xFFC46A6A),
        text = Color(0xFF38271D),
        textMuted = Color(0xFF8A7462),
        stroke = Color(0x337A4B2A),
        onAccent = Color.White,
        onGrade = Color.White,
        strokeSoft = Color(0x227A4B2A),
        strokeSofter = Color(0x187A4B2A),
        track = Color(0x1A38271D),
        note = Color(0xFF9A8574),
        nextLessonBg = Color(0xFFEFE3D4),
        nextLessonBorder = Color(0x665C8A63),
        heroStart = Color(0xFFEADBC8),
        heroEnd = Color(0xFFFFF7ED),
        backdrop1 = Color(0x127A4B2A),
        backdrop2 = Color(0x0A5C8A63),
        backdropStroke = Color(0x125C361D)
    )

    val Mint = DiaryPalette(
        id = "mint",
        name = "Мята",
        isLight = true,
        background = Color(0xFFEAF8F2),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFD6F0E6),
        accent = Color(0xFF159B74),
        accentLight = Color(0xFF0E6E54),
        mint = Color(0xFF0E9E7A),
        yellow = Color(0xFFC98E00),
        pink = Color(0xFFD95F86),
        text = Color(0xFF11332A),
        textMuted = Color(0xFF5F8478),
        stroke = Color(0x33159B74),
        onAccent = Color.White,
        onGrade = Color.White,
        strokeSoft = Color(0x22159B74),
        strokeSofter = Color(0x18159B74),
        track = Color(0x1A11332A),
        note = Color(0xFF71968A),
        nextLessonBg = Color(0xFFE0F6EC),
        nextLessonBorder = Color(0x660E9E7A),
        heroStart = Color(0xFFD8F5E9),
        heroEnd = Color(0xFFF4FFFA),
        backdrop1 = Color(0x12159B74),
        backdrop2 = Color(0x0A0E9E7A),
        backdropStroke = Color(0x120E6E54)
    )

    val Lavender = DiaryPalette(
        id = "lavender",
        name = "Лаванда",
        isLight = true,
        background = Color(0xFFF2EEFB),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFE5DCF7),
        accent = Color(0xFF7B5BD6),
        accentLight = Color(0xFF5B3FB0),
        mint = Color(0xFF34A98A),
        yellow = Color(0xFFB98600),
        pink = Color(0xFFD3629B),
        text = Color(0xFF2A2140),
        textMuted = Color(0xFF746A8C),
        stroke = Color(0x337B5BD6),
        onAccent = Color.White,
        onGrade = Color.White,
        strokeSoft = Color(0x227B5BD6),
        strokeSofter = Color(0x187B5BD6),
        track = Color(0x1A2A2140),
        note = Color(0xFF857BA0),
        nextLessonBg = Color(0xFFEDE6FB),
        nextLessonBorder = Color(0x6634A98A),
        heroStart = Color(0xFFE7DCFB),
        heroEnd = Color(0xFFF8F5FF),
        backdrop1 = Color(0x127B5BD6),
        backdrop2 = Color(0x0A34A98A),
        backdropStroke = Color(0x125B3FB0)
    )

    val Sunset = DiaryPalette(
        id = "sunset",
        name = "Закат",
        isLight = false,
        background = Color(0xFF2A1226),
        surface = Color(0xFF3A1A33),
        surfaceAlt = Color(0xFF552545),
        accent = Color(0xFFFF8A5C),
        accentLight = Color(0xFFFFB599),
        mint = Color(0xFFFFC46B),
        yellow = Color(0xFFFFD98A),
        pink = Color(0xFFFF6F91),
        text = Color(0xFFFFF0EE),
        textMuted = Color(0xFFD4A9B8),
        stroke = Color(0x33FF8A5C),
        onAccent = Color(0xFF2A1226),
        onGrade = Color(0xFF2A1226),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFFB48A9A),
        nextLessonBg = Color(0xFF482039),
        nextLessonBorder = Color(0x66FFC46B),
        heroStart = Color(0xFF5A1F43),
        heroEnd = Color(0xFF2A1226),
        backdrop1 = Color(0x12FF8A5C),
        backdrop2 = Color(0x0AFF6F91),
        backdropStroke = Color(0x12FFB599)
    )

    val Neon = DiaryPalette(
        id = "neon",
        name = "Неон",
        isLight = false,
        background = Color(0xFF06060A),
        surface = Color(0xFF12121C),
        surfaceAlt = Color(0xFF1E1E30),
        accent = Color(0xFF00F5D4),
        accentLight = Color(0xFF7BFFF0),
        mint = Color(0xFF39FF88),
        yellow = Color(0xFFFFE66D),
        pink = Color(0xFFFF4FD8),
        text = Color(0xFFE9FEFF),
        textMuted = Color(0xFF8FA6B5),
        stroke = Color(0x3300F5D4),
        onAccent = Color(0xFF04120F),
        onGrade = Color(0xFF06110D),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF6E8899),
        nextLessonBg = Color(0xFF0B2520),
        nextLessonBorder = Color(0x6639FF88),
        heroStart = Color(0xFF06251F),
        heroEnd = Color(0xFF06060A),
        backdrop1 = Color(0x1200F5D4),
        backdrop2 = Color(0x0AFF4FD8),
        backdropStroke = Color(0x127BFFF0)
    )

    val Forest = DiaryPalette(
        id = "forest",
        name = "Лес",
        isLight = false,
        background = Color(0xFF0E1A12),
        surface = Color(0xFF17261C),
        surfaceAlt = Color(0xFF243A2B),
        accent = Color(0xFF6DBE7B),
        accentLight = Color(0xFFA9E3B2),
        mint = Color(0xFF7EDFA0),
        yellow = Color(0xFFE8C46B),
        pink = Color(0xFFE58FA0),
        text = Color(0xFFE7F5E9),
        textMuted = Color(0xFFA3BFA8),
        stroke = Color(0x336DBE7B),
        onAccent = Color(0xFF0E1A12),
        onGrade = Color(0xFF0E1A12),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF7E9A85),
        nextLessonBg = Color(0xFF1B3323),
        nextLessonBorder = Color(0x667EDFA0),
        heroStart = Color(0xFF1C3A25),
        heroEnd = Color(0xFF0E1A12),
        backdrop1 = Color(0x126DBE7B),
        backdrop2 = Color(0x0A7EDFA0),
        backdropStroke = Color(0x12A9E3B2)
    )

    val Ocean = DiaryPalette(
        id = "ocean",
        name = "Океан",
        isLight = false,
        background = Color(0xFF061824),
        surface = Color(0xFF0C2635),
        surfaceAlt = Color(0xFF12384B),
        accent = Color(0xFF2EC4E6),
        accentLight = Color(0xFF8BE4F7),
        mint = Color(0xFF3CE0B0),
        yellow = Color(0xFFFFD166),
        pink = Color(0xFFFF7BA9),
        text = Color(0xFFEAFBFF),
        textMuted = Color(0xFF93B4C4),
        stroke = Color(0x332EC4E6),
        onAccent = Color(0xFF04141C),
        onGrade = Color(0xFF04141C),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF7A98A8),
        nextLessonBg = Color(0xFF0F3445),
        nextLessonBorder = Color(0x663CE0B0),
        heroStart = Color(0xFF0E3A52),
        heroEnd = Color(0xFF061824),
        backdrop1 = Color(0x122EC4E6),
        backdrop2 = Color(0x0A3CE0B0),
        backdropStroke = Color(0x128BE4F7)
    )

    val Rose = DiaryPalette(
        id = "rose",
        name = "Роза",
        isLight = true,
        background = Color(0xFFFDF2F6),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFFADCE8),
        accent = Color(0xFFD6337A),
        accentLight = Color(0xFFA8245C),
        mint = Color(0xFF2F9E85),
        yellow = Color(0xFFB97C00),
        pink = Color(0xFFD6457A),
        text = Color(0xFF3B1F2B),
        textMuted = Color(0xFF8C6878),
        stroke = Color(0x33D6337A),
        onAccent = Color.White,
        onGrade = Color.White,
        strokeSoft = Color(0x22D6337A),
        strokeSofter = Color(0x18D6337A),
        track = Color(0x1A3B1F2B),
        note = Color(0xFFA7808F),
        nextLessonBg = Color(0xFFFCE4EE),
        nextLessonBorder = Color(0x662F9E85),
        heroStart = Color(0xFFFAD0E2),
        heroEnd = Color(0xFFFFF7FA),
        backdrop1 = Color(0x12D6337A),
        backdrop2 = Color(0x0A2F9E85),
        backdropStroke = Color(0x12A8245C)
    )

    val Gold = DiaryPalette(
        id = "gold",
        name = "Золото",
        isLight = false,
        background = Color(0xFF14100A),
        surface = Color(0xFF211B10),
        surfaceAlt = Color(0xFF332917),
        accent = Color(0xFFE0B04E),
        accentLight = Color(0xFFF4D58C),
        mint = Color(0xFF7FD8A8),
        yellow = Color(0xFFFFD36E),
        pink = Color(0xFFF28C8C),
        text = Color(0xFFFFF7E6),
        textMuted = Color(0xFFBFB092),
        stroke = Color(0x33E0B04E),
        onAccent = Color(0xFF1A140A),
        onGrade = Color(0xFF1A140A),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF9C8B6B),
        nextLessonBg = Color(0xFF2B2212),
        nextLessonBorder = Color(0x667FD8A8),
        heroStart = Color(0xFF3B2E17),
        heroEnd = Color(0xFF14100A),
        backdrop1 = Color(0x12E0B04E),
        backdrop2 = Color(0x0A7FD8A8),
        backdropStroke = Color(0x12F4D58C)
    )

    val Sakura = DiaryPalette(
        id = "sakura",
        name = "Сакура",
        isLight = true,
        background = Color(0xFFFBF4FA),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFF3E1F0),
        accent = Color(0xFFB052C7),
        accentLight = Color(0xFF8A3AA3),
        mint = Color(0xFF3DA98F),
        yellow = Color(0xFFC08A00),
        pink = Color(0xFFE5679E),
        text = Color(0xFF33203A),
        textMuted = Color(0xFF826B8C),
        stroke = Color(0x33B052C7),
        onAccent = Color.White,
        onGrade = Color.White,
        strokeSoft = Color(0x22B052C7),
        strokeSofter = Color(0x18B052C7),
        track = Color(0x1A33203A),
        note = Color(0xFF9983A3),
        nextLessonBg = Color(0xFFF6E6F5),
        nextLessonBorder = Color(0x663DA98F),
        heroStart = Color(0xFFF1D6F5),
        heroEnd = Color(0xFFFFFAFF),
        backdrop1 = Color(0x12B052C7),
        backdrop2 = Color(0x0A3DA98F),
        backdropStroke = Color(0x128A3AA3)
    )

    val Graphite = DiaryPalette(
        id = "graphite",
        name = "Графит",
        isLight = false,
        background = Color(0xFF101317),
        surface = Color(0xFF1A1F26),
        surfaceAlt = Color(0xFF272E38),
        accent = Color(0xFF8FA9C4),
        accentLight = Color(0xFFC5D6E8),
        mint = Color(0xFF6FD3B0),
        yellow = Color(0xFFE8C36B),
        pink = Color(0xFFE68AA5),
        text = Color(0xFFEEF3F8),
        textMuted = Color(0xFF9AA8B8),
        stroke = Color(0x338FA9C4),
        onAccent = Color(0xFF101317),
        onGrade = Color(0xFF101317),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF7C8A99),
        nextLessonBg = Color(0xFF1D2833),
        nextLessonBorder = Color(0x666FD3B0),
        heroStart = Color(0xFF232C38),
        heroEnd = Color(0xFF0C0F13),
        backdrop1 = Color(0x128FA9C4),
        backdrop2 = Color(0x0A6FD3B0),
        backdropStroke = Color(0x12C5D6E8)
    )

    val Sand = DiaryPalette(
        id = "sand",
        name = "Песок",
        isLight = true,
        background = Color(0xFFF7F1E5),
        surface = Color(0xFFFFFDF8),
        surfaceAlt = Color(0xFFEADDC6),
        accent = Color(0xFFA6783E),
        accentLight = Color(0xFF7C5526),
        mint = Color(0xFF4F8F70),
        yellow = Color(0xFFB27C00),
        pink = Color(0xFFC25E72),
        text = Color(0xFF3A2F22),
        textMuted = Color(0xFF85735F),
        stroke = Color(0x33A6783E),
        onAccent = Color.White,
        onGrade = Color.White,
        strokeSoft = Color(0x22A6783E),
        strokeSofter = Color(0x18A6783E),
        track = Color(0x1A3A2F22),
        note = Color(0xFF94836E),
        nextLessonBg = Color(0xFFEFE7D2),
        nextLessonBorder = Color(0x664F8F70),
        heroStart = Color(0xFFEBDCBC),
        heroEnd = Color(0xFFFFFCF4),
        backdrop1 = Color(0x12A6783E),
        backdrop2 = Color(0x0A4F8F70),
        backdropStroke = Color(0x127C5526)
    )

    val Cyber = DiaryPalette(
        id = "cyber",
        name = "Киберпанк",
        isLight = false,
        background = Color(0xFF0B0716),
        surface = Color(0xFF160F2B),
        surfaceAlt = Color(0xFF24183F),
        accent = Color(0xFFFF3DBE),
        accentLight = Color(0xFFFF8ADB),
        mint = Color(0xFF2EF2E0),
        yellow = Color(0xFFFFE45C),
        pink = Color(0xFFFF3D8A),
        text = Color(0xFFF5EEFF),
        textMuted = Color(0xFFB39FD6),
        stroke = Color(0x33FF3DBE),
        onAccent = Color(0xFF0B0716),
        onGrade = Color(0xFF0B0716),
        strokeSoft = Color(0x22FFFFFF),
        strokeSofter = Color(0x14FFFFFF),
        track = Color(0x26FFFFFF),
        note = Color(0xFF8E77B3),
        nextLessonBg = Color(0xFF1D1138),
        nextLessonBorder = Color(0x662EF2E0),
        heroStart = Color(0xFF2C144D),
        heroEnd = Color(0xFF0B0716),
        backdrop1 = Color(0x12FF3DBE),
        backdrop2 = Color(0x0A2EF2E0),
        backdropStroke = Color(0x12FF8ADB)
    )

    val all = listOf(
        Dark, Light, Amoled, Sepia, Blue,
        GrayBlack, BlackGray, Coffee, Mint, Lavender, Sunset, Neon, Forest,
        Ocean, Rose, Gold, Sakura, Graphite, Sand, Cyber
    )

    fun fromId(id: String?): DiaryPalette = all.firstOrNull { it.id == id } ?: Dark

    /** Цвета цветовой палитры в настройках: один цвет — для любой светлой/тёмной основы. */
    data class AccentOption(val hex: String, val name: String)

    val paletteColors = listOf(
        AccentOption("#FF5C7A", "Розовый"),
        AccentOption("#FF8A5C", "Оранжевый"),
        AccentOption("#FFC857", "Жёлтый"),
        AccentOption("#8EDB6A", "Салатовый"),
        AccentOption("#37E6B0", "Мятный"),
        AccentOption("#2EC4E6", "Голубой"),
        AccentOption("#4C8DFF", "Синий"),
        AccentOption("#7C5CFF", "Фиолетовый"),
        AccentOption("#B052C7", "Пурпурный"),
        AccentOption("#FF3DBE", "Неоновый"),
        AccentOption("#E0B04E", "Золотой"),
        AccentOption("#94A3B8", "Графит"),
        AccentOption("#EF4444", "Красный"),
        AccentOption("#14B8A6", "Бирюзовый"),
        AccentOption("#F97316", "Тыквенный"),
        AccentOption("#64748B", "Стальной")
    )

    /** Готовые цвета для ручного выбора акцента (совместимость со старыми настройками). */
    val customAccents: List<String> = paletteColors.map { it.hex }

    const val DEFAULT_ACCENT = "#7C5CFF"

    fun accentName(hex: String?): String? =
        paletteColors.firstOrNull { it.hex.equals(hex, ignoreCase = true) }?.name

    /** Старые темы сводятся к светлой/тёмной основе. */
    fun legacyAppearance(themeId: String?): String =
        if (fromId(themeId).isLight) "light" else "dark"

    /** Акцент старой темы (если пользователь не выбирал свой). */
    fun legacyAccent(themeId: String?, accentHex: String?): String? {
        normalizeAccent(accentHex)?.let { return it }
        val palette = all.firstOrNull { it.id == themeId } ?: return null
        return String.format(Locale.ROOT, "#%06X", palette.accent.toArgb() and 0xFFFFFF)
    }

    /** Цвет текста/галочки поверх акцентной заливки. */
    fun onAccentFor(color: Color): Color =
        if (color.luminance() > 0.38f) Color(0xFF0A0D18) else Color.White

    /** Приводит строку цвета к виду "#RRGGBB"; пустое или мусор — null. */
    fun normalizeAccent(raw: String?): String? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val withHash = if (text.startsWith("#")) text else "#$text"
        return try {
            val argb = android.graphics.Color.parseColor(withHash)
            String.format(Locale.ROOT, "#%06X", argb and 0xFFFFFF)
        } catch (e: Exception) {
            null
        }
    }

    fun parseAccent(raw: String?): Color? {
        val normalized = normalizeAccent(raw) ?: return null
        return try {
            Color(android.graphics.Color.parseColor(normalized))
        } catch (e: Exception) {
            null
        }
    }
}
