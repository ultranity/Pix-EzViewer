package com.perol.asdpl.pixivez.feature.home.pixivision

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.databinding.ViewPixivisionItemBinding
import com.perol.asdpl.pixivez.ui.common.dp

// Thumbnail box of every pixivision card. The card reserves it before the image arrives.
private const val THUMBNAIL_WIDTH = 16
private const val THUMBNAIL_HEIGHT = 9

/** Shared-element name of the pixivision logo card on the home carousel and the article list header. */
internal const val PIXIVISION_HEADER_TRANSITION = "pixivision_header"

internal fun inflatePixivisionCard(parent: ViewGroup): ViewPixivisionItemBinding =
    ViewPixivisionItemBinding.inflate(LayoutInflater.from(parent.context), parent, false).apply {
        imageViewPixivision.updateLayoutParams<ConstraintLayout.LayoutParams> {
            dimensionRatio = "$THUMBNAIL_WIDTH:$THUMBNAIL_HEIGHT"
        }
    }

/**
 * Glide request size of a thumbnail in one of [columns] columns. It depends only on the window
 * width, not on the measured card, so the home carousel and the article list request the same
 * size and the list reuses the carousel's bitmaps from Glide's memory cache.
 */
internal fun pixivisionThumbnailSize(
    windowWidth: Int,
    columns: Int,
): Pair<Int, Int> {
    val width = windowWidth / columns.coerceAtLeast(1)
    return width to width * THUMBNAIL_HEIGHT / THUMBNAIL_WIDTH
}

/** The one thumbnail request of both pixivision screens. Keep every option that is part of the cache key here. */
internal fun RequestManager.pixivisionThumbnail(
    context: Context,
    url: String?,
    columns: Int,
): RequestBuilder<Drawable> {
    val (width, height) = pixivisionThumbnailSize(context.resources.displayMetrics.widthPixels, columns)
    return load(url)
        .diskCacheStrategy(DiskCacheStrategy.ALL)
        .centerCrop()
        .override(width, height)
}

/** The pixivision logo as the first carousel card, sized like the article cards; opens the article list. */
internal class PixivisionLogoAdapter(
    private val onClick: (View) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    override fun getItemCount() = 1

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val card = inflatePixivisionCard(parent)
        val context = parent.context
        card.root.apply {
            transitionName = PIXIVISION_HEADER_TRANSITION
            setCardBackgroundColor(context.getColor(R.color.pixivision_logo_surface))
            setOnClickListener(onClick)
        }
        card.imageViewPixivision.apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(16.dp, 16.dp, 16.dp, 16.dp)
            setImageResource(R.drawable.pixivision_color_logo)
            contentDescription = "pixivision"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        card.textViewPixivisionTitle.apply {
            // Two description lines in the height of one article title line, so the logo card stays as
            // tall as the article cards beside it. Measure the title row before changing it.
            measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            updateLayoutParams { height = measuredHeight }
            setPadding(paddingLeft, 2.dp, paddingRight, 2.dp)
            maxLines = 2
            gravity = Gravity.CENTER
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this,
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8f, resources.displayMetrics).toInt(),
                textSize.toInt(),
                1,
                TypedValue.COMPLEX_UNIT_PX,
            )
            setText(R.string.pixivision_desc2)
            setTextColor(context.getColor(R.color.pixivision_logo_text))
        }
        return object : RecyclerView.ViewHolder(card.root) {}
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) = Unit
}
