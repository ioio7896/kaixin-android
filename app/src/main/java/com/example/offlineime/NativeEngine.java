package com.example.offlineime;

/** JNI bridge to the Rust pinyin engine (engine/ in the project root). */
final class NativeEngine {
    static final int MODE_PINYIN = EngineContract.MODE_PINYIN;
    static final int MODE_NINE = EngineContract.MODE_NINE;
    static final int MODE_ENGLISH = EngineContract.MODE_ENGLISH;

    static final int FLAG_FULL = EngineContract.FLAG_FULL;
    static final int FLAG_SHORT = EngineContract.FLAG_SHORT;
    static final int FLAG_FUZZY = EngineContract.FLAG_FUZZY;
    static final int FLAG_SENTENCE = EngineContract.FLAG_SENTENCE;
    static final int FLAG_MIXED_ENGLISH = EngineContract.FLAG_MIXED_ENGLISH;
    static final int FLAG_BASIC_CONTEXT = EngineContract.FLAG_BASIC_CONTEXT;
    static final int FLAG_NAMES = EngineContract.FLAG_NAMES;
    static final int FLAG_CREATION = EngineContract.FLAG_CREATION;
    static final int FLAG_DOUBLE_INITIALS = EngineContract.FLAG_DOUBLE_INITIALS;
    static final int FLAG_NINE_COMPLETION = EngineContract.FLAG_NINE_COMPLETION;
    static final int FLAG_SPELLING_CORRECTION = EngineContract.FLAG_SPELLING_CORRECTION;
    static final int FLAG_TRADITIONAL = EngineContract.FLAG_TRADITIONAL;
    /** Fuzzy pairs zh/z, ch/c, sh/s, n/l, h/f, ang/an, eng/en, ing/in, iang/ian start here. */
    static final int FUZZY_SHIFT = EngineContract.FUZZY_SHIFT;

    /** Separator between constraint parts. */
    static final char UNIT = (char) EngineContract.PART_SEPARATOR;

    private static final String[] STANDARD;

    static {
        System.loadLibrary("kaixin_engine");
        STANDARD = standardSyllables();
    }

    private NativeEngine() { }

    static String[] standard() { return STANDARD.clone(); }

    static native long openFd(int fd, long offset, long length);
    static native long openFile(String path);
    static native void close(long handle);
    static native long cancelQueries(long handle);
    private static native String[] standardSyllables();

    static native String encodeShuangpin(String syllable);
    static native String[] shuangpinChoices(String keys);
    /** Encoded query constraint followed by up to eight display paths. */
    static native String[] decodeShuangpin(String raw, String locks, int[] spans);

    /** Versioned KX frame decoded by CandidateCodec. */
    static native byte[] query(long handle, int mode, String raw, String constraint,
                               String previous2, String previous, int flags, int limit, int[] touches, String creationStrokes,
                               long cancelGen);
    static native String[] paths(long handle, String raw, boolean numeric, boolean doubleInitials, int limit);
    static native String[] emojiSuggestions(long handle, String word);
    static native String[] syllableChoices(long handle, String raw, boolean numeric);
    static native String[] predict(long handle, String previous2, String previous, int limit, boolean basic);
    static native String[] readings(long handle, String word);
    /** Canonical {@code syl'syl} reading, or {@code !message} when invalid. */
    static native String canonicalReading(String code, String word);

    // 0 rejected, 1 pending confirmation, 2 visible ranking changed.
    static native int learn(long handle, String reading, String word, boolean english);
    static native void learnContext(long handle, String previous2, String previous, String word);
    /** Rows of word, readings (';'), aliases (';'), pinned ("1"/"0"). */
    static native void setCustomWords(long handle, String[] rows);
    static native void setBlockedWords(long handle, String[] words);
    /** Returns the word and context revisions. A null argument keeps the current data of that kind. */
    static native long[] importUser(long handle, String words, String context);
    /** Imports binary (KXUSR1/KXCTX2) or legacy UTF-8 text stores without UTF-16 JNI copies. */
    static native long[] importUserBinary(long handle, byte[] words, byte[] context);
    /** Revisions followed by the serialized stores that changed, captured under one native lock. */
    static native String[] snapshotUser(long handle, long savedWords, long savedContext);
    /** Packed binary snapshot: wordsRev, ctxRev, wordsLen, wordsBytes, ctxLen, ctxBytes; null if unchanged. */
    static native byte[] snapshotUserBinary(long handle, long savedWords, long savedContext);
    /** Decodes KXUSR1 or UTF-8 learned words to tab-separated rows, or null on an invalid payload. */
    static native String decodeWordsToText(byte[] raw);
    /** Well-formed learned-word rows (tab-joined), or null on an invalid payload. */
    static native String[] wordStoreRows(byte[] raw);
    /** Edit all matching readings in a binary or legacy learned-word store. Null replacement deletes. */
    static native String editWordStore(byte[] raw, String word, String replacement);
    static native boolean forget(long handle, String word);
    static native boolean setPinned(long handle, String word, boolean pinned);
    static native String convertHan(long handle, String text, boolean traditional);
    /** Null elements denote unchanged strings; a null array means no batch was produced. */
    static native String[] convertHanBatch(long handle, String[] words, boolean traditional, long cancelGen);
    static native byte[] suggestStroke(long handle, String strokes, boolean traditional, int limit,
                                       long cancelGen);

    /** Registers the allowed-character mask for the extended handwriting CTC model. */
    static native void setCtcAllowed(byte[] allowed);
    /** Bounded CTC prefix beam search in Rust. */
    static native byte[] decodeCtc(int[] ids, float[] probs, int steps, boolean single);
    /** Geometric template matching and five-stroke classification in Rust. */
    static native byte[] analyzeStrokes(float[] coords, int[] strokeLens);

    /** Inserts clause commas at character offsets in Rust. */
    static native String voiceInsertCommas(String raw, int[] pauseOffsets, boolean autoPunct);
    /** Spoken punctuation, ITN and redundant-punctuation cleanup in Rust. */
    static native String voiceProcess(String text, boolean spokenPunctuation, boolean smartNumbers);
    /** Appends the sentence ending and trims a trailing clause comma in Rust. */
    static native String voiceFinishSentence(String text, boolean autoPunctuation);
    static native String voiceNormalizeNumbers(String text);

    /** HCCR preprocessing: 64x64 normalised float tensor, or null for blank/invalid input. */
    static native float[] preprocessHandwriting(byte[] gray, int width, int height);

    /** Rebuilds the native emoji search index. Rows are tab-separated catalog fields. */
    static native boolean emojiIndexBuild(String[] items, String[] texts, String[] wechat);
    /** Searches the native emoji index; returns glyphs in ranked order. */
    static native String[] emojiSearch(String query, String[] favorites, String[] recent,
                                       String[] custom, boolean includeWeChat);
}
