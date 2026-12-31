package com.saxa.domoticahub.net

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/** Traducción entre los "data points" de Tuya y los valores de la app. */
object TuyaMapping {

    fun switchCode(codes: Set<String>): String? =
        listOf("switch_led", "switch_1", "switch", "led_switch").firstOrNull { it in codes }

    fun brightnessCommand(codes: Set<String>, percent: Int): Pair<String, Any>? {
        val p = percent.coerceIn(1, 100)
        return when {
            "bright_value_v2" in codes -> "bright_value_v2" to (p * 10).coerceIn(10, 1000)
            "bright_value" in codes -> "bright_value" to (25 + (p - 1) * 230 / 99)
            else -> null
        }
    }

    fun brightnessPercent(status: Map<String, Any>): Int? {
        (status["bright_value_v2"] as? Number)?.let { return (it.toInt() / 10).coerceIn(1, 100) }
        (status["bright_value"] as? Number)?.let { return (1 + (it.toInt() - 25) * 99 / 230).coerceIn(1, 100) }
        return null
    }

    fun colorCode(codes: Set<String>): String? =
        listOf("colour_data_v2", "colour_data").firstOrNull { it in codes }

    fun colorValue(code: String, rgb: Int, brightness: Int): JSONObject {
        val (h, s, _) = rgbToHsv(rgb)
        val max = if (code == "colour_data_v2") 1000 else 255
        return JSONObject()
            .put("h", h.roundToInt())
            .put("s", (s * max).roundToInt())
            .put("v", (brightness.coerceIn(1, 100) * max / 100).coerceAtLeast(1))
    }

    fun tempCommand(codes: Set<String>, kelvin: Int): Pair<String, Any>? {
        val ratio = (kelvin.coerceIn(2700, 6500) - 2700) / 3800f
        return when {
            "temp_value_v2" in codes -> "temp_value_v2" to (ratio * 1000).roundToInt()
            "temp_value" in codes -> "temp_value" to (ratio * 255).roundToInt()
            else -> null
        }
    }

    /** Devuelve tono 0..360, saturación 0..1 y valor 0..1. */
    fun rgbToHsv(rgb: Int): Triple<Float, Float, Float> {
        val r = ((rgb shr 16) and 0xFF) / 255f
        val g = ((rgb shr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val delta = max - minOf(r, g, b)
        var h = when {
            delta == 0f -> 0f
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }
        if (h < 0) h += 360f
        return Triple(h, if (max == 0f) 0f else delta / max, max)
    }

    fun hsvToRgb(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1 - abs((h / 60f) % 2 - 1))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt() % 6) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return (((r + m) * 255).roundToInt() shl 16) or
            (((g + m) * 255).roundToInt() shl 8) or
            ((b + m) * 255).roundToInt()
    }
}
