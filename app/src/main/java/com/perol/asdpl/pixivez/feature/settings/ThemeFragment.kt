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
import com.perol.asdpl.pixivez.ui.common.FragmentActivity

class ThemeFragment : PreferenceFragmentCompat() {
    override fun onResume() {
        super.onResume()
        findPreference<ThemeWorkCardPreviewPreference>("work_card_preview")?.refresh()
    }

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
        findPreference<ThemeModePreference>(AppSettings.NIGHT_MODE)!!.onModeSelected = { mode ->
            appSettings.nightMode = mode
            ThemeUtil.applyNightMode()
        }
        findPreference<ThemeAccentPreference>("theme")!!.apply {
            onAccentSelected = { key, color ->
                appSettings.setThemeColor(key, color)
                ThemeUtil.applyColors()
            }
            onCustomAccentRequested = { ThemeUtil.showCustomAccentPicker(requireContext()) }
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
        findPreference<Preference>("work_card_preview")!!.apply {
            setOnPreferenceClickListener {
                FragmentActivity.start(requireContext(), "CardStyle")
                true
            }
        }
        updateColorControls()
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
        findPreference<ThemeAccentPreference>("theme")!!.apply {
            isEnabled = !dynamic
            updateSwatchesEnabled(!dynamic)
            updateSelection(ThemeUtil.accentSelection())
        }
    }

    private fun applyColors() {
        updateColorControls()
        ThemeUtil.applyColors()
    }
}
