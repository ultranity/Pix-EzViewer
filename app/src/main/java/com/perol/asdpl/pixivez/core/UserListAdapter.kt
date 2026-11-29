/*
 * MIT License
 *
 * Copyright (c) 2019 Perol_Notsfsssf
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

package com.perol.asdpl.pixivez.core

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.util.Pair
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.chad.brvah.viewholder.BaseViewHolder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.LBaseQuickAdapter
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.data.model.UserPreviewsBean
import com.perol.asdpl.pixivez.objects.DataHolder
import com.perol.asdpl.pixivez.objects.ThemeUtil
import com.perol.asdpl.pixivez.objects.dp
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.ui.pic.PictureActivity
import com.perol.asdpl.pixivez.ui.pic.SquareMediumAdapter
import com.perol.asdpl.pixivez.ui.user.UserMActivity
import com.perol.asdpl.pixivez.view.NiceImageView
import kotlin.properties.Delegates

// TODO: fling optimize
class UserListAdapter(layoutResId: Int) :
    LBaseQuickAdapter<UserPreviewsBean, BaseViewHolder>(layoutResId) {
    companion object {
        const val ITEM_WIDTH: Int = 400
        val itemWidthPx: Int = 400.dp
    }

    private var colorPrimary by Delegates.notNull<Int>()
    private var badgeTextColor by Delegates.notNull<Int>()

    private val followTag = "userPreviewFollow".hashCode()
    private val userTag = "userPreview".hashCode()

    init {
        setDiffCallback(object : DiffUtil.ItemCallback<UserPreviewsBean>() {
            override fun areItemsTheSame(
                oldItem: UserPreviewsBean,
                newItem: UserPreviewsBean
            ) = oldItem.user.id == newItem.user.id

            override fun areContentsTheSame(
                oldItem: UserPreviewsBean,
                newItem: UserPreviewsBean
            ) = oldItem === newItem
        })
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        colorPrimary = ThemeUtil.getColorPrimary(context)
        badgeTextColor = ThemeUtil.getColorHighlight(context)
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
        setOnItemClickListener { _, view, position ->
            val user = this.data[position].user
            val options = if (PxEZApp.animationEnable) {
                ActivityOptions.makeSceneTransitionAnimation(
                    context as Activity,
                    Pair(view, "shared_element_container")
                    //Pair(view.findViewById(R.id.imageview_usershow), "userimage")
                ).toBundle()
            } else null
            UserMActivity.start(context, user, options)
        }
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BaseViewHolder {
        val holder = super.onCreateViewHolder(parent, viewType)
        if (viewType != HEADER_VIEW && viewType != LOAD_MORE_VIEW) {
            val follow = MutableLiveData<Boolean>()
            val image = holder.getView<NiceImageView>(R.id.imageview_usershow)
            follow.observe(requireNotNull(parent.findViewTreeLifecycleOwner())) {
                image.setBorderColor(if (it) badgeTextColor else colorPrimary)
            }
            holder.itemView.setTag(followTag, follow)
        }
        return holder
    }

    @SuppressLint("SetTextI18n")
    override fun convert(holder: BaseViewHolder, item: UserPreviewsBean) {
        val recyclerview = holder.getView<RecyclerView>(R.id.recyclerview_usershow)
        recyclerview.visibility = if (item.illusts.isEmpty()) View.GONE else View.VISIBLE
        if (item.illusts.isNotEmpty()) {
            val userShowIllustAdapter: SquareMediumAdapter
            if (recyclerview.adapter == null) {
                userShowIllustAdapter =
                    SquareMediumAdapter(R.layout.view_user_illust_item, item.illusts)
                recyclerview.apply {
                    adapter = userShowIllustAdapter
                    layoutManager = LinearLayoutManager(
                        holder.itemView.context,
                        LinearLayoutManager.HORIZONTAL,
                        false
                    )
                    // No shared RecycledViewPool: BRVAH binds click listeners to the adapter that created the ViewHolder (#132).
                    setHasFixedSize(true)
                    isNestedScrollingEnabled = false
                }
            } else {
                userShowIllustAdapter = recyclerview.adapter as SquareMediumAdapter
                userShowIllustAdapter.setNewInstance(item.illusts)
            }

            userShowIllustAdapter.setOnItemClickListener { _, view, position ->
                DataHolder.setIllustList(item.illusts)
                val options = if (PxEZApp.animationEnable) {
                    val mainimage = view.findViewById<ImageView>(R.id.imageview)
                    ActivityOptions.makeSceneTransitionAnimation(
                        context as Activity,
                        Pair(mainimage, "mainimage"),
                        //Pair(username, "username"),
                        //Pair(userImage, "userimage")
                    ).toBundle()
                } else null
                PictureActivity.start(
                    context,
                    userShowIllustAdapter.data[position].id,
                    position,
                    squareThumbHint = true,
                    options = options
                )
            }
        }
        val userImage = holder.getView<NiceImageView>(R.id.imageview_usershow)
        @Suppress("UNCHECKED_CAST")
        val follow = holder.itemView.getTag(followTag) as MutableLiveData<Boolean>
        (holder.itemView.getTag(userTag) as User?)?.removeBinder(follow)
        follow.value = item.user.is_followed
        item.user.addBinder(item.user.account, follow)
        holder.itemView.setTag(userTag, item.user)
        val username = holder.getView<TextView>(R.id.textview_usershowname)
        username.text = "${item.user.name} : ${item.user.account}"
        Glide.with(userImage.context).load(item.user.profile_image_urls.medium)
            .circleCrop().transition(withCrossFade())
            .into(userImage)
    }

}
