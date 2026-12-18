package com.josue.navajasuiza

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Credenciales cifradas con una clave del almacén seguro de Android (Keystore). */
class SecureStore(contexto: Context) {
    private val prefs = contexto.getSharedPreferences("navaja_suiza", Context.MODE_PRIVATE)

    private fun clave(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry("navaja_clave", null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder("navaja_clave", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun guardar(nombre: String, valor: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, clave())
        val cifrado = cipher.doFinal(valor.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(nombre + "_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(nombre, Base64.encodeToString(cifrado, Base64.NO_WRAP))
            .apply()
    }

    fun leer(nombre: String): String? {
        val iv = prefs.getString(nombre + "_iv", null) ?: return null
        val datos = prefs.getString(nombre, null) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(datos, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
    }

    fun guardarPin(pin: String) {
        val hash = MessageDigest.getInstance("SHA-256").digest(("navaja:" + pin).toByteArray())
        prefs.edit().putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP)).apply()
    }

    fun tienePin(): Boolean = prefs.contains("pin_hash")

    fun pinCorrecto(pin: String): Boolean {
        val guardado = prefs.getString("pin_hash", null) ?: return true
        val hash = MessageDigest.getInstance("SHA-256").digest(("navaja:" + pin).toByteArray())
        return MessageDigest.isEqual(Base64.decode(guardado, Base64.NO_WRAP), hash)
    }

    fun guardarHistorial(linea: String) {
        val actual = prefs.getString("historial", "") ?: ""
        val lineas = (listOf(linea) + actual.lines().filter { it.isNotEmpty() }).take(60)
        prefs.edit().putString("historial", lineas.joinToString("\n")).apply()
    }

    fun historial(): List<String> = (prefs.getString("historial", "") ?: "").lines().filter { it.isNotEmpty() }
}
