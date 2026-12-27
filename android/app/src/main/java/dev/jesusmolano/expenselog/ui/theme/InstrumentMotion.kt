package dev.jesusmolano.expenselog.ui.theme

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.data.MotionStyle

val LocalAnimationsOn = staticCompositionLocalOf { true }

/**
 * Física de movimiento 120 Hz basada en muelles continuos (sin paradas bruscas):
 * preserva velocidad al interrumpir gestos y respeta `ANIMATOR_DURATION_SCALE == 0`.
 */
object InstrumentMotion {
    private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    var style: MotionStyle by mutableStateOf(MotionStyle.SERENE)

    val Rise: Dp = 12.dp
    val enterRise: Dp get() = style.enterRiseDp.dp

    fun <T> fast(): FiniteAnimationSpec<T> = tween(140, easing = LinearOutSlowInEasing)

    fun <T> standard(): FiniteAnimationSpec<T> = tween(if (style == MotionStyle.EXPRESSIVE) 260 else 200, easing = Emphasized)

    fun <T> sheet(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.84f, stiffness = 460f)

    /** Muelles espaciales para layout, indicadores deslizantes, recolocación y retorno de swipe. */
    fun <T> springSpatial(): FiniteAnimationSpec<T> = if (style == MotionStyle.EXPRESSIVE) {
        spring(dampingRatio = 0.75f, stiffness = 380f)
    } else {
        spring(dampingRatio = 0.88f, stiffness = 420f)
    }

    /** Muelles ágiles para checkbox, switch, chips, press scale y asentamiento tras commit. */
    fun <T> springSnappy(): FiniteAnimationSpec<T> = if (style == MotionStyle.EXPRESSIVE) {
        spring(dampingRatio = 0.68f, stiffness = 480f)
    } else {
        spring(dampingRatio = 0.80f, stiffness = 540f)
    }

    /** Muelles suaves para barras de progreso, gráficos y regla del ciclo. */
    fun <T> springGentle(): FiniteAnimationSpec<T> = if (style == MotionStyle.EXPRESSIVE) {
        spring(dampingRatio = 0.86f, stiffness = 240f)
    } else {
        spring(dampingRatio = 0.94f, stiffness = 260f)
    }

    fun <T> move(): FiniteAnimationSpec<T> = springSpatial()

    fun <T> exit(): FiniteAnimationSpec<T> = tween(160, easing = Emphasized)

    fun <T> follow(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.92f, stiffness = 650f)

    fun colorSpec(): FiniteAnimationSpec<Color> = tween(durationMillis = if (style == MotionStyle.EXPRESSIVE) 280 else 220, easing = Emphasized)

    fun expandEnter(animationsOn: Boolean = true): EnterTransition = if (!animationsOn) {
        EnterTransition.None
    } else {
        expandVertically(animationSpec = springSpatial<IntSize>()) + fadeIn(tween(180, easing = Emphasized))
    }

    fun collapseExit(animationsOn: Boolean = true): ExitTransition = if (!animationsOn) {
        ExitTransition.None
    } else {
        shrinkVertically(animationSpec = springSpatial<IntSize>()) + fadeOut(tween(140, easing = Emphasized))
    }

    fun itemFadeIn(animationsOn: Boolean): FiniteAnimationSpec<Float>? = if (animationsOn) {
        tween(180, easing = Emphasized)
    } else {
        null
    }

    fun itemFadeOut(animationsOn: Boolean): FiniteAnimationSpec<Float>? = if (animationsOn) {
        tween(150, easing = Emphasized)
    } else {
        null
    }

    fun itemPlacement(animationsOn: Boolean): FiniteAnimationSpec<IntOffset>? = if (animationsOn) {
        spring(
            dampingRatio = if (style == MotionStyle.EXPRESSIVE) 0.78f else 0.90f,
            stiffness = if (style == MotionStyle.EXPRESSIVE) Spring.StiffnessLow else 380f,
            visibilityThreshold = IntOffset(1, 1),
        )
    } else {
        null
    }

    fun <T> maybeSnap(animationsOn: Boolean, spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> = if (animationsOn) spec else snap()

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
