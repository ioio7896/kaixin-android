package com.example.offlineime

import android.content.Context
import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.util.SparseArray
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import java.util.ArrayList
import java.util.LinkedHashMap

/** Routes unhandled key-gap touches to the closest key without changing its visual spacing. */
internal class KeyTouchRow : LinearLayout {
    private val gapTargets: SparseArray<KeyButton> = SparseArray()
    private val dispatchTargets: ArrayList<KeyButton> = ArrayList()
    private val properties: Array<MotionEvent.PointerProperties> =
        Array(32) { MotionEvent.PointerProperties() }
    private val coordinates: Array<MotionEvent.PointerCoords> =
        Array(32) { MotionEvent.PointerCoords() }

    constructor(context: Context) : super(context) {
        setMotionEventSplittingEnabled(true)
        // View invokes its delegate only for otherwise unhandled touches. The
        // target KeyButton keeps click, long-press, swipe and accessibility logic.
        val delegate =
            if (Build.VERSION.SDK_INT < 29) {
                object : TouchDelegate(Rect(), this) {
                    override fun onTouchEvent(event: MotionEvent) = dispatchGapTouch(event)
                }
            } else {
                object : TouchDelegate(Rect(), this) {
                    override fun onTouchEvent(event: MotionEvent): Boolean = dispatchGapTouch(event)

                    override fun getTouchDelegateInfo(): AccessibilityNodeInfo.TouchDelegateInfo {
                        // Report the actual key nodes, not the non-clickable row. Keep
                        // their non-overlapping bounds for screen-reader hit detection.
                        val targets: MutableMap<Region, View> = LinkedHashMap()
                        for (i in 0 until getChildCount()) {
                            val child: View = getChildAt(i)
                            if (
                                !(child is KeyButton) ||
                                    !child.isEnabled() ||
                                    child.visibility != VISIBLE
                            )
                                continue
                            val bounds = Rect()
                            child.getHitRect(bounds)
                            if (!bounds.isEmpty()) targets.put(Region(bounds), child)
                        }
                        return (if (targets.isEmpty()) super.getTouchDelegateInfo()
                        else AccessibilityNodeInfo.TouchDelegateInfo(targets))
                    }
                }
            }
        setTouchDelegate(delegate)
    }

    private fun dispatchGapTouch(event: MotionEvent): Boolean {
        val action: Int = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            val index: Int = event.actionIndex
            var gapTarget: KeyButton? = null
            val density: Float = getResources().displayMetrics.density
            var nearest: Float = Float.MAX_VALUE
            val touchX: Float = event.getX(index)
            val touchY: Float = event.getY(index)
            var firstVisible: KeyButton? = null
            var lastVisible: KeyButton? = null
            for (i in 0 until getChildCount()) {
                val child: View = getChildAt(i)
                if (!(child is KeyButton) || !child.isEnabled() || child.visibility != VISIBLE)
                    continue
                val key: KeyButton = child
                if (firstVisible == null) firstVisible = key
                lastVisible = key
                val x: Float =
                    Math.max(child.getLeft().toFloat(), Math.min(touchX, child.getRight() - 1f))
                val y: Float =
                    Math.max(child.getTop().toFloat(), Math.min(touchY, child.getBottom() - 1f))
                val dx: Float = x - touchX
                val dy: Float = y - touchY
                val distance: Float = dx * dx + dy * dy
                val limit: Float = ((if (key.inputLetter().code == 0) 8 else 10)) * density
                if (distance <= limit * limit && distance < nearest) {
                    nearest = distance
                    gapTarget = key
                }
            }
            // In horizontal rows (e.g. QWERTY row 2 with outer insets), route outer
            // horizontal margin touches to the first/last key instead of dropping them.
            if (
                gapTarget == null &&
                    getOrientation() == HORIZONTAL &&
                    firstVisible != null &&
                    touchY >= 0 &&
                    touchY < getHeight()
            ) {
                if (touchX < firstVisible.getLeft()) gapTarget = firstVisible
                else if (lastVisible != null && touchX >= lastVisible.getRight())
                    gapTarget = lastVisible
            }
            if (gapTarget != null) gapTargets.put(event.getPointerId(index), gapTarget)
        }
        if (gapTargets.size() == 0) return false
        dispatchTargets.clear()
        for (i in 0 until gapTargets.size()) if (!dispatchTargets.contains(gapTargets.valueAt(i)))
            dispatchTargets.add(gapTargets.valueAt(i))
        for (target in dispatchTargets) {
            val mapped: MotionEvent? = mapForTarget(event, target)
            if (mapped == null) continue
            try {
                target.dispatchTouchEvent(mapped)
            } finally {
                mapped.recycle()
            }
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
            gapTargets.remove(event.getPointerId(event.actionIndex))
        else if (action == MotionEvent.ACTION_CANCEL) gapTargets.clear()
        return true
    }

    /** Preserve pointer IDs and remap the action index using public SDK APIs. */
    private fun mapForTarget(event: MotionEvent, target: KeyButton): MotionEvent? {
        var count: Int = 0
        var changed: Int = -1
        for (i in 0 until event.pointerCount) {
            if (gapTargets[event.getPointerId(i)] != target) continue
            event.getPointerProperties(i, properties[count])
            event.getPointerCoords(i, coordinates[count])
            coordinates[count].x -= target.getLeft()
            coordinates[count].y -= target.getTop()
            if (i == event.actionIndex) changed = count
            count++
        }
        if (count == 0) return null
        var action: Int = event.actionMasked
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) {
            if (changed < 0) action = MotionEvent.ACTION_MOVE
            else if (count == 1)
                action =
                    (if (action == MotionEvent.ACTION_POINTER_DOWN) MotionEvent.ACTION_DOWN
                    else MotionEvent.ACTION_UP)
            else action = action or (changed shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        }
        return MotionEvent.obtain(
            event.getDownTime(),
            event.getEventTime(),
            action,
            count,
            properties,
            coordinates,
            event.getMetaState(),
            event.getButtonState(),
            event.getXPrecision(),
            event.getYPrecision(),
            event.getDeviceId(),
            event.getEdgeFlags(),
            event.getSource(),
            event.getFlags(),
        )
    }

    override fun onDetachedFromWindow() {
        for (i in 0 until gapTargets.size()) gapTargets.valueAt(i).cancelTouch()
        gapTargets.clear()
        super.onDetachedFromWindow()
    }
}
