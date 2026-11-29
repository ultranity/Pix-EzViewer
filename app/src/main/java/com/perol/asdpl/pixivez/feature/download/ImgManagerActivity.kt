/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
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
package com.perol.asdpl.pixivez.feature.download

import android.content.ContentResolver
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.databinding.ActivityImgManagerBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.settings.showSaveFormatDialog
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.max
import kotlin.math.min

class ImgManagerActivity : RinkActivity() {
    private val pickFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri ?: return@registerForActivityResult
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { Storage.setImageManagerDirectory(uri) }
                } catch (e: SecurityException) {
                    val message = "folder rejected"
                    Timber.tag("ImgManager").e(e, message)
                    Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                    return@launch
                }
                val folder =
                    withContext(Dispatchers.IO) {
                        Storage.imageManagerDirectory()
                    }
                if (folder == null) {
                    Timber.tag("ImgManager").e("selected folder is unavailable")
                    Toasty.show("selected folder is unavailable", Toast.LENGTH_LONG)
                    return@launch
                }
                reset()
                viewModel.browse(folder)
            }
        }
    private lateinit var binding: ActivityImgManagerBinding
    private lateinit var viewModel: ImgManagerViewModel

    override fun applyContentInsets(content: View) {
        applySafeContentInsets(content, binding.recyclerviewImgManager, listOf(binding.fabStart, binding.fabSettings, binding.fabFolder))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityImgManagerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initView()
        initBind()
    }

    private val imgManagerAdapter =
        ImgManagerAdapter(
            onClick = ::openRow,
            onCheckedChanged = { row, checked -> viewModel.setChecked(row.uri, checked) },
        )

    private fun initView() {
        setSupportActionBar(binding.toolbar)
        supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        binding.recyclerviewImgManager.layoutManager =
            LinearLayoutManager(this)
        binding.recyclerviewImgManager.adapter =
            androidx.recyclerview.widget.ConcatAdapter(
                imgManagerAdapter,
                com.perol.asdpl.pixivez.ui.common.paging.SingleViewAdapter(
                    LayoutInflater.from(this).inflate(R.layout.foot_list, binding.recyclerviewImgManager, false),
                ),
            )

        viewModel = ViewModelProvider(this)[ImgManagerViewModel::class.java]
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.files.collectLatest {
                        imgManagerAdapter.submitList(it)
                        binding.imgCount.text = it.size.toString()
                    }
                }
                launch {
                    viewModel.loading
                        .combine(viewModel.editing) { loading, editing ->
                            loading to editing
                        }.collectLatest { (loading, editing) ->
                            binding.loading.visibility = if (loading) View.VISIBLE else View.GONE
                            binding.fabStart.isEnabled = !loading && !editing
                            binding.swithFilter.isEnabled = !editing
                            binding.swithOnce.isEnabled = !editing
                        }
                }
            }
        }
        if (viewModel.dir.value == null) {
            lifecycleScope.launch {
                val folder =
                    withContext(Dispatchers.IO) {
                        Storage.imageManagerDirectory() ?: Storage.revalidate()
                    }
                folder?.let(viewModel::browse)
            }
        }
        binding.swipeRefreshLayout.setOnRefreshListener {
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { Storage.refreshIndex() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val message = "refresh index failed"
                    Timber.tag("ImgManager").e(e, message)
                    Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                } finally {
                    binding.swipeRefreshLayout.isRefreshing = false
                }
                reset()
                viewModel.refresh()
            }
        }
        binding.swithFilter.isChecked = true
        binding.swithFilter.setOnCheckedChangeListener { compoundButton, state ->
            reset()
        }
        binding.swithOnce.setOnCheckedChangeListener { compoundButton, state ->
            reset()
        }
    }

    private fun reset() {
        getInfo = false
        Glide
            .with(this)
            .load(R.drawable.ic_action_search)
            .thumbnail(0.5f)
            .into(binding.fabStart)
        viewModel.clearSelection()
    }

    private var getInfo = false

    private fun initBind() {
        binding.fabStart.setOnClickListener {
            viewModel.length_filter = binding.swithFilter.isChecked
            viewModel.rename_once = binding.swithOnce.isChecked
            if (viewModel.rename_once) {
                viewModel.getInfo()
            } else {
                if (getInfo) {
                    Glide.with(this).load(R.drawable.ic_action_search).into(binding.fabStart)
                    viewModel.renameAll()
                } else {
                    Glide.with(this).load(R.drawable.ic_action_play).into(binding.fabStart)
                    viewModel.getInfo()
                }
                getInfo = !getInfo
            }
        }
        binding.fabFolder.setOnClickListener {
            pickFolder.launch(viewModel.dir.value?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT })
        }
        binding.fabSettings.setOnClickListener {
            showSaveFormatDialog(this, this, viewModel.saveformat, viewModel.TagSeparator) { format, separator ->
                viewModel.saveformat = format
                viewModel.TagSeparator = separator
                appSettings.setImageManagerNaming(format, separator)
                getInfo = false
                reset()
            }
        }
    }

    private fun openRow(
        row: ImgManagerRow,
        position: Int,
    ) {
        if (row.isDirectory) {
            reset()
            if (row.name == PARENT) viewModel.up() else viewModel.open(row.uri)
        } else {
            val pid = row.pid ?: return
            val items = imgManagerAdapter.currentList
            val start = max(position - 30, 0)
            val works = items.subList(start, min(items.size, start + 60)).mapNotNull { it.pid }
            PictureActivity.start(this, works.toIntArray(), works.indexOf(pid))
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
        }
        return super.onOptionsItemSelected(item)
    }
}
