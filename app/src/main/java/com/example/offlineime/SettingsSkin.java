package com.example.offlineime;

import android.content.Context;
import android.view.View;

/** Visual preference for the settings screens. */
final class SettingsSkin {
    static final String PREF = "settings_ios_grouped";

    private SettingsSkin() {}

    static boolean isIos(Context context) {
        return SettingsRepository.preferences(context).getBoolean(PREF, false);
    }

    static void showPicker(SettingsActivity host, View anchor) {
        boolean ios = isIos(host);
        RoundedCardPopup choices = RoundedCardPopup.settings(host, host.getString(R.string.settings_skin_title));
        choices.item(host.getString(R.string.settings_skin_fluent), null,
                host.getString(R.string.settings_skin_default), !ios, false,
                ios ? () -> host.preferences().edit().putBoolean(PREF, false).apply() : null);
        choices.item(host.getString(R.string.settings_skin_ios), null, null, ios, false,
                ios ? null : () -> host.preferences().edit().putBoolean(PREF, true).apply());
        host.showChoicePopup(anchor, choices);
    }
}
