// Reference pictures (src/test/pictures): the unit tests compare each screen with its checked-in
// PNG, and `./gradlew :app:recordPictures` rewrites the PNGs after a change you meant to make.
// Shared by the Merriment Labs apps; each keeps an identical copy.

/** Tells the tests where the pictures are without putting this machine's path into the cache key. */
abstract class PicturePaths : CommandLineArgumentProvider {
    @get:Internal abstract val pictures: DirectoryProperty
    @get:Internal abstract val diffs: DirectoryProperty
    @get:Input abstract val record: Property<Boolean>
    override fun asArguments() = listOf(
        "-Dpictures.dir=${pictures.get().asFile.absolutePath}",
        "-Dpictures.diffs=${diffs.get().asFile.absolutePath}",
        "-Dpictures.record=${record.get()}",
    )
}

val pictureDir = layout.projectDirectory.dir("src/test/pictures")
val diffDir = layout.buildDirectory.dir("outputs/pictures")
// The mode comes from the command line, which is part of the configuration cache key, so a cached
// configuration can't carry one mode into the other.
val recordingPictures = gradle.startParameter.taskNames.any { it.substringAfterLast(':') == "recordPictures" }

tasks.withType<Test>().configureEach {
    val paths = objects.newInstance<PicturePaths>()
    paths.pictures.set(pictureDir)
    paths.diffs.set(diffDir)
    paths.record.set(recordingPictures)
    jvmArgumentProviders.add(paths)
    inputs.files(fileTree(pictureDir) { include("**/*.png") })
        .withPropertyName("referencePictures").withPathSensitivity(PathSensitivity.RELATIVE)
    if (recordingPictures) {
        filter.includeTestsMatching("*PicturesTest")
        // The PNGs are what this run makes, so it always runs.
        outputs.upToDateWhen { false }
        outputs.cacheIf { false }
    }
}

tasks.register("recordPictures") {
    group = "verification"
    description = "Redraws the reference pictures in src/test/pictures. Look at every changed one before committing it."
    dependsOn("testDebugUnitTest")
}
