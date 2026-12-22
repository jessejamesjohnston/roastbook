package dev.roastbook.app.ui.insights

import dev.roastbook.app.data.db.RatedCoffee
import kotlin.math.roundToInt

/** What Insights compares coffees by. */
enum class Trait(val read: (RatedCoffee) -> String?) {
    ORIGIN(RatedCoffee::originCountry),
    PROCESS(RatedCoffee::process),
    ROASTER(RatedCoffee::roaster),
    ROAST_LEVEL(RatedCoffee::roastLevel),
}

/** The coffees that share one value of a trait, such as every coffee from Ethiopia. */
data class TraitAverage(val label: String, val average: Float, val count: Int)

/**
 * One trait's averages. [averages] holds the values tried at least [Insights.MIN_COFFEES] times:
 * one cup is a coffee, not a preference. The rest are named in [ratedOnce] without a score.
 */
data class Breakdown(val trait: Trait, val averages: List<TraitAverage>, val ratedOnce: List<String>)

/** The best-scoring value of its trait, when it clearly beats the person's own average too. */
data class Favorite(val trait: Trait, val value: TraitAverage)

/** What the ratings say so far: worked out from the rated coffees alone, on this device. */
data class Insights(
    val rated: Int,
    val average: Float,
    val buyAgain: Int,
    val favorite: Favorite?,
    val breakdowns: List<Breakdown>,
) {
    companion object {
        /** Coffees a value needs before it gets an average. */
        const val MIN_COFFEES = 2
        /** Coffees, and points above the overall average, a value needs to be called a favorite. */
        const val FAVORITE_COFFEES = 3
        const val FAVORITE_LEAD = 0.25f

        /** From light to dark; a level not named here comes after these. */
        private val ROASTS = listOf("light", "medium light", "medium", "medium dark", "dark")

        /** Null while nothing has been rated. */
        fun from(coffees: List<RatedCoffee>): Insights? {
            if (coffees.isEmpty()) return null
            val overall = coffees.mean()
            val breakdowns = Trait.entries.map { breakdown(it, coffees) }.filter { it.averages.isNotEmpty() || it.ratedOnce.isNotEmpty() }
            val favorite = breakdowns
                // A trait with one value has nothing to be better than.
                .filter { it.averages.size + it.ratedOnce.size > 1 }
                // Only the outright best of its own card, as the card shows it (to one decimal): the
                // sentence above the cards must agree with them.
                .mapNotNull { b ->
                    val best = b.averages.maxOfOrNull { it.average.tenths() }
                    b.averages.singleOrNull { it.average.tenths() == best }?.takeUnless { b.namesItTwice(it) }?.let { Favorite(b.trait, it) }
                }
                .filter { it.value.count >= FAVORITE_COFFEES && it.value.average - overall >= FAVORITE_LEAD }
                .maxWithOrNull(compareBy({ it.value.average }, { it.value.count }))
            return Insights(coffees.size, overall, coffees.count { it.buyAgain }, favorite, breakdowns)
        }

        private fun breakdown(trait: Trait, coffees: List<RatedCoffee>): Breakdown {
            // "Washed", "washed" and "washed " are one process; the spelling used most names it.
            val groups = coffees
                .mapNotNull { c -> trait.read(c)?.trim()?.takeIf { it.isNotEmpty() }?.let { it to c } }
                .groupBy({ (label, _) -> label.asKey() })
                .values.map { group ->
                    val label = group.groupingBy { it.first }.eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key })).first().key
                    TraitAverage(label, group.map { it.second }.mean(), group.size)
                }
            val (repeated, once) = groups.partition { it.count >= MIN_COFFEES }
            val order = if (trait == Trait.ROAST_LEVEL) compareBy(::roastRank, { it.label.lowercase() })
            else compareBy<TraitAverage>({ -it.average }, { -it.count }, { it.label.lowercase() })
            return Breakdown(trait, repeated.sortedWith(order), once.sortedWith(if (trait == Trait.ROAST_LEVEL) order else compareBy { it.label.lowercase() }).map { it.label })
        }

        /** Case folded for A to Z alone, as the database compares them, so an average opens every coffee it counts. */
        private fun String.asKey() = map { if (it in 'A'..'Z') it.lowercaseChar() else it }.joinToString("")

        /** "Medium-light" and "light medium" both sit between light and medium. */
        private fun roastRank(value: TraitAverage): Int {
            val words = value.label.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() && it != "roast" }.sorted()
            return ROASTS.indexOfFirst { it.split(' ').sorted() == words }.let { if (it >= 0) it else ROASTS.size }
        }

        /** "Light" and "Light roast" are two rows, since the journal's filter tells them apart, but one phrase in a sentence. */
        private fun Breakdown.namesItTwice(value: TraitAverage): Boolean {
            if (trait != Trait.ROAST_LEVEL || roastRank(value) == ROASTS.size) return false
            return (averages.map { it.label } + ratedOnce).count { roastRank(TraitAverage(it, 0f, 0)) == roastRank(value) } > 1
        }

        private fun Float.tenths(): Int = (this * 10).roundToInt()

        private fun List<RatedCoffee>.mean(): Float = (sumOf { it.overall.toDouble() } / size).toFloat()
    }
}
