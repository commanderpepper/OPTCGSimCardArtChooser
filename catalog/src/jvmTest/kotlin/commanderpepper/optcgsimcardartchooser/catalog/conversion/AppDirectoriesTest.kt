package commanderpepper.optcgsimcardartchooser.catalog.conversion

import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppDirectoriesTest {

    private val home = Path("C:/Users/someone")
    private val windowsEnv = mapOf(
        "LOCALAPPDATA" to "C:/Users/someone/AppData/Local",
        "APPDATA" to "C:/Users/someone/AppData/Roaming",
    )
    private val apps = listOf(AppDirectories.APP, AppDirectories.APP + "-Debug")

    @Test
    fun debugVersionUsesItsOwnFolders() {
        val release = AppDirectories.forCurrentHost(AppDirectories.APP)
        val debug = AppDirectories.forCurrentHost(AppDirectories.APP + "-Debug")
        assertNotEquals(release.data, debug.data)
        assertNotEquals(release.cache, debug.cache)
        assertFalse(debug.data.startsWith(release.data))
        assertEquals("OPTCGSimCardArtChooser-Debug", debug.data.fileName.toString())
    }

    @Test
    fun testsRunAsTheReleaseVersion() {
        // Only the app's run tasks set the flavor; tests and installers don't.
        assertFalse(AppFlavor.isDebug)
        assertEquals(AppDirectories.APP, AppDirectories.forCurrentHost().data.fileName.toString())
    }

    /** The per-user MSI deletes its install folder on every update, which is how 1.0.3 lost everyone's backups. */
    @Test
    fun windowsDataIsNotInTheInstallFolder() {
        val installFolder = AppDirectories.windowsInstallFolder(home, windowsEnv::get, installerPackageName())
        for (app in apps) {
            val dirs = AppDirectories.forHost("Windows 11", home, windowsEnv::get, app)
            assertFalse(dirs.data.startsWith(installFolder), "$app data is inside the install folder: ${dirs.data}")
            assertFalse(dirs.cache.startsWith(installFolder), "$app cache is inside the install folder: ${dirs.cache}")
            assertFalse(installFolder.startsWith(dirs.data), "the install folder is inside $app data")
            assertEquals(Path("C:/Users/someone/AppData/Roaming/$app"), dirs.data)
        }
    }

    @Test
    fun windowsFallsBackToTheUsualFoldersWithoutEnvironmentVariables() {
        val dirs = AppDirectories.forHost("Windows 11", home, { null }, AppDirectories.APP)
        assertEquals(home.resolve("AppData/Roaming/OPTCGSimCardArtChooser"), dirs.data)
        assertFalse(dirs.data.startsWith(AppDirectories.windowsInstallFolder(home, { null })))
    }

    @Test
    fun macDataIsNotInsideTheAppBundle() {
        val mac = Path("/Users/someone")
        for (app in apps) {
            val dirs = AppDirectories.forHost("Mac OS X", mac, { null }, app)
            for (dir in listOf(dirs.data, dirs.cache)) {
                assertFalse(dir.startsWith(Path("/Applications")), "$dir is under /Applications")
                assertFalse(dir.startsWith(mac.resolve("Applications")), "$dir is under ~/Applications")
            }
        }
    }

    @Test
    fun onlyWindowsHasAnOldDataFolderToMoveFrom() {
        val legacy = assertNotNull(AppDirectories.legacyDataFolder("Windows 11", home, windowsEnv::get, AppDirectories.APP))
        assertEquals(Path("C:/Users/someone/AppData/Local/OPTCGSimCardArtChooser"), legacy)
        assertNotEquals(legacy, AppDirectories.forHost("Windows 11", home, windowsEnv::get, AppDirectories.APP).data)
        assertNull(AppDirectories.legacyDataFolder("Mac OS X", home, { null }, AppDirectories.APP))
    }

    /**
     * The install folder's name comes from packageName in the installer config; read it from there so renaming
     * the package can't quietly put the install folder back on top of the data.
     */
    private fun installerPackageName(): String {
        val buildFile = generateSequence(Path("").toAbsolutePath()) { it.parent }
            .map { it.resolve("desktopApp/build.gradle.kts") }
            .firstOrNull { it.toFile().isFile }
        val script = assertNotNull(buildFile, "desktopApp/build.gradle.kts not found").readText()
        assertTrue("perUserInstall = true" in script, "installer is no longer per user; revisit windowsInstallFolder")
        val name = Regex("""packageName\s*=\s*"([^"]+)"""").find(script)?.groupValues?.get(1)
        return assertNotNull(name, "packageName not found in desktopApp/build.gradle.kts")
    }
}
