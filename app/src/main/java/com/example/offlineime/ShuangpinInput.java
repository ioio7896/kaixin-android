package com.example.offlineime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Xiaohe key assignments. Query expansion never changes the raw two-key composition. */
final class ShuangpinInput {
    private final Map<Integer, String> locks = new HashMap<>();
    private String raw = "";
    private long revision;
    long revision() { return revision; }
    private long decodedRevision = -1;
    private String constraint = "";
    private int[] spans = new int[0];
    private List<Path> cachedPaths = Collections.emptyList();

    static final class Path {
        final String query;
        final List<String> readings;

        Path(String query) {
            this.query = query;
            readings = query.isEmpty() ? Collections.emptyList() : Arrays.asList(query.split("'"));
        }
    }

    static String encode(String syllable) { return NativeEngine.encodeShuangpin(syllable); }
    void unlock(int start) { if (locks.remove(start) != null) revision++; }
    void clear() {
        if (!raw.isEmpty() || !locks.isEmpty()) revision++;
        raw = ""; locks.clear();
    }
    void sync(String value) {
        if (raw.equals(value)) return;
        int common = 0;
        while (common < Math.min(raw.length(), value.length()) && raw.charAt(common) == value.charAt(common)) common++;
        // Locks refer to raw spans, so any edit invalidates that syllable and its successors.
        final int stableEnd = common;
        locks.keySet().removeIf(position -> position + 2 > stableEnd);
        raw = value;
        revision++;
    }
    void consumePrefix(String value, int consumed) {
        sync(value);
        int end = Math.max(0, Math.min(consumed, value.length()));
        Map<Integer, String> remaining = new HashMap<>();
        for (Map.Entry<Integer, String> lock : locks.entrySet()) {
            if (lock.getKey() >= end) remaining.put(lock.getKey() - end, lock.getValue());
        }
        locks.clear(); locks.putAll(remaining);
        raw = value.substring(end);
        revision++;
    }
    String signature(String input) {
        sync(input);
        StringBuilder result = new StringBuilder();
        List<Integer> positions = new ArrayList<>(locks.keySet()); Collections.sort(positions);
        for (int position : positions) result.append(position).append('=').append(locks.get(position)).append(';');
        return result.toString();
    }
    boolean select(String input, int start, int end, String reading) {
        sync(input);
        if (end - start != 2 || start < 0 || end > input.length()
                || !encode(reading).equals(input.substring(start, end))) return false;
        locks.put(start, reading); revision++; return true;
    }
    boolean selected(int start, String reading) { return reading.equals(locks.get(start)); }
    static List<String> choices(String entered) {
        return Arrays.asList(NativeEngine.shuangpinChoices(entered));
    }

    private void decode(String input) {
        sync(input);
        if (decodedRevision == revision) return;
        spans = input.length() <= 96 ? new int[input.length() * 2] : new int[0];
        String[] rows = NativeEngine.decodeShuangpin(input, signature(input), spans);
        constraint = rows.length > 0 ? rows[0] : "";
        List<Path> paths = new ArrayList<>();
        for (int i = 1; i < rows.length; i++) paths.add(new Path(rows[i]));
        cachedPaths = Collections.unmodifiableList(paths);
        decodedRevision = revision;
    }

    List<Path> paths(String input) {
        decode(input);
        return cachedPaths;
    }

    String constraint(String input) {
        decode(input);
        return constraint;
    }

    List<PinyinPathEditor.Segment> segments(String input, String preferred) {
        List<Path> paths = paths(input);
        if (paths.isEmpty()) return Collections.emptyList();
        Path chosen = paths.get(0);
        for (Path path : paths) if (path.query.replace('\'', ' ').equals(preferred)) { chosen = path; break; }
        List<PinyinPathEditor.Segment> result = new ArrayList<>();
        for (int i = 0; i < chosen.readings.size(); i++) {
            int start = spans[i * 2];
            int end = spans[i * 2 + 1];
            String reading = chosen.readings.get(i);
            result.add(new PinyinPathEditor.Segment(start, end, reading, reading.length(), locks.containsKey(start), end - start < 2));
        }
        return result;
    }
}
