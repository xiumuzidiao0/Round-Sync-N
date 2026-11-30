package ca.pkay.rcloneexplorer.DualPane

import android.content.Context
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/**
 * MT-Manager-style horizontal swipe-to-select touch listener for a Dual-Pane RecyclerView.
 *
 * - Swiping left or right on any selectable file/folder row nudges the row horizontally with
 *   damped physics, triggers selection + haptic feedback once crossing the threshold, and
 *   springs the row smoothly back on release.
 * - Vertical scrolling and DrawerLayout's left-edge swipe remain completely unaffected.
 */
class DualPaneSwipeSelectTouchListener(
    context: Context,
    private val side: PaneSide,
    private val canSwipePosition: (Int) -> Boolean,
    private val onPaneTouched: () -> Unit,
    private val onItemSwiped: (Int) -> Unit
) : RecyclerView.OnItemTouchListener {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val triggerThresholdPx = dpToPx(context, 28f)
    private val minFlickThresholdPx = dpToPx(context, 18f)
    private val maxTranslationPx = dpToPx(context, 38f)
    private val drawerEdgeGuardPx = dpToPx(context, 18f)

    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var downRawX: Float = 0f
    private var targetView: View? = null
    private var targetPosition: Int = RecyclerView.NO_POSITION
    private var isHorizontalSwipe: Boolean = false
    private var triggeredInGesture: Boolean = false

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onPaneTouched()
                resetState(animateBack = false)
                activePointerId = e.getPointerId(0)
                downX = e.x
                downY = e.y
                downRawX = e.rawX

                val child = rv.findChildViewUnder(e.x, e.y)
                if (child != null) {
                    val pos = rv.getChildAdapterPosition(child)
                    if (pos != RecyclerView.NO_POSITION && canSwipePosition(pos)) {
                        targetView = child
                        targetPosition = pos
                    }
                }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                val view = targetView ?: return false
                val pointerIdx = e.findPointerIndex(activePointerId)
                if (pointerIdx < 0) return false

                val dx = e.getX(pointerIdx) - downX
                val dy = e.getY(pointerIdx) - downY
                val absDx = abs(dx)
                val absDy = abs(dy)

                // Let vertical scrolling win immediately
                if (absDy > touchSlop && absDy >= absDx) {
                    resetState(animateBack = false)
                    return false
                }

                if (absDx > touchSlop && absDx > absDy * 1.2f) {
                    // Preserve DrawerLayout left-edge pull on the leftmost bezel of the left pane
                    if (side == PaneSide.LEFT && downRawX < drawerEdgeGuardPx && dx > 0f) {
                        resetState(animateBack = false)
                        return false
                    }
                    isHorizontalSwipe = true
                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                    view.animate().cancel()
                    applyVisualSwipe(view, dx)
                    maybeTriggerSwipe(view, dx)
                    return true
                }
                return false
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                resetState(animateBack = true)
                return false
            }
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        val view = targetView
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (view == null || !isHorizontalSwipe) return
                val pointerIdx = e.findPointerIndex(activePointerId)
                if (pointerIdx < 0) return
                val dx = e.getX(pointerIdx) - downX
                applyVisualSwipe(view, dx)
                maybeTriggerSwipe(view, dx)
            }

            MotionEvent.ACTION_UP -> {
                if (view != null && isHorizontalSwipe && !triggeredInGesture) {
                    val pointerIdx = e.findPointerIndex(activePointerId)
                    val dx = if (pointerIdx >= 0) e.getX(pointerIdx) - downX else 0f
                    if (abs(dx) >= minFlickThresholdPx) {
                        triggerNow(view)
                    }
                }
                rv.parent?.requestDisallowInterceptTouchEvent(false)
                resetState(animateBack = true)
            }

            MotionEvent.ACTION_CANCEL -> {
                rv.parent?.requestDisallowInterceptTouchEvent(false)
                resetState(animateBack = true)
            }
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && !isHorizontalSwipe) {
            resetState(animateBack = true)
        }
    }

    private fun applyVisualSwipe(view: View, dx: Float) {
        val damped = sign(dx) * min(abs(dx) * 0.45f, maxTranslationPx)
        view.translationX = damped
    }

    private fun maybeTriggerSwipe(view: View, dx: Float) {
        if (!triggeredInGesture && abs(dx) >= triggerThresholdPx) {
            triggerNow(view)
        }
    }

    private fun triggerNow(view: View) {
        val pos = targetPosition
        if (pos == RecyclerView.NO_POSITION) return
        triggeredInGesture = true
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        onItemSwiped(pos)
    }

    private fun resetState(animateBack: Boolean) {
        val view = targetView
        if (view != null && view.translationX != 0f) {
            if (animateBack) {
                view.animate()
                    .translationX(0f)
                    .setDuration(140L)
                    .start()
            } else {
                view.animate().cancel()
                view.translationX = 0f
            }
        }
        activePointerId = MotionEvent.INVALID_POINTER_ID
        targetView = null
        targetPosition = RecyclerView.NO_POSITION
        isHorizontalSwipe = false
        triggeredInGesture = false
    }

    private fun dpToPx(context: Context, dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        )
    }
}
