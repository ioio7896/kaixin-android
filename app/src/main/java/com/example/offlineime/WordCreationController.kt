package com.example.offlineime

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.view.View
import android.view.inputmethod.InputConnection
import android.widget.Toast
import java.util.ArrayList

/**
 * Manages explicit word creation drafts, ordinary word assembly offers, name mode, and custom word
 * saves.
 */
internal class WordCreationController {
    interface Host {
        fun context(): Context

        fun mainHandler(): Handler

        fun composing(): ComposingSessionController

        fun dictionary(): PinyinDictionary?

        fun keyboardView(): KeyboardView?

        fun handwritingInput(): HandwritingView?

        fun currentInputConnection(): InputConnection?

        fun mode(): OfflineImeService.Mode

        fun setMode(mode: OfflineImeService.Mode)

        fun restoreLastChineseMode(): OfflineImeService.Mode

        fun rememberKeyboardMode(mode: OfflineImeService.Mode)

        fun isShuangpin(): Boolean

        fun isDarkMode(): Boolean

        fun isDestroyed(): Boolean

        fun isSensitiveEditor(): Boolean

        fun canSaveExplicitWord(): Boolean

        fun learningAllowed(): Boolean

        fun canLearn(): Boolean

        fun editorGeneration(): Long

        fun currentCandidateKey(): String

        fun pinyinSegments(): List<PinyinPathEditor.Segment>

        fun clearComposing(commitBest: Boolean): Boolean

        fun commitText(text: CharSequence): Boolean

        fun hidePanels()

        fun closeHandwriting()

        fun invalidateCandidates()

        fun resetCandidatePaging()

        fun updateComposing()

        fun refresh()

        fun expandCandidates()

        fun dispatchKey(key: String)

        fun rememberWord(word: String)

        fun queueAssembledWordLearning(code: String, word: String)

        fun toast(message: String)
    }

    private val host: Host
    @JvmField val session: WordCreationSession = WordCreationSession()
    @JvmField val ordinaryWordAssembly: WordCreationSession = WordCreationSession()
    @JvmField var ordinaryWordOffer: CustomWordStore.Word? = null
    @JvmField var lastCustomWordChange: CustomWordStore.Change? = null
    @JvmField var lastCustomWordNotice: String = ""
    private var customWordNoticeExpiry: Runnable? = null
    private var category: String = "普通词"
    @JvmField var nameMode: Boolean = false

    constructor(host: Host) {
        this.host = host
    }

    fun isActive(): Boolean = session.active

    fun isSaving(): Boolean = session.saving

    fun isNameMode(): Boolean = nameMode

    fun clearNameMode() {
        nameMode = false
    }

    fun toggleNameMode() {
        val mode: OfflineImeService.Mode = host.mode()
        if (
            host.isSensitiveEditor() ||
                mode != OfflineImeService.Mode.PINYIN && mode != OfflineImeService.Mode.NINE
        ) {
            return
        }
        nameMode = !nameMode
        host.hidePanels()
        host.invalidateCandidates()
        host.refresh()
        val view: KeyboardView? = host.keyboardView()
        if (view != null) view.announceForAccessibility((if (nameMode) "人名候选已开启" else "已恢复普通候选"))
        Toast.makeText(
                host.context(),
                (if (nameMode) "人名候选已开启，本输入框有效" else "已恢复普通候选"),
                Toast.LENGTH_SHORT,
            )
            .show()
    }

    fun clearAssembly() {
        ordinaryWordAssembly.clear()
    }

    fun clearAllUserData() {
        ordinaryWordAssembly.clear()
        ordinaryWordOffer = null
        session.clear()
        lastCustomWordChange = null
        lastCustomWordNotice = ""
    }

    fun clearOnStartInput() {
        ordinaryWordAssembly.clear()
        ordinaryWordOffer = null
        session.clear()
        lastCustomWordChange = null
        lastCustomWordNotice = ""
        nameMode = false
    }

    fun clearOnFinishInput() {
        session.clear()
    }

    fun isChoosingWordParts(): Boolean {
        val mode: OfflineImeService.Mode = host.mode()
        // Ordinary partial selection still needs normal phrase candidates for
        // the remaining input; only explicit word creation selects single parts.
        return (mode == OfflineImeService.Mode.PINYIN || mode == OfflineImeService.Mode.NINE) &&
            session.active
    }

    fun status(rawComposing: String): String {
        // Ordinary typing must never insert a save/undo row into the keyboard.
        return (if (session.active) session.label(rawComposing) else "")
    }

    fun hasSaveActions(): Boolean =
        host.canSaveExplicitWord() && (ordinaryWordOffer != null || lastCustomWordChange != null)

    fun trackOrdinaryWordSelection(selected: PinyinDictionary.Entry, consumed: Int) {
        val mode: OfflineImeService.Mode = host.mode()
        val composing: ComposingSessionController = host.composing()
        if (
            (mode != OfflineImeService.Mode.PINYIN && mode != OfflineImeService.Mode.NINE) ||
                selected.matchTier == PinyinDictionary.TIER_COMPOSED ||
                !host.canSaveExplicitWord()
        ) {
            ordinaryWordAssembly.clear()
            return
        }
        val complete: Boolean =
            consumed >= composing.length() ||
                composing.substring(consumed, composing.length()).replace("'", "").isEmpty()
        if (!complete || ordinaryWordAssembly.parts.isNotEmpty()) {
            var reading: String = selected.pronunciation
            if (reading.isEmpty() && mode == OfflineImeService.Mode.PINYIN && !host.isShuangpin()) {
                try {
                    reading =
                        CustomWordStore.reading(
                            composing.substring(0, consumed),
                            selected.originalWord,
                        )
                } catch (ignored: IllegalArgumentException) {
                    reading = ""
                }
            }
            if (!ordinaryWordAssembly.add(selected.originalWord, reading, "")) {
                ordinaryWordAssembly.clear()
                return
            }
            if (complete && ordinaryWordAssembly.parts.size > 1) {
                try {
                    ordinaryWordOffer =
                        CustomWordStore.validate(
                            ordinaryWordAssembly.word(),
                            ordinaryWordAssembly.reading(),
                            "",
                            "普通词",
                            false,
                            0,
                        )
                    if (host.learningAllowed()) {
                        host.queueAssembledWordLearning(
                            ordinaryWordAssembly.reading(),
                            requireNotNull(ordinaryWordOffer).text,
                        )
                        lastCustomWordNotice =
                            "已记录组合：" + requireNotNull(ordinaryWordOffer).text + " · 点击永久保存"
                    } else {
                        lastCustomWordNotice =
                            "记住组合：" + requireNotNull(ordinaryWordOffer).text + " · 点击保存"
                    }
                    customWordNoticeExpiry?.let(host.mainHandler()::removeCallbacks)
                    customWordNoticeExpiry = Runnable {
                        ordinaryWordOffer = null
                        lastCustomWordNotice = ""
                        host.refresh()
                    }
                    host.mainHandler().postDelayed(requireNotNull(customWordNoticeExpiry), 10000)
                } catch (ignored: IllegalArgumentException) {
                    ordinaryWordOffer = null
                }
                ordinaryWordAssembly.clear()
            }
        }
    }

    fun handleKey(key: String): Boolean {
        val composing: ComposingSessionController = host.composing()
        if ("造词" == key) {
            if (!host.canSaveExplicitWord()) {
                host.toast("当前输入框或隐私模式不保存词语")
                return true
            }
            if (session.active) {
                showCreationMenu()
                return true
            }
            val mode: OfflineImeService.Mode = host.mode()
            if (mode != OfflineImeService.Mode.PINYIN && mode != OfflineImeService.Mode.NINE) {
                if (!host.clearComposing(true)) return true
                var restored: OfflineImeService.Mode = host.restoreLastChineseMode()
                if (restored == OfflineImeService.Mode.STROKE)
                    restored = OfflineImeService.Mode.PINYIN
                host.setMode(restored)
                composing.pathEditor.clear()
                composing.shuangpin.clear()
                composing.cursor = 0
            }
            host.hidePanels()
            session.start()
            category = "普通词"
            nameMode = false
            val connection: InputConnection? = host.currentInputConnection()
            if (connection != null && composing.hostHasComposingText) {
                connection.setComposingText("", 1)
                connection.finishComposingText()
            }
            composing.hostHasComposingText = false
            host.invalidateCandidates()
            host.updateComposing()
            return true
        }
        if ("造词菜单" == key) {
            showCreationMenu()
            return true
        }
        if (!session.active) return false
        if (!host.canSaveExplicitWord()) {
            session.clear()
            host.clearComposing(false)
            host.toast("造词已结束，当前模式不保存词语")
            return true
        }
        if (session.saving) {
            host.toast("正在保存词语")
            return true
        }
        if (("字" == key) || ("26键" == key) || ("9键" == key)) {
            switchMode(
                (if ("9键" == key) OfflineImeService.Mode.NINE else OfflineImeService.Mode.PINYIN)
            )
            return true
        }
        if (key.startsWith("手写字:")) {
            addHandwrittenWord(key.substring(4))
            return true
        }
        if ("重输" == key) {
            composing.clearAll()
            host.updateComposing()
            return true
        }
        if (
            ("设置" == key) ||
                ("工具" == key) ||
                ("剪贴板" == key) ||
                ("😊" == key) ||
                ("ABC" == key) ||
                ("中英" == key) ||
                ("123" == key) ||
                ("符" == key) ||
                ("符号" == key) ||
                ("笔画" == key) ||
                key.startsWith("长按数字:") ||
                key.startsWith("直接输入:") ||
                ("标点" == key)
        ) {
            host.toast("请先完成或退出造词")
            return true
        }
        // Punctuation must not leak an unfinished draft into the host field.
        if (key.length == 1 && !key.matches(Regex("[a-zA-Z2-9']"))) {
            host.toast("造词时请输入拼音；点击草稿可完成或退出")
            return true
        }
        return false
    }

    fun selectCandidate(selected: PinyinDictionary.Entry): Boolean {
        val composing: ComposingSessionController = host.composing()
        if (selected.pronunciation.isEmpty()) {
            host.toast("这个候选没有完整读音，请逐字选择")
            return false
        }
        val consumed: Int =
            Math.min(
                composing.length(),
                (if (selected.consumedLength > 0) selected.consumedLength else composing.length()),
            )
        val raw: String = composing.substring(0, consumed)
        val editing: Boolean = session.editing >= 0
        if (editing && consumed < composing.length()) {
            host.toast("请完整选择正在修改的片段")
            return false
        }
        if (!session.add(selected.word, selected.pronunciation, raw)) {
            host.toast("读音未完整，请先选择完整音节")
            return false
        }
        val shuangpinMode: Boolean = host.isShuangpin()
        composing.consumePrefix(consumed, host.mode(), shuangpinMode)
        if (editing) {
            composing.replaceInput(session.remaining)
            session.remaining = ""
            restoreRemainingLocks()
        }
        if (!editing && !shuangpinMode) composing.shuangpin.clear()
        composing.cursor = composing.length()
        composing.lockedPinyinPath = ""
        host.resetCandidatePaging()
        host.invalidateCandidates()
        host.updateComposing()
        return true
    }

    fun undoSelection() {
        val composing: ComposingSessionController = host.composing()
        val mode: OfflineImeService.Mode = host.mode()
        val shuangpinMode: Boolean = host.isShuangpin()
        if (session.editing >= 0) {
            session.editing = -1
            composing.replaceInput(session.remaining)
            session.remaining = ""
            restoreRemainingLocks()
        } else if (session.parts.isNotEmpty()) {
            val part: WordCreationSession.Part = session.parts.removeAt(session.parts.size - 1)
            val encoded: String = encodeReading(part.reading, mode)
            val tailLocks: List<PinyinPathEditor.Segment> = ArrayList(host.pinyinSegments())
            val remaining: String = composing.raw()
            val separator: String =
                (if (
                    remaining.isNotEmpty() &&
                        mode == OfflineImeService.Mode.PINYIN &&
                        !shuangpinMode
                )
                    "'"
                else "")
            composing.replaceInput(encoded + separator + remaining)
            restoreLocks(part.reading)
            val offset: Int = encoded.length + separator.length
            for (segment in tailLocks) {
                if (segment.locked) {
                    if (shuangpinMode) {
                        composing.shuangpin.select(
                            composing.raw(),
                            offset + segment.start,
                            offset + segment.end,
                            segment.reading,
                        )
                    } else {
                        composing.pathEditor.select(
                            composing.raw(),
                            mode == OfflineImeService.Mode.NINE,
                            offset + segment.start,
                            offset + segment.end,
                            segment.reading,
                        )
                    }
                }
            }
        } else {
            host.toast("还没有已选的字")
            return
        }
        session.revision++
        composing.touchCorrection.clear()
        composing.cursor = composing.length()
        composing.lockedPinyinPath = ""
        host.hidePanels()
        host.invalidateCandidates()
        host.updateComposing()
    }

    fun switchMode(target: OfflineImeService.Mode) {
        if (target != OfflineImeService.Mode.PINYIN && target != OfflineImeService.Mode.NINE) {
            host.toast("造词支持中文 26 键与 9 键")
            return
        }
        if (session.editing >= 0) {
            host.toast("请先完成当前片段的修改")
            return
        }
        val composing: ComposingSessionController = host.composing()
        val readings: MutableList<String> = ArrayList()
        for (segment in host.pinyinSegments()) {
            if (segment.prefix || !PinyinPathEditor.isCompleteReading(segment.reading)) {
                host.toast("请先补全当前音节，再切换布局")
                return
            }
            readings.add(segment.reading)
        }
        if (composing.length() > 0 && readings.isEmpty()) {
            host.toast("请先明确当前拼音路径")
            return
        }
        host.setMode(target)
        val joined: String = readings.joinToString("'")
        composing.replaceInput(encodeReading(joined, target))
        restoreLocks(joined)
        composing.cursor = composing.length()
        session.revision++
        host.rememberKeyboardMode(target)
        host.hidePanels()
        host.invalidateCandidates()
        host.updateComposing()
    }

    fun showCreationMenu() {
        val keyboardView: KeyboardView? = host.keyboardView()
        if (keyboardView == null) return
        if (session.active && session.saving) {
            host.toast("正在保存词语")
            return
        }
        val composing: ComposingSessionController = host.composing()
        val menu: RoundedCardPopup =
            RoundedCardPopup.keyboard(
                host.context(),
                (if (session.active) "造词草稿" else "保存结果"),
                KeyboardTheme.from(host.context(), host.isDarkMode()),
            )
        if (!session.active) {
            val offer: CustomWordStore.Word? = ordinaryWordOffer
            if (offer != null) {
                menu.item(
                    "记住刚输入的整词",
                    offer.text,
                    null,
                    false,
                    false,
                    { showSaveCandidateMenu(offer.text, offer.readings.joinToString("'")) },
                )
            }
            if (lastCustomWordChange != null) {
                menu.item("撤销词库修改", "保留已上屏文字", null, false, false, this::undoLastCustomSave)
            }
            keyboardView.showWordMenu(menu)
            return
        }
        var revision: Long = session.revision
        for (index in 0 until session.parts.size) {
            val chosen: Int = index
            val part: WordCreationSession.Part = session.parts[index]
            menu.item(
                part.word,
                part.reading.replace('\'', ' '),
                null,
                session.editing == index,
                false,
                openPart@{
                    if (revision != session.revision) return@openPart
                    val edit: RoundedCardPopup =
                        RoundedCardPopup.keyboard(
                            host.context(),
                            part.word,
                            KeyboardTheme.from(host.context(), host.isDarkMode()),
                        )
                    edit.item("重新选字", "保留这段读音", null, false, false, { editPart(chosen, true) })
                    edit.item(
                        "修改读音",
                        "可退格重输，仅修改这一段",
                        null,
                        false,
                        false,
                        { editPart(chosen, false) },
                    )
                    edit.item(
                        "删除这段",
                        "保留其他已选片段",
                        null,
                        false,
                        true,
                        deletePart@{
                            if (revision != session.revision) return@deletePart
                            if (session.editing == chosen) {
                                composing.replaceInput(session.remaining)
                                session.remaining = ""
                                session.editing = -1
                                restoreRemainingLocks()
                            } else if (session.editing > chosen) {
                                session.editing--
                            }
                            session.parts.removeAt(chosen)
                            session.revision++
                            composing.cursor = composing.length()
                            host.invalidateCandidates()
                            host.updateComposing()
                        },
                    )
                    keyboardView.showWordMenu(edit)
                },
            )
        }
        val ready: Boolean =
            composing.isEmpty() && session.editing < 0 && session.parts.isNotEmpty()
        if (ready && !session.saving) {
            menu
                .divider()
                .item(
                    "保存并上屏",
                    session.reading().replace('\'', ' '),
                    null,
                    false,
                    false,
                    { saveWord(false) },
                )
            menu.item("保存并固定后上屏", "仅匹配读音或别名时优先", null, false, false, { saveWord(true) })
            menu.item("只上屏", "不保存到词库", null, false, false, this::finishWithoutSaving)
        } else {
            menu.item(
                "继续输入并选字",
                "全部选完后可保存整词",
                null,
                false,
                false,
                {
                    host.hidePanels()
                    host.refresh()
                },
            )
        }
        menu.item(
            "词语分类：" + category,
            null,
            null,
            false,
            false,
            {
                val categories: RoundedCardPopup =
                    RoundedCardPopup.keyboard(
                        host.context(),
                        "词语分类",
                        KeyboardTheme.from(host.context(), host.isDarkMode()),
                    )
                for (value in arrayOf<String>("普通词", "人名", "地名", "专业术语", "昵称", "短语")) {
                    categories.item(
                        value,
                        null,
                        null,
                        (value == category),
                        false,
                        {
                            category = value
                            showCreationMenu()
                        },
                    )
                }
                keyboardView.showWordMenu(categories)
            },
        )
        menu.item(
            (if (session.editing >= 0) "取消这段修改" else "撤销上次选字"),
            null,
            null,
            false,
            false,
            this::undoSelection,
        )
        menu.item(
            "笔画筛选" + ((if (session.strokePrefix.isEmpty()) "" else "：" + session.strokePrefix)),
            "在当前拼音候选中按起笔笔画找字",
            null,
            false,
            false,
            this::showStrokeMenu,
        )
        menu.item("手写补字", "选择后确认读音，再回到草稿", null, false, false, { host.dispatchKey("手写") })
        menu
            .divider()
            .item(
                "清空草稿",
                null,
                null,
                false,
                true,
                {
                    session.start()
                    composing.clearAll()
                    host.updateComposing()
                },
            )
        menu.item(
            "退出造词",
            "放弃本次草稿",
            null,
            false,
            true,
            {
                session.clear()
                host.clearComposing(false)
                host.hidePanels()
                host.invalidateCandidates()
                host.refresh()
            },
        )
        keyboardView.showWordMenu(menu)
    }

    fun offerSaveCandidate(entry: PinyinDictionary.Entry?) {
        if (entry == null || !host.canSaveExplicitWord() || session.saving) return
        if (entry.inputVersion.isNotEmpty() && !(entry.inputVersion == host.currentCandidateKey()))
            return
        showSaveCandidateMenu(entry.word, entry.pronunciation)
    }

    fun editCandidateWord(entry: PinyinDictionary.Entry?) {
        if (entry == null || !host.canSaveExplicitWord() || session.active) return
        if (entry.inputVersion.isNotEmpty() && !(entry.inputVersion == host.currentCandidateKey()))
            return
        host
            .context()
            .startActivity(
                Intent(host.context(), CustomWordManagerActivity::class.java)
                    .putExtra("word", entry.originalWord)
                    .putExtra("reading", entry.pronunciation)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
    }

    private fun showStrokeMenu() {
        val keyboardView: KeyboardView? = host.keyboardView()
        if (keyboardView == null) return
        val menu: RoundedCardPopup =
            RoundedCardPopup.keyboard(
                host.context(),
                "按起笔笔画筛选单字",
                KeyboardTheme.from(host.context(), host.isDarkMode()),
            )
        val strokes: Array<String> = arrayOf<String>("横（一）", "竖（丨）", "撇（丿）", "点／捺（丶）", "折（乙）")
        for (index in 0 until strokes.size) {
            val code: String = (index + 1).toString()
            menu.item(
                strokes[index],
                null,
                null,
                false,
                false,
                {
                    if (session.strokePrefix.length < 16) session.strokePrefix += code
                    session.revision++
                    host.invalidateCandidates()
                    host.refresh()
                    showStrokeMenu()
                },
            )
        }
        menu.item(
            "撤销一笔",
            null,
            null,
            false,
            false,
            {
                if (session.strokePrefix.isNotEmpty()) {
                    session.strokePrefix =
                        session.strokePrefix.substring(0, session.strokePrefix.length - 1)
                }
                session.revision++
                host.invalidateCandidates()
                host.refresh()
                showStrokeMenu()
            },
        )
        menu.item(
            "清除筛选",
            null,
            null,
            false,
            false,
            {
                session.strokePrefix = ""
                session.revision++
                host.invalidateCandidates()
                host.refresh()
            },
        )
        menu.item(
            "查看筛选后的候选",
            "已输入笔画：" + session.strokePrefix,
            null,
            false,
            false,
            host::expandCandidates,
        )
        keyboardView.showWordMenu(menu)
    }

    private fun editPart(index: Int, preserveReading: Boolean) {
        if (index < 0 || index >= session.parts.size || session.saving) return
        val composing: ComposingSessionController = host.composing()
        if (session.editing < 0) {
            session.remaining = composing.raw()
            session.remainingLocks.clear()
            for (segment in host.pinyinSegments()) {
                if (segment.locked)
                    session.remainingLocks.add(
                        WordCreationSession.Lock(segment.start, segment.end, segment.reading)
                    )
            }
        }
        session.strokePrefix = ""
        session.editing = index
        session.revision++
        val part: WordCreationSession.Part = session.parts[index]
        composing.replaceInput(encodeReading(part.reading, host.mode()))
        if (preserveReading) restoreLocks(part.reading)
        composing.cursor = composing.length()
        host.hidePanels()
        host.invalidateCandidates()
        host.updateComposing()
    }

    private fun encodeReading(reading: String, target: OfflineImeService.Mode): String {
        val shuangpinMode: Boolean = host.isShuangpin()
        val values: MutableList<String> = ArrayList()
        for (token in reading.split(Regex("[ ']+"))) {
            val encoded: String =
                (if (target == OfflineImeService.Mode.NINE) PinyinDictionary.toT9(token)
                else (if (shuangpinMode) host.composing().shuangpin.encode(token) else token))
            if (encoded.isEmpty()) return ""
            values.add(encoded)
        }
        return values.joinToString(
            (if (target == OfflineImeService.Mode.NINE || shuangpinMode) "" else "'")
        )
    }

    private fun restoreLocks(reading: String) {
        val composing: ComposingSessionController = host.composing()
        if (host.isShuangpin()) {
            var at: Int = 0
            for (token in reading.split(Regex("[ ']+"))) {
                composing.shuangpin.select(composing.raw(), at, at + 2, token)
                at += 2
            }
        } else {
            val nineKey: Boolean = host.mode() == OfflineImeService.Mode.NINE
            var at: Int = 0
            for (token in reading.split(Regex("[ ']+"))) {
                at = composing.skipSeparators(at)
                val end: Int =
                    at + ((if (nineKey) PinyinDictionary.toT9(token).length else token.length))
                composing.pathEditor.select(composing.raw(), nineKey, at, end, token)
                at = end
            }
        }
    }

    private fun restoreRemainingLocks() {
        val composing: ComposingSessionController = host.composing()
        val shuangpinMode: Boolean = host.isShuangpin()
        val nineKey: Boolean = host.mode() == OfflineImeService.Mode.NINE
        for (segment in session.remainingLocks) {
            if (shuangpinMode) {
                composing.shuangpin.select(
                    composing.raw(),
                    segment.start,
                    segment.end,
                    segment.reading,
                )
            } else {
                composing.pathEditor.select(
                    composing.raw(),
                    nineKey,
                    segment.start,
                    segment.end,
                    segment.reading,
                )
            }
        }
        session.remainingLocks.clear()
    }

    private fun saveWord(pinned: Boolean) {
        val composing: ComposingSessionController = host.composing()
        if (
            !session.active ||
                session.saving ||
                !composing.isEmpty() ||
                session.editing >= 0 ||
                !host.canSaveExplicitWord()
        ) {
            return
        }
        var value: CustomWordStore.Word
        try {
            value =
                CustomWordStore.validate(session.word(), session.reading(), "", category, pinned, 0)
        } catch (error: IllegalArgumentException) {
            host.toast(error.message.orEmpty())
            return
        }
        session.saving = true
        val generation: Long = host.editorGeneration()
        val revision: Long = session.revision
        host.refresh()
        val appContext: Context = host.context().applicationContext
        val dictionary: PinyinDictionary? = host.dictionary()
        CustomWordStore.IO.execute({
            val change: CustomWordStore.Change = CustomWordStore.merge(appContext, value)
            if (change.succeeded() && dictionary != null) dictionary.reloadManagedWords()
            host
                .mainHandler()
                .post(
                    finishSave@{
                        if (host.isDestroyed()) return@finishSave
                        if (
                            generation != host.editorGeneration() ||
                                revision != session.revision ||
                                !session.active
                        )
                            return@finishSave
                        session.saving = false
                        if (!change.succeeded()) {
                            host.toast(change.error)
                            host.refresh()
                            return@finishSave
                        }
                        if (host.commitText(value.text)) {
                            if (
                                host.canLearn() &&
                                    value.readings.isNotEmpty() &&
                                    session.parts.size > 1
                            ) {
                                host.queueAssembledWordLearning(value.readings[0], value.text)
                            }
                            host.rememberWord(value.text)
                        }
                        session.clear()
                        composing.clearAll()
                        host.hidePanels()
                        host.invalidateCandidates()
                        showCustomWordSaved(
                            change,
                            "已保存：" + value.text + " · " + value.readings[0].replace('\'', ' '),
                        )
                        host.updateComposing()
                    }
                )
        })
    }

    private fun finishWithoutSaving() {
        val composing: ComposingSessionController = host.composing()
        if (session.saving || !composing.isEmpty() || session.editing >= 0) return
        host.commitText(session.word())
        session.clear()
        composing.pathEditor.clear()
        composing.shuangpin.clear()
        host.hidePanels()
        host.updateComposing()
    }

    private fun showCustomWordSaved(change: CustomWordStore.Change, notice: String) {
        ordinaryWordOffer = null
        lastCustomWordChange = change
        lastCustomWordNotice = notice + " · 点击撤销"
        host.toast(notice)
        customWordNoticeExpiry?.let(host.mainHandler()::removeCallbacks)
        customWordNoticeExpiry = Runnable {
            lastCustomWordChange = null
            lastCustomWordNotice = ""
            host.refresh()
        }
        host.mainHandler().postDelayed(requireNotNull(customWordNoticeExpiry), 10000)
        host.refresh()
    }

    private fun undoLastCustomSave() {
        val change: CustomWordStore.Change? = lastCustomWordChange
        if (change == null) return
        lastCustomWordChange = null
        lastCustomWordNotice = ""
        val appContext: Context = host.context().applicationContext
        CustomWordStore.IO.execute({
            var undone: Boolean
            try {
                undone = CustomWordStore.undo(appContext, change)
            } catch (failed: RuntimeException) {
                undone = false
            }
            val done: Boolean = undone
            host
                .mainHandler()
                .post({
                    host.toast((if (done) "已撤销词库修改" else "词条已改变，未撤销"))
                    host.invalidateCandidates()
                    host.refresh()
                })
        })
    }

    private fun showSaveCandidateMenu(word: String, reading: String) {
        if (!host.canSaveExplicitWord()) {
            host.toast("当前模式不保存词语")
            return
        }
        if (reading.isEmpty()) {
            host.toast("请在词库管理中补充完整读音")
            return
        }
        val keyboardView: KeyboardView? = host.keyboardView()
        if (keyboardView == null) return
        val menu: RoundedCardPopup =
            RoundedCardPopup.keyboard(
                host.context(),
                "保存「" + word + "」",
                KeyboardTheme.from(host.context(), host.isDarkMode()),
            )
        val appContext: Context = host.context().applicationContext
        for (pinned in booleanArrayOf(false, true)) {
            menu.item(
                (if (pinned) "保存并固定" else "保存到自定义词库"),
                reading.replace('\'', ' '),
                null,
                false,
                false,
                chooseWord@{
                    var value: CustomWordStore.Word
                    try {
                        value = CustomWordStore.validate(word, reading, "", "普通词", pinned, 0)
                    } catch (error: IllegalArgumentException) {
                        host.toast(error.message.orEmpty())
                        return@chooseWord
                    }
                    CustomWordStore.IO.execute({
                        val change: CustomWordStore.Change =
                            CustomWordStore.merge(appContext, value)
                        host
                            .mainHandler()
                            .post({
                                if (change.succeeded()) {
                                    host.invalidateCandidates()
                                    showCustomWordSaved(change, "已保存：" + word)
                                } else {
                                    host.toast(change.error)
                                }
                            })
                    })
                },
            )
        }
        keyboardView.showWordMenu(menu)
    }

    private fun addHandwrittenWord(word: String) {
        val pad: HandwritingView? = host.handwritingInput()
        val dictionary: PinyinDictionary? = host.dictionary()
        if (dictionary == null || pad == null) return
        val revision: Long = session.revision
        val generation: Long = host.editorGeneration()
        val inkRevision: Int = pad.revision()
        CustomWordStore.IO.execute({
            val readings: List<String> = dictionary.wordReadings(word)
            host
                .mainHandler()
                .post(
                    showReadings@{
                        if (
                            !session.active ||
                                revision != session.revision ||
                                generation != host.editorGeneration() ||
                                host.handwritingInput() != pad ||
                                inkRevision != pad.revision() ||
                                pad.getWindowVisibility() != View.VISIBLE
                        ) {
                            return@showReadings
                        }
                        if (readings.isEmpty()) {
                            host.toast("未收录这个字的读音，请用拼音选字或在词库管理中添加")
                            return@showReadings
                        }
                        val segments: List<PinyinPathEditor.Segment> = host.pinyinSegments()
                        val first: PinyinPathEditor.Segment? =
                            (if (segments.isEmpty()) null else segments[0])
                        val menu: RoundedCardPopup =
                            RoundedCardPopup.keyboard(
                                host.context(),
                                "确认「" + word + "」读音",
                                KeyboardTheme.from(host.context(), host.isDarkMode()),
                            )
                        var choices: Int = 0
                        val composing: ComposingSessionController = host.composing()
                        for (reading in readings) {
                            if (
                                reading.indexOf('\'') >= 0 ||
                                    !PinyinPathEditor.isCompleteReading(reading)
                            )
                                continue
                            if (
                                first != null &&
                                    first.locked &&
                                    !((if (first.prefix) reading.startsWith(first.reading)
                                    else (reading == first.reading)))
                            ) {
                                continue
                            }
                            choices++
                            menu.item(
                                reading,
                                null,
                                null,
                                false,
                                false,
                                chooseReading@{
                                    if (
                                        revision != session.revision ||
                                            generation != host.editorGeneration() ||
                                            host.handwritingInput() != pad ||
                                            inkRevision != pad.revision()
                                    ) {
                                        return@chooseReading
                                    }
                                    val consumed: Int = (if (first == null) 0 else first.end)
                                    if (consumed > 0) {
                                        val raw: String = composing.substring(0, consumed)
                                        val encoded: String =
                                            (if (host.mode() == OfflineImeService.Mode.NINE)
                                                PinyinDictionary.toT9(reading)
                                            else
                                                (if (host.isShuangpin())
                                                    composing.shuangpin.encode(reading)
                                                else reading))
                                        if (!encoded.startsWith(raw.replace("'", ""))) {
                                            host.toast("这个读音与当前编码不匹配，请先修改拼音")
                                            return@chooseReading
                                        }
                                    }
                                    val selected: PinyinDictionary.Entry =
                                        PinyinDictionary.Entry(word, 0).withInput(consumed, reading)
                                    if (first == null) {
                                        if (session.add(word, reading, "")) {
                                            host.hidePanels()
                                            host.invalidateCandidates()
                                            host.refresh()
                                        }
                                    } else if (selectCandidate(selected)) {
                                        host.closeHandwriting()
                                    }
                                },
                            )
                        }
                        val keyboardView: KeyboardView? = host.keyboardView()
                        if (choices == 0) host.toast("这个字与当前限定读音不匹配，请先修改拼音")
                        else if (keyboardView != null) keyboardView.showWordMenu(menu)
                    }
                )
        })
    }
}
