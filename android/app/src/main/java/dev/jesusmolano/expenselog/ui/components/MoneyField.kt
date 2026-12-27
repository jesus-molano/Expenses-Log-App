package dev.jesusmolano.expenselog.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoMediumStyle

/**
 * Campo monetario con teclado decimal, sufijo `€`, `JetBrains Mono` tabular y borde ≥ 3:1.
 */
@Composable
fun MoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null,
    large: Boolean = false,
    allowSigned: Boolean = false,
) {
    val palette = LocalInstrumentPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val allowed = if (allowSigned) Regex("^[\\d.,−-]*$") else Regex("^[\\d.,]*$")
            if (allowed.matches(raw)) onValueChange(raw)
        },
        modifier = modifier.fillMaxWidth(),
        label = { Text(label, style = MaterialTheme.typography.bodySmall) },
        suffix = { Text("€", style = MonoMediumStyle, color = palette.textMuted) },
        textStyle = if (large) {
            MonoMediumStyle.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize, color = palette.textPrimary)
        } else {
            MonoMediumStyle.copy(color = palette.textPrimary)
        },
        singleLine = true,
        isError = isError,
        supportingText = supportingText?.let { msg -> { Text(msg, style = MaterialTheme.typography.bodySmall) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(palette.radiusBase),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.borderControl,
            errorBorderColor = palette.statusError,
            focusedLabelColor = palette.accentText,
            unfocusedLabelColor = palette.textMuted,
            cursorColor = palette.accent,
            focusedContainerColor = palette.surface,
            unfocusedContainerColor = palette.surface,
        ),
    )
}
