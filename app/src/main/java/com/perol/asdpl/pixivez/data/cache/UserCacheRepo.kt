package com.perol.asdpl.pixivez.data.cache

import com.perol.asdpl.pixivez.data.model.User
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object UserCacheRepo : CacheRepo<User>() {
    data class Change(
        val id: Int,
        val followed: Boolean,
    )

    class FollowMutation internal constructor(
        internal val session: Long,
        internal val order: Long,
    )

    private data class ConfirmedFollow(
        val followed: Boolean,
        val order: Long,
    )

    private val _changes =
        MutableSharedFlow<Change>(
            extraBufferCapacity = 64,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    val changes = _changes.asSharedFlow()

    private val confirmed = mutableMapOf<Int, ConfirmedFollow>()
    private var session = 0L
    private var order = 0L

    @Synchronized
    fun beginFollowMutation() = FollowMutation(session, ++order)

    @Synchronized
    fun confirmFollow(
        user: User,
        followed: Boolean,
        mutation: FollowMutation,
    ): Boolean {
        if (mutation.session != session) return false
        val previous = confirmed[user.id]
        if (previous != null && previous.order > mutation.order) return false
        confirmed[user.id] = ConfirmedFollow(followed, mutation.order)
        user.is_followed = followed
        val cached = get(user.id)
        if (cached == null) super.update(user.id, user) else cached.is_followed = followed
        _changes.tryEmit(Change(user.id, followed))
        return true
    }

    @Synchronized
    override fun update(
        id: Int,
        t: User,
    ): User {
        confirmed[id]?.let { t.is_followed = it.followed }
        val previous = get(id)?.is_followed
        return super.update(id, t).also {
            if (previous != null && previous != it.is_followed) {
                _changes.tryEmit(Change(id, it.is_followed))
            }
        }
    }

    @Synchronized
    override fun clear() {
        super.clear()
        confirmed.clear()
        session++
    }
}
