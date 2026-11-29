package com.perol.asdpl.pixivez.ui.common.view

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import com.google.android.material.R
import com.google.android.material.color.ColorResourcesOverride
import com.google.android.material.color.MaterialColorUtilitiesHelper
import com.google.android.material.color.utilities.DislikeAnalyzer
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.TemperatureCache
import com.google.android.material.color.utilities.TonalPalette
import com.google.android.material.color.utilities.Variant
import com.google.android.material.resources.MaterialAttributes
import kotlin.math.max

/**
 * A scheme that places the source color in Scheme.primaryContainer.
 *
 *
 * Primary Container is the source color, adjusted for color relativity. It maintains constant
 * appearance in light mode and dark mode. This adds ~5 tone in light mode, and subtracts ~5 tone in
 * dark mode.
 *
 *
 * Tertiary Container is an analogous color, specifically, the analog of a color wheel divided
 * into 6, and the precise analog is the one found by increasing hue. This is a scientifically
 * grounded equivalent to rotating hue clockwise by 60 degrees. It also maintains constant
 * appearance.
 *
 * @hide
 */
@SuppressLint("RestrictedApi")
class SchemeContent(
    sourceColorHct: Hct,
    isDark: Boolean,
    contrastLevel: Double,
) : DynamicScheme(
        sourceColorHct,
        Variant.CONTENT,
        isDark,
        contrastLevel,
        TonalPalette.fromHueAndChroma(sourceColorHct.hue, sourceColorHct.chroma),
        TonalPalette.fromHueAndChroma(
            sourceColorHct.hue,
            max(sourceColorHct.chroma - 32.0, sourceColorHct.chroma * 0.5),
        ),
        TonalPalette.fromHct(
            DislikeAnalyzer.fixIfDisliked(
                TemperatureCache(sourceColorHct)
                    .getAnalogousColors(3, 6)[2],
            ),
        ),
        TonalPalette.fromHueAndChroma(sourceColorHct.hue, sourceColorHct.chroma / 8.0),
        TonalPalette.fromHueAndChroma(
            sourceColorHct.hue,
            sourceColorHct.chroma / 8.0 + 4.0,
        ),
    )

@SuppressLint("RestrictedApi")
fun isLightTheme(context: Context): Boolean =
    MaterialAttributes.resolveBoolean(
        context,
        androidx.appcompat.R.attr.isLightTheme,
        true,
    )

@SuppressLint("RestrictedApi")
fun applySeedColorToActivityIfAvailable(
    activity: Activity,
    contentBasedSeedColor: Int,
    chromaOffset: Double = 0.0,
    isDark: Boolean? = null,
    contrastLevel: Double = 0.0,
) {
    // Only retrieves the theme overlay if we're applying just dynamic colors.
    // Applies content-based dynamic colors if content-based source is provided.
    val hctSource = Hct.fromInt(contentBasedSeedColor)
    // hctSource.chroma += chromaOffset
    val scheme =
        SchemeContent(
            hctSource,
            isDark ?: (!isLightTheme(activity)),
            contrastLevel,
        )
    val resourcesOverride = ColorResourcesOverride.getInstance()
    if (resourcesOverride == null) {
        return
    } else {
        if (!resourcesOverride.applyIfPossible(
                activity,
                MaterialColorUtilitiesHelper.createColorResourcesIdsToColorValues(scheme),
            )
        ) {
            return
        }
    }
}
