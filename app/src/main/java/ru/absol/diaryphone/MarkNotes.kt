package ru.absol.diaryphone

import android.content.SharedPreferences
import org.json.JSONObject

/**
 * Ключ prefs для личных заметок к оценкам: у каждого аккаунта и ребёнка свой набор.
 * У родительского аккаунта токен общий, поэтому добавляем id ученика.
 */
fun markNotesPrefsKey(token: String?, studentId: String?): String =
    if (token.isNullOrBlank()) {
        "mark_notes"
    } else {
        "mark_notes_" + token.takeLast(12) +
            if (studentId.isNullOrBlank()) "" else "_" + studentId.takeLast(16)
    }

/** Личные заметки пользователя к оценкам: markKey -> текст заметки. */
fun loadMarkNotes(prefs: SharedPreferences, token: String?, studentId: String?): Map<String, String> {
    val raw = prefs.getString(markNotesPrefsKey(token, studentId), null)
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
        val json = JSONObject(raw)
        val result = LinkedHashMap<String, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = json.optString(key)
            if (key.isNotBlank() && value.isNotBlank()) result[key] = value
        }
        result
    } catch (e: Exception) {
        emptyMap()
    }
}

fun saveMarkNotes(
    prefs: SharedPreferences,
    token: String?,
    studentId: String?,
    notes: Map<String, String>
) {
    val clean = notes.filterValues { it.isNotBlank() }
    if (clean.isEmpty()) {
        prefs.edit().remove(markNotesPrefsKey(token, studentId)).apply()
        return
    }
    val json = JSONObject()
    clean.forEach { (key, value) -> json.put(key, value) }
    prefs.edit().putString(markNotesPrefsKey(token, studentId), json.toString()).apply()
}
