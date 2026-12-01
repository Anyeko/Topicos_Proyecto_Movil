package pe.gob.rsu.conductor

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import pe.gob.rsu.conductor.alerts.AlertPrefs
import pe.gob.rsu.conductor.alerts.ReminderScheduler
import pe.gob.rsu.conductor.data.api.ApiClient
import pe.gob.rsu.conductor.data.repo.CitizenRepository
import pe.gob.rsu.conductor.data.repo.DemoCitizenRepository
import pe.gob.rsu.conductor.data.repo.DemoRepository
import pe.gob.rsu.conductor.data.repo.DriverRepository
import pe.gob.rsu.conductor.data.repo.RemoteRepository
import pe.gob.rsu.conductor.data.session.SessionStore
import pe.gob.rsu.conductor.location.DeviceLocationSource
import pe.gob.rsu.conductor.location.LocationSource
import pe.gob.rsu.conductor.location.SimulatedLocationSource
import pe.gob.rsu.conductor.location.TrackingController
import pe.gob.rsu.conductor.push.PushRegistrar
import java.io.File

class RsuApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        // Al cerrar la sesión del vecino se borran sus avisos (su casa, el recordatorio) y se apagan: no deben pasar a la cuenta siguiente.
        var wasCitizen = false
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            container.session.citizen.map { it != null }.collect { isCitizen ->
                if (wasCitizen && !isCitizen) {
                    container.alerts.clear()
                    ReminderScheduler.cancel(this@RsuApp)
                    // Sin avisar al servidor si la sesión venció (el cierre normal ya lo hizo antes): solo se limpia este teléfono.
                    container.push.forget()
                }
                wasCitizen = isCitizen
            }
        }

        // Notificaciones push: al ingresar, al abrir la app con la sesión abierta y al cambiar de zona se registra el teléfono y se
        // suscribe al tema de la zona.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            container.session.citizen.map { it?.zone?.id }.distinctUntilChanged().collect { zoneId ->
                if (zoneId != null) container.push.syncInBackground()
            }
        }

        // Mapa (OpenStreetMap): sin llave y sin permisos de almacenamiento; los mosaicos se guardan en el caché de la app.
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
    }
}

/** Piezas compartidas de la app. */
class AppContainer(app: Application) {
    /** El contexto de la aplicación (para lo que corre fuera de una pantalla: avisos y recordatorios). */
    val context: Application = app

    val session = SessionStore(app)

    /** Lo que el vecino configuró en su teléfono (su casa exacta y el recordatorio de basura); solo vive en su teléfono. */
    val alerts = AlertPrefs(app)

    /** Se emite cuando el servidor rechaza el token (la sesión terminó). */
    val sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // La dirección del servidor y el modo de demostración son configuración interna (local.properties). Una sola pieza habla con el
    // servidor y sirve a los tres tipos de cuenta: el personal (conductor y ayudante) usa `repository` y el ciudadano `citizens`.
    private val remote: RemoteRepository? = if (BuildConfig.DEMO_MODE) {
        null
    } else {
        RemoteRepository(
            ApiClient.create(BuildConfig.API_BASE_URL, { session.token }, { sessionExpired.tryEmit(Unit) }),
            session,
        )
    }

    val repository: DriverRepository = remote ?: DemoRepository(session)

    val citizens: CitizenRepository = remote ?: DemoCitizenRepository(session)

    /** Notificaciones push del vecino (Firebase): registra este teléfono en el servidor y lo suscribe al tema de su zona. */
    val push = PushRegistrar(app, citizens, session)

    val locationSource: LocationSource = if (BuildConfig.DEMO_MODE) SimulatedLocationSource() else DeviceLocationSource(app)
    val tracking = TrackingController(repository)

    /** Ya se le ofreció desactivar el ahorro de batería en esta apertura de la app (se vuelve a ofrecer en la siguiente). */
    @Volatile
    var batteryPromptShown = false
}
