package com.example.offlineime;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Bounded CTC prefix beam search. Blank separates repeated characters such as 人人.
 * The beam search itself runs in the zero-allocation Rust decoder; Java only
 * unpacks its result. When the native library cannot be used the recogniser
 * yields no candidates instead of falling back to a second implementation.
 */
final class CtcHandwritingDecoder {
    static final int CHOICES = 7;
    static final int MAX_CHARACTERS = 12;

    static final class Result {
        final List<String> candidates;
        final float confidence;
        Result(List<String> candidates, float confidence) {
            this.candidates = candidates; this.confidence = confidence;
        }
    }

    static Result decode(int[] ids, float[] probabilities, int steps, String[] labels, boolean single) {
        if (Thread.currentThread().isInterrupted()) return new Result(Collections.emptyList(), 0);
        Result nativeResult = decodeNative(ids, probabilities, steps, labels, single);
        return nativeResult == null ? new Result(Collections.emptyList(), 0) : nativeResult;
    }

    private static Result decodeNative(int[] ids, float[] probabilities, int steps, String[] labels, boolean single) {
        byte[] encoded;
        try {
            encoded = NativeEngine.decodeCtc(ids, probabilities, steps, single);
        } catch (LinkageError ignored) {
            return null;
        }
        if (encoded == null || encoded.length < 16) return null;
        ByteBuffer buf = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        float confidence = buf.getFloat();
        int greedyCount = buf.getInt();
        int lastEmitted = buf.getInt();
        int seqCount = buf.getInt();
        LinkedHashSet<String> texts = new LinkedHashSet<>();
        StringBuilder value = new StringBuilder();
        for (int s = 0; s < seqCount; s++) {
            if (!buf.hasRemaining()) break;
            int len = buf.get() & 0xff;
            if (buf.remaining() < len * 4) break;
            value.setLength(0);
            boolean valid = true;
            for (int k = 0; k < len; k++) {
                int id = buf.getInt();
                if (id <= 0 || id >= labels.length) { valid = false; continue; }
                value.append(labels[id]);
            }
            if (!valid) continue;
            String text = value.toString().trim();
            int count = text.codePointCount(0, text.length());
            if (count == 0 || count > MAX_CHARACTERS || (single && count != 1)) continue;
            texts.add(text);
            if (texts.size() >= 12) break;
        }
        if (single && (greedyCount != 1 || lastEmitted >= labels.length || lastEmitted < 1
                || texts.isEmpty() || !texts.iterator().next().equals(labels[lastEmitted]))) confidence = 0;
        return new Result(new ArrayList<>(texts), confidence);
    }

    static boolean isAllowedLabel(String label) {
        if (label == null || label.isEmpty()) return false;
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            i += Character.charCount(cp);
            if (!(Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN
                    || Character.isLetterOrDigit(cp) || "，。！？、；：,.!?-· ".indexOf(cp) >= 0)) {
                return false;
            }
        }
        return true;
    }
}
