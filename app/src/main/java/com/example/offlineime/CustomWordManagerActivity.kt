package com.example.offlineime

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.*

/** Searchable local dictionary with independent reading, alias, pin and backup controls. */
internal class CustomWordManagerActivity : Activity() {
    companion object {
        private const val EXPORT: Int = 31
        private const val IMPORT: Int = 32
    }

    private lateinit var palette: UiTokens.Palette
    private lateinit var search: EditText
    private lateinit var rows: LinearLayout
    private lateinit var summary: TextView
    private lateinit var undo: TextView
    private lateinit var filter: Spinner
    private var custom: Map<String, CustomWordStore.Word> = emptyMap()
    private var learned: Map<String, List<String>> = emptyMap()
    private var legacyPinned: Set<String> = emptySet()
    private val visible: MutableList<String> = ArrayList()
    private var pageSize: Int = 50
    private var requestVersion: Int = 0
    private var busy: Boolean = false
    private var initialAction: Boolean = false
    private var lastChange: CustomWordStore.Change? = null
    private var exportData: String? = null
    private val handler: android.os.Handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val expireUndo: Runnable = Runnable {
        lastChange = null
        if (::undo.isInitialized) undo.setVisibility(View.GONE)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        palette = UiTokens.settingsPalette(this)
        setTitle("自定义词与学习词")
        val page = LinearLayout(this)
        page.setOrientation(LinearLayout.VERTICAL)
        page.setBackgroundColor(palette.background)
        page.setPadding(dp(16), dp(12), dp(16), dp(8))
        page.setOnApplyWindowInsetsListener(
            applyInsets@{ view, insets ->
                view.setPadding(
                    dp(16) + insets.getSystemWindowInsetLeft(),
                    dp(12) + insets.getSystemWindowInsetTop(),
                    dp(16) + insets.getSystemWindowInsetRight(),
                    dp(8) + insets.getSystemWindowInsetBottom(),
                )
                return@applyInsets insets
            }
        )
        val title: TextView = label("自定义词与学习词", 21)
        page.addView(title)
        val actions = LinearLayout(this)
        actions.setOrientation(LinearLayout.HORIZONTAL)
        button(actions, "添加词", { editWord("", "") })
        button(actions, "备份", this::backupMenu)
        button(actions, "清理", this::clearMenu)
        button(actions, "返回", this::finish)
        page.addView(actions)
        search = input("搜索汉字、拼音或别名", "")
        page.addView(search)
        filter = Spinner(this)
        filter.setAdapter(
            ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                arrayOf<String>("全部", "主动保存", "学习记录", "已固定", "人名", "地名", "专业术语", "昵称", "短语"),
            )
        )
        page.addView(filter)
        summary = label("正在读取本机词库…", 13)
        page.addView(summary)
        undo = label("撤销上次词库修改", 14)
        undo.setPadding(dp(8), dp(10), dp(8), dp(10))
        undo.setTextColor(palette.accent)
        undo.setVisibility(View.GONE)
        undo.setOnClickListener({ v -> undoChange() })
        page.addView(undo)
        val scroll = ScrollView(this)
        rows = LinearLayout(this)
        rows.setOrientation(LinearLayout.VERTICAL)
        scroll.addView(rows)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(page)
        search.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {}

                override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                    pageSize = 50
                    render()
                }

                override fun afterTextChanged(value: Editable) {}
            }
        )
        filter.setOnItemSelectedListener(
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>, v: View?, position: Int, id: Long) {
                    pageSize = 50
                    render()
                }

                override fun onNothingSelected(p: AdapterView<*>) {}
            }
        )
        reload()
    }

    private fun reload() {
        val version: Int = ++requestVersion
        CustomWordStore.IO.execute({
            try {
                val saved: Map<String, CustomWordStore.Word> =
                    CustomWordStore.load(getApplicationContext())
                val records: MutableMap<String, MutableList<String>> = LinkedHashMap()
                val pins: MutableSet<String> = HashSet()
                for (row in PinyinDictionary.managedWords(getApplicationContext())) {
                    records.computeIfAbsent(row[0], { k -> ArrayList() }).add(row[1])
                    if ("固定" == row[2]) pins.add(row[0])
                }
                postUi(
                    publishWords@{
                        if (isFinishing() || isDestroyed() || version != requestVersion)
                            return@publishWords
                        custom = saved
                        learned = records
                        legacyPinned = pins
                        render()
                        if (!initialAction) {
                            initialAction = true
                            val word: String? = getIntent().getStringExtra("word")
                            if (word != null) editWord(word, getIntent().getStringExtra("reading"))
                            else if (getIntent().getBooleanExtra("add", false)) editWord("", "")
                            else if (getIntent().getBooleanExtra("backup", false)) backupMenu()
                        }
                    }
                )
            } catch (error: RuntimeException) {
                postUi({
                    summary.setText(error.message)
                    toast(error.message.orEmpty())
                })
            }
        })
    }

    private fun render() {
        if (rows == null) return
        val query: String =
            search.getText().toString().trim().lowercase(Locale.ROOT).replace('ü', 'v')
        val selected: Int = filter.getSelectedItemPosition()
        visible.clear()
        val words: TreeSet<String> = TreeSet(learned.keys)
        words.addAll(custom.keys)
        for (word in words) {
            val record: CustomWordStore.Word? = custom[word]
            if (
                selected == 1 && record == null ||
                    selected == 2 && record != null ||
                    selected == 3 &&
                        ((if (record == null) !legacyPinned.contains(word) else !record.pinned))
            )
                continue
            if (
                selected >= 4 &&
                    (record == null || !(filter.getSelectedItem().toString() == record.category))
            )
                continue
            val codes: String =
                (if (record == null) learned[word].orEmpty().joinToString(" ")
                else record.readings.joinToString(" ") + " " + record.aliases.joinToString(" "))
            val haystack: String =
                (word + " " + codes + " " + codes.replace("'", "")).lowercase(Locale.ROOT)
            if (
                query.isEmpty() ||
                    haystack.contains(query) ||
                    haystack.contains(query.replace(" ", "'"))
            )
                visible.add(word)
        }
        rows.removeAllViews()
        summary.setText(getString(R.string.custom_words_summary, custom.size, visible.size))
        for (word in visible.subList(0, Math.min(pageSize, visible.size))) {
            val record: CustomWordStore.Word? = custom[word]
            val detail: String =
                (if (record == null)
                    ((if (legacyPinned.contains(word)) "既有固定记录 · " else "学习记录 · ")) +
                        learned[word].orEmpty().joinToString("、")
                else
                    record.category +
                        ((if (record.pinned) " · 已固定" else " · 未固定")) +
                        "\n读音：" +
                        ((if (record.readings.isEmpty()) "仅快捷别名"
                        else record.readings.joinToString(" / ").replace('\'', ' '))) +
                        ((if (record.aliases.isEmpty()) ""
                        else "\n别名：" + record.aliases.joinToString("、"))))
            val row: TextView = label(word + "\n" + detail, 15)
            row.setPadding(dp(12), dp(10), dp(12), dp(10))
            row.setBackgroundColor(palette.surface)
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = dp(6)
            rows.addView(row, lp)
            row.setOnClickListener({ v -> wordMenu(word) })
        }
        if (pageSize < visible.size) {
            val more = Button(this)
            more.setText(getString(R.string.custom_words_show_more, 50))
            styleActionButton(more)
            more.setOnClickListener({ v ->
                pageSize += 50
                render()
            })
            val params = LinearLayout.LayoutParams(-1, dp(48))
            params.topMargin = dp(4)
            rows.addView(more, params)
        }
        if (visible.isEmpty()) rows.addView(label("没有匹配的词语，可以添加新词或更换筛选条件。", 14))
    }

    private fun wordMenu(word: String) {
        if (busy) return
        val record: CustomWordStore.Word? = custom[word]
        val menu: RoundedCardPopup = RoundedCardPopup.settings(this, word).width(360)
        menu.item("编辑词语、读音和别名", null, null, false, false, { editWord(word, "") })
        if (record != null) {
            menu.item(
                (if (record.pinned) "取消固定" else "固定匹配候选"),
                "仅匹配读音或别名时生效",
                null,
                false,
                false,
                {
                    saveWord(
                        CustomWordStore.Word(
                            word,
                            record.readings,
                            record.aliases,
                            record.category,
                            !record.pinned,
                            record.createdAt,
                        ),
                        null,
                    )
                },
            )
            menu.item("删除自定义词", "同时删除这个词的旧学习记录，可撤销自定义词删除", null, false, true, { removeWord(word) })
        }
        if (learned.containsKey(word))
            menu.item(
                "重置这个词的学习记录",
                "保留主动保存的读音和别名",
                null,
                false,
                true,
                {
                    runOperation(
                        updateWord@{
                            if (!PinyinDictionary.deleteManagedWord(getApplicationContext(), word))
                                throw IllegalStateException("清除失败，请重试")
                            return@updateWord "学习记录已重置"
                        }
                    )
                },
            )
        menu.item(
            "屏蔽候选",
            "可在设置中的屏蔽词管理里恢复",
            null,
            false,
            true,
            {
                getSharedPreferences("blocked_words", MODE_PRIVATE)
                    .edit()
                    .putBoolean(word, true)
                    .apply()
                getSharedPreferences("settings", MODE_PRIVATE)
                    .edit()
                    .putLong("blocked_words_revision", System.currentTimeMillis())
                    .apply()
                toast("已屏蔽：" + word)
            },
        )
        menu.show(search)
    }

    private fun editWord(existing: String, suggested: String?) {
        if (busy) return
        val old: CustomWordStore.Word? = custom[existing]
        var readings: String =
            (if (old == null) (suggested ?: "") else old.readings.joinToString(","))
        var aliases: String = (if (old == null) "" else old.aliases.joinToString(","))
        if (old == null && readings.isEmpty() && learned.containsKey(existing)) {
            val canonical: LinkedHashSet<String> = LinkedHashSet()
            val codes: LinkedHashSet<String> = LinkedHashSet()
            for (code in learned[existing].orEmpty()) {
                try {
                    canonical.add(CustomWordStore.reading(code, existing))
                } catch (incomplete: IllegalArgumentException) {
                    codes.add(code)
                }
            }
            readings = canonical.joinToString(",")
            aliases = codes.joinToString(",")
        }
        val fields = LinearLayout(this)
        fields.setOrientation(LinearLayout.VERTICAL)
        fields.setPadding(dp(16), dp(8), dp(16), dp(8))
        val word: EditText = input("词语，最多 64 个字", existing)
        val reading: EditText = input("完整读音，如 shan yu an；多个读音用逗号分隔", readings)
        val alias: EditText = input("快捷别名，如 sya（可不填）", aliases)
        val category: EditText =
            input("分类：普通词、人名、地名、专业术语等", (if (old == null) "普通词" else old.category))
        reading.setPrivateImeOptions("offlineime-word-code")
        alias.setPrivateImeOptions("offlineime-word-code")
        val pinned = Switch(this)
        pinned.setText("固定匹配候选")
        pinned.setChecked((if (old != null) old.pinned else legacyPinned.contains(existing)))
        SettingsUi.styleCapsuleSwitch(pinned, this, palette)
        fields.addView(word)
        fields.addView(reading)
        fields.addView(alias)
        fields.addView(category)
        fields.addView(pinned)
        fields.addView(label("读音保留音节边界；保存不会自动固定。仅别名词可留空读音。", 12))
        val scroll = ScrollView(this)
        scroll.addView(fields)
        val dialog: AlertDialog =
            AlertDialog.Builder(this)
                .setTitle((if (existing.isEmpty()) "添加自定义词" else "编辑词条"))
                .setView(scroll)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create()
        RoundedCardPopup.showDialog(dialog)
        dialog
            .getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(
                submitWord@{ v ->
                    if (busy) return@submitWord
                    if (
                        getSharedPreferences("settings", MODE_PRIVATE)
                            .getBoolean("privacy_mode", false)
                    ) {
                        toast("隐私模式下不保存词语")
                        return@submitWord
                    }
                    try {
                        val value: CustomWordStore.Word =
                            CustomWordStore.validate(
                                word.getText().toString(),
                                reading.getText().toString(),
                                alias.getText().toString(),
                                category.getText().toString(),
                                pinned.isChecked(),
                                (if (old == null) 0 else old.createdAt),
                            )
                        saveWord(value, dialog, (if (old == null) "" else existing))
                    } catch (error: IllegalArgumentException) {
                        reading.setError(error.message)
                        toast(error.message.orEmpty())
                    }
                }
            )
    }

    private fun saveWord(word: CustomWordStore.Word, dialog: AlertDialog?) {
        saveWord(word, dialog, "")
    }

    private fun saveWord(word: CustomWordStore.Word, dialog: AlertDialog?, original: String) {
        if (busy) return
        busy = true
        CustomWordStore.IO.execute({
            val change: CustomWordStore.Change =
                (if (original.isEmpty() || (original == word.text))
                    CustomWordStore.save(getApplicationContext(), word)
                else CustomWordStore.rename(getApplicationContext(), original, word))
            if (change.succeeded() && change.renamedFrom.isNotEmpty())
                PinyinDictionary.renameManagedWord(
                    getApplicationContext(),
                    change.renamedFrom,
                    change.word,
                )
            postUi(
                finishUpdate@{
                    busy = false
                    if (!change.succeeded()) {
                        toast(change.error)
                        return@finishUpdate
                    }
                    if (dialog != null) dialog.dismiss()
                    rememberChange(change)
                    toast("已保存：" + word.text)
                    reload()
                }
            )
        })
    }

    private fun removeWord(word: String) {
        if (busy) return
        busy = true
        CustomWordStore.IO.execute({
            var change: CustomWordStore.Change
            if (!PinyinDictionary.deleteManagedWord(getApplicationContext(), word))
                change = CustomWordStore.Change(word, null, null, "删除旧学习记录失败，词条已保留")
            else change = CustomWordStore.remove(getApplicationContext(), word)
            val result: CustomWordStore.Change = change
            postUi({
                busy = false
                if (result.succeeded()) {
                    rememberChange(result)
                    reload()
                    toast("已删除自定义词")
                } else toast(result.error)
            })
        })
    }

    private fun rememberChange(change: CustomWordStore.Change) {
        lastChange = change
        undo.setVisibility(View.VISIBLE)
        handler.removeCallbacks(expireUndo)
        handler.postDelayed(expireUndo, 10000)
    }

    private fun undoChange() {
        val change: CustomWordStore.Change? = lastChange
        if (change == null || busy) return
        runOperation(
            removeWord@{
                if (!CustomWordStore.undo(getApplicationContext(), change))
                    throw IllegalStateException("词条已改变，未撤销")
                if (change.renamedFrom.isNotEmpty())
                    PinyinDictionary.renameManagedWord(
                        getApplicationContext(),
                        change.word,
                        change.renamedFrom,
                    )
                return@removeWord "已撤销词库修改"
            }
        )
        lastChange = null
        undo.setVisibility(View.GONE)
    }

    private fun interface Work {
        fun run(): String
    }

    private fun runOperation(action: Work) {
        if (busy) return
        busy = true
        CustomWordStore.IO.execute({
            var message: String
            try {
                message = action.run()
            } catch (error: Exception) {
                message = error.message ?: "操作失败，请重试"
            }
            val result: String = message
            postUi({
                busy = false
                toast(result)
                reload()
            })
        })
    }

    private fun clearMenu() {
        AlertDialog.Builder(this)
            .setTitle("选择清理内容")
            .setItems(
                arrayOf<String>("清除自动学习记录，保留主动保存的词", "清除主动保存的词，保留其他学习记录"),
                { d, which ->
                    AlertDialog.Builder(this)
                        .setTitle("确认清除")
                        .setMessage(
                            (if (which == 0) "主动保存的词、读音和别名会保留。" else "主动保存的词及这些词的旧学习记录会删除。")
                        )
                        .setPositiveButton(
                            "清除",
                            { confirm, button ->
                                runOperation(
                                    undoEdit@{
                                        if (which == 0) {
                                            if (
                                                !PinyinDictionary.clearStoredUserWords(
                                                    getApplicationContext()
                                                )
                                            )
                                                throw IllegalStateException("清除失败")
                                        } else {
                                            val words: Map<String, CustomWordStore.Word> =
                                                CustomWordStore.load(getApplicationContext())
                                            if (!CustomWordStore.clear(getApplicationContext()))
                                                throw IllegalStateException("清除失败")
                                            for (word in words.keys) PinyinDictionary
                                                .deleteManagedWord(getApplicationContext(), word)
                                        }
                                        return@undoEdit "已清除所选词库记录"
                                    }
                                )
                            },
                        )
                        .setNegativeButton("取消", null)
                        .show()
                },
            )
            .show()
    }

    private fun backupMenu() {
        if (busy) return
        AlertDialog.Builder(this)
            .setTitle("词库导入与备份")
            .setItems(
                arrayOf<String>("导出自定义词库 JSON", "创建口令加密备份", "导入词库或加密备份"),
                { d, which ->
                    if (which == 2) {
                        startActivityForResult(
                            Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .setType("*/*")
                                .addCategory(Intent.CATEGORY_OPENABLE),
                            IMPORT,
                        )
                    } else if (which == 1)
                        passwordDialog("设置备份口令", { password -> prepareExport(password) })
                    else prepareExport(null)
                },
            )
            .setNegativeButton("取消", null)
            .show()
    }

    private fun interface PasswordAction {
        fun run(password: CharArray)
    }

    private fun passwordDialog(title: String, action: PasswordAction) {
        val field: EditText = input("口令，至少 8 个字符", "")
        field.setInputType((InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        val dialog: AlertDialog =
            AlertDialog.Builder(this)
                .setTitle(title)
                .setView(field)
                .setPositiveButton("确定", null)
                .setNegativeButton("取消", null)
                .create()
        RoundedCardPopup.showDialog(dialog)
        dialog
            .getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(
                validatePassword@{ v ->
                    if (field.length() < 8) {
                        field.setError("口令至少 8 个字符")
                        return@validatePassword
                    }
                    val password: CharArray = field.getText().toString().toCharArray()
                    field.setText("")
                    dialog.dismiss()
                    action.run(password)
                }
            )
    }

    private fun prepareExport(password: CharArray?) {
        if (busy) {
            if (password != null) password.fill('\u0000')
            return
        }
        busy = true
        CustomWordStore.IO.execute({
            try {
                val json: String = CustomWordStore.exportJson(getApplicationContext())
                exportData = (if (password == null) json else WordBackup.encrypt(json, password))
                postUi({
                    busy = false
                    startActivityForResult(
                        Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .setType("application/json")
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .putExtra(
                                Intent.EXTRA_TITLE,
                                (if (password == null) "开心输入法-自定义词库.json" else "开心输入法-加密词库.json"),
                            ),
                        EXPORT,
                    )
                })
            } catch (error: Exception) {
                postUi({
                    busy = false
                    toast("备份失败，词库原数据已保留")
                })
            } finally {
                if (password != null) password.fill('\u0000')
            }
        })
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (result != RESULT_OK || data == null || data.getData() == null) {
            exportData = null
            return
        }
        val uri = data.data ?: return
        if (request == EXPORT) {
            val payload: String? = exportData
            exportData = null
            if (payload == null) {
                toast("备份会话已结束，请重新导出")
                return
            }
            runOperation(
                writeBackup@{
                    getContentResolver().openOutputStream(uri, "wt").use { stream ->
                        if (stream == null) throw IllegalStateException("无法打开保存位置")
                        stream.write(payload.toByteArray(StandardCharsets.UTF_8))
                    }
                    return@writeBackup "词库备份已保存"
                }
            )
        } else if (request == IMPORT) {
            if (getSharedPreferences("settings", MODE_PRIVATE).getBoolean("privacy_mode", false)) {
                toast("隐私模式下不导入词语")
                return
            }
            if (busy) return
            busy = true
            CustomWordStore.IO.execute({
                try {
                    getContentResolver().openInputStream(uri).use { stream ->
                        ByteArrayOutputStream().use { output ->
                            if (stream == null) throw IllegalStateException("无法读取文件")
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = stream.read(buffer)
                                if (count == -1) break
                                if (output.size() + count > 8 * 1024 * 1024)
                                    throw IllegalArgumentException("词库文件不能超过 8 MB")
                                output.write(buffer, 0, count)
                            }
                            val json: String = output.toString(StandardCharsets.UTF_8.name())
                            postUi({
                                busy = false
                                if (WordBackup.encrypted(json))
                                    passwordDialog(
                                        "输入备份口令",
                                        { password -> previewImport(json, password) },
                                    )
                                else previewImport(json, null)
                            })
                        }
                    }
                } catch (error: Exception) {
                    postUi({
                        busy = false
                        toast("无法读取词库文件")
                    })
                }
            })
        }
    }

    private fun previewImport(json: String, password: CharArray?) {
        if (busy) {
            if (password != null) password.fill('\u0000')
            return
        }
        busy = true
        CustomWordStore.IO.execute({
            try {
                val words: List<CustomWordStore.Word> =
                    CustomWordStore.previewImport(
                        (if (password == null) json else WordBackup.decrypt(json, password))
                    )
                val names: LinkedHashSet<String> = LinkedHashSet()
                for (word in words) names.add(word.text)
                var duplicates: Int = 0
                for (name in names) if (custom.containsKey(name)) duplicates++
                val overlap: Int = duplicates
                val preview: List<String> = ArrayList(names)
                val details: String =
                    "包含 " +
                        names.size +
                        " 个词，其中 " +
                        overlap +
                        " 个词已存在；新增 " +
                        (names.size - overlap) +
                        " 个。可合并读音和别名，或覆盖同名词；其他词保持不变。\n\n" +
                        preview.subList(0, Math.min(12, preview.size)).joinToString("、")
                postUi({
                    busy = false
                    AlertDialog.Builder(this)
                        .setTitle("导入预览")
                        .setMessage(details)
                        .setPositiveButton(
                            "合并导入",
                            { d, which ->
                                runOperation(
                                    replaceWords@{
                                        if (
                                            !CustomWordStore.importWords(
                                                getApplicationContext(),
                                                words,
                                            )
                                        )
                                            throw IllegalStateException("导入失败，原词库已保留")
                                        return@replaceWords "已导入 " + names.size + " 个词"
                                    }
                                )
                            },
                        )
                        .setNeutralButton(
                            "覆盖同名词",
                            { d, which ->
                                runOperation(
                                    mergeWords@{
                                        if (
                                            !CustomWordStore.importWords(
                                                getApplicationContext(),
                                                words,
                                                true,
                                            )
                                        )
                                            throw IllegalStateException("导入失败，原词库已保留")
                                        return@mergeWords "已导入 " + names.size + " 个词（覆盖同名词）"
                                    }
                                )
                            },
                        )
                        .setNegativeButton("取消", null)
                        .show()
                })
            } catch (error: Exception) {
                postUi({
                    busy = false
                    toast((if (password == null) "词库格式不正确，未导入" else "口令错误或备份文件损坏，未导入"))
                })
            } finally {
                if (password != null) password.fill('\u0000')
            }
        })
    }

    private fun label(text: String, size: Int): TextView {
        val view = TextView(this)
        view.setText(text)
        view.setTextSize(size.toFloat())
        view.setTextColor(palette.textPrimary)
        return view
    }

    private fun input(hint: String, value: String): EditText {
        val view = EditText(this)
        view.setSingleLine()
        view.setHint(hint)
        view.setText(value)
        view.setTextColor(palette.textPrimary)
        view.setHintTextColor(palette.textSecondary)
        view.setPrivateImeOptions("offlineime-word-editor")
        return view
    }

    private fun button(parent: LinearLayout, text: String, action: Runnable) {
        val view = Button(this)
        view.setText(text)
        styleActionButton(view)
        view.setOnClickListener({ v -> action.run() })
        val params = LinearLayout.LayoutParams(0, dp(48), 1f)
        params.setMargins(dp(2), 0, dp(2), 0)
        parent.addView(view, params)
    }

    private fun styleActionButton(button: Button) {
        val dark: Boolean = UiTokens.isDark(this)
        button.setAllCaps(false)
        button.setTextSize(14f)
        button.setTextColor(palette.accent)
        button.setTypeface(
            android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        )
        button.setGravity(Gravity.CENTER)
        button.setPadding(dp(8), 0, dp(8), 0)
        button.setMinimumHeight(dp(UiTokens.MIN_TOUCH))
        button.setStateListAnimator(null)
        button.setElevation(0f)
        button.setBackgroundTintList(null)
        button.setBackground(
            SettingsUi.insetCapsule(
                this,
                palette.surface,
                KeyboardTheme.withAlpha(palette.accent, (if (dark) 0x34 else 0x20)),
                KeyboardTheme.withAlpha(palette.accent, (if (dark) 0x48 else 0x2e)),
                1f,
                2,
                5,
            )
        )
    }

    private fun postUi(action: Runnable) {
        super.runOnUiThread({ if (!isFinishing() && !isDestroyed()) action.run() })
    }

    private fun dp(value: Int): Int = Math.round(value * getResources().displayMetrics.density)

    private fun toast(text: String) {
        if (!isFinishing()) Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        exportData = null
        requestVersion++
        super.onDestroy()
    }
}
