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
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.fcitx.fcitx5.android.R
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * 雙手獨立控制（置於玻璃按鍵背後）：
 * - 左右手可同時出現（例如連打「竹」+「戈」時雙手齊出）
 * - 自動依據按鍵位置計算由膊頭伸出嘅角度，指尖精準對齊按鍵背後
 */
class TamamaHandOverlayView(context: Context) : FrameLayout(context) {

    private val leftHand = createHandView(R.drawable.tamama_hand_left)
    private val rightHand = createHandView(R.drawable.tamama_hand_right)

    private var handHeightPx = (260 * context.resources.displayMetrics.density).roundToInt()
    private var handWidthPx = (handHeightPx * 2f / 3f).roundToInt()
    private var lastUsedLeft = false

    private val reachInterpolator = OvershootInterpolator(1.35f)
    private val retractInterpolator = DecelerateInterpolator(1.4f)
    private val handler = Handler(Looper.getMainLooper())

    private val hideLeftRunnable = Runnable { retractHand(leftHand, isLeft = true) }
    private val hideRightRunnable = Runnable { retractHand(rightHand, isLeft = false) }

    init {
        isClickable = false
        isFocusable = false
        clipChildren = true
        clipToPadding = true
        addView(leftHand, LayoutParams(handWidthPx, handHeightPx))
        addView(rightHand, LayoutParams(handWidthPx, handHeightPx))
    }

    private fun createHandView(resId: Int): ImageView = ImageView(context).apply {
        setImageResource(resId)
        scaleType = ImageView.ScaleType.FIT_XY
        alpha = 0f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            val targetH = (h * 1.15f).roundToInt()
            val targetW = (targetH * 2f / 3f).roundToInt()
            if (targetH != handHeightPx) {
                handHeightPx = targetH
                handWidthPx = targetW
                listOf(leftHand, rightHand).forEach { view ->
                    view.layoutParams = (view.layoutParams as LayoutParams).apply {
                        width = handWidthPx
                        height = handHeightPx
                    }
                    view.y = h.toFloat()
                }
            }
        }
    }

    fun onKeyTap(ev: MotionEvent) {
        if (width == 0 || height == 0) return

        // 左區出左手、右區出右手；中間區自動交替令雙手一齊出動
        val useLeft = when {
            ev.x < width * 0.43f -> true
            ev.x > width * 0.57f -> false
            else -> !lastUsedLeft
        }
        lastUsedLeft = useLeft

        val hand = if (useLeft) leftHand else rightHand
        val hideRunnable = if (useLeft) hideLeftRunnable else hideRightRunnable
        handler.removeCallbacks(hideRunnable)
        hand.animate().cancel()

        // 單指指尖約喺圖片頂部 18% 位置，精準貼落撳緊嗰粒按鍵背後
        val targetX = (ev.x - handWidthPx * 0.50f).coerceIn(
            -handWidthPx * 0.20f,
            width - handWidthPx * 0.80f
        )
        val targetY = ev.y - handHeightPx * 0.18f

        // 依左右膊頭錨點計算自然伸手角度
        val shoulderX = if (useLeft) width * 0.24f else width * 0.76f
        val shoulderY = height * 1.18f
        val angle = (Math.toDegrees(
            atan2((ev.x - shoulderX).toDouble(), (shoulderY - ev.y).coerceAtLeast(80f).toDouble())
        ).toFloat() * 0.65f).coerceIn(-28f, 28f)

        hand.pivotX = handWidthPx * 0.5f
        hand.pivotY = handHeightPx.toFloat()

        if (hand.alpha < 0.2f) {
            hand.x = shoulderX - handWidthPx * 0.5f
            hand.y = height.toFloat()
            hand.rotation = angle * 0.5f
            hand.scaleX = 0.90f
            hand.scaleY = 0.90f
        }

        hand.animate()
            .x(targetX)
            .y(targetY)
            .rotation(angle)
            .alpha(0.95f)
            .scaleX(1.06f)
            .scaleY(1.02f)
            .setDuration(105L)
            .setInterpolator(reachInterpolator)
            .start()

        handler.postDelayed(hideRunnable, 360L)
    }

    private fun retractHand(hand: ImageView, isLeft: Boolean) {
        val shoulderX = if (isLeft) width * 0.24f else width * 0.76f
        hand.animate().cancel()
        hand.animate()
            .x(shoulderX - handWidthPx * 0.5f)
            .y(height.toFloat())
            .rotation(0f)
            .scaleX(0.90f)
            .scaleY(0.90f)
            .alpha(0f)
            .setDuration(260L)
            .setInterpolator(retractInterpolator)
            .start()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(hideLeftRunnable)
        handler.removeCallbacks(hideRightRunnable)
        super.onDetachedFromWindow()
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
 * iOS Liquid Glass 液態玻璃鍵帽 ＋ 速成字根顯示 ＋ 空白鍵隱藏輸入法名
 */
object TamamaLiquidGlassStyler {

    var lastSpaceKeyView: View? = null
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
            val isSpace = isSpaceKey(view)
            if (view.getTag(TAG_GLASS) != true) {
                view.background = createGlassKeyDrawable(density)
                view.setTag(TAG_GLASS, true)
                clearChildBackgrounds(view, clearAll = isSpace)
            }
            if (isSpace) {
                lastSpaceKeyView = view
                hideSpaceLabels(view)
            } else {
                updateKeyLabels(view, showCangjie)
            }
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursive(view.getChildAt(i), density, showCangjie)
            }
        }
    }

    private fun clearChildBackgrounds(view: View, clearAll: Boolean) {
        if (view !is ViewGroup) return
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            if (clearAll || child.javaClass == View::class.java) {
                child.background = null
                child.setBackgroundColor(Color.TRANSPARENT)
            }
            if (clearAll && child is ViewGroup) {
                clearChildBackgrounds(child, clearAll = true)
            }
        }
    }

    private fun hideSpaceLabels(view: View) {
        if (view is TextView) {
            view.visibility = View.INVISIBLE
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                hideSpaceLabels(view.getChildAt(i))
            }
        }
    }

    private fun isSpaceKey(view: View): Boolean {
        var cls: Class<*>? = view.javaClass
        while (cls != null && cls != View::class.java) {
            if (cls.simpleName.contains("Space", ignoreCase = true)) return true
            cls = cls.superclass
        }
        return containsImeLabel(view)
    }

    private fun containsImeLabel(view: View): Boolean {
        if (view is TextView) {
            val t = view.text?.toString() ?: ""
            if (t.contains("Rime", ignoreCase = true) ||
                t.contains("English", ignoreCase = true) ||
                t.contains("速成") || t.contains("Quick", ignoreCase = true)
            ) {
                return true
            }
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (containsImeLabel(view.getChildAt(i))) return true
            }
        }
        return false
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
                view.setShadowLayer(3f, 0f, 1.5f, Color.argb(170, 0, 0, 0))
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
                Color.argb(68, 255, 255, 255),
                Color.argb(26, 220, 232, 255)
            )
        ).apply {
            cornerRadius = radius
            setStroke(strokePx, Color.argb(155, 255, 255, 255))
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
