package commanderpepper.optcgsimcardartchooser.cards

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * Lets the user pause or stop a run of changes, one card at a time. The run calls [awaitResumed] before each
 * card, so both take effect between cards: the card being written finishes first and none is left half-copied.
 * Stopping keeps the cards already changed; it doesn't undo them.
 */
class PauseGate {
    private enum class Mode { Running, Paused, Stopped }

    private val mode = MutableStateFlow(Mode.Running)

    /** Readies the gate for a new run. */
    fun reset() { mode.value = Mode.Running }

    fun pause() { if (mode.value == Mode.Running) mode.value = Mode.Paused }

    fun resume() { if (mode.value == Mode.Paused) mode.value = Mode.Running }

    /** Ends the run before its next card, even while paused. */
    fun stop() { mode.value = Mode.Stopped }

    /** True to go on with the next card (waiting while paused); false once stopped. */
    suspend fun awaitResumed(): Boolean = mode.first { it != Mode.Paused } == Mode.Running
}
