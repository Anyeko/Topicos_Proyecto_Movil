package pe.gob.rsu.conductor.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.BuildConfig
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.repo.ApiException

data class LoginState(
    val email: String = if (BuildConfig.DEMO_MODE) "juan.perez@rsu.test" else "",
    val password: String = "",
    val showPassword: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

class LoginViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(LoginState())
    val state: StateFlow<LoginState> = _state.asStateFlow()

    /** Se emite cuando el ingreso fue exitoso, con la cuenta que entró (conductor, ayudante o ciudadano: cada una abre su navegación). */
    val done = MutableSharedFlow<Account>(extraBufferCapacity = 1)

    fun onEmail(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onPassword(value: String) = _state.update { it.copy(password = value, error = null) }
    fun toggleShowPassword() = _state.update { it.copy(showPassword = !it.showPassword) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        if (s.email.isBlank() || s.password.isBlank()) {
            _state.update { it.copy(error = "Ingrese su correo y su contraseña.") }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val account = container.repository.login(s.email, s.password)
                _state.update { it.copy(loading = false) }
                done.emit(account)
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }
}
