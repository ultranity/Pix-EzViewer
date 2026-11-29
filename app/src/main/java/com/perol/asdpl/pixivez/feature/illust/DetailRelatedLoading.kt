package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState

internal enum class RelatedLoadTrigger { UserTap, BodyVisible, NearEnd, Footer }

internal enum class RelatedLoadRequest { First, More, Retry }

internal fun PagerState<*>.relatedLoadRequest(
    autoLoad: Boolean,
    trigger: RelatedLoadTrigger,
): RelatedLoadRequest? =
    when (val state = loadState) {
        LoadState.Idle ->
            if (nextUrl == null) {
                RelatedLoadRequest.First.takeIf {
                    trigger == RelatedLoadTrigger.UserTap || (autoLoad && trigger == RelatedLoadTrigger.BodyVisible)
                }
            } else {
                RelatedLoadRequest.More.takeIf {
                    if (autoLoad) trigger == RelatedLoadTrigger.NearEnd else trigger == RelatedLoadTrigger.Footer
                }
            }
        is LoadState.Error ->
            RelatedLoadRequest.Retry.takeIf {
                trigger == RelatedLoadTrigger.Footer || (state.isFirstPage && trigger == RelatedLoadTrigger.UserTap)
            }
        else -> null
    }
