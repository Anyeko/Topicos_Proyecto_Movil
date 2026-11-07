package pe.gob.rsu.conductor.ui.tour

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.gob.rsu.conductor.data.model.IncidentType
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Photos
import java.io.File
import java.util.UUID

/** El icono de cada tipo de incidencia. */
internal fun IncidentType.icon(): ImageVector = when (this) {
    IncidentType.BLOCKED_ROAD -> Icons.Rounded.Block
    IncidentType.VEHICLE_FAILURE -> Icons.Rounded.Build
    IncidentType.WASTE_PILED -> Icons.Rounded.Delete
    IncidentType.ACCIDENT -> Icons.Rounded.Warning
    IncidentType.OTHER -> Icons.Rounded.MoreHoriz
}

/** Tope de la nota (el servidor también lo exige). */
const val INCIDENT_NOTE_MAX = 300

/**
 * Hoja para reportar una incidencia del recorrido: qué pasó, una nota opcional y una foto opcional. Se envía con la ubicación actual.
 * El identificador del reporte se crea al abrir la hoja: si el envío falla (sin conexión) y se reintenta, el servidor no lo duplica.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncidentSheet(
    sending: Boolean,
    error: String?,
    hasLocation: Boolean,
    onDismiss: () -> Unit,
    onSend: (type: IncidentType, note: String, photo: ByteArray?, clientUuid: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clientUuid = rememberSaveable { UUID.randomUUID().toString() }
    var type by rememberSaveable { mutableStateOf<IncidentType?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var photoError by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Pair<Uri, File>?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val target = pending
        pending = null
        if (taken && target != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { Photos.compress(target.second).also { target.second.delete() } }
                photo = bytes
                photoError = if (bytes == null) "No se pudo leer la foto. Tómela de nuevo." else null
            }
        } else {
            target?.second?.delete()
        }
    }

    fun takePhoto() {
        val target = Photos.newCaptureTarget(context)
        pending = target
        camera.launch(target.first)
    }

    val preview = remember(photo) {
        photo?.let { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!sending) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = RsuColors.Surface,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        ) {
            T("Reportar incidencia", 20, FontWeight.ExtraBold, lineHeight = 26)
            Spacer(Modifier.height(2.dp))
            T(
                if (hasLocation) "Se envía con su ubicación actual para que la municipalidad sepa dónde ocurrió."
                else "Todavía no hay ubicación del GPS: se enviará sin el lugar.",
                13, FontWeight.Medium, if (hasLocation) RsuColors.Muted else RsuColors.WarnDark, lineHeight = 18,
            )

            Spacer(Modifier.height(16.dp))
            T("¿QUÉ PASÓ?", 11, FontWeight.ExtraBold, RsuColors.Soft, letterSpacing = 1f)
            Spacer(Modifier.height(8.dp))
            IncidentType.entries.chunked(2).forEach { rowTypes ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowTypes.forEach { option ->
                        TypeChip(option, selected = option == type, enabled = !sending, modifier = Modifier.weight(1f)) { type = option }
                    }
                    if (rowTypes.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= INCIDENT_NOTE_MAX) note = it },
                modifier = Modifier.fillMaxWidth(),
                enabled = !sending,
                label = { Text14("Nota (opcional)") },
                supportingText = { T("${note.length}/$INCIDENT_NOTE_MAX", 11, FontWeight.SemiBold, RsuColors.Soft) },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = RsuColors.Brand, unfocusedBorderColor = RsuColors.FieldLine,
                    focusedContainerColor = RsuColors.Surface, unfocusedContainerColor = RsuColors.Field,
                    focusedTextColor = RsuColors.Ink, unfocusedTextColor = RsuColors.Ink, cursorColor = RsuColors.Brand,
                    focusedLabelColor = RsuColors.Brand, unfocusedLabelColor = RsuColors.Muted,
                ),
            )

            Spacer(Modifier.height(8.dp))
            val shot = preview
            if (shot == null) {
                BigButton(
                    "Tomar foto (opcional)", onClick = { takePhoto() }, style = if (sending) ButtonStyle.Off else ButtonStyle.Ghost,
                    icon = Icons.Rounded.CameraAlt, height = 50.dp, textSize = 14,
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RsuColors.Field).border(1.dp, RsuColors.FieldLine, RoundedCornerShape(16.dp)).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(shot, "Foto de la incidencia", Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f)) {
                        T("Foto lista", 14, FontWeight.ExtraBold)
                        T("${(photo?.size ?: 0) / 1024} KB", 12, FontWeight.SemiBold, RsuColors.Muted)
                    }
                    if (!sending) {
                        T("Cambiar", 13, FontWeight.ExtraBold, RsuColors.Brand, modifier = Modifier.clickable { takePhoto() }.padding(6.dp))
                        T("Quitar", 13, FontWeight.ExtraBold, RsuColors.BadDark, modifier = Modifier.clickable { photo = null }.padding(6.dp))
                    }
                }
            }
            if (photoError != null) {
                Spacer(Modifier.height(6.dp))
                T(photoError.orEmpty(), 12, FontWeight.SemiBold, RsuColors.BadDark)
            }

            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.BadBg).border(BorderStroke(1.dp, RsuColors.BadLine), RoundedCornerShape(14.dp)).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Warning, null, tint = RsuColors.BadDark, modifier = Modifier.size(18.dp))
                    T(error, 13, FontWeight.SemiBold, RsuColors.BadDark, lineHeight = 18)
                }
            }

            Spacer(Modifier.height(16.dp))
            val ready = type != null && !sending
            BigButton(
                if (sending) "Enviando…" else if (error != null) "Reintentar envío" else "Enviar incidencia",
                onClick = { type?.let { onSend(it, note, photo, clientUuid) } },
                style = if (ready) ButtonStyle.Brand else ButtonStyle.Off, icon = Icons.AutoMirrored.Rounded.Send, height = 54.dp, textSize = 15,
            )
            if (type == null) {
                Spacer(Modifier.height(8.dp))
                T("Elija qué pasó para poder enviarla.", 12, FontWeight.Medium, RsuColors.Muted)
            }
        }
    }
}

@Composable
private fun TypeChip(type: IncidentType, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.clip(shape)
            .background(if (selected) RsuColors.Brand50 else RsuColors.Field)
            .border(if (selected) 2.dp else 1.dp, if (selected) RsuColors.Brand else RsuColors.FieldLine, shape)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(if (selected) RsuColors.Brand else RsuColors.Gray), contentAlignment = Alignment.Center) {
            Icon(type.icon(), null, tint = if (selected) androidx.compose.ui.graphics.Color.White else RsuColors.Muted, modifier = Modifier.size(16.dp))
        }
        T(type.label, 13, FontWeight.ExtraBold, if (selected) RsuColors.Brand700 else RsuColors.Text, lineHeight = 16)
    }
}

@Composable
private fun Text14(text: String) = T(text, 13, FontWeight.SemiBold, RsuColors.Muted)
