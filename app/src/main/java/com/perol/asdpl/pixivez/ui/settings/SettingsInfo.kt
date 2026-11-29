package com.perol.asdpl.pixivez.ui.settings

import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.net.toUri
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.BuildConfig
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.base.linear
import com.perol.asdpl.pixivez.databinding.DialogMeBinding
import com.perol.asdpl.pixivez.databinding.SimpleTextItemBinding
import com.perol.asdpl.pixivez.objects.ClipBoardUtil
import com.perol.asdpl.pixivez.objects.CrashHandler
import com.perol.asdpl.pixivez.objects.InteractionUtil
import com.perol.asdpl.pixivez.objects.Toasty
import com.perol.asdpl.pixivez.services.AppUpdater
import com.perol.asdpl.pixivez.ui.pic.PictureActivity
import com.perol.asdpl.pixivez.ui.user.UserMActivity
import java.io.File

internal class SettingsInfo(private val fragment: PreferenceFragmentCompat) {
    fun bind() {
        fragment.findPreference<Preference>("version")!!.apply {
            try {
                summary = context.packageManager.getPackageInfo(context.packageName, 0).versionName
            } catch (error: Exception) {
                CrashHandler.instance.e("VersionInfo", "Exception", error)
            }
            setOnPreferenceClickListener {
                open("https://github.com/ultranity/Pix-EzViewer")
                true
            }
        }
        fragment.findPreference<Preference>("me")!!.setOnPreferenceClickListener {
            showMe()
            true
        }
        fragment.findPreference<Preference>("me0")!!.setOnPreferenceClickListener {
            open("https://github.com/ultranity")
            true
        }
        fragment.findPreference<Preference>("check")!!.setOnPreferenceClickListener {
            AppUpdater.checkUpgrade(fragment.requireActivity(), true)
            true
        }
        fragment.findPreference<Preference>("view_report")!!.setOnPreferenceClickListener {
            showCrashReports()
            true
        }
        fragment.findPreference<Preference>("view_logs")!!.setOnPreferenceClickListener {
            showLogs()
            true
        }
    }

    private fun showMe() {
        val binding = DialogMeBinding.inflate(fragment.layoutInflater)
        MaterialDialogs(fragment.requireContext()).show { setView(binding.root) }
        binding.bg.setOnClickListener {
            val url = if (BuildConfig.FLAVOR == "play") {
                "https://youtu.be/Wu4fVGsEn8s"
            } else {
                "https://www.bilibili.com/video/BV1E741137mf"
            }
            open(url)
        }
    }

    private fun open(url: String) {
        fragment.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    }

    private fun showCrashReports() {
        val files = fragment.requireActivity().filesDir.list { _, name -> name.endsWith(".cr") }
            ?: emptyArray()
        val reports = files.map { name ->
            File(fragment.requireActivity().filesDir, name).readText()
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\:", ":")
        }
        MaterialDialogs(fragment.requireContext()).show {
            setTitle(R.string.crash_title)
            setLogItems(reports) { item ->
                ClipBoardUtil.putTextIntoClipboard(fragment.requireContext(), item.toString())
            }
            confirmButton()
            setNeutralButton(R.string.clearhistory) { _, _ ->
                files.forEach { File(fragment.requireActivity().filesDir, it).delete() }
            }
        }
    }

    private fun showLogs() {
        MaterialDialogs(fragment.requireContext()).show {
            setTitle("Logs")
            setLogItems(CrashHandler.instance.logs.toList()) { item ->
                ClipBoardUtil.putTextIntoClipboard(fragment.requireContext(), item.toString())
            }
            setNegativeButton("Actions") { _, _ ->
                MaterialDialogs(fragment.requireContext()).show {
                    setTitle("Failed Actions")
                    setView(RecyclerView(context).linear().apply {
                        adapter = LogListAdapter(
                            InteractionUtil.failedActions.toList(),
                            onClick = { (id, action) ->
                                when (action) {
                                    "like", "unlike" -> PictureActivity.start(fragment.requireContext(), id)
                                    "follow", "unfollow" -> UserMActivity.start(fragment.requireContext(), id)
                                    else -> Toasty.error(fragment.requireContext(), "Unknown action")
                                }
                            },
                        )
                    })
                    confirmButton()
                    setNeutralButton(R.string.clearhistory) { _, _ ->
                        InteractionUtil.failedActions.clear()
                    }
                }
            }
            confirmButton()
            setNeutralButton(R.string.clearhistory) { _, _ -> CrashHandler.instance.logs.clear() }
        }
    }

    private fun MaterialDialogs.setLogItems(
        items: List<Any>,
        onLongClick: (Any) -> Unit,
    ) {
        setView(RecyclerView(context).linear().apply {
            adapter = LogListAdapter(
                items,
                onClick = { item ->
                    MaterialDialogs(fragment.requireContext()).show { setMessage(item.toString()) }
                },
                onLongClick = onLongClick,
            )
        })
    }
}

private class LogListAdapter<T : Any>(
    items: List<T>,
    private val onClick: (T) -> Unit,
    private val onLongClick: ((T) -> Unit)? = null,
) : ListAdapter<T, LogListAdapter.Holder>(object : DiffUtil.ItemCallback<T>() {
    override fun areItemsTheSame(oldItem: T, newItem: T) = oldItem == newItem
    override fun areContentsTheSame(oldItem: T, newItem: T) = oldItem == newItem
}) {
    init {
        submitList(items)
    }

    class Holder(val binding: SimpleTextItemBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(SimpleTextItemBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        holder.binding.text.text = item.toString()
        holder.itemView.setOnClickListener { onClick(item) }
        onLongClick?.let { callback ->
            holder.itemView.setOnLongClickListener {
                callback(item)
                true
            }
        }
    }
}
