package org.fcitx.fcitx5.android.input.keyboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import org.fcitx.fcitx5.android.R
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * 頂層左右手「由下而上伸出」誇張拍擊動畫（支援 Fold 8 內外螢幕自適應）
 */
class TamamaHandOverlayView(context: Context) : FrameLayout(context) {

    private val leftPool = List(3) { createHandView(R.drawable.tamama_hand_left) }
    private val rightPool = List(3) { createHandView(R.drawable.tamama_hand_right) }
    private var leftIdx = 0
    private var rightIdx = 0

    private var handSizePx = (125 * context.resources.displayMetrics.density).roundToInt()
    private val reachInterpolator = OvershootInterpolator(2.3f)
    private val retractInterpolator = AccelerateInterpolator(1.3f)

    init {
        isClickable = false
        isFocusable = false
        clipChildren = false
        clipToPadding = false
        (leftPool + rightPool).forEach {
            addView(it, LayoutParams(handSizePx, handSizePx))
        }
    }

    private fun createHandView(resId: Int): ImageView = ImageView(context).apply {
        setImageResource(resId)
        scaleType = ImageView.ScaleType.FIT_CENTER
        alpha = 0f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            // 加大至鍵盤高度約 50%，Fold 8 內外螢幕都夠搶眼
            val target = (h * 0.50f).roundToInt().coerceIn(
                (105 * resources.displayMetrics.density).roundToInt(),
                (185 * resources.displayMetrics.density).roundToInt()
            )
            if (target != handSizePx) {
                handSizePx = target
                (leftPool + rightPool).forEach { view ->
                    view.layoutParams = (view.layoutParams as LayoutParams).apply {
                        width = handSizePx
                        height = handSizePx
                    }
                }
            }
        }
    }

    fun onKeyTap(ev: MotionEvent) {
        if (width == 0 || height == 0) return
        val isLeft = ev.x < width / 2f
        val hand = if (isLeft) {
            leftPool[leftIdx++ % leftPool.size]
        } else {
            rightPool[rightIdx++ % rightPool.size]
        }

        hand.animate().cancel()

        // 起點設喺鍵盤底邊外（由下而上伸出）
        val anchorX = if (isLeft) width * 0.20f else width * 0.80f
        val targetX = (ev.x - handSizePx * 0.50f).coerceIn(
            -handSizePx * 0.15f,
            width - handSizePx * 0.85f
        )
        val targetY = (ev.y - handSizePx * 0.34f).coerceIn(
            -handSizePx * 0.10f,
            height - handSizePx * 0.65f
        )
        val startX = (anchorX - handSizePx * 0.50f + (targetX - (anchorX - handSizePx * 0.50f)) * 0.45f)
        val startY = height.toFloat() - handSizePx * 0.10f

        // 根據由底邊伸向按鍵嘅方向計算自然傾角
        val dx = ev.x - anchorX
        val dy = (height - ev.y).coerceAtLeast(40f)
        val angle = (Math.toDegrees(atan2(dx.toDouble(), dy.toDouble())).toFloat() * 0.55f)
            .coerceIn(-26f, 26f) + (Random.nextFloat() * 6f - 3f)

        hand.pivotX = handSizePx * 0.5f
        hand.pivotY = handSizePx * 0.85f
        hand.x = startX
        hand.y = startY
        hand.rotation = angle
        hand.alpha = 0.98f
        hand.scaleX = 0.82f
        hand.scaleY = 0.82f

        hand.animate()
            .x(targetX)
            .y(targetY)
            .scaleX(1.14f)
            .scaleY(1.14f)
            .setDuration(115L)
            .setInterpolator(reachInterpolator)
            .withEndAction {
                hand.animate()
                    .x(startX)
                    .y(startY + handSizePx * 0.18f)
                    .scaleX(0.88f)
                    .scaleY(0.88f)
                    .alpha(0f)
                    .setStartDelay(75L)
                    .setDuration(195L)
                    .setInterpolator(retractInterpolator)
                    .start()
            }
            .start()
    }
}

/**
 * 背景層：毛玻璃星空底圖 ＋ 特大探頭 Tamama（會跟左右手方向擺頭同彈跳）
 */
class TamamaPeekBackdropView(context: Context) : FrameLayout(context) {

    private val bgView = ImageView(context).apply {
        setImageResource(R.drawable.tamama_bg)
        scaleType = ImageView.ScaleType.CENTER_CROP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(RenderEffect.createBlurEffect(14f, 14f, Shader.TileMode.CLAMP))
        }
    }

    private val tintScrim = View(context).apply {
        setBackgroundColor(0x360C1226)
    }

    private val peekFace = ImageView(context).apply {
        setImageResource(R.drawable.tamama_peek_face)
        scaleType = ImageView.ScaleType.FIT_CENTER
        alpha = 0.96f
    }

    private var faceSizePx = (240 * context.resources.displayMetrics.density).roundToInt()
    private val bounceInterpolator = OvershootInterpolator(2.2f)
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable {
        peekFace.animate()
            .translationY(faceSizePx * 0.42f)
            .rotation(0f)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(380L)
            .start()
    }

    init {
        isClickable = false
        isFocusable = false
        addView(bgView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(tintScrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(
            peekFace,
            LayoutParams(faceSizePx, faceSizePx).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
        )
        peekFace.translationY = faceSizePx * 0.42f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            // 特大頭像：佔鍵盤高度 88%
            val target = (h * 0.88f).roundToInt().coerceIn(
                (200 * resources.displayMetrics.density).roundToInt(),
                (360 * resources.displayMetrics.density).roundToInt()
            )
            if (target != faceSizePx) {
                faceSizePx = target
                peekFace.layoutParams = (peekFace.layoutParams as LayoutParams).apply {
                    width = faceSizePx
                    height = faceSizePx
                }
                peekFace.pivotX = faceSizePx * 0.5f
                peekFace.pivotY = faceSizePx * 0.9f
                peekFace.translationY = faceSizePx * 0.42f
            }
        }
    }

    fun onKeyTap(isLeft: Boolean = true) {
        hideHandler.removeCallbacks(hideRunnable)
        peekFace.animate().cancel()

        // 輕微擠壓回彈 + 跟隨左右半邊擺頭
        peekFace.scaleX = 1.07f
        peekFace.scaleY = 0.93f
        peekFace.animate()
            .translationY(-faceSizePx * 0.02f)
            .rotation(if (isLeft) -7.5f else 7.5f)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(135L)
            .setInterpolator(bounceInterpolator)
            .start()

        hideHandler.postDelayed(hideRunnable, 1500L)
    }

    override fun onDetachedFromWindow() {
        hideHandler.removeCallbacks(hideRunnable)
        super.onDetachedFromWindow()
    }
}

/**
 * iOS Liquid Glass 液態玻璃按鍵樣式工具
 */
object TamamaLiquidGlassStyler {

    private const val TAG_APPLIED = 0x7A1A0001

    fun styleContainer(root: View) {
        val density = root.resources.displayMetrics.density
        applyRecursive(root, density)
    }

    private fun applyRecursive(view: View, density: Float) {
        if (isKeyView(view)) {
            if (view.getTag(TAG_APPLIED) != true) {
                view.background = createGlassKeyDrawable(density)
                view.setTag(TAG_APPLIED, true)
            }
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursive(view.getChildAt(i), density)
            }
        }
    }

    private fun isKeyView(view: View): Boolean {
        var cls: Class<*>? = view.javaClass
        while (cls != null && cls != View::class.java) {
            if (cls.simpleName.contains("KeyView")) return true
            cls = cls.superclass
        }
        return false
    }

    private fun createGlassKeyDrawable(density: Float): InsetDrawable {
        val radius = 11f * density
        val strokePx = (1.15f * density).roundToInt().coerceAtLeast(1)

        val glassBase = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x42FFFFFF, 0x1AFFFFFF)
        ).apply {
            cornerRadius = radius
            setStroke(strokePx, 0x78FFFFFF)
        }

        val rippleMask = GradientDrawable().apply {
            cornerRadius = radius
            setColor(Color.WHITE)
        }

        val ripple = RippleDrawable(
            ColorStateList.valueOf(0x82FFFFFF.toInt()),
            glassBase,
            rippleMask
        )

        val insetH = (2.5f * density).roundToInt()
        val insetV = (3.5f * density).roundToInt()
        return InsetDrawable(ripple, insetH, insetV, insetH, insetV)
    }
}
