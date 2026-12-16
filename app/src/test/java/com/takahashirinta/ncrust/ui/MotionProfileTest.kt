package com.takahashirinta.ncrust.ui

import androidx.compose.animation.core.LinearEasing
import com.takahashirinta.ncrust.ui.i18n.languagePresets
import com.takahashirinta.ncrust.ui.motion.MotionProfile
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionProfileTest {
    @Test fun absentAndUnknownPreferencesUseElegantPacing() {
        assertSame(MotionProfile.ELEGANT, MotionProfile.Default)
        for (id in listOf(null, "", "legacy", "0")) {
            assertSame(MotionProfile.ELEGANT, MotionProfile.fromId(id))
        }
    }

    @Test fun eachProfileHasAStablePersistenceId() {
        val expected = mapOf(
            "elegant" to MotionProfile.ELEGANT,
            "standard" to MotionProfile.STANDARD,
            "fast" to MotionProfile.FAST,
        )
        for ((id, profile) in expected) {
            assertEquals(id, profile.id)
            assertSame(profile, MotionProfile.fromId(id))
        }
    }

    @Test fun nominalPlayerDurationsMatchTheIntegrationContract() {
        assertEquals(listOf(520, 400, 280), durations(MotionTransition.PlayerExpand))
        assertEquals(listOf(420, 320, 220), durations(MotionTransition.PlayerRetarget))
        assertEquals(listOf(340, 260, 180), durations(MotionTransition.PlayerCollapse))
        assertEquals(listOf(320, 250, 170), durations(MotionTransition.ContentFade))
    }

    @Test fun everyTransitionIsSlowerInElegantThanStandardAndFast() {
        for (transition in MotionTransition.entries) {
            val (elegant, standard, fast) = durations(transition)
            assertTrue("$transition: $elegant > $standard > $fast > 0", elegant > standard && standard > fast && fast > 0)
        }
    }

    @Test fun tweenUsesNominalDurationAndLeavesEasingAndStaggerToCaller() {
        val spec = MotionProfile.FAST.tween<Float>(MotionTransition.ContentFade, easing = LinearEasing, delayMillis = 40)
        assertEquals(170, spec.durationMillis)
        assertEquals(40, spec.delay)
        assertSame(LinearEasing, spec.easing)
    }

    @Test fun everyRuntimeLanguageLabelsAllThreeDistinctProfiles() {
        for (language in languagePresets) {
            val strings = language.strings
            val labels = setOf(strings.motionElegant, strings.motionStandard, strings.motionFast)
            assertTrue(language.code, strings.motionSectionTitle.isNotBlank())
            assertEquals(language.code, 3, labels.size)
            assertTrue(language.code, labels.all(String::isNotBlank))
        }
    }

    private fun durations(transition: MotionTransition) =
        listOf(MotionProfile.ELEGANT, MotionProfile.STANDARD, MotionProfile.FAST).map { it.durationMillis(transition) }
}
