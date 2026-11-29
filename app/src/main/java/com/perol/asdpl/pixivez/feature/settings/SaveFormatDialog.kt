package com.perol.asdpl.pixivez.feature.settings

import android.content.Context
import android.view.LayoutInflater
import androidx.lifecycle.LifecycleOwner
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.databinding.DialogSaveFormatBinding
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.setScrollableView

internal fun showSaveFormatDialog(
    context: Context,
    owner: LifecycleOwner,
    format: String,
    separator: String,
    onSave: (String, String) -> Unit,
) {
    MaterialDialogs(context).show(owner) {
        val binding = DialogSaveFormatBinding.inflate(LayoutInflater.from(this.context))
        val formatInput = binding.customizedformat
        formatInput.setText(format)
        binding.tagSeparator.setText(separator)

        val editable = formatInput.editableText
        for (i in 1 until binding.formatDescTable.childCount) {
            binding.formatDescTable.getChildAt(i).setOnClickListener {
                editable.insert(formatInput.selectionStart, it.tag.toString())
            }
        }
        for (i in 1 until binding.formatSampleTable.childCount) {
            binding.formatSampleTable.getChildAt(i).setOnClickListener {
                editable.clear()
                editable.insert(0, it.tag.toString())
            }
        }

        setTitle(R.string.saveformat)
        setScrollableView(binding.root, horizontalPadding = true)
        confirmButton(R.string.save) { _, _ ->
            onSave(formatInput.text.toString(), binding.tagSeparator.text.toString())
        }
        cancelButton()
    }
}
