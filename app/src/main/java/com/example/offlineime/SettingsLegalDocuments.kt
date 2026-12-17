package com.example.offlineime

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.text.TextUtils
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Shows bundled documents and stores acceptance of the current terms on this device. */
internal object SettingsLegalDocuments {
    @JvmStatic
    fun addLinks(host: SettingsActivity, parent: LinearLayout) {
        addLink(host, parent, R.string.legal_terms_title, { showTerms(host) })
        addLink(host, parent, R.string.legal_privacy_title, { showPrivacy(host) })
    }

    private fun addLink(host: SettingsActivity, parent: LinearLayout, title: Int, open: Runnable) {
        val button = Button(host)
        button.setAllCaps(false)
        button.setMinimumHeight(host.dp(UiTokens.MIN_TOUCH))
        button.setText(title)
        button.setOnClickListener({ v -> open.run() })
        parent.addView(button, LinearLayout.LayoutParams(-1, -2))
    }

    private fun showTerms(host: SettingsActivity) {
        val preferences: SharedPreferences =
            host.getSharedPreferences("legal_documents", Context.MODE_PRIVATE)
        val version: String = host.getString(R.string.legal_terms_version)
        val accepted: Boolean = (version == preferences.getString("accepted_terms_version", ""))
        val builder: AlertDialog.Builder =
            AlertDialog.Builder(host)
                .setTitle(R.string.legal_terms_title)
                .setMessage(
                    TextUtils.concat(
                        host.getString(R.string.legal_version_label, version),
                        (if (accepted) "\n" + host.getString(R.string.legal_terms_accepted)
                        else ""),
                        "\n\n",
                        host.getText(R.string.legal_terms_body),
                    )
                )
        if (accepted) {
            builder.setPositiveButton(R.string.legal_close, null)
        } else {
            builder
                .setNegativeButton(R.string.legal_close, null)
                .setPositiveButton(
                    R.string.legal_terms_accept,
                    { dialog, which ->
                        preferences
                            .edit()
                            .putString("accepted_terms_version", version)
                            .putLong("accepted_terms_time", System.currentTimeMillis())
                            .apply()
                    },
                )
        }
        showDocument(builder)
    }

    private fun showPrivacy(host: SettingsActivity) {
        showDocument(
            AlertDialog.Builder(host)
                .setTitle(R.string.legal_privacy_title)
                .setMessage(
                    TextUtils.concat(
                        host.getString(
                            R.string.legal_version_label,
                            host.getString(R.string.legal_privacy_version),
                        ),
                        "\n\n",
                        host.getText(R.string.legal_privacy_body),
                    )
                )
                .setPositiveButton(R.string.legal_close, null)
        )
    }

    private fun showDocument(builder: AlertDialog.Builder) {
        val dialog: AlertDialog = builder.create()
        RoundedCardPopup.showDialog(dialog)
        val message: TextView? = dialog.findViewById(android.R.id.message)
        if (message != null) message.setTextIsSelectable(true)
    }
}
