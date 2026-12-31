package com.saxa.domoticahub.net

import org.json.JSONObject

/** Mensajes JSON de las bombillas WiZ (UDP 38899). Sin dependencias de Android. */
object WizProtocol {
    const val PORT = 38899

    fun getPilot(): String = """{"method":"getPilot","params":{}}"""

    fun power(on: Boolean): String = setPilot(JSONObject().put("state", on))

    /** WiZ solo admite dimming entre 10 y 100. */
    fun brightness(percent: Int): String =
        setPilot(JSONObject().put("state", true).put("dimming", percent.coerceIn(10, 100)))

    fun color(rgb: Int): String = setPilot(
        JSONObject().put("state", true)
            .put("r", (rgb shr 16) and 0xFF)
            .put("g", (rgb shr 8) and 0xFF)
            .put("b", rgb and 0xFF)
    )

    fun whiteTemp(kelvin: Int): String =
        setPilot(JSONObject().put("state", true).put("temp", kelvin.coerceIn(2200, 6500)))

    private fun setPilot(params: JSONObject): String =
        JSONObject().put("method", "setPilot").put("params", params).toString()

    data class Pilot(
        val mac: String,
        val isOn: Boolean,
        val brightness: Int?,
        val color: Int?,
        val temp: Int?
    )

    fun parsePilot(json: String): Pilot? {
        val result = runCatching { JSONObject(json).optJSONObject("result") }.getOrNull() ?: return null
        if (!result.has("state")) return null
        val color = if (result.has("r")) {
            (result.optInt("r") shl 16) or (result.optInt("g") shl 8) or result.optInt("b")
        } else null
        return Pilot(
            mac = result.optString("mac"),
            isOn = result.optBoolean("state"),
            brightness = if (result.has("dimming")) result.optInt("dimming") else null,
            color = color,
            temp = if (result.has("temp")) result.optInt("temp") else null
        )
    }

    fun isSuccess(json: String): Boolean = runCatching {
        JSONObject(json).optJSONObject("result")?.optBoolean("success") == true
    }.getOrDefault(false)
}
