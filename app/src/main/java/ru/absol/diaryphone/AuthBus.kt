package ru.absol.diaryphone

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Телефонная версия авторизации: приложение само открывает браузер,
 * само ловит редирект после Госуслуг и само сохраняет токен.
 */
object AuthBus {
    const val ESIA_URL = "https://edu.gounn.ru/journal-esia-region-action?flow=v2"

    data class Credentials(val token: String, val vendor: String, val login: String)

    data class Redirect(
        val token: String? = null,
        val vToken: String? = null,
        val vendor: String? = null,
        val login: String? = null
    )

    /** Одноразовый редирект, пришедший из браузера. */
    val redirectUri = MutableStateFlow<Uri?>(null)

    fun parse(uri: Uri): Redirect {
        return Redirect(
            token = uri.getQueryParameter("token"),
            vToken = uri.getQueryParameter("v_token"),
            vendor = uri.getQueryParameter("vendor"),
            login = uri.getQueryParameter("login")
        )
    }

    /** Ссылка возврата после Госуслуг с токеном входа. */
    fun isRedirect(uri: Uri): Boolean {
        val host = uri.host.orEmpty().lowercase()
        val path = uri.path.orEmpty()
        val hasToken = !uri.getQueryParameter("token").isNullOrBlank() ||
            !uri.getQueryParameter("v_token").isNullOrBlank()
        if (!hasToken) return false
        return host == "edu.gounn.ru" && path.startsWith("/journal-appredirect-action")
    }

    /**
     * Разбирает вставленную пользователем ссылку. Если вставили только v_token —
     * тоже принимаем: так проще, когда браузер не показал выбор приложения.
     */
    fun parseLink(text: String): Redirect? {
        val trimmed = text.trim().replace("&amp;", "&")
        if (trimmed.isBlank()) return null

        val uri = try {
            if (trimmed.contains("://")) Uri.parse(trimmed)
            else Uri.parse("https://edu.gounn.ru/?$trimmed")
        } catch (e: Exception) {
            return null
        }

        val parsed = parse(uri)
        if (!parsed.token.isNullOrBlank() || !parsed.vToken.isNullOrBlank()) return parsed

        // Вставили «голый» v_token без параметров.
        if (!trimmed.contains("=") && trimmed.length in 16..200) {
            return Redirect(vToken = trimmed)
        }
        return null
    }
}
