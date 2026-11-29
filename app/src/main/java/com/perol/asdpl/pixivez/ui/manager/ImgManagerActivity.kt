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
package com.perol.asdpl.pixivez.ui.manager

import android.os.Bundle
import android.view.View
import android.view.LayoutInflater
import android.view.MenuItem
import android.content.ContentResolver
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.afollestad.materialdialogs.LayoutMode
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.bottomsheets.BottomSheet
import com.afollestad.materialdialogs.customview.customView
import com.afollestad.materialdialogs.lifecycle.lifecycleOwner
import com.bumptech.glide.Glide
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.databinding.ActivityImgManagerBinding
import com.perol.asdpl.pixivez.databinding.DialogSaveFormatBinding
import com.perol.asdpl.pixivez.objects.CrashHandler
import com.perol.asdpl.pixivez.objects.Storage
import com.perol.asdpl.pixivez.ui.pic.PictureActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

class ImgManagerActivity : RinkActivity() {
    private val pickFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri ?: return@registerForActivityResult
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { Storage.grant(Storage.KEY_BROWSE_DIR, uri) }
                } catch (e: SecurityException) {
                    CrashHandler.instance.e("ImgManager", "folder rejected", e, toast = true)
                    return@launch
                }
                val folder = withContext(Dispatchers.IO) {
                    Storage.granted(Storage.KEY_BROWSE_DIR)
                }
                if (folder == null) {
                    CrashHandler.instance.e("ImgManager", "selected folder is unavailable", toast = true)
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

    private val imgManagerAdapter = ImgManagerAdapter(R.layout.view_imgmanager_item) { row, checked ->
        viewModel.setChecked(row.uri, checked)
    }
    private fun initView() {
        setSupportActionBar(binding.toolbar)
        supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        binding.recyclerviewImgManager.layoutManager =
            LinearLayoutManager(this)
        binding.recyclerviewImgManager.adapter = imgManagerAdapter
        imgManagerAdapter.addFooterView(LayoutInflater.from(this).inflate(R.layout.foot_list, null))

        viewModel = ViewModelProvider(this)[ImgManagerViewModel::class.java]
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.files.collectLatest {
                        imgManagerAdapter.setList(it.toMutableList())
                        binding.imgCount.text = it.size.toString()
                    }
                }
                launch {
                    viewModel.loading.combine(viewModel.editing) { loading, editing ->
                        loading to editing
                    }.collectLatest { (loading, editing) ->
                        binding.swipeRefreshLayout.isRefreshing = loading
                        binding.fabStart.isEnabled = !loading && !editing
                        binding.swithFilter.isEnabled = !editing
                        binding.swithOnce.isEnabled = !editing
                    }
                }
            }
        }
        if (viewModel.dir.value == null) lifecycleScope.launch {
            val folder = withContext(Dispatchers.IO) {
                Storage.granted(Storage.KEY_BROWSE_DIR) ?: Storage.revalidate()
            }
            folder?.let(viewModel::browse)
        }
        binding.swipeRefreshLayout.setOnRefreshListener {
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { Storage.refreshIndex() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CrashHandler.instance.e("ImgManager", "refresh index failed", e, toast = true)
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
        Glide.with(this).load(R.drawable.ic_action_search).thumbnail(0.5f).into(binding.fabStart)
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
            // Setup custom view content
            val binding = DialogSaveFormatBinding.inflate(layoutInflater)
            val descTable = binding.formatDescTable
            val sampleTable = binding.formatSampleTable
            val customizedFormatInput = binding.customizedformat
            val tagSeparator = binding.tagSeparator
            customizedFormatInput.setText(viewModel.saveformat)
            tagSeparator.setText(viewModel.TagSeparator)
            val dialog = MaterialDialog(this, BottomSheet(LayoutMode.WRAP_CONTENT))
            dialog.show {
                title(R.string.saveformat)
                customView(view = binding.root, scrollable = true, horizontalPadding = true)
                positiveButton(R.string.save) { dialog ->
                    viewModel.saveformat = "${customizedFormatInput.text}"
                    viewModel.TagSeparator = "${tagSeparator.text}"
                    viewModel.pre.edit().putString("ImgManagerSaveFormat", viewModel.saveformat)
                        .apply()
                    viewModel.pre.edit {
                        putString("ImgManagerTagSeparator", viewModel.TagSeparator)
                    }
                    getInfo = false
                    reset()
                }
                negativeButton(android.R.string.cancel)
                lifecycleOwner(this@ImgManagerActivity)
            }
            val inputEditable = customizedFormatInput.editableText
            for (i in 1 until descTable.childCount)
                descTable.getChildAt(i).setOnClickListener {
                    inputEditable.insert(customizedFormatInput.selectionStart, it.tag.toString())
                }
            for (i in 1 until sampleTable.childCount)
                sampleTable.getChildAt(i).setOnClickListener {
                    inputEditable.clear()
                    inputEditable.insert(0, it.tag.toString())
                }
        }

        imgManagerAdapter.setOnItemClickListener { _, _, position ->
            val items = imgManagerAdapter.data
            val row = items.getOrNull(position) ?: return@setOnItemClickListener
            if (row.isDirectory) {
                reset()
                if (row.name == PARENT) viewModel.up() else viewModel.open(row.uri)
            } else {
                val pid = row.pid
                if (pid != null) {
                    val arrayList = items.subList(
                        max(position - 30, 0),
                        min(
                            items.size,
                            max(position - 30, 0) + 60
                        )
                    ).mapNotNull { it.pid }.toIntArray()
                    PictureActivity.start(this, pid, arrayList)
                }
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
        }
        return super.onOptionsItemSelected(item)
    }
}
