package com.perol.asdpl.pixivez.core

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.Pair
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.ImageViewTarget
import com.bumptech.glide.request.transition.Transition
import com.chad.brvah.viewholder.BaseViewHolder
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.withDownloadRoot
import com.perol.asdpl.pixivez.base.KotlinUtil.Int
import com.perol.asdpl.pixivez.base.LBaseQuickAdapter
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.objects.InteractionUtil
import com.perol.asdpl.pixivez.objects.ThemeUtil
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.services.Works
import com.perol.asdpl.pixivez.view.ResizeTransformation
import jp.wasabeef.glide.transformations.gpu.PixelationFilterTransformation


/**
 * basic Adapter for image item
 */
//TODO: reuse more code
//TODO: fling optimize
abstract class PicListAdapter(
    layoutResId: Int,
) :
    LBaseQuickAdapter<WorkRow, BaseViewHolder>(layoutResId, null) {

    var colorPrimary: Int = R.color.colorPrimary
    var colorPrimaryDark: Int = R.color.colorPrimaryDark
    var colorTransparent: Int = ThemeUtil.HALF_TRANS
    var badgeTextColor: Int = R.color.yellow
    private var quality = 0

    // 瀑布流缩略图加载选项:按 cell 宽降采样(RESOURCE 缓存解码后的小图,滑回即取)
    // + RGB_565(不透明缩略图减半内存),显著降低 fling 期的解码成本与内存抖动。
    // cellWidth 在 onAttachedToRecyclerView 按列宽算定;未就绪时回退 SIZE_ORIGINAL。
    private var cellWidth = 0
    private val listImageOptions: RequestOptions
        get() = RequestOptions()
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .format(DecodeFormat.PREFER_RGB_565)
            .let { if (cellWidth > 0) it.override(cellWidth) else it }

    protected open val withUser = false
    protected val likeDataID = "likeLiveData".hashCode()
    protected val followDataID = "followLiveData".hashCode()

    var onOpenWork: ((View, Illust) -> Unit)? = null

    init {
        setDiffCallback(object : DiffUtil.ItemCallback<WorkRow>() {
            override fun areItemsTheSame(oldItem: WorkRow, newItem: WorkRow) =
                oldItem.illust.id == newItem.illust.id

            override fun areContentsTheSame(oldItem: WorkRow, newItem: WorkRow) =
                oldItem.illust === newItem.illust &&
                    oldItem.visibility == newItem.visibility &&
                    oldItem.selected == newItem.selected
        })
    }

    fun submitRows(rows: List<WorkRow>, onCommitted: (() -> Unit)? = null) {
        if (data.isEmpty() && rows.isEmpty()) {
            onCommitted?.invoke()
        } else {
            setDiffNewData(rows.toMutableList(), onCommitted?.let { callback -> Runnable(callback) })
        }
    }

    /*override fun onCreateDefViewHolder(parent: ViewGroup, viewType: Int): BaseViewHolder {
        return createBaseViewHolder(parent, layoutResId)
    }*/
    private fun setFullSpan(holder: RecyclerView.ViewHolder, isFullSpan: Boolean) {
        val layoutParams = holder.itemView.layoutParams
        if (layoutParams is StaggeredGridLayoutManager.LayoutParams) {
            layoutParams.isFullSpan = isFullSpan
        }
    }

    open fun setAction(CollectMode: Int) {
        if (CollectMode == 2) {
            setOnItemClickListener { adapter, view, position ->
                if (position >= adapter.data.size)
                    return@setOnItemClickListener
                (adapter.data as MutableList<WorkRow>)[position].illust.let { item ->
                    view.context.withDownloadRoot { Works.imageDownloadAll(item) }
                    if (!item.is_bookmarked) {
                        InteractionUtil.like(item)
                    }
                    if (!item.user.is_followed) {
                        //todo: hint auto follow
                        InteractionUtil.follow(item)
                    }
                }
            }
            setOnItemLongClickListener { adapter, view, position ->
                onOpenWork?.invoke(view, (adapter.data as MutableList<WorkRow>)[position].illust)
                true
            }
        } else {
            setOnItemClickListener { adapter, view, position ->
                onOpenWork?.invoke(view, (adapter.data as MutableList<WorkRow>)[position].illust)
            }
            setOnItemLongClickListener { adapter, view, position ->
                if (position >= adapter.data.size)
                    return@setOnItemLongClickListener true
                // show detail of illust
                (adapter.data as MutableList<WorkRow>)[position].illust.let { item ->
                    MaterialAlertDialogBuilder(context as Activity)
                        .setMessage(item.toDetailString())
                        .setTitle("Detail")
                        .setPositiveButton(R.string.save) { _, _ ->
                            view.context.withDownloadRoot { Works.imageDownloadAll(item) }
                        }
                        .setNeutralButton(R.string.like) { _, _ ->
                            InteractionUtil.like(item)
                        }
                        .setNegativeButton(R.string.follow) { _, _ ->
                            InteractionUtil.follow(item)
                        }
                        .show()
                }
                true
            }
        }
    }

    open fun viewPicsOptions(view: View, illust: Illust): Bundle {
        //val mainimage = view.findViewById<View>(R.id.item_img)
        return ActivityOptions.makeSceneTransitionAnimation(
            context as Activity,
            Pair(view, "shared_element_container")
            //Pair(mainimage, "mainimage")
        ).toBundle()
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        //setFooterView(LayoutInflater.from(context).inflate(R.layout.foot_list, null))
        // #6: 关闭 item 入场动画 —— 下滑时每行 ScaleIn 叠加动画/过度绘制,正是卡顿方向。
        animationEnable = false
        // #9: 列表整体尺寸稳定,固定可省 requestLayout;扩大缓存减少小幅回滚的重 bind/重解码。
        recyclerView.setHasFixedSize(true)
        recyclerView.setItemViewCacheSize(12)
        // #1: 按列宽算缩略图降采样目标尺寸。
        recyclerView.post {
            val lm = recyclerView.layoutManager as? StaggeredGridLayoutManager
            val span = lm?.spanCount ?: 1
            if (recyclerView.width > 0) cellWidth = recyclerView.width / span
            // #5: cell 定高后(见布局 constraintDimensionRatio)关闭跨列移动重排。
            lm?.gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_NONE
        }
        // #2: fling/拖动期间暂停 Glide,空闲再恢复 —— 避免为划过的行起解码任务抢主线程。
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                val g = Glide.with(context)
                if (newState == RecyclerView.SCROLL_STATE_IDLE) g.resumeRequests()
                else g.pauseRequests()
            }
        })
        loadMoreModule.preLoadNumber = 12
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
        headerWithEmptyEnable = true
        footerWithEmptyEnable = true
        //loadMoreModule.isEnableLoadMoreIfNotFullPage = false
        colorPrimary = ThemeUtil.getColorPrimary(context)
        colorPrimaryDark = ThemeUtil.getColorPrimaryDark(context)
        badgeTextColor = ThemeUtil.getColorHighlight(context)
        setAction(PxEZApp.CollectMode)
        quality = PxEZApp.instance.pre.getString("quality", "0")?.toInt() ?: 0
    }

    //Fix setOnItemClick when using RecyclerViewPool
    protected val adapterID = "adapter".hashCode()
    override fun setOnItemClick(v: View, position: Int) {
        super.mOnItemClickListener?.onItemClick(v.getTag(adapterID) as PicListAdapter, v, position)
    }

    override fun setOnItemLongClick(v: View, position: Int): Boolean {
        return mOnItemLongClickListener?.onItemLongClick(
            v.getTag(adapterID) as PicListAdapter,
            v,
            position
        ) == true
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BaseViewHolder {
        val holder = super.onCreateViewHolder(parent, viewType)
        val owner = requireNotNull(parent.findViewTreeLifecycleOwner())
        val likeLiveData = MutableLiveData<Boolean>()
        likeLiveData.observe(owner) {
            setUILike(it, holder)
        }
        holder.itemView.setTag(likeDataID, likeLiveData)
        if (withUser) {
            val followLiveData = MutableLiveData<Boolean>()
            followLiveData.observe(owner) {
                setUIFollow(it, holder)
            }
            holder.itemView.setTag(followDataID, followLiveData)
        }
        return holder
    }

    protected val illustID = "illust".hashCode()
    @SuppressLint("SetTextI18n")
    override fun convert(holder: BaseViewHolder, row: WorkRow) {
        val item = row.illust
        (holder.itemView.getTag(likeDataID) as MutableLiveData<Boolean>?)?.let {
            (holder.itemView.getTag(illustID) as Illust?)?.removeBinder(it)
            it.value = item.is_bookmarked
            item.addBinder("${item.id}|${this.hashCode()}", it)
        }
        if (withUser) {
            (holder.itemView.getTag(followDataID) as MutableLiveData<Boolean>?)?.let {
                (holder.itemView.getTag(illustID) as Illust?)?.user?.removeBinder(it)
                it.value = item.user.is_followed
                item.user.addBinder("${item.id}-${this.hashCode()}", it)
            }
        }
        holder.itemView.setTag(illustID, item)
        holder.itemView.setTag(adapterID, this)
        bindRowContent(holder, item, row.visibility)
    }

    private fun bindRowContent(holder: BaseViewHolder, item: Illust, visibility: WorkVisibility) {
        val blocked = visibility == WorkVisibility.Blocked
        val blockSanity = visibility == WorkVisibility.Blurred
        val needSmall = Works.needSmall(item, quality)
        val needFullSpan = !needSmall and ((1.0 * item.width / item.height) >
                ((context.resources.configuration.orientation == ORIENTATION_LANDSCAPE).Int() * 2 + 2.1))
        setFullSpan(holder, !blocked && needFullSpan)

        val numLayout = holder.getView<TextView>(R.id.textview_num)
        if (item.type == "ugoira") {
            numLayout.text = "GIF"
            numLayout.visibility = View.VISIBLE
        } else if (item.meta.size > 1) {
            val meta_pages_size = item.meta.size.toString()

            numLayout.text = when (item.type) {
                "illust" -> meta_pages_size
                //"ugoira" -> "GIF"
                else -> "C$meta_pages_size" // "manga"
            }
            numLayout.visibility = View.VISIBLE
        } else {
            numLayout.visibility = View.GONE
        }
        val mainImage = holder.getView<ImageView>(R.id.item_img)
        // #4: 加载前给 cell 定高(仅 ConstraintLayout 布局),图片到达不再触发重测/
        // SGLM 跨列重排。比例必须跟实际加载的缩略图一致:needSmall 时加载的是
        // square_medium(1:1 裁剪图),否则 medium 保持原图宽高比 —— 比例错配会让
        // fitCenter 在 cell 内留白边。
        (mainImage.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            if (item.width > 0 && item.height > 0) {
                lp.dimensionRatio =
                    if (needSmall) "1:1" else "${item.width}:${item.height}"
                lp.height = 0 // MATCH_CONSTRAINT:高度由宽度 × 比例决定
                mainImage.layoutParams = lp
            }
        }
        if (blocked) {
            Glide.with(context)
                .load(R.drawable.ic_action_block).transition(withCrossFade())
                .placeholder(R.drawable.ai)
                .into(mainImage)
            return
        }

        // Load Images
        mainImage.setTag(R.id.tag_first, item.meta[0].medium)
        val loadUrl = if (needSmall) {
            item.meta[0].square_medium
        } else {
            item.meta[0].medium
        }
        // val isr18 = tags.contains("R-18") || tags.contains("R-18G")
        if (blockSanity) { //show blur image
            Glide.with(context)
                .load(loadUrl)
                .apply(listImageOptions)
                .dontAnimate()
                .placeholder(R.drawable.h)
                .transform(ResizeTransformation(8), PixelationFilterTransformation(4F))
                .into(mainImage)
            return
        }
        Glide.with(context).load(loadUrl)
            .apply(listImageOptions)
            .dontAnimate()
            .placeholder(ThemeUtil.HALF_TRANS.toDrawable())
            .error(ContextCompat.getDrawable(context, R.drawable.ai))
            .into(object : ImageViewTarget<Drawable>(mainImage) {
                override fun setResource(resource: Drawable?) {
                    mainImage.setImageDrawable(resource)
                }

                override fun onResourceReady(
                    resource: Drawable,
                    transition: Transition<in Drawable>?
                ) {
                    if (mainImage.getTag(R.id.tag_first) === item.meta[0].medium) {
                        super.onResourceReady(resource, transition)
                    }
                }
            })
    }

    fun getViewByAdapterPosition(position: Int, viewId: Int): View? {
        return getViewByPosition(position + headerLayoutCount, viewId)
    }

    open fun setUILike(status: Boolean, holder: BaseViewHolder) {}
    open fun setUIFollow(status: Boolean, holder: BaseViewHolder) {}

    open fun setUILike(status: Boolean, position: Int) {}
    open fun setUIFollow(status: Boolean, position: Int) {}

    open fun setUILike(status: Boolean, view: View) {}
    open fun setUIFollow(status: Boolean, view: View) {}
}
