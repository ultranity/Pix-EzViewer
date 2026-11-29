package com.perol.asdpl.pixivez.feature.home

import androidx.annotation.IdRes
import com.perol.asdpl.pixivez.R

internal enum class MainDestination(
    @param:IdRes val menuId: Int,
) {
    Home(R.id.nav_main),
    Ranking(R.id.nav_trend),
    Following(R.id.nav_follow),
    ;

    companion object {
        fun fromMenuItem(
            @IdRes itemId: Int,
        ) = entries.first { it.menuId == itemId }
    }
}
