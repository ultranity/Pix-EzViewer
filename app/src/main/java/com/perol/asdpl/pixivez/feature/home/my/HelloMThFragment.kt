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

package com.perol.asdpl.pixivez.feature.home.my

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.tabs.TabLayoutMediator
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.databinding.FragmentHelloMainBinding
import com.perol.asdpl.pixivez.ui.common.UpToTopFragment
import com.perol.asdpl.pixivez.ui.common.UpToTopListener
import com.perol.asdpl.pixivez.ui.common.argument

/**
 * Fragment of thread from User followed
 */
class HelloMThFragment : UpToTopFragment() {
    private var TAG: String by argument()
    private lateinit var binding: FragmentHelloMainBinding
    private var tabLayoutMediator: TabLayoutMediator? = null
    override val fragmentGetter = { position: Int -> childFragmentManager.findFragmentByTag("f$position") }
    private val upToTopListener by lazy {
        UpToTopListener(
            fragmentGetter = fragmentGetter,
            tabSelected = { topTab = it },
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentHelloMainBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun loadData() {
        val account = AppDataRepo.accountState.value as? AccountState.Ready ?: return
        setupPager(account.user.userid)
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        if (isLoaded) {
            (AppDataRepo.accountState.value as? AccountState.Ready)?.let { setupPager(it.user.userid) }
        }
    }

    private fun setupPager(userId: Int) {
        binding.viewpager.adapter = HelloMThViewPager(this, userId)
        tabLayoutMediator =
            TabLayoutMediator(binding.tablayout, binding.viewpager, false, false) { tab, position ->
                tab.setText(if (position == 0) R.string.new1 else R.string.painter)
            }.also { it.attach() }
        binding.tablayout.addOnTabSelectedListener(upToTopListener)
        topTab = binding.tablayout.getTabAt(binding.viewpager.currentItem)
    }

    override fun onDestroyView() {
        tabLayoutMediator?.detach()
        tabLayoutMediator = null
        binding.tablayout.removeOnTabSelectedListener(upToTopListener)
        binding.viewpager.adapter = null
        topTab = null
        super.onDestroyView()
    }

    companion object {
        @JvmStatic
        fun newInstance(tag: String) =
            HelloMThFragment().apply {
                TAG = tag
            }
    }
}
