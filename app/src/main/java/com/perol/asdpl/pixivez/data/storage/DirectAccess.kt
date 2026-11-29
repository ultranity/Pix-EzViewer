package com.perol.asdpl.pixivez.data.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat

/** Whether downloads go through the file system instead of SAF, and why not when the user asked for it. */
internal enum class DirectAccess {
    /** The user chose SAF. */
    OFF,

    /** The user chose direct file access and it is in effect. */
    ACTIVE,

    /** Chosen, but the app lacks all-files access. */
    NO_PERMISSION,

    /** Chosen, but the download folder has no local path (another provider, or a removable volume before API 30). */
    UNSUPPORTED_FOLDER,
}

/**
 * The single rule for the storage backend: direct file access is in effect only when the user chose it, the app holds
 * all-files access, and the download folder maps to a local path. Everything else uses SAF.
 */
internal fun directAccess(
    chosen: Boolean,
    permitted: Boolean,
    folderMapped: Boolean,
): DirectAccess =
    when {
        !chosen -> DirectAccess.OFF
        !permitted -> DirectAccess.NO_PERMISSION
        !folderMapped -> DirectAccess.UNSUPPORTED_FOLDER
        else -> DirectAccess.ACTIVE
    }

/**
 * All-files access: `MANAGE_EXTERNAL_STORAGE` on API 30+, `WRITE_EXTERNAL_STORAGE` (with legacy storage on API 29)
 * before. Only builds whose manifest declares it offer direct file access; the Play build does not.
 */
internal object AllFilesAccess {
    /** The permission requested at runtime on API 29 and lower. */
    const val LEGACY_PERMISSION = Manifest.permission.WRITE_EXTERNAL_STORAGE

    private val permission
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Manifest.permission.MANAGE_EXTERNAL_STORAGE else LEGACY_PERMISSION

    /** Whether this build declares the permission for this API level, so direct file access can be offered. */
    fun isDeclared(context: Context): Boolean =
        context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            ?.contains(permission) == true

    fun isGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, LEGACY_PERMISSION) == PackageManager.PERMISSION_GRANTED
        }

    /** The system screen that grants all-files access to this app. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun grantIntent(context: Context) =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null))

    /** The list of apps with all-files access, for systems without the per-app screen. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun grantListIntent() = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
}
