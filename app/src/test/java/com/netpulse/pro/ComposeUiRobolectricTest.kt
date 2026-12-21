package com.netpulse.pro

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposeUiRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun simpleModeAndProMode_fullNavigationAndTogglesWithoutCrash() {
        // 1. Default Simple Mode (Persian RTL) renders 4 tabs + live transparency card
        composeRule.onNodeWithText("تقویت").assertIsDisplayed()
        composeRule.onNodeWithText("نقشه خانه").assertIsDisplayed()
        composeRule.onNodeWithText("آنتن‌یاب").assertIsDisplayed()
        composeRule.onNodeWithText("سرعت").assertIsDisplayed()

        // Scroll Simple Home to verify live transparency card & domestic protection toggle
        composeRule.onNodeWithTag("simple_home_list")
            .performScrollToNode(hasText("الان دقیقاً چه اتفاقی می‌افتد؟"))
        composeRule.onNodeWithText("الان دقیقاً چه اتفاقی می‌افتد؟").assertIsDisplayed()

        composeRule.onNodeWithTag("simple_home_list")
            .performScrollToNode(hasText("حفاظت خودکار نت داخلی و بانک‌ها"))
        composeRule.onNodeWithText("حفاظت خودکار نت داخلی و بانک‌ها").assertIsDisplayed()

        // 2. Navigate Simple Mode tabs: نقشه خانه -> آنتن‌یاب -> سرعت
        composeRule.onNodeWithText("نقشه خانه").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            try {
                composeRule.onNodeWithText("کجای خانه آنتن بهتر است؟").assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }
        composeRule.onNodeWithTag("home_signal_map_list")
            .performScrollToNode(hasText("پذیرایی"))
        composeRule.onNodeWithText("پذیرایی").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("اتاق خواب").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ثبت آنتن همین نقطه", substring = true)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithText("آنتن‌یاب").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            try {
                composeRule.onNodeWithText("آنتن سیم‌کارت").assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }
        composeRule.onNodeWithText("آنتن وای‌فای").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("سرعت").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            try {
                composeRule.onNodeWithText("سرعت فعلی").assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }
        composeRule.onNodeWithTag("simple_speed_list")
            .performScrollToNode(hasText("ترکیب هم‌زمان وای‌فای + سیم‌کارت"))
        composeRule.onNodeWithText("ترکیب هم‌زمان وای‌فای + سیم‌کارت").assertIsDisplayed()

        // 3. Switch to Pro Mode via TopAppBar button ("تخصصی")
        composeRule.onNodeWithText("تخصصی").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            try {
                composeRule.onNodeWithText("داشبورد").assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }

        // 4. Verify all 5 Pro Mode tabs render and navigate cleanly
        composeRule.onNodeWithText("داشبورد").assertIsDisplayed()
        composeRule.onNodeWithText("رادار آنتن").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SmartDNS").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("تست سرعت").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("توربو لینک").performClick()
        composeRule.waitForIdle()

        // 5. Switch language FA -> EN and back to Simple Mode ("Simple")
        composeRule.onNodeWithText("EN").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            try {
                composeRule.onNodeWithText("Simple").assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }
        composeRule.onNodeWithText("Simple").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            try {
                composeRule.onNodeWithText("Boost").assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }

        composeRule.onNodeWithText("Boost").assertIsDisplayed()
        composeRule.onNodeWithText("Home Map").assertIsDisplayed()
        composeRule.onNodeWithText("Signal").assertIsDisplayed()
        composeRule.onNodeWithText("Speed").assertIsDisplayed()
    }
}
