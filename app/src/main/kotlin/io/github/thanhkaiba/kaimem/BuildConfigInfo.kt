package io.github.thanhkaiba.kaimem

import android.content.Context
import android.content.pm.PackageManager

object BuildConfigInfo {
    /** The installed version name, as shown in settings. */
    fun version(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    } catch (e: PackageManager.NameNotFoundException) {
        ""
    }
}
