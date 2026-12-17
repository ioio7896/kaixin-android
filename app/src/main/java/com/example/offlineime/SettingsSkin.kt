package com.example.offlineime

import android.content.Context
import android.view.View

/** Visual preference for the settings screens. */
internal object SettingsSkin {
    const val PREF: String = "settings_ios_grouped"

    @JvmStatic
    fun isIos(context: Context): Boolean =
        SettingsRepository.preferences(context).getBoolean(PREF, false)

    @JvmStatic
    fun showPicker(host: SettingsActivity, anchor: View) {
        val ios: Boolean = isIos(host)
        val choices: RoundedCardPopup =
            RoundedCardPopup.settings(host, host.getString(R.string.settings_skin_title))
        choices.item(
            host.getString(R.string.settings_skin_fluent),
            null,
            host.getString(R.string.settings_skin_default),
            !ios,
            false,
            (if (ios) Runnable { host.preferences().edit().putBoolean(PREF, false).apply() }
            else null),
        )
        choices.item(
            host.getString(R.string.settings_skin_ios),
            null,
            null,
            ios,
            false,
            (if (ios) null
            else Runnable { host.preferences().edit().putBoolean(PREF, true).apply() }),
        )
        host.showChoicePopup(anchor, choices)
    }
}
