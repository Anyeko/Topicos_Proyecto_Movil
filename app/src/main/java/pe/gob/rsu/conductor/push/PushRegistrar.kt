package pe.gob.rsu.conductor.push

import android.content.Context
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.data.repo.CitizenRepository
import pe.gob.rsu.conductor.data.session.SessionStore

/**
 * Deja listo este teléfono para recibir notificaciones push del vecino:
 *
 * 1. Pide a Firebase el identificador del teléfono y se lo registra al servidor ([CitizenRepository.registerDevice]), que con él le envía
 *    «el camión se acerca».
 * 2. El servidor responde el tema de la zona del vecino y el teléfono se suscribe a él: así recibe los avisos de la zona (salió el
 *    camión, terminó el recorrido, cambió el horario) sin que el servidor guarde nada del vecino. Al cambiar de zona se pasa al tema
 *    nuevo.
 *
 * Si la instalación no trae la configuración de Firebase ([PushSupport.available]) no hace nada. Nunca lanza excepciones: una
 * notificación que no se puede configurar no debe impedir usar la app.
 */
class PushRegistrar(
    context: Context,
    private val citizens: CitizenRepository,
    private val session: SessionStore,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _serverEnabled = MutableStateFlow(readEnabled())

    /** Lo que el servidor dijo la última vez: ¿puede enviar notificaciones? null = todavía no se sabe. */
    val serverEnabled: StateFlow<Boolean?> = _serverEnabled.asStateFlow()

    fun available(): Boolean = PushSupport.available(appContext)

    /** ¿Ya se le pidió al vecino el permiso de notificaciones desde que ingresó? (Se olvida al cerrar sesión.) */
    var permissionAsked: Boolean
        get() = prefs.getBoolean(ASKED, false)
        set(value) = prefs.edit().putBoolean(ASKED, value).apply()

    /** Registra el teléfono y su zona sin esperar el resultado (al abrir la app, al ingresar, al cambiar de zona o si Firebase renueva el identificador). */
    fun syncInBackground() {
        scope.launch { sync() }
    }

    suspend fun sync() = mutex.withLock {
        if (!available() || session.citizen.first() == null) return@withLock

        // Sin internet Firebase puede tardar mucho en dar el identificador: no se espera más de unos segundos (se reintenta después).
        val token = withTimeoutOrNull(TOKEN_TIMEOUT_MS) { runCatching { messaging().token.await() }.getOrNull() } ?: return@withLock
        val registration = try {
            citizens.registerDevice(token)
        } catch (e: ApiException) {
            return@withLock // sin conexión o servidor caído: se vuelve a intentar la próxima vez
        }

        // Con otro identificador (Firebase lo renovó) las suscripciones a temas se vuelven a pedir.
        if (prefs.getString(TOKEN, null) != token) prefs.edit().remove(TOPIC).apply()
        prefs.edit().putString(TOKEN, token).putBoolean(ENABLED, registration.enabled).apply()
        _serverEnabled.value = registration.enabled

        subscribeTo(registration.topic)
    }

    /**
     * El vecino cerró sesión: se le dice al servidor que olvide este teléfono (y la casa del aviso si no le queda otro) y se limpia todo.
     * Debe llamarse ANTES de cerrar la sesión, porque necesita su acceso.
     */
    suspend fun unregister() = mutex.withLock {
        val token = prefs.getString(TOKEN, null)
        if (token != null) runCatching { citizens.unregisterDevice(token) }
        forgetLocked()
    }

    /** La sesión terminó sin poder avisar al servidor (venció): solo se limpia este teléfono. */
    suspend fun forget() = mutex.withLock { forgetLocked() }

    private suspend fun forgetLocked() {
        if (available()) {
            val messaging = messaging()
            prefs.getString(TOPIC, null)?.let { runCatching { messaging.unsubscribeFromTopic(it).await() } }
            // El identificador se descarta: la próxima persona que ingrese en este teléfono recibe uno nuevo y no los avisos de la anterior.
            runCatching { messaging.deleteToken().await() }
        }
        prefs.edit().clear().apply()
        _serverEnabled.value = null
    }

    private suspend fun subscribeTo(topic: String?) {
        val current = prefs.getString(TOPIC, null)
        if (topic == current) return

        val messaging = messaging()
        if (current != null) runCatching { messaging.unsubscribeFromTopic(current).await() }

        if (topic == null) {
            prefs.edit().remove(TOPIC).apply()
        } else if (runCatching { messaging.subscribeToTopic(topic).await() }.isSuccess) {
            prefs.edit().putString(TOPIC, topic).apply()
        } else {
            prefs.edit().remove(TOPIC).apply()
        }
    }

    private fun messaging(): FirebaseMessaging = FirebaseMessaging.getInstance()

    private fun readEnabled(): Boolean? = if (prefs.contains(ENABLED)) prefs.getBoolean(ENABLED, false) else null

    private companion object {
        const val FILE = "rsu_push"
        const val TOKEN = "token"
        const val TOPIC = "topic"
        const val ENABLED = "enabled"
        const val ASKED = "permission_asked"
        const val TOKEN_TIMEOUT_MS = 8_000L
    }
}
