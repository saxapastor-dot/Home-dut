package com.saxa.domoticahub.backup

import androidx.room.withTransaction
import com.saxa.domoticahub.data.AppDatabase
import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.DeviceType
import com.saxa.domoticahub.data.Ecosystem
import com.saxa.domoticahub.data.HomeRoom
import com.saxa.domoticahub.data.Scene
import com.saxa.domoticahub.data.SceneAction
import com.saxa.domoticahub.data.SecretStore
import org.json.JSONArray
import org.json.JSONObject

class BackupManager(private val db: AppDatabase, private val secrets: SecretStore) {
    private val dao = db.dao()

    /** Sin contraseña las credenciales NO se incluyen. */
    suspend fun export(password: String): String {
        val root = JSONObject().put("format", FORMAT).put("version", 1)
        db.withTransaction {
            root.put("rooms", JSONArray(dao.rooms().map { JSONObject().put("id", it.id).put("name", it.name) }))
            root.put("devices", JSONArray(dao.devices().map(::deviceJson)))
            root.put("scenes", JSONArray(dao.scenes().map {
                JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon).put("allOff", it.allOff)
            }))
            root.put("actions", JSONArray(dao.actions().map {
                JSONObject().put("sceneId", it.sceneId).put("deviceId", it.deviceId).put("turnOn", it.turnOn)
                    .putOpt("brightness", it.brightness).putOpt("color", it.color).putOpt("colorTemp", it.colorTemp)
            }))
        }
        if (password.isNotEmpty()) {
            val map = JSONObject()
            secrets.all().forEach { (k, v) -> map.put(k, v) }
            root.put("secrets", BackupCrypto.encrypt(map.toString(), password))
        }
        return root.toString(2)
    }

    /** Sustituye la configuración actual por la del fichero. */
    suspend fun import(text: String, password: String) {
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) { "No es una copia de Home Hub" }

        // Se descifra y se valida todo antes de borrar nada.
        val restored: Map<String, String>? = root.optJSONObject("secrets")?.let { box ->
            require(password.isNotEmpty()) { "La copia tiene credenciales: escribe su contraseña" }
            val json = JSONObject(
                runCatching { BackupCrypto.decrypt(box, password) }
                    .getOrElse { throw IllegalArgumentException("Contraseña incorrecta") }
            )
            json.keys().asSequence().associateWith { json.getString(it) }
        }
        val rooms = root.getJSONArray("rooms").objects().map { HomeRoom(it.getLong("id"), it.getString("name")) }
        val devices = root.getJSONArray("devices").objects().map(::parseDevice)
        val scenes = root.getJSONArray("scenes").objects().map {
            Scene(it.getLong("id"), it.getString("name"), it.optString("icon", "auto"), it.optBoolean("allOff"))
        }
        val actions = root.getJSONArray("actions").objects().map {
            SceneAction(
                it.getLong("sceneId"), it.getString("deviceId"), it.getBoolean("turnOn"),
                it.intOrNull("brightness"), it.intOrNull("color"), it.intOrNull("colorTemp")
            )
        }

        db.withTransaction {
            dao.clearScenes()
            dao.clearDevices()
            dao.clearRooms()
            rooms.forEach { dao.insertRoom(it) }
            devices.forEach { dao.upsertDevice(it) }
            scenes.forEach { dao.insertScene(it) }
            dao.insertActions(actions)
        }
        if (restored != null) secrets.replaceAll(restored)
    }

    private fun deviceJson(d: Device) = JSONObject()
        .put("id", d.id).put("name", d.name).put("ecosystem", d.ecosystem.name).put("type", d.type.name)
        .putOpt("roomId", d.roomId).put("address", d.address).put("config", d.config).put("isOn", d.isOn)
        .put("brightness", d.brightness).put("color", d.color).put("colorTemp", d.colorTemp)
        .put("colorMode", d.colorMode).putOpt("temperature", d.temperature).put("favorite", d.favorite)
        .put("createdAt", d.createdAt)

    private fun parseDevice(o: JSONObject) = Device(
        id = o.getString("id"),
        name = o.getString("name"),
        ecosystem = Ecosystem.valueOf(o.getString("ecosystem")),
        type = DeviceType.valueOf(o.getString("type")),
        roomId = if (o.has("roomId")) o.getLong("roomId") else null,
        address = o.optString("address"),
        config = o.optString("config", "{}"),
        isOn = o.optBoolean("isOn"),
        brightness = o.optInt("brightness", 100),
        color = o.optInt("color", 0x00FF88),
        colorTemp = o.optInt("colorTemp", 4000),
        colorMode = o.optBoolean("colorMode"),
        temperature = if (o.has("temperature")) o.getDouble("temperature") else null,
        favorite = o.optBoolean("favorite"),
        createdAt = o.optLong("createdAt")
    )

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.intOrNull(key: String) = if (has(key)) getInt(key) else null

    private companion object {
        const val FORMAT = "domotica-hub-backup"
    }
}
