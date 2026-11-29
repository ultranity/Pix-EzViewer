package com.perol.asdpl.pixivez.feature.illust.list

import android.view.MotionEvent
import androidx.recyclerview.selection.ItemDetailsLookup
import androidx.recyclerview.selection.ItemKeyProvider
import androidx.recyclerview.selection.SelectionTracker
import androidx.recyclerview.selection.StorageStrategy
import androidx.recyclerview.widget.RecyclerView

/** Binds RecyclerView's gesture selection to the list's ID-based selection state. */
internal class WorkListSelection(
    private val recyclerView: RecyclerView,
    private val adapter: IllustGridAdapter,
    private val headerCount: Int,
    private val isSelecting: () -> Boolean,
    private val onSelectionChanged: (Set<Long>, Int) -> Unit,
) {
    private val keyProvider =
        object : ItemKeyProvider<Long>(SCOPE_MAPPED) {
            override fun getKey(position: Int): Long? = adapter.selectableWorkIdAt(position - headerCount)

            override fun getPosition(key: Long): Int {
                val position = adapter.positionOfWorkId(key)
                return if (position == RecyclerView.NO_POSITION) position else position + headerCount
            }
        }

    // Outside multi-select the library sees no items, so taps and long-presses reach the cards.
    // Inside it every tap toggles selection.
    private val detailsLookup =
        object : ItemDetailsLookup<Long>() {
            override fun getItemDetails(event: MotionEvent): ItemDetails<Long>? {
                if (!isSelecting()) return null
                val child = recyclerView.findChildViewUnder(event.x, event.y) ?: return null
                val position = recyclerView.getChildAdapterPosition(child)
                val key = keyProvider.getKey(position) ?: return null
                return object : ItemDetails<Long>() {
                    override fun getPosition() = position

                    override fun getSelectionKey() = key

                    override fun inSelectionHotspot(e: MotionEvent) = true
                }
            }
        }

    val tracker: SelectionTracker<Long> =
        SelectionTracker
            .Builder(
                "work-list-selection",
                recyclerView,
                keyProvider,
                detailsLookup,
                StorageStrategy.createLongStorage(),
            ).withSelectionPredicate(
                object : SelectionTracker.SelectionPredicate<Long>() {
                    override fun canSetStateForKey(
                        key: Long,
                        nextState: Boolean,
                    ): Boolean = !nextState || keyProvider.getKey(keyProvider.getPosition(key)) == key

                    override fun canSetStateAtPosition(
                        position: Int,
                        nextState: Boolean,
                    ): Boolean = !nextState || keyProvider.getKey(position) != null

                    override fun canSelectMultiple() = true
                },
            ).build()

    private var restoring = false
    private var active = true
    private val observer =
        object : SelectionTracker.SelectionObserver<Long>() {
            override fun onSelectionChanged() {
                if (active && !restoring) {
                    onSelectionChanged(tracker.selection.toSet(), tracker.selection.size())
                }
            }
        }

    init {
        tracker.addObserver(observer)
    }

    fun restore(ids: Set<Long>) {
        val current = tracker.selection.toSet()
        if (tracker.selection.size() != current.size || ids == current) return

        restoring = true
        try {
            tracker.setItemsSelected(current - ids, false)
            tracker.setItemsSelected(ids - current, true)
        } finally {
            restoring = false
        }
    }

    fun close() {
        active = false
    }
}
