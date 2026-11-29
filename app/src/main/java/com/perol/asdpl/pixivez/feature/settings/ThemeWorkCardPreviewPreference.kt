package com.perol.asdpl.pixivez.feature.settings

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
import com.perol.asdpl.pixivez.feature.illust.list.WorkCard

internal class ThemeWorkCardPreviewPreference(
    context: Context,
    attrs: AttributeSet? = null,
) : Preference(context, attrs) {
    init {
        layoutResource = R.layout.preference_theme_work_card
        isSelectable = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val cardRoot = holder.findViewById(R.id.preview_card) as View
        val card = ViewIllustCardBinding.bind(cardRoot)
        val workCard =
            (cardRoot.tag as? WorkCard)
                ?: card.createWorkCardPreview().also { cardRoot.tag = it }
        workCard.refreshColors()
        workCard.applyStyle(
            appSettings.cardStyle.value.copy(avatarVisible = true, bookmarkVisible = true, authorVisible = true, titleVisible = true),
        )
    }
}
