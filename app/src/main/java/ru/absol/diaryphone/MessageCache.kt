package ru.absol.diaryphone

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Оффлайн-кэш последних писем и открытых сообщений.
 * Позволяет читать переписку без интернета, как кэш дневника.
 */
object MessageCache {
    private const val PREFS = "eljur_phone"
    private const val LIST_PREFIX = "msg_cache_list_v1_"
    private const val DETAIL_PREFIX = "msg_cache_detail_v1_"
    private const val DETAIL_IDS = "msg_cache_detail_ids_v1"
    private const val MAX_DETAILS = 40

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun userToJson(user: MessageUser): JSONObject = JSONObject().apply {
        put("id", user.id)
        put("name", user.name)
        put("info", user.info)
    }

    private fun userFromJson(obj: JSONObject?): MessageUser? {
        if (obj == null) return null
        return MessageUser(
            id = obj.optString("id"),
            name = obj.optString("name"),
            info = obj.optString("info")
        )
    }

    private fun fileToJson(file: HwFile): JSONObject = JSONObject().apply {
        put("name", file.name)
        put("url", file.url)
        put("homeworkId", file.homeworkId)
    }

    private fun fileFromJson(obj: JSONObject?): HwFile? {
        if (obj == null) return null
        val url = obj.optString("url")
        if (url.isBlank()) return null
        return HwFile(
            name = obj.optString("name"),
            url = url,
            homeworkId = obj.optInt("homeworkId", 0)
        )
    }

    private fun itemToJson(item: MessageItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("subject", item.subject)
        put("preview", item.preview)
        put("dateLabel", item.dateLabel)
        put("timestamp", item.timestamp)
        put("from", item.from?.let { userToJson(it) })
        put("to", JSONArray().apply {
            item.to.forEach { put(userToJson(it)) }
        })
        put("unread", item.unread)
        put("hasFiles", item.hasFiles)
    }

    private fun itemFromJson(obj: JSONObject?): MessageItem? {
        if (obj == null) return null
        val id = obj.optString("id")
        if (id.isBlank()) return null
        val to = mutableListOf<MessageUser>()
        val toArray = obj.optJSONArray("to") ?: JSONArray()
        for (i in 0 until toArray.length()) {
            userFromJson(toArray.optJSONObject(i))?.let { to.add(it) }
        }
        return MessageItem(
            id = id,
            subject = obj.optString("subject"),
            preview = obj.optString("preview"),
            dateLabel = obj.optString("dateLabel"),
            timestamp = obj.optLong("timestamp", 0L),
            from = userFromJson(obj.optJSONObject("from")),
            to = to,
            unread = obj.optBoolean("unread", false),
            hasFiles = obj.optBoolean("hasFiles", false)
        )
    }

    fun saveList(context: Context, folder: String, items: List<MessageItem>, total: Int) {
        try {
            val root = JSONObject()
            root.put("total", total)
            root.put("items", JSONArray().apply {
                items.forEach { put(itemToJson(it)) }
            })
            prefs(context).edit().putString(LIST_PREFIX + folder, root.toString()).apply()
        } catch (e: Exception) {
            // Кэш не критичен для работы.
        }
    }

    fun loadList(context: Context, folder: String): Pair<List<MessageItem>, Int>? {
        return try {
            val raw = prefs(context).getString(LIST_PREFIX + folder, null) ?: return null
            val root = JSONObject(raw)
            val array = root.optJSONArray("items") ?: JSONArray()
            val items = mutableListOf<MessageItem>()
            for (i in 0 until array.length()) {
                itemFromJson(array.optJSONObject(i))?.let { items.add(it) }
            }
            items to root.optInt("total", items.size)
        } catch (e: Exception) {
            null
        }
    }

    fun saveDetail(context: Context, detail: MessageDetail) {
        try {
            val root = JSONObject().apply {
                put("id", detail.id)
                put("subject", detail.subject)
                put("text", detail.text)
                put("dateLabel", detail.dateLabel)
                put("from", detail.from?.let { userToJson(it) })
                put("to", JSONArray().apply {
                    detail.to.forEach { put(userToJson(it)) }
                })
                put("files", JSONArray().apply {
                    detail.files.forEach { put(fileToJson(it)) }
                })
            }
            val p = prefs(context)
            val editor = p.edit().putString(DETAIL_PREFIX + detail.id, root.toString())

            // Храним детали только последних MAX_DETAILS писем.
            val idsArray = try {
                JSONArray(p.getString(DETAIL_IDS, "[]") ?: "[]")
            } catch (e: Exception) {
                JSONArray()
            }
            val ids = mutableListOf<String>()
            for (i in 0 until idsArray.length()) {
                ids.add(idsArray.optString(i))
            }
            ids.remove(detail.id)
            ids.add(detail.id)
            while (ids.size > MAX_DETAILS) {
                val old = ids.removeAt(0)
                editor.remove(DETAIL_PREFIX + old)
            }
            editor.putString(DETAIL_IDS, JSONArray(ids).toString())
            editor.apply()
        } catch (e: Exception) {
            // Кэш не критичен для работы.
        }
    }

    fun loadDetail(context: Context, id: String): MessageDetail? {
        return try {
            val raw = prefs(context).getString(DETAIL_PREFIX + id, null) ?: return null
            val root = JSONObject(raw)
            val to = mutableListOf<MessageUser>()
            val toArray = root.optJSONArray("to") ?: JSONArray()
            for (i in 0 until toArray.length()) {
                userFromJson(toArray.optJSONObject(i))?.let { to.add(it) }
            }
            val files = mutableListOf<HwFile>()
            val filesArray = root.optJSONArray("files") ?: JSONArray()
            for (i in 0 until filesArray.length()) {
                fileFromJson(filesArray.optJSONObject(i))?.let { files.add(it) }
            }
            MessageDetail(
                id = root.optString("id", id),
                subject = root.optString("subject"),
                text = root.optString("text"),
                dateLabel = root.optString("dateLabel"),
                from = userFromJson(root.optJSONObject("from")),
                to = to,
                files = files
            )
        } catch (e: Exception) {
            null
        }
    }

    fun clear(context: Context) {
        try {
            val p = prefs(context)
            val editor = p.edit()
            p.all.keys
                .filter { it.startsWith(LIST_PREFIX) || it.startsWith(DETAIL_PREFIX) || it == DETAIL_IDS }
                .forEach { editor.remove(it) }
            editor.apply()
        } catch (e: Exception) {
            // ignore
        }
    }
}
