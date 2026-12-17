package com.example.offlineime

import android.view.KeyEvent

/** Translates physical (Bluetooth/magnetic) keyboard events into IME actions. */
internal class HardwareKeyboardController {
    companion object {
        private fun chinesePunctuation(keyCode: Int, shifted: Boolean): String? {
            when (keyCode) {
                KeyEvent.KEYCODE_COMMA -> return (if (shifted) "《" else "，")
                KeyEvent.KEYCODE_PERIOD -> return (if (shifted) "》" else "。")
                KeyEvent.KEYCODE_SLASH -> return (if (shifted) "？" else null)
                KeyEvent.KEYCODE_SEMICOLON -> return (if (shifted) "：" else "；")
                KeyEvent.KEYCODE_BACKSLASH -> return (if (shifted) null else "、")
                KeyEvent.KEYCODE_1 -> return (if (shifted) "！" else null)
                KeyEvent.KEYCODE_9 -> return (if (shifted) "（" else null)
                KeyEvent.KEYCODE_0 -> return (if (shifted) "）" else null)
                KeyEvent.KEYCODE_LEFT_BRACKET -> return (if (shifted) null else "【")
                KeyEvent.KEYCODE_RIGHT_BRACKET -> return (if (shifted) null else "】")
                else -> return null
            }
        }
    }

    interface Host {
        fun isEnabled(): Boolean

        fun isChineseMode(): Boolean

        fun isComposing(): Boolean

        fun isPasswordOrUri(): Boolean

        fun onKey(key: String)

        fun toggleChineseEnglish()

        fun clearComposing()

        fun commitText(text: String)

        fun pageCandidates(delta: Int)

        fun selectCandidateOnPage(indexInPage: Int): Boolean

        fun ensureCandidateBarVisible()
    }

    private val host: Host
    private var shiftDownAlone: Boolean = false
    private var shiftKeyCode: Int = 0

    constructor(host: Host) {
        this.host = host
    }

    fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!host.isEnabled() || host.isPasswordOrUri()) {
            shiftDownAlone = false
            return false
        }
        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            if (
                event.getRepeatCount() == 0 &&
                    !event.isCtrlPressed() &&
                    !event.isAltPressed() &&
                    !event.isMetaPressed()
            ) {
                shiftDownAlone = true
                shiftKeyCode = keyCode
            }
            return false
        }
        shiftDownAlone = false
        // Ctrl + Space toggles Chinese/English mode cleanly.
        if (
            keyCode == KeyEvent.KEYCODE_SPACE &&
                event.isCtrlPressed() &&
                !event.isAltPressed() &&
                !event.isMetaPressed()
        ) {
            if (event.getRepeatCount() == 0) {
                host.toggleChineseEnglish()
                host.ensureCandidateBarVisible()
            }
            return true
        }
        // Let system/app handle Ctrl, Alt, Meta shortcuts.
        if (event.isCtrlPressed() || event.isAltPressed() || event.isMetaPressed()) {
            return false
        }
        if (!host.isChineseMode()) {
            return false
        }
        val composing: Boolean = host.isComposing()
        // Composing navigation & selection controls.
        if (composing) {
            if (keyCode == KeyEvent.KEYCODE_SPACE) {
                host.onKey("空格")
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                host.onKey((if (event.isShiftPressed()) "原文上屏" else "回车"))
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_DEL) {
                host.onKey("⌫")
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
                host.clearComposing()
                return true
            }
            if (
                keyCode == KeyEvent.KEYCODE_MINUS ||
                    keyCode == KeyEvent.KEYCODE_LEFT_BRACKET ||
                    keyCode == KeyEvent.KEYCODE_PAGE_UP
            ) {
                host.pageCandidates(-1)
                return true
            }
            if (
                keyCode == KeyEvent.KEYCODE_EQUALS ||
                    keyCode == KeyEvent.KEYCODE_RIGHT_BRACKET ||
                    keyCode == KeyEvent.KEYCODE_PAGE_DOWN
            ) {
                host.pageCandidates(1)
                return true
            }
            if (
                keyCode >= KeyEvent.KEYCODE_1 &&
                    keyCode <= KeyEvent.KEYCODE_9 &&
                    !event.isShiftPressed()
            ) {
                val index: Int = keyCode - KeyEvent.KEYCODE_1
                if (host.selectCandidateOnPage(index)) return true
            }
            if (keyCode == KeyEvent.KEYCODE_APOSTROPHE && !event.isShiftPressed()) {
                host.onKey("分隔")
                return true
            }
        }
        // Letters A-Z -> feed into Pinyin / Shuangpin engine.
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
            if (event.isShiftPressed() && !composing) {
                // Allow Shift+Letter to type uppercase English directly when not composing.
                return false
            }
            val letter: Char = (('a' + (keyCode - KeyEvent.KEYCODE_A))).toChar()
            host.ensureCandidateBarVisible()
            host.onKey(letter.toString())
            return true
        }
        // Chinese punctuation mapping.
        val punctuation: String? = chinesePunctuation(keyCode, event.isShiftPressed())
        if (punctuation != null) {
            if (composing) host.onKey("空格")
            host.commitText(punctuation)
            return true
        }
        return false
    }

    fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (shiftDownAlone && keyCode == shiftKeyCode) {
            shiftDownAlone = false
            if (host.isEnabled() && !host.isPasswordOrUri()) {
                if (host.isComposing()) host.onKey("原文上屏")
                host.toggleChineseEnglish()
                host.ensureCandidateBarVisible()
                return true
            }
        }
        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            shiftDownAlone = false
        }
        return false
    }

    fun reset() {
        shiftDownAlone = false
    }
}
