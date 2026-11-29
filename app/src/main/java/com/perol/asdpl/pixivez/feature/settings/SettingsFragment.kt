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

package com.perol.asdpl.pixivez.feature.settings

import android.os.Bundle
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.google.android.material.R as MaterialR

class SettingsFragment : PreferenceFragmentCompat() {
    private val backup = BackupSettings(this) { promptProcessRestart(Snackbar.LENGTH_INDEFINITE) }
    private val network = NetworkSettings(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        backup.restoreState(savedInstanceState)
        super.onCreate(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        backup.saveState(outState)
    }

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        appSettings.initializeMainPreferences()
        appSettings.initializeThemePreferences()
        setPreferencesFromResource(R.xml.pref_settings, rootKey)
        val iconColor = MaterialColors.getColor(requireContext(), MaterialR.attr.colorOnSurfaceVariant, javaClass.simpleName)
        for (index in 0 until preferenceScreen.preferenceCount) {
            val header = preferenceScreen.getPreference(index)
            header.icon = header.icon!!.mutate().apply { setTint(iconColor) }
        }
        network.bind()
        backup.bind()
    }
}
