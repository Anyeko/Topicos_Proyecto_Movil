package pe.gob.rsu.conductor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import pe.gob.rsu.conductor.ui.theme.RsuColors

/** Un campo de texto con el estilo de los formularios de la app: icono a la izquierda y, si es una contraseña, el ojo para verla u ocultarla. */
@Composable
fun AuthField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    icon: ImageVector,
    keyboard: KeyboardOptions,
    modifier: Modifier = Modifier,
    actions: KeyboardActions = KeyboardActions.Default,
    enabled: Boolean = true,
    isError: Boolean = false,
    /** Es una contraseña: se muestra con puntos y con el botón del ojo. */
    secret: Boolean = false,
    shown: Boolean = false,
    onToggleShown: () -> Unit = {},
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        isError = isError,
        shape = RoundedCornerShape(16.dp),
        placeholder = { T(placeholder, 15, FontWeight.Medium, RsuColors.Soft) },
        leadingIcon = { Icon(icon, null, tint = RsuColors.Brand) },
        trailingIcon = if (secret) {
            {
                IconButton(onClick = onToggleShown) {
                    Icon(if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (shown) "Ocultar contraseña" else "Mostrar contraseña", tint = RsuColors.Soft)
                }
            }
        } else {
            null
        },
        visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboard,
        keyboardActions = actions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = RsuColors.Brand, unfocusedBorderColor = RsuColors.FieldLine,
            errorBorderColor = RsuColors.Bad,
            focusedContainerColor = RsuColors.Surface, unfocusedContainerColor = RsuColors.Field,
            errorContainerColor = RsuColors.Field,
            disabledContainerColor = RsuColors.Field, disabledBorderColor = RsuColors.FieldLine,
            focusedTextColor = RsuColors.Ink, unfocusedTextColor = RsuColors.Ink, disabledTextColor = RsuColors.Muted,
            cursorColor = RsuColors.Brand,
        ),
    )
}

/** Un campo que no se escribe sino que se toca para elegir algo (la zona): muestra el valor o el texto de ayuda y una flecha. */
@Composable
fun PickerField(
    value: String?,
    placeholder: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(RsuColors.Field)
            .border(1.dp, if (isError) RsuColors.Bad else RsuColors.FieldLine, shape).clickable(onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(24.dp))
        T(value ?: placeholder, 15, FontWeight.Medium, if (value != null) RsuColors.Ink else RsuColors.Soft, modifier = Modifier.weight(1f), maxLines = 1)
        Icon(Icons.Rounded.KeyboardArrowDown, null, tint = RsuColors.Brand)
    }
}

/** El nombre de un campo encima de él. */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(bottom = 6.dp)) { T(text, 12, FontWeight.ExtraBold, RsuColors.Text) }
}
