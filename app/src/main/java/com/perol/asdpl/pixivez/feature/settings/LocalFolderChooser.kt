package com.perol.asdpl.pixivez.feature.settings

import android.content.Context
import android.content.DialogInterface
import android.os.Build
import android.os.storage.StorageManager
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.getSystemService
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.storage.isSafeStoragePath
import com.perol.asdpl.pixivez.data.storage.localVolumeDirectories
import com.perol.asdpl.pixivez.databinding.DialogLocalFolderChooserBinding
import com.perol.asdpl.pixivez.databinding.ItemLocalFolderBinding
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.getInputField
import com.perol.asdpl.pixivez.ui.common.dialog.setInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator

/**
 * Picks the download folder on local storage with direct file access, in place of the system folder picker: browse
 * folders, create one, and use the folder shown. With more than one volume, going up from a volume lists the volumes.
 */
internal class LocalFolderChooser(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val onChosen: (File) -> Unit,
) {
    private sealed interface Row {
        data object Up : Row

        data class Volume(
            val directory: File,
            val label: String,
        ) : Row

        data class Folder(
            val directory: File,
        ) : Row
    }

    private val volumes =
        localVolumeDirectories(context).map { Row.Volume(it, volumeLabel(it)) }
    private val binding = DialogLocalFolderChooserBinding.inflate(LayoutInflater.from(context))
    private val adapter = RowAdapter()
    private lateinit var dialog: AlertDialog

    /** The folder shown; null shows the list of volumes. */
    private var current: File? = null

    fun show(start: File) {
        binding.folders.layoutManager = LinearLayoutManager(context)
        binding.folders.adapter = adapter
        // A steady height while browsing, at most half the screen.
        binding.folders.updateLayoutParams<ViewGroup.LayoutParams> {
            height = minOf(context.resources.displayMetrics.heightPixels / 2, (360 * context.resources.displayMetrics.density).toInt())
        }
        dialog =
            MaterialDialogs(context).show(owner) {
                setTitle(" ")
                setView(binding.root)
                setPositiveButton(R.string.folder_chooser_use) { _, _ -> current?.let(onChosen) }
                setNeutralButton(R.string.folder_chooser_new, null)
                cancelButton()
                onShow { dialog ->
                    // Set here so the button does not close the chooser.
                    dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener { askFolderName() }
                }
            }
        open(start)
    }

    private fun open(folder: File?) {
        current = folder
        dialog.setTitle(
            folder?.let { dir -> volumes.firstOrNull { it.directory == dir }?.label ?: dir.name }
                ?: context.getString(R.string.folder_chooser_volumes),
        )
        binding.path.text = folder?.path.orEmpty()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled = folder != null
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).isEnabled = folder != null
        owner.lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) { rows(folder) }
            if (current == folder) adapter.submit(rows)
        }
    }

    private fun rows(folder: File?): List<Row> {
        if (folder == null) return volumes
        val collator = Collator.getInstance()
        val folders =
            folder
                .listFiles { file -> file.isDirectory && !file.name.startsWith(".") }
                .orEmpty()
                .sortedWith(compareBy(collator) { it.name })
                .map(Row::Folder)
        return listOfNotNull(Row.Up.takeIf { parent(folder) != folder }) + folders
    }

    /** The folder above [folder]: null (the volume list) above a volume when there are several, else [folder] itself. */
    private fun parent(folder: File): File? =
        if (volumes.any { it.directory == folder }) {
            if (volumes.size > 1) null else folder
        } else {
            folder.parentFile
        }

    private fun askFolderName() {
        val parent = current ?: return
        MaterialDialogs(context).show(owner) {
            setTitle(R.string.folder_chooser_new)
            setInput(showIME = true) {
                hint = context.getString(R.string.folder_chooser_name)
                editText!!.setSingleLine()
            }
            confirmButton { dialog, _ ->
                val name = getInputField(dialog).text.toString().trim()
                owner.lifecycleScope.launch {
                    val created =
                        name.isNotEmpty() &&
                            isSafeStoragePath(listOf(name)) &&
                            withContext(Dispatchers.IO) { File(parent, name).let { it.isDirectory || it.mkdir() } }
                    if (created) {
                        open(File(parent, name))
                    } else {
                        Toast.makeText(context, R.string.folder_chooser_create_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            cancelButton()
        }
    }

    private fun volumeLabel(directory: File): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.getSystemService<StorageManager>()?.getStorageVolume(directory)?.getDescription(context)
        } else {
            null
        } ?: directory.name

    private inner class RowAdapter : RecyclerView.Adapter<RowAdapter.Holder>() {
        private var rows: List<Row> = emptyList()

        @Suppress("NotifyDataSetChanged") // A new folder replaces every row.
        fun submit(next: List<Row>) {
            rows = next
            notifyDataSetChanged()
            binding.folders.scrollToPosition(0)
        }

        override fun getItemCount() = rows.size

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ) = Holder(ItemLocalFolderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(
            holder: Holder,
            position: Int,
        ) = holder.bind(rows[position])

        inner class Holder(
            private val item: ItemLocalFolderBinding,
        ) : RecyclerView.ViewHolder(item.root) {
            fun bind(row: Row) {
                when (row) {
                    Row.Up -> {
                        item.icon.setImageResource(R.drawable.ic_arrow_upward)
                        item.name.setText(R.string.folder_chooser_up)
                    }
                    is Row.Volume -> {
                        item.icon.setImageResource(R.drawable.ic_storage_volume)
                        item.name.text = row.label
                    }
                    is Row.Folder -> {
                        item.icon.setImageResource(R.drawable.ic_folder_downloads)
                        item.name.text = row.directory.name
                    }
                }
                item.root.setOnClickListener {
                    open(
                        when (row) {
                            Row.Up -> parent(requireNotNull(current))
                            is Row.Volume -> row.directory
                            is Row.Folder -> row.directory
                        },
                    )
                }
            }
        }
    }
}
