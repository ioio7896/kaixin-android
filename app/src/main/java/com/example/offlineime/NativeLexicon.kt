package com.example.offlineime

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/** A native pointer may only be dereferenced during a read lease. Closing waits for all leases. */
internal class NativeLexicon : AutoCloseable {
    private val lock = ReentrantReadWriteLock()
    private var handle = 0L
    private var closed = false

    fun attach(opened: Long): Boolean = lock.write {
        if (opened == 0L) return false
        if (closed || handle != 0L) {
            NativeEngine.close(opened)
            return false
        }
        handle = opened
        active.set(this)
        true
    }

    inline fun <T> read(block: (Long) -> T): T? = lock.read {
        if (handle == 0L) null else block(handle)
    }

    override fun close() = lock.write {
        closed = true
        active.compareAndSet(this, null)
        val previous = handle
        handle = 0L
        if (previous != 0L) NativeEngine.close(previous)
    }

    companion object {
        const val TAG = "OfflineImeLexicon"
        private val active = AtomicReference<NativeLexicon?>()

        inline fun <T> readActive(block: (Long) -> T): T? = try {
            active.get()?.read(block)
        } catch (_: LinkageError) {
            null
        }

        fun openAsset(assets: AssetManager, context: Context?): Long {
            try {
                assets.openFd(PinyinDictionary.DICTIONARY_ASSET).use { descriptor ->
                    val mapped = NativeEngine.openFd(descriptor.parcelFileDescriptor.fd, descriptor.startOffset, descriptor.length)
                    if (mapped != 0L) return mapped
                }
            } catch (_: IOException) {
                // Compressed assets are not directly mappable.
            }
            val directory = context?.noBackupFilesDir ?: return 0
            val target = File(directory, "kaixin-" + BuildConfig.VERSION_CODE + ".dict")
            if (!target.isFile) {
                try {
                    val partial = File.createTempFile("kaixin-", ".part", directory)
                    try {
                        assets.open(PinyinDictionary.DICTIONARY_ASSET).use { input ->
                            partial.outputStream().use { output -> input.copyTo(output, 65536) }
                        }
                        if (!partial.renameTo(target) && !target.isFile) return 0
                    } finally {
                        if (partial.exists() && !partial.delete()) Log.w(TAG, "Temporary lexicon retained")
                    }
                } catch (failure: IOException) {
                    Log.e(TAG, "Lexicon copy failed", failure)
                    return 0
                }
                directory.listFiles { _, name -> name.matches(Regex("kaixin-[0-9]+\\.dict")) && name != target.name }
                    ?.forEach { if (!it.delete()) Log.w(TAG, "Stale lexicon retained") }
            }
            return NativeEngine.openFile(target.path)
        }
    }
}
