package ru.absol.diaryphone

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Сменные иконки приложения: каждая — отдельный activity-alias в манифесте. */
object AppIcons {
    data class Option(
        val id: String,
        val title: String,
        val iconRes: Int,
        val alias: String
    )

    val all = listOf(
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

    /** Ресурс иконки по её id; неизвестный id превращается в стандартную. */
    fun res(id: String): Int = (all.firstOrNull { it.id == id } ?: all.first()).iconRes

    /**
     * Включает alias выбранной иконки и выключает остальные.
     * Иконка на рабочем столе обновится; сам процесс не убиваем.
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
                pm.setComponentEnabledSetting(
                    component,
                    state,
                    PackageManager.DONT_KILL_APP
                )
            } catch (e: Exception) {
                // На некоторых прошивках менять alias нельзя — просто игнорируем.
            }
        }
    }
}
