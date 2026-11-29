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

import android.content.Context
import android.content.DialogInterface
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.util.TypedValue
import androidx.annotation.ColorInt
import androidx.annotation.StyleRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.graphics.ColorUtils
import androidx.preference.Preference
import com.github.dhaval2404.colorpicker.ColorPickerDialog
import com.github.dhaval2404.colorpicker.model.ColorShape
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.HarmonizedColorAttributes
import com.google.android.material.color.HarmonizedColors
import com.google.android.material.color.HarmonizedColorsOptions
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.WorkColorChoice
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.ui.common.dialog.DialogGridAdapter
import com.perol.asdpl.pixivez.ui.common.dialog.DialogGridItem
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.setGrid
import com.perol.asdpl.pixivez.ui.common.view.applySeedColorToActivityIfAvailable
import kotlin.math.roundToInt

object ThemeUtil {
    private val colorThemeArray =
        intArrayOf(
            0,
            R.style.ThemeOverlay_PixEz_Color_primary,
            R.style.ThemeOverlay_PixEz_Color_blue,
            R.style.ThemeOverlay_PixEz_Color_pink,
            R.style.ThemeOverlay_PixEz_Color_miku,
            R.style.ThemeOverlay_PixEz_Color_purple,
            R.style.ThemeOverlay_PixEz_Color_cyan,
            R.style.ThemeOverlay_PixEz_Color_green,
            R.style.ThemeOverlay_PixEz_Color_indigo,
            R.style.ThemeOverlay_PixEz_Color_red,
            R.style.ThemeOverlay_PixEz_Color_now,
            R.style.ThemeOverlay_PixEz_Color_primary1,
            R.style.ThemeOverlay_PixEz_Color_primary2,
            R.style.ThemeOverlay_PixEz_Color_primary3,
            R.style.ThemeOverlay_PixEz_Color_primary4,
            R.style.ThemeOverlay_PixEz_Color_primary5,
            R.style.ThemeOverlay_PixEz_Color_primary6,
            R.style.ThemeOverlay_PixEz_Color_primary7,
            R.style.ThemeOverlay_PixEz_Color_primary8,
            R.style.ThemeOverlay_PixEz_Color_primary9,
            R.style.ThemeOverlay_PixEz_Color_primary10,
            R.style.ThemeOverlay_PixEz_Color_primary11,
            R.style.ThemeOverlay_PixEz_Color_primary12,
            R.style.ThemeOverlay_PixEz_Color_primary13,
            R.style.ThemeOverlay_PixEz_Color_primary14,
            R.style.ThemeOverlay_PixEz_Color_primary15,
            R.style.ThemeOverlay_PixEz_Color_primary16,
            R.style.ThemeOverlay_PixEz_Color_primary17,
            R.style.ThemeOverlay_PixEz_Color_primary18,
            R.style.ThemeOverlay_PixEz_Color_primary19,
            R.style.ThemeOverlay_PixEz_Color_primary20,
        )
    const val HALF_TRANS = 0x089a9a9a
    const val TRANSPARENT = 0x00000000

    fun applyColors() {
        PxEZApp.ActivityCollector.recreate()
    }

    fun applyNightMode() {
        val mode = appSettings.nightMode
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
            PxEZApp.instance.setTheme(R.style.AppTheme)
        }
    }

    fun getColorPrimary(context: Context) = getAttrColor(context, androidx.appcompat.R.attr.colorPrimary)

    fun getColorHighlight(context: Context) = getAttrColor(context, com.google.android.material.R.attr.colorTertiary)

    fun getTextColorPrimary(context: Context) = getAttrColor(context, android.R.attr.textColorPrimary)

    fun getTextColorPrimaryInverse(context: Context) = getAttrColor(context, android.R.attr.textColorPrimaryInverse)

    fun getTextColorPrimaryResID(context: Context) = getAttrResID(context, android.R.attr.textColorPrimary)

    fun getAttrColor(
        context: Context,
        attrId: Int,
    ): Int = MaterialColors.getColor(context, attrId, "ThemeUtil")

    fun getAttrColor(
        context: Context,
        attr: Int,
        alpha: Float,
    ): Int {
        val color = getAttrColor(context, attr)
        val originalAlpha = Color.alpha(color)
        return ColorUtils.setAlphaComponent(color, (originalAlpha * alpha).roundToInt())
    }

    fun getAttrResID(
        context: Context,
        attrId: Int,
    ): Int {
        val typedValue = TypedValue()
        context.theme.resolveAttribute(attrId, typedValue, true)
        return typedValue.resourceId
    }

    @ColorInt
    private fun Context.getColorFromStyle(
        @StyleRes styleRes: Int,
    ): Int {
        val typedArray =
            theme.obtainStyledAttributes(
                styleRes,
                intArrayOf(androidx.appcompat.R.attr.colorPrimary),
            )
        val textColor = typedArray.getColor(0, 0)
        typedArray.recycle()
        return textColor
    }

    @JvmStatic
    fun themeInit(activity: AppCompatActivity) {
        activity.apply {
            val dynamicColor = appSettings.dynamicColor
            val harmonizeColor = appSettings.harmonizeColor
            val seedColor = appSettings.seedColor
            val colorTheme = appSettings.colorTheme
            val colorIndex = ThemeColorSelection.presetIndex(colorTheme, colorThemeArray.size)
            theme.applyStyle(colorThemeArray[colorIndex.takeIf { it > 0 } ?: 1], true)
            if (dynamicColor && DynamicColors.isDynamicColorAvailable()) {
                DynamicColors.applyToActivityIfAvailable(activity)
            } else {
                if (colorIndex == 0) {
                    applySeedColorToActivityIfAvailable(activity, seedColor)
                }
                if (harmonizeColor && HarmonizedColors.isHarmonizedColorAvailable()) {
                    val harmonizedErrorAttributes =
                        HarmonizedColorAttributes.create(
                            intArrayOf(
                                androidx.appcompat.R.attr.colorError,
                                com.google.android.material.R.attr.colorOnError,
                                com.google.android.material.R.attr.colorErrorContainer,
                                com.google.android.material.R.attr.colorOnErrorContainer,
                            ),
                        )
                    val options =
                        HarmonizedColorsOptions
                            .Builder()
                            .setColorAttributes(harmonizedErrorAttributes)
                            .setColorAttributeToHarmonizeWith(androidx.appcompat.R.attr.colorPrimary)
                            .build()
                    HarmonizedColors.applyToContextIfAvailable(activity, options)
                }
            }
        }
    }

    fun showColorThemeDialog(
        themeFragment: ThemeFragment,
        preference: Preference,
    ) {
        val context = themeFragment.requireActivity()
        val items =
            buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    add(
                        DialogGridItem(
                            context.getString(R.string.custom_theme_color),
                            icon = R.drawable.ic_color_palette,
                            iconTint = getTextColorPrimary(context),
                        ),
                    )
                }
                colorThemeArray.drop(1).forEachIndexed { index, style ->
                    add(DialogGridItem((index + 1).toString(), color = context.getColorFromStyle(style)))
                }
            }
        lateinit var dialog: AlertDialog
        dialog =
            MaterialDialogs(context).show(themeFragment.viewLifecycleOwner) {
                setTitle(R.string.title_theme_color)
                val adapter =
                    DialogGridAdapter(items, selectable = true) { position ->
                        if (items[position].icon == R.drawable.ic_color_palette) {
                            dialog.dismiss()
                            ColorPickerDialog
                                .Builder(context)
                                .setTitle(R.string.custom_theme_color)
                                .setPositiveButton(R.string.action_apply)
                                .setNegativeButton(android.R.string.cancel)
                                .setColorShape(ColorShape.SQAURE)
                                .setDefaultColor(appSettings.seedColor)
                                .setColorListener { color, colorHex ->
                                    preference.summary = colorHex
                                    appSettings.setThemeColor(colorHex, color)
                                    applyColors()
                                }.show()
                        } else {
                            dialog.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled = true
                        }
                    }
                setGrid(adapter)
                cancelButton()
                confirmButton(R.string.action_apply) { _, _ ->
                    val item = items[adapter.selectedPosition]
                    preference.summary = item.label
                    appSettings.setThemeColor(item.label, item.color)
                    applyColors()
                }
                onShow { it.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled = false }
            }
    }

    fun showWorkColorDialog(
        fragment: ThemeFragment,
        preference: Preference,
        highlight: Boolean,
    ) {
        val context = preference.context
        val choices = WorkColorChoice.choices
        val defaultColor =
            if (highlight) {
                MaterialColors.getColor(context, com.google.android.material.R.attr.badgeTextColor, "ThemeUtil")
            } else {
                MaterialColors.getColor(context, R.attr.workBookmarkColor, "ThemeUtil")
            }
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, "ThemeUtil")
        val selectedChoice = if (highlight) appSettings.workHighlightColor else appSettings.workBookmarkColor
        val items =
            choices.map { choice ->
                val color = WorkColorChoice.resolve(choice, defaultColor, primary)
                DialogGridItem(context.getString(workColorLabel(choice)), color = color)
            }
        lateinit var dialog: AlertDialog
        dialog =
            MaterialDialogs(context).show(fragment.viewLifecycleOwner) {
                setTitle(if (highlight) R.string.work_highlight_color else R.string.work_bookmark_color)
                setGrid(
                    DialogGridAdapter(
                        items,
                        selectable = true,
                        initialSelectedPosition = choices.indexOf(selectedChoice).coerceAtLeast(0),
                    ) { position ->
                        val choice = choices[position]
                        if (highlight) appSettings.workHighlightColor = choice else appSettings.workBookmarkColor = choice
                        preference.summary = context.getString(workColorLabel(choice))
                        dialog.dismiss()
                        applyColors()
                    },
                )
                cancelButton()
            }
    }

    internal fun workColorLabel(choice: String) =
        when (choice) {
            WorkColorChoice.RED -> R.string.work_color_red
            WorkColorChoice.ORANGE -> R.string.work_color_orange
            WorkColorChoice.YELLOW -> R.string.work_color_yellow
            WorkColorChoice.GREEN -> R.string.work_color_green
            WorkColorChoice.BLUE -> R.string.work_color_blue
            WorkColorChoice.PURPLE -> R.string.work_color_purple
            else -> R.string.work_color_theme
        }

    fun isDarkMode(context: Context) =
        (
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES
        )
}
