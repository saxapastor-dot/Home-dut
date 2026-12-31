package com.saxa.domoticahub.control

import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.DeviceType
import com.saxa.domoticahub.data.Ecosystem
import com.saxa.domoticahub.net.MqttPublisher
import com.saxa.domoticahub.net.TuyaClient
import com.saxa.domoticahub.net.TuyaMapping
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

class TuyaController(private val client: TuyaClient) : SmartDeviceController {
    override val ecosystem = Ecosystem.TUYA

    override suspend fun getState(device: Device): DeviceState = withContext(Dispatchers.IO) {
        val status = client.status(device.address)
        val temperature = (status["va_temperature"] ?: status["temp_current"]) as? Number
        val colorText = (status["colour_data_v2"] ?: status["colour_data"]) as? String
        val color = colorText?.let { text ->
            runCatching {
                val json = JSONObject(text)
                val max = if ("colour_data_v2" in status) 1000f else 255f
                TuyaMapping.hsvToRgb(json.getInt("h").toFloat(), json.getInt("s") / max, 1f)
            }.getOrNull()
        }
        DeviceState(
            isOn = TuyaMapping.switchCode(status.keys)?.let { status[it] as? Boolean },
            brightness = TuyaMapping.brightnessPercent(status),
            color = color,
            colorMode = (status["work_mode"] as? String)?.let { it == "colour" },
            // Los sensores Tuya informan la temperatura en décimas de grado.
            temperature = temperature?.toDouble()?.let { if (it > 80 || it < -40) it / 10 else it }
        )
    }

    override suspend fun execute(device: Device, command: DeviceCommand) = withContext(Dispatchers.IO) {
        val codes = client.status(device.address).keys
        val commands: List<Pair<String, Any>> = when (command) {
            is DeviceCommand.Power -> listOfNotNull(TuyaMapping.switchCode(codes)?.let { it to command.on })
            is DeviceCommand.Brightness -> {
                val colorCode = TuyaMapping.colorCode(codes)
                if (device.colorMode && colorCode != null) {
                    listOf(colorCode to TuyaMapping.colorValue(colorCode, device.color, command.percent))
                } else {
                    listOfNotNull(TuyaMapping.brightnessCommand(codes, command.percent))
                }
            }
            is DeviceCommand.Color -> TuyaMapping.colorCode(codes)?.let { code ->
                listOfNotNull(
                    if ("work_mode" in codes) "work_mode" to "colour" else null,
                    code to TuyaMapping.colorValue(code, command.rgb, device.brightness)
                )
            }.orEmpty()
            is DeviceCommand.WhiteTemp -> TuyaMapping.tempCommand(codes, command.kelvin)?.let {
                listOfNotNull(if ("work_mode" in codes) "work_mode" to "white" else null, it)
            }.orEmpty()
        }
        if (commands.isEmpty()) throw IOException("Este dispositivo Tuya no admite esa función")
        client.sendCommands(device.address, commands)
    }
}

/** Sustituye {value}, {r}, {g}, {b}, {hex}, {kelvin} y {state} en URLs, cuerpos y payloads. */
fun fillTemplate(template: String, command: DeviceCommand): String {
    var text = template
    when (command) {
        is DeviceCommand.Power -> text = text.replace("{state}", if (command.on) "on" else "off")
        is DeviceCommand.Brightness -> text = text.replace("{value}", command.percent.toString())
        is DeviceCommand.WhiteTemp -> text = text.replace("{kelvin}", command.kelvin.toString())
        is DeviceCommand.Color -> text = text
            .replace("{r}", ((command.rgb shr 16) and 0xFF).toString())
            .replace("{g}", ((command.rgb shr 8) and 0xFF).toString())
            .replace("{b}", (command.rgb and 0xFF).toString())
            .replace("{hex}", "%06X".format(command.rgb and 0xFFFFFF))
    }
    return text
}

/**
 * config: method, onUrl, offUrl, onBody, offBody, brightnessUrl, brightnessBody,
 * colorUrl, colorBody, statusUrl, statusOnText.
 * El secreto es el valor de la cabecera Authorization (p. ej. "Bearer xxx").
 */
class HttpController(
    private val http: OkHttpClient,
    private val authFor: (Device) -> String
) : SmartDeviceController {
    override val ecosystem = Ecosystem.HTTP

    private fun call(method: String, url: String, body: String, auth: String): String {
        val builder = Request.Builder().url(url.trim())
        if (auth.isNotBlank()) builder.header("Authorization", auth.trim())
        if (method == "POST") {
            val type = if (body.trimStart().startsWith("{")) "application/json" else "text/plain"
            builder.post(body.toByteArray().toRequestBody(type.toMediaType()))
        }
        http.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body?.string().orEmpty()
        }
    }

    override suspend fun getState(device: Device): DeviceState? = withContext(Dispatchers.IO) {
        val config = JSONObject(device.config)
        val url = config.optString("statusUrl")
        if (url.isBlank()) return@withContext null
        val response = call("GET", url, "", authFor(device))
        val onText = config.optString("statusOnText").ifBlank { "\"on\"" }
        DeviceState(isOn = response.contains(onText, ignoreCase = true))
    }

    override suspend fun execute(device: Device, command: DeviceCommand) = withContext(Dispatchers.IO) {
        val config = JSONObject(device.config)
        val (urlKey, bodyKey) = when (command) {
            is DeviceCommand.Power -> if (command.on) "onUrl" to "onBody" else "offUrl" to "offBody"
            is DeviceCommand.Brightness -> "brightnessUrl" to "brightnessBody"
            is DeviceCommand.Color -> "colorUrl" to "colorBody"
            is DeviceCommand.WhiteTemp -> "tempUrl" to "tempBody"
        }
        // La URL de encendido es device.address, editable desde la ficha del dispositivo.
        var url = if (urlKey == "onUrl") device.address else config.optString(urlKey)
        // Un botón sin URL de apagado no tiene nada que hacer al "apagarse".
        if (url.isBlank() && command == DeviceCommand.Power(false) && device.type == DeviceType.BUTTON) {
            return@withContext
        }
        if (url.isBlank()) throw IOException("No has configurado una URL para esta acción")
        url = fillTemplate(url, command)
        call(config.optString("method", "GET"), url, fillTemplate(config.optString(bodyKey), command), authFor(device))
        Unit
    }
}

/**
 * address = "host:puerto". config: user, topic, onPayload, offPayload,
 * brightnessTopic, colorTopic. El secreto es la contraseña del broker.
 */
class MqttController(private val passwordFor: (Device) -> String) : SmartDeviceController {
    override val ecosystem = Ecosystem.MQTT

    override suspend fun getState(device: Device): DeviceState? = null

    override suspend fun execute(device: Device, command: DeviceCommand) = withContext(Dispatchers.IO) {
        val config = JSONObject(device.config)
        val (topic, payload) = when (command) {
            is DeviceCommand.Power -> config.optString("topic") to
                if (command.on) config.optString("onPayload", "ON") else config.optString("offPayload", "OFF")
            is DeviceCommand.Brightness -> config.optString("brightnessTopic") to "{value}"
            is DeviceCommand.Color -> config.optString("colorTopic") to "{r},{g},{b}"
            is DeviceCommand.WhiteTemp -> config.optString("tempTopic") to "{kelvin}"
        }
        if (topic.isBlank()) throw IOException("No has configurado un topic para esta acción")
        val host = device.address.substringBeforeLast(':', device.address).trim()
        val port = device.address.substringAfterLast(':', "").trim().toIntOrNull() ?: 1883
        MqttPublisher.publish(
            host, port, config.optString("user"), passwordFor(device),
            topic, fillTemplate(payload, command)
        )
    }
}
