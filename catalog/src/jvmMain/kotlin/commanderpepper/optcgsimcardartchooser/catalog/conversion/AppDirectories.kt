package commanderpepper.optcgsimcardartchooser.catalog.conversion

import java.nio.file.Path
import kotlin.io.path.Path

/**
 * Where the app keeps its files, outside the sim folder so sim updates can't touch them, and outside the
 * app's install folder so installing an update or uninstalling can't delete them.
 * - [data]: kept files (converted art, backups, custom images, selections).
 * - [cache]: re-downloadable files; on macOS this is ~/Library/Caches so the OS may reclaim it.
 */
class AppDirectories(val data: Path, val cache: Path) {
    val downloads: Path get() = cache.resolve("downloads")
    val converted: Path get() = data.resolve("converted")
    val backups: Path get() = data.resolve("backups")

    fun convertedSet(setId: String): Path = converted.resolve(setId)

    companion object {
        const val APP = "OPTCGSimCardArtChooser"

        /** [app] gets [AppFlavor.suffix], so the debug version uses its own folders. */
        fun forCurrentHost(app: String = APP + AppFlavor.suffix): AppDirectories =
            forHost(System.getProperty("os.name").orEmpty(), Path(System.getProperty("user.home")), System::getenv, app)

        fun forHost(os: String, home: Path, env: (String) -> String?, app: String): AppDirectories {
            val name = os.lowercase()
            return when {
                // Roaming AppData: the per-user installer owns %LOCALAPPDATA%\<packageName> and deletes it on
                // every update, so nothing kept may live there.
                name.startsWith("windows") -> roamingAppData(home, env).resolve(app).let { AppDirectories(data = it, cache = it) }
                name.startsWith("mac") -> AppDirectories(
                    data = home.resolve("Library/Application Support/$app"),
                    cache = home.resolve("Library/Caches/$app"),
                )
                else -> AppDirectories(data = home.resolve(".local/share/$app"), cache = home.resolve(".cache/$app"))
            }
        }

        /**
         * Where Windows installs the app per user: %LOCALAPPDATA%\<packageName>, with packageName set in
         * desktopApp/build.gradle.kts to [APP]. Versions up to 1.0.3 kept their data here too.
         */
        fun windowsInstallFolder(home: Path, env: (String) -> String?, app: String = APP): Path =
            localAppData(home, env).resolve(app)

        /** Where versions up to 1.0.3 kept their data on Windows, or null on other systems. */
        fun legacyDataFolder(os: String, home: Path, env: (String) -> String?, app: String): Path? =
            if (os.lowercase().startsWith("windows")) localAppData(home, env).resolve(app) else null

        fun legacyDataFolderForCurrentHost(app: String = APP + AppFlavor.suffix): Path? =
            legacyDataFolder(System.getProperty("os.name").orEmpty(), Path(System.getProperty("user.home")), System::getenv, app)

        private fun localAppData(home: Path, env: (String) -> String?): Path =
            env("LOCALAPPDATA")?.let { Path(it) } ?: home.resolve("AppData/Local")

        private fun roamingAppData(home: Path, env: (String) -> String?): Path =
            env("APPDATA")?.let { Path(it) } ?: home.resolve("AppData/Roaming")
    }
}
