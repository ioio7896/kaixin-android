package com.example.offlineime

import android.os.Build
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo

internal object AccessibilitySupport {
    @JvmStatic
    fun longClick(view: View, label: String) {
        view.setAccessibilityDelegate(
            object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfo,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    if (host.isLongClickable())
                        info.addAction(
                            AccessibilityNodeInfo.AccessibilityAction(
                                AccessibilityNodeInfo.ACTION_LONG_CLICK,
                                label,
                            )
                        )
                    info.setSelected(host.isSelected())
                    if (Build.VERSION.SDK_INT >= 30 && host.isSelected())
                        info.setStateDescription("已选择")
                }
            }
        )
    }

    @JvmStatic
    fun selected(view: View, selected: Boolean) {
        view.setSelected(selected)
        if (Build.VERSION.SDK_INT >= 30) view.setStateDescription((if (selected) "已选择" else null))
    }
}
