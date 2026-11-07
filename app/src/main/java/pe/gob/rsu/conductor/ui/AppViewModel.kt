package pe.gob.rsu.conductor.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.RsuApp

/** Crea un ViewModel con las piezas compartidas de la app (sin librería de inyección). */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val app = LocalContext.current.applicationContext as RsuApp
    return viewModel(key = key, factory = viewModelFactory { initializer { create(app.container) } })
}
