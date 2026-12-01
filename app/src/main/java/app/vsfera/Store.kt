package app.vsfera

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Элемент списка: трек (uri) или скачанный файл (uri + тип). */
data class Item(val title: String, val uri: String, val type: String = "")

/** Локальное хранилище списков. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun items(key: String): List<Item> {
        val a = JSONArray(prefs.getString(key, "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Item(o.getString("title"), o.getString("uri"), o.optString("type"))
        }
    }

    fun setItems(key: String, list: List<Item>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("title", it.title).put("uri", it.uri).put("type", it.type))
        }
        prefs.edit().putString(key, a.toString()).apply()
    }

    fun drafts(): List<String> {
        val a = JSONArray(prefs.getString("drafts", "[]"))
        return (0 until a.length()).map { a.getString(it) }
    }

    fun setDrafts(list: List<String>) =
        prefs.edit().putString("drafts", JSONArray(list).toString()).apply()
}
