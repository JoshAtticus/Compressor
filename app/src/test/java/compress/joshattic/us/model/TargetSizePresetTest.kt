package compress.joshattic.us.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetSizePresetTest {

    @Test
    fun testApplicable_whenPresetIsSmallerThanVideo() {
        val preset = TargetSizePreset("discord", 20f, "Discord")
        val fiveHundredMb = 500L * 1024 * 1024

        assertTrue(preset.isApplicableTo(fiveHundredMb))
    }

    @Test
    fun testNotApplicable_whenPresetWouldGrowTheVideo() {
        val preset = TargetSizePreset("whatsapp", 2048f, "WhatsApp")
        val fiveHundredMb = 500L * 1024 * 1024

        assertFalse(preset.isApplicableTo(fiveHundredMb))
    }

    @Test
    fun testNotApplicable_whenOriginalSizeIsUnknown() {
        val preset = TargetSizePreset("x_premium", 8192f, "X Premium")

        assertFalse(preset.isApplicableTo(0L))
    }
}
