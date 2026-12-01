package com.admknight.veylroute

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The existing routing_settings keys remain the application/service contract. */
object ConnectionSettings {
    const val APPEARANCE = "appearance_mode"
    const val LAST_TRANSPORT = "last_observed_bridge_transport"
    fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(VeylVpnService.PREFS, Context.MODE_PRIVATE)
    fun appearance(p: SharedPreferences): Appearance = p.getString(APPEARANCE, null)?.let { runCatching { Appearance.valueOf(it) }.getOrNull() }
        ?: if (p.contains("light_theme")) if (p.getBoolean("light_theme", false)) Appearance.LIGHT else Appearance.DARK else Appearance.SYSTEM
    fun network(p: SharedPreferences): NetworkPolicy = NetworkPolicy(
        DnsMode.parse(p.getString(NetworkPolicy.DNS_PREF, DnsMode.MAPPED.name) ?: DnsMode.MAPPED.name),
        NetworkPolicy.hosts(p.getString(NetworkPolicy.HOST_PREF, "") ?: ""),
        p.getString(NetworkPolicy.CUSTOM_DOH_PREF, null)?.takeIf { it.isNotBlank() },
        p.getBoolean(NetworkPolicy.ADS_PREF, false))
    fun read(context: Context): ConnectionPreferences {
        val p = prefs(context)
        val network = network(p)
        val bridges = BridgeStore.load(context)
        return ConnectionPreferences(
            RoutingPolicy.countries(p.getString(VeylVpnService.EXITS, "") ?: ""),
            p.getBoolean(VeylVpnService.RANDOM_EXIT, false),
            p.getString(VeylVpnService.ROUTING_MODE, RoutingPolicy.SYSTEM_WIDE) ?: RoutingPolicy.SYSTEM_WIDE,
            p.getStringSet(VeylVpnService.BYPASS, emptySet())?.toSet() ?: emptySet(),
            p.getStringSet(VeylVpnService.TOR_APPS, emptySet())?.toSet() ?: emptySet(),
            network.dns, network.customDoh.orEmpty(), network.bypass, bridges.mode, bridges.lines,
            p.getBoolean(VeylVpnService.AUTO_RECONNECT, true),
            RotationPolicy.validate(p.getInt(RotationPolicy.PREF, 0)), appearance(p)
        ).validated(context.packageName)
    }
    /** All current-session settings commit together; no partial profile application. */
    fun apply(context: Context, snapshot: ConnectionPreferences) {
        check(!SessionState.status.value.active) { "Stop VPN before changing the connection profile." }
        val s = snapshot.validated(context.packageName)
        val active = if (s.routingMode == RoutingPolicy.SELECTED_APPS) s.torApps else s.bypassApps
        active.forEach { context.packageManager.getApplicationInfo(it, 0) }
        val edit = prefs(context).edit()
            .putString(VeylVpnService.EXITS, s.exits.sorted().joinToString(","))
            .putBoolean(VeylVpnService.RANDOM_EXIT, s.randomExit)
            .putString(VeylVpnService.ROUTING_MODE, s.routingMode)
            .putStringSet(VeylVpnService.BYPASS, s.bypassApps)
            .putStringSet(VeylVpnService.TOR_APPS, s.torApps)
            .putString(NetworkPolicy.DNS_PREF, s.dns.name)
            .putString(NetworkPolicy.CUSTOM_DOH_PREF, s.customDoh)
            .putString(NetworkPolicy.HOST_PREF, s.hosts.sorted().joinToString("\n"))
            .putBoolean(VeylVpnService.AUTO_RECONNECT, s.reconnect)
            .putInt(RotationPolicy.PREF, s.rotation)
            .putString(APPEARANCE, s.appearance.name)
        BridgeStore.writeToEditor(edit, s.bridgeMode, s.bridgeLines.joinToString("\n"))
        check(edit.commit()) { "Could not apply settings." }
    }
}

/** Local profiles include private bridges only inside AES-GCM ciphertext in private preferences. */
object ProfileStore {
    private const val STORE = "veylroute_profiles_v1"
    private const val KEY_ALIAS = "veylroute.profile.v1"
    private fun validName(name: String): String = name.trim().also {
        require(it.length in 1..40 && it.all { c -> c.isLetterOrDigit() || c in " _-." } && it.any(Char::isLetterOrDigit)) { "Use a profile name up to 40 letters, numbers, spaces, dots, dashes or underscores." }
    }
    private fun prefs(context: Context) = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "Profile encryption key is unavailable." }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return generator.generateKey()
    }
    private fun aad(name: String) = ("com.admknight.veylroute.profile.v1:" + name).toByteArray(Charsets.UTF_8)
    @Synchronized fun names(context: Context): List<String> = prefs(context).all.keys.sortedBy { it.lowercase(java.util.Locale.ROOT) }
    @Synchronized fun save(context: Context, name: String, snapshot: ConnectionPreferences) {
        val n = validName(name)
        val p = prefs(context)
        val existing = names(context)
        require(existing.none { it.equals(n, true) }) { "A profile with that name already exists." }
        require(existing.size < 32) { "Remove a profile before saving another." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true)); check(cipher.iv.size == 12)
        cipher.updateAAD(aad(n))
        val bytes = SettingsCodec.encode(snapshot.validated(context.packageName), includePrivate = true).toByteArray(Charsets.UTF_8)
        val encrypted = cipher.iv + cipher.doFinal(bytes)
        check(p.edit().putString(n, Base64.getEncoder().encodeToString(encrypted)).commit()) { "Could not save profile." }
    }
    @Synchronized fun load(context: Context, name: String): ConnectionPreferences {
        val n = validName(name)
        val value = requireNotNull(prefs(context).getString(n, null)) { "Profile is unavailable." }
        val bytes = Base64.getDecoder().decode(value)
        require(bytes.size in 29..(SettingsCodec.MAX_BYTES+28))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        cipher.updateAAD(aad(n))
        return SettingsCodec.decode(cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8), emptyList(), context.packageName, allowPrivate = true)
    }
    @Synchronized fun remove(context: Context, name: String) {
        check(prefs(context).edit().remove(validName(name)).commit()) { "Could not remove profile." }
    }
}
