package commanderpepper.optcgsimcardartchooser.cards

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import commanderpepper.optcgsimcardartchooser.catalog.model.Card
import commanderpepper.optcgsimcardartchooser.catalog.model.Category
import commanderpepper.optcgsimcardartchooser.catalog.model.Variant
import commanderpepper.optcgsimcardartchooser.catalog.model.VariantKind
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class QuickArtPickerTest {
    private val alt = Variant("OP01-001_p1", VariantKind.AltArt)
    private val card = Card("OP01-001", "Roronoa Zoro", "OP01", Category.Leader, emptyList(), variants = listOf(alt))
    private val state = CardDetailState(
        isLoading = false,
        card = card,
        options = listOf(
            ArtOption(CardDetailState.ORIGINAL_ID, "Sim original", null, null),
            ArtOption(alt.id, "Alt art", null, alt),
        ),
    )

    private class Calls {
        var adds = 0
        var dropFailures = 0
    }

    private fun androidx.compose.ui.test.ComposeUiTest.show(state: CardDetailState, calls: Calls) = setContent {
        QuickArtPicker(
            state = state,
            onSelect = {},
            onClose = {},
            onOpenCardPage = {},
            onAddImages = { calls.adds++ },
            onDropImages = {},
            onDropFailed = { calls.dropFailures++ },
        )
    }

    @Test
    fun addTileOpensTheImagePicker() = runComposeUiTest {
        val calls = Calls()
        show(state, calls)
        onNodeWithText("Use your own image").assertExists()
        onNodeWithText("JPG, PNG or WebP").performClick()
        assertEquals(1, calls.adds)
    }

    @Test
    fun addTileSaysAddAnotherOnceTheCardHasCustomImages() = runComposeUiTest {
        val custom = Variant("OP01-001_custom", VariantKind.Other)
        show(state.copy(options = state.options + ArtOption(custom.id, "Custom image", null, custom)), Calls())
        onNodeWithText("Add another image").assertExists()
    }

    @Test
    fun addTileIsDisabledWhileImagesAreBeingAdded() = runComposeUiTest {
        val calls = Calls()
        show(state.copy(isAddingImages = true), calls)
        onNodeWithText("Use your own image").assertExists()
        // The tile shows a spinner instead of its hint and ignores clicks.
        onNodeWithText("JPG, PNG or WebP").assertDoesNotExist()
        assertEquals(0, calls.adds)
    }

    @Test
    fun messagesFromAddingReplaceTheHint() = runComposeUiTest {
        show(state.copy(message = "Your image is now used in the sim."), Calls())
        onNodeWithText("Your image is now used in the sim.").assertExists()
        onNodeWithText("Click an art to use it in the sim.").assertDoesNotExist()
    }
}
