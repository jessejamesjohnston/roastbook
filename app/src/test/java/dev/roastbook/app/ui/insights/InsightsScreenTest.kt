package dev.roastbook.app.ui.insights

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import dev.roastbook.app.R
import dev.roastbook.app.data.db.RatedCoffee
import dev.roastbook.app.ui.theme.RoastbookTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Insights page: its sentence, its rows as TalkBack reads them, and one or two columns. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w412dp-h915dp")
class InsightsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val chosen = mutableListOf<Pair<Trait, String>>()
    private var backs = 0

    private val ratings = List(3) { RatedCoffee("Larkmoor", "Ethiopia", "Washed", "Light", 5f, true) } +
        List(3) { RatedCoffee("Northwind", "Brazil", "Natural", "Dark", 3f, false) } +
        RatedCoffee("Northwind", "Peru", "Natural", "Dark", 3f, false)

    private fun show(coffees: List<RatedCoffee>) = compose.setContent {
        RoastbookTheme { InsightsPage(InsightsViewModel.Loaded(Insights.from(coffees)), onBack = { backs++ }, onShow = { t, v -> chosen += t to v }) }
    }

    @Test fun theFavoriteIsOneSentenceWithItsNumbers() {
        show(ratings)
        compose.onNodeWithText("You like coffee from Ethiopia best", substring = true).assertExists()
        compose.onNodeWithText("5.0 on average across 3 coffees. Everything you've rated averages 3.9.", substring = true).assertExists()
        compose.onNodeWithText("You'd buy 3 of 7 again", substring = true).assertExists()
    }

    @Test fun aRowReadsAsOneSentenceAndOpensItsCoffees() {
        show(ratings)
        compose.onNodeWithContentDescription("Brazil, 3.0 out of 5 on average, 3 rated").assertHasClickAction().performClick()
        assertEquals(listOf(Trait.ORIGIN to "Brazil"), chosen)
        compose.onNodeWithText(context.getString(R.string.insights_rated_once, "Peru")).assertExists()
    }

    /** A process or a roast is lowercase inside the sentence, unless it is a name. */
    @Test fun theSentenceReadsAsEnglishWhateverTheLabelSays() {
        fun favorite(process: String?, roast: String?) =
            List(3) { RatedCoffee(null, null, process, roast, 5f, false) } + List(3) { RatedCoffee(null, null, "Other", "Other", 3f, false) }
        val sentences = listOf(
            favorite("Washed", null) to "You like washed coffees best",
            favorite("Swiss Water", null) to "You like Swiss Water coffees best",
            favorite("CO2 decaf", null) to "You like CO2 decaf coffees best",
            favorite(null, "Light roast") to "You like light roasts best",
        )
        var coffees by mutableStateOf(sentences.first().first)
        compose.setContent { RoastbookTheme { InsightsPage(InsightsViewModel.Loaded(Insights.from(coffees)), {}, { _, _ -> }) } }
        for ((ratings, sentence) in sentences) {
            coffees = ratings
            compose.waitForIdle()
            compose.onNodeWithText(sentence, substring = true).assertExists()
        }
    }

    @Test fun withNothingRatedThePageSaysHowToStart() {
        show(emptyList())
        compose.onNodeWithText(context.getString(R.string.insights_none_title), substring = true).assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.detail_back)).performClick()
        assertEquals(1, backs)
    }

    @Test fun withoutAClearFavoriteThePageSaysSoWithTheAverage() {
        show(ratings.take(2))
        compose.onNodeWithText("You've rated 2 coffees, 5.0 on average.", substring = true).assertExists()
    }

    @Config(qualifiers = "w1280dp-h800dp")
    @Test fun aWideWindowSetsTwoCardsAbreast() {
        show(ratings)
        val origin = compose.onNodeWithContentDescription("Ethiopia", substring = true).getBoundsInRoot()
        val process = compose.onNodeWithContentDescription("Washed", substring = true).getBoundsInRoot()
        assertEquals(origin.top.value, process.top.value, 1f)
        assertTrue("$origin then $process", process.left > origin.right)
        assertTrue(origin.width > 400.dp)
    }
}
