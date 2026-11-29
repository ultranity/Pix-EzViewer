package com.perol.asdpl.pixivez.feature.settings

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.google.android.material.button.MaterialButtonToggleGroup
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings

internal class ThemeModePreference(
    context: Context,
    attrs: AttributeSet? = null,
) : Preference(context, attrs) {
    var onModeSelected: (Int) -> Unit = {}

    init {
        layoutResource = R.layout.preference_theme_mode
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val group = holder.findViewById(R.id.theme_mode_group) as MaterialButtonToggleGroup
        group.clearOnButtonCheckedListeners()
        when (appSettings.nightMode) {
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM -> group.check(R.id.theme_mode_system)
            AppCompatDelegate.MODE_NIGHT_NO -> group.check(R.id.theme_mode_light)
            AppCompatDelegate.MODE_NIGHT_YES -> group.check(R.id.theme_mode_dark)
            else -> group.clearChecked()
        }
        group.addOnButtonCheckedListener { _, checkedId, checked ->
            if (checked) {
                onModeSelected(
                    when (checkedId) {
                        R.id.theme_mode_light -> AppCompatDelegate.MODE_NIGHT_NO
                        R.id.theme_mode_dark -> AppCompatDelegate.MODE_NIGHT_YES
                        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    },
                )
            }
        }
    }
}

internal class ThemeAccentPreference(
    context: Context,
    attrs: AttributeSet? = null,
) : Preference(context, attrs) {
    private var swatches: ThemeColorSwatches? = null
    var onAccentSelected: (String, Int) -> Unit = { _, _ -> }
    var onCustomAccentRequested: () -> Unit = {}

    init {
        layoutResource = R.layout.preference_theme_accent
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val row = holder.findViewById(R.id.theme_accent_swatches) as android.widget.LinearLayout
        row.removeAllViews()
        val items = ThemeUtil.accentSwatches(context)
        val selected = ThemeUtil.accentSelection()
        swatches =
            ThemeColorSwatches
                .create(context, items, selected) { key ->
                    if (key == CUSTOM_KEY) {
                        updateSelection(ThemeUtil.accentSelection())
                        onCustomAccentRequested()
                    } else {
                        val color = items.first { it.key == key }.color
                        onAccentSelected(key, color)
                    }
                }.also {
                    row.addView(it)
                    it.setSwatchesEnabled(isEnabled)
                }
    }

    fun updateSelection(selection: String) {
        swatches?.select(selection)
    }

    fun updateSwatchesEnabled(enabled: Boolean) {
        swatches?.setSwatchesEnabled(enabled)
    }

    companion object {
        const val CUSTOM_KEY = "custom"
    }
}

internal class ThemeWorkCardPreviewPreference(
    context: Context,
    attrs: AttributeSet? = null,
) : Preference(context, attrs) {
    init {
        widgetLayoutResource = R.layout.preference_theme_work_card_preview
    }

    fun refresh() {
        notifyChanged()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val cardRoot = holder.findViewById(R.id.preview_card) as View
        cardRoot.layoutDirection = View.LAYOUT_DIRECTION_LOCALE
        cardRoot.scaleX = 0.42f
        cardRoot.scaleY = 0.42f
        cardRoot.pivotX = 0f
        cardRoot.pivotY = 0f
        val card =
            com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
                .bind(cardRoot)
        val workCard =
            (cardRoot.tag as? com.perol.asdpl.pixivez.feature.illust.list.WorkCard)
                ?: card.createWorkCardPreview().also { cardRoot.tag = it }
        workCard.refreshColors()
        workCard.applyStyle(appSettings.cardStyle.value)
    }
}
