package pe.gob.rsu.conductor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import pe.gob.rsu.conductor.ui.navigation.AppRoot
import pe.gob.rsu.conductor.ui.theme.RsuTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RsuTheme {
                AppRoot()
            }
        }
    }
}
