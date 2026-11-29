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

import android.content.Intent
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp

internal fun PreferenceFragmentCompat.switchValue(
    key: String,
    checked: Boolean,
) = findPreference<SwitchPreferenceCompat>(key)!!.apply { isChecked = checked }

internal fun PreferenceFragmentCompat.listValue(
    key: String,
    selected: Int,
) = findPreference<ListPreference>(key)!!.apply { value = selected.toString() }

internal fun PreferenceFragmentCompat.promptProcessRestart(duration: Int = Snackbar.LENGTH_SHORT) {
    Snackbar
        .make(requireView(), getString(R.string.needtorestart), duration)
        .setAction(R.string.restart_now) {
            val context = requireContext().applicationContext
            context.packageManager
                .getLaunchIntentForPackage(context.packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                ?.let(context::startActivity)
            Runtime.getRuntime().exit(0)
        }.show()
}

internal fun PreferenceFragmentCompat.promptActivityRecreation() {
    Snackbar
        .make(requireView(), getString(R.string.needtorestart), Snackbar.LENGTH_SHORT)
        .setAction(R.string.restart_now) { PxEZApp.ActivityCollector.recreate() }
        .show()
}
