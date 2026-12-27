package dev.jesusmolano.expenselog

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppNavigationInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun navigatesTabsOpensSettingsAndAddExpenseSheet() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ahorro").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ahorrado este mes").assertIsDisplayed()

        composeRule.onNodeWithText("Previsión").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Apartar cada mes (provisión)").assertIsDisplayed()

        composeRule.onNodeWithText("Mes").performClick()
        composeRule.waitForIdle()

        // Abre Ajustes y cierra con atrás.
        composeRule.onNodeWithContentDescription("Ajustes").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Paleta Noctalia").fetchSemanticsNodes().isNotEmpty()
        }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Paleta Noctalia").fetchSemanticsNodes().isEmpty()
        }

        // Abre hoja de alta desde el FAB.
        composeRule.onNodeWithContentDescription("Nuevo gasto").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Nuevo gasto").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
