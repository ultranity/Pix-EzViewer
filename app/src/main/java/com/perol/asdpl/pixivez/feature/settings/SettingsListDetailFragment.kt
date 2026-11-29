package com.perol.asdpl.pixivez.feature.settings

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceHeaderFragmentCompat
import androidx.slidingpanelayout.widget.SlidingPaneLayout
import com.perol.asdpl.pixivez.R

class SettingsListDetailFragment : PreferenceHeaderFragmentCompat() {
    private var openedHeaderKey: String? = null

    private val headers: SettingsFragment
        get() = childFragmentManager.fragments.filterIsInstance<SettingsFragment>().single()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openedHeaderKey = savedInstanceState?.getString(STATE_HEADER_KEY)
    }

    override fun onCreatePreferenceHeader() = SettingsFragment()

    override fun onCreateInitialDetailFragment(): Fragment? {
        val group = requireActivity().intent.getStringExtra(SettingsActivity.EXTRA_GROUP)
        val requestedHeader = group?.let { headers.findPreference<Preference>(it) }
        if (requestedHeader != null) {
            onPreferenceStartFragment(headers, requestedHeader)
            return null
        }

        openedHeaderKey = headers.preferenceScreen.getPreference(0).key
        return super.onCreateInitialDetailFragment()
    }

    override fun onPreferenceStartFragment(
        caller: PreferenceFragmentCompat,
        pref: Preference,
    ): Boolean {
        if (caller is SettingsFragment) openedHeaderKey = pref.key
        return super.onPreferenceStartFragment(caller, pref)
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        slidingPaneLayout.addPanelSlideListener(
            object : SlidingPaneLayout.PanelSlideListener {
                override fun onPanelSlide(
                    panel: View,
                    slideOffset: Float,
                ) = Unit

                override fun onPanelOpened(panel: View) = updateTitle()

                override fun onPanelClosed(panel: View) = updateTitle()
            },
        )
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateTitle() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_HEADER_KEY, openedHeaderKey)
    }

    private fun updateTitle() {
        val pane = slidingPaneLayout
        val detailTitle =
            if (pane.isSlideable && pane.isOpen) {
                openedHeaderKey?.let { headers.findPreference<Preference>(it)?.title }
            } else {
                null
            }
        requireActivity().title = detailTitle ?: getString(R.string.setting)
    }

    private companion object {
        const val STATE_HEADER_KEY = "openedHeaderKey"
    }
}
