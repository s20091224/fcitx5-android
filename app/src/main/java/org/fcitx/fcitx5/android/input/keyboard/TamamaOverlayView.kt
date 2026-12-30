class TamamaHandOverlayView(context: Context) : FrameLayout(context) {

    private val leftHand = createHandView(R.drawable.tamama_hand_left)
    private val rightHand = createHandView(R.drawable.tamama_hand_right)

    private var isUnfoldedMode = true
    private var handHeightPx = (340 * context.resources.displayMetrics.density).roundToInt()
    private var handWidthPx = (handHeightPx * 9f / 16f).roundToInt()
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
        // 內外螢幕統一用 9:16 超長手臂（鍵盤高度 1.48 倍），絕對唔會過短或露尾端
        val targetH = (h * 1.48f).roundToInt()
        val targetW = (targetH * 9f / 16f).roundToInt()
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

        // 關鍵修正：將 pivot 鎖死喺「指尖位置（頂部 10%）」，就算手臂點傾斜，指尖都 100% 準確撳正手指位！
        val tipYRatio = 0.10f
        val targetX = ev.x - handWidthPx * 0.50f
        val targetY = ev.y - handHeightPx * tipYRatio

        val shoulderX = if (useLeft) width * 0.24f else width * 0.76f
        val shoulderY = height * 1.30f
        val angle = (Math.toDegrees(
            atan2((ev.x - shoulderX).toDouble(), (shoulderY - ev.y).coerceAtLeast(80f).toDouble())
        ).toFloat() * 0.45f).coerceIn(-18f, 18f)

        hand.pivotX = handWidthPx * 0.50f
        hand.pivotY = handHeightPx * tipYRatio

        if (hand.alpha < 0.2f) {
            hand.x = shoulderX - handWidthPx * 0.50f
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
        hand.animate().cancel()
        hand.animate()
            .x(shoulderX - handWidthPx * 0.50f)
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
