package ru.absol.diaryphone

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

data class AppFont(val id: String, val name: String, val family: FontFamily)

object AppFonts {
    val all = listOf(
        AppFont("normal", "Обычный", FontFamily.SansSerif),
        AppFont("serif", "С засечками", FontFamily.Serif),
        AppFont("mono", "Моноширинный", FontFamily.Monospace),
        AppFont("minecraft", "Майнкрафт", FontFamily(Font(R.font.press_start_2p))),
        AppFont("comic", "Комикс", FontFamily(Font(R.font.balsamiq_sans))),
        AppFont("lobster", "Лобстер", FontFamily(Font(R.font.lobster))),
        AppFont("script", "Каллиграфия", FontFamily(Font(R.font.pacifico)))
    )

    fun fromId(id: String?): AppFont = all.firstOrNull { it.id == id } ?: all.first()
}
