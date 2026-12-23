package com.example.offlineime

import android.app.AlertDialog
import android.widget.*

internal class DoubleSettings(private val host: SettingsActivity) {
    private val prefs = host.preferences()
    private val alphabet = DoubleLayout.alphabet

    fun show() {
        val body = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(host.dp(18),host.dp(8),host.dp(18),host.dp(8))
        }
        fun action(title: String, click: () -> Unit) {
            body.addView(Button(host).apply { text = title; setOnClickListener { click() } })
        }
        fun choice(title: String, key: String, names: List<String>, values: List<String>) {
            val options = RadioGroup(host)
            body.addView(TextView(host).apply { text = title })
            names.forEachIndexed { i, name ->
                options.addView(RadioButton(host).apply {
                    id = android.view.View.generateViewId()
                    text = name
                    isChecked = prefs.getString(key,values.first()) == values[i]
                    setOnClickListener { prefs.edit().putString(key,values[i]).apply() }
                })
            }
            body.addView(options)
        }
        choice("双拼方案","sp_layout",listOf("小鹤","自然码","自定义"),listOf("xiaohe","natural","custom"))
        action("编辑自定义键位") { customize() }
        choice("键帽提示","sp_hint",listOf("动态提示","固定提示","隐藏"),listOf("dynamic","fixed","off"))
        choice("编码显示","sp_display",listOf("完整拼音","原始按键","拼音与按键"),listOf("reading","keys","both"))
        for ((key,name) in listOf("sp_neighbor" to "邻键纠错","sp_missing" to "漏键纠错","sp_mix" to "双拼简拼混输")) {
            body.addView(CheckBox(host).apply {
                text = name
                isChecked = prefs.getBoolean(key,false)
                setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key,on).apply() }
            })
        }
        action("键位表与编码反查") { learn(false) }
        action("双拼打字练习") { learn(true) }
        AlertDialog.Builder(host).setTitle("双拼设置").setView(ScrollView(host).apply { addView(body) })
            .setPositiveButton("完成",null).show()
    }

    private fun customize() {
        val input = EditText(host).apply { setText(prefs.getString("sp_keys",alphabet)); typeface = android.graphics.Typeface.MONOSPACE }
        val dialog = AlertDialog.Builder(host).setTitle("自定义第二键")
            .setMessage("按小鹤 a 到 z 的顺序填写对应的新键，每个字母只能用一次。交换两个字母即可互换韵母组，零声母第二键也会变化。保存后选择自定义方案。")
            .setView(input).setPositiveButton("保存",null).setNegativeButton("取消",null)
            .setNeutralButton("恢复默认",null).show()
        dialog.getButton(-3).setOnClickListener { input.setText(alphabet) }
        dialog.getButton(-1).setOnClickListener {
            val order = input.text.toString().trim().lowercase()
            if (order.toList().sorted().joinToString("") != alphabet) input.error = "请完整填写 26 个不重复的字母"
            else { prefs.edit().putString("sp_keys",order).apply(); dialog.dismiss() }
        }
    }

    private fun learn(practice: Boolean) {
        val layout = DoubleLayout.from(prefs)
        val codes = NativeEngine.standard().associateWith(layout::encode).filterValues { it.length == 2 }
        val body = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL; setPadding(40,20,40,20) }
        val prompt = TextView(host).apply { textSize = 18f }
        val answer = TextView(host).apply { textSize = 17f }
        val input = EditText(host).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            hint = if (practice) "输入两个字母" else "输入全拼或双拼编码"
        }
        val keys = "qwertyuiopasdfghjklzxcvbnm".map { "$it  ${layout.hint(it.toString())}" }.chunked(3)
            .joinToString("\n") { it.joinToString("     ") }
        var target = codes.keys.random()
        var score = 0
        fun next() {
            target = codes.keys.random()
            prompt.text = host.getString(R.string.double_practice_prompt, target, score)
            input.text.clear()
            answer.text = ""
        }
        body.addView(prompt); body.addView(input); body.addView(answer)
        body.addView(Button(host).apply {
            text = if (practice) "检查答案" else "查询"
            setOnClickListener {
                val value = input.text.toString().trim().lowercase().replace('ü','v')
                if (practice) {
                    if (value == codes[target]) { score++; next() }
                    else answer.text = host.getString(R.string.double_practice_retry, codes.getValue(target))
                } else answer.text = listOfNotNull(codes[value]?.let { "$value → $it" },
                    codes.filterValues { it == value }.keys.takeIf { it.isNotEmpty() }?.joinToString(" / "))
                    .joinToString("\n").ifEmpty { "未找到对应音节" }
            }
        })
        if (practice) next() else body.addView(TextView(host).apply { text = keys })
        AlertDialog.Builder(host).setTitle(if (practice) "双拼练习" else "编码反查")
            .setView(ScrollView(host).apply { addView(body) }).setPositiveButton("关闭",null).show()
    }
}
