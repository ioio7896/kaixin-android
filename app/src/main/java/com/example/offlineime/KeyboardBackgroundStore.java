package com.example.offlineime;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Local-only keyboard wallpaper store; downscales imported images into app-private storage. */
final class KeyboardBackgroundStore {
    static final String PREF_ENABLED = "custom_bg_enabled";
    static final String PREF_DIM = "custom_bg_dim";
    static final String PREF_REVISION = "custom_bg_revision";
    static final int DEFAULT_DIM = 52;
    private static final String FILE_NAME = "keyboard_bg.jpg";
    private static final int MAX_EDGE_PX = 960;

    private static Bitmap cachedBitmap;
    private static long cachedStamp = -1L;

    private KeyboardBackgroundStore() {}

    static File imageFile(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), FILE_NAME);
    }

    static boolean isActive(Context context) {
        SharedPreferences prefs = SettingsRepository.preferences(context);
        return prefs.getBoolean(PREF_ENABLED, false) && imageFile(context).isFile();
    }

    static int dimPercent(SharedPreferences prefs) {
        return clampDimPercent(SettingsRepository.integer(prefs, PREF_DIM, DEFAULT_DIM));
    }

    static int clampDimPercent(int percent) {
        return Math.max(20, Math.min(85, percent));
    }

    static synchronized Bitmap load(Context context) {
        if (!isActive(context)) return null;
        File file = imageFile(context);
        long stamp = file.lastModified() ^ (file.length() << 12);
        if (cachedBitmap != null && !cachedBitmap.isRecycled() && cachedStamp == stamp) {
            return cachedBitmap;
        }
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap decoded = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            if (decoded != null) {
                cachedBitmap = decoded;
                cachedStamp = stamp;
                return decoded;
            }
        } catch (OutOfMemoryError ignored) {
            trimMemory();
        }
        return null;
    }

    static synchronized void trimMemory() {
        cachedBitmap = null;
        cachedStamp = -1L;
    }

    static synchronized boolean importFromUri(Context context, Uri uri) {
        if (uri == null) return false;
        Bitmap decoded = decodeScaled(context, uri);
        if (decoded == null) return false;
        File target = imageFile(context);
        File temp = null;
        try {
            temp = File.createTempFile("keyboard_bg_", ".jpg", target.getParentFile());
            try (FileOutputStream out = new FileOutputStream(temp)) {
                if (!decoded.compress(Bitmap.CompressFormat.JPEG, 88, out)) return false;
                out.getFD().sync();
            }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException error) {
            return false;
        } finally {
            decoded.recycle();
            if (temp != null && temp.exists()) temp.delete();
        }
        trimMemory();
        SharedPreferences prefs = SettingsRepository.preferences(context);
        prefs.edit()
                .putBoolean(PREF_ENABLED, true)
                .putLong(PREF_REVISION, System.currentTimeMillis())
                .apply();
        return true;
    }

    static synchronized void clear(Context context) {
        File file = imageFile(context);
        if (file.exists()) file.delete();
        trimMemory();
        SharedPreferences prefs = SettingsRepository.preferences(context);
        prefs.edit()
                .putBoolean(PREF_ENABLED, false)
                .putLong(PREF_REVISION, System.currentTimeMillis())
                .apply();
    }

    static void drawCenterCrop(Canvas canvas, Bitmap bitmap, Rect bounds,
                               int scrimColor, int dimPercent, Paint paint, Rect source) {
        int bw = bitmap.getWidth(), bh = bitmap.getHeight();
        int width = bounds.width(), height = bounds.height();
        if (width <= 0 || height <= 0) return;
        float scale = Math.max((float) width / bw, (float) height / bh);
        int srcW = Math.max(1, Math.round(width / scale));
        int srcH = Math.max(1, Math.round(height / scale));
        int srcLeft = Math.max(0, (bw - srcW) / 2);
        int srcTop = Math.max(0, (bh - srcH) / 2);
        source.set(srcLeft, srcTop, Math.min(bw, srcLeft + srcW), Math.min(bh, srcTop + srcH));
        paint.setFilterBitmap(true);
        paint.setAlpha(255);
        canvas.drawBitmap(bitmap, source, bounds, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(KeyboardTheme.withAlpha(scrimColor, Math.round(255f * dimPercent / 100f)));
        canvas.drawRect(bounds, paint);
    }

    private static Bitmap decodeScaled(Context context, Uri uri) {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), uri),
                        (decoder, info, source) -> {
                            int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                            int edge = Math.max(width, height);
                            if (edge > MAX_EDGE_PX) {
                                float ratio = (float) MAX_EDGE_PX / edge;
                                decoder.setTargetSize(Math.max(1, Math.round(width * ratio)),
                                        Math.max(1, Math.round(height * ratio)));
                            }
                            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
            } catch (IOException | SecurityException | OutOfMemoryError error) {
                return null;
            }
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream probe = context.getContentResolver().openInputStream(uri)) {
            if (probe == null) return null;
            BitmapFactory.decodeStream(probe, null, bounds);
        } catch (IOException | SecurityException error) {
            return null;
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while ((bounds.outWidth / sample) > MAX_EDGE_PX * 2
                || (bounds.outHeight / sample) > MAX_EDGE_PX * 2) {
            sample *= 2;
        }
        BitmapFactory.Options decode = new BitmapFactory.Options();
        decode.inSampleSize = sample;
        decode.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap raw;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream == null) return null;
            raw = BitmapFactory.decodeStream(stream, null, decode);
        } catch (IOException | SecurityException | OutOfMemoryError error) {
            return null;
        }
        if (raw == null) return null;
        int w = raw.getWidth(), h = raw.getHeight();
        if (w <= MAX_EDGE_PX && h <= MAX_EDGE_PX) return raw;
        float ratio = Math.min((float) MAX_EDGE_PX / w, (float) MAX_EDGE_PX / h);
        int targetW = Math.max(1, Math.round(w * ratio));
        int targetH = Math.max(1, Math.round(h * ratio));
        try {
            Bitmap scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true);
            if (scaled != raw) raw.recycle();
            return scaled;
        } catch (OutOfMemoryError error) {
            raw.recycle();
            return null;
        }
    }
}
