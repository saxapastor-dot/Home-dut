package com.saxa.domoticahub.net

import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Protocolo local miio de Xiaomi (UDP 54321, AES-128-CBC). Sin dependencias de Android. */
object MiioProtocol {
    const val PORT = 54321
    private const val MAGIC: Short = 0x2131
    private const val HEADER = 32

    data class Hello(val deviceId: Int, val stamp: Int)

    fun helloPacket(): ByteArray = ByteArray(HEADER) { 0xFF.toByte() }.also {
        it[0] = 0x21
        it[1] = 0x31
        it[2] = 0x00
        it[3] = 0x20
    }

    fun parseHello(data: ByteArray): Hello? {
        if (data.size < HEADER) return null
        val buffer = ByteBuffer.wrap(data)
        if (buffer.getShort(0) != MAGIC) return null
        return Hello(buffer.getInt(8), buffer.getInt(12))
    }

    fun parseToken(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.matches(Regex("[0-9a-fA-F]{32}"))) { "El token debe tener 32 caracteres hexadecimales" }
        return ByteArray(16) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun encode(hello: Hello, token: ByteArray, json: String): ByteArray {
        val encrypted = crypt(Cipher.ENCRYPT_MODE, token, json.toByteArray(Charsets.UTF_8))
        val header = ByteBuffer.allocate(16)
            .putShort(MAGIC)
            .putShort((HEADER + encrypted.size).toShort())
            .putInt(0)
            .putInt(hello.deviceId)
            .putInt(hello.stamp + 1)
            .array()
        val checksum = md5(header + token + encrypted)
        return header + checksum + encrypted
    }

    fun decode(token: ByteArray, data: ByteArray): String {
        require(data.size > HEADER) { "Respuesta miio vacía (¿token incorrecto?)" }
        val plain = crypt(Cipher.DECRYPT_MODE, token, data.copyOfRange(HEADER, data.size))
        return String(plain, Charsets.UTF_8).trimEnd('\u0000')
    }

    private fun crypt(mode: Int, token: ByteArray, input: ByteArray): ByteArray {
        val key = md5(token)
        val iv = md5(key + token)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(input)
    }

    private fun md5(bytes: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(bytes)
}
