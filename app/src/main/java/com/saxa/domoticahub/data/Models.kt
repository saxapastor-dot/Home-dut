package com.saxa.domoticahub.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Ecosystem(val label: String) {
    DEMO("Demo"),
    WIZ("WiZ"),
    TUYA("Tuya"),
    XIAOMI("Xiaomi"),
    HTTP("HTTP"),
    MQTT("MQTT")
}

enum class DeviceType(val label: String) {
    LIGHT("Luz"),
    STRIP("Tira LED"),
    PLUG("Enchufe"),
    TV("Televisor"),
    SENSOR("Sensor"),
    BUTTON("Botón");

    val isLight get() = this == LIGHT || this == STRIP
}

@Entity(tableName = "rooms", indices = [Index(value = ["name"], unique = true)])
data class HomeRoom(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

/**
 * [address] es la IP (WiZ/Xiaomi), el device id (Tuya) o la URL/broker (HTTP/MQTT).
 * [config] es JSON con opciones NO secretas; tokens y claves viven en SecretStore.
 */
@Entity(tableName = "devices")
data class Device(
    @PrimaryKey val id: String,
    val name: String,
    val ecosystem: Ecosystem,
    val type: DeviceType,
    val roomId: Long? = null,
    val address: String = "",
    val config: String = "{}",
    val isOn: Boolean = false,
    val brightness: Int = 100,
    val color: Int = 0x00FF88,
    val colorTemp: Int = 4000,
    val colorMode: Boolean = false,
    val temperature: Double? = null,
    val favorite: Boolean = false,
    val online: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scenes")
data class Scene(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String = "auto",
    /** Si es true la escena apaga todos los dispositivos, incluidos los que se añadan después. */
    val allOff: Boolean = false
)

@Entity(
    tableName = "scene_actions",
    primaryKeys = ["sceneId", "deviceId"],
    foreignKeys = [
        ForeignKey(entity = Scene::class, parentColumns = ["id"], childColumns = ["sceneId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Device::class, parentColumns = ["id"], childColumns = ["deviceId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("deviceId")]
)
data class SceneAction(
    val sceneId: Long,
    val deviceId: String,
    val turnOn: Boolean,
    val brightness: Int? = null,
    val color: Int? = null,
    val colorTemp: Int? = null
)
