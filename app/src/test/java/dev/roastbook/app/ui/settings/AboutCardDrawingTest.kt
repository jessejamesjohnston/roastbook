package dev.roastbook.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.roastbook.app.R
import dev.roastbook.app.ui.theme.RoastbookTheme
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What the About card draws at its end edge, read back from the rendered pixels: the weekly switch
 * ends where the open-in-browser arrows end. The layout boxes can agree while the drawing does not,
 * because a Material icon's glyph sits inside its box with a margin and the switch's track does not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h1600dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutCardDrawingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun str(id: Int) = compose.activity.getString(id)

    /** The rightmost pixel column in [band] (card coordinates) that differs from the card's own color. */
    private fun drawnEnd(px: PixelMap, band: Rect, card: Color): Int {
        fun differs(c: Color) = abs(c.red - card.red) > 0.08f || abs(c.green - card.green) > 0.08f || abs(c.blue - card.blue) > 0.08f
        for (x in band.right.toInt() - 1 downTo band.left.toInt()) {
            for (y in band.top.toInt() until band.bottom.toInt()) if (differs(px[x, y])) return x
        }
        error("nothing drawn in $band")
    }

    private fun theSwitchEndsWhereTheArrowsEnd(dark: Boolean, on: Boolean) {
        var card = Color.Unspecified
        compose.setContent {
            RoastbookTheme(darkTheme = dark) {
                card = MaterialTheme.colorScheme.surfaceContainer
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.width(400.dp).padding(16.dp).testTag("card")) { AboutCard(version = "1.0", onLicenses = {}, weeklyCheck = on) }
                }
            }
        }
        val origin = compose.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot
        fun bounds(description: String): Rect =
            compose.onNode(hasContentDescription(description, substring = true) and hasClickAction()).fetchSemanticsNode().boundsInRoot
                .translate(-origin.left, -origin.top)
        val px = compose.onNodeWithTag("card").captureToImage().toPixelMap()
        val arrow = drawnEnd(px, bounds(str(R.string.about_source)), card)
        val switch = drawnEnd(px, bounds(str(R.string.update_weekly)), card)
        val density = compose.activity.resources.displayMetrics.density
        assertTrue("the switch is drawn to ${(switch - arrow) / density}dp past the arrows' end (switch $switch, arrow $arrow)",
            abs(switch - arrow) <= 1)
    }

    @Test fun offInLightTheSwitchEndsWhereTheArrowsEnd() = theSwitchEndsWhereTheArrowsEnd(dark = false, on = false)
    @Test fun onInDarkTheSwitchEndsWhereTheArrowsEnd() = theSwitchEndsWhereTheArrowsEnd(dark = true, on = true)
}
