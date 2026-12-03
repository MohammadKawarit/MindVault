package com.mindvault.app.utils

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.InvalidAlgorithmParameterException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.NoSuchAlgorithmException
import java.security.NoSuchProviderException
import java.security.UnrecoverableKeyException
import java.security.cert.CertificateException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.NoSuchPaddingException
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecurityUtils {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS_DB = "mindvault_db_key_alias"
    private const val KEY_ALIAS_OBJECTBOX = "mindvault_objectbox_key_alias"

    private const val TRANSFORMATION = "${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_GCM}/${KeyProperties.ENCRYPTION_PADDING_NONE}"

    private fun getKeyStore(): KeyStore {
        return KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    private fun generateSecretKey(alias: String): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val keyGenParameterSpec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(false) // Required for GCM without padding
            .build()
        keyGenerator.init(keyGenParameterSpec)
        return keyGenerator.generateKey()
    }

    private fun getSecretKey(alias: String): SecretKey {
        val keyStore = getKeyStore()
        return (keyStore.getEntry(alias, null) as KeyStore.SecretKeyEntry).secretKey
    }

    fun encrypt(alias: String, data: ByteArray): Pair<ByteArray, ByteArray> { // Returns Pair<IV, EncryptedData>
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val secretKey = if (getKeyStore().containsAlias(alias)) {
            getSecretKey(alias)
        } else {
            generateSecretKey(alias)
        }
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encryptedData = cipher.doFinal(data)
        return Pair(iv, encryptedData)
    }

    fun decrypt(alias: String, iv: ByteArray, encryptedData: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val secretKey = getSecretKey(alias)
        val gcmParameterSpec = GCMParameterSpec(128, iv) // GCM authentication tag length is 128 bits
        cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmParameterSpec)
        return cipher.doFinal(encryptedData)
    }

    fun getDbPassphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences("security_prefs", Context.MODE_PRIVATE)
        val encryptedPassphrase = prefs.getString("encrypted_db_passphrase", null)
        val ivString = prefs.getString("db_passphrase_iv", null)

        if (encryptedPassphrase == null || ivString == null) {
            // Generate a new random passphrase for SQLCipher
            val newPassphrase = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES).generateKey().encoded
            val (iv, encryptedData) = encrypt(KEY_ALIAS_DB, newPassphrase)

            prefs.edit()
                .putString("encrypted_db_passphrase", Base64.encodeToString(encryptedData, Base64.NO_WRAP))
                .putString("db_passphrase_iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .apply()
            return newPassphrase
        } else {
            val iv = Base64.decode(ivString, Base64.NO_WRAP)
            val decryptedPassphrase = decrypt(KEY_ALIAS_DB, iv, Base64.decode(encryptedPassphrase, Base64.NO_WRAP))
            return decryptedPassphrase
        }
    }

    fun getObjectBoxEncryptionKey(context: Context): ByteArray {
        val prefs = context.getSharedPreferences("security_prefs", Context.MODE_PRIVATE)
        val encryptedKey = prefs.getString("encrypted_objectbox_key", null)
        val ivString = prefs.getString("objectbox_key_iv", null)

        if (encryptedKey == null || ivString == null) {
            val newKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES).generateKey().encoded
            val (iv, encryptedData) = encrypt(KEY_ALIAS_OBJECTBOX, newKey)

            prefs.edit()
                .putString("encrypted_objectbox_key", Base64.encodeToString(encryptedData, Base64.NO_WRAP))
                .putString("objectbox_key_iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .apply()
            return newKey
        } else {
            val iv = Base64.decode(ivString, Base64.NO_WRAP)
            val decryptedKey = decrypt(KEY_ALIAS_OBJECTBOX, iv, Base64.decode(encryptedKey, Base64.NO_WRAP))
            return decryptedKey
        }
    }
}
