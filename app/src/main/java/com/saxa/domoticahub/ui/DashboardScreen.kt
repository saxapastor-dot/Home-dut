package com.saxa.domoticahub.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.DeviceType
import java.time.LocalTime
import java.util.Locale

private const val ALL = -1L
private const val FAVORITES = -2L

private fun greeting(hour: Int) = when (hour) {
    in 6..13 -> "Buenos días"
    in 14..20 -> "Buenas tardes"
    else -> "Buenas noches"
}

private fun summary(devices: List<Device>): String {
    val lights = devices.count { it.type.isLight && it.isOn }
    val text = if (lights == 1) "1 luz encendida" else "$lights luces encendidas"
    val temps = devices.mapNotNull { if (it.type == DeviceType.SENSOR) it.temperature else null }
    return if (temps.isEmpty()) text
    else text + " · " + String.format(Locale.US, "%.1f °C", temps.average())
}

@Composable
fun DashboardScreen(state: HomeState, viewModel: HubViewModel) {
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }

    // Si se borra la habitación seleccionada se vuelve a "Todas".
    val filters = listOf(ALL) + state.rooms.map { it.id } + FAVORITES
    val current = if (filter in filters) filter else ALL
    val visible = state.devices.filter {
        when (current) {
            ALL -> true
            FAVORITES -> it.favorite
            else -> it.roomId == current
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ScreenTitle(greeting(LocalTime.now().hour), summary(state.devices))
                    }
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar estados")
                    }
                }
                ChipRow(filters, current, { id ->
                    when (id) {
                        ALL -> "Todas"
                        FAVORITES -> "Favoritos"
                        else -> state.rooms.firstOrNull { it.id == id }?.name.orEmpty()
                    }
                }) { filter = it }
            }
        }
        if (visible.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("No hay dispositivos aquí todavía.", color = TextMuted, modifier = Modifier.padding(24.dp))
            }
        }
        items(visible, key = { it.id }) { device ->
            DeviceCard(
                device = device,
                onClick = {
                    if (device.type == DeviceType.SENSOR) openId = device.id else viewModel.toggle(device)
                },
                onSettings = { openId = device.id }
            )
        }
    }

    state.devices.firstOrNull { it.id == openId }?.let { device ->
        DeviceSheet(device, state.rooms, viewModel) { openId = null }
    }
}

@Composable
private fun DeviceCard(device: Device, onClick: () -> Unit, onSettings: () -> Unit) {
    val active = device.isOn && device.type != DeviceType.SENSOR
    val accent = when {
        !active -> null
        device.type.isLight && device.colorMode -> rgbColor(device.color)
        device.type == DeviceType.TV -> Fuchsia
        else -> Neon
    }
    GlassCard(Modifier.fillMaxWidth(), accent = accent, onClick = onClick, onLongClick = onSettings) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(device.type.icon(), contentDescription = null, tint = accent ?: TextMuted, modifier = Modifier.size(32.dp))
            Spacer(Modifier.weight(1f))
            if (device.favorite) {
                Icon(Icons.Rounded.Star, contentDescription = "Favorito", tint = Fuchsia, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Rounded.Tune, contentDescription = "Ajustes de ${device.name}", tint = TextMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(device.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(device.ecosystem.label, style = MaterialTheme.typography.labelSmall, color = Violet)
        val status = when {
            !device.online -> "Sin conexión"
            device.type == DeviceType.SENSOR ->
                device.temperature?.let { String.format(Locale.US, "%.1f °C", it) } ?: "Sin lectura"
            device.type == DeviceType.BUTTON -> "Pulsar"
            !device.isOn -> "Apagado"
            device.type.isLight -> "Encendido · ${device.brightness}%"
            else -> "Encendido"
        }
        Text(status, color = if (!device.online) Fuchsia else accent ?: TextMuted)
    }
}
