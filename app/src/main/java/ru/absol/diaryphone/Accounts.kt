package ru.absol.diaryphone

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ключ аккаунта для кэшей: у родительского аккаунта один токен на нескольких
 * детей, поэтому к ученику добавляем его id. Для старых аккаунтов без id
 * ключ остаётся равным токену (совместимость с прежним кэшем).
 */
fun accountKey(token: String, studentId: String): String =
    if (studentId.isBlank()) token else "$token:$studentId"

/** Сохранённый аккаунт ЭлЖура — можно быстро переключаться между детьми/школами. */
data class SavedAccount(
    val token: String,
    val vendor: String,
    val login: String,
    val title: String,
    /** ФИО ученика из дневника — подставляется после первой загрузки данных. */
    val studentName: String = "",
    /** id ученика в ЭлЖур (getperiods → students[].name); у старых аккаунтов пустой. */
    val studentId: String = ""
) {
    val displayTitle: String
        get() = studentName.ifBlank { title }.ifBlank { login }.ifBlank { "Аккаунт ЭлЖур" }

    val subtitle: String
        get() = listOf(title, login)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")

    /** Один и тот же аккаунт: тот же токен и тот же ученик. */
    fun isSameAs(other: SavedAccount): Boolean =
        token == other.token && studentId == other.studentId
}

object AccountStore {
    private const val KEY_ACCOUNTS = "accounts_v1"
    const val KEY_ACCOUNT_TITLE = "account_title"
    const val KEY_STUDENT_TITLE = "student_title"
    const val KEY_STUDENT_ID = "student_id"

    fun load(prefs: SharedPreferences): List<SavedAccount> {
        val list = mutableListOf<SavedAccount>()
        val raw = prefs.getString(KEY_ACCOUNTS, null)
        if (!raw.isNullOrBlank()) {
            try {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val token = obj.optString("token")
                    if (token.isBlank()) continue
                    list.add(
                        SavedAccount(
                            token = token,
                            vendor = obj.optString("vendor").ifBlank { "edu" },
                            login = obj.optString("login"),
                            title = obj.optString("title"),
                            studentName = obj.optString("student_name"),
                            studentId = obj.optString("student_id")
                        )
                    )
                }
            } catch (e: Exception) {
                // Повреждённый список не должен ронять запуск.
            }
        }
        val currentToken = prefs.getString("token", null)
        if (!currentToken.isNullOrBlank()) {
            val current = SavedAccount(
                token = currentToken,
                vendor = prefs.getString("vendor", "edu")?.ifBlank { "edu" } ?: "edu",
                login = prefs.getString("esia_login", "") ?: "",
                title = prefs.getString(KEY_ACCOUNT_TITLE, "") ?: "",
                studentName = prefs.getString(KEY_STUDENT_TITLE, "") ?: "",
                studentId = prefs.getString(KEY_STUDENT_ID, "") ?: ""
            )
            val index = list.indexOfFirst { it.token == currentToken && it.studentId == current.studentId }
            if (index >= 0) {
                val old = list[index]
                list[index] = old.copy(
                    vendor = current.vendor,
                    login = current.login.ifBlank { old.login },
                    title = current.title.ifBlank { old.title },
                    studentName = current.studentName.ifBlank { old.studentName },
                    studentId = current.studentId.ifBlank { old.studentId }
                )
            } else {
                // Старая запись без id ученика больше не нужна: её заменил конкретный ребёнок.
                if (current.studentId.isNotBlank()) {
                    list.removeAll { it.token == currentToken && it.studentId.isBlank() }
                }
                list.add(0, current)
            }
        }
        return list
    }

    fun save(prefs: SharedPreferences, accounts: List<SavedAccount>) {
        val array = JSONArray()
        accounts.forEach { account ->
            array.put(
                JSONObject().apply {
                    put("token", account.token)
                    put("vendor", account.vendor)
                    put("login", account.login)
                    put("title", account.title)
                    put("student_name", account.studentName)
                    put("student_id", account.studentId)
                }
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }

    /** Добавляет/обновляет один аккаунт (того же токена и ученика) и поднимает его наверх. */
    fun upsert(
        prefs: SharedPreferences,
        accounts: List<SavedAccount>,
        account: SavedAccount
    ): List<SavedAccount> {
        val result = accounts.toMutableList()
        val index = result.indexOfFirst { it.isSameAs(account) }
        if (index >= 0) {
            result[index] = account
            // Переносим активный аккаунт наверх списка.
            if (index != 0) {
                val item = result.removeAt(index)
                result.add(0, item)
            }
        } else {
            if (account.studentId.isNotBlank()) {
                result.removeAll { it.token == account.token && it.studentId.isBlank() }
            }
            result.add(0, account)
        }
        save(prefs, result)
        return result
    }

    /**
     * Добавляет сразу группу аккаунтов одного родительского токена (всех детей).
     * Прежние записи этого токена (включая старые без id ученика) заменяются,
     * остальные сохранённые аккаунты остаются ниже в списке.
     */
    fun upsertAll(
        prefs: SharedPreferences,
        accounts: List<SavedAccount>,
        newAccounts: List<SavedAccount>
    ): List<SavedAccount> {
        if (newAccounts.isEmpty()) return accounts
        val first = newAccounts.first()
        val newIds = newAccounts.map { it.studentId }.toSet()
        val hasConcreteIds = newAccounts.any { it.studentId.isNotBlank() }
        val rest = accounts.filterNot { account ->
            val sameToken = account.token == first.token
            // Тот же родитель после повторного входа (токен мог обновиться): та же школа и логин.
            val sameParent = first.login.isNotBlank() &&
                account.vendor == first.vendor &&
                account.login == first.login
            when {
                sameToken -> !hasConcreteIds || account.studentId.isBlank() || account.studentId in newIds
                sameParent -> true
                else -> false
            }
        }
        val result = (newAccounts + rest).distinctBy { it.token to it.studentId }
        save(prefs, result)
        return result
    }

    fun remove(
        prefs: SharedPreferences,
        accounts: List<SavedAccount>,
        token: String,
        studentId: String = ""
    ): List<SavedAccount> {
        val result = accounts.filterNot { it.token == token && it.studentId == studentId }
        save(prefs, result)
        return result
    }

    /** Запоминает ФИО ученика для аккаунта, чтобы показывать его в шапке и списке переключения. */
    fun setStudentName(
        prefs: SharedPreferences,
        accounts: List<SavedAccount>,
        token: String,
        studentId: String,
        studentName: String
    ): List<SavedAccount> {
        val cleaned = studentName.trim()
        if (cleaned.isBlank()) return accounts
        var changed = false
        val result = accounts.map { account ->
            if (account.token == token && account.studentId == studentId && account.studentName != cleaned) {
                changed = true
                account.copy(studentName = cleaned)
            } else {
                account
            }
        }
        if (changed) save(prefs, result)
        return result
    }
}
