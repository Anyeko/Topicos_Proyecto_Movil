package pe.gob.rsu.conductor

import android.app.Application
import kotlinx.coroutines.flow.MutableSharedFlow
import org.osmdroid.config.Configuration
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
import java.io.File

class RsuApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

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
    val session = SessionStore(app)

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

    val locationSource: LocationSource = if (BuildConfig.DEMO_MODE) SimulatedLocationSource() else DeviceLocationSource(app)
    val tracking = TrackingController(repository)

    /** Ya se le ofreció desactivar el ahorro de batería en esta apertura de la app (se vuelve a ofrecer en la siguiente). */
    @Volatile
    var batteryPromptShown = false
}
