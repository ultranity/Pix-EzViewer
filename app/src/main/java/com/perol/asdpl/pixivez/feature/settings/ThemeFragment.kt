package com.perol.asdpl.pixivez.feature.settings

import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.HarmonizedColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil.showColorThemeDialog
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil.showWorkColorDialog
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil.workColorLabel
import com.perol.asdpl.pixivez.ui.common.FragmentActivity

class ThemeFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        appSettings.initializeThemePreferences()
        addPreferencesFromResource(R.xml.pre_theme)
        findPreference<ListPreference>("language")!!.apply {
            value = AppCompatDelegate.getApplicationLocales()[0]?.toLanguageTag().orEmpty()
            setOnPreferenceChangeListener { _, selected ->
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(selected as String))
                true
            }
        }
        LauncherIconSettings(this).bind()
        listValue(AppSettings.NIGHT_MODE, appSettings.nightMode).setOnPreferenceChangeListener { _, value ->
            appSettings.nightMode = (value as String).toInt()
            ThemeUtil.applyNightMode()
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
        findPreference<Preference>(AppSettings.WORK_HIGHLIGHT_COLOR)!!.apply {
            summary = getString(workColorLabel(appSettings.workHighlightColor))
            setOnPreferenceClickListener {
                showWorkColorDialog(this@ThemeFragment, this, highlight = true)
                true
            }
        }
        findPreference<Preference>(AppSettings.WORK_BOOKMARK_COLOR)!!.apply {
            summary = getString(workColorLabel(appSettings.workBookmarkColor))
            setOnPreferenceClickListener {
                showWorkColorDialog(this@ThemeFragment, this, highlight = false)
                true
            }
        }
        findPreference<Preference>("card_style_screen")!!.setOnPreferenceClickListener {
            FragmentActivity.start(requireContext(), "CardStyle")
            true
        }
        updateColorControls()

        switchValue(AppSettings.PICTURE_ACTION_BAR, appSettings.showPictureActionBar)
        switchValue(AppSettings.PICTURE_STATUS_BAR, appSettings.showPictureStatusBar)
    }

    private fun updateColorControls() {
        val supportsDynamicColor = DynamicColors.isDynamicColorAvailable()
        val dynamic = supportsDynamicColor && appSettings.dynamicColor
        val supportsHarmonize = HarmonizedColors.isHarmonizedColorAvailable()
        findPreference<Preference>(AppSettings.DYNAMIC_COLOR)!!.apply {
            isEnabled = supportsDynamicColor
            if (!supportsDynamicColor) summary = getString(R.string.dynamicColorAPIAlert)
        }
        findPreference<Preference>(AppSettings.HARMONIZE_COLOR)!!.apply {
            isEnabled = supportsHarmonize && !dynamic
            summary = if (supportsHarmonize) null else getString(R.string.harmonizeColorAPIAlert)
        }
        findPreference<Preference>("theme")!!.apply {
            isEnabled = !dynamic
            summary = if (dynamic) getString(R.string.dynamic_color) else appSettings.colorTheme
        }
    }

    private fun applyColors() {
        updateColorControls()
        ThemeUtil.applyColors()
    }
}
