package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Small encrypted, versioned store backed by AtomicFile binary payloads. Seamlessly reads and
 * migrates legacy Base64 SharedPreferences entries. Logs only error types, never private content.
 */
internal object SecureLocalStore {
    private const val TAG: String = "OfflineImeStorage"
    private const val ANDROID_KEY_STORE: String = "AndroidKeyStore"
    private const val STORE_DIR: String = "secure_store"
    private const val FORMAT_VERSION: Byte = 1
    private val EMPTY_BYTES = ByteArray(0)
    private val fileLocks: ConcurrentHashMap<File, Any> = ConcurrentHashMap()
    private val keyCache: ConcurrentHashMap<String, SecretKey> = ConcurrentHashMap()
    private val legacyCleaned: MutableSet<String> =
        java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val unreadable: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    // A delta describes all changed blocks relative to ONE full encrypted file.
    // Keep only hashes, never a second plaintext copy of a personal dictionary.
    private const val BLOCK: Int = 512
    private val MAX_SNAPSHOT: Int = 4 * 1024 * 1024
    private val baselines: ConcurrentHashMap<File, Baseline> = ConcurrentHashMap()

    private class Baseline {
        @JvmField val nonce: ByteArray
        @JvmField val hashes: Array<ByteArray>

        constructor(data: ByteArray, iv: ByteArray) {
            nonce = iv
            val sha: java.security.MessageDigest =
                java.security.MessageDigest.getInstance("SHA-256")
            hashes =
                Array((data.size + BLOCK - 1) / BLOCK) { i ->
                    sha.update(data, i * BLOCK, Math.min(BLOCK, data.size - i * BLOCK))
                    sha.digest()
                }
        }

        fun changes(data: ByteArray): ByteArray? {
            val out: java.nio.ByteBuffer =
                java.nio.ByteBuffer.allocate(Math.min(128 * 1024, data.size / 2))
            out.put(nonce).putInt(data.size)
            val sha: java.security.MessageDigest =
                java.security.MessageDigest.getInstance("SHA-256")
            for (pos in data.indices step BLOCK) {
                val i = pos / BLOCK
                val size: Int = Math.min(BLOCK, data.size - pos)
                if (i < hashes.size) {
                    sha.update(data, pos, size)
                    if (java.util.Arrays.equals(hashes[i], sha.digest())) continue
                }
                if (out.remaining() < size + 4) return null
                out.putInt(pos).put(data, pos, size)
            }
            return java.util.Arrays.copyOf(out.array(), out.position())
        }
    }

    private fun deltaFile(file: File): File = File(file.getPath() + ".delta")

    private fun restoreChanges(
        file: File,
        raw: ByteArray,
        base: ByteArray,
        alias: String,
    ): ByteArray {
        val delta: File = deltaFile(file)
        if (!delta.exists() && !File(delta.getPath() + ".bak").exists()) return base
        if (raw[0] != FORMAT_VERSION || raw[1].toInt() != 12) return base
        val input: java.nio.ByteBuffer =
            java.nio.ByteBuffer.wrap(decryptPayloadBytes(AtomicFile(delta).readFully(), alias))
        val nonce = ByteArray(12)
        input[nonce]
        // A crash between full replacement and cleanup may leave an older delta.
        if (!java.util.Arrays.equals(nonce, java.util.Arrays.copyOfRange(raw, 2, 14))) return base
        val length: Int = input.getInt()
        if (length < 0 || length > MAX_SNAPSHOT) throw IOException("invalid snapshot size")
        val restored: ByteArray = java.util.Arrays.copyOf(base, length)
        while (input.hasRemaining()) {
            val pos: Int = input.getInt()
            if (pos < 0 || pos >= length || pos % BLOCK != 0) throw IOException("invalid block")
            input.get(restored, pos, Math.min(BLOCK, length - pos))
        }
        return restored
    }

    @JvmStatic
    fun releaseSnapshotHashes() {
        baselines.clear()
    }

    enum class ReadStatus {
        EMPTY,
        READY,
        ERROR,
    }

    class ReadResult(@JvmField val status: ReadStatus, @JvmField val value: String) {
        fun succeeded(): Boolean = status != ReadStatus.ERROR
    }

    class BytesReadResult(@JvmField val status: ReadStatus, @JvmField val value: ByteArray) {
        fun succeeded(): Boolean = status != ReadStatus.ERROR
    }

    @JvmStatic
    fun markUnreadable(preferencesName: String) {
        unreadable.add(preferencesName)
    }

    @JvmStatic
    fun isUnreadable(preferencesName: String): Boolean = unreadable.contains(preferencesName)

    @JvmStatic fun hasReadErrors(): Boolean = unreadable.isNotEmpty()

    @JvmStatic
    fun read(context: Context, preferencesName: String, keyAlias: String): String {
        val result: ReadResult = readResult(context, preferencesName, keyAlias)
        if (!result.succeeded()) throw IllegalStateException("本地数据读取失败，原数据已保留；请重新打开页面重试")
        return result.value
    }

    @JvmStatic
    fun readResult(context: Context, preferencesName: String, keyAlias: String): ReadResult {
        val bytes: BytesReadResult = readBytesResult(context, preferencesName, keyAlias)
        if (!bytes.succeeded()) return ReadResult(ReadStatus.ERROR, "")
        if (bytes.status == ReadStatus.EMPTY) return ReadResult(ReadStatus.EMPTY, "")
        return ReadResult(ReadStatus.READY, String(bytes.value, StandardCharsets.UTF_8))
    }

    @JvmStatic
    fun readBytesResult(
        context: Context,
        preferencesName: String,
        keyAlias: String,
    ): BytesReadResult {
        val target: File = storeFile(context, preferencesName)
        synchronized(lockFor(target)) {
            return readBytesLocked(context, preferencesName, keyAlias, target)
        }
    }

    private fun readBytesLocked(
        context: Context,
        preferencesName: String,
        keyAlias: String,
        target: File,
    ): BytesReadResult {
        try {
            if (target.exists() || File(target.getPath() + ".bak").exists()) {
                val raw: ByteArray = AtomicFile(target).readFully()
                return BytesReadResult(
                    ReadStatus.READY,
                    restoreChanges(target, raw, decryptPayloadBytes(raw, keyAlias), keyAlias),
                )
            }
            val preferences: SharedPreferences =
                context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            // A pending-only legacy write is retained for explicit recovery, never treated as
            // empty.
            if (!preferences.contains("blob")) {
                if (preferences.contains("blob_pending"))
                    throw IllegalStateException("incomplete write")
                return BytesReadResult(ReadStatus.EMPTY, EMPTY_BYTES)
            }
            val encoded = preferences.getString("blob", "").orEmpty()
            if (encoded.isEmpty()) throw IllegalStateException("empty encrypted payload")
            val raw: ByteArray = Base64.decode(encoded, Base64.NO_WRAP)
            return BytesReadResult(ReadStatus.READY, decryptPayloadBytes(raw, keyAlias))
        } catch (error: Exception) {
            keyCache.remove(keyAlias)
            markUnreadable(preferencesName)
            Log.e(TAG, "encrypted read failed: " + error.javaClass.simpleName)
            return BytesReadResult(ReadStatus.ERROR, EMPTY_BYTES)
        }
    }

    private fun decryptPayloadBytes(raw: ByteArray?, keyAlias: String): ByteArray {
        if (raw == null || raw.size < 2) throw IllegalStateException("bad format")
        val legacy: Boolean = raw[0] != FORMAT_VERSION
        val headerLength: Int = (if (legacy) 1 else 2)
        val ivLength: Int = (raw[(if (legacy) 0 else 1)].toInt() and 0xff)
        if (ivLength < 12 || raw.size <= headerLength + ivLength)
            throw IllegalStateException("bad iv")
        val cipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            existingKey(keyAlias),
            GCMParameterSpec(128, raw, headerLength, ivLength),
        )
        return cipher.doFinal(raw, headerLength + ivLength, raw.size - headerLength - ivLength)
    }

    /** Called only after both decryption and the caller's format validation succeed. */
    @JvmStatic
    fun markReadable(preferencesName: String) {
        unreadable.remove(preferencesName)
    }

    @JvmStatic
    fun write(
        context: Context,
        preferencesName: String,
        keyAlias: String,
        value: String?,
    ): Boolean {
        return writeBytes(
            context,
            preferencesName,
            keyAlias,
            (if (value == null) EMPTY_BYTES else value.toByteArray(StandardCharsets.UTF_8)),
        )
    }

    @JvmStatic
    fun writeBytes(
        context: Context,
        preferencesName: String,
        keyAlias: String,
        plaintext: ByteArray?,
    ): Boolean {
        val target: File = storeFile(context, preferencesName)
        synchronized(lockFor(target)) {
            return writeBytesLocked(
                context,
                preferencesName,
                keyAlias,
                (if (plaintext == null) EMPTY_BYTES else plaintext),
                target,
                false,
            )
        }
    }

    @JvmStatic
    fun writeSnapshot(context: Context, name: String, alias: String, data: ByteArray): Boolean {
        val file: File = storeFile(context, name)
        synchronized(lockFor(file)) {
            val base: Baseline? = baselines[file]
            if (base != null && data.size >= 32768 && data.size <= MAX_SNAPSHOT && file.isFile()) {
                try {
                    val delta: ByteArray? = base.changes(data)
                    if (delta != null)
                        return writeBytesLocked(context, name, alias, delta, deltaFile(file), true)
                } catch (ignored: java.security.NoSuchAlgorithmException) {
                    // A full atomic snapshot remains available without the hash optimization.
                }
            }
            return writeBytesLocked(context, name, alias, data, file, false)
        }
    }

    private fun writeBytesLocked(
        context: Context,
        preferencesName: String,
        keyAlias: String,
        plaintext: ByteArray,
        target: File,
        delta: Boolean,
    ): Boolean {
        if (isUnreadable(preferencesName)) return false
        var stream: FileOutputStream? = null
        var atomicFile: AtomicFile? = null
        try {
            val cipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
            // AndroidKeyStore keys require a provider-generated randomized IV for encryption.
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(keyAlias))
            val iv: ByteArray = cipher.getIV()
            val encrypted: ByteArray = cipher.doFinal(plaintext)
            val payload = ByteArray(2 + iv.size + encrypted.size)
            payload[0] = FORMAT_VERSION
            payload[1] = (iv.size).toByte()
            System.arraycopy(iv, 0, payload, 2, iv.size)
            System.arraycopy(encrypted, 0, payload, 2 + iv.size, encrypted.size)
            val parent: File? = target.getParentFile()
            if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.isDirectory()) {
                throw IOException("store directory unavailable")
            }
            atomicFile = AtomicFile(target)
            stream = atomicFile.startWrite()
            stream.write(payload)
            // AtomicFile.finishWrite already performs FileUtils.sync before atomic rename.
            atomicFile.finishWrite(stream)
            stream = null
            // O(1) commit sanity check after fsync + atomic rename without reading megabytes back
            // from flash.
            if (!target.isFile() || target.length() != payload.size.toLong()) {
                throw IOException("incomplete store commit")
            }
            if (!delta) {
                baselines.remove(target)
                AtomicFile(deltaFile(target)).delete()
                if (
                    iv.size == 12 &&
                        plaintext.size >= 32768 &&
                        plaintext.size <= MAX_SNAPSHOT &&
                        ((PinyinDictionary.WORDS_PREFS == preferencesName) ||
                            (PinyinDictionary.CONTEXT_PREFS == preferencesName))
                ) {
                    try {
                        baselines.put(target, Baseline(plaintext, iv))
                    } catch (ignored: java.security.NoSuchAlgorithmException) {}
                }
            }
            if (!legacyCleaned.contains(preferencesName)) {
                val legacyPreferences: SharedPreferences =
                    context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
                if (
                    legacyPreferences.contains("blob") || legacyPreferences.contains("blob_pending")
                ) {
                    if (legacyPreferences.edit().remove("blob").remove("blob_pending").commit()) {
                        legacyCleaned.add(preferencesName)
                    } else {
                        Log.w(TAG, "legacy store cleanup failed")
                    }
                } else {
                    legacyCleaned.add(preferencesName)
                }
            }
            return true
        } catch (error: Exception) {
            keyCache.remove(keyAlias)
            if (atomicFile != null && stream != null) atomicFile.failWrite(stream)
            Log.e(TAG, "encrypted write failed: " + error.javaClass.simpleName)
            return false
        }
    }

    @JvmStatic
    fun clear(context: Context, preferencesName: String, keyAlias: String): Boolean {
        val target: File = storeFile(context, preferencesName)
        synchronized(lockFor(target)) {
            return clearLocked(context, preferencesName, keyAlias, target)
        }
    }

    private fun clearLocked(
        context: Context,
        preferencesName: String,
        keyAlias: String,
        target: File,
    ): Boolean {
        keyCache.remove(keyAlias)
        legacyCleaned.remove(preferencesName)
        // Remove the fallback first so a partial clear cannot expose stale preferences.
        if (
            !context
                .getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        )
            return false
        legacyCleaned.add(preferencesName)
        baselines.remove(target)
        val delta: File = deltaFile(target)
        AtomicFile(delta).delete()
        AtomicFile(target).delete()
        if (
            delta.exists() ||
                File(delta.getPath() + ".bak").exists() ||
                File(delta.getPath() + ".new").exists()
        )
            return false
        if (
            target.exists() ||
                File(target.getPath() + ".bak").exists() ||
                File(target.getPath() + ".new").exists()
        )
            return false
        markReadable(preferencesName)
        try {
            val store: KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
            store.load(null)
            if (store.containsAlias(keyAlias)) store.deleteEntry(keyAlias)
        } catch (error: Exception) {
            Log.e(TAG, "encrypted key removal failed: " + error.javaClass.simpleName)
            return false
        }
        return true
    }

    private fun lockFor(target: File): Any {
        return fileLocks.computeIfAbsent(target, { ignored -> Any() })
    }

    private fun storeFile(context: Context, preferencesName: String): File {
        val safe = StringBuilder(preferencesName.length)
        for (i in 0 until preferencesName.length) {
            val ch: Char = preferencesName[i]
            if (
                (ch >= 'a' && ch <= 'z') ||
                    (ch >= 'A' && ch <= 'Z') ||
                    (ch >= '0' && ch <= '9') ||
                    ch == '_' ||
                    ch == '-' ||
                    ch == '.'
            ) {
                safe.append(ch)
            } else {
                safe.append('_')
            }
        }
        return File(File(context.getNoBackupFilesDir(), STORE_DIR), safe.toString() + ".bin")
    }

    @JvmStatic
    fun getOrCreateKey(alias: String): SecretKey {
        val cached: SecretKey? = keyCache[alias]
        if (cached != null) return cached
        val store: KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
        store.load(null)
        if (!store.containsAlias(alias)) {
            val generator: KeyGenerator =
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                        alias,
                        (KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT),
                    )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generator.generateKey()
        }
        val key: SecretKey? =
            ((store.getEntry(alias, null) as KeyStore.SecretKeyEntry)).getSecretKey()
        if (key != null) keyCache.put(alias, key)
        return checkNotNull(key)
    }

    @JvmStatic
    fun existingKey(alias: String): SecretKey {
        val cached: SecretKey? = keyCache[alias]
        if (cached != null) return cached
        val store: KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
        store.load(null)
        val entry: KeyStore.Entry = store.getEntry(alias, null)
        if (!(entry is KeyStore.SecretKeyEntry))
            throw IllegalStateException("missing encryption key")
        val key: SecretKey? = ((entry as KeyStore.SecretKeyEntry)).getSecretKey()
        if (key != null) keyCache.put(alias, key)
        return checkNotNull(key)
    }
}
