package pe.gob.rsu.conductor.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.gob.rsu.conductor.R
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.RsuColors

@Composable
fun LoginScreen(onLoggedIn: (Account) -> Unit, onRegister: () -> Unit) {
    val vm = appViewModel { LoginViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    LaunchedEffect(Unit) { vm.done.collect { onLoggedIn(it) } }

    Box(Modifier.fillMaxSize().background(RsuColors.Surface)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
            // Cabecera: foto del edificio municipal con degradado azul y el logo de la municipalidad.
            Box(Modifier.fillMaxWidth().height(396.dp)) {
                Image(painterResource(R.drawable.edificio_municipal), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(RsuColors.Navy.copy(alpha = 0.66f), RsuColors.Navy.copy(alpha = 0.9f), RsuColors.Navy)),
                    ),
                )
                Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.shadow(16.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(Color.White)
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    ) {
                        Image(painterResource(R.drawable.logo_municipalidad), "Municipalidad Distrital de José Leonardo Ortiz", Modifier.width(232.dp), contentScale = ContentScale.FillWidth)
                    }
                    Spacer(Modifier.height(18.dp))
                    StatusChip(stringResource(R.string.app_name).uppercase(), Tone.OnDark, Icons.Rounded.LocalShipping)
                    Spacer(Modifier.height(12.dp))
                    T("Recolección de residuos", 25, FontWeight.ExtraBold, Color.White, lineHeight = 30)
                    T("Sistema de Gestión de Residuos Sólidos", 13, FontWeight.SemiBold, Color.White.copy(alpha = 0.78f))
                }
            }

            // Hoja blanca con el formulario.
            Column(
                Modifier.offset(y = (-54).dp).fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(RsuColors.Surface)
                    .padding(start = 24.dp, end = 24.dp, top = 28.dp).navigationBarsPadding(),
            ) {
                T("Bienvenido", 26, FontWeight.ExtraBold, lineHeight = 32)
                Spacer(Modifier.height(4.dp))
                T("Ingrese con su correo y su contraseña: la cuenta del personal que le entregó la municipalidad o la de vecino.", 14, FontWeight.Medium, RsuColors.Muted, lineHeight = 21)
                Spacer(Modifier.height(20.dp))

                T("Correo electrónico", 12, FontWeight.ExtraBold, RsuColors.Text)
                Spacer(Modifier.height(6.dp))
                Field(
                    value = state.email, onChange = vm::onEmail, placeholder = "nombre@correo.com", icon = Icons.Rounded.Mail,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    actions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                    enabled = !state.loading,
                )
                Spacer(Modifier.height(14.dp))
                T("Contraseña", 12, FontWeight.ExtraBold, RsuColors.Text)
                Spacer(Modifier.height(6.dp))
                Field(
                    value = state.password, onChange = vm::onPassword, placeholder = "Ingrese su contraseña", icon = Icons.Rounded.Lock,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    actions = KeyboardActions(onDone = { focus.clearFocus(); vm.submit() }),
                    enabled = !state.loading, secret = !state.showPassword,
                    trailing = {
                        IconButton(onClick = vm::toggleShowPassword) {
                            Icon(if (state.showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Mostrar contraseña", tint = RsuColors.Soft)
                        }
                    },
                )

                if (state.error != null) {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.BadBg).padding(12.dp)) {
                        T(state.error!!, 13, FontWeight.SemiBold, RsuColors.BadDark, lineHeight = 18)
                    }
                }

                Spacer(Modifier.height(20.dp))
                BigButton(
                    text = if (state.loading) "Ingresando…" else "Ingresar",
                    onClick = { focus.clearFocus(); vm.submit() },
                    style = if (state.loading) ButtonStyle.Off else ButtonStyle.Brand,
                )
                Spacer(Modifier.height(18.dp))
                // Los vecinos se registran solos: el personal recibe su cuenta de la municipalidad.
                T(
                    "¿Vive en el distrito y todavía no tiene cuenta?", 13, FontWeight.SemiBold, RsuColors.Muted,
                    modifier = Modifier.fillMaxWidth(), align = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                BigButton("Crear cuenta de ciudadano", onClick = onRegister, style = ButtonStyle.Ghost, icon = Icons.Rounded.PersonAdd, height = 50.dp, textSize = 14)
                Spacer(Modifier.height(14.dp))
                T(
                    "¿Es parte del personal y no puede ingresar? Consulte con su supervisor.", 12, FontWeight.SemiBold, RsuColors.Muted,
                    modifier = Modifier.fillMaxWidth(), align = TextAlign.Center,
                )
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    keyboard: KeyboardOptions,
    actions: KeyboardActions,
    enabled: Boolean,
    secret: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        placeholder = { T(placeholder, 15, FontWeight.Medium, RsuColors.Soft) },
        leadingIcon = { Icon(icon, null, tint = RsuColors.Brand) },
        trailingIcon = trailing,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboard,
        keyboardActions = actions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = RsuColors.Brand, unfocusedBorderColor = RsuColors.FieldLine,
            focusedContainerColor = RsuColors.Surface, unfocusedContainerColor = RsuColors.Field,
            disabledContainerColor = RsuColors.Field, disabledBorderColor = RsuColors.FieldLine,
            focusedTextColor = RsuColors.Ink, unfocusedTextColor = RsuColors.Ink, disabledTextColor = RsuColors.Muted,
            cursorColor = RsuColors.Brand,
        ),
    )
}
