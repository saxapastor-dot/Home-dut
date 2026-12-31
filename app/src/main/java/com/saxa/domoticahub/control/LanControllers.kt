package com.saxa.domoticahub.control

import android.content.Context
import android.net.wifi.WifiManager
import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.Ecosystem
import com.saxa.domoticahub.net.MiioProtocol
import com.saxa.domoticahub.net.WizProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

private const val TIMEOUT_MS = 1500
private const val ATTEMPTS = 3

private fun DatagramSocket.receiveBytes(): Pair<String, ByteArray> {
    val buffer = ByteArray(4096)
    val packet = DatagramPacket(buffer, buffer.size)
    receive(packet)
    return packet.address.hostAddress.orEmpty() to buffer.copyOf(packet.length)
}

/** Envía y espera respuesta, reintentando porque UDP puede perder paquetes. */
private fun DatagramSocket.exchange(data: ByteArray, address: InetAddress, port: Int): ByteArray {
    soTimeout = TIMEOUT_MS
    repeat(ATTEMPTS) {
        send(DatagramPacket(data, data.size, address, port))
        try {
            return receiveBytes().second
        } catch (_: SocketTimeoutException) {
            // reintentar
        }
    }
    throw IOException("El dispositivo ${address.hostAddress} no responde")
}

private fun broadcastAddresses(): List<InetAddress> {
    val fromInterfaces = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { it.broadcast }
    }.getOrDefault(emptyList())
    return (fromInterfaces + InetAddress.getByName("255.255.255.255")).distinct()
}

/** Lanza un broadcast y recoge las respuestas durante unos segundos, indexadas por IP. */
private suspend fun broadcastScan(context: Context, data: ByteArray, port: Int): Map<String, ByteArray> =
    withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("hub-discovery").apply { setReferenceCounted(false) }
        lock.acquire()
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 500
                val found = linkedMapOf<String, ByteArray>()
                repeat(3) {
                    broadcastAddresses().forEach { target ->
                        runCatching { socket.send(DatagramPacket(data, data.size, target, port)) }
                    }
                    val end = System.currentTimeMillis() + 1000
                    while (System.currentTimeMillis() < end) {
                        try {
                            val (ip, bytes) = socket.receiveBytes()
                            found[ip] = bytes
                        } catch (_: SocketTimeoutException) {
                            break
                        }
                    }
                }
                found
            }
        } finally {
            lock.release()
        }
    }

data class Discovered(val ip: String, val detail: String)

class WizController(private val context: Context) : SmartDeviceController {
    override val ecosystem = Ecosystem.WIZ

    private suspend fun request(ip: String, message: String): String = withContext(Dispatchers.IO) {
        DatagramSocket().use { socket ->
            String(socket.exchange(message.toByteArray(), InetAddress.getByName(ip.trim()), WizProtocol.PORT))
        }
    }

    override suspend fun getState(device: Device): DeviceState {
        val pilot = WizProtocol.parsePilot(request(device.address, WizProtocol.getPilot()))
            ?: throw IOException("Respuesta WiZ no reconocida")
        return DeviceState(
            isOn = pilot.isOn,
            brightness = pilot.brightness,
            color = pilot.color,
            colorTemp = pilot.temp,
            colorMode = if (pilot.color != null) true else if (pilot.temp != null) false else null
        )
    }

    override suspend fun execute(device: Device, command: DeviceCommand) {
        val message = when (command) {
            is DeviceCommand.Power -> WizProtocol.power(command.on)
            is DeviceCommand.Brightness -> WizProtocol.brightness(command.percent)
            is DeviceCommand.Color -> WizProtocol.color(command.rgb)
            is DeviceCommand.WhiteTemp -> WizProtocol.whiteTemp(command.kelvin)
        }
        if (!WizProtocol.isSuccess(request(device.address, message))) {
            throw IOException("La bombilla WiZ rechazó el comando")
        }
    }

    suspend fun discover(): List<Discovered> =
        broadcastScan(context, WizProtocol.getPilot().toByteArray(), WizProtocol.PORT)
            .mapNotNull { (ip, bytes) ->
                WizProtocol.parsePilot(String(bytes))?.let {
                    Discovered(ip, "MAC ${it.mac} · ${if (it.isOn) "encendida" else "apagada"}")
                }
            }
}

/**
 * config.profile = "miot" usa set_properties (dispositivos recientes);
 * cualquier otro valor usa los métodos clásicos set_power / set_bright.
 */
class MiioController(
    private val context: Context,
    private val tokenFor: (Device) -> String
) : SmartDeviceController {
    override val ecosystem = Ecosystem.XIAOMI
    private val ids = AtomicInteger((System.currentTimeMillis() % 100000).toInt())

    private suspend fun rpc(ip: String, tokenHex: String, method: String, params: JSONArray): JSONObject =
        withContext(Dispatchers.IO) {
            val token = MiioProtocol.parseToken(tokenHex)
            val address = InetAddress.getByName(ip.trim())
            DatagramSocket().use { socket ->
                val hello = MiioProtocol.parseHello(
                    socket.exchange(MiioProtocol.helloPacket(), address, MiioProtocol.PORT)
                ) ?: throw IOException("Respuesta miio no reconocida")
                val id = ids.incrementAndGet()
                val json = JSONObject().put("id", id).put("method", method).put("params", params).toString()
                val reply = socket.exchange(MiioProtocol.encode(hello, token, json), address, MiioProtocol.PORT)
                val answer = JSONObject(MiioProtocol.decode(token, reply))
                answer.optJSONObject("error")?.let { throw IOException("miio: ${it.optString("message")}") }
                answer
            }
        }

    private fun isMiot(device: Device) =
        runCatching { JSONObject(device.config).optString("profile") == "miot" }.getOrDefault(false)

    private fun property(piid: Int, value: Any? = null) =
        JSONObject().put("did", "$piid").put("siid", 2).put("piid", piid).apply {
            if (value != null) put("value", value)
        }

    suspend fun test(ip: String, tokenHex: String): String =
        rpc(ip, tokenHex, "miIO.info", JSONArray())
            .optJSONObject("result")?.optString("model").orEmpty()

    override suspend fun getState(device: Device): DeviceState {
        val token = tokenFor(device)
        return if (isMiot(device)) {
            val result = rpc(device.address, token, "get_properties", JSONArray().put(property(1)))
                .getJSONArray("result")
            val value = result.getJSONObject(0).opt("value")
            DeviceState(isOn = value as? Boolean)
        } else {
            val result = rpc(device.address, token, "get_prop", JSONArray().put("power").put("bright"))
                .getJSONArray("result")
            val power = result.optString(0)
            DeviceState(
                isOn = if (power.isEmpty()) null else power == "on",
                brightness = result.optString(1).toIntOrNull()
            )
        }
    }

    override suspend fun execute(device: Device, command: DeviceCommand) {
        val token = tokenFor(device)
        if (isMiot(device)) {
            // En MIoT los piid varían según el modelo; 1 = encendido, 2 = brillo es lo habitual en luces.
            val change = when (command) {
                is DeviceCommand.Power -> property(1, command.on)
                is DeviceCommand.Brightness -> property(2, command.percent)
                else -> throw IOException("El perfil MIoT solo admite encendido y brillo")
            }
            val result = rpc(device.address, token, "set_properties", JSONArray().put(change))
                .getJSONArray("result")
            val code = result.getJSONObject(0).optInt("code")
            if (code != 0) throw IOException("miio: el dispositivo devolvió el código $code")
        } else {
            val (method, params) = when (command) {
                is DeviceCommand.Power -> "set_power" to JSONArray().put(if (command.on) "on" else "off")
                is DeviceCommand.Brightness -> "set_bright" to JSONArray().put(command.percent)
                is DeviceCommand.Color -> "set_rgb" to JSONArray().put(command.rgb)
                is DeviceCommand.WhiteTemp -> "set_ct_abx" to
                    JSONArray().put(command.kelvin).put("smooth").put(500)
            }
            rpc(device.address, token, method, params)
        }
    }

    suspend fun discover(): List<Discovered> =
        broadcastScan(context, MiioProtocol.helloPacket(), MiioProtocol.PORT)
            .mapNotNull { (ip, bytes) ->
                MiioProtocol.parseHello(bytes)?.let { Discovered(ip, "ID ${it.deviceId}") }
            }
}
