package io.github.shabanshaban.peelreveal

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Parcel
import android.os.Parcelable
import android.provider.Settings
import android.util.AttributeSet
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A peelable "New" film over ordinary XML/View content. Wrap a button, image, text or
 * a whole layout; keep click listeners on the content itself. No content is reparented.
 *
 * Call [bindFeature] with an authenticated account ID and a stable, versioned feature key
 * to remember a completed reveal. An unbound instance is suitable for previews/guests.
 */
class PeelRevealLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val filmBounds = Rect()
    private val outlineBounds = Rect()
    private val childOutline = Outline()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val childAccessibility = mutableMapOf<View, Int>()
    private val initialDescendantFocusability = descendantFocusability
    private var explicitCornerRadius = -1f
    private var coverVisible = true
    private var binding: FeatureBinding? = null
    private val defaultStore: PeelFeatureStore by lazy(LazyThreadSafetyMode.NONE) {
        SharedPreferencesPeelFeatureStore(context)
    }
    private val spring = PeelSpring()
    private val peelSound = PeelSoundPlayer(context)
    private val motionFrame = Choreographer.FrameCallback { advanceMotion(it) }
    private val soundIdleTask = Runnable { peelSound.fadeOut() }
    private var frameScheduled = false
    private var lastFrameTimeNanos = 0L
    private var targetProgress = 0f
    private var isSettling = false
    private var motionSoundAllowed = false
    private var isCompleting = false
    private var isDragging = false
    private var gestureHandedToParent = false
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastDragEventTime = 0L
    private var velocityTracker: VelocityTracker? = null

    private val film: PeelFilmDrawable

    val isCovered: Boolean
        get() = coverVisible

    /** Invoked once after an actual reveal completes, never merely by binding/restoring. */
    var onRevealed: (() -> Unit)? = null

    /** Opt-in UI rustle. Uses system-effect volume and never requests media audio focus. */
    var soundEnabled = false
        set(value) {
            field = value
            updateSoundAvailability()
        }

    /** Maximum effect volume, from 0 to 1; motion velocity controls the level below it. */
    var soundVolume = 0.35f
        set(value) { field = if (value.isFinite()) value.coerceIn(0f, 1f) else 0.35f }

    /** A short looping res/raw effect. Zero restores the bundled default. */
    var soundResource: Int = R.raw.peel_rustle
        set(value) {
            field = if (value != 0) value else R.raw.peel_rustle
            updateSoundAvailability()
        }

    var label: String
        get() = film.label
        set(value) {
            film.label = value
        }

    var labelTypeface: Typeface?
        get() = film.labelTypeface
        set(value) { film.labelTypeface = value }

    var accentColor: Int
        get() = film.accentColor
        set(value) { film.accentColor = value }

    /** Pixels; a negative value follows the single child's round-rect outline. */
    var cornerRadius: Float
        get() = explicitCornerRadius
        set(value) {
            explicitCornerRadius = value
            updateFilmBounds()
        }

    init {
        val values = context.obtainStyledAttributes(attrs, R.styleable.PeelRevealLayout, defStyleAttr, 0)
        val initialLabel: String
        val accent: Int
        try {
            explicitCornerRadius = values.getDimension(R.styleable.PeelRevealLayout_peelCornerRadius, -1f)
            coverVisible = values.getBoolean(R.styleable.PeelRevealLayout_peelCoverVisible, true)
            soundEnabled = values.getBoolean(R.styleable.PeelRevealLayout_peelSoundEnabled, false)
            soundVolume = values.getFloat(R.styleable.PeelRevealLayout_peelSoundVolume, 0.35f)
            soundResource = values.getResourceId(R.styleable.PeelRevealLayout_peelSoundRes, R.raw.peel_rustle)
            initialLabel = values.getString(R.styleable.PeelRevealLayout_peelLabel)
                ?: context.getString(R.string.peel_new_feature_label)
            accent = values.getColor(
                R.styleable.PeelRevealLayout_peelAccentColor,
                resolveAccentColor(context),
            )
        } finally {
            values.recycle()
        }
        film = PeelFilmDrawable(
            density, resources.displayMetrics.scaledDensity,
            Typeface.create("sans-serif-medium", Typeface.NORMAL), accent, initialLabel,
        ).also { it.callback = this }
        applyAccessibilityState()
    }

    /**
     * Bind on every model/account change (also in recycled rows). A new bind cancels
     * any old gesture/animation so it cannot mark a different account/item as seen.
     */
    @JvmOverloads
    fun bindFeature(
        featureKey: String,
        accountKey: String,
        store: PeelFeatureStore = defaultStore,
        isNew: Boolean = true,
    ) {
        require(featureKey.isNotBlank()) { "A stable feature key is required" }
        require(accountKey.isNotBlank()) { "An explicit stable account scope is required" }
        binding = FeatureBinding(featureKey, accountKey, store, isNew)
        setCoverVisible(isNew && !store.isRevealed(accountKey, featureKey))
    }

    /** Forget the old binding when reusing this view for guests or an unrelated item. */
    fun clearFeatureBinding(showCover: Boolean = true) {
        binding = null
        setCoverVisible(showCover)
    }

    /** Presentation only. This never changes the remembered feature or calls [onRevealed]. */
    fun setCoverVisible(visible: Boolean) {
        cancelAnimation()
        resetTouch()
        coverVisible = visible
        spring.snapTo(0f)
        targetProgress = 0f
        film.progress = 0f
        applyAccessibilityState()
        updateSoundAvailability()
        invalidate()
    }

    /** Also used by tap, keyboard and accessibility as an alternative to dragging. */
    fun reveal(animate: Boolean = true) {
        if (!coverVisible || isCompleting) return
        finishGesture(reveal = true, animate = animate)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        updateFilmBounds()
        updateSoundAvailability()
    }

    private fun updateFilmBounds() {
        val child = if (childCount == 1) getChildAt(0) else null
        if (child != null) {
            filmBounds.set(child.left, child.top, child.right, child.bottom)
        } else {
            filmBounds.set(paddingLeft, paddingTop, width - paddingRight, height - paddingBottom)
        }
        var radius = explicitCornerRadius
        childOutline.setEmpty()
        if (child != null) child.outlineProvider?.getOutline(child, childOutline)
        val hasRoundOutline = childOutline.getRect(outlineBounds) && childOutline.radius >= 0f
        if (child != null && hasRoundOutline && !outlineBounds.isEmpty) {
            // MaterialButton can inset its actual background inside the touch bounds.
            filmBounds.set(
                child.left + outlineBounds.left, child.top + outlineBounds.top,
                child.left + outlineBounds.right, child.top + outlineBounds.bottom,
            )
        }
        if (radius < 0f) {
            radius = 12f * density
            if (hasRoundOutline) radius = childOutline.radius
        }
        film.bounds = filmBounds
        film.cornerRadius = radius
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (coverVisible && hasVisibleContent() && !filmBounds.isEmpty) film.draw(canvas)
    }

    override fun verifyDrawable(who: android.graphics.drawable.Drawable): Boolean =
        who === film || super.verifyDrawable(who)

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (!coverVisible) return super.onInterceptTouchEvent(event)
        return isDragging || event.actionMasked == MotionEvent.ACTION_DOWN && hitFilm(event.x, event.y)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!coverVisible) return super.onTouchEvent(event)
        if (!isEnabled || isCompleting) return true
        if (gestureHandedToParent && event.actionMasked != MotionEvent.ACTION_DOWN) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) resetTouch()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!hitFilm(event.x, event.y)) return false
                cancelAnimation()
                resetTouch()
                spring.snapTo(film.progress)
                targetProgress = film.progress
                activePointerId = event.getPointerId(0)
                downX = event.x
                lastX = event.x
                downY = event.y
                lastDragEventTime = event.eventTime
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                isPressed = true
                // Decide the axis ourselves before a horizontal RecyclerView/ViewPager intercepts.
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val index = event.findPointerIndex(activePointerId)
                if (index < 0) {
                    finishGesture(reveal = false, withSound = false)
                    return true
                }
                val x = event.getX(index)
                val dx = x - downX
                val dy = event.getY(index) - downY
                val isVerticalScroll = abs(dy) > touchSlop && abs(dy) > abs(dx)
                val isOppositeSwipe = dx > touchSlop && film.progress == 0f
                if (!isDragging && (isVerticalScroll || isOppositeSwipe)) {
                    finishGesture(reveal = false, withSound = false)
                    gestureHandedToParent = true
                    return true
                }
                if (!isDragging && abs(dx) > touchSlop && abs(dx) > abs(dy) && (dx < 0f || film.progress > 0f)) {
                    isDragging = true
                    isPressed = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                    // Consume only motion beyond slop; the film stays under the finger.
                    lastX = downX + if (dx < 0f) -touchSlop else touchSlop
                }
                if (isDragging && filmBounds.width() > 0) {
                    val seconds = ((event.eventTime - lastDragEventTime).coerceIn(1L, 50L)) / 1000f
                    targetProgress = (targetProgress - (x - lastX) / (2f * filmBounds.width())).coerceIn(0f, 1f)
                    lastX = x
                    lastDragEventTime = event.eventTime
                    motionSoundAllowed = true
                    if (animationsEnabled()) {
                        requestMotionFrame()
                    } else {
                        val distance = abs(targetProgress - film.progress)
                        spring.snapTo(targetProgress)
                        film.progress = targetProgress
                        updateMotionSound(distance / seconds, seconds)
                        removeCallbacks(soundIdleTask)
                        postDelayed(soundIdleTask, 80L)
                    }
                    if (targetProgress >= AUTO_REVEAL_THRESHOLD) finishGesture(reveal = true)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                velocityTracker?.addMovement(event)
                if (event.getPointerId(event.actionIndex) == activePointerId) {
                    val nextIndex = if (event.actionIndex == 0) 1 else 0
                    activePointerId = event.getPointerId(nextIndex)
                    downX = event.getX(nextIndex)
                    lastX = downX
                    downY = event.getY(nextIndex)
                    lastDragEventTime = event.eventTime
                }
            }
            MotionEvent.ACTION_UP -> {
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val velocity = velocityTracker?.getXVelocity(activePointerId) ?: 0f
                val isTap = !isDragging && abs(event.x - downX) <= touchSlop && abs(event.y - downY) <= touchSlop
                if (isTap) {
                    resetTouch()
                    performClick()
                } else {
                    val isFling = targetProgress >= MIN_FLING_PROGRESS && velocity < -900f * density
                    finishGesture(reveal = targetProgress >= RELEASE_THRESHOLD || isFling)
                }
            }
            MotionEvent.ACTION_CANCEL -> finishGesture(reveal = false, withSound = false)
        }
        return true
    }

    private fun hitFilm(x: Float, y: Float): Boolean {
        if (filmBounds.isEmpty || !hasVisibleContent()) return false
        // Keep the visual tab small while using the wrapper's available 48dp touch area.
        val extraX = max(0f, (48f * density - filmBounds.width()) / 2f)
        val extraY = max(0f, (48f * density - filmBounds.height()) / 2f)
        return x >= filmBounds.left - extraX && x <= filmBounds.right + extraX &&
            y >= filmBounds.top - extraY && y <= filmBounds.bottom + extraY
    }

    override fun performClick(): Boolean {
        if (!coverVisible) return super.performClick()
        if (!isEnabled) return false
        reveal()
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED)
        return true
    }

    private fun finishGesture(reveal: Boolean, animate: Boolean = true, withSound: Boolean = true) {
        cancelAnimation(stopSound = false)
        resetTouch()
        motionSoundAllowed = withSound
        if (!withSound) peelSound.stop()
        if (!coverVisible) return
        val target = if (reveal) 1f else 0f
        targetProgress = target
        if (!animate || !animationsEnabled() || !isAttachedToWindow) {
            spring.snapTo(target)
            film.progress = target
            peelSound.stop()
            if (reveal) completeReveal()
            return
        }
        if (spring.isAtRest(target, 0.0005f)) {
            spring.snapTo(target)
            film.progress = target
            peelSound.fadeOut()
            if (reveal) completeReveal()
            return
        }
        isCompleting = reveal
        isSettling = true
        requestMotionFrame()
    }

    private fun requestMotionFrame() {
        if (frameScheduled) return
        frameScheduled = true
        Choreographer.getInstance().postFrameCallback(motionFrame)
    }

    private fun advanceMotion(frameTimeNanos: Long) {
        frameScheduled = false
        if (!coverVisible || (!isDragging && !isSettling)) return
        val seconds = if (lastFrameTimeNanos == 0L) 1f / 60f else
            ((frameTimeNanos - lastFrameTimeNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameTimeNanos = frameTimeNanos
        // Follow promptly under the finger; retain velocity in the softer release/return spring.
        spring.advance(targetProgress, seconds, if (isDragging) 42f else 24f)
        film.progress = spring.position
        updateMotionSound(abs(spring.velocity), seconds)
        val tolerance = min(0.001f, 0.25f / filmBounds.width().coerceAtLeast(1))
        if (spring.isAtRest(targetProgress, tolerance)) {
            val reveal = isCompleting
            spring.snapTo(targetProgress)
            film.progress = targetProgress
            isSettling = false
            isCompleting = false
            lastFrameTimeNanos = 0L
            peelSound.fadeOut()
            if (reveal) completeReveal()
        } else {
            requestMotionFrame()
        }
    }

    private fun updateMotionSound(speed: Float, seconds: Float) {
        if (motionSoundAllowed && soundEnabled && isSoundEffectsEnabled) {
            peelSound.motion(speed * 2f * filmBounds.width() / density, soundVolume, seconds)
        } else {
            peelSound.stop()
        }
    }

    private fun updateSoundAvailability() {
        peelSound.setActive(
            soundEnabled && isSoundEffectsEnabled && coverVisible &&
                isAttachedToWindow && isShown && hasVisibleContent(),
            soundResource,
        )
    }

    private fun completeReveal() {
        if (!coverVisible) return
        val wasAccessibilityFocused = isAccessibilityFocused
        val wasKeyboardFocused = isFocused
        coverVisible = false
        spring.snapTo(1f)
        film.progress = 1f
        peelSound.stop()
        updateSoundAvailability()
        binding?.let { it.store.markRevealed(it.accountKey, it.featureKey) }
        applyAccessibilityState()
        invalidate()
        performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.VIRTUAL_KEY,
        )
        val child = getChildAt(0)
        if (wasAccessibilityFocused) {
            performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS, null)
            child?.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
        if (wasKeyboardFocused) child?.requestFocus()
        announceForAccessibility(context.getString(R.string.peel_new_feature_revealed))
        onRevealed?.invoke()
    }

    private fun applyAccessibilityState() {
        isClickable = coverVisible
        isFocusable = coverVisible
        importantForAccessibility = if (coverVisible) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO
        descendantFocusability = if (coverVisible) FOCUS_BLOCK_DESCENDANTS else initialDescendantFocusability
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (coverVisible) {
                childAccessibility.putIfAbsent(child, child.importantForAccessibility)
                child.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            } else {
                childAccessibility.remove(child)?.let { original ->
                    if (child.importantForAccessibility == IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) {
                        child.importantForAccessibility = original
                    }
                }
            }
        }
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        if (coverVisible) applyAccessibilityState()
    }

    override fun onViewRemoved(child: View) {
        childAccessibility.remove(child)?.let { original ->
            if (child.importantForAccessibility == IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) {
                child.importantForAccessibility = original
            }
        }
        super.onViewRemoved(child)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (coverVisible) {
            info.className = "android.widget.Button"
            info.contentDescription = context.getString(R.string.peel_new_feature_hint)
            info.isVisibleToUser = hasVisibleContent() && info.isVisibleToUser
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(
                AccessibilityNodeInfo.ACTION_CLICK, context.getString(R.string.peel_new_feature_action),
            ))
        }
    }

    private fun hasVisibleContent(): Boolean {
        for (index in 0 until childCount) {
            if (getChildAt(index).visibility == VISIBLE) return true
        }
        return false
    }

    private fun animationsEnabled(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        ValueAnimator.areAnimatorsEnabled()
    } else {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }

    private fun cancelAnimation(stopSound: Boolean = true) {
        if (frameScheduled) Choreographer.getInstance().removeFrameCallback(motionFrame)
        frameScheduled = false
        lastFrameTimeNanos = 0L
        isSettling = false
        isCompleting = false
        if (stopSound) peelSound.stop()
    }

    private fun resetTouch() {
        removeCallbacks(soundIdleTask)
        isDragging = false
        gestureHandedToParent = false
        isPressed = false
        activePointerId = MotionEvent.INVALID_POINTER_ID
        velocityTracker?.recycle()
        velocityTracker = null
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateSoundAvailability()
    }

    override fun onDetachedFromWindow() {
        cancelAnimation()
        resetTouch()
        if (coverVisible) film.progress = 0f
        spring.snapTo(film.progress)
        peelSound.setActive(false)
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (!isVisible) {
            cancelAnimation()
            resetTouch()
            if (coverVisible) film.progress = 0f
            spring.snapTo(film.progress)
        }
        updateSoundAvailability()
    }

    override fun onSaveInstanceState(): Parcelable = SavedState(super.onSaveInstanceState()).apply {
        covered = coverVisible
        wasBound = binding != null
    }

    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state !is SavedState) {
            super.onRestoreInstanceState(state)
            return
        }
        super.onRestoreInstanceState(state.superState)
        val feature = binding
        // Bound state comes from the current account, never the previous account's view state.
        when {
            feature != null -> setCoverVisible(
                feature.isNew && !feature.store.isRevealed(feature.accountKey, feature.featureKey),
            )
            !state.wasBound -> setCoverVisible(state.covered)
            else -> setCoverVisible(true)
        }
    }

    private data class FeatureBinding(
        val featureKey: String,
        val accountKey: String,
        val store: PeelFeatureStore,
        val isNew: Boolean,
    )

    internal class SavedState : BaseSavedState {
        var covered = true
        var wasBound = false

        constructor(superState: Parcelable?) : super(superState)
        private constructor(source: Parcel) : super(source) {
            covered = source.readInt() != 0
            wasBound = source.readInt() != 0
        }

        override fun writeToParcel(out: Parcel, flags: Int) {
            super.writeToParcel(out, flags)
            out.writeInt(if (covered) 1 else 0)
            out.writeInt(if (wasBound) 1 else 0)
        }

        companion object {
            @JvmField
            val CREATOR: Parcelable.Creator<SavedState> = object : Parcelable.Creator<SavedState> {
                override fun createFromParcel(source: Parcel) = SavedState(source)
                override fun newArray(size: Int): Array<SavedState?> = arrayOfNulls(size)
            }
        }
    }

    private companion object {
        fun resolveAccentColor(context: Context): Int {
            val colors = context.obtainStyledAttributes(intArrayOf(android.R.attr.colorAccent))
            return try { colors.getColor(0, 0xFFF7AD00.toInt()) } finally { colors.recycle() }
        }

        // Progress models a film folded in half: dragging 85% of the width gives 0.425.
        const val RELEASE_THRESHOLD = 0.425f
        const val AUTO_REVEAL_THRESHOLD = 0.875f
        const val MIN_FLING_PROGRESS = 0.08f
    }
}
