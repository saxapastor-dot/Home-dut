package com.saxa.domoticahub.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.saxa.domoticahub.HubApp
import com.saxa.domoticahub.control.DeviceCommand
import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.DeviceType
import com.saxa.domoticahub.data.HomeRoom
import com.saxa.domoticahub.data.Scene
import com.saxa.domoticahub.data.SceneAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeState(
    val devices: List<Device> = emptyList(),
    val rooms: List<HomeRoom> = emptyList(),
    val scenes: List<Scene> = emptyList(),
    val actions: List<SceneAction> = emptyList()
)

/** Estado y acciones compartidos por Inicio, Escenas y Ajustes. */
class HubViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as HubApp
    private val repo = app.repository

    val state = combine(repo.devices, repo.rooms, repo.scenes, repo.sceneActions) { devices, rooms, scenes, actions ->
        HomeState(devices, rooms, scenes, actions)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    init {
        launchSafely { repo.seedIfNeeded() }
    }

    fun notify(message: String) {
        messageChannel.trySend(message)
    }

    private fun launchSafely(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notify(e.message ?: "Error inesperado")
        }
    }

    fun refresh() = launchSafely { repo.refreshAll() }
    fun send(device: Device, command: DeviceCommand) = launchSafely { repo.send(device.id, command) }
    fun toggle(device: Device) =
        send(device, DeviceCommand.Power(device.type == DeviceType.BUTTON || !device.isOn))
    fun toggleFavorite(device: Device) = launchSafely { repo.toggleFavorite(device.id) }

    fun edit(device: Device, name: String, address: String, roomId: Long?) = launchSafely {
        repo.edit(device.id, name.trim().ifEmpty { device.name }, address.trim(), roomId)
        notify("Guardado")
    }

    fun delete(device: Device) = launchSafely { repo.delete(device.id) }

    fun runScene(scene: Scene) = launchSafely {
        val errors = repo.runScene(scene)
        notify(if (errors.isEmpty()) "${scene.name} activada" else errors.joinToString("\n"))
    }

    fun createScene(name: String, icon: String, actions: List<SceneAction>) =
        launchSafely { repo.createScene(name, icon, actions) }

    fun deleteScene(scene: Scene) = launchSafely { repo.deleteScene(scene.id) }

    fun addRoom(name: String) = launchSafely { repo.addRoom(name) }
    fun renameRoom(room: HomeRoom, name: String) = launchSafely { repo.renameRoom(room.id, name) }
    fun deleteRoom(room: HomeRoom) = launchSafely { repo.deleteRoom(room.id) }

    fun export(uri: Uri, password: String) = launchSafely {
        withContext(Dispatchers.IO) {
            val json = app.backup.export(password)
            val stream = app.contentResolver.openOutputStream(uri, "wt") ?: error("No se puede escribir el fichero")
            stream.use { it.write(json.toByteArray()) }
        }
        notify(if (password.isEmpty()) "Copia exportada SIN credenciales" else "Copia exportada con credenciales cifradas")
    }

    fun import(uri: Uri, password: String) = launchSafely {
        withContext(Dispatchers.IO) {
            val stream = app.contentResolver.openInputStream(uri) ?: error("No se puede leer el fichero")
            val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
            app.backup.import(text, password)
        }
        notify("Configuración restaurada")
    }
}
