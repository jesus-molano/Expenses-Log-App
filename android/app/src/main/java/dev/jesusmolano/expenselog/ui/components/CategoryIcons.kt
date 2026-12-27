package dev.jesusmolano.expenselog.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Train
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.ui.graphics.vector.ImageVector
import dev.jesusmolano.expenselog.core.domain.Categories

/**
 * Mapeo único de nombres de icono de `:core` (`Categories.PRESETS` + extras) a iconos lineales
 * `Icons.Outlined.*` sin fondo circular ni badges decorativos.
 */
object CategoryIcons {
    val selectable: List<Pair<String, ImageVector>> =
        listOf(
            "Home" to Icons.Outlined.Home,
            "Utensils" to Icons.Outlined.Restaurant,
            "WalletCards" to Icons.AutoMirrored.Outlined.ReceiptLong,
            "Sparkles" to Icons.Outlined.AutoAwesome,
            "Car" to Icons.Outlined.DirectionsCar,
            "TrainFront" to Icons.Outlined.Train,
            "HeartPulse" to Icons.Outlined.FavoriteBorder,
            "Dumbbell" to Icons.Outlined.FitnessCenter,
            "CreditCard" to Icons.Outlined.CreditCard,
            "PiggyBank" to Icons.Outlined.Savings,
            "Gamepad2" to Icons.Outlined.SportsEsports,
            "BriefcaseBusiness" to Icons.Outlined.WorkOutline,
            "PawPrint" to Icons.Outlined.Pets,
            "User" to Icons.Outlined.PersonOutline,
            "Tag" to Icons.Outlined.Sell,
            "Bolt" to Icons.Outlined.Bolt,
            "Wifi" to Icons.Outlined.Wifi,
            "ShoppingBag" to Icons.Outlined.ShoppingBag,
            "Flight" to Icons.Outlined.Flight,
            "School" to Icons.Outlined.School,
            "Coffee" to Icons.Outlined.LocalCafe,
            "Shield" to Icons.Outlined.Shield,
        )

    private val byName: Map<String, ImageVector> = selectable.toMap()

    fun resolve(
        iconName: String?,
        categoryName: String? = null,
    ): ImageVector {
        iconName?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            byName[key]?.let { return it }
        }
        if (!categoryName.isNullOrBlank()) {
            val presetIcon = Categories.findPreset(categoryName)?.icon
            if (presetIcon != null) {
                byName[presetIcon]?.let { return it }
            }
        }
        return Icons.Outlined.Sell
    }
}
