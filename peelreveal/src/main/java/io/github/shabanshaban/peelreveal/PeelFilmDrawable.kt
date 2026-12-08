package io.github.shabanshaban.peelreveal

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Draws only the film. The wrapped content is never copied, blurred or replaced. */
internal class PeelFilmDrawable(
    private val density: Float,
    private val scaledDensity: Float,
    typeface: Typeface?,
    accent: Int,
    text: String,
) : Drawable() {

    var progress = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidateSelf()
        }

    var cornerRadius = 0f
        set(value) {
            if (field == value) return
            field = value.coerceAtLeast(0f)
            rebuildGeometry()
        }

    var label = text
        set(value) {
            field = value
            rebuildGeometry()
        }

    var accentColor = accent
        set(value) {
            field = value
            rebuildGeometry()
        }

    private var drawableAlpha = 255
    private var filmWidth = 0f
    private var filmHeight = 0f
    private var radius = 0f
    private var tabWidth = 0f
    private var tabHeight = 0f
    private var displayLabel = ""
    private var labelWidth = 0f
    private var labelHeight = 0f
    private var showSparkle = false

    private val filmPath = Path()
    private val flapPath = Path()
    private val sparklePath = Path()
    private val flapRect = RectF()
    private val shadowRect = RectF()
    private val labelRect = RectF()
    private val flapRadii = FloatArray(8)
    private val flapMatrix = Matrix()
    private val creaseMatrix = Matrix()

    private val filmPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flapPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val creasePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(34, 15, 23, 42)
    }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(205, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val tabPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tabBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = Color.argb(210, 208, 192, 163)
    }
    private val gripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(174, 151, 110)
        strokeWidth = dp(1.5f)
        strokeCap = Paint.Cap.ROUND
    }
    private val labelBackgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        color = Color.rgb(26, 26, 26)
        textSize = 14f * scaledDensity
    }
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
        strokeJoin = Paint.Join.ROUND
    }
    private val paints = listOf(
        filmPaint, flapPaint, creasePaint, shadowPaint, edgePaint,
        tabPaint, tabBorderPaint, gripPaint, labelBackgroundPaint, textPaint, sparklePaint,
    )

    var labelTypeface: Typeface?
        get() = textPaint.typeface
        set(value) {
            textPaint.typeface = value
            rebuildGeometry()
        }

    init {
        flapPaint.shader = LinearGradient(
            0f, 0f, 1f, 0f,
            intArrayOf(0xB8FFFFFF.toInt(), 0x80F1F5F9.toInt(), 0xEEFFFFFF.toInt()),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP,
        )
        creasePaint.shader = LinearGradient(
            0f, 0f, 1f, 0f,
            intArrayOf(Color.TRANSPARENT, 0xF5FFFFFF.toInt(), 0x405A7B9C),
            floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP,
        )
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        filmWidth = bounds.width().toFloat()
        filmHeight = bounds.height().toFloat()
        rebuildGeometry()
    }

    private fun rebuildGeometry() {
        if (filmWidth <= 0f || filmHeight <= 0f) return
        radius = min(cornerRadius, min(filmWidth, filmHeight) / 2f)
        tabWidth = min(dp(18f), filmWidth * 0.25f)
        tabHeight = min(dp(26f), filmHeight * 0.72f)
        filmPath.reset()
        filmPath.addRoundRect(0f, 0f, filmWidth, filmHeight, radius, radius, Path.Direction.CW)

        val warmWhite = blendColors(Color.WHITE, accentColor, 0.08f)
        filmPaint.shader = LinearGradient(
            0f, 0f, filmWidth, filmHeight,
            intArrayOf(
                withAlpha(warmWhite, 100),
                withAlpha(Color.WHITE, 175),
                withAlpha(warmWhite, 75),
                withAlpha(Color.WHITE, 145),
                withAlpha(warmWhite, 80),
            ),
            floatArrayOf(0f, 0.26f, 0.44f, 0.72f, 1f), Shader.TileMode.CLAMP,
        )
        tabPaint.shader = LinearGradient(
            0f, 0f, 0f, tabHeight,
            Color.WHITE, blendColors(Color.WHITE, accentColor, 0.12f),
            Shader.TileMode.CLAMP,
        )
        labelBackgroundPaint.color = withAlpha(warmWhite, 242)
        sparklePaint.color = blendColors(accentColor, Color.BLACK, 0.22f)

        // Tiny icon targets get a sparkle instead of illegibly shrinking the word "New".
        val availableWidth = (filmWidth - tabWidth - dp(20f)).coerceAtLeast(0f)
        textPaint.textSize = 14f * scaledDensity
        val naturalWidth = textPaint.measureText(label)
        displayLabel = if (availableWidth >= naturalWidth && filmHeight >= dp(24f)) label else ""
        labelWidth = textPaint.measureText(displayLabel)
        showSparkle = displayLabel.isEmpty() || availableWidth >= labelWidth + dp(22f)
        val decorationWidth = if (showSparkle) dp(16f) else 0f
        val gap = if (showSparkle && displayLabel.isNotEmpty()) dp(6f) else 0f
        val contentWidth = labelWidth + decorationWidth + gap
        labelHeight = min(filmHeight - dp(4f), maxOf(dp(24f), textPaint.fontSpacing + dp(6f)))
        val plaqueWidth = min(filmWidth - dp(4f), contentWidth + dp(14f)).coerceAtLeast(0f)
        val centerX = (filmWidth - tabWidth * 0.45f) / 2f
        labelRect.set(
            (centerX - plaqueWidth / 2f).coerceAtLeast(dp(2f)),
            (filmHeight - labelHeight) / 2f,
            (centerX + plaqueWidth / 2f).coerceAtMost(filmWidth - dp(2f)),
            (filmHeight + labelHeight) / 2f,
        )
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        if (filmWidth <= 0f || filmHeight <= 0f || progress >= 1f) return
        val fade = ((progress - 0.82f) / 0.18f).coerceIn(0f, 1f)
        val opacity = (1f - fade * fade * (3f - 2f * fade)) * drawableAlpha
        if (opacity <= 0f) return
        val outerSave = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        val layer = canvas.saveLayerAlpha(0f, -dp(6f), filmWidth, filmHeight + dp(8f), opacity.toInt())
        val foldX = filmWidth * (1f - progress)
        val flapLeft = filmWidth * (1f - 2f * progress)
        val flapWidth = foldX - flapLeft
        val lift = sin(progress * PI).toFloat()
        shadowPaint.alpha = (22f + 24f * lift).toInt()

        val adheredSave = canvas.save()
        canvas.clipPath(filmPath)
        canvas.clipRect(0f, 0f, foldX, filmHeight)
        canvas.drawPath(filmPath, filmPaint)
        canvas.drawPath(filmPath, edgePaint)
        drawLabel(canvas)
        canvas.restoreToCount(adheredSave)

        if (flapWidth > dp(1f)) {
            val curl = lift * min(dp(8f), filmHeight * 0.08f)
            flapRect.set(flapLeft, -curl, foldX, filmHeight + curl)
            val leftRadius = min(radius, flapWidth / 2f)
            val creaseRadius = min(dp(4f), flapWidth / 2f)
            flapRadii[0] = leftRadius
            flapRadii[1] = leftRadius
            flapRadii[2] = creaseRadius
            flapRadii[3] = creaseRadius
            flapRadii[4] = creaseRadius
            flapRadii[5] = creaseRadius
            flapRadii[6] = leftRadius
            flapRadii[7] = leftRadius
            flapPath.reset()
            flapPath.addRoundRect(flapRect, flapRadii, Path.Direction.CW)
            shadowRect.set(flapRect)
            shadowRect.offset(-dp(2f) - curl * 0.3f, dp(2f) + curl * 0.65f)
            canvas.drawRoundRect(shadowRect, leftRadius, leftRadius, shadowPaint)
            flapMatrix.setScale(flapWidth, 1f)
            flapMatrix.postTranslate(flapLeft, 0f)
            flapPaint.shader?.setLocalMatrix(flapMatrix)
            val flapSave = canvas.save()
            canvas.clipPath(flapPath)
            canvas.drawRect(flapRect, flapPaint)
            val creaseWidth = min(dp(6f) + curl, flapWidth)
            creaseMatrix.setScale(creaseWidth, 1f)
            creaseMatrix.postTranslate(foldX - creaseWidth, 0f)
            creasePaint.shader?.setLocalMatrix(creaseMatrix)
            canvas.drawRect(foldX - creaseWidth, flapRect.top, foldX, flapRect.bottom, creasePaint)
            canvas.restoreToCount(flapSave)
            canvas.drawPath(flapPath, edgePaint)
        }
        drawPullTab(canvas, flapLeft)
        canvas.restoreToCount(layer)
        canvas.restoreToCount(outerSave)
    }

    private fun drawLabel(canvas: Canvas) {
        if (labelRect.width() <= 0f || labelRect.height() <= 0f) return
        canvas.drawRoundRect(labelRect, dp(8f), dp(8f), labelBackgroundPaint)
        val sparkleWidth = if (showSparkle) dp(16f) else 0f
        val gap = if (showSparkle && displayLabel.isNotEmpty()) dp(6f) else 0f
        val start = labelRect.centerX() - (labelWidth + sparkleWidth + gap) / 2f
        if (displayLabel.isNotEmpty()) {
            val baseline = labelRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
            canvas.drawText(displayLabel, start, baseline, textPaint)
        }
        if (showSparkle) {
            val x = start + labelWidth + gap + sparkleWidth / 2f
            val y = labelRect.centerY()
            val size = min(dp(7f), labelRect.height() / 3f)
            sparklePath.reset()
            sparklePath.moveTo(x, y - size)
            sparklePath.quadTo(x + size * 0.2f, y - size * 0.2f, x + size, y)
            sparklePath.quadTo(x + size * 0.2f, y + size * 0.2f, x, y + size)
            sparklePath.quadTo(x - size * 0.2f, y + size * 0.2f, x - size, y)
            sparklePath.quadTo(x - size * 0.2f, y - size * 0.2f, x, y - size)
            sparklePath.close()
            canvas.drawPath(sparklePath, sparklePaint)
        }
    }

    private fun drawPullTab(canvas: Canvas, tipX: Float) {
        val tabSave = canvas.save()
        canvas.translate(tipX - tabWidth - dp(3f), (filmHeight - tabHeight) / 2f)
        canvas.drawRoundRect(0f, dp(2f), tabWidth, tabHeight + dp(2f), dp(5f), dp(5f), shadowPaint)
        canvas.drawRoundRect(0f, 0f, tabWidth, tabHeight, dp(5f), dp(5f), tabPaint)
        canvas.drawRoundRect(0f, 0f, tabWidth, tabHeight, dp(5f), dp(5f), tabBorderPaint)
        val grooveLeft = tabWidth * 0.3f
        val grooveRight = tabWidth * 0.7f
        for (index in 1..3) {
            val y = tabHeight * index / 4f
            canvas.drawLine(grooveLeft, y, grooveRight, y, gripPaint)
        }
        canvas.restoreToCount(tabSave)
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun getAlpha(): Int = drawableAlpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paints.forEach { it.colorFilter = colorFilter }
        invalidateSelf()
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun dp(value: Float): Float = value * density

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    private fun blendColors(first: Int, second: Int, ratio: Float): Int {
        val inverse = 1f - ratio
        return Color.argb(
            (Color.alpha(first) * inverse + Color.alpha(second) * ratio).toInt(),
            (Color.red(first) * inverse + Color.red(second) * ratio).toInt(),
            (Color.green(first) * inverse + Color.green(second) * ratio).toInt(),
            (Color.blue(first) * inverse + Color.blue(second) * ratio).toInt(),
        )
    }
}
