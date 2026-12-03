package com.example.offlineime;

import java.util.List;

/**
 * Offline Chinese ASR post-processor: spoken punctuation, clause/sentence punctuation,
 * and inverse text normalization. All text handling lives in the Rust engine; this
 * class only marshals arguments across the JNI boundary.
 */
final class VoiceTextPostProcessor {
    private VoiceTextPostProcessor() {}

    static String insertClauseCommas(String raw, List<Integer> pauseOffsets, boolean autoPunct) {
        if (!autoPunct || raw == null || raw.isEmpty() || pauseOffsets == null || pauseOffsets.isEmpty()) {
            return raw == null ? "" : raw;
        }
        int[] offsets = new int[pauseOffsets.size()];
        for (int i = 0; i < offsets.length; i++) {
            Integer value = pauseOffsets.get(i);
            offsets[i] = value == null ? -1 : value;
        }
        String result = NativeEngine.voiceInsertCommas(raw, offsets, autoPunct);
        return result == null ? raw : result;
    }

    static String process(String text, boolean spokenPunctuation, boolean smartNumbers) {
        if (text == null || text.isEmpty()) return "";
        String result = NativeEngine.voiceProcess(text, spokenPunctuation, smartNumbers);
        return result == null ? text : result;
    }

    static void finishSentence(StringBuilder text, boolean autoPunctuation) {
        if (!autoPunctuation || text == null || text.length() == 0) return;
        String result = NativeEngine.voiceFinishSentence(text.toString(), autoPunctuation);
        if (result == null) return;
        text.setLength(0);
        text.append(result);
    }

    static String normalizeNumbers(String input) {
        if (input == null || input.length() < 2) return input == null ? "" : input;
        String result = NativeEngine.voiceNormalizeNumbers(input);
        return result == null ? input : result;
    }
}
