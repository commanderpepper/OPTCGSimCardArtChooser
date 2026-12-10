package commanderpepper.optcgsimcardartchooser.simfolder

/**
 * An OPTCGSim version read from an install path, such as `1.45b` from `…\1.45b_Windows\Builds_Windows`.
 * Numbers compare part by part (1.9 < 1.10), then the letter (1.45 < 1.45a < 1.45b).
 */
internal data class SimVersion(val parts: List<Int>, val letter: String) {
    companion object {
        /** Needs at least one dot, so set codes like OP18 and plain numbers aren't mistaken for versions. */
        private val VERSION = Regex("""(?<![\d.])(\d+(?:\.\d+)+)([a-zA-Z]?)(?!\d)""")

        val ORDER: Comparator<SimVersion> = Comparator { a, b ->
            for (i in 0 until maxOf(a.parts.size, b.parts.size)) {
                val diff = a.parts.getOrElse(i) { 0 }.compareTo(b.parts.getOrElse(i) { 0 })
                if (diff != 0) return@Comparator diff
            }
            a.letter.compareTo(b.letter)
        }

        /** The version in the folder closest to the install, or null if no folder in the path has one. */
        fun of(path: String): SimVersion? =
            path.split('/', '\\').asReversed().firstNotNullOfOrNull { segment ->
                VERSION.find(segment)?.let { match ->
                    val parts = match.groupValues[1].split('.').map { it.toIntOrNull() ?: return@let null }
                    SimVersion(parts, match.groupValues[2].lowercase())
                }
            }
    }
}
