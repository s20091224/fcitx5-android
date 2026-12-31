/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import androidx.core.view.updateLayoutParams
import org.fcitx.fcitx5.android.core.CapabilityFlags
import org.fcitx.fcitx5.android.core.FcitxEvent
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.daemon.launchOnReady
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.bar.KawaiiBarComponent
import org.fcitx.fcitx5.android.input.broadcast.InputBroadcaster
import org.fcitx.fcitx5.android.input.broadcast.PreeditEmptyStateComponent
import org.fcitx.fcitx5.android.input.broadcast.PunctuationComponent
import org.fcitx.fcitx5.android.input.broadcast.ReturnKeyDrawableComponent
import org.fcitx.fcitx5.android.input.candidates.horizontal.HorizontalCandidateComponent
import org.fcitx.fcitx5.android.input.keyboard.CommonKeyActionListener
import org.fcitx.fcitx5.android.input.keyboard.KeyboardHeightPercentBase.DisplayMetrics
import org.fcitx.fcitx5.android.input.keyboard.KeyboardHeightPercentBase.RealSize
import org.fcitx.fcitx5.android.input.keyboard.KeyboardWindow
import org.fcitx.fcitx5.android.input.keyboard.TamamaHandOverlayView
import org.fcitx.fcitx5.android.input.keyboard.TamamaLiquidGlassStyler
import org.fcitx.fcitx5.android.input.keyboard.TamamaPeekBackdropView
import org.fcitx.fcitx5.android.input.keyboard.TamamaUtilityBarView
import org.fcitx.fcitx5.android.input.picker.emojiPicker
import org.fcitx.fcitx5.android.input.picker.emoticonPicker
import org.fcitx.fcitx5.android.input.picker.symbolPicker
import org.fcitx.fcitx5.android.input.popup.PopupComponent
import org.fcitx.fcitx5.android.input.preedit.PreeditComponent
import org.fcitx.fcitx5.android.input.wm.InputWindowManager
import org.fcitx.fcitx5.android.utils.unset
import org.fcitx.fcitx5.android.utils.windowManager
import org.mechdancer.dependency.DynamicScope
import org.mechdancer.dependency.manager.wrapToUniqueComponent
import org.mechdancer.dependency.plusAssign
import splitties.dimensions.dp
import splitties.views.dsl.constraintlayout.above
import splitties.views.dsl.constraintlayout.below
import splitties.views.dsl.constraintlayout.bottomOfParent
import splitties.views.dsl.constraintlayout.centerHorizontally
import splitties.views.dsl.constraintlayout.centerVertically
import splitties.views.dsl.constraintlayout.constraintLayout
import splitties.views.dsl.constraintlayout.endOfParent
import splitties.views.dsl.constraintlayout.endToStartOf
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.startOfParent
import splitties.views.dsl.constraintlayout.startToEndOf
import splitties.views.dsl.constraintlayout.topOfParent
import splitties.views.dsl.core.add
import splitties.views.dsl.core.imageView
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.view
import splitties.views.dsl.core.wrapContent
import splitties.views.imageDrawable
import timber.log.Timber
import kotlin.math.hypot

@SuppressLint("ViewConstructor")
class InputView(
    service: FcitxInputMethodService,
    fcitx: FcitxConnection,
    theme: Theme
) : BaseInputView(service, fcitx, theme) {

    private val keyBorder by ThemeManager.prefs.keyBorder

    private val customBackground = imageView {
        scaleType = ImageView.ScaleType.CENTER_CROP
    }

    private val tamamaPeekBackdrop = TamamaPeekBackdropView(context)
    private val tamamaHandOverlay = TamamaHandOverlayView(context)
    private var isRimeActive = false
    private var wasRimeBeforeVoice = false

    private val tamamaUtilityBar = TamamaUtilityBarView(
        context = context,
        onToggleIme = { toggleQuickAndEnglish() },
        onInsertText = { text ->
            service.currentInputConnection?.commitText(text, 1)
        },
        onVoiceClick = {
            performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )
            switchToGoogleVoiceTyping()
        }
    )

    private val voiceHandler = Handler(Looper.getMainLooper())
    private var spaceDownX = 0f
    private var spaceDownY = 0f
    private val spaceTouchSlopPx by lazy { 16f * resources.displayMetrics.density }
    private val switchToVoiceRunnable = Runnable {
        performHapticFeedback(
            HapticFeedbackConstants.LONG_PRESS,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
        switchToGoogleVoiceTyping()
    }

    private val placeholderOnClickListener = OnClickListener { }

    private val leftPaddingSpace = view(::View) {
        setOnClickListener(placeholderOnClickListener)
    }
    private val rightPaddingSpace = view(::View) {
        setOnClickListener(placeholderOnClickListener)
    }
    private val bottomPaddingSpace = view(::View) {
        setOnClickListener(placeholderOnClickListener)
    }

    private val scope = DynamicScope()
    private val broadcaster = InputBroadcaster()
    private val popup = PopupComponent()
    private val punctuation = PunctuationComponent()
    private val returnKeyDrawable = ReturnKeyDrawableComponent()
    private val preeditEmptyState = PreeditEmptyStateComponent()
    private val preedit = PreeditComponent()
    private val commonKeyActionListener = CommonKeyActionListener()
    private val windowManager = InputWindowManager()
    private val kawaiiBar = KawaiiBarComponent()
    private val horizontalCandidate = HorizontalCandidateComponent()
    private val keyboardWindow = KeyboardWindow()
    private val symbolPicker = symbolPicker()
    private val emojiPicker = emojiPicker()
    private val emoticonPicker = emoticonPicker()

    private fun setupScope() {
        scope += this@InputView.wrapToUniqueComponent()
        scope += service.wrapToUniqueComponent()
        scope += fcitx.wrapToUniqueComponent()
        scope += theme.wrapToUniqueComponent()
        scope += themedContext.wrapToUniqueComponent()
        scope += broadcaster
        scope += popup
        scope += punctuation
        scope += returnKeyDrawable
        scope += preeditEmptyState
        scope += preedit
        scope += commonKeyActionListener
        scope += windowManager
        scope += kawaiiBar
        scope += horizontalCandidate
        broadcaster.onScopeSetupFinished(scope)
    }

    private val keyboardPrefs = AppPrefs.getInstance().keyboard
    private val focusChangeResetKeyboard by keyboardPrefs.focusChangeResetKeyboard

    private val keyboardHeightPercent = keyboardPrefs.keyboardHeightPercent
    private val keyboardHeightPercentLandscape = keyboardPrefs.keyboardHeightPercentLandscape
    private val keyboardSidePadding = keyboardPrefs.keyboardSidePadding
    private val keyboardSidePaddingLandscape = keyboardPrefs.keyboardSidePaddingLandscape
    private val keyboardBottomPadding = keyboardPrefs.keyboardBottomPadding
    private val keyboardBottomPaddingLandscape = keyboardPrefs.keyboardBottomPaddingLandscape

    private val advancedPrefs = AppPrefs.getInstance().advanced
    private val keyboardHeightPercentBase = advancedPrefs.keyboardHeightPercentBase

    private val keyboardSizePrefs = listOf(
        keyboardHeightPercent,
        keyboardHeightPercentLandscape,
        keyboardSidePadding,
        keyboardSidePaddingLandscape,
        keyboardBottomPadding,
        keyboardBottomPaddingLandscape,
        keyboardHeightPercentBase,
    )

    private val keyboardHeightPx: Int
        get() {
            val baseType = keyboardHeightPercentBase.getValue()
            val base = when (baseType) {
                DisplayMetrics -> resources.displayMetrics.heightPixels
                RealSize -> Point().also {
                    @Suppress("DEPRECATION")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        context.display
                    } else {
                        context.windowManager.defaultDisplay
                    }.getRealSize(it)
                }.y
            }
            val percent = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardHeightPercentLandscape
                else -> keyboardHeightPercent
            }.getValue()
            val rawHeight = base * percent / 100
            val isUnfolded = resources.configuration.smallestScreenWidthDp >= 580 ||
                resources.displayMetrics.widthPixels >= resources.displayMetrics.heightPixels * 0.78f

            tamamaPeekBackdrop.setDisplayMode(isUnfolded)
            tamamaHandOverlay.setDisplayMode(isUnfolded)
            tamamaUtilityBar.setDisplayMode(isUnfolded)

            val finalHeight = if (isUnfolded) {
                minOf(rawHeight, (base * 0.295f).toInt())
            } else {
                minOf(rawHeight, (base * 0.245f).toInt())
            }
            Timber.d("keyboardHeightPx get(): raw=${rawHeight}, final=${finalHeight}, unfolded=${isUnfolded}")
            return finalHeight
        }

    private val keyboardSidePaddingPx: Int
        get() {
            val value = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardSidePaddingLandscape
                else -> keyboardSidePadding
            }.getValue()
            return dp(value)
        }

    private val keyboardBottomPaddingPx: Int
        get() {
            val value = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardBottomPaddingLandscape
                else -> keyboardBottomPadding
            }.getValue()
            return dp(value)
        }

    @Keep
    private val onKeyboardSizeChangeListener = ManagedPreferenceProvider.OnChangeListener { key ->
        if (keyboardSizePrefs.any { it.key == key }) {
            updateKeyboardSize()
        }
    }

    val keyboardView: View

    init {
        setupScope()

        fcitx.launchOnReady {
            punctuation.updatePunctuationMapping(it.statusAreaActionsCached)
        }

        windowManager.addEssentialWindow(keyboardWindow, createView = true)
        windowManager.addEssentialWindow(symbolPicker)
        windowManager.addEssentialWindow(emojiPicker)
        windowManager.addEssentialWindow(emoticonPicker)
        windowManager.attachWindow(KeyboardWindow)

        val currentIme = fcitx.runImmediately { inputMethodEntryCached }
        isRimeActive = currentIme.uniqueName.contains("rime", ignoreCase = true)
        tamamaUtilityBar.updateImeState(isRimeActive)
        broadcaster.onImeUpdate(currentIme)

        customBackground.imageDrawable = theme.backgroundDrawable(keyBorder)
        customBackground.visibility = GONE

        kawaiiBar.view.setBackgroundColor(Color.argb(68, 16, 22, 40))
        windowManager.view.setBackgroundColor(Color.TRANSPARENT)
        windowManager.view.viewTreeObserver.addOnGlobalLayoutListener {
            TamamaLiquidGlassStyler.styleContainer(windowManager.view, isRimeActive)
        }

        keyboardView = constraintLayout {
            isMotionEventSplittingEnabled = true
            add(customBackground, lParams {
                centerVertically()
                centerHorizontally()
            })
            add(tamamaPeekBackdrop, lParams(0, 0) {
                topOfParent()
                bottomOfParent()
                startOfParent()
                endOfParent()
            })
            add(tamamaHandOverlay, lParams(0, 0) {
                topOfParent()
                bottomOfParent()
                startOfParent()
                endOfParent()
            })
            add(kawaiiBar.view, lParams(matchParent, dp(KawaiiBarComponent.HEIGHT)) {
                topOfParent()
                centerHorizontally()
            })
            add(tamamaUtilityBar, lParams(matchParent, dp(28)) {
                below(kawaiiBar.view)
                centerHorizontally()
            })
            add(leftPaddingSpace, lParams {
                below(tamamaUtilityBar)
                startOfParent()
                bottomOfParent()
            })
            add(rightPaddingSpace, lParams {
                below(tamamaUtilityBar)
                endOfParent()
                bottomOfParent()
            })
            add(windowManager.view, lParams {
                below(tamamaUtilityBar)
                above(bottomPaddingSpace)
            })
            add(bottomPaddingSpace, lParams {
                startToEndOf(leftPaddingSpace)
                endToStartOf(rightPaddingSpace)
                bottomOfParent()
            })
        }

        updateKeyboardSize()

        add(preedit.ui.root, lParams(matchParent, wrapContent) {
            above(keyboardView)
            centerHorizontally()
        })
        add(keyboardView, lParams(matchParent, wrapContent) {
            centerHorizontally()
            bottomOfParent()
        })
        add(popup.root, lParams(matchParent, matchParent) {
            centerVertically()
            centerHorizontally()
        })

        keyboardPrefs.registerOnChangeListener(onKeyboardSizeChangeListener)
        advancedPrefs.registerOnChangeListener(onKeyboardSizeChangeListener)
    }

    private fun toggleQuickAndEnglish() {
        performHapticFeedback(
            HapticFeedbackConstants.KEYBOARD_TAP,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
        fcitx.launchOnReady { api ->
            val toggleMethod = api.javaClass.methods.firstOrNull {
                (it.name == "toggle" || it.name == "enumerateIme") && it.parameterCount == 0
            }
            if (toggleMethod != null) {
                runCatching { toggleMethod.invoke(api) }
            } else {
                service.currentInputConnection?.sendKeyEvent(
                    KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT)
                )
                service.currentInputConnection?.sendKeyEvent(
                    KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
                )
            }
        }
    }

    private fun isTouchInsideSpace(ev: MotionEvent): Boolean {
        val space = TamamaLiquidGlassStyler.lastSpaceKeyView ?: return false
        if (!space.isShown) return false
        val loc = IntArray(2)
        space.getLocationOnScreen(loc)
        val rx = ev.rawX
        val ry = ev.rawY
        return rx >= loc[0] && rx <= loc[0] + space.width &&
            ry >= loc[1] && ry <= loc[1] + space.height
    }

    private fun switchToGoogleVoiceTyping() {
        wasRimeBeforeVoice = isRimeActive
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList
        val voiceIme = enabled.firstOrNull { info ->
            info.id.contains("google", ignoreCase = true) &&
                (info.id.contains("voice", ignoreCase = true) ||
                    info.id.contains("tts", ignoreCase = true) ||
                    (0 until info.subtypeCount).any { info.getSubtypeAt(it).mode == "voice" })
        } ?: enabled.firstOrNull { info ->
            (0 until info.subtypeCount).any { info.getSubtypeAt(it).mode == "voice" }
        }
        if (voiceIme != null) {
            service.switchInputMethod(voiceIme.id)
        } else {
            imm.showInputMethodPicker()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (ev.y >= keyboardView.y) {
                    performHapticFeedback(
                        HapticFeedbackConstants.KEYBOARD_TAP,
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                    )
                    val localEv = MotionEvent.obtain(ev)
                    localEv.offsetLocation(-keyboardView.x, -keyboardView.y)
                    tamamaPeekBackdrop.onKeyTap(localEv.x < keyboardView.width / 2f)
                    tamamaHandOverlay.onKeyTap(localEv)
                    localEv.recycle()
                }
                if (isTouchInsideSpace(ev)) {
                    spaceDownX = ev.rawX
                    spaceDownY = ev.rawY
                    voiceHandler.removeCallbacks(switchToVoiceRunnable)
                    voiceHandler.postDelayed(switchToVoiceRunnable, 550L)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot((ev.rawX - spaceDownX).toDouble(), (ev.rawY - spaceDownY).toDouble()) > spaceTouchSlopPx) {
                    voiceHandler.removeCallbacks(switchToVoiceRunnable)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                voiceHandler.removeCallbacks(switchToVoiceRunnable)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun updateKeyboardSize() {
        windowManager.view.updateLayoutParams {
            height = keyboardHeightPx
        }
        bottomPaddingSpace.updateLayoutParams {
            height = keyboardBottomPaddingPx
        }
        val sidePadding = keyboardSidePaddingPx
        if (sidePadding == 0) {
            leftPaddingSpace.visibility = GONE
            rightPaddingSpace.visibility = GONE
            windowManager.view.updateLayoutParams<LayoutParams> {
                startToEnd = unset
                endToStart = unset
                startOfParent()
                endOfParent()
            }
        } else {
            leftPaddingSpace.visibility = VISIBLE
            rightPaddingSpace.visibility = VISIBLE
            leftPaddingSpace.updateLayoutParams {
                width = sidePadding
            }
            rightPaddingSpace.updateLayoutParams {
                width = sidePadding
            }
            windowManager.view.updateLayoutParams<LayoutParams> {
                startToStart = unset
                endToEnd = unset
                startToEndOf(leftPaddingSpace)
                endToStartOf(rightPaddingSpace)
            }
        }
        preedit.ui.root.setPadding(sidePadding, 0, sidePadding, 0)
        kawaiiBar.view.setPadding(sidePadding, 0, sidePadding, 0)
        tamamaUtilityBar.setPadding(sidePadding + dp(6), dp(2), sidePadding + dp(6), dp(2))
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        bottomPaddingSpace.updateLayoutParams<LayoutParams> {
            bottomMargin = getNavBarBottomInset(insets)
        }
        return insets
    }

    fun startInput(info: EditorInfo, capFlags: CapabilityFlags, restarting: Boolean = false) {
        broadcaster.onStartInput(info, capFlags)
        returnKeyDrawable.updateDrawableOnEditorInfo(info)
        if (focusChangeResetKeyboard || !restarting) {
            windowManager.attachWindow(KeyboardWindow)
        }
        if (wasRimeBeforeVoice && !isRimeActive) {
            wasRimeBeforeVoice = false
            windowManager.view.postDelayed({ toggleQuickAndEnglish() }, 180L)
        } else {
            wasRimeBeforeVoice = false
        }
    }

    override fun onStartHandleFcitxEvent() {
        val inputPanelData = fcitx.runImmediately { inputPanelCached }
        val inputMethodEntry = fcitx.runImmediately { inputMethodEntryCached }
        val statusAreaActions = fcitx.runImmediately { statusAreaActionsCached }
        arrayOf(
            FcitxEvent.InputPanelEvent(inputPanelData),
            FcitxEvent.IMChangeEvent(inputMethodEntry),
            FcitxEvent.StatusAreaEvent(
                FcitxEvent.StatusAreaEvent.Data(statusAreaActions, inputMethodEntry)
            )
        ).forEach { handleFcitxEvent(it) }
    }

    override fun handleFcitxEvent(it: FcitxEvent<*>) {
        when (it) {
            is FcitxEvent.CandidateListEvent -> {
                broadcaster.onCandidateUpdate(it.data)
            }
            is FcitxEvent.ClientPreeditEvent -> {
                preeditEmptyState.updatePreeditEmptyState(clientPreedit = it.data)
                broadcaster.onClientPreeditUpdate(it.data)
            }
            is FcitxEvent.InputPanelEvent -> {
                preeditEmptyState.updatePreeditEmptyState(preedit = it.data.preedit)
                broadcaster.onInputPanelUpdate(it.data)
            }
            is FcitxEvent.IMChangeEvent -> {
                isRimeActive = it.data.uniqueName.contains("rime", ignoreCase = true)
                tamamaUtilityBar.updateImeState(isRimeActive)
                broadcaster.onImeUpdate(it.data)
                windowManager.view.post {
                    TamamaLiquidGlassStyler.styleContainer(windowManager.view, isRimeActive)
                }
            }
            is FcitxEvent.StatusAreaEvent -> {
                punctuation.updatePunctuationMapping(it.data.actions)
                broadcaster.onStatusAreaUpdate(it.data.actions)
            }
            else -> {}
        }
    }

    fun updateSelection(start: Int, end: Int) {
        broadcaster.onSelectionUpdate(start, end)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun handleInlineSuggestions(response: InlineSuggestionsResponse): Boolean {
        return kawaiiBar.handleInlineSuggestions(response)
    }

    override fun onDetachedFromWindow() {
        voiceHandler.removeCallbacks(switchToVoiceRunnable)
        advancedPrefs.unregisterOnChangeListener(onKeyboardSizeChangeListener)
        keyboardPrefs.unregisterOnChangeListener(onKeyboardSizeChangeListener)
        scope.clear()
        super.onDetachedFromWindow()
    }

}
