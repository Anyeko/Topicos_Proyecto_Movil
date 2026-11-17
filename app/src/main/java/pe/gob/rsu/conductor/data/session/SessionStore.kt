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
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.model.ActiveTour
import pe.gob.rsu.conductor.data.model.Citizen
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.Role
import pe.gob.rsu.conductor.ui.theme.ThemeMode

private val Context.dataStore by preferencesDataStore(name = "session")

/** Sesión guardada en el teléfono: el token, el tipo de cuenta (conductor, ayudante o ciudadano), sus datos y el recorrido en curso. */
class SessionStore(context: Context) : SessionStorage {
    private val store = context.applicationContext.dataStore
    private val json = ApiClient.json

    /** Copia en memoria del token para que el interceptor de red la lea sin esperar al disco. */
    @Volatile
    var token: String? = runBlocking { store.data.first()[TOKEN] }
        private set

    /**
     * El tipo de cuenta con la sesión abierta (null sin sesión). Una sesión guardada antes del Avance 09 no tiene tipo: era de un
     * conductor. También se lee de una vez para saber a qué pantalla abrir la app.
     */
    @Volatile
    var role: Role? = runBlocking { store.data.first().let { prefs -> if (prefs[TOKEN] == null) null else Role.fromKey(prefs[ROLE]) } }
        private set

    val driver: Flow<Driver?> = store.data.map { prefs -> prefs[DRIVER]?.let { runCatching { json.decodeFromString<Driver>(it) }.getOrNull() } }

    /** El ciudadano con la sesión abierta (null si es personal o no hay sesión). */
    val citizen: Flow<Citizen?> = store.data.map { prefs -> prefs[CITIZEN]?.let { runCatching { json.decodeFromString<Citizen>(it) }.getOrNull() } }

    val isLoggedIn: Boolean get() = token != null

    override suspend fun save(token: String, account: Account) {
        this.token = token
        this.role = account.role
        store.edit {
            it[TOKEN] = token
            it[ROLE] = account.role.key
            if (account.driver != null) it[DRIVER] = json.encodeToString(account.driver) else it.remove(DRIVER)
            if (account.citizen != null) it[CITIZEN] = json.encodeToString(account.citizen) else it.remove(CITIZEN)
        }
    }

    /** El ciudadano cambió algo de su perfil (su zona): se guarda lo que el servidor devolvió. */
    suspend fun updateCitizen(citizen: Citizen) {
        store.edit { it[CITIZEN] = json.encodeToString(citizen) }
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
        role = null
        store.edit { prefs ->
            val theme = prefs[THEME]
            prefs.clear()
            if (theme != null) prefs[THEME] = theme
        }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val TOKEN = stringPreferencesKey("token")
        val ROLE = stringPreferencesKey("role")
        val DRIVER = stringPreferencesKey("driver")
        val CITIZEN = stringPreferencesKey("citizen")
        val ACTIVE = stringPreferencesKey("active_tour")
    }
}
