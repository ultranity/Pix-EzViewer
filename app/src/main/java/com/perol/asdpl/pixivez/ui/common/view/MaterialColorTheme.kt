package com.perol.asdpl.pixivez.ui.common.view

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.appcompat.R
import com.google.android.material.color.ColorResourcesOverride
import com.google.android.material.color.MaterialColorUtilitiesHelper
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.SchemeTonalSpot
import com.google.android.material.resources.MaterialAttributes

@SuppressLint("RestrictedApi")
private fun isLightTheme(context: Context): Boolean =
    MaterialAttributes.resolveBoolean(
        context,
        androidx.appcompat.R.attr.isLightTheme,
        true,
    )

@SuppressLint("RestrictedApi")
fun applySeedColorToActivityIfAvailable(
    activity: Activity,
    seedColor: Int,
): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false

    val scheme =
        SchemeTonalSpot(
            Hct.fromInt(seedColor),
            !isLightTheme(activity),
            0.0,
        )
    val resourcesOverride = ColorResourcesOverride.getInstance() ?: return false
    return resourcesOverride.applyIfPossible(
        activity,
        MaterialColorUtilitiesHelper.createColorResourcesIdsToColorValues(scheme),
    )
}
