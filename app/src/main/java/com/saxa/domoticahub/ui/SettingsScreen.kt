package com.saxa.domoticahub.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saxa.domoticahub.data.HomeRoom

@Composable
fun SettingsScreen(state: HomeState, viewModel: HubViewModel) {
    var newRoom by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<HomeRoom?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.export(uri, password) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.import(uri, password) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenTitle("Ajustes")

        GlassCard(Modifier.fillMaxWidth()) {
            Text("Habitaciones", fontWeight = FontWeight.Bold)
            state.rooms.forEach { room ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(room.name, Modifier.weight(1f))
                    IconButton(onClick = { renaming = room }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Renombrar ${room.name}")
                    }
                    IconButton(onClick = { viewModel.deleteRoom(room) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Eliminar ${room.name}", tint = Fuchsia)
                    }
                }
            }
            Field(newRoom, "Nueva habitación") { newRoom = it }
            TextButton(
                enabled = newRoom.isNotBlank(),
                onClick = {
                    viewModel.addRoom(newRoom)
                    newRoom = ""
                }
            ) { Text("Añadir habitación") }
        }

        GlassCard(Modifier.fillMaxWidth()) {
            Text("Copia de seguridad", fontWeight = FontWeight.Bold)
            Text(
                "Con contraseña, las credenciales se exportan cifradas (AES-256). " +
                    "Sin contraseña no se incluyen. Importar sustituye la configuración actual. " +
                    "Las URLs de tus webhooks van en claro: no pongas claves dentro de ellas.",
                color = TextMuted
            )
            Field(password, "Contraseña de la copia", secret = true) { password = it }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    enabled = password.isEmpty() || password.length >= 8,
                    onClick = { exportLauncher.launch("home-hub-backup.json") }
                ) { Text("Exportar JSON") }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("Importar") }
            }
            if (password.isNotEmpty() && password.length < 8) Text("Mínimo 8 caracteres.", color = Fuchsia)
        }

        Text("Home Hub · las credenciales se guardan cifradas en este móvil.", color = TextMuted)
    }

    renaming?.let { room ->
        var name by remember(room.id) { mutableStateOf(room.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Renombrar habitación") },
            text = { Field(name, "Nombre") { name = it } },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameRoom(room, name)
                    renaming = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancelar") } }
        )
    }
}
