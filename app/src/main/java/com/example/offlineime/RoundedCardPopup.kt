package com.example.offlineime

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView

/** Shared anchored card for IME menus and secondary settings, without resizing its host. */
internal class RoundedCardPopup {
    companion object {
        @JvmStatic
        fun settings(context: Context, title: String): RoundedCardPopup {
            val p: UiTokens.Palette = UiTokens.settingsPalette(context)
            return RoundedCardPopup(
                context,
                title,
                p.surface,
                p.textPrimary,
                p.textSecondary,
                p.divider,
                p.accent,
                p.accentSoft,
                p.danger,
            )
        }

        @JvmStatic
        fun showDialog(dialog: AlertDialog) {
            dialog.show()
            val window: android.view.Window? = dialog.getWindow()
            if (window == null) return
            val context: Context = dialog.getContext()
            val owner = activityFor(context)
            val palette: UiTokens.Palette =
                (if (owner is SettingsActivity || owner is CustomWordManagerActivity)
                    UiTokens.settingsPalette(context)
                else UiTokens.palette(context))
            val density: Float = context.resources.displayMetrics.density
            val background = GradientDrawable()
            background.setColor(palette.surface)
            background.setCornerRadius(20 * density)
            window.setBackgroundDrawable(background)
            window.getDecorView().setClipToOutline(true)
            window.setDimAmount(0.24f)
            window.setLayout(
                Math.min(
                    Math.round(560 * density),
                    context.resources.displayMetrics.widthPixels - Math.round(32 * density),
                ),
                -2,
            )
            colorDialogText(window.getDecorView(), palette)
            for (which in
                intArrayOf(
                    AlertDialog.BUTTON_POSITIVE,
                    AlertDialog.BUTTON_NEGATIVE,
                    AlertDialog.BUTTON_NEUTRAL,
                )) {
                val button: android.widget.Button? = dialog.getButton(which)
                if (button != null) {
                    button.setAllCaps(false)
                    button.setTextColor(palette.accent)
                }
            }
        }

        private fun colorDialogText(view: View, palette: UiTokens.Palette) {
            if (view is TextView) {
                ((view as TextView)).setTextColor(palette.textPrimary)
                ((view as TextView)).setHintTextColor(palette.textSecondary)
            }
            if (view is ViewGroup) {
                val group: ViewGroup = (view as ViewGroup)
                for (i in 0 until group.childCount) colorDialogText(group.getChildAt(i), palette)
            }
        }

        @JvmStatic
        fun keyboard(context: Context, title: String, theme: KeyboardTheme): RoundedCardPopup {
            val dark: Boolean = theme.isDark
            return RoundedCardPopup(
                context,
                title,
                theme.key,
                theme.text,
                mix(theme.text, theme.key, 0.42f),
                theme.function,
                theme.accent,
                mix(theme.key, theme.accent, (if (dark) 0.28f else 0.12f)),
                (if (dark) 0xffffb4ab.toInt() else 0xffba1a1a.toInt()),
            )
        }

        private fun activityFor(hostContext: Context?): Activity? {
            var hostContext = hostContext
            while (hostContext != null) {
                if (hostContext is Activity) return (hostContext as Activity)
                if (!(hostContext is ContextWrapper)) break
                val base: Context = ((hostContext as ContextWrapper)).getBaseContext()
                if (base == hostContext) break
                hostContext = base
            }
            return null
        }

        private fun mix(first: Int, second: Int, amount: Float): Int {
            return Color.rgb(
                Math.round(Color.red(first) * (1 - amount) + Color.red(second) * amount),
                Math.round(Color.green(first) * (1 - amount) + Color.green(second) * amount),
                Math.round(Color.blue(first) * (1 - amount) + Color.blue(second) * amount),
            )
        }
    }

    private val context: Context
    private val surface: Int
    private val text: Int
    private val secondary: Int
    private val divider: Int
    private val accent: Int
    private val accentSoft: Int
    private val danger: Int
    private val card: LinearLayout
    private val contents: LinearLayout
    private val scroll: ScrollView
    private val window: PopupWindow
    private val anchorListener: View.OnAttachStateChangeListener
    private var anchor: View? = null
    private var dismissed: Runnable? = null
    private var preferredWidth: Int = 280
    private var acceptsInput: Boolean = false
    private var dismissNotified: Boolean = false
    private var selectedRow: View? = null

    private constructor(
        context: Context,
        title: String,
        surface: Int,
        text: Int,
        secondary: Int,
        divider: Int,
        accent: Int,
        accentSoft: Int,
        danger: Int,
    ) {
        this.context = context
        this.surface = surface
        this.text = text
        this.secondary = secondary
        this.divider = divider
        this.accent = accent
        this.accentSoft = accentSoft
        this.danger = danger
        card = LinearLayout(context)
        card.setOrientation(LinearLayout.VERTICAL)
        card.setPadding(dp(8), dp(4), dp(8), dp(8))
        card.setBackground(round(surface, 20))
        card.setClipToOutline(true)
        val header = LinearLayout(context)
        header.setGravity(Gravity.CENTER_VERTICAL)
        header.setPadding(dp(8), dp(4), 0, dp(4))
        val heading: TextView = label(title, 16, text)
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        val close: TextView = label("×", 24, secondary)
        close.setGravity(Gravity.CENTER)
        close.setContentDescription("关闭" + title)
        close.setBackground(pressable(surface))
        header.addView(close, LinearLayout.LayoutParams(dp(48), dp(48)))
        card.addView(header, LinearLayout.LayoutParams(-1, -2))
        scroll = ScrollView(context)
        scroll.setFillViewport(false)
        scroll.setVerticalScrollBarEnabled(true)
        scroll.setScrollBarStyle(View.SCROLLBARS_INSIDE_INSET)
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS)
        contents = LinearLayout(context)
        contents.setOrientation(LinearLayout.VERTICAL)
        scroll.addView(contents, android.widget.FrameLayout.LayoutParams(-1, -2))
        card.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        window = PopupWindow(card, -2, -2, true)
        window.setBackgroundDrawable(round(surface, 20))
        window.setElevation(dp(8).toFloat())
        window.setOutsideTouchable(true)
        window.setClippingEnabled(true)
        window.setAttachedInDecor(false)
        if (android.os.Build.VERSION.SDK_INT >= 29) window.setIsLaidOutInScreen(true)
        close.setOnClickListener({ v -> dismiss() })
        anchorListener =
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {}

                override fun onViewDetachedFromWindow(view: View) {
                    dismiss()
                }
            }
        window.setOnDismissListener(this::notifyDismissed)
    }

    fun width(widthDp: Int): RoundedCardPopup {
        preferredWidth = widthDp
        return this
    }

    fun acceptsInput(): RoundedCardPopup {
        acceptsInput = true
        return this
    }

    fun onDismiss(listener: Runnable): RoundedCardPopup {
        dismissed = listener
        return this
    }

    fun content(view: View): RoundedCardPopup {
        contents.addView(view, LinearLayout.LayoutParams(-1, -2))
        return this
    }

    fun divider(): RoundedCardPopup {
        val line = View(context)
        line.setBackgroundColor(divider)
        val params = LinearLayout.LayoutParams(-1, dp(1))
        params.setMargins(dp(8), dp(6), dp(8), dp(6))
        contents.addView(line, params)
        return this
    }

    fun item(
        title: String,
        description: String?,
        badge: String?,
        selected: Boolean,
        destructive: Boolean,
        action: Runnable?,
    ): RoundedCardPopup {
        val row = LinearLayout(context)
        row.setGravity(Gravity.CENTER_VERTICAL)
        row.setMinimumHeight(dp(48))
        row.setPadding(dp(12), dp(10), dp(10), dp(10))
        row.setBackground(pressable((if (selected) accentSoft else surface)))
        val labels = LinearLayout(context)
        labels.setOrientation(LinearLayout.VERTICAL)
        val main: TextView =
            label(title, 15, (if (destructive) danger else (if (selected) accent else text)))
        main.setTypeface(Typeface.DEFAULT, (if (selected) Typeface.BOLD else Typeface.NORMAL))
        labels.addView(main, LinearLayout.LayoutParams(-1, -2))
        if (description != null && description.isNotEmpty()) {
            val detail: TextView = label(description, 12, secondary)
            val params = LinearLayout.LayoutParams(-1, -2)
            params.topMargin = dp(3)
            labels.addView(detail, params)
        }
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        if (badge != null && badge.isNotEmpty()) {
            val tag: TextView = label(badge, 11, secondary)
            tag.setPadding(dp(7), dp(3), dp(7), dp(3))
            tag.setBackground(round(mix(surface, divider, 0.38f), 6))
            val params = LinearLayout.LayoutParams(-2, -2)
            params.leftMargin = dp(8)
            row.addView(tag, params)
        }
        if (selected) {
            val check: TextView = label("✓", 18, accent)
            check.setGravity(Gravity.CENTER)
            val params = LinearLayout.LayoutParams(dp(26), -2)
            params.leftMargin = dp(4)
            row.addView(check, params)
        }
        row.setContentDescription(
            title +
                ((if (description == null) "" else "，" + description)) +
                ((if (selected) "，已选择" else "")) +
                ((if (badge == null) "" else "，" + badge))
        )
        row.setOnClickListener({ v ->
            dismiss()
            action?.run()
        })
        if (selected) selectedRow = row
        var params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(-1, -2)
        params.topMargin = dp(2)
        contents.addView(row, params)
        return this
    }

    fun isShowing(): Boolean = window.isShowing()

    fun dismiss() {
        window.dismiss()
    }

    fun show(target: View?) {
        if (window.isShowing()) return
        dismissNotified = false
        val host: View? = popupHost(target)
        if (
            target == null ||
                !target.isAttachedToWindow() ||
                host == null ||
                !host.isAttachedToWindow() ||
                host.windowToken == null
        ) {
            notifyDismissed()
            return
        }
        val frame = Rect()
        target.getWindowVisibleDisplayFrame(frame)
        val position = IntArray(2)
        target.getLocationOnScreen(position)
        if (frame.width() <= 0 || frame.height() <= 0)
            frame.set(
                0,
                0,
                context.resources.displayMetrics.widthPixels,
                context.resources.displayMetrics.heightPixels,
            )
        // IME roots can report the application frame above them. Include the
        // anchor itself, then fit the card; never ask ancestors to scroll.
        frame.union(
            position[0],
            position[1],
            position[0] + target.getWidth(),
            position[1] + target.getHeight(),
        )
        val inset: Int = dp(12)
        val width: Int = Math.min(dp(preferredWidth), Math.max(dp(1), frame.width() - inset * 2))
        val maxHeight: Int = Math.max(dp(1), Math.min(dp(520), frame.height() - inset * 2))
        card.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        if (card.getMeasuredHeight() > maxHeight) {
            val headerHeight: Int = card.getMeasuredHeight() - scroll.getMeasuredHeight()
            scroll.setLayoutParams(
                LinearLayout.LayoutParams(-1, Math.max(1, maxHeight - headerHeight))
            )
            card.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST),
            )
        }
        val height: Int = card.getMeasuredHeight()
        val left: Int =
            Math.max(frame.left + inset, Math.min(position[0], frame.right - inset - width))
        val below: Int = position[1] + target.getHeight() + dp(6)
        val above: Int = position[1] - height - dp(6)
        val top: Int =
            (if (below + height <= frame.bottom - inset) below
            else
                (if (above >= frame.top + inset) above
                else
                    Math.max(
                        frame.top + inset,
                        Math.min(position[1], frame.bottom - inset - height),
                    )))
        window.setWidth(width)
        window.setHeight(height)
        window.setInputMethodMode(
            (if (acceptsInput) PopupWindow.INPUT_METHOD_NEEDED
            else PopupWindow.INPUT_METHOD_NOT_NEEDED)
        )
        window.setSoftInputMode(
            (if (acceptsInput) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            else WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        )
        anchor = target
        target.addOnAttachStateChangeListener(anchorListener)
        // A button inside another PopupWindow owns a sub-window token. Android
        // rejects a panel attached to that token. Keep positioning by the button,
        // but attach secondary settings menus to the Activity's main window.
        try {
            val direction: Int = host.getLayoutDirection()
            card.setLayoutDirection(direction)
            val start: Int =
                (if (direction == View.LAYOUT_DIRECTION_RTL)
                    context.resources.displayMetrics.widthPixels - left - width
                else left)
            window.showAtLocation(host, (Gravity.TOP or Gravity.START), start, top)
        } catch (unavailableWindow: WindowManager.BadTokenException) {
            if (window.isShowing()) window.dismiss()
            notifyDismissed()
            return
        } catch (unavailableWindow: IllegalStateException) {
            if (window.isShowing()) window.dismiss()
            notifyDismissed()
            return
        }
        val selectedRow = selectedRow
        if (selectedRow != null)
            scroll.post({
                scroll.scrollTo(
                    0,
                    Math.max(
                        0,
                        selectedRow.getTop() - (scroll.getHeight() - selectedRow.getHeight()) / 2,
                    ),
                )
            })
    }

    private fun popupHost(target: View?): View? {
        if (target == null) return null
        val activity: Activity? = activityFor(context)
        if (activity == null) return target
        return (if (activity.isFinishing() || activity.isDestroyed()) null
        else activity.getWindow().getDecorView())
    }

    private fun notifyDismissed() {
        if (dismissNotified) return
        dismissNotified = true
        anchor?.removeOnAttachStateChangeListener(anchorListener)
        anchor = null
        dismissed?.run()
    }

    private fun label(value: String, size: Int, color: Int): TextView {
        val label = TextView(context)
        label.setText(value)
        label.setTextSize(size.toFloat())
        label.setTextColor(color)
        label.setIncludeFontPadding(false)
        label.setGravity(Gravity.CENTER_VERTICAL)
        return label
    }

    private fun pressable(background: Int): RippleDrawable {
        return RippleDrawable(
            ColorStateList.valueOf(mix(surface, accent, 0.18f)),
            round(background, 12),
            round(Color.WHITE, 12),
        )
    }

    private fun round(color: Int, radius: Int): GradientDrawable {
        val shape = GradientDrawable()
        shape.setColor(color)
        shape.setCornerRadius(dp(radius).toFloat())
        return shape
    }

    private fun dp(value: Int): Int = Math.round(value * context.resources.displayMetrics.density)
}
