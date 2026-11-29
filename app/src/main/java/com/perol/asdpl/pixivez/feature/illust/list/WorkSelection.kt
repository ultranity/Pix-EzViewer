package com.perol.asdpl.pixivez.feature.illust.list

internal enum class SelectionChange { Select, Invert }

internal fun Set<Long>.changeSelection(
    ids: Set<Long>,
    change: SelectionChange,
): Set<Long> =
    when (change) {
        SelectionChange.Select -> this + ids
        SelectionChange.Invert -> (this - ids) + (ids - this)
    }
