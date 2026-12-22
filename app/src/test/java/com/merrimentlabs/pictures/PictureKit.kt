package com.merrimentlabs.pictures

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/*
 * Reference pictures: every main screen of the app, drawn at phone, tablet and laptop size and
 * compared with the PNG checked in beside the tests. A screen can still change, but only on
 * purpose: `./gradlew :app:recordPictures` rewrites the PNGs, and someone looks at what changed
 * before committing them.
 *
 * This file is shared by the Merriment Labs apps. Each keeps an identical copy, so every app builds
 * on its own, and each app lists its own screens in its picture test. It needs nothing beyond
 * Robolectric and Compose's test library.
 */

/** A window the apps are built for, in dp. [dpi] sets how sharp its picture is. */
enum class PictureWindow(val label: String, val widthDp: Int, val heightDp: Int, val dpi: Int) {
    PHONE("phone", 412, 915, 320),

    /** A phone on its side, or a split screen: the least height a window gets. */
    PHONE_LANDSCAPE("phone-landscape", 915, 412, 240),

    /** A small phone, where large text runs out of room first. */
    SMALL_PHONE("small-phone", 360, 740, 320),

    /** A foldable opened and held upright: wide enough to look empty, too narrow for two panes. */
    FOLD("fold", 707, 823, 240),
    TABLET("tablet", 1280, 800, 240),

    /** The size the apps ask for on a laptop (1040 x 700 dp), less a 40 dp caption bar. */
    LAPTOP("laptop", 1040, 660, 240),

    /** The smallest window a laptop lets the apps have (320 x 320 dp), less its caption bar. */
    SMALLEST("smallest", 320, 280, 240),

    /** The shapes and sharpness of the README's own pictures: these are also its source. */
    README_PHONE("readme-phone", 360, 720, 480),
    README_TABLET("readme-tablet", 1280, 720, 320),
}

/** One look of a screen: window, theme and text size. Its name is the tail of the file name. */
data class Look(val window: PictureWindow, val dark: Boolean = false, val fontScale: Float = 1f) {
    val label: String = listOfNotNull(
        window.label,
        if (dark) "dark" else "light",
        "large-text".takeIf { fontScale > 1f },
    ).joinToString("-")

    companion object {
        val PHONE = listOf(Look(PictureWindow.PHONE), Look(PictureWindow.PHONE, dark = true))
        val LARGE_TEXT = Look(PictureWindow.SMALL_PHONE, fontScale = 2f)
        val WIDE = listOf(PictureWindow.TABLET, PictureWindow.LAPTOP).flatMap { listOf(Look(it), Look(it, dark = true)) }

        /** What a main screen gets: three windows, light and dark, and the largest text. */
        val EVERY = PHONE + WIDE + LARGE_TEXT

        /** For a secondary screen or state: the phone and one wide window, light. */
        val BRIEF = listOf(Look(PictureWindow.PHONE), Look(PictureWindow.TABLET))
    }
}

/**
 * One state of one screen. [show] puts it on screen; everything it shows is invented sample data.
 */
class Shot(
    val screen: String,
    val state: String,
    val looks: List<Look> = Look.EVERY,
    val show: PictureStage.() -> Unit,
) {
    fun file(look: Look): String = "$screen/$screen-$state-${look.label}.png"

    companion object {
        /** The parameters for a `ParameterizedRobolectricTestRunner`: file name, shot, look. */
        fun cases(shots: List<Shot>): List<Array<Any>> =
            shots.flatMap { shot -> shot.looks.map { arrayOf<Any>(shot.file(it), shot, it) } }
    }
}

/** What a [Shot] can do: show content or a real activity, wait for it, tap its way to a state. */
class PictureStage(val rule: ComposeTestRule, val look: Look) : AutoCloseable {
    val context: Context = ApplicationProvider.getApplicationContext()
    private val scenarios = mutableListOf<ActivityScenario<*>>()

    /** The activity on screen, for a shot that needs to reach into it. */
    var activity: Activity? = null
        private set

    /** How long the screen plays, in the app's own time, before its picture is taken. */
    var settle: Long = SETTLE_MS

    /** Set by a screen that loads images on other threads: the picture waits until nothing changes. */
    var loadsImages = false

    fun setContent(content: @Composable () -> Unit) {
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenarios += scenario
        scenario.onActivity { activity = it; it.setContent(content = content) }
    }

    fun launch(intent: Intent) {
        val scenario = ActivityScenario.launch<Activity>(intent)
        scenarios += scenario
        scenario.onActivity { activity = it }
    }

    inline fun <reified A : Activity> launch() = launch(Intent(context, A::class.java))

    /** Moves the app's clock on by [millis], in frames, so animations and delays play out. */
    fun advance(millis: Long) {
        repeat((millis / FRAME_MS).toInt().coerceAtLeast(1)) {
            rule.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /** Waits, in real time, for work off the main thread (a database, preferences) to reach the screen. */
    fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + WAIT_SECONDS * 1_000_000_000L
        while (!condition()) {
            check(System.nanoTime() < deadline) { "$what did not appear within $WAIT_SECONDS s" }
            advance(FRAME_MS)
            Thread.sleep(2)
        }
    }

    fun waitFor(matcher: SemanticsMatcher) =
        waitFor(matcher.description) { rule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }

    fun waitForText(text: String, ignoreCase: Boolean = false) = waitFor(hasText(text, substring = true, ignoreCase = ignoreCase))

    /** Waits for something read as any of [descriptions]. */
    fun waitForLabel(vararg descriptions: String) =
        waitFor(descriptions.map { hasContentDescription(it, substring = true) }.reduce { a, b -> a or b })

    fun tap(text: String) {
        press(hasText(text, substring = true) and hasClickAction())
    }

    fun tapLabel(description: String) {
        press(hasContentDescription(description, substring = true) and hasClickAction())
    }

    /** Fills the first text field, without putting a blinking cursor in it. */
    fun type(text: String) {
        waitFor(hasSetTextAction())
        rule.onAllNodes(hasSetTextAction()).onFirst().performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }
        advance(SETTLE_MS)
    }

    /** The control's own click, without a finger: a touch would leave its ripple in the picture. */
    private fun press(matcher: SemanticsMatcher) {
        waitFor(matcher)
        rule.onAllNodes(matcher).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        advance(SETTLE_MS)
    }

    /** Scrolls the page to its end, or [nth] of several scrolling areas. */
    fun scrollToEnd(nth: Int = 0) {
        val scrollable = SemanticsMatcher("scrolls vertically") { SemanticsProperties.VerticalScrollAxisRange in it.config }
        waitFor(scrollable)
        // Lists only know their length as they are read, so ask until nothing moves.
        repeat(MAX_SCROLLS) {
            rule.onAllNodes(scrollable)[nth].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
            advance(SETTLE_MS)
        }
    }

    override fun close() = scenarios.forEach { it.close() }

    companion object {
        const val FRAME_MS = 16L
        const val SETTLE_MS = 800L
        private const val WAIT_SECONDS = 60L
        private const val MAX_SCROLLS = 3
    }
}

object PictureKit {
    /** Gradle passes both (gradle/pictures.gradle.kts); an IDE run compares with the checked-in set. */
    val DIR = File(System.getProperty("pictures.dir") ?: "src/test/pictures")
    val RECORDING = System.getProperty("pictures.record") == "true"
    private val DIFFS = File(System.getProperty("pictures.diffs") ?: "build/outputs/pictures")

    /** Color steps (of 255) a pixel may move before it counts; no pixel may move further. */
    private const val TOLERANCE = 3

    /**
     * Draws [shot] in [look] and records or compares its picture. The rule must be an empty one
     * (`createEmptyComposeRule`): the shot opens its own activity once the window size is set.
     */
    fun check(rule: ComposeTestRule, shot: Shot, look: Look) {
        val w = look.window
        RuntimeEnvironment.setQualifiers(
            "en-rUS-w${w.widthDp}dp-h${w.heightDp}dp-" +
                (if (w.widthDp > w.heightDp) "land" else "port") +
                (if (look.dark) "-night" else "-notnight") + "-${w.dpi}dpi"
        )
        RuntimeEnvironment.setFontScale(look.fontScale)
        // Settings shows the installed version: a release must not change every app's pictures.
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).versionName = "1.0.0"
        val zone = TimeZone.getDefault()
        val locale = Locale.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
        Locale.setDefault(Locale.US)
        try {
            rule.mainClock.autoAdvance = false
            PictureStage(rule, look).use { stage ->
                shot.show(stage)
                // Some drawing only starts once a first frame has told it its size.
                screenshot()
                stage.advance(stage.settle)
                compare(shot.file(look), if (stage.loadsImages) steady(stage) else screenshot())
            }
        } finally {
            TimeZone.setDefault(zone)
            Locale.setDefault(locale)
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    /** Fails when a checked-in picture belongs to no shot, so a removed screen leaves nothing behind. */
    fun assertNoStrays(shots: List<Shot>) {
        val expected = shots.flatMap { shot -> shot.looks.map(shot::file) }
        check(expected.size == expected.toSet().size) { "Two shots share a name: ${expected.groupBy { it }.filter { it.value.size > 1 }.keys}" }
        val found = DIR.walkTopDown().filter { it.extension == "png" }.map { it.relativeTo(DIR).invariantSeparatorsPath }.toList()
        val strays = found - expected.toSet()
        if (RECORDING) strays.forEach { File(DIR, it).delete() }
        else if (strays.isNotEmpty()) throw AssertionError("Pictures no shot draws: $strays. Delete them, or run ./gradlew :app:recordPictures.")
    }

    /** The screen once it has drawn the same several times in a row, with other threads given time between. */
    private fun steady(stage: PictureStage): Bitmap {
        var last = screenshot()
        var same = 0
        repeat(STEADY_TRIES) {
            Thread.sleep(STEADY_WAIT_MS)
            stage.advance(PictureStage.FRAME_MS)
            val next = screenshot()
            same = if (differing(last, next) == 0) same + 1 else 0
            if (same == STEADY_RUNS) return next
            last = next
        }
        error("The screen never stopped changing")
    }

    private const val STEADY_RUNS = 4
    private const val STEADY_TRIES = 200
    private const val STEADY_WAIT_MS = 60L

    private fun compare(name: String, now: Bitmap) {
        val file = File(DIR, name)
        val reference = if (file.isFile) BitmapFactory.decodeFile(file.path) else null
        val changed = if (reference == null) -1 else differing(reference, now)
        if (RECORDING) {
            // An unchanged picture keeps its bytes, so git shows only what moved.
            if (changed != 0) write(now, file)
            return
        }
        if (reference == null) {
            throw AssertionError("No reference picture $name. Run ./gradlew :app:recordPictures, look at it, and commit it.")
        }
        if (changed != 0) {
            val diff = File(DIFFS, name)
            write(sideBySide(reference, now), diff)
            throw AssertionError(
                "Picture changed: $name ($changed pixels)\n  reference | changed pixels | now: ${diff.path}\n" +
                    "If you meant to change this screen, run ./gradlew :app:recordPictures and look at every changed picture before committing.",
            )
        }
    }

    private fun write(picture: Bitmap, file: File) {
        file.parentFile!!.mkdirs()
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---- drawing --------------------------------------------------------------------------------

    /**
     * Every window of the app, back to front as Android stacks them, with the dim behind a dialog.
     * Drawn by the platform's own renderer, so shadows and clips look as they do on a device.
     */
    private fun screenshot(): Bitmap {
        val roots = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow && it.width > 0 && it.height > 0 }
        val display = roots.first()
        val width = display.width
        val height = display.height
        val scene = RenderNode("pictures").apply { setPosition(0, 0, width, height) }
        val canvas = scene.beginRecording()
        canvas.drawColor(Color.WHITE)
        for (root in roots) {
            val params = (root.layoutParams as? WindowManager.LayoutParams)?.takeIf { root !== display }
            if (params != null && params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                canvas.drawColor(Color.argb((params.dimAmount * 255).toInt(), 0, 0, 0))
            }
            val (x, y) = if (params == null) 0 to 0 else position(root, params, width, height)
            canvas.save()
            canvas.translate(x.toFloat(), y.toFloat())
            root.draw(canvas)
            canvas.restore()
        }
        scene.endRecording()
        return render(scene, width, height)
    }

    /** Where the window manager would put this window: Robolectric lays it out but does not place it. */
    private fun position(view: View, params: WindowManager.LayoutParams, width: Int, height: Int): Pair<Int, Int> {
        val out = android.graphics.Rect()
        Gravity.apply(
            if (params.gravity == 0) Gravity.CENTER else params.gravity,
            view.width, view.height, android.graphics.Rect(0, 0, width, height), params.x, params.y, out, View.LAYOUT_DIRECTION_LTR,
        )
        return out.left to out.top
    }

    private fun render(scene: RenderNode, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1).use { reader ->
            val renderer = HardwareRenderer()
            try {
                renderer.setSurface(reader.surface)
                // The light Android's own windows are lit by, for shadows.
                renderer.setLightSourceGeometry(width / 2f, 0f, 600f, 800f)
                renderer.setLightSourceAlpha(0.039f, 0.19f)
                renderer.setContentRoot(scene)
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                reader.acquireNextImage().use { image ->
                    val plane = image.planes[0]
                    check(plane.rowStride == width * plane.pixelStride) { "Padded rows: ${plane.rowStride} for $width px" }
                    bitmap.copyPixelsFromBuffer(plane.buffer)
                }
            } finally {
                renderer.destroy()
            }
        }
        return bitmap
    }

    // ---- comparing ------------------------------------------------------------------------------

    private fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    /** Pixels that moved, or -1 when the sizes differ. */
    private fun differing(a: Bitmap, b: Bitmap): Int {
        if (a.width != b.width || a.height != b.height) return -1
        val pa = a.pixels()
        val pb = b.pixels()
        return pa.indices.count { !same(pa[it], pb[it]) }
    }

    private fun same(a: Int, b: Int): Boolean {
        if (a == b) return true
        for (shift in 0..24 step 8) if (abs((a shr shift and 0xFF) - (b shr shift and 0xFF)) > TOLERANCE) return false
        return true
    }

    /** The reference, the changed pixels in red over a faint copy, and this run's drawing. */
    private fun sideBySide(reference: Bitmap, now: Bitmap): Bitmap {
        val gap = 16
        val w = maxOf(reference.width, now.width)
        val h = maxOf(reference.height, now.height)
        val changes = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until minOf(reference.height, now.height)) for (x in 0 until minOf(reference.width, now.width)) {
            val a = reference.getPixel(x, y)
            changes.setPixel(x, y, if (same(a, now.getPixel(x, y))) (a and 0x00FFFFFF) or 0x30000000 else CHANGED)
        }
        val out = Bitmap.createBitmap(w * 3 + gap * 2, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        listOf(reference, changes, now).forEachIndexed { i, picture -> canvas.drawBitmap(picture, ((w + gap) * i).toFloat(), 0f, null) }
        return out
    }

    private const val CHANGED = 0xFFFF0040.toInt()
}
