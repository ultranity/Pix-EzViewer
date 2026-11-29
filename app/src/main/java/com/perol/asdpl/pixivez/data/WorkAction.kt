package com.perol.asdpl.pixivez.data

internal enum class WorkAction {
    Open,
    Bookmark,
    Download,
    Select,
    Details,
    ;

    companion object {
        val tapActions = listOf(Open, Bookmark, Download, Select)
        val longPressActions = listOf(Details) + tapActions
    }
}
