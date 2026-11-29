package com.perol.asdpl.pixivez.feature.illust

internal enum class DetailSheetState { Hidden, Collapsed, HalfExpanded, Expanded }

internal fun detailSheetAfterArtworkScroll(
    current: DetailSheetState,
    dy: Int,
    atEnd: Boolean,
): DetailSheetState =
    when (current) {
        DetailSheetState.Hidden -> if (dy < 0 || atEnd) DetailSheetState.Collapsed else current
        DetailSheetState.Collapsed -> if (dy > 0 && !atEnd) DetailSheetState.Hidden else current
        DetailSheetState.HalfExpanded, DetailSheetState.Expanded -> current
    }
