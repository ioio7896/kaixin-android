package com.example.offlineime

import android.text.InputType.*
import org.junit.Assert.*
import org.junit.Test

class KeyboardLayoutTest {
    @Test fun numericEditorsChooseCorrectControlKeys() {
        fun layout(type: Int) = NumericLayout.forEditor(EditorSession.classifyEditorLayout(type))
        val signed = layout(TYPE_CLASS_NUMBER or TYPE_NUMBER_FLAG_DECIMAL or TYPE_NUMBER_FLAG_SIGNED)
        assertEquals("-", signed.secondAction)
        assertEquals("符号", signed.thirdAction)
        assertEquals(".", signed.bottomRight)
        assertEquals("", layout(TYPE_CLASS_NUMBER).bottomRight)
        assertEquals("*", layout(TYPE_CLASS_PHONE).bottomLeft)
        assertEquals("#", layout(TYPE_CLASS_PHONE).bottomRight)
        assertEquals("/", layout(TYPE_CLASS_DATETIME or TYPE_DATETIME_VARIATION_DATE).bottomRight)
        assertEquals(":", layout(TYPE_CLASS_DATETIME or TYPE_DATETIME_VARIATION_TIME).bottomRight)
        assertEquals("/", layout(TYPE_CLASS_DATETIME).secondAction)
    }

    @Test fun sizingRespectsSmallWindowsAndOrientation() {
        assertEquals(240, KeyboardSizing.panelWidth(240, 800))
        assertEquals(280, KeyboardSizing.panelWidth(900, 100))
        assertEquals(72, KeyboardSizing.panelHeight(100, 300, false))
        assertEquals(120, KeyboardSizing.panelHeight(500, 100, true))
        assertEquals(38, KeyboardSizing.bottomRow(0, true, true))
        assertEquals(64, KeyboardSizing.bottomRow(700, false, false))
        assertEquals(48, KeyboardSizing.bottomRow(200, false, false))
    }

    @Test fun strokeWildcardsOnlyAllowedInQueries() {
        assertTrue(StrokeInputDictionary.isValidStrokeSequence("1?5"))
        assertFalse(StrokeInputDictionary.isConcreteStrokeSequence("1?5"))
        assertTrue(StrokeInputDictionary.isConcreteStrokeSequence("12345"))
        assertFalse(StrokeInputDictionary.isValidStrokeSequence(null))
        assertFalse(StrokeInputDictionary.isValidStrokeSequence("6"))
    }
}
