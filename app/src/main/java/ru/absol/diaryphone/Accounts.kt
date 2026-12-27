package ru.absol.diaryphone

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Сохранённый аккаунт ЭлЖура — можно быстро переключаться между детьми/школами. */
data class SavedAccount(
    val token: String,
    val vendor: String,
    val login: String,
    val title: String,
    /** ФИО ученика из дневника — подставляется после первой загрузки данных. */
    val studentName: String = ""
) {
    val displayTitle: String
        get() = studentName.ifBlank { title }.ifBlank { login }.ifBlank { "Аккаунт ЭлЖур" }

    val subtitle: String
        get() = listOf(title, login)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")
}

object AccountStore {
    private const val KEY_ACCOUNTS = "accounts_v1"
    const val KEY_ACCOUNT_TITLE = "account_title"
    const val KEY_STUDENT_TITLE = "student_title"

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
                            studentName = obj.optString("student_name")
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
                studentName = prefs.getString(KEY_STUDENT_TITLE, "") ?: ""
            )
            val index = list.indexOfFirst { it.token == currentToken }
            if (index >= 0) {
                val old = list[index]
                list[index] = old.copy(
                    vendor = current.vendor,
                    login = current.login.ifBlank { old.login },
                    title = current.title.ifBlank { old.title },
                    studentName = current.studentName.ifBlank { old.studentName }
                )
            } else {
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
                }
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }

    fun upsert(
        prefs: SharedPreferences,
        accounts: List<SavedAccount>,
        account: SavedAccount
    ): List<SavedAccount> {
        val result = accounts.toMutableList()
        val index = result.indexOfFirst {
            it.token == account.token ||
                (it.vendor == account.vendor && it.login == account.login && it.title == account.title)
        }
        if (index >= 0) {
            result[index] = account
            // Переносим активный аккаунт наверх списка.
            if (index != 0) {
                val item = result.removeAt(index)
                result.add(0, item)
            }
        } else {
            result.add(0, account)
        }
        save(prefs, result)
        return result
    }

    fun remove(
        prefs: SharedPreferences,
        accounts: List<SavedAccount>,
        token: String
    ): List<SavedAccount> {
        val result = accounts.filterNot { it.token == token }
        save(prefs, result)
        return result
    }

    /** Запоминает ФИО ученика для аккаунта, чтобы показывать его в шапке и списке переключения. */
    fun setStudentName(
        prefs: SharedPreferences,
        accounts: List<SavedAccount>,
        token: String,
        studentName: String
    ): List<SavedAccount> {
        val cleaned = studentName.trim()
        if (cleaned.isBlank()) return accounts
        var changed = false
        val result = accounts.map { account ->
            if (account.token == token && account.studentName != cleaned) {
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
