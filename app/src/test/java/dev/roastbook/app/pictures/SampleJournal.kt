package dev.roastbook.app.pictures

import android.content.Context
import dev.roastbook.app.data.db.CoffeeDao
import dev.roastbook.app.data.db.CoffeeEntity
import dev.roastbook.app.data.db.CoffeePhotoEntity
import dev.roastbook.app.data.db.CoffeeState
import dev.roastbook.app.data.db.ExtractionSource
import dev.roastbook.app.data.db.PhotoRole
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The invented journal the reference pictures show: twelve coffees from roasters that don't exist,
 * with drawn bags (src/test/resources/bags, written by tools/screenshots/test_bags.py).
 */
object SampleJournal {
    private const val DAY = 24L * 60 * 60 * 1000

    /** Saves the first [count] coffees, logged on days counted back from [now], with their photos. */
    suspend fun fill(context: Context, dao: CoffeeDao, now: Long, count: Int = Int.MAX_VALUE) {
        val bags = JSONArray(resource("bags.json").decodeToString())
        val coffees = (0 until minOf(count, bags.length())).map { bags.getJSONObject(it) }
        dao.insertCoffees(coffees.map { it.coffee(now) })
        dao.insertPhotos(
            coffees.map { bag ->
                val id = bag.getString("slug")
                val path = "photos/$id/front.jpg"
                File(context.filesDir, path).apply { parentFile!!.mkdirs() }.writeBytes(resource("$id.webp"))
                CoffeePhotoEntity(
                    id = "$id-front", coffeeId = id, role = PhotoRole.FRONT, position = 0,
                    original = path, square = path, thumb = path, takenAt = now, addedAt = now,
                )
            }
        )
    }

    private fun resource(name: String): ByteArray =
        checkNotNull(javaClass.classLoader!!.getResourceAsStream("bags/$name")) { "no test resource bags/$name" }.use { it.readBytes() }

    private fun JSONObject.coffee(now: Long): CoffeeEntity {
        val at = now - getLong("days") * DAY
        val scores = optJSONArray("ratings")
        fun score(i: Int) = scores?.getInt(i)
        fun strings(key: String) = getJSONArray(key).let { a -> (0 until a.length()).map(a::getString) }
        fun text(key: String) = if (isNull(key)) null else getString(key)
        return CoffeeEntity(
            id = getString("slug"), createdAt = at, updatedAt = at, loggedAt = at,
            state = if (scores == null) CoffeeState.LOGGED else CoffeeState.RATED,
            roaster = getString("roaster"), coffeeName = getString("coffee_name"),
            originCountry = getString("origin_country"), region = getString("region"), producer = text("producer"),
            process = getString("process"), varietal = strings("varietal"), elevationM = getInt("elevation_m"),
            roastLevel = getString("roast_level"), bagSizeG = getInt("bag_size_g"), tastingNotes = strings("tasting_notes"),
            notes = text("notes"),
            aroma = score(0), flavor = score(1), acidity = score(2), body = score(3), finish = score(4),
            overall = scores?.let { (it.getInt(0) + it.getInt(1) + it.getInt(4)) / 3f },
            buyAgain = getBoolean("buy_again"), ratedAt = scores?.let { at + DAY },
            heroPhotoId = getString("slug") + "-front", heroSegmented = true, heroAttempts = 1,
            tintLight = getInt("tint_light"), tintDark = getInt("tint_dark"),
            accentLight = getInt("accent_light"), accentDark = getInt("accent_dark"),
            extractionSource = ExtractionSource.NANO, priceUsd = getDouble("price").toFloat(), secondLookDone = true,
        )
    }
}
