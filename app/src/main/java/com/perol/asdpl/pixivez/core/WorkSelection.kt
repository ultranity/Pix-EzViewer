package com.perol.asdpl.pixivez.core

internal enum class SelectionChange { Select, Invert, Cancel }

internal fun Set<Long>.withSelection(id: Long, selected: Boolean): Set<Long> =
    if (selected) this + id else this - id

internal fun Set<Long>.changeSelection(ids: Set<Long>, change: SelectionChange): Set<Long> =
    when (change) {
        SelectionChange.Select -> this + ids
        SelectionChange.Invert -> (this - ids) + (ids - this)
        SelectionChange.Cancel -> this - ids
    }
