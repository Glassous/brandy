package com.glassous.brandy.core.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val _token = MutableStateFlow(runCatching { decrypt(prefs.getString("token", null)) }.getOrNull())
    val token: StateFlow<String?> = _token

    fun current(): String? = _token.value

    fun save(token: String) {
        prefs.edit().putString("token", encrypt(token)).apply()
        _token.value = token
    }

    fun clear() {
        prefs.edit().remove("token").remove("transfer").apply()
        _token.value = null
    }

    fun saveTransfer(value: String) {
        prefs.edit().putString("transfer", encrypt(value)).apply()
    }

    fun transfer(): String? = runCatching { decrypt(prefs.getString("transfer", null)) }.getOrNull()

    private fun encrypt(token: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String?): String? {
        if (encoded == null) return null
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }

    private fun key(): SecretKey {
        val alias = "brandy.session"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
}

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val _themeMode = MutableStateFlow(prefs.getString("theme", "system") ?: "system")
    val themeMode: StateFlow<String> = _themeMode
    private val _liquidGlassEnabled = MutableStateFlow(prefs.getBoolean("liquid_glass", true))
    val liquidGlassEnabled: StateFlow<Boolean> = _liquidGlassEnabled
    private val _autoFloatOnBack = MutableStateFlow(prefs.getBoolean("preview_auto_float", true))
    val autoFloatOnBack: StateFlow<Boolean> = _autoFloatOnBack
    private val _largeFileThresholdMb = MutableStateFlow(prefs.getInt("preview_large_file_mb", 20))
    val largeFileThresholdMb: StateFlow<Int> = _largeFileThresholdMb
    private val _liveUpdateMediaChipEnabled = MutableStateFlow(prefs.getBoolean("preview_live_update_chip", true))
    val liveUpdateMediaChipEnabled: StateFlow<Boolean> = _liveUpdateMediaChipEnabled
    private val _videoBackgroundAudioEnabled = MutableStateFlow(prefs.getBoolean("preview_video_bg_audio", true))
    val videoBackgroundAudioEnabled: StateFlow<Boolean> = _videoBackgroundAudioEnabled

    fun setTheme(value: String) {
        prefs.edit().putString("theme", value).apply()
        _themeMode.value = value
    }

    fun setLiquidGlassEnabled(value: Boolean) {
        prefs.edit().putBoolean("liquid_glass", value).apply()
        _liquidGlassEnabled.value = value
    }

    fun setAutoFloatOnBack(value: Boolean) {
        prefs.edit().putBoolean("preview_auto_float", value).apply()
        _autoFloatOnBack.value = value
    }

    fun setLargeFileThresholdMb(value: Int) {
        prefs.edit().putInt("preview_large_file_mb", value).apply()
        _largeFileThresholdMb.value = value
    }

    fun setLiveUpdateMediaChipEnabled(value: Boolean) {
        prefs.edit().putBoolean("preview_live_update_chip", value).apply()
        _liveUpdateMediaChipEnabled.value = value
    }

    fun setVideoBackgroundAudioEnabled(value: Boolean) {
        prefs.edit().putBoolean("preview_video_bg_audio", value).apply()
        _videoBackgroundAudioEnabled.value = value
    }
}
