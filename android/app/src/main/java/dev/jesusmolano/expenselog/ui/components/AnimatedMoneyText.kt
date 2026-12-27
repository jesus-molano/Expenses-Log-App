package dev.jesusmolano.expenselog.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle

/**
 * Cifra monetaria en `JetBrains Mono` tabular (`tnum`) con transición vertical suave al cambiar
 * cuando las animaciones del sistema están activas.
 */
@Composable
fun AnimatedMoneyText(
    amount: Double,
    modifier: Modifier = Modifier,
    style: TextStyle = MonoHeroStyle,
    color: Color = Color.Unspecified,
    signed: Boolean = false,
) {
    val formatted = MoneyMath.formatEur(amount, signed = signed)
    val animationsOn = LocalAnimationsOn.current
    if (!animationsOn) {
        Text(
            text = formatted,
            modifier = modifier,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    AnimatedContent(
        targetState = amount to formatted,
        modifier = modifier,
        transitionSpec = {
            val goingDown = targetState.first < initialState.first
            val dir = if (goingDown) 1 else -1
            (slideInVertically(InstrumentMotion.standard()) { it / 3 * dir } + fadeIn(InstrumentMotion.fast())) togetherWith
                (slideOutVertically(InstrumentMotion.exit()) { -it / 3 * dir } + fadeOut(InstrumentMotion.exit()))
        },
        label = "moneyTransition",
    ) { (_, text) ->
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
