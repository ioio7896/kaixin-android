package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.content.res.AssetManager
import android.util.Log
import com.example.offlineime.OfflineImeService.Mode

/** Android query facade. NativeLexicon owns the handle, PersonalDictionary owns persistence. */
internal class PinyinDictionary(
    private val app: Context?,
    private val open: (Context?) -> Long
) : AutoCloseable {
    constructor(assets: AssetManager, context: Context?) :
        this(context?.applicationContext, { NativeLexicon.openAsset(assets, it) })

    private val lexicon = NativeLexicon()
    private val settings = app?.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshCachedSettings() }
    @Volatile private var options = readOptions()
    @Volatile private var loaded = false
    private val personal = app?.let { PersonalDictionary(it, requireNotNull(settings), lexicon) { options.privacy } }

    init {
        settings?.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun readOptions() = DictionaryOptions.read(
        settings?.getString(DictionaryOptions.PREF_SINGLE_MODE, DictionaryOptions.EXACT)
    ) { key, fallback -> settings?.getBoolean(key, fallback) ?: fallback }

    fun refreshCachedSettings() {
        options = readOptions()
    }

    fun isLoaded() = loaded
    fun isUserDataReady() = personal?.ready == true
    fun flags(mode: Mode, creating: Boolean, names: Boolean) = options.flags(mode, creating, names)

    /** Loaded signals completion even if mapping failed. A concurrent close rejects a late handle. */
    @Synchronized
    fun load(onFinished: Runnable?) {
        try {
            if (loaded) return
            val opened = open(app)
            if (opened == 0L) Log.e(NativeLexicon.TAG, "Native lexicon unavailable")
            else if (lexicon.attach(opened)) reloadManagedWords()
        } catch (failure: RuntimeException) {
            Log.e(NativeLexicon.TAG, "Native lexicon failed", failure)
        } finally {
            loaded = true
            onFinished?.run()
        }
    }

    override fun close() {
        settings?.unregisterOnSharedPreferenceChangeListener(listener)
        lexicon.close()
        personal?.close()
    }

    fun cancelQueries() = lexicon.read { NativeEngine.cancelQueries(it) } ?: 0L

    fun setBlockedWords(words: Collection<String>?) {
        val array = words.orEmpty().toTypedArray()
        lexicon.read { NativeEngine.setBlockedWords(it, array) }
    }

    fun lookup(
        mode: Mode, raw: String?, constraint: String?, previous2: String?, previous: String?,
        flags: Int, limit: Int, touches: IntArray?, creationStrokes: String?
    ): LookupResult {
        QueryWork.check()
        if (raw.isNullOrEmpty()) return LookupResult(emptyList(), false)
        val rows = lexicon.read {
            NativeEngine.query(it, nativeMode(mode), raw, constraint.orEmpty(), previous2.orEmpty(),
                previous.orEmpty(), flags, limit, touches, creationStrokes.orEmpty(), QueryWork.cancelGen())
        }
        QueryWork.check()
        return CandidateCodec.decode(rows, raw.length)
    }

    fun emojiSuggestions(word: String): Array<String>? = lexicon.read { NativeEngine.emojiSuggestions(it, word) }

    fun predict(previous2: String?, previous: String?, limit: Int): List<Entry> {
        if (previous.isNullOrEmpty()) return emptyList()
        val words = lexicon.read { NativeEngine.predict(it, previous2.orEmpty(), previous, limit, options.basicContext) }
        return words.orEmpty().mapIndexed { index, word -> Entry(word, 1000 - index) }
    }

    fun paths(raw: String?, numeric: Boolean): List<List<String>> {
        if (raw.isNullOrEmpty()) return emptyList()
        val paths = lexicon.read { NativeEngine.paths(it, raw, numeric, options.doubleInitials, 32) }
        return paths.orEmpty().mapNotNull { if (it.isEmpty()) null else it.split('\'') }
    }

    fun syllableChoices(raw: String?, numeric: Boolean): List<String> {
        if (raw.isNullOrEmpty()) return emptyList()
        return lexicon.read { NativeEngine.syllableChoices(it, raw, numeric) }?.asList().orEmpty()
    }

    fun wordReadings(word: String?): List<String> {
        if (word.isNullOrEmpty()) return emptyList()
        return lexicon.read { NativeEngine.readings(it, word) }?.asList().orEmpty()
    }

    fun wordPronunciation(word: String?) = wordReadings(word).firstOrNull().orEmpty()

    fun learn(reading: String?, word: String?, english: Boolean): Int {
        if (!isUserDataReady() || word.isNullOrEmpty()) return 0
        return lexicon.read { NativeEngine.learn(it, reading.orEmpty(), word, english) } ?: 0
    }

    fun learnContext(previous2: String?, previous: String?, word: String) {
        if (isUserDataReady()) lexicon.read { NativeEngine.learnContext(it, previous2.orEmpty(), previous.orEmpty(), word) }
    }

    fun addCustomWord(code: String?, word: String?, usage: String?) {
        if (!isUserDataReady() || word.isNullOrBlank()) return
        val english = usage == "en"
        pin(code, if (english) word.trim().lowercase() else word.trim(), english)
        persistLearnedWords()
    }

    private fun pin(code: String?, word: String, english: Boolean) {
        lexicon.read {
            if (NativeEngine.learn(it, code.orEmpty(), word, english) != 0) NativeEngine.setPinned(it, word, true)
        }
    }

    fun adjustPreference(input: String?, word: String, action: String) {
        if (personal == null || personal.updateCustomPreference(word, action) || !personal.ready) return
        when (action) {
            "pin" -> pin(wordPronunciation(word).ifEmpty { input.orEmpty() }, word, false)
            "delete" -> lexicon.read { NativeEngine.forget(it, word) }
            else -> lexicon.read { NativeEngine.setPinned(it, word, false) }
        }
        persistLearnedWords()
    }

    fun reloadManagedWords() { personal?.reload() }
    fun persistLearnedWords() { personal?.persist() }
    fun discardClearedUserData() { personal?.discard() }

    class Entry @JvmOverloads constructor(
        @JvmField val word: String,
        @JvmField val score: Int,
        @JvmField val matchTier: Int = TIER_EXACT_FULL,
        @JvmField val pinned: Boolean = false,
        @JvmField val corpusScore: Int = score,
        @JvmField val rankingTier: Int = matchTier,
        @JvmField val originalWord: String = word
    ) {
        @JvmField val codePointLength = word.codePointCount(0, word.length)
        @JvmField var personalBonus = 0
        @JvmField var contextBonus = 0
        @JvmField var correctionPenalty = 0
        @JvmField var newWordPriorityUntil = 0L
        @JvmField var recentWordPriorityUntil = 0L
        @JvmField var recentWordUsedAt = 0L
        @JvmField var nineStation = false
        @JvmField var emojiSuggestion = false
        @JvmField var consumedLength = 0
        @JvmField var pronunciation = ""
        @JvmField var queryText = ""
        @JvmField var inputVersion = ""
        @JvmField var wordSegments: List<String> = emptyList()

        fun withInput(consumed: Int, reading: String?) = copy(word, consumed, reading.orEmpty())

        fun withDisplayWord(displayWord: String) =
            if (displayWord == word) this else copy(displayWord, consumedLength, pronunciation)

        private fun copy(displayWord: String, consumed: Int, reading: String) =
            Entry(displayWord, score, matchTier, pinned, corpusScore, rankingTier, originalWord).also {
                it.consumedLength = consumed
                it.pronunciation = reading
                it.queryText = queryText
                it.wordSegments = wordSegments
                it.inputVersion = inputVersion
                it.personalBonus = personalBonus
                it.contextBonus = contextBonus
                it.correctionPenalty = correctionPenalty
                it.newWordPriorityUntil = newWordPriorityUntil
                it.recentWordPriorityUntil = recentWordPriorityUntil
                it.recentWordUsedAt = recentWordUsedAt
                it.nineStation = nineStation
                it.emojiSuggestion = emojiSuggestion
            }
    }

    class Selection(
        @JvmField val code: String?, @JvmField val word: String, @JvmField val usage: String,
        @JvmField val skipped: String?, @JvmField val tier: Int, @JvmField val assembled: Boolean
    )

    companion object {
        const val DICTIONARY_ASSET = "engine/kaixin.dict"
        const val WORDS_PREFS = "user_words"
        const val WORDS_KEY = "offline_ime_words"
        const val CONTEXT_PREFS = "context_model"
        const val CONTEXT_KEY = "offline_ime_context"
        const val TIER_USER = EngineContract.TIER_USER
        const val TIER_EXACT_FULL = EngineContract.TIER_EXACT_FULL
        const val TIER_EXACT_SHORT = EngineContract.TIER_EXACT_SHORT
        const val TIER_MIXED = EngineContract.TIER_MIXED
        const val TIER_PREFIX = EngineContract.TIER_PREFIX
        const val TIER_FUZZY = EngineContract.TIER_FUZZY
        const val TIER_COMPOSED = EngineContract.TIER_COMPOSED

        @JvmStatic fun nativeMode(mode: Mode) = when (mode) {
            Mode.NINE -> EngineContract.MODE_NINE
            Mode.ENGLISH -> EngineContract.MODE_ENGLISH
            else -> EngineContract.MODE_PINYIN
        }

        @JvmStatic fun toT9(code: String) = buildString(code.length) {
            for (letter in code) {
                val c = letter.lowercaseChar()
                append(if (c in 'a'..'z') "22233344455566677778889999"[c - 'a'] else c)
            }
        }

        @JvmStatic fun convertHanNative(text: String?, traditional: Boolean): String? =
            if (text.isNullOrEmpty()) null else NativeLexicon.readActive { NativeEngine.convertHan(it, text, traditional) }

        @JvmStatic fun convertHanBatchNative(words: Array<String>, traditional: Boolean): Array<String?>? =
            NativeLexicon.readActive {
                QueryWork.check()
                NativeEngine.convertHanBatch(it, words, traditional, QueryWork.cancelGen())
            }

        @JvmStatic fun suggestStrokeNative(strokes: String, traditional: Boolean, limit: Int): List<Entry>? {
            val rows = NativeLexicon.readActive {
                QueryWork.check()
                NativeEngine.suggestStroke(it, strokes, traditional, limit, QueryWork.cancelGen())
            } ?: return null
            QueryWork.check()
            return CandidateCodec.decodeStrokes(rows, strokes)
        }

        @JvmStatic fun managedWords(context: Context) = ManagedWords.list(context)
        @JvmStatic fun deleteManagedWord(context: Context, word: String) = ManagedWords.edit(context, word, null)
        @JvmStatic fun renameManagedWord(context: Context, before: String, after: String) =
            ManagedWords.edit(context, before, after)
        @JvmStatic fun clearStoredUserWords(context: Context) = ManagedWords.clear(context, UserStore.WORDS)
        @JvmStatic fun clearStoredContext(context: Context) = ManagedWords.clear(context, UserStore.CONTEXT)
    }
}
