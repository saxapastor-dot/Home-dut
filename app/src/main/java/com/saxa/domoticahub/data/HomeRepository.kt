package com.saxa.domoticahub.data

import androidx.room.withTransaction
import com.saxa.domoticahub.control.DeviceCommand
import com.saxa.domoticahub.control.SmartDeviceController
import com.saxa.domoticahub.control.applying
import com.saxa.domoticahub.control.merging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HomeRepository(
    private val db: AppDatabase,
    private val secrets: SecretStore,
    controllers: List<SmartDeviceController>
) {
    private val dao = db.dao()
    private val controllers = controllers.associateBy { it.ecosystem }

    // Serializa las lecturas-modificaciones de la base de datos.
    private val writeLock = Mutex()

    val devices = dao.observeDevices()
    val rooms = dao.observeRooms()
    val scenes = dao.observeScenes()
    val sceneActions = dao.observeActions()

    private fun controller(device: Device) = controllers.getValue(device.ecosystem)

    private suspend fun modify(id: String, change: (Device) -> Device) {
        writeLock.withLock {
            dao.device(id)?.let { dao.updateDevice(change(it)) }
        }
    }

    /** Actualiza la pantalla al instante y revierte si el dispositivo falla. */
    suspend fun send(deviceId: String, command: DeviceCommand) {
        val before = dao.device(deviceId) ?: return
        modify(deviceId) { it.applying(command) }
        try {
            controller(before).execute(before, command)
            // Los botones son momentáneos: no se quedan "encendidos".
            modify(deviceId) { it.copy(online = true, isOn = it.isOn && it.type != DeviceType.BUTTON) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            modify(deviceId) {
                it.copy(
                    isOn = before.isOn, brightness = before.brightness, color = before.color,
                    colorTemp = before.colorTemp, colorMode = before.colorMode, online = false
                )
            }
            throw IllegalStateException("${before.name}: ${e.message ?: e.javaClass.simpleName}", e)
        }
    }

    /** Consulta un dispositivo sin guardarlo (botón "Probar conexión"). */
    suspend fun probeHttp(device: Device) {
        controller(device).getState(device)
    }

    suspend fun refreshAll() = coroutineScope {
        dao.devices().map { device ->
            async {
                try {
                    val state = controller(device).getState(device) ?: return@async
                    modify(device.id) { it.merging(state) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    modify(device.id) { it.copy(online = false) }
                }
            }
        }.awaitAll()
        Unit
    }

    /** Ejecuta la escena en paralelo y devuelve los errores. */
    suspend fun runScene(scene: Scene): List<String> = coroutineScope {
        val actions = if (scene.allOff) {
            dao.devices().filter { it.type != DeviceType.SENSOR && it.type != DeviceType.BUTTON }
                .map { SceneAction(scene.id, it.id, turnOn = false) }
        } else {
            dao.actionsFor(scene.id)
        }
        actions.map { action ->
            async {
                try {
                    send(action.deviceId, DeviceCommand.Power(action.turnOn))
                    if (action.turnOn) {
                        action.color?.let { send(action.deviceId, DeviceCommand.Color(it)) }
                        action.colorTemp?.let { send(action.deviceId, DeviceCommand.WhiteTemp(it)) }
                        action.brightness?.let { send(action.deviceId, DeviceCommand.Brightness(it)) }
                    }
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.message
                }
            }
        }.awaitAll().filterNotNull()
    }

    suspend fun save(device: Device, secret: String? = null) = writeLock.withLock {
        if (secret != null) secrets.put(SecretStore.deviceKey(device.id), secret)
        dao.upsertDevice(device)
    }

    suspend fun edit(deviceId: String, name: String, address: String, roomId: Long?) =
        modify(deviceId) { it.copy(name = name, address = address, roomId = roomId) }

    suspend fun toggleFavorite(deviceId: String) = modify(deviceId) { it.copy(favorite = !it.favorite) }

    suspend fun delete(deviceId: String) = writeLock.withLock {
        secrets.put(SecretStore.deviceKey(deviceId), "")
        dao.deleteDevice(deviceId)
    }

    suspend fun addRoom(name: String) {
        if (name.isNotBlank()) dao.insertRoom(HomeRoom(name = name.trim()))
    }

    suspend fun renameRoom(id: Long, name: String) {
        if (name.isNotBlank()) dao.renameRoom(id, name.trim())
    }

    suspend fun deleteRoom(id: Long) = db.withTransaction {
        dao.clearRoom(id)
        dao.deleteRoom(id)
    }

    suspend fun createScene(name: String, icon: String, actions: List<SceneAction>) = db.withTransaction {
        val id = dao.insertScene(Scene(name = name.trim(), icon = icon))
        dao.insertActions(actions.map { it.copy(sceneId = id) })
    }

    suspend fun deleteScene(id: Long) = dao.deleteScene(id)

    /** Datos de ejemplo del primer arranque. */
    suspend fun seedIfNeeded() = db.withTransaction {
        if (dao.rooms().isNotEmpty() || dao.devices().isNotEmpty() || dao.scenes().isNotEmpty()) return@withTransaction
        val bedroom = dao.insertRoom(HomeRoom(name = "Habitación"))
        val living = dao.insertRoom(HomeRoom(name = "Salón"))
        val desk = dao.insertRoom(HomeRoom(name = "Escritorio"))
        val kitchen = dao.insertRoom(HomeRoom(name = "Cocina"))

        fun demo(id: String, name: String, type: DeviceType, room: Long, order: Long) =
            Device(id = id, name = name, ecosystem = Ecosystem.DEMO, type = type, roomId = room, createdAt = order)

        listOf(
            demo("demo-light", "Luz del cuarto", DeviceType.LIGHT, bedroom, 1).copy(isOn = true, favorite = true),
            demo("demo-plug", "Enchufe escritorio", DeviceType.PLUG, desk, 2),
            demo("demo-strip", "Tira LED RGB", DeviceType.STRIP, desk, 3)
                .copy(isOn = true, color = 0xFF2E93, colorMode = true, brightness = 70),
            demo("demo-temp", "Sensor temperatura", DeviceType.SENSOR, living, 4).copy(temperature = 22.4),
            demo("demo-tv", "Televisor", DeviceType.TV, living, 5),
            demo("demo-kitchen", "Lámpara cocina", DeviceType.LIGHT, kitchen, 6)
        ).forEach { dao.upsertDevice(it) }

        val gaming = dao.insertScene(Scene(name = "Modo Gaming", icon = "game"))
        dao.insertActions(
            listOf(
                SceneAction(gaming, "demo-strip", true, brightness = 100, color = 0x8A2BE2),
                SceneAction(gaming, "demo-light", true, brightness = 25),
                SceneAction(gaming, "demo-plug", true)
            )
        )
        val night = dao.insertScene(Scene(name = "Buenas Noches", icon = "night"))
        dao.insertActions(
            listOf(
                SceneAction(night, "demo-light", true, brightness = 10, colorTemp = 2200),
                SceneAction(night, "demo-strip", false),
                SceneAction(night, "demo-tv", false),
                SceneAction(night, "demo-plug", false),
                SceneAction(night, "demo-kitchen", false)
            )
        )
        dao.insertScene(Scene(name = "Todo Apagado", icon = "off", allOff = true))
        Unit
    }
}
