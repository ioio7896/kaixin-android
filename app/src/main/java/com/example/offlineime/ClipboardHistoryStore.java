package com.example.offlineime;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import android.database.sqlite.SQLiteDatabase;
import android.database.Cursor;
import android.content.SharedPreferences;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Accessed exclusively on PersonalDataIO. Only changed rows are encrypted again. */
final class ClipboardHistoryStore {
    private static final String PREFS = "clipboard_history";
    private static final String KEY_ALIAS = "offline_ime_clipboard";
    private static final String ROW_KEY = "offline_ime_clipboard_rows";
    private static final String DB = "clipboard.db";
    private static final int DEFAULT_RECENT_LIMIT = 50, DEFAULT_MAX_AGE_DAYS = 7;
    static final int MAX_TEXT_CHARS = 32768;
    private static final int MAX_TEXT_BYTES = 96 * 1024, MAX_TOTAL_BYTES = 5 * 1024 * 1024, MAX_PINNED = 100;
    private static volatile ClipboardHistoryStore active;
    private final Context context;
    private final SharedPreferences settings;
    private SQLiteDatabase db;
    private List<Entry> cache;
    private final java.util.HashMap<String,Entry> byText=new java.util.HashMap<>();
    private void publish(List<Entry> rows) {
        cache=rows;
        byText.clear();
        if (rows!=null) for (Entry e:rows) byText.put(e.text,e);
    }
    static void clearFromSettings(Context context) {
        ClipboardHistoryStore store=active;
        boolean owned=store==null;
        if (owned) store=new ClipboardHistoryStore(context);
        try { store.clear(); }
        finally { if (owned) store.close(); }
    }
    private boolean suspended;
    private long checkpoint;
    private String fallback = "";

    static final class Entry {
        final String text, key;
        final long timestamp, rank;
        final boolean pinned;
        final int bytes;
        private Boolean protectedText;
        private String category;
        boolean sensitive(boolean phone) {
            if (protectedText==null) protectedText=ClipboardRules.sensitive(text,false);
            return protectedText || phone && ClipboardRules.hasPhone(text);
        }
        String category() {
            if (category==null) category=ClipboardRules.category(text);
            return category;
        }
        Entry(String text, long time, boolean pinned) { this(text, time, pinned, time); }
        Entry(String text, long time, boolean pinned, long rank) {
            this(text,time,pinned,rank,java.util.UUID.randomUUID().toString());
        }
        Entry(String text,long time,boolean pinned,long rank,String rowKey) {
            this.text = text;
            this.timestamp = time;
            this.pinned = pinned;
            this.rank = rank;
            bytes = text == null ? 0 : text.getBytes(UTF_8).length;
            key = rowKey;
        }
    }

    ClipboardHistoryStore(Context context) {
        this.context = context.getApplicationContext();
        settings = context.getSharedPreferences("settings", 0);
        active = this;
    }

    void releaseMemory() { publish(null); }
    void close() {
        if (db != null) db.close();
        db = null;
        publish(null);
        if (active == this) active = null;
    }
    static void flushBeforeGlobalClear() {
        ClipboardHistoryStore store = active;
        if (store != null) {
            store.suspended = true;
            store.close();
            active = store;
        }
    }
    static boolean deleteDatabase(Context context) {
        boolean removed = !context.getDatabasePath(DB).exists() || context.deleteDatabase(DB);
        return removed && SecureLocalStore.clear(context, "clipboard_rows", ROW_KEY);
    }
    void resumeAfterGlobalClear() { publish(null); suspended = false; }

    private byte[] seal(String key, String text) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, SecureLocalStore.getOrCreateKey(ROW_KEY));
        cipher.updateAAD(key.getBytes(UTF_8));
        byte[] iv = cipher.getIV(), bytes = cipher.doFinal(text.getBytes(UTF_8));
        return java.nio.ByteBuffer.allocate(iv.length + bytes.length).put(iv).put(bytes).array();
    }
    private String open(String key, byte[] data) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, SecureLocalStore.existingKey(ROW_KEY), new GCMParameterSpec(128, data, 0, 12));
        cipher.updateAAD(key.getBytes(UTF_8));
        return new String(cipher.doFinal(data, 12, data.length - 12), UTF_8);
    }

    private List<Entry> load() {
        if (suspended) throw new IllegalStateException();
        if (cache != null) return cache;
        if (db == null) db = context.openOrCreateDatabase(DB, 0, null);
        db.execSQL("CREATE TABLE IF NOT EXISTS clips(k TEXT PRIMARY KEY, body BLOB, t INTEGER, pin INTEGER, r INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS state(k INTEGER PRIMARY KEY, stamp INTEGER, fallback BLOB, cleaned INTEGER DEFAULT 0)");
        ArrayList<Entry> rows = new ArrayList<>();
        boolean migrated, cleaned;
        try (Cursor state = db.rawQuery("SELECT stamp,fallback,cleaned FROM state", null);
             Cursor cursor = db.rawQuery("SELECT k,body,t,pin,r FROM clips", null)) {
            migrated = state.moveToFirst();
            cleaned = migrated && state.getInt(2) != 0;
            checkpoint = migrated ? state.getLong(0) : context.getSharedPreferences("clipboard_capture_state",0).getLong("last_timestamp",0);
            fallback = migrated && !state.isNull(1) ? open("fallback",state.getBlob(1)) : "";
            while (cursor.moveToNext()) {
                String k = cursor.getString(0);
                rows.add(new Entry(open(k, cursor.getBlob(1)), cursor.getLong(2), cursor.getInt(3)!=0, cursor.getLong(4), k));
            }
        } catch (Exception e) { throw new IllegalStateException(e); }
        if (!migrated) {
            SecureLocalStore.ReadResult old = SecureLocalStore.readResult(context,PREFS,KEY_ALIAS);
            if (!old.succeeded()) throw new IllegalStateException();
            try {
                if (!old.value.isEmpty()) {
                    JSONArray data = new JSONArray(old.value);
                    for (int i=0;i<data.length();i++) {
                        JSONObject item=data.getJSONObject(i);
                        rows.add(new Entry(item.getString("text"),item.getLong("time"),item.optBoolean("pinned")));
                    }
                } else {
                    SharedPreferences prefs = context.getSharedPreferences(PREFS,0);
                    for (int i=0;i<500;i++) {
                        String t=prefs.getString("item_"+i,null);
                        if (canStore(t)) rows.add(new Entry(t,prefs.getLong("time_"+i,System.currentTimeMillis()),prefs.getBoolean("fixed_"+t.hashCode(),false)));
                    }
                }
            } catch (Exception e) { throw new IllegalStateException(e); }
            persist(normalize(rows),checkpoint,"");
        } else publish(rows);
        if (!cleaned) {
            if (!SecureLocalStore.clear(context,PREFS,KEY_ALIAS)) { publish(null); throw new IllegalStateException(); }
            db.execSQL("UPDATE state SET cleaned=1");
        }
        return cache;
    }

    private void persist(List<Entry> next, long stamp, String token) {
        if (suspended) throw new IllegalStateException();
        java.util.HashSet<Entry> kept = new java.util.HashSet<>(next);
        java.util.HashSet<Entry> prior = new java.util.HashSet<>();
        if (cache != null) prior.addAll(cache);
        db.beginTransaction();
        try {
            for (Entry old : prior) if (!kept.contains(old)) db.delete("clips","k=?",new String[]{old.key});
            for (Entry e : next) if (!prior.contains(e))
                db.execSQL("INSERT INTO clips VALUES(?,?,?,?,?)",new Object[]{e.key,seal(e.key,e.text),e.timestamp,e.pinned?1:0,e.rank});
            db.execSQL("INSERT OR IGNORE INTO state(k) VALUES(1)");
            db.execSQL("UPDATE state SET stamp=?,fallback=?",new Object[]{stamp,token.isEmpty()?null:seal("fallback",token)});
            db.setTransactionSuccessful();
        } catch (Exception error) { throw new IllegalStateException(error); }
        finally { db.endTransaction(); }
        checkpoint=stamp;
        fallback=token;
        publish(next);
    }

    private List<Entry> normalize(List<Entry> rows) {
        return applyPolicy(rows,recentLimit(),maxAgeDays(),System.currentTimeMillis());
    }
    private void save(List<Entry> rows) { persist(normalize(rows),checkpoint,fallback); }
    List<Entry> listEntries() {
        List<Entry> original=load(), valid=normalize(original);
        if (original.size()!=valid.size()) save(valid);
        else cache=valid;
        return valid;
    }
    List<Entry> snapshot() { return listEntries(); }
    private Entry find(String text) {
        load();
        return byText.get(text);
    }
    boolean capture(String text,long stamp,boolean event) {
        List<Entry> rows=new ArrayList<>(load());
        String token=stamp==0?id(text):"";
        if (stamp>0 ? stamp<=checkpoint : token.equals(fallback) && !event) return false;
        Entry old=find(text);
        if (old==null || settings.getBoolean("clipboard_promote",true)) {
            rows.remove(old);
            long time=stamp>0?stamp:System.currentTimeMillis();
            rows.add(new Entry(text,time,old!=null && old.pinned,old!=null && old.pinned?old.rank:time));
        }
        List<Entry> next=normalize(rows);
        persist(next,Math.max(checkpoint,stamp),token);
        return find(text)!=null;
    }
    void add(String text) { if (canStore(text)) capture(text,0,true); }
    void addIfAbsent(String text) { if (find(text)==null) add(text); }
    void restore(List<Entry> entries) {
        List<Entry> rows=new ArrayList<>(load());
        for (Entry e:entries) if (find(e.text)==null) rows.add(e);
        save(rows);
    }
    void togglePinned(String text) {
        Entry e=find(text);
        if (e==null) return;
        List<Entry> rows=new ArrayList<>(load());
        if (!e.pinned && rows.stream().filter(x->x.pinned).count()>=MAX_PINNED) throw new IllegalStateException();
        rows.remove(e);
        rows.add(new Entry(text,e.timestamp,!e.pinned,System.currentTimeMillis()));
        save(rows);
    }
    void edit(String text,String replacement,boolean move) {
        Entry e=find(text);
        if (e==null || !canStore(replacement) || (!text.equals(replacement) && find(replacement)!=null)) throw new IllegalArgumentException();
        List<Entry> rows=new ArrayList<>(load());
        rows.remove(e);
        rows.add(new Entry(replacement,e.timestamp,e.pinned,move?System.currentTimeMillis():e.rank));
        List<Entry> valid=normalize(rows);
        if (valid.stream().noneMatch(item->item.text.equals(replacement))) throw new IllegalStateException();
        persist(valid,checkpoint,fallback);
    }
    void remove(String text) { removeAll(Collections.singleton(text)); }
    void removeAll(java.util.Collection<String> texts) {
        List<Entry> rows=new ArrayList<>(load());
        rows.removeIf(e->texts.contains(e.text));
        save(rows);
    }
    void clear() { load(); save(Collections.emptyList()); }

    static boolean canStore(String text) {
        return text != null && !text.trim().isEmpty() && text.length() <= MAX_TEXT_CHARS
                && text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= MAX_TEXT_BYTES;
    }

    /** Pure retention policy used by storage and deterministic JVM regression tests. */
    static List<Entry> applyPolicy(List<Entry> entries, int recentLimit, int maxAgeDays, long now) {
        int limit = Math.max(0, recentLimit);
        long cutoff = maxAgeDays == -1 ? now - 3600000L : maxAgeDays <= 0 ? Long.MIN_VALUE
                : now - maxAgeDays * 24L * 60 * 60 * 1000;
        ArrayList<Entry> pinned = new ArrayList<>();
        ArrayList<Entry> recent = new ArrayList<>();
        if (entries != null) for (Entry entry : entries) {
            if (entry == null || entry.text == null || entry.bytes > MAX_TEXT_BYTES || entry.text.length()>MAX_TEXT_CHARS || entry.text.trim().isEmpty()) continue;
            if (entry.pinned) pinned.add(entry);
            else if (entry.timestamp >= cutoff) recent.add(entry);
        }
        Comparator<Entry> newestFirst = (left, right) -> Long.compare(right.timestamp, left.timestamp);
        Collections.sort(pinned, (a,b)->Long.compare(b.rank,a.rank));
        Collections.sort(recent, newestFirst);
        if (pinned.size() > MAX_PINNED) pinned.subList(MAX_PINNED, pinned.size()).clear();
        if (recent.size() > limit) recent.subList(limit, recent.size()).clear();
        ArrayList<Entry> kept = new ArrayList<>();
        int bytes = 0;
        for (Entry entry : pinned) {
            int size = entry.bytes;
            if (bytes + size <= MAX_TOTAL_BYTES) { kept.add(entry); bytes += size; }
        }
        for (Entry entry : recent) {
            int size = entry.bytes;
            if (bytes + size <= MAX_TOTAL_BYTES) { kept.add(entry); bytes += size; }
        }
        return kept;
    }

    long nextExpiration(List<Entry> rows) {
        int days=maxAgeDays();
        if (days==0) return 0;
        long age=days==-1?3600000L:days*86400000L;
        for (int i=rows.size()-1;i>=0;i--) {
            Entry e=rows.get(i);
            if (!e.pinned) return Math.max(1,e.timestamp+age+1-System.currentTimeMillis());
        }
        return 0;
    }

    private int recentLimit() {
        String value = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getString("clipboard_limit", String.valueOf(DEFAULT_RECENT_LIMIT));
        try { return Math.max(5, Math.min(500, Integer.parseInt(value))); }
        catch (NumberFormatException ignored) { return DEFAULT_RECENT_LIMIT; }
    }

    private int maxAgeDays() {
        String value = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getString("clipboard_retention_days", String.valueOf(DEFAULT_MAX_AGE_DAYS));
        try { return Math.max(-1, Math.min(365, Integer.parseInt(value))); }
        catch (NumberFormatException ignored) { return DEFAULT_MAX_AGE_DAYS; }
    }

    static String id(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte b : digest) result.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
            return result.toString();
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
