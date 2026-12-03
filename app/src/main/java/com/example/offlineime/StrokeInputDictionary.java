package com.example.offlineime;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Bundled five-stroke index covering simplified and traditional Han characters.
 *
 * <p>Lookups run in the memory-mapped Rust dictionary; this class only validates
 * the query and hands the result back. There is no Java index fallback, so the
 * stroke data has a single owner and never occupies the Java heap.
 */
final class StrokeInputDictionary {
    private static volatile StrokeInputDictionary instance;

    static StrokeInputDictionary get(Context context) {
        StrokeInputDictionary ready = instance;
        if (ready != null) return ready;
        synchronized (StrokeInputDictionary.class) {
            if (instance == null) instance = new StrokeInputDictionary();
            return instance;
        }
    }

    private StrokeInputDictionary() { }

    static boolean isConcreteStrokeSequence(String value) {
        if (value == null || value.isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '1' || c > '5') return false;
        }
        return true;
    }

    static boolean isValidStrokeSequence(String value) {
        if (value == null || value.isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c < '1' || c > '5') && c != '?') return false;
        }
        return true;
    }

    List<PinyinDictionary.Entry> suggest(Context context, String strokes, int limit) {
        if (!isValidStrokeSequence(strokes))
            return Collections.emptyList();
        boolean traditional = "traditional".equals(context.getSharedPreferences(
                "settings", Context.MODE_PRIVATE).getString("output_script", "simplified"));
        return suggest(strokes, traditional, limit);
    }

    List<PinyinDictionary.Entry> suggest(String strokes, boolean traditional, int limit) {
        if (!isValidStrokeSequence(strokes) || limit <= 0)
            return Collections.emptyList();
        List<PinyinDictionary.Entry> nativeResult =
                PinyinDictionary.suggestStrokeNative(strokes, traditional, limit);
        return nativeResult == null ? Collections.emptyList() : nativeResult;
    }

    List<String> suggestCharacters(Context context, String strokes, int limit) {
        ArrayList<String> result = new ArrayList<>();
        for (PinyinDictionary.Entry entry : suggest(context, strokes, limit)) result.add(entry.word);
        return result;
    }
}
