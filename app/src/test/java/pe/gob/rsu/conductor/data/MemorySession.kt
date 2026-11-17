package pe.gob.rsu.conductor.data

import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.session.SessionStorage

/** Una sesión en memoria para las pruebas. */
internal class MemorySession : SessionStorage {
    var token: String? = null
    var account: Account? = null

    override suspend fun save(token: String, account: Account) {
        this.token = token
        this.account = account
    }

    override suspend fun clear() {
        token = null
        account = null
    }
}
