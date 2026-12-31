package com.saxa.domoticahub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.saxa.domoticahub.data.DeviceType
import com.saxa.domoticahub.data.HomeRoom

private val cardShape = RoundedCornerShape(22.dp)

fun rgbColor(rgb: Int) = Color(0xFF000000 or rgb.toLong())

/** Tarjeta translúcida con borde fino; con [accent] brilla en ese color. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val fill = Brush.linearGradient(
        if (accent != null) listOf(accent.copy(alpha = 0.24f), Violet.copy(alpha = 0.10f))
        else listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.02f))
    )
    var m = modifier
        .clip(cardShape)
        .background(fill)
        .border(1.dp, accent?.copy(alpha = 0.65f) ?: Color.White.copy(alpha = 0.10f), cardShape)
    if (onClick != null) m = m.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    Column(m.padding(14.dp), content = content)
}

@Composable
fun ScreenTitle(text: String, subtitle: String? = null) {
    Column {
        Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = TextMuted)
    }
}

fun DeviceType.icon() = when (this) {
    DeviceType.LIGHT -> Icons.Rounded.Lightbulb
    DeviceType.STRIP -> Icons.Rounded.LinearScale
    DeviceType.PLUG -> Icons.Rounded.Power
    DeviceType.TV -> Icons.Rounded.Tv
    DeviceType.SENSOR -> Icons.Rounded.Thermostat
    DeviceType.BUTTON -> Icons.Rounded.SmartButton
}

@Composable
fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label(option)) }
            )
        }
    }
}

@Composable
fun RoomPicker(rooms: List<HomeRoom>, selected: Long?, onSelect: (Long?) -> Unit) {
    val options = listOf<Long?>(null) + rooms.map { it.id }
    ChipRow(options, selected, { id -> rooms.firstOrNull { it.id == id }?.name ?: "Sin habitación" }, onSelect)
}

@Composable
fun Field(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier.fillMaxWidth()
    )
}

val swatches = listOf(0xFF2E93, 0x00FF88, 0x8A2BE2, 0x2979FF, 0x00E5FF, 0xFFD600, 0xFF6D00, 0xFF1744)

@Composable
fun Swatches(selected: Int?, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        swatches.forEach { rgb ->
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(rgbColor(rgb))
                    .border(if (rgb == selected) 3.dp else 0.dp, if (rgb == selected) Color.White else Color.Transparent, CircleShape)
                    .clickable { onSelect(rgb) }
            )
        }
    }
}
