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

package com.perol.asdpl.pixivez.feature.account

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.databinding.ViewAccountItemBinding
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs

class AccountChoiceAdapter(
    private val deleteAccount: (UserEntity) -> Unit,
    private val selectAccount: (UserEntity) -> Unit,
    private val showToken: (UserEntity) -> Unit,
) : ListAdapter<UserEntity, AccountChoiceAdapter.Holder>(DIFF) {
    class Holder(
        val binding: ViewAccountItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        var item: UserEntity? = null
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(
        ViewAccountItemBinding.inflate(LayoutInflater.from(parent.context), parent, false),
    ).also { holder ->
        holder.binding.root.setOnClickListener { holder.item?.let(selectAccount) }
        holder.binding.root.setOnLongClickListener {
            holder.item?.let(showToken)
            true
        }
        holder.binding.imageviewDelete.setOnClickListener {
            holder.item?.let { user ->
                MaterialDialogs(holder.binding.root.context).show {
                    setTitle(R.string.confirm_title)
                    setMessage(user.username)
                    confirmButton { _, _ -> deleteAccount(user) }
                    cancelButton()
                }
            }
        }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        val item = getItem(position)
        holder.item = item
        val binding = holder.binding
        val context = binding.root.context
        Glide
            .with(context)
            .load(item.userimage)
            .circleCrop()
            .into(binding.imageviewUser)
        binding.textviewUser.text = item.username
        binding.textviewEmail.text = if (item.Authorization.isEmpty()) context.getString(R.string.login_expired) else item.useremail
        val active = AppDataRepo.accountState.value as? AccountState.Ready
        val isCurrent = active?.user?.Id == item.Id
        binding.root.isClickable = !isCurrent
        binding.imageviewDelete.setImageResource(
            if (isCurrent) R.drawable.ic_check_black_24dp else android.R.drawable.ic_menu_close_clear_cancel,
        )
    }

    companion object {
        private val DIFF =
            object : DiffUtil.ItemCallback<UserEntity>() {
                override fun areItemsTheSame(
                    oldItem: UserEntity,
                    newItem: UserEntity,
                ) = oldItem.Id == newItem.Id

                override fun areContentsTheSame(
                    oldItem: UserEntity,
                    newItem: UserEntity,
                ) = oldItem == newItem
            }
    }
}
