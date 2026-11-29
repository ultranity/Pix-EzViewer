package com.perol.asdpl.pixivez.feature.settings

import android.content.ComponentName
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.dialog.DialogGridAdapter
import com.perol.asdpl.pixivez.ui.common.dialog.DialogGridItem
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.setGrid

/** The launcher `activity-alias` entries in the manifest; [alias] and [enabledByDefault] must match it. */
internal enum class LauncherIcon(
    val alias: String,
    val label: String,
    @DrawableRes val icon: Int,
    val enabledByDefault: Boolean,
) {
    PURE("pure", "Pure", R.mipmap.ic_launcher_blue, true),
    NORMAL("normal", "MD", R.mipmap.ic_launcher, false),
    TRIANGLE("triangle", "Triangle", R.mipmap.ic_launcherep, false),
    PROBE("md", "Probe", R.mipmap.ic_launchermd, false),
    ;

    companion object {
        /** The alias the launcher shows, given each alias' [PackageManager] enabled setting. */
        fun current(enabledSetting: (LauncherIcon) -> Int): LauncherIcon? =
            entries.firstOrNull {
                when (enabledSetting(it)) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> it.enabledByDefault
                    else -> false
                }
            }
    }
}

internal class LauncherIconSettings(
    private val fragment: PreferenceFragmentCompat,
) {
    private val preference by lazy { fragment.findPreference<Preference>("icons")!! }
    private val packageManager get() = fragment.requireContext().packageManager

    private fun LauncherIcon.component() = ComponentName(fragment.requireContext().packageName, "com.perol.asdpl.pixivez.$alias")

    private fun current() = LauncherIcon.current { packageManager.getComponentEnabledSetting(it.component()) }

    fun bind() {
        preference.setOnPreferenceClickListener {
            showDialog()
            true
        }
        showCurrent()
    }

    private fun showCurrent() {
        val icon = current()
        if (icon == null) preference.icon = null else preference.setIcon(icon.icon)
    }

    private fun showDialog() {
        val items = LauncherIcon.entries.map { DialogGridItem(it.label, icon = it.icon) }
        val selected = current()?.ordinal ?: RecyclerView.NO_POSITION
        val adapter = DialogGridAdapter(items, selectable = true, initialSelectedPosition = selected)
        MaterialDialogs(fragment.requireContext()).show(fragment.viewLifecycleOwner) {
            setTitle(R.string.title_change_icon)
            setGrid(adapter)
            cancelButton()
            confirmButton(R.string.action_change) { _, _ ->
                val choice = LauncherIcon.entries.getOrNull(adapter.selectedPosition)
                if (choice != null && choice != current()) change(choice)
            }
        }
    }

    private fun change(choice: LauncherIcon) {
        Toasty.show(R.string.changeing_icon_tip, Toast.LENGTH_LONG)
        // Enable the new alias before disabling the others so one launcher entry always exists.
        setEnabled(choice, true)
        LauncherIcon.entries.filter { it != choice }.forEach { setEnabled(it, false) }
        showCurrent()
    }

    private fun setEnabled(
        icon: LauncherIcon,
        enabled: Boolean,
    ) {
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val component = icon.component()
        if (packageManager.getComponentEnabledSetting(component) != state) {
            packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        }
    }
}
