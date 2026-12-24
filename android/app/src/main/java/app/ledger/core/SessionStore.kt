package app.ledger.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the server session token encrypted with an AES-256-GCM key that lives in the
 * Android Keystore and never leaves it. The ciphertext sits in app-private preferences,
 * which are excluded from backups (see backup rules), so the token stays on this phone.
 */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("ledger_session", Context.MODE_PRIVATE)

    fun load(): StoredSession? {
        val blob = prefs.getString(KEY_BLOB, null) ?: return null
        val expiresAt = prefs.getLong(KEY_EXPIRES, 0)
        if (expiresAt != 0L && expiresAt <= System.currentTimeMillis()) return null
        return runCatching {
            val bytes = Base64.decode(blob, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            val token = String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
            StoredSession(token, prefs.getString(KEY_USER, null), expiresAt)
        }.getOrElse {
            clear()
            null
        }
    }

    fun save(token: String, userId: String, expiresInSeconds: Long) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(KEY_BLOB, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_USER, userId)
            .putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresInSeconds * 1000)
            .apply()
    }

    fun lastUserId(): String? = prefs.getString(KEY_USER, null)

    fun clear() {
        prefs.edit().remove(KEY_BLOB).remove(KEY_EXPIRES).apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ALIAS = "ledger_session_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val KEY_BLOB = "token"
        const val KEY_USER = "user_id"
        const val KEY_EXPIRES = "expires_at"
    }
}

data class StoredSession(val token: String, val userId: String?, val expiresAt: Long)
