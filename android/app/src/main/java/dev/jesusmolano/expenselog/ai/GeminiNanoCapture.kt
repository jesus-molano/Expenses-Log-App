package dev.jesusmolano.expenselog.ai

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import dev.jesusmolano.expenselog.core.capture.LocalParser
import dev.jesusmolano.expenselog.core.model.DraftExpense
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Gemini Nano opcional en el teléfono (ML Kit GenAI sobre AICore, adaptado de `alisio-launcher`):
 * cero claves en el APK, cero datos saliendo del móvil y completamente oculto si no está disponible.
 */
class GeminiNanoCapture {
    private val model: GenerativeModel by lazy { Generation.getClient() }
    private val availableFlow = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = availableFlow.asStateFlow()

    suspend fun checkAvailability() {
        availableFlow.value = try {
            model.checkStatus() == FeatureStatus.AVAILABLE
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun parseExpense(rawText: String, today: String): DraftExpense? {
        if (!availableFlow.value || rawText.isBlank()) return null
        return try {
            val prompt =
                "Convierte esta frase de gasto en una sola línea normalizada en español con formato: " +
                    "'<nombre> <importe>€ el día <1-31> <mensual|trimestral|anual|puntual>'. " +
                    "Solo responde esa línea, sin explicaciones. Frase: $rawText"
            val req = generateContentRequest(TextPart(prompt)) {
                temperature = 0.1f
                maxOutputTokens = 64
            }
            val response = model.generateContent(req)
            val normalized = response.candidates.firstOrNull()?.text?.trim().orEmpty()
            if (normalized.isBlank()) return null
            LocalParser.parse(normalized, today).drafts.firstOrNull()?.draft
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }
}
