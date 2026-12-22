package dev.roastbook.app.ui.insights

import dev.roastbook.app.data.db.RatedCoffee
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What Insights makes of a set of ratings: averages, order, spellings, and when it names a favorite. */
class InsightsTest {
    private fun coffee(
        overall: Float, origin: String? = null, process: String? = null, roaster: String? = null, roast: String? = null, buyAgain: Boolean = false,
    ) = RatedCoffee(roaster, origin, process, roast, overall, buyAgain)

    private fun Insights.of(trait: Trait) = breakdowns.single { it.trait == trait }

    @Test fun nothingRatedSaysNothing() = assertNull(Insights.from(emptyList()))

    @Test fun aValueTriedTwiceGetsAnAverageAndOneTriedOnceIsOnlyNamed() {
        val i = Insights.from(listOf(coffee(5f, "Ethiopia"), coffee(4f, "Ethiopia"), coffee(2f, "Peru"), coffee(3f, "Kenya")))!!
        assertEquals(listOf(TraitAverage("Ethiopia", 4.5f, 2)), i.of(Trait.ORIGIN).averages)
        assertEquals(listOf("Kenya", "Peru"), i.of(Trait.ORIGIN).ratedOnce)
        assertEquals(4, i.rated)
        assertEquals(3.5f, i.average, 0.001f)
    }

    @Test fun theBestAverageComesFirstAndMoreCoffeesBreakATie() {
        val i = Insights.from(
            listOf(3f, 3f).map { coffee(it, process = "Honey") } + listOf(4f, 4f).map { coffee(it, process = "Natural") } +
                listOf(4f, 4f, 4f).map { coffee(it, process = "Washed") },
        )!!
        assertEquals(listOf("Washed", "Natural", "Honey"), i.of(Trait.PROCESS).averages.map { it.label })
    }

    @Test fun roastLevelsRunFromLightToDarkHoweverTheyAreWritten() {
        val levels = listOf("Dark", "Medium-dark", "medium", "Light Medium", "Light roast", "Omni")
        val i = Insights.from(levels.flatMap { listOf(coffee(4f, roast = it), coffee(3f, roast = it)) })!!
        assertEquals(listOf("Light roast", "Light Medium", "medium", "Medium-dark", "Dark", "Omni"), i.of(Trait.ROAST_LEVEL).averages.map { it.label })
        assertEquals(listOf("Light", "Dark"), Insights.from(listOf(coffee(4f, roast = "Dark"), coffee(4f, roast = "Light")))!!.of(Trait.ROAST_LEVEL).ratedOnce)
    }

    @Test fun oneThingSpelledTwoWaysIsOneThingUnderItsUsualSpelling() {
        val i = Insights.from(listOf(coffee(5f, process = "washed "), coffee(4f, process = "Washed"), coffee(3f, process = "Washed")))!!
        assertEquals(listOf(TraitAverage("Washed", 4f, 3)), i.of(Trait.PROCESS).averages)
    }

    @Test fun aTraitNobodyFilledInIsLeftOut() {
        val i = Insights.from(listOf(coffee(5f, "Ethiopia", roaster = "  "), coffee(4f, "Ethiopia")))!!
        assertEquals(listOf(Trait.ORIGIN), i.breakdowns.map { it.trait })
    }

    @Test fun aFavoriteNeedsThreeCoffeesAndAClearLeadOverEverythingElse() {
        val others = List(6) { coffee(3.5f, "Brazil") }
        assertEquals("Ethiopia", Insights.from(others + List(3) { coffee(5f, "Ethiopia") })!!.favorite?.value?.label)
        assertNull("two cups are luck", Insights.from(others + List(2) { coffee(5f, "Ethiopia") })!!.favorite)
        assertNull("a hair above average", Insights.from(others + List(3) { coffee(3.7f, "Ethiopia") })!!.favorite)
        assertNull("nothing to be better than", Insights.from(List(5) { coffee(5f, "Ethiopia") })!!.favorite)
    }

    @Test fun theSentenceNeverNamesWhatItsOwnCardRanksSecond() {
        val low = List(6) { coffee(3f, "Brazil") }
        val ethiopia = List(3) { coffee(4.6f, "Ethiopia") }
        assertEquals("Ethiopia", Insights.from(low + ethiopia)!!.favorite?.value?.label)
        assertNull("Kenya leads the card on two coffees", Insights.from(low + ethiopia + List(2) { coffee(5f, "Kenya") })!!.favorite)
        assertNull("both show 4.6", Insights.from(low + ethiopia + List(3) { coffee(4.56f, "Kenya") })!!.favorite)
        assertNull("a tie has no best", Insights.from(low + ethiopia + List(3) { coffee(4.6f, "Kenya") })!!.favorite)
    }

    @Test fun aRoastSpelledTwoWaysIsNeverCalledTheFavorite() {
        val i = Insights.from(List(3) { coffee(4.8f, roast = "Light roast") } + List(5) { coffee(3f, roast = "Light") })!!
        assertEquals(2, i.of(Trait.ROAST_LEVEL).averages.size)
        assertNull("light roasts are both the best and the worst here", i.favorite)
    }

    @Test fun lettersOutsideEnglishKeepTheirCaseAsTheJournalsFilterDoes() {
        val i = Insights.from(listOf(coffee(5f, "Côte d'Ivoire"), coffee(4f, "CÔTE D'IVOIRE")))!!
        assertEquals("the filter would not find both", 2, i.of(Trait.ORIGIN).ratedOnce.size)
    }

    @Test fun theStrongestFavoriteWinsAcrossTraits() {
        val i = Insights.from(
            List(3) { coffee(4.4f, "Ethiopia", "Washed") } + List(3) { coffee(5f, "Colombia", "Natural", roaster = "Larkmoor") } +
                List(6) { coffee(2.5f, "Colombia", "Washed", roaster = "Northwind", buyAgain = true) },
        )!!
        assertEquals(5f, i.favorite!!.value.average, 0f)
        assertEquals(6, i.buyAgain)
    }
}
