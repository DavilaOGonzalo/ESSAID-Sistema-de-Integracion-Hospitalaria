package com.essaid.user.data.remote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.essaid.user.BuildConfig
import com.essaid.user.domain.model.AuthSession
import com.google.gson.Gson
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-GCM ciphertext only; the encryption key never leaves Android Keystore. */
object SessionVault {
    private const val KEY = "essaid.session.aes.v1"
    private var context: Context? = null
    private var session: AuthSession? = null
    var onSessionChanged: ((AuthSession?) -> Unit)? = null
    private val gson = Gson()

    @Synchronized fun initialize(context: Context): AuthSession? {
        this.context = context.applicationContext
        session = runCatching {
            val encoded = context.getSharedPreferences("secure_session", Context.MODE_PRIVATE).getString("ciphertext", null) ?: return@runCatching null
            val parts = encoded.split(':')
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            val plaintext = cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP))
            gson.fromJson(String(plaintext, Charsets.UTF_8), AuthSession::class.java)
        }.getOrNull()
        if (session?.refreshToken?.let { expiration(it) <= System.currentTimeMillis() } == true) save(null)
        return session
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    @Synchronized fun save(value: AuthSession?) {
        if(context==null)return
        session = value
        val prefs = context?.getSharedPreferences("secure_session", Context.MODE_PRIVATE) ?: return
        if (value == null) { prefs.edit().clear().commit(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(gson.toJson(value).toByteArray(Charsets.UTF_8))
        prefs.edit().putString("ciphertext", Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()
    }

    private fun claims(token: String): JSONObject = runCatching {
        JSONObject(String(Base64.decode(token.split('.')[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), Charsets.UTF_8))
    }.getOrDefault(JSONObject())

    private fun expiration(token: String): Long = claims(token).optLong("exp", 0) * 1000

    /** Called on repository IO dispatchers. A synchronized refresh prevents token-rotation races. */
    @Synchronized fun validToken(candidate: String): String {
        val current = session ?: return candidate
        val refresh = current.refreshToken ?: run {
            if (expiration(current.token) <= System.currentTimeMillis()) { save(null); onSessionChanged?.invoke(null) }
            return candidate
        }
        if (claims(candidate).optString("user_id") != claims(current.token).optString("user_id")) return candidate
        if (expiration(current.token) > System.currentTimeMillis() + 30_000) return current.token
        val connection = (URL(BuildConfig.ESSAID_API_BASE_URL.trimEnd('/') + "/api/auth/token/refresh/").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
        }
        return try {
            connection.outputStream.use { it.write(JSONObject().put("refresh", refresh).toString().toByteArray()) }
            when (connection.responseCode) {
                200 -> {
                    val data = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val updated = current.copy(token = data.getString("access"), refreshToken = data.optString("refresh", refresh))
                    save(updated); onSessionChanged?.invoke(updated); updated.token
                }
                400, 401, 403 -> { save(null); onSessionChanged?.invoke(null); candidate }
                else -> candidate
            }
        } catch (_: Exception) { candidate } finally { connection.disconnect() }
    }

    fun revoke(refresh: String?) {
        if (refresh.isNullOrBlank()) return
        val connection = (URL(BuildConfig.ESSAID_API_BASE_URL.trimEnd('/') + "/api/auth/logout/").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 5_000; readTimeout = 5_000
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            connection.outputStream.use { it.write(JSONObject().put("refresh", refresh).toString().toByteArray()) }
            connection.responseCode
        } finally { connection.disconnect() }
    }
}
