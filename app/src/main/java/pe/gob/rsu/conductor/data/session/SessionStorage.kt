package pe.gob.rsu.conductor.data.session

import pe.gob.rsu.conductor.data.model.Driver

/** Lo que el repositorio necesita guardar de la sesión (el teléfono usa [SessionStore]; las pruebas, uno en memoria). */
interface SessionStorage {
    suspend fun save(token: String, driver: Driver)

    suspend fun clear()
}
