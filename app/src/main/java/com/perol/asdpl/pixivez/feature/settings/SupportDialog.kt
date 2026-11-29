package com.perol.asdpl.pixivez.feature.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Base64
import android.view.View
import android.widget.Toast
import androidx.core.graphics.toColorInt
import androidx.fragment.app.FragmentManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.BuildConfig
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseDialogFragment
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.DialogEmptyListBinding
import com.perol.asdpl.pixivez.databinding.DialogWeixinUltranityBinding
import com.perol.asdpl.pixivez.feature.download.FileUtil
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.linear
import com.perol.asdpl.pixivez.ui.common.paging.SingleViewAdapter
import java.util.concurrent.TimeUnit

class SupportDialog : BaseDialogFragment<DialogEmptyListBinding>() {
    private fun gotoWeChat() {
        val intent = Intent("com.tencent.mm.action.BIZSHORTCUT")
        intent.setPackage("com.tencent.mm")
        intent.putExtra("LauncherUI.From.Scaner.Shortcut", true)
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
        )
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toasty.show("你好像没有安装微信", Toast.LENGTH_LONG, context = requireContext())
        }
    }

    private fun gotoAliPay() {
        val uri =
            Uri.parse("alipayqr://platformapi/startapp?saId=10000007")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
        )
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toasty.show("你好像没有安装支付宝", Toast.LENGTH_LONG, context = requireContext())
        }
    }

    override fun onCreateDialogBinding(builder: MaterialAlertDialogBuilder) {
        var full = true
        arguments?.let {
            full = it.getBoolean(ARG_PARAM1)
        }
        appSettings.lastSupportPromptAt = System.currentTimeMillis()
        val totalDownloadCount = appSettings.supportDownloadCount ?: FileUtil.downloadCount

        val bindingWX = DialogWeixinUltranityBinding.inflate(layoutInflater)
        val spannableString =
            SpannableString(getString(R.string.support_static).format(totalDownloadCount))
        val colorSpan = ForegroundColorSpan("#F44336".toColorInt())
        if (!full) {
            bindingWX.qrCode.visibility = View.GONE
        }
        spannableString.setSpan(
            colorSpan,
            getString(R.string.support_static).length - 6,
            spannableString.length,
            Spanned.SPAN_INCLUSIVE_EXCLUSIVE,
        )
        bindingWX.textStatic.text = spannableString
        val array =
            requireContext()
                .resources
                .openRawResource(R.raw.thanks_list)
                .reader()
                .readLines()
        binding.list.linear().adapter =
            androidx.recyclerview.widget.ConcatAdapter(
                SingleViewAdapter(bindingWX.root),
                ThanksAdapter().apply { submitList(array) },
            )
        builder
            .setTitle(R.string.support_popup_title)
            .setOnDismissListener {
                appSettings.lastSupportPromptAt = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)
            }.apply {
                if (full) {
                    setNegativeButton(R.string.wechat) { _, _ ->
                        gotoWeChat()
                        appSettings.lastSupportPromptAt = System.currentTimeMillis()
                    }
                    setPositiveButton(R.string.ali) { _, _ ->
                        val clipboard =
                            requireActivity().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip: ClipData =
                            ClipData.newPlainText(
                                "simple text",
                                String(
                                    Base64.decode(
                                        "I+e7meaIkei9rOi0piPplb/mjInlpI3liLbmraTmnaHmtojmga/vvIzljrvmlK/ku5jlrp3pppbp\n" +
                                            "obXov5vooYzmkJzntKLnspjotLTljbPlj6/nu5nmiJHovazotKZUaFlXMlhqNzBTdyM=\n",
                                        Base64.DEFAULT,
                                    ),
                                ),
                            )
                        clipboard.setPrimaryClip(clip)
                        gotoAliPay()
                        appSettings.lastSupportPromptAt = System.currentTimeMillis()
                    }
                } else {
                    setPositiveButton(R.string.supporttitle) { _, _ ->
                        startActivity(
                            Intent(
                                requireActivity(),
                                SettingsActivity::class.java,
                            ).setAction("your.custom.action").apply {
                                putExtra("page", 1)
                            },
                        )
                    }
                }
            }
    }

    companion object {
        private val TAG: String = javaClass.simpleName
        private const val ARG_PARAM1 = "full"

        @JvmStatic
        fun newInstance(param1: Boolean) =
            SupportDialog().apply {
                arguments =
                    Bundle().apply {
                        putBoolean(ARG_PARAM1, param1)
                    }
            }

        fun checkTime(supportFragmentManager: FragmentManager): Boolean {
            val time: Long = System.currentTimeMillis()
            val lastPrompt = appSettings.lastSupportPromptAt
            return if (BuildConfig.FLAVOR == "git" &&
                TimeUnit.MILLISECONDS.toDays(
                    time - (lastPrompt ?: time),
                ) >= 90
            ) {
                SupportDialog().show(supportFragmentManager, TAG)
                false
            } else {
                appSettings.lastSupportPromptAt = (lastPrompt ?: 0) - 1
                true
            }
        }
    }
}
