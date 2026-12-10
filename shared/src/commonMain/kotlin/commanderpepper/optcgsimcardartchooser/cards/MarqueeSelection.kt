package commanderpepper.optcgsimcardartchooser.cards

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp

/** Items whose bounds touch [rect]. */
internal fun itemsTouching(bounds: Map<String, Rect>, rect: Rect): Set<String> =
    bounds.filterValues { it.overlaps(rect) }.keys

/**
 * Tracks the items and the rectangle being dragged. Items only hand over their layout coordinates when
 * placed; their positions are worked out while dragging, so scrolling costs nothing extra.
 */
class MarqueeState internal constructor() {
    /**
     * Each placed item's coordinates and the item they belong to now. Keyed by coordinates because a lazy
     * grid reuses an item's layout for another card once it scrolls away: the latest ID placed there wins.
     */
    private val items = HashMap<LayoutCoordinates, String>()
    internal var areaCoordinates: LayoutCoordinates? = null

    /** The dragged rectangle in this area's own coordinates, or null when not dragging. Read only when drawing. */
    internal var rect by mutableStateOf<Rect?>(null)
        private set

    /** Items under the rectangle right now (for live highlighting). */
    var touching by mutableStateOf<Set<String>>(emptySet())
        internal set

    /** Registers an item so the rectangle can find it. */
    fun Modifier.marqueeItem(id: String): Modifier = onPlaced { items[it] = id }

    internal fun update(start: Offset, current: Offset) {
        val local = Rect(
            left = minOf(start.x, current.x),
            top = minOf(start.y, current.y),
            right = maxOf(start.x, current.x),
            bottom = maxOf(start.y, current.y),
        )
        rect = local
        val origin = areaCoordinates?.takeIf { it.isAttached }?.localToRoot(Offset.Zero) ?: Offset.Zero
        touching = itemsTouching(currentBounds(), local.translate(origin))
    }

    /** Where each item on screen is now; items that scrolled away or were removed are dropped. */
    private fun currentBounds(): Map<String, Rect> {
        items.keys.removeAll { !it.isAttached }
        return items.entries.associate { (coordinates, id) -> id to coordinates.boundsInRoot() }
    }

    internal fun finish(): Set<String> = touching.also {
        rect = null
        touching = emptySet()
    }
}

/**
 * Box ("window") selection: dragging inside this area draws a rectangle and, on release, passes
 * every item it touched to [onSelect]. Plain clicks still reach the items, since a drag only
 * starts once the pointer moves past the touch slop. Items opt in with `Modifier.marqueeItem(id)`.
 */
@Composable
fun MarqueeSelectionArea(
    onSelect: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable MarqueeState.() -> Unit,
) {
    val state = remember { MarqueeState() }
    val currentOnSelect by rememberUpdatedState(onSelect)
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    val edge = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .onPlaced { state.areaCoordinates = it }
            .pointerInput(Unit) {
                var start = Offset.Zero
                var current = Offset.Zero
                detectDragGestures(
                    onDragStart = { start = it; current = it; state.update(start, current) },
                    onDrag = { change, amount ->
                        change.consume()
                        current += amount
                        state.update(start, current)
                    },
                    onDragEnd = { state.finish().takeIf { it.isNotEmpty() }?.let(currentOnSelect) },
                    onDragCancel = { state.finish() },
                )
            }
            // The rectangle is read only here, in the draw phase, so dragging redraws without recomposing.
            .drawWithCache {
                val stroke = Stroke(width = 1.5.dp.toPx())
                onDrawWithContent {
                    drawContent()
                    state.rect?.let { r ->
                        drawRect(fill, r.topLeft, r.size)
                        drawRect(edge, r.topLeft, r.size, style = stroke)
                    }
                }
            },
    ) {
        state.content()
    }
}
