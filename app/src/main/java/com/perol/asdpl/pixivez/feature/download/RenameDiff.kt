package com.perol.asdpl.pixivez.feature.download

internal data class RenameDiff(
    val oldName: String,
    val newName: String,
    val checked: Boolean,
)

internal fun buildRenameReview(names: List<Pair<String, String>>): List<RenameDiff> =
    names.map { (oldName, newName) ->
        RenameDiff(oldName, newName, checked = oldName != newName)
    }
