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
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.fcitx.fcitx5.android.R
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * 參考 Samsung 香港速成設計嘅液態玻璃快捷列（內螢幕 Tamama 藍／外螢幕 Keroro 綠）：
 * - 左：`速成 ⇄ EN` 一鍵切換
 * - 中：常用標點（，。？！、（） ：）
 * - 右：一鍵 Google 語音（🎤）
 */
class TamamaUtilityBarView(
    context: Context,
    private val onToggleIme: () -> Unit,
    private val onInsertText: (String) -> Unit,
    private val onVoiceClick: () -> Unit
) : LinearLayout(context) {

    private val density = context.resources.displayMetrics.density
    private val toggleBtn: TextView

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val hPad = (6 * density).roundToInt()
        val vPad = (2 * density).roundToInt()
        setPadding(hPad, vPad, hPad, vPad)
        setBackgroundColor(Color.argb(56, 12, 18, 38))

        toggleBtn = TextView(context).apply {
            text = "EN"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
            includeFontPadding = false
            minWidth = (44 * density).roundToInt()
            val px = (8 * density).roundToInt()
            val py = (2 * density).roundToInt()
            setPadding(px, py, px, py)
            background = createPillDrawable(accent = true, greenAccent = false)
            setOnClickListener { onToggleIme() }
        }
        addView(
            toggleBtn,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT).apply {
                marginEnd = (5 * density).roundToInt()
            }
        )

        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val punctRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val symbols = listOf("，", "。", "？", "！", "、", "（", "）", "：")
        symbols.forEach { sym ->
            val chip = TextView(context).apply {
                text = sym
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                gravity = Gravity.CENTER
                includeFontPadding = false
                minWidth = (29 * density).roundToInt()
                val px = (5 * density).roundToInt()
                val py = (1 * density).roundToInt()
                setPadding(px, py, px, py)
                background = createPillDrawable(accent = false, greenAccent = false)
                setOnClickListener { onInsertText(sym) }
            }
            punctRow.addView(
                chip,
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT).apply {
                    marginEnd = (4 * density).roundToInt()
                }
            )
        }
        scroll.addView(punctRow)
        addView(scroll, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        val voiceBtn = TextView(context).apply {
            text = "🎤"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
            includeFontPadding = false
            val px = (7 * density).roundToInt()
            val py = (1 * density).roundToInt()
            setPadding(px, py, px, py)
            background = createPillDrawable(accent = false, greenAccent = false)
            setOnClickListener { onVoiceClick() }
        }
        addView(
            voiceBtn,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT).apply {
                marginStart = (5 * density).roundToInt()
            }
        )
    }

    fun updateImeState(isRimeActive: Boolean) {
        toggleBtn.text = if (isRimeActive) "速成" else "EN"
    }

    fun setDisplayMode(unfolded: Boolean) {
        toggleBtn.background = createPillDrawable(accent = true, greenAccent = !unfolded)
    }

    private fun createPillDrawable(accent: Boolean, greenAccent: Boolean): RippleDrawable {
        val radius = 8.5f * density
        val strokePx = (1f * density).roundToInt().coerceAtLeast(1)
        val base = GradientDrawable().apply {
            cornerRadius = radius
            setColor(
                when {
                    accent && greenAccent -> Color.argb(120, 88, 165, 78)
                    accent -> Color.argb(100, 112, 152, 250)
                    else -> Color.argb(44, 255, 255, 255)
                }
            )
            setStroke(
                strokePx,
                when {
                    accent && greenAccent -> Color.argb(185, 212, 245, 200)
                    accent -> Color.argb(175, 210, 228, 255)
                    else -> Color.argb(110, 255, 255, 255)
                }
            )
        }
        val mask = GradientDrawable().apply {
            cornerRadius = radius
            setColor(Color.WHITE)
        }
        return RippleDrawable(
            ColorStateList.valueOf(Color.argb(130, 255, 255, 255)),
            base,
            mask
        )
    }
}

/**
 * 雙手獨立控制（置於玻璃按鍵背後，2:3 輕量拉長版，外螢幕 Keroro 輕微改瘦）：
 */
class TamamaHandOverlayView(context: Context) : FrameLayout(context) {

    private val leftHand = createHandView(R.drawable.tamama_hand_left)
    private val rightHand = createHandView(R.drawable.tamama_hand_right)

    private var isUnfoldedMode = true
    private var handHeightPx = (320 * context.resources.displayMetrics.density).roundToInt()
    private var handWidthPx = (handHeightPx * 2f / 3f).roundToInt()
    private var lastUsedLeft = false

    private val reachInterpolator = OvershootInterpolator(1.25f)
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

    fun setDisplayMode(unfolded: Boolean) {
        if (isUnfoldedMode == unfolded) return
        isUnfoldedMode = unfolded
        if (unfolded) {
            leftHand.setImageResource(R.drawable.tamama_hand_left)
            rightHand.setImageResource(R.drawable.tamama_hand_right)
        } else {
            leftHand.setImageResource(R.drawable.keroro_hand_left)
            rightHand.setImageResource(R.drawable.keroro_hand_right)
        }
        updateHandMetrics(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateHandMetrics(w, h)
    }

    private fun updateHandMetrics(w: Int, h: Int) {
        if (h <= 0) return
        val targetH: Int
        val targetW: Int
        if (isUnfoldedMode) {
            targetH = (h * 1.42f).roundToInt()
            targetW = (targetH * 2f / 3f).roundToInt()
        } else {
            // 外螢幕 Keroro 手部輕微改瘦，整體更協調可愛
            targetH = (h * 1.34f).roundToInt()
            targetW = (targetH * 0.55f).roundToInt()
        }
        if (targetH != handHeightPx || targetW != handWidthPx) {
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

    fun onKeyTap(ev: MotionEvent) {
        if (width == 0 || height == 0) return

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

        val tipXRatio = if (useLeft) 0.63f else 0.30f
        val tipYRatio = if (useLeft) 0.30f else 0.21f
        val targetX = ev.x - handWidthPx * tipXRatio
        val targetY = ev.y - handHeightPx * tipYRatio

        val shoulderX = if (useLeft) width * 0.24f else width * 0.76f
        val shoulderY = height * 1.30f
        val angle = (Math.toDegrees(
            atan2((ev.x - shoulderX).toDouble(), (shoulderY - ev.y).coerceAtLeast(80f).toDouble())
        ).toFloat() * 0.40f).coerceIn(-16f, 16f)

        hand.pivotX = handWidthPx * tipXRatio
        hand.pivotY = handHeightPx * tipYRatio

        if (hand.alpha < 0.2f) {
            hand.x = shoulderX - handWidthPx * tipXRatio
            hand.y = height.toFloat()
            hand.rotation = angle * 0.5f
            hand.scaleX = 0.94f
            hand.scaleY = 0.94f
        }

        hand.animate()
            .x(targetX)
            .y(targetY)
            .rotation(angle)
            .alpha(0.95f)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(95L)
            .setInterpolator(reachInterpolator)
            .start()

        handler.postDelayed(hideRunnable, 340L)
    }

    private fun retractHand(hand: ImageView, isLeft: Boolean) {
        val shoulderX = if (isLeft) width * 0.24f else width * 0.76f
        val tipXRatio = if (isLeft) 0.63f else 0.30f
        hand.animate().cancel()
        hand.animate()
            .x(shoulderX - handWidthPx * tipXRatio)
            .y(height.toFloat())
            .rotation(0f)
            .scaleX(0.92f)
            .scaleY(0.92f)
            .alpha(0f)
            .setDuration(240L)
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
 * 背景層：毛玻璃背景 ＋ 防反光暗層 ＋ 特大特寫探頭（內螢幕 Tamama ／ 外螢幕 Keroro）
 */
class TamamaPeekBackdropView(context: Context) : FrameLayout(context) {

    private var isUnfoldedMode = true

    private val bgView = ImageView(context).apply {
        setImageResource(R.drawable.tamama_bg)
        scaleType = ImageView.ScaleType.CENTER_CROP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(RenderEffect.createBlurEffect(16f, 16f, Shader.TileMode.CLAMP))
        }
    }

    private val tintScrim = View(context).apply {
        setBackgroundColor(Color.argb(66, 12, 18, 38))
    }

    private val peekFace = ImageView(context).apply {
        setImageResource(R.drawable.tamama_peek_face)
        scaleType = ImageView.ScaleType.FIT_CENTER
        alpha = 0.96f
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

    fun setDisplayMode(unfolded: Boolean) {
        if (isUnfoldedMode == unfolded) return
        isUnfoldedMode = unfolded
        if (unfolded) {
            bgView.setImageResource(R.drawable.tamama_bg)
            tintScrim.setBackgroundColor(Color.argb(66, 12, 18, 38))
            peekFace.setImageResource(R.drawable.tamama_peek_face)
        } else {
            bgView.setImageResource(R.drawable.keroro_bg)
            // 加深外螢幕暗層消除反光，令白字極清
            tintScrim.setBackgroundColor(Color.argb(104, 16, 26, 18))
            peekFace.setImageResource(R.drawable.keroro_peek_face)
        }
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
 * 防反光 iOS Liquid Glass 鍵帽 ＋ 主字正中／副符號右上角標準排版 ＋ 徹底清走所有空白鍵灰條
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
        "z" to "通", "x" to "難", "c" to "金", "v" to "女", "b" to "月",
        "n" to "弓", "m" to "一"
    )

    fun styleContainer(root: View, showCangjie: Boolean) {
        val density = root.resources.displayMetrics.density
        applyRecursive(root, root.width, density, showCangjie)
    }

    private fun applyRecursive(view: View, rootWidth: Int, density: Float, showCangjie: Boolean) {
        if (isKeyView(view)) {
            val isSpace = isSpaceKey(view, rootWidth)
            if (view.getTag(TAG_GLASS) != true) {
                view.background = createGlassKeyDrawable(density)
                view.setTag(TAG_GLASS, true)
                clearChildBackgrounds(view, clearAll = isSpace)
            }
            if (isSpace) {
                lastSpaceKeyView = view
                clearChildBackgrounds(view, clearAll = true)
                hideSpaceLabels(view)
            } else {
                styleKeyLabels(view, density, showCangjie)
            }
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursive(view.getChildAt(i), rootWidth, density, showCangjie)
            }
        }
    }

    private fun styleKeyLabels(keyView: View, density: Float, showCangjie: Boolean) {
        val textViews = mutableListOf<TextView>()
        collectTextViews(keyView, textViews)
        if (textViews.isEmpty()) return

        var mainTv: TextView? = null
        var mainOrig: String? = null

        for (tv in textViews) {
            val current = tv.text?.toString() ?: ""
            val savedOrig = tv.getTag(TAG_ORIG_LETTER) as? String
            val orig = savedOrig ?: if (current.length == 1 && CANGJIE_MAP.containsKey(current.lowercase())) {
                tv.setTag(TAG_ORIG_LETTER, current)
                current
            } else {
                null
            }
            if (orig != null) {
                mainTv = tv
                mainOrig = orig
                break
            }
        }

        if (mainTv == null || mainOrig == null) return

        // 1. 主字（速成碼或英文字）正中對齊按鍵中央（對齊標準答案 80062.jpg）
        val targetText = if (showCangjie) CANGJIE_MAP[mainOrig.lowercase()] ?: mainOrig else mainOrig
        if (mainTv.text?.toString() != targetText) {
            mainTv.text = targetText
        }
        mainTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (showCangjie) 17.5f else 18.5f)
        mainTv.setTextColor(Color.WHITE)
        mainTv.setShadowLayer(4f, 0f, 1.5f, Color.argb(220, 0, 0, 0))

        if (keyView.width > 0 && keyView.height > 0 && mainTv.height > 0) {
            val desiredCenterY = keyView.height * 0.50f
            val currentCenterY = mainTv.top + mainTv.height * 0.50f
            mainTv.translationY = desiredCenterY - currentCenterY
            mainTv.translationX = 0f
        }

        // 2. 副符號（1-0、@ * + -）自動縮細並移到按鍵右上角，徹底零重疊
        for (tv in textViews) {
            if (tv === mainTv) continue
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.0f)
            tv.setTextColor(Color.WHITE)
            tv.alpha = 0.70f
            tv.setShadowLayer(2f, 0f, 1f, Color.argb(180, 0, 0, 0))
            if (keyView.width > 0 && keyView.height > 0 && tv.width > 0 && tv.height > 0) {
                val targetX = keyView.width - (5.5f * density) - tv.width
                val targetY = 4.5f * density
                tv.translationX = targetX - tv.left
                tv.translationY = targetY - tv.top
            }
        }
    }

    private fun collectTextViews(view: View, out: MutableList<TextView>) {
        if (view is TextView) {
            out.add(view)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectTextViews(view.getChildAt(i), out)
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

    private fun isSpaceKey(view: View, rootWidth: Int): Boolean {
        var cls: Class<*>? = view.javaClass
        while (cls != null && cls != View::class.java) {
            if (cls.simpleName.contains("Space", ignoreCase = true)) return true
            cls = cls.superclass
        }
        if (rootWidth > 0 && view.width >= (rootWidth * 0.28f)) return true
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
        val strokePx = (1.15f * density).roundToInt().coerceAtLeast(1)

        // 減低白光反光，保持玻璃感同時令字體超清晰
        val glassBase = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(44, 255, 255, 255),
                Color.argb(18, 210, 224, 255)
            )
        ).apply {
            cornerRadius = radius
            setStroke(strokePx, Color.argb(128, 255, 255, 255))
        }

        val rippleMask = GradientDrawable().apply {
            cornerRadius = radius
            setColor(Color.WHITE)
        }

        val ripple = RippleDrawable(
            ColorStateList.valueOf(Color.argb(135, 255, 255, 255)),
            glassBase,
            rippleMask
        )

        val insetH = (2.5f * density).roundToInt()
        val insetV = (3.5f * density).roundToInt()
        return InsetDrawable(ripple, insetH, insetV, insetH, insetV)
    }
}
