package com.perol.asdpl.pixivez.feature.settings

import android.content.ComponentName
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.dialog.DialogGridAdapter
import com.perol.asdpl.pixivez.ui.common.dialog.DialogGridItem
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.setGrid
import timber.log.Timber

internal class LauncherIconSettings(
    private val fragment: PreferenceFragmentCompat,
) {
    private val components by lazy {
        listOf("pure", "normal", "triangle", "md").map { name ->
            ComponentName(fragment.requireContext().packageName, "com.perol.asdpl.pixivez.$name")
        }
    }

    fun bind() {
        fragment.findPreference<Preference>("icons")!!.setOnPreferenceClickListener {
            showDialog()
            true
        }
    }

    private fun showDialog() {
        val items =
            listOf(
                DialogGridItem("Pure", icon = R.mipmap.ic_launcher_blue),
                DialogGridItem("MD", icon = R.mipmap.ic_launcher),
                DialogGridItem("Triangle", icon = R.mipmap.ic_launcherep),
                DialogGridItem("Probe", icon = R.mipmap.ic_launchermd),
            )
        val adapter = DialogGridAdapter(items, selectable = true)
        MaterialDialogs(fragment.requireContext()).show(fragment.viewLifecycleOwner) {
            setTitle(R.string.title_change_icon)
            setGrid(adapter)
            cancelButton()
            confirmButton(R.string.action_change) { _, _ ->
                val selected = adapter.selectedPosition
                if (selected != RecyclerView.NO_POSITION) changeComponent(selected)
            }
        }
    }

    private fun changeComponent(position: Int) {
        Toasty.show(R.string.changeing_icon_tip, Toast.LENGTH_LONG)
        val packageManager = fragment.requireActivity().packageManager
        val selected = components[position]
        Timber.tag("compon").d(selected.packageName)
        enable(packageManager, selected)
        components.filter { it != selected }.forEach { disable(packageManager, it) }
    }

    private fun enable(
        packageManager: PackageManager,
        component: ComponentName,
    ) {
        if (packageManager.getComponentEnabledSetting(component) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        ) {
            return
        }
        packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    private fun disable(
        packageManager: PackageManager,
        component: ComponentName,
    ) {
        if (packageManager.getComponentEnabledSetting(component) ==
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        ) {
            return
        }
        packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}
