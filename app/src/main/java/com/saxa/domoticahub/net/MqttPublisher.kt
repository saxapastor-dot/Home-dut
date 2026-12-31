package com.saxa.domoticahub.net

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

/** Cliente MQTT 3.1.1 mínimo: conecta, publica con QoS 0 y desconecta. Sin TLS. */
object MqttPublisher {

    fun publish(host: String, port: Int, user: String, password: String, topic: String, payload: String) {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 4000)
            socket.soTimeout = 4000
            val out = socket.getOutputStream()
            out.write(connectPacket("hub-" + UUID.randomUUID().toString().take(12), user, password))
            out.flush()
            val ack = ByteArray(4)
            DataInputStream(socket.getInputStream()).readFully(ack)
            if (ack[0] != 0x20.toByte() || ack[3] != 0.toByte()) {
                throw IOException("El broker MQTT rechazó la conexión (código ${ack[3]})")
            }
            out.write(publishPacket(topic, payload))
            out.write(byteArrayOf(0xE0.toByte(), 0))
            out.flush()
        }
    }

    fun connectPacket(clientId: String, user: String, password: String): ByteArray {
        val body = ByteArrayOutputStream()
        body.writeString("MQTT")
        body.write(4)
        var flags = 0x02
        if (user.isNotEmpty()) flags = flags or 0x80
        if (user.isNotEmpty() && password.isNotEmpty()) flags = flags or 0x40
        body.write(flags)
        body.write(0)
        body.write(30)
        body.writeString(clientId)
        if (user.isNotEmpty()) {
            body.writeString(user)
            if (password.isNotEmpty()) body.writeString(password)
        }
        return frame(0x10, body.toByteArray())
    }

    fun publishPacket(topic: String, payload: String): ByteArray {
        val body = ByteArrayOutputStream()
        body.writeString(topic)
        body.write(payload.toByteArray(Charsets.UTF_8))
        return frame(0x30, body.toByteArray())
    }

    private fun frame(type: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(type)
        var length = body.size
        do {
            var digit = length % 128
            length /= 128
            if (length > 0) digit = digit or 0x80
            out.write(digit)
        } while (length > 0)
        out.write(body)
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.writeString(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        write(bytes.size shr 8)
        write(bytes.size and 0xFF)
        write(bytes)
    }
}
