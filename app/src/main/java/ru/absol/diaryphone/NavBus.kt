package ru.absol.diaryphone

import kotlinx.coroutines.flow.MutableStateFlow

/** Цель перехода при открытии приложения по уведомлению или быстрому действию. */
data class AppNavTarget(
    val tab: Int,
    val subject: String? = null,
    val compose: Boolean = false,
    /** День (yyyyMMdd) для перехода в «Учёбе» — например, по напоминанию о контрольной. */
    val day: String? = null
)

/** Простая шина навигации между уведомлениями/Activity и Compose-интерфейсом. */
object NavBus {
    val pending = MutableStateFlow<AppNavTarget?>(null)

    fun open(
        tab: Int,
        subject: String? = null,
        compose: Boolean = false,
        day: String? = null
    ) {
        pending.value = AppNavTarget(tab, subject, compose, day)
    }
}

/** Запрос открыть окно OTA-обновления (например, по нажатию на уведомление). */
object UpdateBus {
    val pending = MutableStateFlow(false)

    fun open() {
        pending.value = true
    }
}
