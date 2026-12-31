package com.saxa.domoticahub.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.saxa.domoticahub.HubApp
import com.saxa.domoticahub.control.Discovered
import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.DeviceType
import com.saxa.domoticahub.data.Ecosystem
import com.saxa.domoticahub.data.SecretStore
import com.saxa.domoticahub.net.TuyaRegion
import com.saxa.domoticahub.net.TuyaRemoteDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class AddState(
    val busy: Boolean = false,
    val message: String = "",
    val isError: Boolean = false,
    val discovered: List<Discovered> = emptyList(),
    val tuyaDevices: List<TuyaRemoteDevice> = emptyList(),
    val savedCount: Int = 0
)

class AddDeviceViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as HubApp
    private val _state = MutableStateFlow(AddState())
    val state = _state.asStateFlow()

    fun tuyaId() = app.secrets.get(SecretStore.TUYA_ID)
    fun tuyaSecret() = app.secrets.get(SecretStore.TUYA_SECRET)
    fun tuyaRegion() = runCatching { TuyaRegion.valueOf(app.secrets.get(SecretStore.TUYA_REGION)) }
        .getOrDefault(TuyaRegion.EU)

    fun reset() {
        _state.value = AddState(savedCount = _state.value.savedCount)
    }

    private fun launchTask(block: suspend () -> String) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = "", isError = false) }
        viewModelScope.launch {
            try {
                val message = block()
                _state.update { it.copy(busy = false, message = message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, isError = true, message = e.message ?: "Error de conexión") }
            }
        }
    }

    fun discover(ecosystem: Ecosystem) = launchTask {
        val found = if (ecosystem == Ecosystem.WIZ) app.wiz.discover() else app.miio.discover()
        _state.update { it.copy(discovered = found) }
        if (found.isEmpty()) "No se encontró nada. Comprueba que estás en la misma Wi-Fi o escribe la IP."
        else "${found.size} dispositivo(s) encontrado(s): toca uno para usar su IP."
    }

    fun testWiz(ip: String) = launchTask {
        val state = app.wiz.getState(draft(Ecosystem.WIZ, ip))
        "Conexión correcta: la bombilla está ${if (state.isOn == true) "encendida" else "apagada"}."
    }

    fun testMiio(ip: String, token: String) = launchTask {
        val model = app.miio.test(ip, token)
        "Conexión correcta${if (model.isNotEmpty()) " · modelo $model" else ""}."
    }

    fun testHttp(url: String, auth: String) = launchTask {
        require(url.isNotBlank()) { "Escribe la URL de estado o de encendido" }
        // Se usa el controlador real con una configuración temporal de solo lectura.
        val config = org.json.JSONObject().put("statusUrl", url.trim()).toString()
        val key = SecretStore.deviceKey("draft")
        app.secrets.put(key, auth.trim())
        try {
            app.repository.probeHttp(draft(Ecosystem.HTTP, url).copy(config = config))
        } finally {
            app.secrets.put(key, "")
        }
        "La URL responde correctamente."
    }

    fun connectTuya(accessId: String, secret: String, region: TuyaRegion) = launchTask {
        app.secrets.put(SecretStore.TUYA_ID, accessId.trim())
        app.secrets.put(SecretStore.TUYA_SECRET, secret.trim())
        app.secrets.put(SecretStore.TUYA_REGION, region.name)
        val devices = withContext(Dispatchers.IO) {
            app.tuya.testCredentials()
            app.tuya.listDevices()
        }
        _state.update { it.copy(tuyaDevices = devices) }
        if (devices.isEmpty()) "Credenciales correctas, pero no hay dispositivos. Vincula tu app Smart Life en el proyecto."
        else "Conectado: ${devices.size} dispositivo(s). Elige cuáles importar."
    }

    fun importTuya(selected: List<TuyaRemoteDevice>, roomId: Long?) = launchTask {
        selected.forEach { remote ->
            val type = when (remote.category) {
                "dj", "xdd", "fwd", "dc" -> DeviceType.LIGHT
                "dd" -> DeviceType.STRIP
                "wsdcg" -> DeviceType.SENSOR
                else -> DeviceType.PLUG
            }
            app.repository.save(
                Device(
                    id = "tuya-${remote.id}", name = remote.name, ecosystem = Ecosystem.TUYA,
                    type = type, roomId = roomId, address = remote.id, online = remote.online
                )
            )
        }
        app.repository.refreshAll()
        _state.update { it.copy(savedCount = it.savedCount + 1) }
        "${selected.size} dispositivo(s) importado(s)."
    }

    fun save(
        ecosystem: Ecosystem,
        name: String,
        type: DeviceType,
        roomId: Long?,
        address: String,
        config: String,
        secret: String
    ) = launchTask {
        require(name.isNotBlank()) { "Ponle un nombre al dispositivo" }
        require(address.isNotBlank()) { "Falta la IP o dirección" }
        if (ecosystem == Ecosystem.XIAOMI) com.saxa.domoticahub.net.MiioProtocol.parseToken(secret)
        app.repository.save(
            Device(
                id = UUID.randomUUID().toString(), name = name.trim(), ecosystem = ecosystem, type = type,
                roomId = roomId, address = address.trim(), config = config
            ),
            secret.trim()
        )
        app.repository.refreshAll()
        _state.update { it.copy(savedCount = it.savedCount + 1) }
        "${name.trim()} añadido."
    }

    private fun draft(ecosystem: Ecosystem, address: String) =
        Device(id = "draft", name = "draft", ecosystem = ecosystem, type = DeviceType.LIGHT, address = address)
}
