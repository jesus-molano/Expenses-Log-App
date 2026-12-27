package dev.jesusmolano.expenselog.feature.mes

/**
 * Estado de visibilidad de la cabecera flotante de **Mes** al desplazarse por el timeline.
 */
data class FloatingChromeState(
    val visible: Boolean = true,
    val accumulatedDeltaPx: Float = 0f,
)

fun FloatingChromeState.show(): FloatingChromeState = FloatingChromeState(visible = true, accumulatedDeltaPx = 0f)

/**
 * Calcula la visibilidad de la cabecera flotante según el desplazamiento del usuario.
 * Un delta positivo indica bajar por el listado (ocultar al alcanzar `hideThresholdPx`);
 * uno negativo indica subir (mostrar al alcanzar `showThresholdPx`). En `atTop` siempre se muestra.
 */
fun reduceFloatingChrome(
    state: FloatingChromeState,
    scrollDownDeltaPx: Float,
    atTop: Boolean,
    hideThresholdPx: Float,
    showThresholdPx: Float,
): FloatingChromeState {
    if (atTop) return state.show()
    if (scrollDownDeltaPx == 0f) return state

    // Reinicia el acumulador al invertir la dirección para evitar parpadeos en gestos cortos.
    val directionChanged =
        (state.accumulatedDeltaPx > 0f && scrollDownDeltaPx < 0f) ||
            (state.accumulatedDeltaPx < 0f && scrollDownDeltaPx > 0f)
    val nextDelta = if (directionChanged) scrollDownDeltaPx else state.accumulatedDeltaPx + scrollDownDeltaPx

    return when {
        state.visible && nextDelta >= hideThresholdPx -> FloatingChromeState(visible = false, accumulatedDeltaPx = 0f)
        !state.visible && nextDelta <= -showThresholdPx -> FloatingChromeState(visible = true, accumulatedDeltaPx = 0f)
        else -> state.copy(accumulatedDeltaPx = nextDelta)
    }
}
