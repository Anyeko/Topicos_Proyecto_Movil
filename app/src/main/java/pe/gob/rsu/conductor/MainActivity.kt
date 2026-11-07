package pe.gob.rsu.conductor

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import pe.gob.rsu.conductor.ui.navigation.AppRoot
import pe.gob.rsu.conductor.ui.theme.NightClock
import pe.gob.rsu.conductor.ui.theme.RsuTheme
import pe.gob.rsu.conductor.ui.theme.ThemeMode
import java.time.LocalTime

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val session = (application as RsuApp).container.session

        setContent {
            // El tema sigue la preferencia del conductor; en «Automático» pasa solo al oscuro de 22:00 a 06:00 (cada minuto se revisa la hora).
            val mode by session.themeMode.collectAsStateWithLifecycle(ThemeMode.AUTO)
            val hour by produceState(LocalTime.now().hour) {
                while (true) {
                    delay(60_000)
                    value = LocalTime.now().hour
                }
            }
            val dark = NightClock.useDark(mode, hour)

            // Con el tema oscuro los iconos de la barra de estado y de navegación van claros.
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }

            RsuTheme(dark) {
                AppRoot()
            }
        }
    }
}
