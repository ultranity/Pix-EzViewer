package com.perol.asdpl.pixivez.ui.settings

import android.os.Build
import android.os.Bundle
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.color.DynamicColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.objects.ThemeUtil
import com.perol.asdpl.pixivez.objects.ThemeUtil.showColorThemeDialog
import com.perol.asdpl.pixivez.services.PxEZApp

class ThemeFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        appSettings.initializeThemePreferences()
        addPreferencesFromResource(R.xml.pre_theme)
        listValue(AppSettings.NIGHT_MODE, appSettings.nightMode).setOnPreferenceChangeListener { _, value ->
            appSettings.nightMode = (value as String).toInt()
            ThemeUtil.applyNightMode()
            true
        }
        switchValue(AppSettings.MATERIAL3, appSettings.material3).setOnPreferenceChangeListener { _, value ->
            appSettings.material3 = value as Boolean
            updateColorControls()
            ThemeUtil.resetColor()
            promptActivityRecreation(R.string.title_change_theme)
            true
        }
        switchValue(AppSettings.DYNAMIC_COLOR, appSettings.dynamicColor)
            .setOnPreferenceChangeListener { _, value ->
                appSettings.dynamicColor = value as Boolean
                applyColors()
                true
            }
        switchValue(AppSettings.HARMONIZE_COLOR, appSettings.harmonizeColor)
            .setOnPreferenceChangeListener { _, value ->
                appSettings.harmonizeColor = value as Boolean
                applyColors()
                true
            }
        findPreference<Preference>("theme")!!.setOnPreferenceClickListener {
            showColorThemeDialog(this, it)
            true
        }
        updateColorControls()

        listOf(
            switchValue(AppSettings.BOTTOM_APP_BAR, appSettings.bottomAppBar),
            switchValue(AppSettings.REFRESH_TAB, appSettings.refreshTab),
            switchValue(AppSettings.BANNER_AUTO_LOOP, appSettings.bannerAutoLoop),
        ).forEach {
            it.setOnPreferenceChangeListener { _, _ ->
                promptActivityRecreation(R.string.title_change_theme)
                true
            }
        }
        switchValue(AppSettings.PICTURE_ACTION_BAR, appSettings.showPictureActionBar)
        switchValue(AppSettings.PICTURE_STATUS_BAR, appSettings.showPictureStatusBar)
        switchValue(AppSettings.ANIMATION, appSettings.animation)
    }

    private fun updateColorControls() {
        val supportsDynamicColor = DynamicColors.isDynamicColorAvailable()
        val dynamic = appSettings.material3 && appSettings.dynamicColor
        val supportsHarmonize = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        findPreference<Preference>(AppSettings.DYNAMIC_COLOR)!!.apply {
            isEnabled = supportsDynamicColor && appSettings.material3
            if (!supportsDynamicColor) summary = getString(R.string.dynamicColorAPIAlert)
        }
        findPreference<Preference>(AppSettings.HARMONIZE_COLOR)!!.apply {
            isEnabled = supportsHarmonize && !dynamic
            summary = when {
                !supportsHarmonize -> getString(R.string.harmonizeColorAPIAlert)
                dynamic -> "Dynamic"
                else -> null
            }
        }
        findPreference<Preference>("theme")!!.apply {
            isEnabled = !dynamic
            summary = if (dynamic) "Dynamic" else appSettings.colorTheme
        }
    }

    private fun applyColors() {
        updateColorControls()
        ThemeUtil.resetColor()
        PxEZApp.ActivityCollector.recreate()
    }
}
