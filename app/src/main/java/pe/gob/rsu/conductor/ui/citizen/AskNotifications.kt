package pe.gob.rsu.conductor.ui.citizen

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.alerts.Notifier

/**
 * Desde Android 13 las notificaciones necesitan un permiso. Se le pide al vecino UNA vez al abrir su pantalla principal (los avisos de
 * su zona llegan como notificaciones); si lo rechaza, podrá activarlo desde los ajustes del teléfono o cuando active un aviso.
 */
@Composable
internal fun AskNotificationsOnce() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val context = LocalContext.current
    val push = remember { (context.applicationContext as RsuApp).container.push }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        if (push.available() && !Notifier.canNotify(context) && !push.permissionAsked) {
            push.permissionAsked = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
