package commanderpepper.optcgsimcardartchooser.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import commanderpepper.optcgsimcardartchooser.cards.CardArt
import commanderpepper.optcgsimcardartchooser.cards.CatalogRepository
import commanderpepper.optcgsimcardartchooser.cards.CustomArt
import commanderpepper.optcgsimcardartchooser.cards.PauseGate
import commanderpepper.optcgsimcardartchooser.cards.ReapplyOutcome
import commanderpepper.optcgsimcardartchooser.simfolder.SimCardsFolder
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeState(
    /** Cards whose art was changed through the app. */
    val modifiedCount: Int = 0,
    /** Set while reapplying: (cards done, total). */
    val progress: Pair<Int, Int>? = null,
    /** Reapplying is paused between cards. */
    val isPaused: Boolean = false,
    /** Stop was clicked; reapplying ends once the card being written now is done. */
    val isStopping: Boolean = false,
    val message: String? = null,
) {
    val isReapplying: Boolean get() = progress != null
}

/** Home page actions. [reapplyAll] puts every modified card's chosen art back. */
@Inject
@ViewModelKey(HomeViewModel::class)
@ContributesIntoMap(AppScope::class)
class HomeViewModel(
    private val art: CardArt,
    private val catalogRepository: CatalogRepository,
    private val simCardsFolder: SimCardsFolder,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()

    /** Re-reads how many cards are modified; called whenever Home is shown. */
    fun refresh() {
        viewModelScope.launch {
            val count = art.appliedVariants().size
            _state.update { it.copy(modifiedCount = count) }
        }
    }

    fun reapplyAll() {
        if (_state.value.isReapplying) return
        val cardsPath = simCardsFolder.cardsPath
        if (cardsPath == null) {
            _state.update { it.copy(message = "The OPTCGSim folder isn't verified, so nothing can be reapplied.") }
            return
        }
        gate.reset()
        viewModelScope.launch {
            val selections = art.appliedVariants()
            _state.update { it.copy(progress = 0 to selections.size, isPaused = false, isStopping = false, message = null) }
            val reapplied = mutableListOf<String>()
            val unchanged = mutableListOf<String>()
            val failed = mutableListOf<String>()
            var stoppedAt: Int? = null
            try {
                val cards = catalogRepository.load().cards.associateBy { it.id }
                // One at a time: a card whose converted art is missing may need a download.
                for ((index, entry) in selections.entries.withIndex()) {
                    if (!gate.awaitResumed()) {
                        stoppedAt = index
                        break
                    }
                    val (cardId, variantId) = entry
                    val card = cards[cardId]
                    val variant = card?.let { CustomArt.resolve(it, variantId) }
                    if (card == null || variant == null) {
                        failed += "$cardId (no longer in the catalog)"
                    } else {
                        try {
                            when (art.reapply(cardsPath, card, variant)) {
                                ReapplyOutcome.Reapplied -> reapplied += cardId
                                ReapplyOutcome.AlreadyApplied -> unchanged += cardId
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failed += "$cardId (${e.message ?: "unknown error"})"
                        }
                    }
                    _state.update { it.copy(progress = index + 1 to selections.size) }
                }
                val stopped = stoppedAt?.let { "Stopped after $it of ${selections.size} ${cards(selections.size)}." }
                val done = summary(reapplied.size, unchanged.size, failed).takeUnless { stopped != null && it == NOTHING_TO_REAPPLY }
                _state.update { it.copy(message = listOfNotNull(stopped, done).joinToString(" ")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = "Couldn't reapply: ${e.message ?: "unknown error"}") }
            } finally {
                _state.update { it.copy(progress = null, isPaused = false, isStopping = false, modifiedCount = selections.size) }
            }
        }
    }

    /**
     * Abandons reapplying after the card being written now (or right away while paused). Cards already
     * reapplied stay that way; the rest can be reapplied later.
     */
    fun stopReapply() {
        if (!_state.value.isReapplying) return
        gate.stop()
        _state.update { it.copy(isPaused = false, isStopping = true) }
    }

    private val gate = PauseGate()

    /** Pauses reapplying after the card being written now; nothing happens if it isn't running. */
    fun pauseReapply() {
        if (!_state.value.isReapplying) return
        gate.pause()
        _state.update { it.copy(isPaused = true) }
    }

    fun resumeReapply() {
        gate.resume()
        _state.update { it.copy(isPaused = false) }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun summary(reapplied: Int, unchanged: Int, failed: List<String>): String = buildList {
        if (reapplied == 0 && unchanged == 0 && failed.isEmpty()) add(NOTHING_TO_REAPPLY)
        if (reapplied > 0) add("Reapplied $reapplied ${cards(reapplied)}.")
        if (unchanged > 0) add("$unchanged ${cards(unchanged)} already had ${if (unchanged == 1) "its" else "their"} art.")
        if (failed.isNotEmpty()) add("Couldn't reapply ${failed.size}: ${failed.joinToString("; ")}")
    }.joinToString(" ")

    private fun cards(n: Int) = if (n == 1) "card" else "cards"

    private companion object {
        const val NOTHING_TO_REAPPLY = "No modified cards to reapply."
    }
}
