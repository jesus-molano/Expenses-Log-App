package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.ExpenseDetails
import dev.jesusmolano.expenselog.core.model.PaymentMethod
import java.net.URI

enum class CommitmentKind { ACTIVE, ENDING, ENDED }

data class CommitmentStatus(
    val kind: CommitmentKind,
    val endDate: String,
    val daysLeft: Int,
)

object ExpenseDetailsHelper {
    const val NOTES_MAX_LENGTH = 1000
    const val PAYMENT_METHOD_DETAIL_MAX_LENGTH = 40
    const val CANCELLATION_URL_MAX_LENGTH = 500
    const val COMMITMENT_HINT_DAYS = 30

    private val schemePattern = Regex("^[a-zA-Z][a-zA-Z\\d+.-]*:")
    private val domainPattern = Regex("^[\\p{L}\\d-]+(\\.[\\p{L}\\d-]+)+([/?#:]|\$)")

    fun normalizeCancellationUrl(value: String?): String? {
        if (value == null) return null
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed.length > CANCELLATION_URL_MAX_LENGTH || trimmed.any { it.isWhitespace() }) {
            return null
        }
        val hasScheme = schemePattern.containsMatchIn(trimmed)
        if (!hasScheme && !domainPattern.containsMatchIn(trimmed)) return null
        return runCatching {
            val uri = URI(if (hasScheme) trimmed else "https://$trimmed")
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host ?: return null
            if (!host.contains('.') && host != "localhost") return null
            uri.toString()
        }.getOrNull()
    }

    fun isValidCancellationUrlInput(value: String): Boolean = value.trim().isEmpty() || normalizeCancellationUrl(value) != null

    private fun cleanText(
        value: String?,
        maxLength: Int,
    ): String? =
        value
            ?.trim()
            ?.take(maxLength)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun sanitize(
        notes: String?,
        cancellationUrl: String?,
        commitmentEndDate: String?,
        paymentMethod: PaymentMethod?,
        paymentMethodDetail: String?,
    ): ExpenseDetails {
        val cleanedDetail = cleanText(paymentMethodDetail, PAYMENT_METHOD_DETAIL_MAX_LENGTH)
        val effectiveMethod = paymentMethod ?: if (cleanedDetail != null) PaymentMethod.OTHER else null
        return ExpenseDetails(
            notes = cleanText(notes, NOTES_MAX_LENGTH),
            cancellationUrl = normalizeCancellationUrl(cancellationUrl),
            commitmentEndDate = Calendar.normalizeDateOnly(commitmentEndDate),
            paymentMethod = effectiveMethod,
            paymentMethodDetail = cleanedDetail,
        )
    }

    fun commitmentStatus(
        commitmentEndDate: String?,
        today: String,
    ): CommitmentStatus? {
        val endDate = Calendar.normalizeDateOnly(commitmentEndDate) ?: return null
        val daysLeft = Calendar.daysBetween(today, endDate)
        val kind =
            when {
                daysLeft < 0 -> CommitmentKind.ENDED
                daysLeft <= COMMITMENT_HINT_DAYS -> CommitmentKind.ENDING
                else -> CommitmentKind.ACTIVE
            }
        return CommitmentStatus(kind, endDate, daysLeft)
    }
}
