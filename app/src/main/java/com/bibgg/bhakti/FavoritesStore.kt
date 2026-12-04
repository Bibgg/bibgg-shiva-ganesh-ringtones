package com.bibgg.bhakti

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.favoritesDataStore by preferencesDataStore(name = "bhakti_favorites")

class FavoritesStore(private val context: Context) {
    private val key = stringSetPreferencesKey("favorite_ringtone_ids")
    val favorites: Flow<Set<String>> = context.favoritesDataStore.data.map { it[key] ?: emptySet() }
    suspend fun toggle(id: String) {
        context.favoritesDataStore.edit { prefs ->
            val current = prefs[key] ?: emptySet()
            prefs[key] = if (id in current) current - id else current + id
        }
    }
}
