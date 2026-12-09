package commanderpepper.optcgsimcardartchooser.cards

import androidx.compose.ui.graphics.ImageBitmap
import commanderpepper.optcgsimcardartchooser.catalog.model.Card
import commanderpepper.optcgsimcardartchooser.catalog.model.Variant

/** Previews card art and swaps it in the sim folder. */
interface CardArt {
    /** The variant's sim-ready art, downloading and converting it first if needed; null if unavailable. */
    suspend fun variantPreview(card: Card, variant: Variant): ImageBitmap?

    /** The sim's original art: the backup if the card was changed, otherwise its current file. */
    suspend fun originalPreview(cardsPath: String, card: Card): ImageBitmap?

    /**
     * Copies [variant]'s art into the sim as the card's image (full and small). The sim's
     * original files are backed up the first time a card is changed, and never overwritten.
     * Throws with a readable message if the art can't be prepared or copied.
     */
    suspend fun apply(cardsPath: String, card: Card, variant: Variant)

    /** Puts the sim's original art back and forgets the selection. */
    suspend fun restoreOriginal(cardsPath: String, card: Card)

    /** The variant currently applied to the sim for [cardId], or null if it shows the original. */
    suspend fun appliedVariant(cardId: String): String?

    /** Every card whose art was changed, as card ID → applied variant ID. */
    suspend fun appliedVariants(): Map<String, String>

    /**
     * Puts [variant]'s art back if the sim's files no longer match it. Sim updates haven't been
     * seen overwriting the app's art so far. Any file replaced by something other than the app
     * becomes the new backup, since it's the sim's current original.
     * Throws with a readable message if the art can't be prepared or copied.
     */
    suspend fun reapply(cardsPath: String, card: Card, variant: Variant): ReapplyOutcome

    /** How many custom images each card has (used or not), as card ID → count; cards without any are left out. */
    suspend fun customImageCounts(): Map<String, Int>

    /** [card]'s custom images, oldest first. */
    suspend fun customImages(card: Card): List<CustomImage>

    /**
     * Converts the image at [sourcePath] (JPG, PNG or WebP) into a new custom image for [card].
     * Throws with a readable message for unsupported or unreadable files.
     */
    suspend fun addCustomImage(card: Card, sourcePath: String): Pair<CustomImage, CustomImageInfo>

    /** Converts [sourcePath] into the existing custom image [variantId], replacing its picture. */
    suspend fun replaceCustomImage(card: Card, variantId: String, sourcePath: String): Pair<CustomImage, CustomImageInfo>

    /** Deletes one custom image. Doesn't touch the sim; restore the original first if it's in use. */
    suspend fun removeCustomImage(card: Card, variantId: String)
}

enum class ReapplyOutcome {
    /** The sim's files no longer matched the chosen art; it's been put back. */
    Reapplied,
    /** The sim still had the app's art; nothing was changed. */
    AlreadyApplied,
}
