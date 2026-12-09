package commanderpepper.optcgsimcardartchooser.catalog.conversion

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalPathApi::class)
class LegacyDataMigrationTest {

    private val root: Path = Files.createTempDirectory("legacy-migration")

    /** The 1.0.3 layout: the installed program and the app's data share one folder. */
    private val legacy: Path = root.resolve("Local/OPTCGSimCardArtChooser")
    private val dirs = root.resolve("Roaming/OPTCGSimCardArtChooser").let { AppDirectories(data = it, cache = it) }

    @AfterTest
    fun cleanUp() = root.deleteRecursively()

    private fun write(base: Path, relative: String, text: String = relative) =
        base.resolve(relative).also { it.parent.createDirectories(); it.writeText(text) }

    private fun installOldVersion() {
        write(legacy, "OPTCGSimCardArtChooser.exe")
        write(legacy, "app/desktopApp.jar")
        write(legacy, "runtime/release")
        write(legacy, "selections.json", """{"OP05-119":"OP05-119_p6"}""")
        write(legacy, "backups/OP05/OP05-119.png")
        write(legacy, "converted/OP05/OP05-119_p6.jpg")
        write(legacy, "custom/OP18/OP18-009_custom.jpg")
        write(legacy, "downloads/OP05-119_p6.png")
        write(legacy, "thumbnails/OP05/OP05-119_small.jpg")
    }

    @Test
    fun movesTheDataOutAndLeavesTheProgram() {
        installOldVersion()
        LegacyDataMigration.migrate(legacy, dirs)

        assertEquals("""{"OP05-119":"OP05-119_p6"}""", dirs.data.resolve("selections.json").readText())
        for (file in listOf(
            "backups/OP05/OP05-119.png", "converted/OP05/OP05-119_p6.jpg", "custom/OP18/OP18-009_custom.jpg",
            "downloads/OP05-119_p6.png", "thumbnails/OP05/OP05-119_small.jpg",
        )) {
            assertTrue(dirs.data.resolve(file).exists(), "$file moved")
            assertFalse(legacy.resolve(file).exists(), "$file left the install folder")
        }
        for (file in listOf("OPTCGSimCardArtChooser.exe", "app/desktopApp.jar", "runtime/release")) {
            assertTrue(legacy.resolve(file).exists(), "$file is the installer's and stays")
            assertFalse(dirs.data.resolve(file).exists(), "$file isn't copied as data")
        }
    }

    /**
     * What the per-user MSI does on an update, in order: removing the old version deletes its whole install
     * folder (data included), then the new version is installed into a fresh one. The app only runs afterwards.
     */
    private fun installUpdate() {
        legacy.deleteRecursively()
        write(legacy, "OPTCGSimCardArtChooser.exe")
        write(legacy, "app/desktopApp.jar")
    }

    private fun launch() = LegacyDataMigration.migrate(legacy, dirs)

    /**
     * Why 1.0.3 → 1.0.4 lost data: the installer deletes the old folder before the new version first launches,
     * so the move has nothing left to rescue. The only fix for 1.0.3 users is to copy the folder before updating.
     */
    @Test
    fun theMoveCantRescueDataAnUpdateDeletesBeforeLaunch() {
        installOldVersion()
        installUpdate()
        launch()

        assertFalse(dirs.data.resolve("selections.json").exists())
        assertFalse(dirs.backups.exists())
    }

    /** From 1.0.4 on: data lives in the new folder, so updates (which only delete the install folder) keep it. */
    @Test
    fun dataInTheNewFolderSurvivesUpdates() {
        write(dirs.data, "selections.json", """{"OP18-051":"OP18-051_p1"}""")
        write(dirs.data, "backups/OP18/OP18-051.jpg")
        installUpdate()
        launch()

        repeat(2) {
            installUpdate()
            launch()
        }

        assertEquals("""{"OP18-051":"OP18-051_p1"}""", dirs.data.resolve("selections.json").readText())
        assertTrue(dirs.backups.resolve("OP18/OP18-051.jpg").exists())
    }

    /** The move does help when the new version runs before the installer, e.g. a debug build or a zip. */
    @Test
    fun launchingTheNewVersionBeforeUpdatingSavesTheData() {
        installOldVersion()
        launch()
        installUpdate()
        launch()

        assertEquals("""{"OP05-119":"OP05-119_p6"}""", dirs.data.resolve("selections.json").readText())
        assertTrue(dirs.backups.resolve("OP05/OP05-119.png").exists())
    }

    @Test
    fun neverOverwritesDataAlreadyInTheNewFolder() {
        installOldVersion()
        write(legacy, "backups/OP09/OP09-001.png", "old")
        write(dirs.data, "selections.json", """{"OP09-001":"OP09-001_p1"}""")
        write(dirs.data, "backups/OP05/OP05-119.png", "newer")

        LegacyDataMigration.migrate(legacy, dirs)

        assertEquals("""{"OP09-001":"OP09-001_p1"}""", dirs.data.resolve("selections.json").readText())
        assertEquals("newer", dirs.data.resolve("backups/OP05/OP05-119.png").readText())
        assertEquals("old", dirs.data.resolve("backups/OP09/OP09-001.png").readText(), "non-clashing backups merge in")
        assertTrue(legacy.resolve("selections.json").exists(), "a clashing old file is kept, not deleted")
        assertTrue(legacy.resolve("backups/OP05/OP05-119.png").exists())
    }

    @Test
    fun nothingToMoveIsFine() {
        LegacyDataMigration.migrate(null, dirs)
        LegacyDataMigration.migrate(legacy, dirs) // doesn't exist
        assertFalse(dirs.data.exists())
    }

    @Test
    fun runningAgainChangesNothing() {
        installOldVersion()
        LegacyDataMigration.migrate(legacy, dirs)
        LegacyDataMigration.migrate(legacy, dirs)
        assertEquals("""{"OP05-119":"OP05-119_p6"}""", dirs.data.resolve("selections.json").readText())
        assertTrue(legacy.resolve("app/desktopApp.jar").exists())
    }

    @Test
    fun theSameFolderIsLeftAlone() {
        write(dirs.data, "selections.json", "{}")
        LegacyDataMigration.migrate(dirs.data, dirs)
        assertEquals("{}", dirs.data.resolve("selections.json").readText())
    }
}
