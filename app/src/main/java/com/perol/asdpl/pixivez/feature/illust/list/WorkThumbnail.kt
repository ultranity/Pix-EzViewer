package com.perol.asdpl.pixivez.feature.illust.list

import android.graphics.drawable.Drawable
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.Target

/**
 * The list cell's thumbnail request. The detail page builds its preview with the same call, so the
 * Glide cache key matches and the preview comes from memory (or the resized disk cache) instead of
 * the network. Keep every option that is part of the key here.
 */
internal fun RequestManager.workThumbnail(
    url: String,
    cellWidth: Int,
): RequestBuilder<Drawable> =
    load(url)
        // Cache the downsampled resource to avoid decoding it again during a fling.
        .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
        .format(DecodeFormat.PREFER_RGB_565)
        .fitCenter()
        .dontAnimate()
        .let { if (cellWidth > 0) it.override(cellWidth) else it }

/** Pixiv already supplies small square crops. Keep one cache key across rows, grids and detail. */
internal fun RequestManager.squareThumbnail(url: String): RequestBuilder<Drawable> = load(url).override(Target.SIZE_ORIGINAL).centerInside()
