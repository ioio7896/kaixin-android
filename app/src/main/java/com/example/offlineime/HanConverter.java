package com.example.offlineime;

import android.content.Context;

/**
 * Longest-match Simplified-to-Traditional conversion.
 *
 * <p>The conversion data lives in the memory-mapped Rust dictionary, so this
 * class is a thin native entry point with no Java-side map or asset loading.
 * A null native result means the engine is unavailable; callers get the input
 * text back unchanged rather than a second implementation.
 */
final class HanConverter {
    private static volatile HanConverter instance;

    static HanConverter get(Context context) {
        HanConverter ready = instance;
        if (ready != null) return ready;
        synchronized (HanConverter.class) {
            if (instance == null) instance = new HanConverter();
            return instance;
        }
    }

    private HanConverter() { }

    String toTraditional(String text) {
        if (text == null || text.isEmpty()) return text;
        String nativeResult = PinyinDictionary.convertHanNative(text, true);
        return nativeResult == null ? text : nativeResult;
    }

    /** Returns replacements in input order, with null for words that stay the same. */
    String[] toTraditionalBatch(String[] words) {
        return convertBatch(words, true);
    }

    /** Returns simplified replacements in input order, with null for words that stay the same. */
    String[] toSimplifiedBatch(String[] words) {
        return convertBatch(words, false);
    }

    private String[] convertBatch(String[] words, boolean traditional) {
        QueryWork.check();
        String[] converted = PinyinDictionary.convertHanBatchNative(words, traditional);
        QueryWork.check();
        if (converted != null && converted.length == words.length) return converted;
        return new String[words.length];
    }

    String toSimplified(String text) {
        if (text == null || text.isEmpty()) return text;
        String nativeResult = PinyinDictionary.convertHanNative(text, false);
        return nativeResult == null ? text : nativeResult;
    }
}
