package com.perol.asdpl.pixivez.ui.common.paging

/** Process-local continuation for a list that remains alive behind a detail activity. */
internal object PagerSessionRegistry {
    private val sessions = mutableMapOf<String, suspend (Set<Int>) -> IntArray>()

    @Synchronized
    fun register(
        key: String,
        loadMore: suspend (Set<Int>) -> IntArray,
    ) {
        sessions[key] = loadMore
    }

    @Synchronized
    fun unregister(key: String) {
        sessions.remove(key)
    }

    @Synchronized
    fun loadMore(key: String): (suspend (Set<Int>) -> IntArray)? = sessions[key]
}
