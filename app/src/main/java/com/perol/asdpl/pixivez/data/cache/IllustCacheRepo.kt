/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.data.cache

import com.perol.asdpl.pixivez.data.model.Illust
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** A successful local action outranks unversioned API/navigation snapshots in this session. */
object IllustCacheRepo : CacheRepo<Illust>() {
    data class Change(
        val id: Int,
        val bookmarked: Boolean,
    )

    private val _changes =
        MutableSharedFlow<Change>(
            extraBufferCapacity = 64,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    val changes = _changes.asSharedFlow()

    class BookmarkMutation internal constructor(
        internal val session: Long,
        internal val order: Long,
    )

    private data class ConfirmedBookmark(
        val value: Boolean,
        val order: Long,
    )

    private val confirmedBookmarks = HashMap<Int, ConfirmedBookmark>()
    private var accountId: Int? = null
    private var session = 0L
    private var mutationOrder = 0L

    @Synchronized
    fun activateAccount(id: Int?) {
        if (accountId != id) {
            clear()
            accountId = id
        }
    }

    @Synchronized
    fun beginBookmarkMutation() = BookmarkMutation(session, ++mutationOrder)

    /** Call only after the server accepted the action, never on an optimistic tap. */
    @Synchronized
    fun confirmBookmark(
        item: Illust,
        value: Boolean,
        mutation: BookmarkMutation,
    ): Boolean {
        if (mutation.session != session) return false
        val previous = confirmedBookmarks[item.id]
        if (previous != null && previous.order > mutation.order) return false
        confirmedBookmarks[item.id] = ConfirmedBookmark(value, mutation.order)
        item.is_bookmarked = value
        val cached = get(item.id)
        if (cached == null) super.update(item.id, item) else cached.is_bookmarked = value
        _changes.tryEmit(Change(item.id, value))
        return true
    }

    @Synchronized
    override fun update(
        id: Int,
        t: Illust,
    ): Illust {
        confirmedBookmarks[id]?.let { t.is_bookmarked = it.value }
        val previous = get(id)?.is_bookmarked
        return super.update(id, t).also {
            if (previous != null && previous != it.is_bookmarked) {
                _changes.tryEmit(Change(id, it.is_bookmarked))
            }
        }
    }

    @Synchronized
    override fun clear() {
        super.clear()
        confirmedBookmarks.clear()
        // Ignore late successful callbacks from an account that is no longer active.
        session++
    }
}
