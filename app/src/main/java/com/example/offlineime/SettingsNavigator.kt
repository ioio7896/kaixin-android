package com.example.offlineime

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/** Owns the visible settings page and restores its scroll position after recreation. */
internal class SettingsNavigator {
    companion object {
        private const val SECTION: String = "settings.section"
        private const val HOME_SCROLL: String = "settings.home_scroll"
        private const val DETAIL_SCROLL: String = "settings.detail_scroll"
    }

    private val activity: SettingsActivity
    private val scroll: ScrollView
    private val pageHost: FrameLayout
    private val home: LinearLayout
    private val toolbar: View
    private val title: TextView
    private val offlineBadge: View
    private val twoPane: Boolean
    private var details: LinearLayout? = null
    private var section: SettingsSections? = null
    private var homeScroll: Int = 0
    private var unregisterBack: Runnable? = null
    private var restoreScroll: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var pendingScroll: Int = 0

    constructor(
        activity: SettingsActivity,
        scroll: ScrollView,
        pageHost: FrameLayout,
        home: LinearLayout,
        toolbar: View,
        title: TextView,
        offlineBadge: View,
        twoPane: Boolean,
    ) {
        this.activity = activity
        this.scroll = scroll
        this.pageHost = pageHost
        this.home = home
        this.toolbar = toolbar
        this.title = title
        this.offlineBadge = offlineBadge
        this.twoPane = twoPane
        toolbar.setVisibility((if (twoPane) View.VISIBLE else View.GONE))
    }

    fun open(next: SettingsSections) {
        if (twoPane) {
            if (section == next) return
            if (section != null) {
                activity.closeSection()
                pageHost.removeView(details)
                details = null
            }
            show(next, 0)
            return
        }
        if (section != null) return
        homeScroll = visibleScroll()
        show(next, 0)
    }

    private fun show(next: SettingsSections, y: Int) {
        section = next
        details = activity.buildSection(next)
        if (!twoPane) home.setVisibility(View.GONE)
        pageHost.addView(details, FrameLayout.LayoutParams(-1, -2))
        title.setText(next.title)
        toolbar.setVisibility(View.VISIBLE)
        if (!twoPane) offlineBadge.setVisibility(View.GONE)
        scrollToAfterLayout(y)
        if (!twoPane && Build.VERSION.SDK_INT >= 33) {
            val dispatcher: OnBackInvokedDispatcher = activity.getOnBackInvokedDispatcher()
            val callback: OnBackInvokedCallback = OnBackInvokedCallback { back() }
            dispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                callback,
            )
            unregisterBack = Runnable { dispatcher.unregisterOnBackInvokedCallback(callback) }
        }
    }

    fun back(): Boolean {
        if (activity.dismissChoicePopup()) return true
        if (twoPane || section == null) return false
        activity.closeSection()
        removeBackCallback()
        pageHost.removeView(details)
        details = null
        section = null
        home.setVisibility(View.VISIBLE)
        toolbar.setVisibility(View.GONE)
        title.setText(R.string.settings_title)
        offlineBadge.setVisibility(View.VISIBLE)
        scrollToAfterLayout(homeScroll)
        return true
    }

    fun restore(state: Bundle?) {
        if (state == null) {
            if (twoPane) show(SettingsSections.APPEARANCE, 0)
            return
        }
        homeScroll = state.getInt(HOME_SCROLL, state.getInt("main_scroll_y", 0))
        val saved: SettingsSections? =
            SettingsSections.restore(
                activity,
                state.getString(SECTION),
                state.getString("open_section"),
            )
        if (saved == null || saved == SettingsSections.PAD && !KeyboardPlacement.pad(activity)) {
            if (twoPane) show(SettingsSections.APPEARANCE, 0) else scrollToAfterLayout(homeScroll)
        } else {
            show(saved, state.getInt(DETAIL_SCROLL, state.getInt("detail_scroll_y", 0)))
        }
    }

    fun save(state: Bundle) {
        val section = section
        state.putInt(HOME_SCROLL, (if (section == null) visibleScroll() else homeScroll))
        if (section != null) {
            state.putString(SECTION, section.name)
            state.putInt(DETAIL_SCROLL, visibleScroll())
        }
    }

    private fun scrollToAfterLayout(y: Int) {
        cancelScrollRestore()
        pendingScroll = y
        restoreScroll =
            ViewTreeObserver.OnGlobalLayoutListener {
                cancelScrollRestore()
                scroll.scrollTo(0, y)
            }
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(restoreScroll)
        scroll.requestLayout()
    }

    private fun cancelScrollRestore() {
        if (restoreScroll == null) return
        val observer: ViewTreeObserver = scroll.getViewTreeObserver()
        if (observer.isAlive()) observer.removeOnGlobalLayoutListener(restoreScroll)
        restoreScroll = null
    }

    private fun visibleScroll(): Int =
        (if (restoreScroll == null) scroll.getScrollY() else pendingScroll)

    private fun removeBackCallback() {
        if (unregisterBack != null) {
            unregisterBack?.run()
            unregisterBack = null
        }
    }

    fun close() {
        removeBackCallback()
        cancelScrollRestore()
    }
}
