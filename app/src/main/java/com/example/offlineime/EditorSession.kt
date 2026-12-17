package com.example.offlineime

import android.text.InputType.*
import android.view.inputmethod.EditorInfo

/** Identity, privacy and layout classification for the active editor. */
internal class EditorSession {
    @JvmField var info: EditorInfo? = null
    @JvmField var sensitive = false
    @JvmField var numeric = false
    @JvmField var password = false
    @JvmField var forcedLayout = false
    @JvmField var layout = "text"
    @JvmField var selectionStart = -1
    @JvmField var selectionEnd = -1
    @JvmField @Volatile var generation = 0L

    companion object {
        @JvmStatic fun sameEditor(left: EditorInfo?, right: EditorInfo?) =
            left != null && right != null && left.packageName == right.packageName &&
                left.fieldId == right.fieldId && left.inputType == right.inputType

        @JvmStatic fun isNumericInput(type: Int) = when (type and TYPE_MASK_CLASS) {
            TYPE_CLASS_NUMBER, TYPE_CLASS_PHONE, TYPE_CLASS_DATETIME -> true
            else -> false
        }

        @JvmStatic fun isTextPassword(type: Int) = type and TYPE_MASK_CLASS == TYPE_CLASS_TEXT &&
            when (type and TYPE_MASK_VARIATION) {
                TYPE_TEXT_VARIATION_PASSWORD, TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                TYPE_TEXT_VARIATION_WEB_PASSWORD -> true
                else -> false
            }

        @JvmStatic fun isHardForcedLayout(type: Int) = isNumericInput(type) || isTextPassword(type)

        @JvmStatic fun classifyEditorLayout(info: EditorInfo?) =
            classifyEditorLayout(info?.inputType ?: TYPE_CLASS_TEXT)

        @JvmStatic fun classifyEditorLayout(type: Int): String {
            val variation = type and TYPE_MASK_VARIATION
            return when (type and TYPE_MASK_CLASS) {
                TYPE_CLASS_PHONE -> "phone"
                TYPE_CLASS_DATETIME -> when (variation) {
                    TYPE_DATETIME_VARIATION_DATE -> "date"
                    TYPE_DATETIME_VARIATION_TIME -> "time"
                    else -> "datetime"
                }
                TYPE_CLASS_NUMBER -> when (type and (TYPE_NUMBER_FLAG_DECIMAL or TYPE_NUMBER_FLAG_SIGNED)) {
                    TYPE_NUMBER_FLAG_DECIMAL -> "decimal"
                    TYPE_NUMBER_FLAG_SIGNED -> "signed"
                    0 -> "number"
                    else -> "signed_decimal"
                }
                TYPE_CLASS_TEXT -> when {
                    isTextPassword(type) -> "password"
                    variation == TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                        variation == TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> "email"
                    variation == TYPE_TEXT_VARIATION_URI -> "uri"
                    else -> "text"
                }
                else -> "text"
            }
        }

        @JvmStatic fun isSensitiveEditor(info: EditorInfo?) =
            info != null && isSensitiveInput(info.inputType, info.imeOptions)

        @JvmStatic fun isSensitiveInput(type: Int, imeOptions: Int) =
            imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 || isTextPassword(type) ||
                (type and TYPE_MASK_CLASS == TYPE_CLASS_NUMBER &&
                    type and TYPE_MASK_VARIATION == TYPE_NUMBER_VARIATION_PASSWORD)
    }
}
