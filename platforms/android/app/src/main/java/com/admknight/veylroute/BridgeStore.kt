package com.admknight.veylroute

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class BridgeSettings(val mode: String, val lines: List<String>)

object BridgeStore {
    private const val ALIAS = "veylroute.bridge.v1"
    private const val MODE = "bridge_connection_mode"
    private const val PAYLOAD = "bridge_encrypted_payload"
    private val aad = "com.admknight.veylroute.bridge.v1".toByteArray(Charsets.UTF_8)

    private fun key(create: Boolean): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "Bridge storage key is unavailable." }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return generator.generateKey()
    }

    @Synchronized fun load(context: Context): BridgeSettings {
        val prefs = context.getSharedPreferences(VeylVpnService.PREFS, Context.MODE_PRIVATE)
        val mode = prefs.getString(MODE, BridgePolicy.AUTO) ?: BridgePolicy.AUTO
        val stored = prefs.getString(PAYLOAD, null)
        val lines = if (stored == null) emptyList() else {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            require(bytes.size > 28)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            cipher.updateAAD(aad)
            BridgePolicy.parse(cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8))
        }
        BridgePolicy.validateMode(mode, lines)
        return BridgeSettings(mode, lines)
    }

    @Synchronized fun writeToEditor(editor: SharedPreferences.Editor, mode: String, text: String): BridgeSettings {
        val lines = BridgePolicy.parse(text)
        BridgePolicy.validateMode(mode, lines)
        editor.putString(MODE, mode)
        if (lines.isEmpty()) editor.remove(PAYLOAD) else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            check(cipher.iv.size == 12)
            cipher.updateAAD(aad)
            val encrypted = cipher.doFinal(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
            editor.putString(PAYLOAD, Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP))
        }
        return BridgeSettings(mode, lines)
    }

    @Synchronized fun save(context: Context, mode: String, text: String): BridgeSettings {
        val editor = context.getSharedPreferences(VeylVpnService.PREFS, Context.MODE_PRIVATE).edit()
        val result = writeToEditor(editor, mode, text)
        check(editor.commit()) { "Could not save bridge settings." }
        return result
    }
}
