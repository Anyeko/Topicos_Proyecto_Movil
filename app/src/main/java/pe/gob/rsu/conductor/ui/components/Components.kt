package pe.gob.rsu.conductor.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import pe.gob.rsu.conductor.data.model.CrewMember
import pe.gob.rsu.conductor.ui.theme.Jakarta
import pe.gob.rsu.conductor.ui.theme.RsuColors

val LocalSnackbar = compositionLocalOf<SnackbarHostState> { error("Sin SnackbarHostState") }

/** Texto con la tipografía de la app; el tamaño va en sp. */
@Composable
fun T(
    text: String,
    size: Int = 14,
    weight: FontWeight = FontWeight.Medium,
    color: Color = RsuColors.Ink,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    lineHeight: Int? = null,
    letterSpacing: Float? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = size.sp,
        fontWeight = weight,
        fontFamily = Jakarta,
        textAlign = align,
        maxLines = maxLines,
        overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        lineHeight = (lineHeight ?: (size * 1.35f).toInt()).sp,
        letterSpacing = (letterSpacing ?: 0f).sp,
    )
}

/** Igual que [T], pero acepta texto con partes en negrita (AnnotatedString). */
@Composable
fun T(
    text: AnnotatedString,
    size: Int = 14,
    weight: FontWeight = FontWeight.Medium,
    color: Color = RsuColors.Ink,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
    lineHeight: Int? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = size.sp,
        fontWeight = weight,
        fontFamily = Jakarta,
        textAlign = align,
        lineHeight = (lineHeight ?: (size * 1.35f).toInt()).sp,
    )
}

/** Color de avatar estable para un integrante de la cuadrilla: es el mismo en todas las pantallas. */
@Composable
fun crewColor(m: CrewMember): Color = when {
    m.you -> RsuColors.Brand
    m.isDriver -> RsuColors.BrandDeep
    m.id % 2L == 0L -> RsuColors.Teal
    else -> RsuColors.Violet
}

/** Cabecera azul con degradado y círculos decorativos (como en el diseño). */
@Composable
fun GradientHeader(modifier: Modifier = Modifier, bottomRadius: Dp = 30.dp, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(bottomStart = bottomRadius, bottomEnd = bottomRadius))
            .background(
                Brush.linearGradient(
                    listOf(RsuColors.Navy, RsuColors.BrandDeep, RsuColors.Brand),
                    start = Offset(0f, 0f), end = Offset(900f, 1300f),
                ),
            )
            .drawBehind {
                drawCircle(Color.White.copy(alpha = 0.07f), radius = 110.dp.toPx(), center = Offset(size.width - 6.dp.toPx(), 4.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.05f), radius = 90.dp.toPx(), center = Offset(16.dp.toPx(), size.height))
            },
        content = content,
    )
}

enum class Tone { Ok, Warn, Brand, Bad, Gray, OnDark }

@Composable
fun StatusChip(text: String, tone: Tone, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    val (bg, fg) = when (tone) {
        Tone.Ok -> RsuColors.OkBg to RsuColors.OkDark
        Tone.Warn -> RsuColors.WarnBg to RsuColors.WarnDark
        Tone.Brand -> RsuColors.Brand50 to RsuColors.Brand700
        Tone.Bad -> RsuColors.BadBg to RsuColors.BadDark
        Tone.Gray -> RsuColors.Gray to RsuColors.Muted
        Tone.OnDark -> Color.White.copy(alpha = 0.16f) to Color.White
    }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(13.dp))
        T(text, 12, FontWeight.Bold, fg, lineHeight = 14)
    }
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

enum class Badge { Ok, Wait }

@Composable
fun Avatar(initials: String, color: Color, size: Dp = 40.dp, badge: Badge? = null) {
    Box(Modifier.size(size)) {
        Box(Modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            T(initials, (size.value * 0.36f).toInt(), FontWeight.ExtraBold, Color.White)
        }
        if (badge != null) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(17.dp).clip(CircleShape).background(Color.White).padding(2.dp)
                    .clip(CircleShape).background(if (badge == Badge.Ok) RsuColors.Ok else RsuColors.Warn),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (badge == Badge.Ok) Icons.Rounded.Check else Icons.Rounded.Schedule,
                    null, tint = Color.White, modifier = Modifier.size(9.dp),
                )
            }
        }
    }
}

/** Tarjeta blanca con borde suave y sombra. */
@Composable
fun AppCard(modifier: Modifier = Modifier, radius: Dp = 22.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier.shadow(4.dp, shape, ambientColor = Color(0x1A0B2A4A), spotColor = Color(0x1A0B2A4A))
            .clip(shape).background(RsuColors.Surface).border(1.dp, RsuColors.Line, shape),
        content = content,
    )
}

enum class ButtonStyle { Brand, Go, Stop, Ghost, DangerOutline, Off }

@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Brand,
    icon: ImageVector? = null,
    height: Dp = 56.dp,
    textSize: Int = 16,
) {
    val shape = RoundedCornerShape(18.dp)
    val enabled = style != ButtonStyle.Off
    val (brush, fg) = when (style) {
        ButtonStyle.Brand -> Brush.linearGradient(listOf(RsuColors.Brand, RsuColors.BrandDeep)) to Color.White
        ButtonStyle.Go -> Brush.linearGradient(listOf(RsuColors.Ok, RsuColors.OkDeep)) to Color.White
        ButtonStyle.Stop -> Brush.linearGradient(listOf(RsuColors.Bad, RsuColors.BadDeep)) to Color.White
        ButtonStyle.Ghost -> Brush.linearGradient(listOf(RsuColors.Surface, RsuColors.Surface)) to RsuColors.Brand700
        ButtonStyle.DangerOutline -> Brush.linearGradient(listOf(RsuColors.Surface, RsuColors.Surface)) to RsuColors.BadDark
        ButtonStyle.Off -> Brush.linearGradient(listOf(RsuColors.Disabled, RsuColors.Disabled)) to RsuColors.Soft
    }
    val glow = when (style) {
        ButtonStyle.Brand -> RsuColors.Brand
        ButtonStyle.Go -> RsuColors.Ok
        ButtonStyle.Stop -> RsuColors.Bad
        else -> Color.Transparent
    }
    var base = modifier.fillMaxWidth().height(height)
    if (glow != Color.Transparent) base = base.shadow(10.dp, shape, ambientColor = glow.copy(alpha = 0.35f), spotColor = glow.copy(alpha = 0.35f))
    base = base.clip(shape).background(brush)
    if (style == ButtonStyle.Ghost) base = base.border(BorderStroke(1.5.dp, RsuColors.FieldLine), shape)
    if (style == ButtonStyle.DangerOutline) base = base.border(BorderStroke(1.5.dp, RsuColors.BadLine), shape)
    Row(
        base.clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Box(Modifier.size(10.dp))
        }
        T(text, textSize, FontWeight.ExtraBold, fg)
    }
}

/** Mosaico gris con icono, etiqueta y valor (zona, vehículo, turno...). */
@Composable
fun InfoTile(icon: ImageVector, value: String, modifier: Modifier = Modifier, label: String? = null, sub: String? = null) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(RsuColors.Bg).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(20.dp))
        Column {
            if (label != null) T(label, 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
            T(value, 14, FontWeight.ExtraBold, lineHeight = 19)
            if (sub != null) T(sub, 11, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 14)
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    T(text, 11, FontWeight.ExtraBold, RsuColors.Soft, modifier = modifier, letterSpacing = 1f)
}

/** Cuadro de diálogo centrado con esquinas amplias (diálogos de confirmación). */
@Composable
fun CardDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 30.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(RsuColors.Surface)
                .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/** Círculo grande con un icono central (el de «¡Todo el personal ha asistido!»). */
@Composable
fun BigIcon(icon: ImageVector, color: Color, soft: Color) {
    Box(Modifier.size(92.dp).clip(CircleShape).background(soft), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(66.dp).shadow(10.dp, CircleShape, ambientColor = color.copy(alpha = 0.4f), spotColor = color.copy(alpha = 0.4f))
                .clip(CircleShape).background(color),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, message: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
            Box(Modifier.size(68.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(RsuColors.Surface), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(34.dp))
            }
        }
        T(title, 18, FontWeight.ExtraBold, align = TextAlign.Center)
        T(message, 14, FontWeight.Medium, RsuColors.Muted, align = TextAlign.Center, lineHeight = 21)
    }
}

/** Sube el contenido sobre lo anterior (tarjetas que montan sobre la cabecera) y descuenta ese alto del diseño. */
fun Modifier.pullUp(amount: Dp): Modifier = this.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val overlap = amount.roundToPx()
    layout(placeable.width, (placeable.height - overlap).coerceAtLeast(0)) { placeable.placeRelative(0, -overlap) }
}
