package com.saxa.domoticahub.control

import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.Ecosystem

sealed interface DeviceCommand {
    data class Power(val on: Boolean) : DeviceCommand
    data class Brightness(val percent: Int) : DeviceCommand
    data class Color(val rgb: Int) : DeviceCommand
    data class WhiteTemp(val kelvin: Int) : DeviceCommand
}

/** Estado leído de un dispositivo; null significa "no informado". */
data class DeviceState(
    val isOn: Boolean? = null,
    val brightness: Int? = null,
    val color: Int? = null,
    val colorTemp: Int? = null,
    val colorMode: Boolean? = null,
    val temperature: Double? = null
)

/** Interfaz común a todos los ecosistemas. Los errores se comunican lanzando excepciones. */
interface SmartDeviceController {
    val ecosystem: Ecosystem

    /** Devuelve null si el ecosistema no permite consultar el estado. */
    suspend fun getState(device: Device): DeviceState?

    suspend fun execute(device: Device, command: DeviceCommand)
}

fun Device.applying(command: DeviceCommand): Device = when (command) {
    is DeviceCommand.Power -> copy(isOn = command.on)
    is DeviceCommand.Brightness -> copy(isOn = true, brightness = command.percent)
    is DeviceCommand.Color -> copy(isOn = true, color = command.rgb, colorMode = true)
    is DeviceCommand.WhiteTemp -> copy(isOn = true, colorTemp = command.kelvin, colorMode = false)
}

fun Device.merging(state: DeviceState): Device = copy(
    isOn = state.isOn ?: isOn,
    brightness = state.brightness ?: brightness,
    color = state.color ?: color,
    colorTemp = state.colorTemp ?: colorTemp,
    colorMode = state.colorMode ?: colorMode,
    temperature = state.temperature ?: temperature,
    online = true
)

class DemoController : SmartDeviceController {
    override val ecosystem = Ecosystem.DEMO
    override suspend fun getState(device: Device): DeviceState? = null
    override suspend fun execute(device: Device, command: DeviceCommand) = Unit
}
