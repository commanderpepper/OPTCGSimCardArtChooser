package commanderpepper.optcgsimcardartchooser.catalog.conversion

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries

/**
 * Moves data out of the folder versions up to 1.0.3 used on Windows, which is also the app's install folder,
 * into [AppDirectories.data]. Only the app's own data entries move; the installed program stays.
 * Never overwrites: anything already in the new folder wins, and a clashing old file is left where it was.
 */
object LegacyDataMigration {

    /** Everything the app has ever kept in its data or cache folder. */
    val DATA_ENTRIES = listOf("selections.json", "backups", "converted", "custom", "downloads", "thumbnails")

    fun migrate(legacy: Path?, dirs: AppDirectories) {
        if (legacy == null || !legacy.isDirectory()) return
        val target = dirs.data.toAbsolutePath().normalize()
        if (legacy.toAbsolutePath().normalize() == target) return
        for (entry in DATA_ENTRIES) {
            val from = legacy.resolve(entry)
            if (!from.exists()) continue
            try {
                moveMerging(from, target.resolve(entry))
            } catch (_: Exception) {
                // Best effort: whatever didn't move stays in the old folder and is tried again next launch.
            }
        }
    }

    private fun moveMerging(from: Path, to: Path) {
        if (!to.exists()) {
            to.parent.createDirectories()
            try {
                Files.move(from, to, StandardCopyOption.ATOMIC_MOVE)
                return
            } catch (_: Exception) {
                // Different volume or a locked file: fall through to moving piece by piece.
            }
        }
        if (from.isDirectory()) {
            if (to.exists() && !to.isDirectory()) return
            to.createDirectories()
            from.listDirectoryEntries().forEach { moveMerging(it, to.resolve(it.fileName.toString())) }
            if (from.listDirectoryEntries().isEmpty()) from.deleteIfExists()
        } else if (!to.exists()) {
            from.copyTo(to)
            from.deleteIfExists()
        }
    }
}
