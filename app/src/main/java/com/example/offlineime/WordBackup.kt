package com.example.offlineime

import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/** Portable password backup; no AndroidKeyStore key is exported. */
internal object WordBackup {
    @JvmStatic
    fun encrypted(data: String): Boolean {
        try {
            return ("offlineime-password-backup" == JSONObject(data).optString("format"))
        } catch (invalid: Exception) {
            return false
        }
    }

    @JvmStatic
    fun encrypt(plain: String, password: CharArray): String {
        if (password.size < 8) throw IllegalArgumentException("备份口令至少 8 个字符")
        val salt = ByteArray(16)
        val iv = ByteArray(12)
        val random = SecureRandom()
        random.nextBytes(salt)
        random.nextBytes(iv)
        val cipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, derive(password, salt, 150000), GCMParameterSpec(128, iv))
        cipher.updateAAD("offlineime-backup-v1".toByteArray(StandardCharsets.UTF_8))
        val ciphertext: ByteArray = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        return JSONObject()
            .put("format", "offlineime-password-backup")
            .put("version", 1)
            .put("iterations", 150000)
            .put("salt", encode(salt))
            .put("iv", encode(iv))
            .put("data", encode(ciphertext))
            .toString()
    }

    @JvmStatic
    fun decrypt(backup: String, password: CharArray): String {
        val root = JSONObject(backup)
        val iterations: Int = root.getInt("iterations")
        if (root.getInt("version") != 1 || iterations < 100000 || iterations > 500000)
            throw IllegalArgumentException("不支持的备份格式")
        val salt: ByteArray = Base64.decode(root.getString("salt"), Base64.NO_WRAP)
        val iv: ByteArray = Base64.decode(root.getString("iv"), Base64.NO_WRAP)
        if (salt.size != 16 || iv.size != 12) throw IllegalArgumentException("备份文件格式不正确")
        val cipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            derive(password, salt, iterations),
            GCMParameterSpec(128, iv),
        )
        cipher.updateAAD("offlineime-backup-v1".toByteArray(StandardCharsets.UTF_8))
        return String(
            cipher.doFinal(Base64.decode(root.getString("data"), Base64.NO_WRAP)),
            StandardCharsets.UTF_8,
        )
    }

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded(),
                "AES",
            )
        } finally {
            spec.clearPassword()
        }
    }

    private fun encode(value: ByteArray): String = Base64.encodeToString(value, Base64.NO_WRAP)
}
