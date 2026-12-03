package com.example.offlineime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Ephemeral geometry only. Coordinates are never persisted or printed. */
final class TouchCorrectionModel {
    static final class Alternative {
        final char letter;
        final float cost;
        Alternative(char letter, float cost) { this.letter = letter; this.cost = cost; }
    }
    static final class Sample {
        final char letter;
        final List<Alternative> alternatives;
        Sample(char letter, List<Alternative> alternatives) {
            this.letter = letter;
            this.alternatives = Collections.unmodifiableList(new ArrayList<>(alternatives));
        }
    }
    private final ArrayList<Sample> samples = new ArrayList<>();
    private String raw = "";
    private long revision;
    long revision() { return revision; }
    void clear() {
        if (!raw.isEmpty() || !samples.isEmpty()) revision++;
        raw = ""; samples.clear();
    }
    String signature() {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < samples.size(); i++) {
            Sample sample = samples.get(i);
            if (sample == null || sample.alternatives.isEmpty()) continue;
            result.append(i).append(':');
            for (Alternative alternative : sample.alternatives)
                result.append(alternative.letter).append(Math.round(alternative.cost * 16)).append(',');
            result.append(';');
        }
        return result.toString();
    }
    void sync(String input) {
        if (raw.equals(input)) return;
        samples.clear();
        for (int i = 0; i < input.length(); i++) samples.add(null);
        raw = input;
        revision++;
    }
    void insert(String before, int cursor, String value, Sample sample) {
        sync(before);
        for (int i = 0; i < value.length(); i++)
            samples.add(cursor + i, i == 0 && sample != null && sample.letter == value.charAt(i) ? sample : null);
        raw = before.substring(0, cursor) + value + before.substring(cursor);
        revision++;
    }
    void delete(String before, int start, int end) {
        sync(before);
        samples.subList(start, end).clear();
        raw = before.substring(0, start) + before.substring(end);
        revision++;
    }
    /** Triples of raw key position, neighboring letter and quantized touch cost. */
    int[] alternatives(String input) {
        if (!raw.equals(input) || input.length() < 4 || input.length() > 32 || input.indexOf('\'') >= 0)
            return null;
        int count = 0;
        for (Sample sample : samples) if (sample != null) count += sample.alternatives.size();
        if (count == 0) return null;
        int[] result = new int[count * 3];
        int at = 0;
        for (int i = 0; i < samples.size(); i++) {
            Sample sample = samples.get(i);
            if (sample == null) continue;
            for (Alternative alternative : sample.alternatives) {
                result[at++] = i;
                result[at++] = alternative.letter;
                result[at++] = 180 + Math.round(alternative.cost * 260);
            }
        }
        return result;
    }
}
