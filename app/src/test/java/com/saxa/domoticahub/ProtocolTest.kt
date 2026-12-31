package com.saxa.domoticahub

import com.saxa.domoticahub.backup.BackupCrypto
import com.saxa.domoticahub.net.MiioProtocol
import com.saxa.domoticahub.net.MqttPublisher
import com.saxa.domoticahub.net.TuyaMapping
import com.saxa.domoticahub.net.TuyaSigner
import com.saxa.domoticahub.net.WizProtocol
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProtocolTest {

    @Test
    fun hmacMatchesKnownVector() {
        assertEquals(
            "F7BC83F430538424B13298E6AA6FB143EF4D59A14946175997479DBC2D1A3CD8",
            TuyaSigner.hmacSha256Upper("The quick brown fox jumps over the lazy dog", "key")
        )
    }

    @Test
    fun tuyaStringToSignSortsQuery() {
        val url = TuyaSigner.canonicalUrl("/v1.0/x", mapOf("size" to "50", "last_row_key" to "a"))
        assertEquals("/v1.0/x?last_row_key=a&size=50", url)
        assertEquals(
            "GET\ne3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855\n\n$url",
            TuyaSigner.stringToSign("get", url, "")
        )
    }

    @Test
    fun tuyaColorRoundTrip() {
        listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFFFFFF).forEach { rgb ->
            val (h, s, v) = TuyaMapping.rgbToHsv(rgb)
            assertEquals(rgb, TuyaMapping.hsvToRgb(h, s, v))
        }
    }

    @Test
    fun wizMessages() {
        val color = JSONObject(WizProtocol.color(0xFF8000)).getJSONObject("params")
        assertEquals(255, color.getInt("r"))
        assertEquals(128, color.getInt("g"))
        assertEquals(10, JSONObject(WizProtocol.brightness(1)).getJSONObject("params").getInt("dimming"))
        val pilot = WizProtocol.parsePilot("""{"result":{"mac":"a1","state":true,"dimming":40,"temp":2700}}""")!!
        assertEquals(40, pilot.brightness)
        assertEquals(2700, pilot.temp)
    }

    @Test
    fun miioEncodesAndDecodes() {
        val token = MiioProtocol.parseToken("00112233445566778899aabbccddeeff")
        val json = """{"id":1,"method":"miIO.info","params":[]}"""
        val packet = MiioProtocol.encode(MiioProtocol.Hello(1234, 99), token, json)
        assertEquals(json, MiioProtocol.decode(token, packet))
        assertEquals(MiioProtocol.Hello(1234, 100), MiioProtocol.parseHello(packet))
        assertThrows(IllegalArgumentException::class.java) { MiioProtocol.parseToken("abc") }
    }

    @Test
    fun mqttPublishFrame() {
        assertArrayEquals(
            byteArrayOf(0x30, 5, 0, 1, 'a'.code.toByte(), 'O'.code.toByte(), 'N'.code.toByte()),
            MqttPublisher.publishPacket("a", "ON")
        )
    }

    @Test
    fun backupEncryption() {
        val box = BackupCrypto.encrypt("secreto", "contraseña-larga")
        assertEquals("secreto", BackupCrypto.decrypt(box, "contraseña-larga"))
        assertThrows(Exception::class.java) { BackupCrypto.decrypt(box, "otra-contraseña") }
    }
}
