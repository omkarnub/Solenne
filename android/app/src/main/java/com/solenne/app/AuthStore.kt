package com.solenne.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore by preferencesDataStore(name = "solenne_auth")

data class SavedPairing(
    val host: String,
    val token: String,
    val certFp: String,
    val deviceId: String = "",
    val expiresAtMs: Long = 0L,
)

class AuthStore(private val context: Context) {
    private val keyHost = stringPreferencesKey("host")
    private val keyTokenLegacy = stringPreferencesKey("token")
    private val keyTokenEnc = stringPreferencesKey("token_enc")
    private val keyCertFp = stringPreferencesKey("cert_fp")
    private val keyDeviceIdEnc = stringPreferencesKey("device_id_enc")
    private val keyExpiresAtEnc = stringPreferencesKey("expires_at_ms_enc")

    private fun deleteKeyAlias() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) {
                ks.deleteEntry(KEY_ALIAS)
            }
        }
    }

    private fun generateKey(): SecretKey {
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return gen.generateKey()
    }

    private fun getOrCreateKey(forceRecreate: Boolean = false): SecretKey? = try {
        if (forceRecreate) {
            deleteKeyAlias()
            generateKey()
        } else {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            existing ?: generateKey()
        }
    } catch (_: KeyPermanentlyInvalidatedException) {
        deleteKeyAlias()
        runCatching { generateKey() }.getOrNull()
    } catch (_: UnrecoverableKeyException) {
        deleteKeyAlias()
        runCatching { generateKey() }.getOrNull()
    } catch (_: InvalidKeyException) {
        deleteKeyAlias()
        runCatching { generateKey() }.getOrNull()
    } catch (_: Throwable) {
        null
    }

    private fun isRecoverableKeyError(t: Throwable): Boolean =
        t is KeyPermanentlyInvalidatedException ||
            t is UnrecoverableKeyException ||
            t is InvalidKeyException

    private fun encrypt(plaintext: String, allowRecreate: Boolean = true): String? {
        return try {
            val key = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val ctBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val ctB64 = Base64.encodeToString(ctBytes, Base64.NO_WRAP)
            "$ENC_PREFIX$ivB64:$ctB64"
        } catch (t: Throwable) {
            if (allowRecreate && isRecoverableKeyError(t)) {
                deleteKeyAlias()
                val fresh = getOrCreateKey(forceRecreate = true) ?: return null
                return runCatching {
                    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                    cipher.init(Cipher.ENCRYPT_MODE, fresh)
                    val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
                    val ctBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
                    val ctB64 = Base64.encodeToString(ctBytes, Base64.NO_WRAP)
                    "$ENC_PREFIX$ivB64:$ctB64"
                }.getOrNull()
            }
            null
        }
    }

    private fun decrypt(encoded: String): String? {
        return try {
            if (!encoded.startsWith(ENC_PREFIX)) return null
            val payload = encoded.removePrefix(ENC_PREFIX)
            val sep = payload.indexOf(':')
            if (sep <= 0 || sep >= payload.lastIndex) return null
            val iv = Base64.decode(payload.substring(0, sep), Base64.NO_WRAP)
            val ct = Base64.decode(payload.substring(sep + 1), Base64.NO_WRAP)
            val key = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (t: Throwable) {
            if (isRecoverableKeyError(t)) {
                deleteKeyAlias()
            }
            null
        }
    }

    suspend fun load(): SavedPairing? {
        val prefs = runCatching { context.dataStore.data.first() }.getOrNull() ?: return null
        val host = prefs[keyHost]?.takeIf { SolenneSecurityUtils.isValidSolenneHost(it) } ?: return null
        val fp = prefs[keyCertFp]?.lowercase()?.takeIf { SolenneSecurityUtils.isValidHex64(it) } ?: return null

        val encToken = prefs[keyTokenEnc]
        val token: String = if (!encToken.isNullOrBlank()) {
            decrypt(encToken) ?: run {
                clear()
                return null
            }
        } else {
            val legacy = prefs[keyTokenLegacy]?.takeIf { it.isNotBlank() } ?: return null
            val reEncrypted = encrypt(legacy)
            if (reEncrypted != null) {
                runCatching {
                    context.dataStore.edit {
                        it[keyTokenEnc] = reEncrypted
                        it.remove(keyTokenLegacy)
                    }
                }
            }
            legacy
        }
        if (token.isBlank()) {
            clear()
            return null
        }

        val deviceId = prefs[keyDeviceIdEnc]?.let { decrypt(it) }.orEmpty()
        val expiresAtMs = prefs[keyExpiresAtEnc]?.let { decrypt(it) }?.toLongOrNull() ?: 0L
        return SavedPairing(
            host = host,
            token = token,
            certFp = fp,
            deviceId = deviceId,
            expiresAtMs = expiresAtMs,
        )
    }

    suspend fun save(pairing: SavedPairing): Boolean {
        var tokenEnc = encrypt(pairing.token)
        if (tokenEnc == null) {
            // One-shot recovery: regenerate the keystore key and retry save once.
            deleteKeyAlias()
            getOrCreateKey(forceRecreate = true) ?: return false
            tokenEnc = encrypt(pairing.token, allowRecreate = false) ?: return false
        }
        val deviceEnc = if (pairing.deviceId.isNotBlank()) encrypt(pairing.deviceId, allowRecreate = false) else null
        val expiresEnc = if (pairing.expiresAtMs > 0L) encrypt(pairing.expiresAtMs.toString(), allowRecreate = false) else null
        return runCatching {
            context.dataStore.edit {
                it[keyHost] = pairing.host
                it[keyCertFp] = pairing.certFp.lowercase()
                it[keyTokenEnc] = tokenEnc
                it.remove(keyTokenLegacy)
                if (deviceEnc != null) it[keyDeviceIdEnc] = deviceEnc else it.remove(keyDeviceIdEnc)
                if (expiresEnc != null) it[keyExpiresAtEnc] = expiresEnc else it.remove(keyExpiresAtEnc)
            }
            true
        }.getOrDefault(false)
    }

    suspend fun updateHost(host: String) {
        if (!SolenneSecurityUtils.isValidSolenneHost(host)) return
        runCatching { context.dataStore.edit { it[keyHost] = host } }
    }

    suspend fun clear() {
        runCatching { context.dataStore.edit { it.clear() } }
        deleteKeyAlias()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "solenne_auth_key_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val ENC_PREFIX = "v1:"
    }
}
