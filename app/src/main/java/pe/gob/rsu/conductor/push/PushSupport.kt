package pe.gob.rsu.conductor.push

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** ¿Trae esta instalación la configuración de Firebase (app/google-services.json)? Sin ella la app funciona igual, solo que sin push. */
object PushSupport {
    fun available(context: Context): Boolean = runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)
}

/** Espera el resultado de una tarea de Google (Firebase) sin bloquear el hilo. */
internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
