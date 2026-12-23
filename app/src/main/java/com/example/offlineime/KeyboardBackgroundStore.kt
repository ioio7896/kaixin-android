package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Local-only keyboard wallpaper store; downscales imported images into app-private storage. */
internal object KeyboardBackgroundStore {
    const val PREF_ENABLED: String = "custom_bg_enabled"
    const val PREF_DIM: String = "custom_bg_dim"
    const val PREF_REVISION: String = "custom_bg_revision"
    const val DEFAULT_DIM: Int = 52
    private const val FILE_NAME: String = "keyboard_bg.jpg"
    private const val MAX_EDGE_PX: Int = 960
    private var cachedBitmap: Bitmap? = null
    private var frosted: Bitmap? = null
    private var blurScale = 0

    @JvmStatic
    @Synchronized
    fun wallpaper(context: Context, theme: KeyboardTheme): Bitmap? {
        val source = load(context) ?: return null
        val scale = maxOf(if (theme.keyStyle == KeyboardTheme.STYLE_GLASS) 8 else 1, theme.blur)
        if (scale <= 1) return source
        if (scale != blurScale) frosted = null
        blurScale = scale
        return frosted ?: Bitmap.createScaledBitmap(source, maxOf(1, source.width / scale),
            maxOf(1, source.height / scale), true).also { frosted = it }
    }

    private var cachedStamp: Long = -1L

    @JvmStatic
    fun imageFile(context: Context): File =
        File(context.applicationContext.getFilesDir(), FILE_NAME)

    @JvmStatic
    fun isActive(context: Context): Boolean {
        val prefs: SharedPreferences = SettingsRepository.preferences(context)
        return prefs.getBoolean(PREF_ENABLED, false) && imageFile(context).isFile()
    }

    @JvmStatic
    fun dimPercent(prefs: SharedPreferences): Int =
        clampDimPercent(SettingsRepository.integer(prefs, PREF_DIM, DEFAULT_DIM))

    @JvmStatic fun clampDimPercent(percent: Int): Int = Math.max(20, Math.min(85, percent))

    @JvmStatic
    @Synchronized
    fun load(context: Context): Bitmap? {
        if (!isActive(context)) return null
        val file: File = imageFile(context)
        val stamp: Long = (file.lastModified() xor ((file.length() shl 12)))
        if (cachedBitmap?.isRecycled == false && cachedStamp == stamp) {
            return cachedBitmap
        }
        try {
            val opts = BitmapFactory.Options()
            opts.inPreferredConfig = Bitmap.Config.RGB_565
            val decoded: Bitmap? = BitmapFactory.decodeFile(file.getAbsolutePath(), opts)
            if (decoded != null) {
                frosted = null
                cachedBitmap = decoded
                cachedStamp = stamp
                return decoded
            }
        } catch (ignored: OutOfMemoryError) {
            trimMemory()
        }
        return null
    }

    @JvmStatic
    @Synchronized
    fun trimMemory() {
        cachedBitmap = null
        frosted = null
        cachedStamp = -1L
    }

    @JvmStatic
    @Synchronized
    fun importFromUri(context: Context, uri: Uri?): Boolean {
        if (uri == null) return false
        val decoded: Bitmap? = decodeScaled(context, uri)
        if (decoded == null) return false
        val target: File = imageFile(context)
        var temp: File? = null
        try {
            temp = File.createTempFile("keyboard_bg_", ".jpg", target.getParentFile())
            FileOutputStream(temp).use { out ->
                if (!decoded.compress(Bitmap.CompressFormat.JPEG, 88, out)) return false
                out.getFD().sync()
            }
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (error: IOException) {
            return false
        } finally {
            decoded.recycle()
            if (temp != null && temp.exists()) temp.delete()
        }
        trimMemory()
        val prefs: SharedPreferences = SettingsRepository.preferences(context)
        prefs
            .edit()
            .putBoolean(PREF_ENABLED, true)
            .putLong(PREF_REVISION, System.currentTimeMillis())
            .apply()
        return true
    }

    @JvmStatic
    @Synchronized
    fun clear(context: Context) {
        val file: File = imageFile(context)
        if (file.exists()) file.delete()
        trimMemory()
        val prefs: SharedPreferences = SettingsRepository.preferences(context)
        prefs
            .edit()
            .putBoolean(PREF_ENABLED, false)
            .putLong(PREF_REVISION, System.currentTimeMillis())
            .apply()
    }

    @JvmStatic
    fun drawCenterCrop(
        canvas: Canvas,
        bitmap: Bitmap,
        bounds: Rect,
        scrimColor: Int,
        dimPercent: Int,
        paint: Paint,
        source: Rect,
    ) {
        val bw: Int = bitmap.getWidth()
        val bh: Int = bitmap.getHeight()
        val width: Int = bounds.width()
        val height: Int = bounds.height()
        if (width <= 0 || height <= 0) return
        val scale: Float = Math.max((width).toFloat() / bw, (height).toFloat() / bh)
        val srcW: Int = Math.max(1, Math.round(width / scale))
        val srcH: Int = Math.max(1, Math.round(height / scale))
        val srcLeft: Int = Math.max(0, (bw - srcW) / 2)
        val srcTop: Int = Math.max(0, (bh - srcH) / 2)
        source.set(srcLeft, srcTop, Math.min(bw, srcLeft + srcW), Math.min(bh, srcTop + srcH))
        paint.setFilterBitmap(true)
        paint.setAlpha(255)
        canvas.drawBitmap(bitmap, source, bounds, paint)
        paint.setStyle(Paint.Style.FILL)
        paint.setColor(KeyboardTheme.withAlpha(scrimColor, Math.round(255f * dimPercent / 100f)))
        canvas.drawRect(bounds, paint)
    }

    private fun decodeScaled(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(context.contentResolver, uri),
                    { decoder, info, source ->
                        val width: Int = info.getSize().getWidth()
                        val height: Int = info.getSize().getHeight()
                        val edge: Int = Math.max(width, height)
                        if (edge > MAX_EDGE_PX) {
                            val ratio: Float = (MAX_EDGE_PX).toFloat() / edge
                            decoder.setTargetSize(
                                Math.max(1, Math.round(width * ratio)),
                                Math.max(1, Math.round(height * ratio)),
                            )
                        }
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
                    },
                )
            } catch (error: IOException) {
                return null
            } catch (error: SecurityException) {
                return null
            } catch (error: OutOfMemoryError) {
                return null
            }
        }
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        try {
            context.contentResolver.openInputStream(uri).use { probe ->
                if (probe == null) return null
                BitmapFactory.decodeStream(probe, null, bounds)
            }
        } catch (error: IOException) {
            return null
        } catch (error: SecurityException) {
            return null
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample: Int = 1
        while (
            (bounds.outWidth / sample) > MAX_EDGE_PX * 2 ||
                (bounds.outHeight / sample) > MAX_EDGE_PX * 2
        ) {
            sample *= 2
        }
        val decode = BitmapFactory.Options()
        decode.inSampleSize = sample
        decode.inPreferredConfig = Bitmap.Config.RGB_565
        var raw: Bitmap?
        try {
            context.contentResolver.openInputStream(uri).use { stream ->
                if (stream == null) return null
                raw = BitmapFactory.decodeStream(stream, null, decode)
            }
        } catch (error: IOException) {
            return null
        } catch (error: SecurityException) {
            return null
        } catch (error: OutOfMemoryError) {
            return null
        }
        if (raw == null) return null
        val w: Int = raw.getWidth()
        val h: Int = raw.getHeight()
        if (w <= MAX_EDGE_PX && h <= MAX_EDGE_PX) return raw
        val ratio: Float = Math.min((MAX_EDGE_PX).toFloat() / w, (MAX_EDGE_PX).toFloat() / h)
        val targetW: Int = Math.max(1, Math.round(w * ratio))
        val targetH: Int = Math.max(1, Math.round(h * ratio))
        try {
            val scaled: Bitmap = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
            if (scaled != raw) raw.recycle()
            return scaled
        } catch (error: OutOfMemoryError) {
            raw.recycle()
            return null
        }
    }
}
