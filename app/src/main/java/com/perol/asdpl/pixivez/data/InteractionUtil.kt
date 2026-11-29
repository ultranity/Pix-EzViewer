package com.perol.asdpl.pixivez.data

import android.widget.Toast
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.set
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching
import kotlinx.coroutines.MainScope
import timber.log.Timber

object InteractionUtil {
    private val retrofit: RetrofitRepository = RetrofitRepository.getInstance()

    fun visRestrictTag(restrict: Boolean): String = if (restrict) "private" else "public"

    val failedActions = mutableListOf<Pair<Int, String>>() // TODO: persistence

    fun like(
        item: Illust,
        tagList: List<String>? = null,
        `private`: Boolean? = null,
        callback: () -> Unit = { },
    ) {
        val mutation = IllustCacheRepo.beginBookmarkMutation()
        MainScope().launchCatching(
            {
                retrofit.api.postLikeIllust(
                    item.id,
                    visRestrictTag(resolveBookmarkPrivacy(item.isR18, appSettings.privateAdultBookmarks, `private`)),
                    tagList,
                )
            },
            {
                if (IllustCacheRepo.confirmBookmark(item, true, mutation)) {
                    FeedbackKind.Bookmark.snackbar(PxEZApp.instance.getString(R.string.feedback_bookmark_saved, item.title))
                    callback()
                }
            },
            {
                failedActions.add(Pair(item.id, "like"))
                val message = "failed to bookmark ${item.id} ${item.title}"
                Timber.tag("interaction").e(it, message)
                Toasty.show(message + (it.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
            },
            retryCount = 3,
        )
    }

    fun unlike(
        item: Illust,
        callback: () -> Unit = { },
    ) {
        val mutation = IllustCacheRepo.beginBookmarkMutation()
        MainScope().launchCatching({
            retrofit.api.postUnlikeIllust(item.id)
        }, {
            if (IllustCacheRepo.confirmBookmark(item, false, mutation)) {
                FeedbackKind.Bookmark.snackbar(PxEZApp.instance.getString(R.string.feedback_bookmark_removed, item.title))
                callback()
            }
        }, {
            failedActions.add(Pair(item.id, "unlike"))
            val message = "failed to del bookmark ${item.id} ${item.title}"
            Timber.tag("interaction").e(it, message)
            Toasty.show(message + (it.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
        }, retryCount = 1)
    }

    /*
     * set private flag by check if need_restrict
     */
    inline fun follow(
        item: Illust,
        noinline callback: () -> Unit = {},
    ) {
        follow(item.user, item.restricted, callback = callback)
    }

    fun follow(
        user: User,
        private: Boolean = false,
        showReminder: Boolean = true,
        callback: () -> Unit = {},
    ) {
        val mutation = UserCacheRepo.beginFollowMutation()
        MainScope().launchCatching({
            retrofit.api.postFollowUser(user.id, visRestrictTag(private))
        }, {
            if (UserCacheRepo.confirmFollow(user, true, mutation)) {
                if (showReminder) showFollowReminder(user, followed = true)
                callback()
            }
        }, {
            failedActions.add(Pair(user.id, "follow"))
            val message = "failed to follow ${user.id} ${user.name}"
            Timber.tag("interaction").e(it, message)
            Toasty.show(message + (it.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
        }, retryCount = 3)
    }

    fun unfollow(
        user: User,
        showReminder: Boolean = true,
        callback: () -> Unit = {},
    ) {
        val mutation = UserCacheRepo.beginFollowMutation()
        MainScope().launchCatching({
            retrofit.api.postUnfollowUser(user.id)
        }, {
            if (UserCacheRepo.confirmFollow(user, false, mutation)) {
                if (showReminder) showFollowReminder(user, followed = false)
                callback()
            }
        }, {
            failedActions.add(Pair(user.id, "unfollow"))
            val message = "failed to unfollow ${user.id} ${user.name}"
            Timber.tag("interaction").e(it, message)
            Toasty.show(message + (it.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
        }, retryCount = 1)
    }
}

internal fun showFollowReminder(
    user: User,
    followed: Boolean,
) = FeedbackKind.Follow.snackbar(
    PxEZApp.instance.getString(if (followed) R.string.detail_followed else R.string.detail_unfollowed, user.name),
)

internal fun resolveBookmarkPrivacy(
    isR18: Boolean,
    privateAdultBookmarks: Boolean,
    `private`: Boolean?,
): Boolean = `private` ?: (privateAdultBookmarks && isR18)
