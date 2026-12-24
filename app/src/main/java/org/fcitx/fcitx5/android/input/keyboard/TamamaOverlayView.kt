package org.fcitx.fcitx5.android.input.keyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import org.fcitx.fcitx5.android.R

/**
 * 頂層左右手彈出動畫（跟隨點擊位置：左半邊彈左手、右半邊彈右手）
 */
class TamamaHandOverlayView(context: Context) : FrameLayout(context) {

    private val leftHand = ImageView(context).apply {
        setImageResource(R.drawable.tamama_hand_left)
        scaleType = ImageView.ScaleType.FIT_CENTER
        alpha = 0f
    }

    private val rightHand = ImageView(context).apply {
        setImageResource(R.drawable.tamama_hand_right)
        scaleType = ImageView.ScaleType.FIT_CENTER
        alpha = 0f
    }

    private val handSizePx = (78 * context.resources.displayMetrics.density).toInt()
    private val popInterpolator = OvershootInterpolator(1.8f)

    init {
        isClickable = false
        isFocusable = false
        clipChildren = false
        addView(leftHand, LayoutParams(handSizePx, handSizePx))
        addView(rightHand, LayoutParams(handSizePx, handSizePx))
    }

    fun onKeyTap(ev: MotionEvent) {
        if (width == 0 || height == 0) return
        val isLeft = ev.x < width / 2f
        val hand = if (isLeft) leftHand else rightHand

        hand.animate().cancel()
        hand.x = (ev.x - handSizePx / 2f).coerceIn(0f, (width - handSizePx).toFloat())
        val targetY = (ev.y - handSizePx * 0.45f).coerceIn(0f, (height - handSizePx).toFloat())
        hand.y = targetY + handSizePx * 0.35f
        hand.alpha = 0.95f
        hand.scaleX = 0.72f
        hand.scaleY = 0.72f

        hand.animate()
            .y(targetY)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(110L)
            .setInterpolator(popInterpolator)
            .withEndAction {
                hand.animate()
                    .y(targetY + handSizePx * 0.28f)
                    .alpha(0f)
                    .setStartDelay(90L)
                    .setDuration(180L)
                    .start()
            }
            .start()
    }
}

/**
 * 背景層：純星空底圖 ＋ 按鍵背後探頭 Tamama 面仔（打字時探高，停打 1.5 秒縮回）
 */
class TamamaPeekBackdropView(context: Context) : FrameLayout(context) {

    private val bgView = ImageView(context).apply {
        setImageResource(R.drawable.tamama_bg)
        scaleType = ImageView.ScaleType.CENTER_CROP
    }

    private val peekFace = ImageView(context).apply {
        setImageResource(R.drawable.tamama_peek_face)
        scaleType = ImageView.ScaleType.FIT_CENTER
        alpha = 0.92f
    }

    private val faceSizePx = (165 * context.resources.displayMetrics.density).toInt()
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable {
        peekFace.animate()
            .translationY(faceSizePx * 0.52f)
            .setDuration(350L)
            .start()
    }

    init {
        isClickable = false
        isFocusable = false
        addView(bgView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(
            peekFace,
            LayoutParams(faceSizePx, faceSizePx).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
        )
        peekFace.translationY = faceSizePx * 0.52f
    }

    fun onKeyTap() {
        hideHandler.removeCallbacks(hideRunnable)
        peekFace.animate().cancel()
        peekFace.animate()
            .translationY(faceSizePx * 0.14f)
            .setDuration(130L)
            .setInterpolator(OvershootInterpolator(1.5f))
            .start()
        hideHandler.postDelayed(hideRunnable, 1500L)
    }

    override fun onDetachedFromWindow() {
        hideHandler.removeCallbacks(hideRunnable)
        super.onDetachedFromWindow()
    }
}
