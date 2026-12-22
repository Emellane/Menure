package com.menure.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

private val Context.searchHistoryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "menure_search_history",
)

@Singleton
class SearchHistoryStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val keyRecent = stringPreferencesKey("recent_queries_json")

    val historyFlow: Flow<List<String>> = context.searchHistoryDataStore.data.map { prefs ->
        parseList(prefs[keyRecent])
    }

    suspend fun add(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.length < 2) return
        context.searchHistoryDataStore.edit { prefs ->
            val current = parseList(prefs[keyRecent]).toMutableList()
            current.removeAll { it.equals(query, ignoreCase = true) }
            current.add(0, query)
            val trimmed = current.take(MAX_ITEMS)
            prefs[keyRecent] = encodeList(trimmed)
        }
    }

    suspend fun remove(query: String) {
        context.searchHistoryDataStore.edit { prefs ->
            val updated = parseList(prefs[keyRecent])
                .filterNot { it.equals(query, ignoreCase = true) }
            prefs[keyRecent] = encodeList(updated)
        }
    }

    suspend fun clear() {
        context.searchHistoryDataStore.edit { prefs ->
            prefs.remove(keyRecent)
        }
    }

    private fun parseList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    private companion object {
        const val MAX_ITEMS = 12
    }
}
