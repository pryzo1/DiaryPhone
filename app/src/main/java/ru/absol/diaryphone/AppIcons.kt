package ru.absol.diaryphone

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import java.util.Locale

/**
 * Сменные иконки приложения: каждая — отдельный activity-alias в манифесте.
 * Кроме 10 готовых иконок есть генератор: 8 фонов × 8 символов = 64 «свои» иконки
 * (ресурсы и alias-ы для них создаёт scripts/generate_custom_icons.ps1).
 */
object AppIcons {
    data class Option(
        val id: String,
        val title: String,
        val iconRes: Int,
        val alias: String
    )

    /** Фон для генератора иконок: цвет самой иконки и палитра заставки под неё. */
    data class Background(
        val id: String,
        val title: String,
        val color: Long,
        val splash: List<Long>,
        val glow: Long,
        val secondary: Long,
        val subtitle: Long
    )

    /** Символ для генератора иконок: id и иконка для выбора в диалоге. */
    data class Symbol(
        val id: String,
        val title: String,
        val previewIcon: Int
    )

    private const val CUSTOM_PREFIX = "custom_"

    val backgrounds = listOf(
        Background(
            "violet", "Фиалка", 0xFF6A4CF0,
            listOf(0xFF120C33, 0xFF241765, 0xFF34208F),
            0xFF8E74FF, 0xFFFF6B9D, 0xFFC7BBFF
        ),
        Background(
            "crimson", "Гранат", 0xFFD63A55,
            listOf(0xFF1C0509, 0xFF38101A, 0xFF4A1521),
            0xFFFF5C74, 0xFFFFC857, 0xFFFFB4BE
        ),
        Background(
            "ocean", "Океан", 0xFF2B6FE8,
            listOf(0xFF05101F, 0xFF0A1E3A, 0xFF11305A),
            0xFF3B9BFF, 0xFF4EE0C8, 0xFF9CCBFF
        ),
        Background(
            "emerald", "Изумруд", 0xFF129C78,
            listOf(0xFF071714, 0xFF0F2622, 0xFF163830),
            0xFF39D2B4, 0xFFFFD166, 0xFF9FE3D3
        ),
        Background(
            "amber", "Янтарь", 0xFFC77A16,
            listOf(0xFF161005, 0xFF2B210A, 0xFF3C2E0F),
            0xFFF2B949, 0xFFFF6B9D, 0xFFF0D9A0
        ),
        Background(
            "rose", "Роза", 0xFFD9468F,
            listOf(0xFF1E0713, 0xFF3A1025, 0xFF4D1632),
            0xFFF062A8, 0xFFFFD36E, 0xFFFFB3D6
        ),
        Background(
            "teal", "Бирюза", 0xFF0E9FB5,
            listOf(0xFF041A1F, 0xFF0A2F38, 0xFF0E3F4C),
            0xFF2DD4BF, 0xFFFFD166, 0xFF9BE7E0
        ),
        Background(
            "graphite", "Графит", 0xFF3C3C4C,
            listOf(0xFF07070A, 0xFF0F0F15, 0xFF191922),
            0xFF9A9AB0, 0xFF7C5CFF, 0xFFC3C3D4
        )
    )

    val symbols = listOf(
        Symbol("diary", "Дневник", R.drawable.ic_homework),
        Symbol("star", "Звезда", R.drawable.ic_star),
        Symbol("bell", "Звонок", R.drawable.ic_bell),
        Symbol("school", "Школа", R.drawable.ic_school),
        Symbol("chat", "Чат", R.drawable.ic_message),
        Symbol("calendar", "Календарь", R.drawable.ic_calendar),
        Symbol("search", "Поиск", R.drawable.ic_search),
        Symbol("check", "Галочка", R.drawable.ic_check)
    )

    /** Готовые классические иконки. */
    val stock = listOf(
        Option("default", "Дневник", R.mipmap.ic_launcher, ".IconDefault"),
        Option("mint", "Мята", R.mipmap.ic_launcher_mint, ".IconMint"),
        Option("sunset", "Закат", R.mipmap.ic_launcher_sunset, ".IconSunset"),
        Option("night", "Ночь", R.mipmap.ic_launcher_night, ".IconNight"),
        Option("ocean", "Океан", R.mipmap.ic_launcher_ocean, ".IconOcean"),
        Option("forest", "Лес", R.mipmap.ic_launcher_forest, ".IconForest"),
        Option("berry", "Ягода", R.mipmap.ic_launcher_berry, ".IconBerry"),
        Option("gold", "Золото", R.mipmap.ic_launcher_gold, ".IconGold"),
        Option("red", "Красная", R.mipmap.ic_launcher_red, ".IconRed"),
        Option("blue", "Синяя", R.mipmap.ic_launcher_blue, ".IconBlue")
    )

    fun customId(backgroundId: String, symbolId: String): String =
        "$CUSTOM_PREFIX${backgroundId}_$symbolId"

    fun isCustom(id: String): Boolean = id.startsWith(CUSTOM_PREFIX)

    private fun customOptions(): List<Option> {
        val byBg = backgrounds.associateBy { it.id }
        val bySym = symbols.associateBy { it.id }
        return CustomIconAssets.entries.mapNotNull { (bgId, symId, iconRes) ->
            val bg = byBg[bgId] ?: return@mapNotNull null
            val sym = bySym[symId] ?: return@mapNotNull null
            val alias = ".IconCustom" +
                bgId.replaceFirstChar { it.titlecase(Locale.ROOT) } +
                symId.replaceFirstChar { it.titlecase(Locale.ROOT) }
            Option(customId(bgId, symId), "${bg.title} · ${sym.title}", iconRes, alias)
        }
    }

    /** Все варианты: 10 готовых и 64 собранные из фона и символа. */
    val all: List<Option> by lazy { stock + customOptions() }

    /** Собранная иконка для пары «фон + символ». */
    fun customOption(background: Background, symbol: Symbol): Option? {
        val id = customId(background.id, symbol.id)
        return all.firstOrNull { it.id == id }
    }

    /** Фон собранной иконки по её id (для палитры заставки). */
    fun customBackground(iconId: String): Background? {
        if (!isCustom(iconId)) return null
        val rest = iconId.removePrefix(CUSTOM_PREFIX)
        return backgrounds.firstOrNull { rest.startsWith(it.id + "_") }
    }

    /** Ресурс иконки по её id; неизвестный id превращается в стандартную. */
    fun res(id: String): Int = (all.firstOrNull { it.id == id } ?: all.first()).iconRes

    /**
     * Включает alias выбранной иконки и выключает остальные.
     * Меняем только те компоненты, у которых состояние отличается,
     * чтобы не дёргать лаунчер лишний раз (важно при 74 alias-ах).
     */
    fun apply(context: Context, id: String) {
        val wanted = all.firstOrNull { it.id == id } ?: all.first()
        val pm = context.packageManager
        all.forEach { option ->
            val component = ComponentName(context.packageName, context.packageName + option.alias)
            val state = if (option.id == wanted.id) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            try {
                if (pm.getComponentEnabledSetting(component) != state) {
                    pm.setComponentEnabledSetting(
                        component,
                        state,
                        PackageManager.DONT_KILL_APP
                    )
                }
            } catch (e: Exception) {
                // На некоторых прошивках менять alias нельзя — просто игнорируем.
            }
        }
    }
}
