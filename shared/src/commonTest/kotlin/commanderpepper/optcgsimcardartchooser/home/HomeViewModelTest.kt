package commanderpepper.optcgsimcardartchooser.home

import androidx.compose.ui.graphics.ImageBitmap
import commanderpepper.optcgsimcardartchooser.cards.CardArt
import commanderpepper.optcgsimcardartchooser.cards.CatalogRepository
import commanderpepper.optcgsimcardartchooser.cards.CustomImageInfo
import commanderpepper.optcgsimcardartchooser.cards.CustomImage
import commanderpepper.optcgsimcardartchooser.cards.ReapplyOutcome
import commanderpepper.optcgsimcardartchooser.catalog.model.Card
import commanderpepper.optcgsimcardartchooser.catalog.model.CardSet
import commanderpepper.optcgsimcardartchooser.catalog.model.Catalog
import commanderpepper.optcgsimcardartchooser.catalog.model.Category
import commanderpepper.optcgsimcardartchooser.catalog.model.Variant
import commanderpepper.optcgsimcardartchooser.catalog.model.VariantKind
import commanderpepper.optcgsimcardartchooser.simfolder.FolderCheck
import commanderpepper.optcgsimcardartchooser.simfolder.SimCardsFolder
import commanderpepper.optcgsimcardartchooser.simfolder.SimFolderLocator
import commanderpepper.optcgsimcardartchooser.simfolder.SimFolderStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun card(id: String) = Card(id, id, id.substringBefore('-'), Category.Character, emptyList(),
        variants = listOf(Variant(id, VariantKind.Regular), Variant("${id}_p1", VariantKind.AltArt)))

    private val catalog = Catalog(2, "t", listOf(CardSet("OP01", "x")), listOf(card("OP01-001"), card("OP01-002"), card("OP01-003")))

    /** [outcomes] per card ID; a missing entry throws. */
    private class FakeArt(
        var selections: Map<String, String>,
        private val outcomes: Map<String, ReapplyOutcome>,
    ) : CardArt {
        val reapplied = mutableListOf<String>()
        /** When set, the next reapply waits on it, like a slow write. */
        var hold: CompletableDeferred<Unit>? = null
        override suspend fun appliedVariants() = selections
        override suspend fun appliedVariant(cardId: String) = selections[cardId]
        override suspend fun reapply(cardsPath: String, card: Card, variant: Variant): ReapplyOutcome {
            hold?.also { hold = null }?.await()
            reapplied += "$cardsPath ${variant.id}"
            return outcomes[card.id] ?: error("disk full")
        }
        override suspend fun variantPreview(card: Card, variant: Variant): ImageBitmap? = null
        override suspend fun originalPreview(cardsPath: String, card: Card): ImageBitmap? = null
        override suspend fun apply(cardsPath: String, card: Card, variant: Variant) = Unit
        override suspend fun restoreOriginal(cardsPath: String, card: Card) = Unit
        override suspend fun customImageCounts() = emptyMap<String, Int>()
        override suspend fun customImages(card: Card) = emptyList<CustomImage>()
        override suspend fun addCustomImage(card: Card, sourcePath: String): Pair<CustomImage, CustomImageInfo> = error("unused")
        override suspend fun replaceCustomImage(card: Card, variantId: String, sourcePath: String): Pair<CustomImage, CustomImageInfo> = error("unused")
        override suspend fun removeCustomImage(card: Card, variantId: String) = Unit
    }

    private class FakeStore(private val saved: String?) : SimFolderStore {
        override fun load() = saved
        override fun save(path: String) = Unit
        override fun clear() = Unit
    }

    private object FakeLocator : SimFolderLocator {
        override fun suggestions() = emptyList<String>()
        override fun check(path: String): FolderCheck =
            if (path == "/sim") FolderCheck.Valid(path, "/sim/Cards", 1, writable = true) else FolderCheck.Invalid(path, "no")
    }

    private fun home(art: FakeArt, savedFolder: String? = "/sim") = HomeViewModel(
        art,
        object : CatalogRepository { override suspend fun load() = catalog },
        SimCardsFolder(FakeStore(savedFolder), FakeLocator),
    )

    @Test
    fun refreshCountsModifiedCards() {
        val art = FakeArt(mapOf("OP01-001" to "OP01-001_p1"), emptyMap())
        val vm = home(art)
        vm.refresh()
        assertEquals(1, vm.state.value.modifiedCount)

        art.selections = emptyMap()
        vm.refresh()
        assertEquals(0, vm.state.value.modifiedCount)
    }

    @Test
    fun reapplyAllPutsEveryChosenArtBackAndSummarises() {
        val art = FakeArt(
            selections = mapOf("OP01-001" to "OP01-001_p1", "OP01-002" to "OP01-002_p1", "OP01-003" to "OP01-003_p1"),
            outcomes = mapOf("OP01-001" to ReapplyOutcome.Reapplied, "OP01-002" to ReapplyOutcome.Reapplied, "OP01-003" to ReapplyOutcome.AlreadyApplied),
        )
        val vm = home(art)
        vm.reapplyAll()

        assertEquals(listOf("/sim/Cards OP01-001_p1", "/sim/Cards OP01-002_p1", "/sim/Cards OP01-003_p1"), art.reapplied)
        assertEquals("Reapplied 2 cards. 1 card already had its art.", vm.state.value.message)
        assertFalse(vm.state.value.isReapplying)
        assertEquals(3, vm.state.value.modifiedCount)
    }

    @Test
    fun failuresAreListedWithoutStoppingTheRest() {
        val art = FakeArt(
            selections = mapOf("OP01-001" to "OP01-001_p1", "OP01-002" to "OP01-002_p1", "OP99-999" to "OP99-999_p1"),
            outcomes = mapOf("OP01-001" to ReapplyOutcome.Reapplied), // OP01-002 throws
        )
        val vm = home(art)
        vm.reapplyAll()
        assertEquals(
            "Reapplied 1 card. Couldn't reapply 2: OP01-002 (disk full); OP99-999 (no longer in the catalog)",
            vm.state.value.message,
        )
        vm.dismissMessage()
        assertNull(vm.state.value.message)
    }

    @Test
    fun customImagesAreReappliedToo() {
        val art = FakeArt(mapOf("OP01-001" to "OP01-001_custom"), mapOf("OP01-001" to ReapplyOutcome.Reapplied))
        val vm = home(art)
        vm.reapplyAll()
        assertEquals(listOf("/sim/Cards OP01-001_custom"), art.reapplied)
        assertEquals("Reapplied 1 card.", vm.state.value.message)
    }

    @Test
    fun pausingStopsBetweenCardsAndResumingFinishes() {
        val all = mapOf("OP01-001" to ReapplyOutcome.Reapplied, "OP01-002" to ReapplyOutcome.Reapplied, "OP01-003" to ReapplyOutcome.Reapplied)
        val art = FakeArt(all.mapValues { "${it.key}_p1" }, all)
        val firstWrite = CompletableDeferred<Unit>().also { art.hold = it }
        val vm = home(art)

        vm.reapplyAll() // stuck writing the first card
        vm.pauseReapply()
        assertTrue(vm.state.value.isPaused)
        firstWrite.complete(Unit)

        assertEquals(listOf("/sim/Cards OP01-001_p1"), art.reapplied, "the card being written finishes, then it waits")
        assertEquals(1 to 3, vm.state.value.progress)
        assertTrue(vm.state.value.isReapplying)
        assertNull(vm.state.value.message)

        vm.resumeReapply()
        assertEquals(3, art.reapplied.size)
        assertFalse(vm.state.value.isReapplying)
        assertFalse(vm.state.value.isPaused)
        assertEquals("Reapplied 3 cards.", vm.state.value.message)
    }

    @Test
    fun stoppingKeepsWhatWasReappliedAndSkipsTheRest() {
        val all = mapOf("OP01-001" to ReapplyOutcome.Reapplied, "OP01-002" to ReapplyOutcome.Reapplied, "OP01-003" to ReapplyOutcome.Reapplied)
        val art = FakeArt(all.mapValues { "${it.key}_p1" }, all)
        val firstWrite = CompletableDeferred<Unit>().also { art.hold = it }
        val vm = home(art)

        vm.reapplyAll()
        vm.stopReapply()
        assertTrue(vm.state.value.isStopping)
        firstWrite.complete(Unit)

        assertEquals(listOf("/sim/Cards OP01-001_p1"), art.reapplied)
        assertEquals("Stopped after 1 of 3 cards. Reapplied 1 card.", vm.state.value.message)
        assertFalse(vm.state.value.isReapplying)
        assertFalse(vm.state.value.isStopping)
        assertEquals(3, vm.state.value.modifiedCount, "stopping doesn't change which cards are modified")

        vm.reapplyAll()
        assertEquals(4, art.reapplied.size, "the next run starts fresh")
    }

    @Test
    fun stoppingWhilePausedEndsAtOnce() {
        val all = mapOf("OP01-001" to ReapplyOutcome.Reapplied, "OP01-002" to ReapplyOutcome.Reapplied)
        val art = FakeArt(all.mapValues { "${it.key}_p1" }, all)
        val firstWrite = CompletableDeferred<Unit>().also { art.hold = it }
        val vm = home(art)
        vm.reapplyAll()
        vm.pauseReapply()
        firstWrite.complete(Unit)
        assertTrue(vm.state.value.isPaused)

        vm.stopReapply()
        assertFalse(vm.state.value.isReapplying)
        assertEquals("Stopped after 1 of 2 cards. Reapplied 1 card.", vm.state.value.message)
    }

    @Test
    fun pausingWhenNothingIsRunningDoesNothing() {
        val art = FakeArt(mapOf("OP01-001" to "OP01-001_p1"), mapOf("OP01-001" to ReapplyOutcome.Reapplied))
        val vm = home(art)
        vm.pauseReapply()
        assertFalse(vm.state.value.isPaused)
        vm.reapplyAll()
        assertEquals("Reapplied 1 card.", vm.state.value.message, "a stray pause doesn't hold up the next run")
    }

    @Test
    fun withoutAVerifiedFolderNothingIsReapplied() {
        val art = FakeArt(mapOf("OP01-001" to "OP01-001_p1"), mapOf("OP01-001" to ReapplyOutcome.Reapplied))
        val vm = home(art, savedFolder = null)
        vm.reapplyAll()
        assertTrue(art.reapplied.isEmpty())
        assertTrue(vm.state.value.message!!.contains("isn't verified"))
    }
}
