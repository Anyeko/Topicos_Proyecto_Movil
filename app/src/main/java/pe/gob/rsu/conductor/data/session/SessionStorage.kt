package pe.gob.rsu.conductor.data.session

import pe.gob.rsu.conductor.data.model.Account

/** Lo que el repositorio necesita guardar de la sesión (el teléfono usa [SessionStore]; las pruebas, uno en memoria). */
interface SessionStorage {
    suspend fun save(token: String, account: Account)

    suspend fun clear()
}
