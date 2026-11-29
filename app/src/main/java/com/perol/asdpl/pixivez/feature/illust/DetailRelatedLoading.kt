package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.RelatedAutoLoad
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState

internal enum class RelatedLoadTrigger { UserTap, BodyVisible, NearEnd, Footer }

internal enum class RelatedLoadRequest { First, More, Retry }

internal fun PagerState<*>.relatedLoadRequest(
    autoLoad: RelatedAutoLoad,
    trigger: RelatedLoadTrigger,
): RelatedLoadRequest? =
    when (val state = loadState) {
        LoadState.Idle ->
            if (nextUrl == null) {
                RelatedLoadRequest.First.takeIf {
                    trigger == RelatedLoadTrigger.UserTap ||
                        (autoLoad != RelatedAutoLoad.Off && trigger == RelatedLoadTrigger.BodyVisible)
                }
            } else {
                RelatedLoadRequest.More.takeIf {
                    trigger == if (autoLoad == RelatedAutoLoad.All) RelatedLoadTrigger.NearEnd else RelatedLoadTrigger.Footer
                }
            }
        is LoadState.Error ->
            RelatedLoadRequest.Retry.takeIf {
                trigger == RelatedLoadTrigger.Footer || (state.isFirstPage && trigger == RelatedLoadTrigger.UserTap)
            }
        else -> null
    }
