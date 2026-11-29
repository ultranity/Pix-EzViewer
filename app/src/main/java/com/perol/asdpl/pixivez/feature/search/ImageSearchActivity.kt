package com.perol.asdpl.pixivez.feature.search

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.open
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.databinding.ActivityImageSearchBinding
import com.perol.asdpl.pixivez.databinding.DialogImageSearchSettingsBinding
import com.perol.asdpl.pixivez.feature.search.image.ImageSearchAdapter
import com.perol.asdpl.pixivez.feature.search.image.ImageSearchEngineId
import com.perol.asdpl.pixivez.feature.search.image.ImageSearchViewModel
import com.perol.asdpl.pixivez.feature.search.image.imageSearchRows
import com.perol.asdpl.pixivez.feature.web.WebViewActivity
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.util.ClipBoardUtil
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class ImageSearchActivity : RinkActivity() {
    private val model: ImageSearchViewModel by viewModels()
    private val picker =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let(::search)
        }
    private lateinit var binding: ActivityImageSearchBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityImageSearchBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val adapter =
            ImageSearchAdapter(
                retry = model::retry,
                expand = model::showLowSimilarity,
                openBrowser = ::openBrowser,
                openItem = { item ->
                    val target = item.pixivTarget
                    if (target == null) openBrowser(item.sourceUrl) else target.open(this)
                },
                copyLink = { url ->
                    ClipBoardUtil.putTextIntoClipboard(this, url, showHint = false, label = getString(R.string.copy_link))
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        com.perol.asdpl.pixivez.ui.common.Toasty
                            .show(R.string.image_search_link_copied, context = this)
                    }
                },
            )
        binding.results.layoutManager = LinearLayoutManager(this)
        binding.results.adapter = adapter
        if (!systemAnimationsEnabled()) binding.results.itemAnimator = null
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.image_search_pick -> pickImage()
                R.id.image_search_settings -> showSettings()
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        binding.pickImage.setOnClickListener { pickImage() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    val hasImage = state.uri != null
                    binding.pickImage.isVisible = !hasImage
                    binding.results.isVisible = hasImage
                    binding.toolbar.menu
                        .findItem(R.id.image_search_pick)
                        .isVisible = hasImage
                    adapter.submitList(imageSearchRows(state))
                }
            }
        }

        if (savedInstanceState == null) handleShare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND || intent.type?.startsWith("image/") != true) return
        val image =
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.uri
        if (image?.scheme == "content") search(image)
    }

    private fun pickImage() {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun search(uri: Uri) {
        binding.results.scrollToPosition(0)
        model.search(uri)
    }

    private fun showSettings() {
        val settings = DialogImageSearchSettingsBinding.inflate(layoutInflater)
        val enabled = model.enabledEngines
        val checkboxes =
            ImageSearchEngineId.entries.associateWith { engine ->
                MaterialCheckBox(settings.root.context).apply {
                    text = engine.label
                    isChecked = engine in enabled
                    settings.engines.addView(this, settings.engines.childCount - 1)
                }
            }
        settings.apiKey.setText(model.sauceNaoApiKey)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.image_search_settings)
            .setView(settings.root)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                model.updateSettings(
                    checkboxes.filterValues { it.isChecked }.keys,
                    settings.apiKey.text
                        .toString()
                        .trim()
                        .ifEmpty { null },
                )
            }.show()
    }

    private fun openBrowser(url: String) {
        if (url.toHttpUrlOrNull() == null) return
        startActivity(Intent(this, WebViewActivity::class.java).putExtra("url", url))
    }
}
