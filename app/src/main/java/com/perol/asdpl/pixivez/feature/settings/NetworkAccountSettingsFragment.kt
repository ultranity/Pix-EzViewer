package com.perol.asdpl.pixivez.feature.settings

import android.os.Bundle
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R

class NetworkAccountSettingsFragment : PreferenceFragmentCompat() {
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
        setPreferencesFromResource(R.xml.pref_network_account, rootKey)
        network.bind()
        backup.bind()
    }
}
