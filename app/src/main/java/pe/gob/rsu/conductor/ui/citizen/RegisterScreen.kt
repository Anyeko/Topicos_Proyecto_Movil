package pe.gob.rsu.conductor.ui.citizen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.R
import pe.gob.rsu.conductor.data.model.RegisterRequest
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AuthField
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.FieldLabel
import pe.gob.rsu.conductor.ui.components.PickerField
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.theme.RsuColors

/** Lo que revisa la app antes de enviar el registro (el sistema vuelve a validar todo). */
object RegisterRules {
    const val MIN_PASSWORD = 8

    private val email = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    private val person = Regex("^[\\p{L}][\\p{L}\\s'.\\-]*$")

    fun dni(value: String): String? = if (value.length == 8 && value.all(Char::isDigit)) null else "El DNI debe tener 8 dígitos."
    fun name(value: String): String? = if (person.matches(value.trim())) null else "Escriba sus nombres (solo letras)."
    fun lastname(value: String): String? = if (person.matches(value.trim())) null else "Escriba sus apellidos (solo letras)."
    fun email(value: String): String? = if (email.matches(value.trim())) null else "Escriba un correo válido."
    fun password(value: String): String? = if (value.length >= MIN_PASSWORD) null else "La contraseña debe tener al menos $MIN_PASSWORD caracteres."
    fun zone(id: Long?): String? = if (id != null) null else "Seleccione su zona."
}

data class RegisterState(
    val dni: String = "",
    val name: String = "",
    val lastname: String = "",
    val email: String = "",
    val password: String = "",
    val showPassword: Boolean = false,
    val zoneId: Long? = null,
    val zoneName: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    /** Cuando se intentó enviar con datos incompletos: se muestra qué falta debajo de cada campo. */
    val validate: Boolean = false,
) {
    fun errorOf(field: String): String? = if (!validate) null else when (field) {
        "dni" -> RegisterRules.dni(dni)
        "name" -> RegisterRules.name(name)
        "lastname" -> RegisterRules.lastname(lastname)
        "email" -> RegisterRules.email(email)
        "password" -> RegisterRules.password(password)
        "zone" -> RegisterRules.zone(zoneId)
        else -> null
    }

    /** Todos los datos están completos y bien escritos. */
    val valid: Boolean
        get() = listOf(
            RegisterRules.dni(dni), RegisterRules.name(name), RegisterRules.lastname(lastname), RegisterRules.email(email),
            RegisterRules.password(password), RegisterRules.zone(zoneId),
        ).all { it == null }
}

class RegisterViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(RegisterState())
    val state: StateFlow<RegisterState> = _state.asStateFlow()

    /** Se emite cuando el registro terminó y la sesión ya está abierta. */
    val done = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun onDni(value: String) = _state.update { it.copy(dni = value.filter(Char::isDigit).take(8), error = null) }
    fun onName(value: String) = _state.update { it.copy(name = value, error = null) }
    fun onLastname(value: String) = _state.update { it.copy(lastname = value, error = null) }
    fun onEmail(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onPassword(value: String) = _state.update { it.copy(password = value, error = null) }
    fun toggleShowPassword() = _state.update { it.copy(showPassword = !it.showPassword) }
    fun onZone(id: Long, name: String) = _state.update { it.copy(zoneId = id, zoneName = name, error = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        if (!s.valid) {
            _state.update { it.copy(validate = true, error = "Revise los datos marcados.") }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                container.citizens.register(
                    RegisterRequest(s.dni, s.name.trim(), s.lastname.trim(), s.email.trim(), s.password, s.zoneId!!),
                )
                _state.update { it.copy(loading = false) }
                done.emit(Unit)
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }
}

/**
 * «Registro de ciudadano»: el vecino crea su cuenta con su DNI, nombres, correo, una contraseña y la zona donde vive. La zona se
 * elige en otra pantalla ([onPickZone]) que devuelve su resultado en [savedState].
 */
@Composable
fun RegisterScreen(savedState: SavedStateHandle, onBack: () -> Unit, onPickZone: (Long?) -> Unit, onRegistered: () -> Unit) {
    val vm = appViewModel { RegisterViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    LaunchedEffect(Unit) { vm.done.collect { onRegistered() } }

    // La pantalla de elegir zona deja aquí su resultado.
    val pickedId by savedState.getStateFlow<Long?>(KEY_ZONE_ID, null).collectAsStateWithLifecycle()
    val pickedName by savedState.getStateFlow<String?>(KEY_ZONE_NAME, null).collectAsStateWithLifecycle()
    LaunchedEffect(pickedId, pickedName) {
        val id = pickedId
        val name = pickedName
        if (id != null && name != null) vm.onZone(id, name)
    }

    Column(Modifier.fillMaxSize().background(RsuColors.Bg)) {
        CitizenTopBar("Registro de ciudadano", onBack)

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = 22.dp)) {
            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(78.dp).clip(CircleShape).background(RsuColors.Surface), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.escudo_municipalidad), "Escudo de la municipalidad", Modifier.size(58.dp))
                }
                Spacer(Modifier.height(10.dp))
                T(stringResource(R.string.app_name), 25, FontWeight.ExtraBold, RsuColors.Brand700, lineHeight = 30)
                T("Juntos por una ciudad más limpia", 14, FontWeight.SemiBold, RsuColors.Muted, align = TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))

            FieldLabel("DNI")
            AuthField(
                s.dni, vm::onDni, "Ingrese su DNI", Icons.Rounded.Badge, KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                actions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }), enabled = !s.loading, isError = s.errorOf("dni") != null,
            )
            FieldError(s.errorOf("dni"))

            Spacer(Modifier.height(12.dp))
            FieldLabel("Nombres")
            AuthField(
                s.name, vm::onName, "Ingrese sus nombres", Icons.Rounded.Person, KeyboardOptions(imeAction = ImeAction.Next),
                actions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }), enabled = !s.loading, isError = s.errorOf("name") != null,
            )
            FieldError(s.errorOf("name"))

            Spacer(Modifier.height(12.dp))
            FieldLabel("Apellidos")
            AuthField(
                s.lastname, vm::onLastname, "Ingrese sus apellidos", Icons.Rounded.Person, KeyboardOptions(imeAction = ImeAction.Next),
                actions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }), enabled = !s.loading, isError = s.errorOf("lastname") != null,
            )
            FieldError(s.errorOf("lastname"))

            Spacer(Modifier.height(12.dp))
            FieldLabel("Correo electrónico")
            AuthField(
                s.email, vm::onEmail, "Ingrese su correo", Icons.Rounded.Mail, KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                actions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }), enabled = !s.loading, isError = s.errorOf("email") != null,
            )
            FieldError(s.errorOf("email"))

            Spacer(Modifier.height(12.dp))
            FieldLabel("Contraseña")
            AuthField(
                s.password, vm::onPassword, "Mínimo ${RegisterRules.MIN_PASSWORD} caracteres", Icons.Rounded.Lock,
                KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                actions = KeyboardActions(onDone = { focus.clearFocus() }), enabled = !s.loading, isError = s.errorOf("password") != null,
                secret = true, shown = s.showPassword, onToggleShown = vm::toggleShowPassword,
            )
            FieldError(s.errorOf("password"))

            Spacer(Modifier.height(12.dp))
            FieldLabel("Zona")
            PickerField(s.zoneName, "Seleccione su zona", Icons.Rounded.Place, onClick = { focus.clearFocus(); onPickZone(s.zoneId) }, isError = s.errorOf("zone") != null)
            FieldError(s.errorOf("zone"))
            T("Es la zona donde vive: de ella verá las programaciones y los recorridos del camión.", 12, FontWeight.Medium, RsuColors.Muted, lineHeight = 16, modifier = Modifier.padding(top = 4.dp))

            if (s.error != null) {
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.BadBg).padding(12.dp)) {
                    T(s.error!!, 13, FontWeight.SemiBold, RsuColors.BadDark, lineHeight = 18)
                }
            }

            Spacer(Modifier.height(20.dp))
            BigButton(
                text = if (s.loading) "Registrando…" else "Registrarse",
                onClick = { focus.clearFocus(); vm.submit() },
                style = if (s.loading) ButtonStyle.Off else ButtonStyle.Brand,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                T("¿Ya tiene una cuenta? ", 13, FontWeight.Medium, RsuColors.Muted)
                T("Ingresar", 13, FontWeight.ExtraBold, RsuColors.Brand700, modifier = Modifier.clickableNoRipple(onBack))
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

const val KEY_ZONE_ID = "picked_zone_id"
const val KEY_ZONE_NAME = "picked_zone_name"

@Composable
private fun FieldError(message: String?) {
    if (message != null) T(message, 12, FontWeight.SemiBold, RsuColors.Bad, modifier = Modifier.padding(start = 4.dp, top = 4.dp), lineHeight = 16)
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = this.then(
    Modifier.clickable(interactionSource = null, indication = null, onClick = onClick),
)
