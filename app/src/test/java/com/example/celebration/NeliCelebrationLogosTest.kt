package com.example.celebration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeliCelebrationLogosTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        NeliCelebrationEngine.initialize(context)
        NeliCelebrationEngine.restoreOriginalAppearance(context)
    }

    @Test
    fun easterSundayAndGoodFridayShowEasterLogoEveryYear() {
        // 2026 Easter Sunday = April 5; 2027 Easter Sunday = March 28
        NeliCelebrationEngine.applySimulation(
            context,
            CelebrationSimulationConfig(enabled = true, countryIso = "TZ", year = 2026, month = 4, day = 5)
        )
        assertEquals(CelebrationThemeId.EASTER, NeliCelebrationEngine.state.value.effectiveLogoId)
        assertEquals(R.drawable.img_neli_logo_easter, resolveCelebrationLogoDrawableRes(NeliCelebrationEngine.state.value.effectiveLogoId))

        NeliCelebrationEngine.applySimulation(
            context,
            CelebrationSimulationConfig(enabled = true, countryIso = "TZ", year = 2027, month = 3, day = 28)
        )
        assertEquals(CelebrationThemeId.EASTER, NeliCelebrationEngine.state.value.effectiveLogoId)
        assertEquals(R.drawable.img_neli_logo_easter, resolveCelebrationLogoDrawableRes(NeliCelebrationEngine.state.value.effectiveLogoId))
    }

    @Test
    fun christmasNewYearValentineEidMaulidTanzaniaDiwaliResolveDedicatedLogos() {
        val cases = listOf(
            Triple(Triple(2026, 12, 25), "TZ", CelebrationThemeId.CHRISTMAS to R.drawable.img_neli_logo_christmas),
            Triple(Triple(2027, 1, 1), "TZ", CelebrationThemeId.NEW_YEAR to R.drawable.img_neli_logo_new_year),
            Triple(Triple(2026, 2, 14), "TZ", CelebrationThemeId.VALENTINE to R.drawable.img_neli_logo_valentine),
            Triple(Triple(2026, 3, 20), "TZ", CelebrationThemeId.EID to R.drawable.img_neli_logo_eid),
            Triple(Triple(2026, 8, 25), "TZ", CelebrationThemeId.MAULID to R.drawable.img_neli_logo_maulid),
            Triple(Triple(2026, 12, 9), "TZ", CelebrationThemeId.TANZANIA_INDEPENDENCE to R.drawable.img_neli_logo_tanzania),
            Triple(Triple(2026, 11, 8), "TZ", CelebrationThemeId.DIWALI to R.drawable.img_neli_logo_diwali)
        )
        for ((ymd, iso, expected) in cases) {
            NeliCelebrationEngine.applySimulation(
                context,
                CelebrationSimulationConfig(enabled = true, countryIso = iso, year = ymd.first, month = ymd.second, day = ymd.third)
            )
            val state = NeliCelebrationEngine.state.value
            assertEquals("Failed logo theme for $ymd ($iso)", expected.first, state.effectiveLogoId)
            assertEquals("Failed drawable res for $ymd ($iso)", expected.second, resolveCelebrationLogoDrawableRes(state.effectiveLogoId))
            assertTrue(hasDedicatedSeasonalLogoDrawable(state.effectiveLogoId))
        }
    }

    @Test
    fun normalDayAndNonSpecificHolidaysRestoreDefaultLogo() {
        // Normal day (July 15) -> DEFAULT original NeliPlay logo
        NeliCelebrationEngine.applySimulation(
            context,
            CelebrationSimulationConfig(enabled = true, countryIso = "TZ", year = 2026, month = 7, day = 15)
        )
        assertEquals(CelebrationThemeId.DEFAULT, NeliCelebrationEngine.state.value.effectiveLogoId)
        assertEquals(R.drawable.neli_brand_logo_official, resolveCelebrationLogoDrawableRes(NeliCelebrationEngine.state.value.effectiveLogoId))
        assertFalse(hasDedicatedSeasonalLogoDrawable(NeliCelebrationEngine.state.value.effectiveLogoId))

        // Children's Day (June 1) must NOT show the "Happy Easter" cross logo!
        NeliCelebrationEngine.applySimulation(
            context,
            CelebrationSimulationConfig(enabled = true, countryIso = "TZ", year = 2026, month = 6, day = 1)
        )
        assertEquals(CelebrationThemeId.DEFAULT, NeliCelebrationEngine.state.value.effectiveLogoId)

        // Tanzania Union Day (April 26) must NOT show the "December 9th" logo!
        NeliCelebrationEngine.applySimulation(
            context,
            CelebrationSimulationConfig(enabled = true, countryIso = "TZ", year = 2026, month = 4, day = 26)
        )
        assertEquals(CelebrationThemeId.DEFAULT, NeliCelebrationEngine.state.value.effectiveLogoId)
    }
}
