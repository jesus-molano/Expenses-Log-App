package dev.jesusmolano.expenselog.ui.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.ChecksSdkIntAtLeast
import dev.jesusmolano.expenselog.data.HapticKind
import dev.jesusmolano.expenselog.data.HapticLevel

/**
 * Vocabulario háptico semántico adaptado de `alisio-launcher`. Respeta el ajuste táctil del
 * sistema y el nivel elegido en Ajustes.
 */
object InstrumentHaptics {
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private val semantic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    @Volatile
    var level: HapticLevel = HapticLevel.NORMAL

    fun step(view: View) {
        play(view, HapticKind.STEP, level) {
            when {
                level.firmTicks -> HapticFeedbackConstants.VIRTUAL_KEY
                semantic && level.lightTicks -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                semantic -> HapticFeedbackConstants.SEGMENT_TICK
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
        }
    }

    fun done(view: View) {
        play(view, HapticKind.DONE, level) { HapticFeedbackConstants.CONFIRM }
    }

    fun limit(
        view: View,
        with: HapticLevel = level,
    ) {
        play(view, HapticKind.LIMIT, with) { HapticFeedbackConstants.REJECT }
    }

    fun threshold(
        view: View,
        armed: Boolean,
        with: HapticLevel = level,
    ) {
        play(view, HapticKind.THRESHOLD, with) {
            if (semantic) {
                if (armed) {
                    HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                } else {
                    HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE
                }
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
    }

    fun hold(view: View) {
        play(view, HapticKind.HOLD, level) { HapticFeedbackConstants.LONG_PRESS }
    }

    fun select(
        view: View,
        with: HapticLevel = level,
    ) {
        play(view, HapticKind.SELECT, with) {
            when {
                with.firmTicks -> HapticFeedbackConstants.VIRTUAL_KEY
                with.lightTicks -> HapticFeedbackConstants.CLOCK_TICK
                semantic -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
        }
    }

    fun toggle(
        view: View,
        on: Boolean,
    ) {
        play(view, HapticKind.TOGGLE, level) {
            if (semantic) {
                if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
    }

    private inline fun play(
        view: View,
        kind: HapticKind,
        level: HapticLevel,
        constant: () -> Int,
    ) {
        if (level.allows(kind)) view.performHapticFeedback(constant())
    }
}
