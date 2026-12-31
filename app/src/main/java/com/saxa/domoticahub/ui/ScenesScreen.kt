package com.saxa.domoticahub.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saxa.domoticahub.data.DeviceType
import com.saxa.domoticahub.data.Scene
import com.saxa.domoticahub.data.SceneAction
import kotlin.math.roundToInt

private val sceneIcons = listOf("auto", "game", "night", "off", "movie", "sun")

private fun sceneIcon(key: String) = when (key) {
    "game" -> Icons.Rounded.SportsEsports
    "night" -> Icons.Rounded.Bedtime
    "off" -> Icons.Rounded.PowerSettingsNew
    "movie" -> Icons.Rounded.Movie
    "sun" -> Icons.Rounded.WbSunny
    else -> Icons.Rounded.AutoAwesome
}

private fun sceneIconName(key: String) = when (key) {
    "game" -> "Juego"
    "night" -> "Noche"
    "off" -> "Apagar"
    "movie" -> "Cine"
    "sun" -> "Día"
    else -> "Genérico"
}

@Composable
fun ScenesScreen(state: HomeState, viewModel: HubViewModel) {
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Scene?>(null) }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("Escenas", "Varias acciones con un solo toque") }
        items(state.scenes, key = { it.id }) { scene ->
            val count = state.actions.count { it.sceneId == scene.id }
            GlassCard(Modifier.fillMaxWidth(), accent = Violet, onClick = { viewModel.runScene(scene) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(sceneIcon(scene.icon), contentDescription = null, tint = Neon, modifier = Modifier.size(32.dp))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(scene.name, fontWeight = FontWeight.Bold)
                        Text(if (scene.allOff) "Apaga todo" else "$count acciones", color = TextMuted)
                    }
                    IconButton(onClick = { deleting = scene }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Eliminar ${scene.name}", tint = TextMuted)
                    }
                }
            }
        }
        item {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Text(" Crear escena")
            }
        }
    }

    if (creating) SceneEditor(state, viewModel) { creating = false }

    deleting?.let { scene ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Eliminar ${scene.name}?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteScene(scene)
                    deleting = null
                }) { Text("Eliminar", color = Fuchsia) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun SceneEditor(state: HomeState, viewModel: HubViewModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("auto") }
    val selected = remember { mutableStateMapOf<String, SceneAction>() }
    val devices = state.devices.filter { it.type != DeviceType.SENSOR }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Nueva escena") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Field(name, "Nombre") { name = it } }
                item { ChipRow(sceneIcons, icon, ::sceneIconName) { icon = it } }
                items(devices, key = { it.id }) { device ->
                    val action = selected[device.id]
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = action != null,
                                onCheckedChange = { checked ->
                                    if (checked) selected[device.id] = SceneAction(0, device.id, turnOn = true)
                                    else selected.remove(device.id)
                                }
                            )
                            Text(device.name, Modifier.weight(1f))
                            if (action != null) {
                                Switch(
                                    checked = action.turnOn,
                                    onCheckedChange = { selected[device.id] = action.copy(turnOn = it) }
                                )
                            }
                        }
                        if (action != null && action.turnOn && device.type.isLight) {
                            val brightness = action.brightness ?: 100
                            Text("Brillo $brightness%", color = TextMuted)
                            Slider(
                                value = brightness.toFloat(),
                                onValueChange = { selected[device.id] = action.copy(brightness = it.roundToInt()) },
                                valueRange = 1f..100f
                            )
                            Swatches(action.color) {
                                // Volver a tocar el color lo quita.
                                selected[device.id] = action.copy(color = if (action.color == it) null else it)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && selected.isNotEmpty(),
                onClick = {
                    viewModel.createScene(name, icon, selected.values.toList())
                    onClose()
                }
            ) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } }
    )
}
