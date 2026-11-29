/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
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

package com.perol.asdpl.pixivez.feature.user

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.TextAppearanceSpan
import android.text.util.Linkify
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.postDelayed
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.chip.Chip
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.UserDetail
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.FragmentUserInfoBinding
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.feature.user.list.UserListFragment
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.view.loadBGImage
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import com.google.android.material.R as MaterialR

private val userDetailJson =
    Json {
        prettyPrint = true
        encodeDefaults = true
    }

internal fun formatUserDetail(userDetail: UserDetail): String = userDetailJson.encodeToString(userDetail)

/**
 * A simple [Fragment] subclass.
 * Use the [UserInfoFragment.newInstance] factory method to
 * create an instance of this fragment.
 */
class UserInfoFragment : Fragment() {
    // TODO: Rename and change types of parameters
    private val viewModel: UserMViewModel by viewModels({ requireActivity() })
    private lateinit var userDetail: UserDetail

    private fun getChip(
        word: String,
        hint: String? = null,
        url: String? = null,
        onclickAction: ((Chip) -> Unit)? = null,
    ): Chip {
        val chip = Chip(activity)
        chip.text = word
        chip.contentDescription = hint
        if (!url.isNullOrBlank()) {
            chip.setOnClickListener {
                val uri = url.toUri()
                val intent = Intent(Intent.ACTION_VIEW, uri)
                startActivity(intent)
            }
        }
        if (onclickAction != null) {
            chip.setOnClickListener {
                onclickAction(chip)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            chip.tooltipText = hint
        } else if (!hint.isNullOrBlank()) {
            chip.setOnLongClickListener {
                chip.text = chip.contentDescription.also { chip.contentDescription = chip.text }
                it.postDelayed(2000) {
                    chip.contentDescription = chip.text.also { chip.text = chip.contentDescription }
                }
                true
            }
        }
        return chip
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.userDetail.filterNotNull().collect {
                    userDetail = it
                    renderUserDetail()
                }
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun renderUserDetail() {
        binding.chipgroup.removeAllViews()
        binding.textViewUsercomment.run {
            autoLinkMask = Linkify.WEB_URLS
            text =
                if (userDetail.user.comment != "") {
                    "${userDetail.user.account}:\r\n${userDetail.user.comment}"
                } else {
                    "~~~"
                }
            binding.cardViewUsercomment.setOnLongClickListener {
                contentDescription = text
                text = formatUserDetail(userDetail)
                it.postDelayed(5000) {
                    text = contentDescription
                }
                true
            }
        }
        loadBGImage(binding.imageviewUserBg, userDetail.profile.background_image_url)
        binding.textviewUsername.text = userDetail.user.name
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            binding.textviewUsername.tooltipText = userDetail.user.account
        }
        binding.textviewUsername.setOnClickListener {
            MaterialDialogs(requireContext()).show {
                setTitle(R.string.user_info)
                setMessage(userDetail.toString())
                setPositiveButton(R.string.ok) { _, _ -> }
            }
        }
        binding.textviewId.text = "ID:$userid"

        binding.chipgroup.addView(
            getChip(
                getString(R.string.followers),
            ) {
                UserListFragment.start(requireContext(), userid, false)
            },
        )
        binding.buttonMypixivStats.text =
            statButtonText(
                userDetail.profile.total_mypixiv_users,
                getString(R.string.goodpfriend),
            )
        binding.buttonMypixivStats.visibility = View.VISIBLE
        binding.buttonMypixivStats.contentDescription =
            getString(
                R.string.user_stat_count,
                getString(R.string.goodpfriend),
                userDetail.profile.total_mypixiv_users,
            )
        binding.buttonMypixivStats.setOnClickListener {
            UserListFragment.start(requireContext(), userid, null, true)
        }
        binding.buttonFollowingStats.text =
            statButtonText(
                userDetail.profile.total_follow_users,
                getString(R.string.followings),
            )
        binding.buttonFollowingStats.visibility = View.VISIBLE
        binding.buttonFollowingStats.contentDescription =
            getString(
                R.string.user_stat_count,
                getString(R.string.followings),
                userDetail.profile.total_follow_users,
            )
        binding.buttonFollowingStats.setOnClickListener {
            UserListFragment.start(requireContext(), userid, true)
        }
        binding.userStats.visibility = View.VISIBLE

        if (!userDetail.profile.twitter_account.isNullOrBlank()) {
            binding.chipgroup.addView(
                getChip(
                    "twitter@" + userDetail.profile.twitter_account,
                    "twitter",
                    userDetail.profile.twitter_url,
                ).also { it.setTextColor(ContextCompat.getColor(requireContext(), R.color.splash)) },
            )
        }
        if (userDetail.profile_publicity.pawoo) {
            binding.chipgroup.addView(
                getChip(
                    "pawoo",
                    "pawoo",
                    userDetail.profile.pawoo_url,
                ).also { it.setTextColor(Color.YELLOW) },
            )
        }
        if (userDetail.profile.total_illusts > 0) {
            binding.chipgroup.addView(
                getChip(getString(R.string.user_stat_count, getString(R.string.illust), userDetail.profile.total_illusts)) {
                    viewModel.currentTab.value = 0
                },
            )
        }
        if (userDetail.profile.total_manga > 0) {
            binding.chipgroup.addView(
                getChip(getString(R.string.user_stat_count, getString(R.string.manga), userDetail.profile.total_manga)) {
                    viewModel.currentTab.value = 1
                },
            )
        }
        if (userDetail.profile.total_illust_bookmarks_public > 0) {
            binding.chipgroup.addView(
                getChip(
                    getString(R.string.user_stat_count, getString(R.string.bookmark), userDetail.profile.total_illust_bookmarks_public),
                ) {
                    viewModel.currentTab.value = 3
                },
            )
        }
        if (userDetail.profile.webpage.isNotBlank()) {
            binding.chipgroup.addView(
                getChip(userDetail.profile.webpage, "webpage", userDetail.profile.webpage),
            )
        }
        val chips =
            ArrayList<Pair<String?, String>>().apply {
                add(userDetail.profile.gender to "gender")
                add(userDetail.profile.birth to "birth")
                add("${userDetail.profile.region} ${userDetail.profile.country_code}" to "country")
                add(userDetail.profile.job to "job")
                add(userDetail.workspace.tool to "tool")
                add(userDetail.workspace.tablet to "tablet")
                add(userDetail.workspace.printer to "printer")
                add(userDetail.workspace.monitor to "monitor")
                add(userDetail.workspace.chair to "chair")
            }
        chips.filter { it.first.isNullOrBlank().not() }.forEach {
            binding.chipgroup.addView(getChip(it.first!!, it.second))
        }
        binding.chipgroup.addView(
            getChip(getString(R.string.related), "user_related") {
                UserListFragment.start(requireContext(), userid, null, false)
            }.also {
                it.setTextColor(requireContext().workHighlightColor())
            },
        )
    }

    private fun statButtonText(
        count: Int,
        label: String,
    ): SpannableString {
        val value = count.toString()
        val text = SpannableString("$value\n$label")
        val numberAppearance =
            TypedValue().also {
                requireContext().theme.resolveAttribute(MaterialR.attr.textAppearanceHeadlineSmallEmphasized, it, true)
            }
        val labelAppearance =
            TypedValue().also {
                requireContext().theme.resolveAttribute(MaterialR.attr.textAppearanceLabelMedium, it, true)
            }
        text.setSpan(
            TextAppearanceSpan(requireContext(), numberAppearance.resourceId),
            0,
            value.length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        text.setSpan(
            ForegroundColorSpan(ThemeUtil.getColorPrimary(requireContext())),
            0,
            value.length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        text.setSpan(
            TextAppearanceSpan(requireContext(), labelAppearance.resourceId),
            value.length + 1,
            text.length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        return text
    }

    private var userid: Int by argument()

    private var _binding: FragmentUserInfoBinding? = null
    private val binding get() = requireNotNull(_binding)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        // Inflate the layout for this fragment
        _binding = FragmentUserInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        fun newInstance(userid: Int): Fragment =
            UserInfoFragment().apply {
                this.userid = userid
            }
    }
}
