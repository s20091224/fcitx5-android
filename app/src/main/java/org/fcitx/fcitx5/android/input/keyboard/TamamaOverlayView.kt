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
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.fcitx.fcitx5.android.R
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * 頂層長手臂左右手：真正由鍵盤最底邊向上伸出撳掣，再縮回底邊
 */
class TamamaHandOverlayView(context: Context) : FrameLayout(context) {

    private val leftPool = List(3) { createHandView(R.drawable.tamama_hand_left) }
    private val rightPool = List(3) { createHandView(R.drawable.tamama_hand_right) }
    private var leftIdx = 0
    private var rightIdx = 0

    private var handHeightPx = (280 * context.resources.displayMetrics.density).roundToInt()
    private var handWidthPx = (handHeightPx * 2f / 3f).roundToInt()
    private val reachInterpolator = DecelerateInterpolator(1.7f)
    private val retractInterpolator = AccelerateInterpolator(1.4f)

    init {
        isClickable = false
        isFocusable = false
        clipChildren = true
        clipToPadding = true
        (leftPool + rightPool).forEach {
            addView(it, LayoutParams(handWidthPx, handHeightPx))
        }
    }

    private fun createHandView(resId: Int): ImageView = ImageView(context).apply {
        setImageResource(resId)
        scaleType = ImageView.ScaleType.FIT_XY
        alpha = 0f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            // 手臂總長度比鍵盤高少少（1.18x），就算伸去最頂一排都依然連住鍵盤底邊唔會斷臂
            val targetH = (h * 1.18f).roundToInt()
            val targetW = (targetH * 2f / 3f).roundToInt()
            if (targetH != handHeightPx) {
                handHeightPx = targetH
                handWidthPx = targetW
                (leftPool + rightPool).forEach { view ->
                    view.layoutParams = (view.layoutParams as LayoutParams).apply {
                        width = handWidthPx
                        height = handHeightPx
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

        // 食指尖約喺圖片頂部 20% 位置，精準對齊手指撳落嘅按鍵
        val targetX = (ev.x - handWidthPx * 0.50f).coerceIn(
            -handWidthPx * 0.25f,
            width - handWidthPx * 0.75f
        )
        val targetY = ev.y - handHeightPx * 0.20f

        // 起始位置完全喺鍵盤底邊之下，由下而上伸出
        val anchorX = if (isLeft) width * 0.25f else width * 0.75f
        val startX = targetX + (anchorX - ev.x) * 0.25f
        val startY = height.toFloat()

        val dx = ev.x - anchorX
        val dy = (height - ev.y).coerceAtLeast(60f)
        val angle = (Math.toDegrees(atan2(dx.toDouble(), dy.toDouble())).toFloat() * 0.35f)
            .coerceIn(-18f, 18f)

        hand.pivotX = handWidthPx * 0.5f
        hand.pivotY = handHeightPx.toFloat()
        hand.x = startX
        hand.y = startY
        hand.rotation = angle
        hand.alpha = 0.96f
        hand.scaleX = 0.95f
        hand.scaleY = 0.95f

        hand.animate()
            .x(targetX)
            .y(targetY)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(85L)
            .setInterpolator(reachInterpolator)
            .withEndAction {
                hand.animate()
                    .x(startX)
                    .y(startY)
                    .alpha(0f)
                    .setStartDelay(65L)
                    .setDuration(175L)
                    .setInterpolator(retractInterpolator)
                    .start()
            }
            .start()
    }
}

/**
 * 背景層：柔和毛玻璃星空底圖 ＋ 特大特寫探頭 Tamama
 */
class TamamaPeekBackdropView(context: Context) : FrameLayout(context) {

    private val bgView = ImageView(context).apply {
        setImageResource(R.drawable.tamama_bg)
        scaleType = ImageView.ScaleType.CENTER_CROP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(RenderEffect.createBlurEffect(16f, 16f, Shader.TileMode.CLAMP))
        }
    }

    private val tintScrim = View(context).apply {
        setBackgroundColor(Color.argb(58, 12, 18, 38))
    }

    private val peekFace = ImageView(context).apply {
        setImageResource(R.drawable.tamama_peek_face)
        scaleType = ImageView.ScaleType.FIT_CENTER
        alpha = 0.97f
    }

    private var faceHeightPx = (240 * context.resources.displayMetrics.density).roundToInt()
    private var faceWidthPx = (faceHeightPx * 4f / 3f).roundToInt()
    private val bounceInterpolator = OvershootInterpolator(1.8f)
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable {
        peekFace.animate()
            .translationY(faceHeightPx * 0.50f)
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
            LayoutParams(faceWidthPx, faceHeightPx).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
        )
        peekFace.translationY = faceHeightPx * 0.50f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            // 特大比例：佔鍵盤高度 92%，平時露帽同額頭，打字成個大頭探出嚟
            val targetH = (h * 0.92f).roundToInt()
            val targetW = (targetH * 4f / 3f).roundToInt().coerceAtMost((w * 0.85f).roundToInt())
            if (targetH != faceHeightPx || targetW != faceWidthPx) {
                faceHeightPx = targetH
                faceWidthPx = targetW
                peekFace.layoutParams = (peekFace.layoutParams as LayoutParams).apply {
                    width = faceWidthPx
                    height = faceHeightPx
                }
                peekFace.pivotX = faceWidthPx * 0.5f
                peekFace.pivotY = faceHeightPx.toFloat()
                peekFace.translationY = faceHeightPx * 0.50f
            }
        }
    }

    fun onKeyTap(isLeft: Boolean = true) {
        hideHandler.removeCallbacks(hideRunnable)
        peekFace.animate().cancel()

        peekFace.scaleX = 1.05f
        peekFace.scaleY = 0.95f
        peekFace.animate()
            .translationY(faceHeightPx * 0.04f)
            .rotation(if (isLeft) -6.5f else 6.5f)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(130L)
            .setInterpolator(bounceInterpolator)
            .start()

        hideHandler.postDelayed(hideRunnable, 1400L)
    }

    override fun onDetachedFromWindow() {
        hideHandler.removeCallbacks(hideRunnable)
        super.onDetachedFromWindow()
    }
}

/**
 * iOS Liquid Glass 液態玻璃鍵帽 ＋ 速成字根顯示工具
 */
object TamamaLiquidGlassStyler {

    private const val TAG_GLASS = 0x7A1A0001
    private const val TAG_ORIG_LETTER = 0x7A1A0002

    private val CANGJIE_MAP = mapOf(
        "q" to "手", "w" to "田", "e" to "水", "r" to "口", "t" to "廿",
        "y" to "卜", "u" to "山", "i" to "戈", "o" to "人", "p" to "心",
        "a" to "日", "s" to "尸", "d" to "木", "f" to "火", "g" to "土",
        "h" to "竹", "j" to "十", "k" to "大", "l" to "中",
        "z" to "重", "x" to "難", "c" to "金", "v" to "女", "b" to "月",
        "n" to "弓", "m" to "一"
    )

    fun styleContainer(root: View, showCangjie: Boolean) {
        val density = root.resources.displayMetrics.density
        applyRecursive(root, density, showCangjie)
    }

    private fun applyRecursive(view: View, density: Float, showCangjie: Boolean) {
        if (isKeyView(view)) {
            if (view.getTag(TAG_GLASS) != true) {
                view.background = createGlassKeyDrawable(density)
                view.setTag(TAG_GLASS, true)
                // 清走 Fcitx5 按鍵內部原本嘅實色底層（包括灰色空白鍵），令 Liquid Glass 透出嚟
                if (view is ViewGroup) {
                    for (i in 0 until view.childCount) {
                        val child = view.getChildAt(i)
                        if (child.javaClass == View::class.java) {
                            child.background = null
                            child.setBackgroundColor(Color.TRANSPARENT)
                        }
                    }
                }
            }
            updateKeyLabels(view, showCangjie)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursive(view.getChildAt(i), density, showCangjie)
            }
        }
    }

    private fun updateKeyLabels(view: View, showCangjie: Boolean) {
        if (view is TextView) {
            val current = view.text?.toString() ?: ""
            val savedOrig = view.getTag(TAG_ORIG_LETTER) as? String
            val orig = savedOrig ?: if (current.length == 1 && CANGJIE_MAP.containsKey(current.lowercase())) {
                view.setTag(TAG_ORIG_LETTER, current)
                current
            } else {
                null
            }
            if (orig != null) {
                val target = if (showCangjie) {
                    CANGJIE_MAP[orig.lowercase()] ?: orig
                } else {
                    orig
                }
                if (view.text?.toString() != target) {
                    view.text = target
                }
                view.setTextColor(Color.WHITE)
                view.setShadowLayer(3f, 0f, 1.5f, Color.argb(160, 0, 0, 0))
            }
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                updateKeyLabels(view.getChildAt(i), showCangjie)
            }
        }
    }

    private fun isKeyView(view: View): Boolean {
        var cls: Class<*>? = view.javaClass
        while (cls != null && cls != View::class.java) {
            val name = cls.simpleName
            if (name.contains("KeyView") || name.contains("CustomGestureView")) return true
            cls = cls.superclass
        }
        return false
    }

    private fun createGlassKeyDrawable(density: Float): InsetDrawable {
        val radius = 11f * density
        val strokePx = (1.25f * density).roundToInt().coerceAtLeast(1)

        val glassBase = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(72, 255, 255, 255),
                Color.argb(30, 220, 232, 255)
            )
        ).apply {
            cornerRadius = radius
            setStroke(strokePx, Color.argb(150, 255, 255, 255))
        }

        val rippleMask = GradientDrawable().apply {
            cornerRadius = radius
            setColor(Color.WHITE)
        }

        val ripple = RippleDrawable(
            ColorStateList.valueOf(Color.argb(145, 255, 255, 255)),
            glassBase,
            rippleMask
        )

        val insetH = (2.5f * density).roundToInt()
        val insetV = (3.5f * density).roundToInt()
        return InsetDrawable(ripple, insetH, insetV, insetH, insetV)
    }
}
