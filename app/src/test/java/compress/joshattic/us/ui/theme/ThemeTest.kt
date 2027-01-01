package compress.joshattic.us.ui.theme

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import compress.joshattic.us.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "notnight")
class ThemeTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun lightLaunchWindowMatchesComposeBackground() {
        val background = CompressorLightGreenBackground.toArgb()
        assertEquals(background, application.getColor(R.color.window_background))
        assertEquals(background, application.launchTheme().attributeColor(android.R.attr.windowBackground))
        assertEquals(background, application.launchTheme().attributeColor(android.R.attr.windowSplashScreenBackground))
    }

    @Test
    fun nightLaunchWindowMatchesComposeBackground() {
        RuntimeEnvironment.setQualifiers("+night")
        val background = CompressorDarkGreenBackground.toArgb()
        assertEquals(background, application.getColor(R.color.window_background))
        assertEquals(background, application.launchTheme().attributeColor(android.R.attr.windowBackground))
        assertEquals(background, application.launchTheme().attributeColor(android.R.attr.windowSplashScreenBackground))
    }

    @Test
    fun splashUsesBrandGlyphInsteadOfLauncherTile() {
        assertEquals(
            R.drawable.ic_launcher_foreground,
            application.launchTheme().attributeResourceId(android.R.attr.windowSplashScreenAnimatedIcon)
        )
    }
}

private fun Context.launchTheme(): Resources.Theme = ContextThemeWrapper(this, R.style.Theme_Compressor).theme

private fun Resources.Theme.attributeColor(attribute: Int): Int {
    val styleAttributes = obtainStyledAttributes(intArrayOf(attribute))
    return try {
        styleAttributes.getColor(0, 0)
    } finally {
        styleAttributes.recycle()
    }
}

private fun Resources.Theme.attributeResourceId(attribute: Int): Int {
    val styleAttributes = obtainStyledAttributes(intArrayOf(attribute))
    return try {
        styleAttributes.getResourceId(0, 0)
    } finally {
        styleAttributes.recycle()
    }
}
