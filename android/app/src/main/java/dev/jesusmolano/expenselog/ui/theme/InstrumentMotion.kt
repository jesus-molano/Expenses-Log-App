package dev.jesusmolano.expenselog.ui.theme

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.data.MotionStyle

val LocalAnimationsOn = staticCompositionLocalOf { true }

/**
 * Física de movimiento 120 Hz de Instrumento de Bolsillo (`DESIGN.md`): curva enfatizada
 * `(0.2, 0, 0, 1)`, muelle sin temblores y respeto estricto a `ANIMATOR_DURATION_SCALE == 0`.
 */
object InstrumentMotion {
    private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private val Leave = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    var style: MotionStyle by mutableStateOf(MotionStyle.SERENE)

    val Rise: Dp = 12.dp
    val enterRise: Dp get() = style.enterRiseDp.dp

    fun <T> fast(): FiniteAnimationSpec<T> = tween(120, easing = LinearOutSlowInEasing)

    fun <T> standard(): FiniteAnimationSpec<T> = tween(if (style == MotionStyle.EXPRESSIVE) 260 else 190, easing = Emphasized)

    fun <T> sheet(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.82f, stiffness = 480f)

    fun <T> move(): FiniteAnimationSpec<T> = if (style == MotionStyle.EXPRESSIVE) {
        spring(dampingRatio = 0.78f, stiffness = 420f)
    } else {
        tween(220, easing = Emphasized)
    }

    fun <T> exit(): FiniteAnimationSpec<T> = tween(140, easing = Leave)

    fun <T> follow(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.92f, stiffness = 650f)

    @Composable
    fun animationsOn(): Boolean {
        val resolver = LocalContext.current.contentResolver
        var on by remember { mutableStateOf(readAnimationsOn(resolver)) }
        DisposableEffect(resolver) {
            val observer =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        on = readAnimationsOn(resolver)
                    }
                }
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
            on = readAnimationsOn(resolver)
            onDispose { resolver.unregisterContentObserver(observer) }
        }
        return on
    }

    private fun readAnimationsOn(resolver: ContentResolver): Boolean = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
}
