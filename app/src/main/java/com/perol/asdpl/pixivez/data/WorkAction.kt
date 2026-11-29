package com.perol.asdpl.pixivez.data

internal enum class WorkAction {
    Open,
    Bookmark,
    Download,
    BookmarkDownloadFollow,
    Select,
    Details,
    ;

    companion object {
        val tapActions = listOf(Open, Bookmark, Download, BookmarkDownloadFollow, Select)
        val longPressActions = listOf(Details) + tapActions
    }
}
