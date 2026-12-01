package pe.gob.rsu.conductor.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.alerts.Notifier

/**
 * Recibe lo que Firebase entrega a este teléfono. Corre aunque la app esté cerrada: el sistema la despierta unos segundos para que arme
 * la notificación.
 */
class RsuMessagingService : FirebaseMessagingService() {

    /** Firebase renovó el identificador del teléfono: se vuelve a registrar en el servidor (solo si hay un vecino con la sesión abierta). */
    override fun onNewToken(token: String) {
        (application as RsuApp).container.push.syncInBackground()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val push = PushMessage.parse(message.data) ?: return
        val container = (application as RsuApp).container

        // Sin un vecino con la sesión abierta no se muestra nada; y un aviso de una zona donde ya no vive tampoco (cambió de zona y el
        // mensaje ya venía en camino).
        val citizen = runBlocking { container.session.citizen.first() } ?: return
        if (push.zoneId != null && citizen.zone?.id != push.zoneId) return

        Notifier.post(this, push.notificationId, push.channel, push.title, push.body)
    }
}
