/*
 * App targets from Morphe Patches:
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.cuck.patches.reddit.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

internal object Constants {
    const val EXTENSION_PATH = "extensions/reddit.mpe"

    const val EXTENSION_PACKAGE = "Lapp/cuck/extension/reddit/patches"

    val COMPATIBILITY_REDDIT = Compatibility(
        name = "Reddit",
        packageName = "com.reddit.frontpage",
        apkFileType = ApkFileType.APKM,
        appIconColor = 0xFF4500,
        signatures = setOf(
            "970b91143813b4c9d5f3634f672c9fcaa5621b4efaaedafd6c235cbbb869736f"
        ),
        targets = listOf(
            AppTarget(
                version = "2026.49.0",
                minSdk = 32,
                isExperimental = true
            ),
            AppTarget(
                version = "2026.48.0",
                minSdk = 32,
                isExperimental = true
            ),
            AppTarget(
                version = "2026.47.0",
                minSdk = 32,
                isExperimental = true
            ),
            AppTarget(
                version = "2026.40.0",
                minSdk = 32
            ),
            AppTarget(
                version = "2026.37.0",
                minSdk = 29
            )
        )
    )
}
