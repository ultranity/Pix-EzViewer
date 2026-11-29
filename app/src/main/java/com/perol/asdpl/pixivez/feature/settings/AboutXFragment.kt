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
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CircleCrop
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.mikepenz.aboutlibraries.LibsBuilder
import com.perol.asdpl.pixivez.BuildConfig
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs

class AboutXFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        setPreferencesFromResource(R.xml.pre_about, rootKey)
        findPreference<PreferenceCategory>("huonaicai")!!.isVisible = BuildConfig.FLAVOR != "play"
        SettingsInfo(this).bind()
        bindContributors()
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        when (preference.key) {
            "about_feedback_email" -> {
                val email = Intent(Intent.ACTION_SEND)
                email.type = "message/rfc822"
                email.putExtra(Intent.EXTRA_EMAIL, arrayOf("Pix-Ez@outlook.com"))
                startActivity(Intent.createChooser(email, getString(R.string.about_email_chooser)))
            }
            "about_feedback_telegram" -> open("https://t.me/PixEzViewer")

            "about_feedback_qq" -> open("https://jq.qq.com/?_wv=1027&k=524mCLy")

            "about_rate_github" -> open("https://github.com/ultranity/Pix-EzViewer")

            "about_rate_license" -> {
                LibsBuilder()
                    .withAboutIconShown(true)
                    .withAboutVersionShown(true)
                    .withAboutDescription(PxEZApp.instance.getString(R.string.support_string))
                    .start(requireActivity())
            }
            "support", "Ultranity" -> SupportDialog().show(parentFragmentManager, "supportdialog")
            "thanks" -> ThanksDialog().show(childFragmentManager)
            "Notsfsssf" -> {
                val view = requireActivity().layoutInflater.inflate(R.layout.dialog_weixin_notsfsssf, null)
                MaterialDialogs(requireActivity()).show {
                    setView(view)
                    confirmButton()
                }
            }
            else -> return super.onPreferenceTreeClick(preference)
        }
        return true
    }

    private fun bindContributors() {
        listOf(
            GithubUser("xuemo", "LuckXuemo", R.drawable.xuemo),
            GithubUser("ultranity", "ultranity", R.drawable.ultranity),
            GithubUser("hunterx9", "hunterx9", R.drawable.hunterx9),
            GithubUser("Skimige", "Skimige", R.drawable.skimige),
            GithubUser("TragicLife", "TragicLifeHu", R.drawable.tragiclife),
            GithubUser("Misoni", "MISONLN41", R.drawable.misoni),
        ).forEach { user ->
            val preference = findPreference<Preference>(user.key)!!
            Glide
                .with(this)
                .load("https://avatars.githubusercontent.com/${user.handle}")
                .apply(RequestOptions.bitmapTransform(CircleCrop()))
                .placeholder(user.placeholder)
                .into(
                    object : CustomTarget<Drawable>() {
                        override fun onLoadCleared(placeholder: Drawable?) {
                            placeholder?.let { preference.icon = it }
                        }

                        override fun onResourceReady(
                            resource: Drawable,
                            transition: Transition<in Drawable>?,
                        ) {
                            preference.icon = resource
                        }
                    },
                )
            preference.setOnPreferenceClickListener {
                val intent = Intent(Intent.ACTION_VIEW, "https://github.com/${user.handle}".toUri())
                if (intent.resolveActivity(requireContext().packageManager) != null) startActivity(intent)
                true
            }
        }
    }

    private fun open(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    }

    private data class GithubUser(
        val key: String,
        val handle: String,
        @DrawableRes val placeholder: Int,
    )
}
