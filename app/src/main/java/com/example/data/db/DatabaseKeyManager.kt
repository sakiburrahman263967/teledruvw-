package com.example.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generates and persists a 32-byte random passphrase for SQLCipher,
 * wrapped with an AES-256-GCM key stored in Android Keystore.
 */
@Singleton
class DatabaseKeyManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val lock = Any()

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getOrCreateDatabasePassphrase(): ByteArray = synchronized(lock) {
        getOrCreateWrappedKey(
            keyAlias = KEY_ALIAS_DB,
            cipherPrefKey = KEY_ENCRYPTED_PASSPHRASE,
            ivPrefKey = KEY_DB_IV
        )
    }

    fun getOrCreateTdlibEncryptionKey(tdlibDbDir: java.io.File): ByteArray = synchronized(lock) {
        val hasStoredKey = prefs.contains(KEY_ENCRYPTED_TDLIB_KEY) && prefs.contains(KEY_TDLIB_IV)
        if (!hasStoredKey) {
            val legacyBinlog = java.io.File(tdlibDbDir, "td.binlog")
            if (legacyBinlog.exists() || prefs.getBoolean(KEY_USE_LEGACY_EMPTY_TDLIB, false)) {
                prefs.edit().putBoolean(KEY_USE_LEGACY_EMPTY_TDLIB, true).commit()
                return@synchronized ByteArray(0)
            }
        }
        getOrCreateWrappedKey(
            keyAlias = KEY_ALIAS_TDLIB,
            cipherPrefKey = KEY_ENCRYPTED_TDLIB_KEY,
            ivPrefKey = KEY_TDLIB_IV
        )
    }

    fun clearLegacyTdlibFlag() = synchronized(lock) {
        prefs.edit().remove(KEY_USE_LEGACY_EMPTY_TDLIB).commit()
    }

    private fun getOrCreateWrappedKey(
        keyAlias: String,
        cipherPrefKey: String,
        ivPrefKey: String
    ): ByteArray {
        val encodedCiphertext = prefs.getString(cipherPrefKey, null)
        val encodedIv = prefs.getString(ivPrefKey, null)

        if (encodedCiphertext != null && encodedIv != null) {
            runCatching {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                val iv = Base64.decode(encodedIv, Base64.NO_WRAP)
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(keyAlias), GCMParameterSpec(128, iv))
                return cipher.doFinal(Base64.decode(encodedCiphertext, Base64.NO_WRAP))
            }
        }
        prefs.getString("${cipherPrefKey}_fb", null)?.let { fb ->
            runCatching { return Base64.decode(fb, Base64.NO_WRAP) }
        }
        return generateAndStoreKey(keyAlias, cipherPrefKey, ivPrefKey)
    }

    private fun generateAndStoreKey(
        keyAlias: String,
        cipherPrefKey: String,
        ivPrefKey: String
    ): ByteArray {
        val rawKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey(keyAlias))
            val encrypted = cipher.doFinal(rawKey)
            val iv = cipher.iv
            prefs.edit()
                .putString(cipherPrefKey, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(ivPrefKey, Base64.encodeToString(iv, Base64.NO_WRAP))
                .commit()
            rawKey
        }.getOrElse {
            // Fallback: persist hex-encoded key in private prefs rather than losing it across restarts
            val fallback = Base64.encodeToString(rawKey, Base64.NO_WRAP)
            prefs.edit().putString("${cipherPrefKey}_fb", fallback).commit()
            rawKey
        }
    }

    private fun getOrCreateSecretKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS_DB = "teledruvw_sqlcipher_master_key"
        private const val KEY_ALIAS_TDLIB = "teledruvw_tdlib_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "teledruvw_keystore_vault"
        private const val KEY_ENCRYPTED_PASSPHRASE = "enc_db_passphrase"
        private const val KEY_DB_IV = "enc_db_iv"
        private const val KEY_ENCRYPTED_TDLIB_KEY = "enc_tdlib_key"
        private const val KEY_TDLIB_IV = "enc_tdlib_iv"
        private const val KEY_USE_LEGACY_EMPTY_TDLIB = "use_legacy_empty_tdlib_key"
    }
}
