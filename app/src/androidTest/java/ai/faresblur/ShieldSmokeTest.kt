package ai.faresblur

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Run on a fresh debug install or emulator. The shield is the landing tab and
 * the blur tab must be reachable; neither needs a permission grant to render.
 */
@RunWith(AndroidJUnit4::class)
class ShieldSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun shieldAndBlurTabsBothRender() {
        compose.onNodeWithTag("nav_shield").assertIsDisplayed()
        compose.onNodeWithTag("nav_blur").performClick()
        compose.onNodeWithTag("nav_blur").assertIsDisplayed()
        compose.onNodeWithTag("nav_settings").performClick()
        compose.onNodeWithTag("nav_settings").assertIsDisplayed()
    }
}
