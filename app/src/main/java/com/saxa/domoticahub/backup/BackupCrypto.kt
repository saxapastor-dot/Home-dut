package com.saxa.domoticahub.backup

import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Cifrado de las credenciales exportadas: PBKDF2-HMAC-SHA256 + AES-256-GCM. */
object BackupCrypto {
    private const val ITERATIONS = 210_000

    fun encrypt(plain: String, password: String): JSONObject {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val data = cipher(Cipher.ENCRYPT_MODE, password, salt, iv).doFinal(plain.toByteArray(Charsets.UTF_8))
        val encoder = Base64.getEncoder()
        return JSONObject()
            .put("salt", encoder.encodeToString(salt))
            .put("iv", encoder.encodeToString(iv))
            .put("data", encoder.encodeToString(data))
    }

    /** Lanza una excepción si la contraseña es incorrecta o los datos se han alterado. */
    fun decrypt(box: JSONObject, password: String): String {
        val decoder = Base64.getDecoder()
        val cipher = cipher(
            Cipher.DECRYPT_MODE, password,
            decoder.decode(box.getString("salt")), decoder.decode(box.getString("iv"))
        )
        return String(cipher.doFinal(decoder.decode(box.getString("data"))), Charsets.UTF_8)
    }

    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        }
    }
}
