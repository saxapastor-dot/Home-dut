package com.saxa.domoticahub.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.saxa.domoticahub.data.DeviceType
import com.saxa.domoticahub.data.Ecosystem
import com.saxa.domoticahub.data.HomeRoom
import com.saxa.domoticahub.net.TuyaRegion
import org.json.JSONObject

private enum class Brand(val title: String, val description: String) {
    WIZ("WiZ (local)", "Bombillas y tiras WiZ por tu Wi-Fi, sin nube"),
    TUYA("Tuya / Smart Life", "Importa tus dispositivos con Tuya OpenAPI"),
    XIAOMI("Xiaomi Mi Home", "Control local miio con IP y token"),
    WEBHOOK("Webhook / ESP32 / MQTT", "Home Assistant, ESP32, scripts...")
}

/** Asistente: 1) elegir marca, 2) conectar y probar, 3) guardar. */
@Composable
fun AddDeviceScreen(rooms: List<HomeRoom>, viewModel: AddDeviceViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var brand by rememberSaveable { mutableStateOf<Brand?>(null) }

    fun back() {
        brand = null
        viewModel.reset()
    }
    BackHandler(enabled = brand != null) { back() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val current = brand
        ScreenTitle(
            current?.title ?: "Añadir dispositivo",
            if (current == null) "Paso 1: elige el ecosistema" else "Paso 2: conecta, prueba y guarda"
        )
        if (current == null) {
            Brand.entries.forEach { option ->
                GlassCard(Modifier.fillMaxWidth(), onClick = {
                    viewModel.reset()
                    brand = option
                }) {
                    Text(option.title, fontWeight = FontWeight.Bold)
                    Text(option.description, color = TextMuted)
                }
            }
        } else {
            TextButton(onClick = { back() }) { Text("← Cambiar de ecosistema") }
            when (current) {
                Brand.WIZ -> WizForm(state, rooms, viewModel)
                Brand.TUYA -> TuyaForm(state, rooms, viewModel)
                Brand.XIAOMI -> XiaomiForm(state, rooms, viewModel)
                Brand.WEBHOOK -> WebhookForm(state, rooms, viewModel)
            }
            if (state.busy) CircularProgressIndicator()
            if (state.message.isNotEmpty()) Text(state.message, color = if (state.isError) Fuchsia else Neon)
        }
    }
}

@Composable
private fun IpFinder(state: AddState, ecosystem: Ecosystem, viewModel: AddDeviceViewModel, ip: String, onIp: (String) -> Unit) {
    OutlinedButton(onClick = { viewModel.discover(ecosystem) }, enabled = !state.busy) { Text("Buscar en mi Wi-Fi") }
    state.discovered.forEach { found ->
        GlassCard(Modifier.fillMaxWidth(), accent = if (found.ip == ip) Neon else null, onClick = { onIp(found.ip) }) {
            Text(found.ip, fontWeight = FontWeight.Bold)
            Text(found.detail, color = TextMuted)
        }
    }
    Field(ip, "Dirección IP (ej. 192.168.1.50)", onChange = onIp)
}

@Composable
private fun TypeAndRoom(
    types: List<DeviceType>,
    type: DeviceType,
    onType: (DeviceType) -> Unit,
    rooms: List<HomeRoom>,
    roomId: Long?,
    onRoom: (Long?) -> Unit
) {
    Text("Tipo")
    ChipRow(types, type, { it.label }, onType)
    Text("Habitación")
    RoomPicker(rooms, roomId, onRoom)
}

@Composable
private fun Actions(busy: Boolean, onTest: () -> Unit, onSave: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onTest, enabled = !busy) { Text("Probar conexión") }
        Button(onClick = onSave, enabled = !busy) { Text("Guardar") }
    }
}

@Composable
private fun WizForm(state: AddState, rooms: List<HomeRoom>, viewModel: AddDeviceViewModel) {
    var ip by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("Bombilla WiZ") }
    var type by rememberSaveable { mutableStateOf(DeviceType.LIGHT) }
    var roomId by rememberSaveable { mutableStateOf<Long?>(null) }

    IpFinder(state, Ecosystem.WIZ, viewModel, ip) { ip = it }
    Field(name, "Nombre") { name = it }
    TypeAndRoom(listOf(DeviceType.LIGHT, DeviceType.STRIP, DeviceType.PLUG), type, { type = it }, rooms, roomId) { roomId = it }
    Actions(state.busy, { viewModel.testWiz(ip) }) {
        viewModel.save(Ecosystem.WIZ, name, type, roomId, ip, "{}", "")
    }
}

@Composable
private fun TuyaForm(state: AddState, rooms: List<HomeRoom>, viewModel: AddDeviceViewModel) {
    var accessId by remember { mutableStateOf(viewModel.tuyaId()) }
    var secret by remember { mutableStateOf(viewModel.tuyaSecret()) }
    var region by remember { mutableStateOf(viewModel.tuyaRegion()) }
    var roomId by rememberSaveable { mutableStateOf<Long?>(null) }
    var excluded by remember { mutableStateOf(emptySet<String>()) }

    GlassCard(Modifier.fillMaxWidth()) {
        Text("Cómo obtener las claves", fontWeight = FontWeight.Bold)
        Text(
            "1. Entra en iot.tuya.com y crea un proyecto Cloud.\n" +
                "2. En Devices > Link App Account escanea el QR con Smart Life o Tuya Smart.\n" +
                "3. Copia el Access ID y el Access Secret de Overview.\n" +
                "La región debe ser el data center del proyecto (España: EU).",
            color = TextMuted
        )
    }
    Field(accessId, "Access ID") { accessId = it }
    Field(secret, "Access Secret", secret = true) { secret = it }
    ChipRow(TuyaRegion.entries, region, { it.name }) { region = it }
    Button(onClick = { viewModel.connectTuya(accessId, secret, region) }, enabled = !state.busy) {
        Text("Probar y listar dispositivos")
    }
    if (state.tuyaDevices.isNotEmpty()) {
        state.tuyaDevices.forEach { device ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = device.id !in excluded,
                    onCheckedChange = { excluded = if (it) excluded - device.id else excluded + device.id }
                )
                Column {
                    Text(device.name)
                    Text("${device.category} · ${if (device.online) "en línea" else "sin conexión"}", color = TextMuted)
                }
            }
        }
        Text("Habitación")
        RoomPicker(rooms, roomId) { roomId = it }
        Button(
            onClick = { viewModel.importTuya(state.tuyaDevices.filter { it.id !in excluded }, roomId) },
            enabled = !state.busy
        ) { Text("Importar seleccionados") }
    }
}

@Composable
private fun XiaomiForm(state: AddState, rooms: List<HomeRoom>, viewModel: AddDeviceViewModel) {
    var ip by rememberSaveable { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("Dispositivo Xiaomi") }
    var type by rememberSaveable { mutableStateOf(DeviceType.PLUG) }
    var roomId by rememberSaveable { mutableStateOf<Long?>(null) }
    var profile by rememberSaveable { mutableStateOf("classic") }

    GlassCard(Modifier.fillMaxWidth()) {
        Text("Dónde obtener el token", fontWeight = FontWeight.Bold)
        Text(
            "1. Añade el dispositivo en la app Mi Home.\n" +
                "2. En un ordenador ejecuta la herramienta \"Xiaomi Cloud Tokens Extractor\" (GitHub, PiotrMachowski).\n" +
                "3. Inicia sesión con tu cuenta Mi y elige tu región.\n" +
                "4. Copia la IP y el TOKEN (32 caracteres) del dispositivo.\n" +
                "El token cambia si vuelves a emparejar el dispositivo.",
            color = TextMuted
        )
    }
    IpFinder(state, Ecosystem.XIAOMI, viewModel, ip) { ip = it }
    Field(token, "Token (32 caracteres hex)", secret = true) { token = it }
    Field(name, "Nombre") { name = it }
    Text("Protocolo (si uno no responde, prueba el otro)")
    ChipRow(listOf("classic", "miot"), profile, { if (it == "miot") "MIoT (modelos nuevos)" else "Clásico miio" }) { profile = it }
    TypeAndRoom(listOf(DeviceType.LIGHT, DeviceType.STRIP, DeviceType.PLUG), type, { type = it }, rooms, roomId) { roomId = it }
    Actions(state.busy, { viewModel.testMiio(ip, token) }) {
        viewModel.save(Ecosystem.XIAOMI, name, type, roomId, ip, JSONObject().put("profile", profile).toString(), token)
    }
}

@Composable
private fun WebhookForm(state: AddState, rooms: List<HomeRoom>, viewModel: AddDeviceViewModel) {
    var mode by rememberSaveable { mutableStateOf(Ecosystem.HTTP) }
    var name by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(DeviceType.BUTTON) }
    var roomId by rememberSaveable { mutableStateOf<Long?>(null) }
    var secret by remember { mutableStateOf("") }
    val values = remember { mutableStateOf(mapOf("method" to "GET", "onPayload" to "ON", "offPayload" to "OFF")) }

    fun value(key: String) = values.value[key].orEmpty()

    @Composable
    fun input(key: String, label: String) {
        Field(value(key), label) { values.value = values.value + (key to it) }
    }

    fun config() = JSONObject().apply {
        values.value.forEach { (k, v) -> if (v.isNotBlank()) put(k, v.trim()) }
    }.toString()

    ChipRow(listOf(Ecosystem.HTTP, Ecosystem.MQTT), mode, { it.label }) { mode = it }
    Field(name, "Nombre") { name = it }
    TypeAndRoom(
        listOf(DeviceType.BUTTON, DeviceType.LIGHT, DeviceType.STRIP, DeviceType.PLUG, DeviceType.TV),
        type, { type = it }, rooms, roomId
    ) { roomId = it }

    if (mode == Ecosystem.HTTP) {
        Text("Método")
        ChipRow(listOf("GET", "POST"), value("method"), { it }) { values.value = values.value + ("method" to it) }
        input("onUrl", "URL encender / acción")
        input("offUrl", "URL apagar (opcional)")
        if (value("method") == "POST") {
            input("onBody", "Cuerpo al encender")
            input("offBody", "Cuerpo al apagar")
        }
        if (type.isLight) {
            input("brightnessUrl", "URL brillo, usa {value}")
            input("colorUrl", "URL color, usa {r} {g} {b} o {hex}")
            input("tempUrl", "URL blanco, usa {kelvin}")
            if (value("method") == "POST") {
                input("brightnessBody", "Cuerpo brillo")
                input("colorBody", "Cuerpo color")
                input("tempBody", "Cuerpo blanco")
            }
        }
        input("statusUrl", "URL de estado (opcional)")
        input("statusOnText", "Texto que indica encendido (por defecto \"on\")")
        Field(secret, "Cabecera Authorization (opcional)", secret = true) { secret = it }
        Text(
            "Home Assistant: POST a http://IP:8123/api/services/switch/turn_on, cuerpo " +
                "{\"entity_id\":\"switch.x\"} y cabecera Bearer TOKEN.",
            color = TextMuted
        )
        Actions(state.busy, { viewModel.testHttp(value("statusUrl").ifBlank { value("onUrl") }, secret) }) {
            viewModel.save(Ecosystem.HTTP, name, type, roomId, value("onUrl"), config(), secret)
        }
        Text("Ojo: si no hay URL de estado, \"Probar\" llama a la URL de encendido por GET.", color = TextMuted)
    } else {
        var broker by rememberSaveable { mutableStateOf("") }
        Field(broker, "Broker host:puerto (ej. 192.168.1.10:1883)") { broker = it }
        input("user", "Usuario (opcional)")
        Field(secret, "Contraseña (opcional)", secret = true) { secret = it }
        input("topic", "Topic de encendido (ej. cmnd/enchufe/POWER)")
        input("onPayload", "Mensaje encender")
        input("offPayload", "Mensaje apagar")
        if (type.isLight) {
            input("brightnessTopic", "Topic de brillo (opcional)")
            input("colorTopic", "Topic de color r,g,b (opcional)")
            input("tempTopic", "Topic de blanco en K (opcional)")
        }
        Button(
            onClick = { viewModel.save(Ecosystem.MQTT, name, type, roomId, broker, config(), secret) },
            enabled = !state.busy && value("topic").isNotBlank()
        ) { Text("Guardar") }
    }

    LaunchedEffect(mode) { secret = "" }
}
