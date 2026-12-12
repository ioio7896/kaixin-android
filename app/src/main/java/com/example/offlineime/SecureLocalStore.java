package com.example.offlineime;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Small encrypted, versioned store backed by AtomicFile binary payloads.
 * Seamlessly reads and migrates legacy Base64 SharedPreferences entries.
 * Logs only error types, never private content.
 */
final class SecureLocalStore {
    private static final String TAG = "OfflineImeStorage";
    private static final String ANDROID_KEY_STORE = "AndroidKeyStore";
    private static final String STORE_DIR = "secure_store";
    private static final byte FORMAT_VERSION = 1;
    private static final byte[] EMPTY_BYTES = new byte[0];
    private static final ConcurrentHashMap<File, Object> fileLocks = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, SecretKey> keyCache = new ConcurrentHashMap<>();
    private static final java.util.Set<String> legacyCleaned = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Set<String> unreadable = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // A delta describes all changed blocks relative to ONE full encrypted file.
    // Keep only hashes, never a second plaintext copy of a personal dictionary.
    private static final int BLOCK = 512;
    private static final int MAX_SNAPSHOT = 4 * 1024 * 1024;
    private static final ConcurrentHashMap<File, Baseline> baselines = new ConcurrentHashMap<>();

    private static final class Baseline {
        final byte[] nonce;
        final byte[][] hashes;
        Baseline(byte[] data, byte[] iv) throws java.security.NoSuchAlgorithmException {
            nonce = iv;
            hashes = new byte[(data.length + BLOCK - 1) / BLOCK][];
            java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
            for (int i = 0; i < hashes.length; i++) {
                sha.update(data, i * BLOCK, Math.min(BLOCK, data.length - i * BLOCK));
                hashes[i] = sha.digest();
            }
        }

        byte[] changes(byte[] data) throws java.security.NoSuchAlgorithmException {
            java.nio.ByteBuffer out = java.nio.ByteBuffer.allocate(Math.min(128 * 1024, data.length / 2));
            out.put(nonce).putInt(data.length);
            java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
            for (int i = 0, pos = 0; pos < data.length; i++, pos += BLOCK) {
                int size = Math.min(BLOCK, data.length - pos);
                if (i < hashes.length) {
                    sha.update(data, pos, size);
                    if (java.util.Arrays.equals(hashes[i], sha.digest())) continue;
                }
                if (out.remaining() < size + 4) return null;
                out.putInt(pos).put(data, pos, size);
            }
            return java.util.Arrays.copyOf(out.array(), out.position());
        }
    }

    private static File deltaFile(File file) { return new File(file.getPath() + ".delta"); }

    private static byte[] restoreChanges(File file, byte[] raw, byte[] base, String alias) throws Exception {
        File delta = deltaFile(file);
        if (!delta.exists() && !new File(delta.getPath() + ".bak").exists()) return base;
        if (raw[0] != FORMAT_VERSION || raw[1] != 12) return base;
        java.nio.ByteBuffer input = java.nio.ByteBuffer.wrap(
                decryptPayloadBytes(new AtomicFile(delta).readFully(), alias));
        byte[] nonce = new byte[12];
        input.get(nonce);
        // A crash between full replacement and cleanup may leave an older delta.
        if (!java.util.Arrays.equals(nonce, java.util.Arrays.copyOfRange(raw, 2, 14))) return base;
        int length = input.getInt();
        if (length < 0 || length > MAX_SNAPSHOT) throw new IOException("invalid snapshot size");
        byte[] restored = java.util.Arrays.copyOf(base, length);
        while (input.hasRemaining()) {
            int pos = input.getInt();
            if (pos < 0 || pos >= length || pos % BLOCK != 0) throw new IOException("invalid block");
            input.get(restored, pos, Math.min(BLOCK, length - pos));
        }
        return restored;
    }

    static void releaseSnapshotHashes() { baselines.clear(); }

    enum ReadStatus { EMPTY, READY, ERROR }

    static final class ReadResult {
        final ReadStatus status;
        final String value;
        ReadResult(ReadStatus status, String value) { this.status = status; this.value = value; }
        boolean succeeded() { return status != ReadStatus.ERROR; }
    }

    static final class BytesReadResult {
        final ReadStatus status;
        final byte[] value;
        BytesReadResult(ReadStatus status, byte[] value) { this.status = status; this.value = value; }
        boolean succeeded() { return status != ReadStatus.ERROR; }
    }

    static void markUnreadable(String preferencesName) { unreadable.add(preferencesName); }
    static boolean isUnreadable(String preferencesName) { return unreadable.contains(preferencesName); }
    static boolean hasReadErrors() { return !unreadable.isEmpty(); }

    private SecureLocalStore() { }

    static String read(Context context, String preferencesName, String keyAlias) {
        ReadResult result = readResult(context, preferencesName, keyAlias);
        if (!result.succeeded()) throw new IllegalStateException("本地数据读取失败，原数据已保留；请重新打开页面重试");
        return result.value;
    }

    static ReadResult readResult(Context context, String preferencesName, String keyAlias) {
        BytesReadResult bytes = readBytesResult(context, preferencesName, keyAlias);
        if (!bytes.succeeded()) return new ReadResult(ReadStatus.ERROR, "");
        if (bytes.status == ReadStatus.EMPTY) return new ReadResult(ReadStatus.EMPTY, "");
        return new ReadResult(ReadStatus.READY, new String(bytes.value, StandardCharsets.UTF_8));
    }

    static BytesReadResult readBytesResult(Context context, String preferencesName, String keyAlias) {
        File target = storeFile(context, preferencesName);
        synchronized (lockFor(target)) {
            return readBytesLocked(context, preferencesName, keyAlias, target);
        }
    }

    private static BytesReadResult readBytesLocked(Context context, String preferencesName, String keyAlias, File target) {
        try {
            if (target.exists() || new File(target.getPath() + ".bak").exists()) {
                byte[] raw = new AtomicFile(target).readFully();
                return new BytesReadResult(ReadStatus.READY,
                        restoreChanges(target, raw, decryptPayloadBytes(raw, keyAlias), keyAlias));
            }
            SharedPreferences preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE);
            // A pending-only legacy write is retained for explicit recovery, never treated as empty.
            if (!preferences.contains("blob")) {
                if (preferences.contains("blob_pending")) throw new IllegalStateException("incomplete write");
                return new BytesReadResult(ReadStatus.EMPTY, EMPTY_BYTES);
            }
            String encoded = preferences.getString("blob", "");
            if (encoded.isEmpty()) throw new IllegalStateException("empty encrypted payload");
            byte[] raw = Base64.decode(encoded, Base64.NO_WRAP);
            return new BytesReadResult(ReadStatus.READY, decryptPayloadBytes(raw, keyAlias));
        } catch (Exception error) {
            keyCache.remove(keyAlias);
            markUnreadable(preferencesName);
            Log.e(TAG, "encrypted read failed: " + error.getClass().getSimpleName());
            return new BytesReadResult(ReadStatus.ERROR, EMPTY_BYTES);
        }
    }

    private static byte[] decryptPayloadBytes(byte[] raw, String keyAlias) throws Exception {
        if (raw == null || raw.length < 2) throw new IllegalStateException("bad format");
        boolean legacy = raw[0] != FORMAT_VERSION;
        int headerLength = legacy ? 1 : 2;
        int ivLength = raw[legacy ? 0 : 1] & 0xff;
        if (ivLength < 12 || raw.length <= headerLength + ivLength) throw new IllegalStateException("bad iv");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, existingKey(keyAlias),
                new GCMParameterSpec(128, raw, headerLength, ivLength));
        return cipher.doFinal(raw, headerLength + ivLength,
                raw.length - headerLength - ivLength);
    }

    /** Called only after both decryption and the caller's format validation succeed. */
    static void markReadable(String preferencesName) { unreadable.remove(preferencesName); }

    static boolean write(Context context, String preferencesName, String keyAlias, String value) {
        return writeBytes(context, preferencesName, keyAlias,
                value == null ? EMPTY_BYTES : value.getBytes(StandardCharsets.UTF_8));
    }

    static boolean writeBytes(Context context, String preferencesName, String keyAlias, byte[] plaintext) {
        File target = storeFile(context, preferencesName);
        synchronized (lockFor(target)) {
            return writeBytesLocked(context, preferencesName, keyAlias, plaintext == null ? EMPTY_BYTES : plaintext, target, false);
        }
    }

    static boolean writeSnapshot(Context context, String name, String alias, byte[] data) {
        File file = storeFile(context, name);
        synchronized (lockFor(file)) {
            Baseline base = baselines.get(file);
            if (base != null && data.length >= 32768 && data.length <= MAX_SNAPSHOT && file.isFile()) {
                try {
                    byte[] delta = base.changes(data);
                    if (delta != null)
                        return writeBytesLocked(context, name, alias, delta, deltaFile(file), true);
                } catch (java.security.NoSuchAlgorithmException ignored) {
                    // A full atomic snapshot remains available without the hash optimization.
                }
            }
            return writeBytesLocked(context, name, alias, data, file, false);
        }
    }

    private static boolean writeBytesLocked(Context context, String preferencesName, String keyAlias,
                                            byte[] plaintext, File target, boolean delta) {
        if (isUnreadable(preferencesName)) return false;
        FileOutputStream stream = null;
        AtomicFile atomicFile = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            // AndroidKeyStore keys require a provider-generated randomized IV for encryption.
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(keyAlias));
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(plaintext);
            byte[] payload = new byte[2 + iv.length + encrypted.length];
            payload[0] = FORMAT_VERSION;
            payload[1] = (byte) iv.length;
            System.arraycopy(iv, 0, payload, 2, iv.length);
            System.arraycopy(encrypted, 0, payload, 2 + iv.length, encrypted.length);

            File parent = target.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.isDirectory()) {
                throw new IOException("store directory unavailable");
            }
            atomicFile = new AtomicFile(target);
            stream = atomicFile.startWrite();
            stream.write(payload);
            // AtomicFile.finishWrite already performs FileUtils.sync before atomic rename.
            atomicFile.finishWrite(stream);
            stream = null;
            // O(1) commit sanity check after fsync + atomic rename without reading megabytes back from flash.
            if (!target.isFile() || target.length() != payload.length) {
                throw new IOException("incomplete store commit");
            }

            if (!delta) {
                baselines.remove(target);
                new AtomicFile(deltaFile(target)).delete();
                if (iv.length == 12 && plaintext.length >= 32768 && plaintext.length <= MAX_SNAPSHOT
                        && (PinyinDictionary.WORDS_PREFS.equals(preferencesName)
                        || PinyinDictionary.CONTEXT_PREFS.equals(preferencesName))) {
                    try { baselines.put(target, new Baseline(plaintext, iv)); }
                    catch (java.security.NoSuchAlgorithmException ignored) { }
                }
            }
            if (!legacyCleaned.contains(preferencesName)) {
                SharedPreferences legacyPreferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE);
                if (legacyPreferences.contains("blob") || legacyPreferences.contains("blob_pending")) {
                    if (legacyPreferences.edit().remove("blob").remove("blob_pending").commit()) {
                        legacyCleaned.add(preferencesName);
                    } else {
                        Log.w(TAG, "legacy store cleanup failed");
                    }
                } else {
                    legacyCleaned.add(preferencesName);
                }
            }
            return true;
        } catch (Exception error) {
            keyCache.remove(keyAlias);
            if (atomicFile != null && stream != null) atomicFile.failWrite(stream);
            Log.e(TAG, "encrypted write failed: " + error.getClass().getSimpleName());
            return false;
        }
    }

    static boolean clear(Context context, String preferencesName, String keyAlias) {
        File target = storeFile(context, preferencesName);
        synchronized (lockFor(target)) {
            return clearLocked(context, preferencesName, keyAlias, target);
        }
    }

    private static boolean clearLocked(Context context, String preferencesName, String keyAlias, File target) {
        keyCache.remove(keyAlias);
        legacyCleaned.remove(preferencesName);
        // Remove the fallback first so a partial clear cannot expose stale preferences.
        if (!context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE).edit().clear().commit()) return false;
        legacyCleaned.add(preferencesName);
        baselines.remove(target);
        File delta = deltaFile(target);
        new AtomicFile(delta).delete();
        new AtomicFile(target).delete();
        if (delta.exists() || new File(delta.getPath() + ".bak").exists()
                || new File(delta.getPath() + ".new").exists()) return false;
        if (target.exists() || new File(target.getPath() + ".bak").exists()
                || new File(target.getPath() + ".new").exists()) return false;
        markReadable(preferencesName);
        try {
            KeyStore store = KeyStore.getInstance(ANDROID_KEY_STORE);
            store.load(null);
            if (store.containsAlias(keyAlias)) store.deleteEntry(keyAlias);
        } catch (Exception error) {
            Log.e(TAG, "encrypted key removal failed: " + error.getClass().getSimpleName());
            return false;
        }
        return true;
    }

    private static Object lockFor(File target) {
        return fileLocks.computeIfAbsent(target, ignored -> new Object());
    }

    private static File storeFile(Context context, String preferencesName) {
        StringBuilder safe = new StringBuilder(preferencesName.length());
        for (int i = 0; i < preferencesName.length(); i++) {
            char ch = preferencesName.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9') || ch == '_' || ch == '-' || ch == '.') {
                safe.append(ch);
            } else {
                safe.append('_');
            }
        }
        return new File(new File(context.getNoBackupFilesDir(), STORE_DIR), safe + ".bin");
    }

    static SecretKey getOrCreateKey(String alias) throws Exception {
        SecretKey cached = keyCache.get(alias);
        if (cached != null) return cached;
        KeyStore store = KeyStore.getInstance(ANDROID_KEY_STORE);
        store.load(null);
        if (!store.containsAlias(alias)) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE);
            generator.init(new KeyGenParameterSpec.Builder(alias,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            generator.generateKey();
        }
        SecretKey key = ((KeyStore.SecretKeyEntry) store.getEntry(alias, null)).getSecretKey();
        if (key != null) keyCache.put(alias, key);
        return key;
    }

    static SecretKey existingKey(String alias) throws Exception {
        SecretKey cached = keyCache.get(alias);
        if (cached != null) return cached;
        KeyStore store = KeyStore.getInstance(ANDROID_KEY_STORE);
        store.load(null);
        KeyStore.Entry entry = store.getEntry(alias, null);
        if (!(entry instanceof KeyStore.SecretKeyEntry)) throw new IllegalStateException("missing encryption key");
        SecretKey key = ((KeyStore.SecretKeyEntry) entry).getSecretKey();
        if (key != null) keyCache.put(alias, key);
        return key;
    }
}
