package dev.jesusmolano.expenselog.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

enum class SheetDismissPolicy {
    HANDLE_AND_HEADER_ONLY,
    CONTENT_FROM_TOP,
}

/**
 * Evita que el sobrante de scroll/fling de una lista dentro de una hoja cierre `ModalBottomSheet`
 * por accidente al llegar al tope. Adaptado de `alisio-launcher`.
 */
class SheetDragGate(
    var policy: SheetDismissPolicy = SheetDismissPolicy.HANDLE_AND_HEADER_ONLY,
) {
    private var scrolledInGesture = false

    fun onContentScrolled(consumedY: Float) {
        if (consumedY != 0f) scrolledInGesture = true
    }

    fun shouldConsumePostScroll(
        availableY: Float,
        consumedY: Float,
    ): Boolean {
        if (consumedY != 0f) scrolledInGesture = true
        if (availableY <= 0f) return false
        return when (policy) {
            SheetDismissPolicy.HANDLE_AND_HEADER_ONLY -> true
            SheetDismissPolicy.CONTENT_FROM_TOP -> scrolledInGesture
        }
    }

    fun shouldConsumePostFling(availableY: Float): Boolean {
        val consume =
            availableY > 0f &&
                when (policy) {
                    SheetDismissPolicy.HANDLE_AND_HEADER_ONLY -> true
                    SheetDismissPolicy.CONTENT_FROM_TOP -> scrolledInGesture
                }
        scrolledInGesture = false
        return consume
    }
}

@Composable
fun Modifier.sheetScrollBarrier(policy: SheetDismissPolicy = SheetDismissPolicy.HANDLE_AND_HEADER_ONLY): Modifier {
    val gate = remember { SheetDragGate(policy) }
    gate.policy = policy
    val connection =
        remember(gate) {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset = if (gate.shouldConsumePostScroll(available.y, consumed.y)) {
                    Offset(0f, available.y)
                } else {
                    Offset.Zero
                }

                override suspend fun onPostFling(
                    consumed: Velocity,
                    available: Velocity,
                ): Velocity = if (gate.shouldConsumePostFling(available.y)) {
                    Velocity(0f, available.y)
                } else {
                    Velocity.Zero
                }

                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (available.y < 0f && source == NestedScrollSource.UserInput) gate.onContentScrolled(available.y)
                    return Offset.Zero
                }
            }
        }
    return nestedScroll(connection)
}
