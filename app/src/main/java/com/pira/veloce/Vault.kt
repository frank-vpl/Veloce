/**
 * Encrypted on-device storage for profiles and secrets.
 * AES-GCM with a key in the Android KeyStore, written atomically
 * to no-backup storage.
 */
package com.pira.veloce

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** Encrypted profile storage (see the file header). */
object Vault {
    private const val ALIAS = "veloce.profiles.v1"
    private const val ALG = "AES/GCM/NoPadding"

    private fun file(c: Context) = AtomicFile(File(c.noBackupFilesDir, "profiles.v1"))

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let {
            return it
        }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setKeySize(256)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    @Synchronized
    fun read(c: Context): Profile {
        val f = file(c)
        val data =
            try {
                f.readFully()
            } catch (e: java.io.FileNotFoundException) {
                if (f.baseFile.exists()) throw e
                return Profile()
            }
        check(data.size >= 28)
        val cipher = Cipher.getInstance(ALG)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        return Profile.read(
            JSONObject(String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8))
        )
    }

    @Synchronized
    fun write(c: Context, profile: Profile) {
        val cipher = Cipher.getInstance(ALG).apply { init(Cipher.ENCRYPT_MODE, key()) }
        check(cipher.iv.size == 12)
        val bytes = cipher.doFinal(profile.json().toString().toByteArray())
        val f = file(c)
        val out = f.startWrite()
        try {
            out.write(cipher.iv)
            out.write(bytes)
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
            throw e
        }
    }
}
