package com.perol.asdpl.pixivez.feature.settings

import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.DialogApiConfigBinding
import com.perol.asdpl.pixivez.networks.DnsMode
import com.perol.asdpl.pixivez.networks.ImageHttpDns
import com.perol.asdpl.pixivez.networks.ImageHttpDns.ipPattern
import com.perol.asdpl.pixivez.networks.SniMode
import com.perol.asdpl.pixivez.networks.SniReplaceConfig
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.setScrollableView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class NetworkSettings(
    private val fragment: PreferenceFragmentCompat,
) {
    fun bind() {
        fragment.findPreference<Preference>("APIConfig")!!.apply {
            updateSummary(this)
            setOnPreferenceClickListener {
                show(it)
                true
            }
        }
    }

    private fun updateSummary(preference: Preference) {
        val app = preference.context
        preference.summary =
            if (appSettings.imageMirrorEnabled) {
                "${app.getString(R.string.mirror)}: ${appSettings.imageMirrorHost}"
            } else {
                app.getString(R.string.settings_connection_summary)
            }
    }

    private fun show(preference: Preference) {
        val binding = DialogApiConfigBinding.inflate(fragment.layoutInflater)
        val descTable = binding.formatDescTable
        val urlInput = binding.urlInput
        val formatInput = binding.formatInput
        binding.shuffleIP.isChecked = appSettings.shuffleImageIps
        binding.apiMirror.isChecked = appSettings.imageMirrorEnabled
        binding.verifyCert.isChecked = appSettings.verifyCertificates

        // ── API 连接:ECH 自动模式，或 DNS(系统/DoH)× SNI(替换/空/明文) ──
        fun spinnerAdapter(arrayRes: Int) =
            ArrayAdapter
                .createFromResource(
                    fragment.requireContext(),
                    arrayRes,
                    android.R.layout.simple_spinner_item,
                ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        val dnsOrder = DnsMode.displayOrder
        binding.dnsModeSpinner.adapter = spinnerAdapter(R.array.dns_mode_entries)
        binding.dnsModeSpinner.setSelection(dnsOrder.indexOf(appSettings.dnsMode).coerceAtLeast(0))

        val sniOrder = SniMode.displayOrder
        binding.sniModeSpinner.adapter = spinnerAdapter(R.array.sni_mode_entries)
        binding.sniModeSpinner.setSelection(sniOrder.indexOf(appSettings.sniMode))

        fun updateNetworkControls() {
            val dns = dnsOrder[binding.dnsModeSpinner.selectedItemPosition]
            val sni = sniOrder[binding.sniModeSpinner.selectedItemPosition]
            binding.verifyCert.isEnabled = sni == SniMode.EMPTY || sni == SniMode.REPLACE
            binding.shuffleIP.isEnabled = dns != DnsMode.SYSTEM
            binding.ipInput.isEnabled = dns != DnsMode.SYSTEM
            binding.refreshDNS.isEnabled = dns == DnsMode.DOH
        }
        val modeListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    updateNetworkControls()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        binding.sniModeSpinner.onItemSelectedListener = modeListener
        binding.dnsModeSpinner.onItemSelectedListener = modeListener
        updateNetworkControls()

        binding.dohProvider.setText(appSettings.dohProvider)
        // 自动选 SNI:读源站证书 SAN → 逐个实测(握手/421)→ 选当前网络可用的并落库,
        // 同时把 DNS=直连源站、SNI=替换 选上,保存重启即生效。
        binding.autoSni.setOnClickListener {
            Toasty.show("正在实测候选 SNI…")
            // fragment.viewLifecycleOwner 作用域:视图销毁即取消;回主线程后再确认仍 attached,
            // 避免向已关闭对话框的视图写入。autoSelect 已把选中 host 落库(立即生效语义)。
            fragment.viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                val picked = SniReplaceConfig.autoSelect()
                withContext(Dispatchers.Main) {
                    if (!fragment.isAdded) return@withContext
                    if (picked != null) {
                        runCatching {
                            binding.dnsModeSpinner.setSelection(dnsOrder.indexOf(DnsMode.DIRECT).coerceAtLeast(0))
                            binding.sniModeSpinner.setSelection(sniOrder.indexOf(SniMode.REPLACE).coerceAtLeast(0))
                        }
                        Toasty.show("已选 SNI=$picked(已应用),点保存并重启生效")
                    } else {
                        Toasty.show("候选 SNI 均不可用,请检查网络 / 直连 IP")
                    }
                }
            }
        }
        binding.ipInput.setText(ImageHttpDns.customIPs.joinToString())
        binding.ipInput.addTextChangedListener(afterTextChanged = { s ->
            if (!s.isNullOrEmpty()) {
                val isValid = ipPattern.matches(s)
                if (isValid) {
                    binding.ipInput.error = null
                } else {
                    binding.ipInput.error = "Invalid IP address list format"
                }
            }
        })
        binding.refreshDNS.setOnClickListener {
            ImageHttpDns.fetchIPs()
        }
        binding.refreshDNS.setOnLongClickListener {
            MaterialDialogs(fragment.requireContext()).show {
                setTitle(R.string.i_pximg_net_ip_list)
                setMessage(ImageHttpDns.addressList.mapNotNull { it.hostAddress }.joinToString())
                confirmButton()
            }
            true
        }
        urlInput.setText(appSettings.imageMirrorHost)
        formatInput.setText(appSettings.imageMirrorFormat)
        val urlInputEditable = formatInput.editableText
        for (i in 1 until descTable.childCount) {
            descTable.getChildAt(i).setOnClickListener {
                urlInputEditable.insert(formatInput.selectionStart, it.tag.toString())
            }
        }
        MaterialDialogs(fragment.requireContext()).show(fragment.viewLifecycleOwner) {
            setTitle(R.string.api_config)
            setScrollableView(binding.root, horizontalPadding = true)
            confirmButton(R.string.save) { _, _ ->
                appSettings.saveNetworkConfig(
                    dns = dnsOrder[binding.dnsModeSpinner.selectedItemPosition],
                    sni = sniOrder[binding.sniModeSpinner.selectedItemPosition],
                    doh = binding.dohProvider.text.toString(),
                    verify = binding.verifyCert.isChecked,
                    shuffle = binding.shuffleIP.isChecked,
                    customIps = ImageHttpDns.parseIPs(binding.ipInput.text.toString()).joinToString(),
                    mirrorEnabled = binding.apiMirror.isChecked,
                    mirrorHost = urlInput.text.toString(),
                    mirrorFormat = formatInput.text.toString(),
                )
                updateSummary(preference)
                fragment.promptProcessRestart()
            }
            cancelButton()
        }
    }
}
