package com.saxa.domoticahub.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saxa.domoticahub.control.DeviceCommand
import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.DeviceType
import com.saxa.domoticahub.data.Ecosystem
import com.saxa.domoticahub.data.HomeRoom
import com.saxa.domoticahub.net.TuyaMapping
import kotlin.math.roundToInt

@Composable
fun DeviceSheet(device: Device, rooms: List<HomeRoom>, viewModel: HubViewModel, onClose: () -> Unit) {
    var name by remember(device.id) { mutableStateOf(device.name) }
    var address by remember(device.id) { mutableStateOf(device.address) }
    var roomId by remember(device.id) { mutableStateOf(device.roomId) }
    var confirmDelete by remember(device.id) { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(device.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${device.ecosystem.label} · ${device.type.label}", color = TextMuted)
                }
                IconButton(onClick = { viewModel.toggleFavorite(device) }) {
                    Icon(
                        if (device.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = "Favorito",
                        tint = Fuchsia
                    )
                }
                if (device.type != DeviceType.SENSOR) {
                    Switch(checked = device.isOn, onCheckedChange = { viewModel.send(device, DeviceCommand.Power(it)) })
                }
            }

            if (device.type.isLight) {
                // El comando se envía al soltar el dedo para no saturar la red.
                var brightness by remember(device.id, device.brightness) { mutableFloatStateOf(device.brightness.toFloat()) }
                Text("Brillo ${brightness.roundToInt()}%")
                Slider(
                    value = brightness,
                    onValueChange = { brightness = it },
                    onValueChangeFinished = {
                        viewModel.send(device, DeviceCommand.Brightness(brightness.roundToInt()))
                    },
                    valueRange = 1f..100f
                )

                Text("Color RGB")
                Swatches(if (device.colorMode) device.color else null) {
                    viewModel.send(device, DeviceCommand.Color(it))
                }
                var hue by remember(device.id, device.color) {
                    mutableFloatStateOf(TuyaMapping.rgbToHsv(device.color).first)
                }
                Text("Tono personalizado", color = rgbColor(TuyaMapping.hsvToRgb(hue, 1f, 1f)))
                Slider(
                    value = hue,
                    onValueChange = { hue = it },
                    onValueChangeFinished = {
                        viewModel.send(device, DeviceCommand.Color(TuyaMapping.hsvToRgb(hue, 1f, 1f)))
                    },
                    valueRange = 0f..359f
                )

                var kelvin by remember(device.id, device.colorTemp) { mutableFloatStateOf(device.colorTemp.toFloat()) }
                Text("Blanco ${kelvin.roundToInt()} K")
                Slider(
                    value = kelvin,
                    onValueChange = { kelvin = it },
                    onValueChangeFinished = { viewModel.send(device, DeviceCommand.WhiteTemp(kelvin.roundToInt())) },
                    valueRange = 2200f..6500f
                )
            }

            Field(name, "Nombre") { name = it }
            if (device.ecosystem != Ecosystem.DEMO) {
                val label = when (device.ecosystem) {
                    Ecosystem.TUYA -> "Device ID"
                    Ecosystem.HTTP -> "URL principal"
                    Ecosystem.MQTT -> "Broker (host:puerto)"
                    else -> "Dirección IP"
                }
                Field(address, label) { address = it }
            }
            RoomPicker(rooms, roomId) { roomId = it }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = {
                    if (confirmDelete) {
                        viewModel.delete(device)
                        onClose()
                    } else {
                        confirmDelete = true
                    }
                }) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = Fuchsia)
                    Text(if (confirmDelete) " Pulsa otra vez" else " Eliminar", color = Fuchsia)
                }
                Button(onClick = {
                    viewModel.edit(device, name, address, roomId)
                    onClose()
                }) { Text("Guardar") }
            }
        }
    }
}
