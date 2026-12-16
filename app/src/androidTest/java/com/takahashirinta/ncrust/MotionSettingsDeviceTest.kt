package com.takahashirinta.ncrust

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.ui.i18n.Strings
import com.takahashirinta.ncrust.ui.i18n.getSavedLanguageCode
import com.takahashirinta.ncrust.ui.i18n.stringsForCode
import com.takahashirinta.ncrust.ui.motion.MOTION_PROFILE_KEY
import com.takahashirinta.ncrust.ui.screen.PROFILE_SETTINGS_LIST_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run on a signed-out QA installation with notification permission already granted. */
@RunWith(AndroidJUnit4::class)
class MotionSettingsDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun freshDefaultSelectionAndActivityRecreation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(!CookieManager.hasCookie(context)) { "Use a signed-out QA installation." }
        check(context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            "Grant notification permission on the QA installation before running this test."
        }
        val strings = stringsForCode(getSavedLanguageCode(context))
        val prefs = context.getSharedPreferences("ncrust_settings", Context.MODE_PRIVATE)
        val batteryPromptKey = "battery_prompt_done"
        val originalMotion = prefs.getString(MOTION_PROFILE_KEY, null)
        val originalBatteryPrompt = if (prefs.contains(batteryPromptKey)) prefs.getBoolean(batteryPromptKey, false) else null
        try {
            check(prefs.edit().remove(MOTION_PROFILE_KEY).putBoolean(batteryPromptKey, true).commit())
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                showMotionPreference(strings)
                compose.onNodeWithText(strings.motionElegant).assertIsDisplayed()
                assertFalse(prefs.contains(MOTION_PROFILE_KEY))

                choose(strings, strings.motionStandard)
                assertEquals("standard", prefs.getString(MOTION_PROFILE_KEY, null))
                choose(strings, strings.motionFast)
                assertEquals("fast", prefs.getString(MOTION_PROFILE_KEY, null))

                scenario.recreate()
                showMotionPreference(strings)
                compose.onNodeWithText(strings.motionFast).assertIsDisplayed()
                assertEquals("fast", prefs.getString(MOTION_PROFILE_KEY, null))
            }
        } finally {
            val restore = prefs.edit().putString(MOTION_PROFILE_KEY, originalMotion)
            if (originalBatteryPrompt == null) restore.remove(batteryPromptKey)
            else restore.putBoolean(batteryPromptKey, originalBatteryPrompt)
            check(restore.commit())
        }
    }

    private fun showMotionPreference(strings: Strings) {
        val profileTab = hasClickAction() and (hasText(strings.tabUser) or hasContentDescription(strings.tabUser))
        val settingsList = hasTestTag(PROFILE_SETTINGS_LIST_TAG)
        if (compose.onAllNodes(settingsList).fetchSemanticsNodes().isEmpty()) {
            compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(profileTab).fetchSemanticsNodes().size == 1 }
            compose.onNode(profileTab).performClick()
        }
        compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(settingsList).fetchSemanticsNodes().size == 1 }
        compose.onNode(settingsList).performScrollToNode(hasText(strings.motionSectionTitle))
        compose.onNodeWithText(strings.motionSectionTitle).assertIsDisplayed()
    }

    private fun choose(strings: Strings, label: String) {
        compose.onNode(hasText(strings.motionSectionTitle) and hasClickAction()).performClick()
        compose.onNodeWithText(label).performClick()
        compose.onNodeWithText(label).assertIsDisplayed()
    }
}
