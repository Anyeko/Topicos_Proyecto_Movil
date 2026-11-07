package pe.gob.rsu.conductor.data.session

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import pe.gob.rsu.conductor.data.api.ApiClient
import pe.gob.rsu.conductor.data.model.ActiveTour
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.ui.theme.ThemeMode

private val Context.dataStore by preferencesDataStore(name = "session")

/** Sesión del conductor guardada en el teléfono: token, datos del conductor y recorrido en curso. */
class SessionStore(context: Context) : SessionStorage {
    private val store = context.applicationContext.dataStore
    private val json = ApiClient.json

    /** Copia en memoria del token para que el interceptor de red la lea sin esperar al disco. */
    @Volatile
    var token: String? = runBlocking { store.data.first()[TOKEN] }
        private set

    val driver: Flow<Driver?> = store.data.map { prefs -> prefs[DRIVER]?.let { runCatching { json.decodeFromString<Driver>(it) }.getOrNull() } }

    val isLoggedIn: Boolean get() = token != null

    override suspend fun save(token: String, driver: Driver) {
        this.token = token
        store.edit {
            it[TOKEN] = token
            it[DRIVER] = json.encodeToString(driver)
        }
    }

    suspend fun activeTour(): ActiveTour? =
        store.data.first()[ACTIVE]?.let { runCatching { json.decodeFromString<ActiveTour>(it) }.getOrNull() }

    suspend fun saveActiveTour(tour: ActiveTour?) {
        store.edit {
            if (tour == null) it.remove(ACTIVE) else it[ACTIVE] = json.encodeToString(tour)
        }
    }

    /** Cómo elige la app su tema (claro, oscuro o según la hora). Es una preferencia del teléfono: no se borra al cerrar sesión. */
    val themeMode: Flow<ThemeMode> = store.data.map { ThemeMode.fromKey(it[THEME]) }

    suspend fun saveThemeMode(mode: ThemeMode) {
        store.edit { it[THEME] = mode.key }
    }

    override suspend fun clear() {
        token = null
        store.edit { prefs ->
            val theme = prefs[THEME]
            prefs.clear()
            if (theme != null) prefs[THEME] = theme
        }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val TOKEN = stringPreferencesKey("token")
        val DRIVER = stringPreferencesKey("driver")
        val ACTIVE = stringPreferencesKey("active_tour")
    }
}
